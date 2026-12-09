package uk.dotboard.data

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import uk.dotboard.data.model.ServiceDetail
import uk.dotboard.data.model.StationBoard

/**
 * Wraps any [DepartureSource] with an in-memory cache of boards per CRS.
 * Only stations missing from the cache, or older than [ttlMillis], are fetched.
 * Failed stations are not cached, so they are retried on the next call.
 * Service details (calling points) are cached per service for [serviceTtlMillis]; failures aren't cached.
 */
class CachingDepartureSource(
    private val delegate: DepartureSource,
    private val ttlMillis: Long = 30_000,
    private val serviceTtlMillis: Long = 120_000,
    private val clock: () -> Long = System::currentTimeMillis,
) : DepartureSource {

    private data class Key(val crs: String, val rows: Int)
    private class Entry(val board: StationBoard, val fetchedAt: Long)

    private val mutex = Mutex()
    private val cache = HashMap<Key, Entry>()
    private class ServiceEntry(val detail: ServiceDetail, val fetchedAt: Long)
    private val services = HashMap<String, ServiceEntry>()

    override suspend fun departures(crs: List<String>, rows: Int): Map<String, StationBoard> {
        val wanted = crs.map { it.uppercase() }.distinct()
        val now = clock()
        val fresh = mutex.withLock {
            wanted.mapNotNull { code ->
                cache[Key(code, rows)]?.takeIf { now - it.fetchedAt < ttlMillis }?.let { code to it.board }
            }.toMap()
        }
        val missing = wanted - fresh.keys
        if (missing.isEmpty()) return fresh

        val fetched = delegate.departures(missing, rows)
        val fetchedAt = clock()
        mutex.withLock { fetched.forEach { (code, board) -> cache[Key(code, rows)] = Entry(board, fetchedAt) } }
        return wanted.mapNotNull { code -> (fresh[code] ?: fetched[code])?.let { code to it } }.toMap()
    }

    /** Drops cached boards so the next call fetches fresh data (manual refresh). */
    suspend fun invalidate() = mutex.withLock {
        cache.clear()
        services.clear()
    }

    override suspend fun serviceDetails(serviceId: String): ServiceDetail {
        val now = clock()
        mutex.withLock { services[serviceId]?.takeIf { now - it.fetchedAt < serviceTtlMillis } }?.let { return it.detail }
        val detail = delegate.serviceDetails(serviceId)
        val fetchedAt = clock()
        mutex.withLock {
            // Services leave the boards as trains depart, so drop expired entries to keep the map small.
            services.entries.removeAll { fetchedAt - it.value.fetchedAt >= serviceTtlMillis }
            services[serviceId] = ServiceEntry(detail, fetchedAt)
        }
        return detail
    }
}
