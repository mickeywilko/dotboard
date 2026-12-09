package uk.livetrains.auto.data

import android.content.Context
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uk.livetrains.auto.data.model.Station
import java.io.InputStream

/**
 * The bundled station list (assets/stations.csv: crs,name,lat,lon).
 *
 * The CSV is parsed once, lazily, on [ioDispatcher]. All lookups are in memory;
 * ~2,600 stations is small enough that a linear scan for [nearest] is fine.
 */
class StationRepository(
    private val openCsv: () -> InputStream,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    @Volatile private var cache: List<Station>? = null
    @Volatile private var byCrs: Map<String, Station> = emptyMap()

    suspend fun all(): List<Station> = cache ?: withContext(ioDispatcher) {
        synchronized(this@StationRepository) {
            cache ?: openCsv().use(::parseCsv).also { list ->
                byCrs = list.associateBy { it.crs }
                cache = list
            }
        }
    }

    suspend fun byCrs(crs: String): Station? {
        all()
        return byCrs[crs.uppercase()]
    }

    /** The [n] stations closest to ([lat], [lon]), nearest first. */
    suspend fun nearest(lat: Double, lon: Double, n: Int): List<Station> {
        if (n <= 0) return emptyList()
        return all()
            .map { it to Geo.distanceMetres(lat, lon, it.lat, it.lon) }
            .sortedBy { it.second }
            .take(n)
            .map { it.first }
    }

    companion object {
        const val ASSET_NAME = "stations.csv"

        fun fromAssets(context: Context): StationRepository {
            val assets = context.applicationContext.assets
            return StationRepository(openCsv = { assets.open(ASSET_NAME) })
        }

        /** Parses `crs,name,lat,lon` with a header row. Names may be double-quoted. */
        internal fun parseCsv(input: InputStream): List<Station> =
            input.bufferedReader(Charsets.UTF_8).lineSequence()
                .drop(1)
                .filter { it.isNotBlank() }
                .mapNotNull(::parseLine)
                .toList()

        private fun parseLine(line: String): Station? {
            val fields = splitCsvLine(line)
            if (fields.size < 4) return null
            val lat = fields[2].toDoubleOrNull() ?: return null
            val lon = fields[3].toDoubleOrNull() ?: return null
            return Station(crs = fields[0].trim().uppercase(), name = fields[1].trim(), lat = lat, lon = lon)
        }

        private fun splitCsvLine(line: String): List<String> {
            val out = mutableListOf<String>()
            val sb = StringBuilder()
            var quoted = false
            var i = 0
            while (i < line.length) {
                val c = line[i]
                when {
                    quoted && c == '"' && line.getOrNull(i + 1) == '"' -> { sb.append('"'); i++ }
                    c == '"' -> quoted = !quoted
                    c == ',' && !quoted -> { out += sb.toString(); sb.clear() }
                    else -> sb.append(c)
                }
                i++
            }
            out += sb.toString()
            return out
        }
    }
}
