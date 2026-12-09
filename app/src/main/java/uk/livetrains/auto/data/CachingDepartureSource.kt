package uk.livetrains.auto.data

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import uk.livetrains.auto.data.model.ServiceDetail
import uk.livetrains.auto.data.model.StationBoard

/**
 * Wraps any [DepartureSource] with an in-memory cache of boards per CRS.
 * Only stations missing from the cache, or older than [ttlMillis], are fetched.
 * Failed stations are not cached, so they are retried on the next call.
 * Service details are not cached.
 */
class CachingDepartureSource(
    private val delegate: DepartureSource,
    private val ttlMillis: Long = 30_000,
    private val clock: () -> Long = System::currentTimeMillis,
) : DepartureSource {

    private data class Key(val crs: String, val rows: Int)
    private class Entry(val board: StationBoard, val fetchedAt: Long)

    private val mutex = Mutex()
    private val cache = HashMap<Key, Entry>()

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
    suspend fun invalidate() = mutex.withLock { cache.clear() }

    override suspend fun serviceDetails(serviceId: String): ServiceDetail = delegate.serviceDetails(serviceId)
}
