package uk.livetrains.auto.data

import uk.livetrains.auto.data.model.ServiceDetail
import uk.livetrains.auto.data.model.StationBoard

/** Where live departures come from. The only data contract the UI and domain layers see. */
interface DepartureSource {
    /**
     * Boards for each CRS, fetched in parallel. A station whose fetch fails is simply
     * missing from the result; one failure never fails the whole call.
     */
    suspend fun departures(crs: List<String>, rows: Int = 3): Map<String, StationBoard>

    /** @throws DepartureException if the service can't be fetched. */
    suspend fun serviceDetails(serviceId: String): ServiceDetail
}

class DepartureException(message: String, cause: Throwable? = null) : Exception(message, cause)
