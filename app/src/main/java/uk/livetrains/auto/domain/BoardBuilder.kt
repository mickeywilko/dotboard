package uk.livetrains.auto.domain

import uk.livetrains.auto.data.DepartureSource
import uk.livetrains.auto.data.Geo
import uk.livetrains.auto.data.Settings
import uk.livetrains.auto.data.StationRepository
import uk.livetrains.auto.data.model.Station
import uk.livetrains.auto.data.model.StationBoard

data class LatLon(val lat: Double, val lon: Double)

/** One row on the car board: a station and its departures. */
data class DisplayBoard(
    val station: Station,
    val isFavourite: Boolean,
    /** Null when the current location is unknown. */
    val distanceMetres: Double?,
    /** Null when this station's departures couldn't be fetched ("Unavailable"). */
    val board: StationBoard?,
) {
    val isAvailable: Boolean get() = board != null
}

/**
 * Decides which stations to show and fetches their boards:
 *  - favourites first (when shown), regardless of distance, nearest favourite first;
 *  - then the [nearestCount] nearest stations, skipping any already listed;
 *  - truncated to the car's row limit, so favourites win.
 */
class BoardBuilder(
    private val stations: StationRepository,
    private val source: DepartureSource,
    private val nearestCount: Int = 5,
    private val rowsPerStation: Int = 3,
) {
    suspend fun build(location: LatLon?, settings: Settings, maxRows: Int = Int.MAX_VALUE): List<DisplayBoard> {
        val nearest = location?.let { stations.nearest(it.lat, it.lon, nearestCount) }.orEmpty()
        val favourites = settings.favourites.mapNotNull { stations.byCrs(it) }

        val selected = selectStations(nearest, favourites, settings.showFavourites, location)
            .take(maxRows.coerceAtLeast(0))
        if (selected.isEmpty()) return emptyList()

        val boards = source.departures(selected.map { it.crs }, rowsPerStation)
        val favouriteCodes = settings.favourites.map { it.uppercase() }.toSet()

        return selected.map { station ->
            DisplayBoard(
                station = station,
                isFavourite = station.crs in favouriteCodes,
                distanceMetres = location?.let { Geo.distanceMetres(it.lat, it.lon, station.lat, station.lon) },
                board = boards[station.crs],
            )
        }
    }

    companion object {
        /**
         * `if (showFavourites) favourites + (nearest - favourites) else nearest`,
         * with favourites ordered by distance (or by name when location is unknown).
         */
        internal fun selectStations(
            nearest: List<Station>,
            favourites: List<Station>,
            showFavourites: Boolean,
            location: LatLon?,
        ): List<Station> {
            if (!showFavourites) return nearest.distinctBy { it.crs }
            val orderedFavourites = favourites.distinctBy { it.crs }.let { favs ->
                if (location == null) favs.sortedBy { it.name.lowercase() }
                else favs.sortedBy { Geo.distanceMetres(location.lat, location.lon, it.lat, it.lon) }
            }
            val favCodes = orderedFavourites.map { it.crs }.toSet()
            return orderedFavourites + nearest.filter { it.crs !in favCodes }.distinctBy { it.crs }
        }
    }
}
