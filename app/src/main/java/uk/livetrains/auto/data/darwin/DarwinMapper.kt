package uk.livetrains.auto.data.darwin

import kotlinx.serialization.json.Json
import uk.livetrains.auto.data.model.CallingPoint
import uk.livetrains.auto.data.model.ServiceDetail
import uk.livetrains.auto.data.model.StationBoard
import uk.livetrains.auto.data.model.Train

/** Converts Darwin JSON into the app's own models. */
internal object DarwinMapper {

    val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
    }

    fun parseBoard(body: String, requestedCrs: String): StationBoard =
        toBoard(json.decodeFromString<BoardDto>(body), requestedCrs)

    fun parseServiceDetails(body: String): ServiceDetail =
        toServiceDetail(json.decodeFromString<ServiceDetailsDto>(body))

    fun toBoard(dto: BoardDto, requestedCrs: String): StationBoard = StationBoard(
        crs = dto.crs?.uppercase() ?: requestedCrs.uppercase(),
        name = dto.locationName ?: requestedCrs.uppercase(),
        trains = dto.trainServices.orEmpty().mapNotNull(::toTrain),
        messages = dto.nrccMessages.orEmpty()
            .mapNotNull { it.value?.let(::htmlToText) }
            .filter { it.isNotEmpty() },
    )

    private fun toTrain(s: ServiceItemDto): Train? {
        val id = s.serviceID ?: return null
        val destinations = s.destination.orEmpty().mapNotNull { it.locationName }
        return Train(
            serviceId = id,
            scheduled = s.std.orEmpty(),
            expected = s.etd ?: if (s.isCancelled) "Cancelled" else "",
            platform = s.platform?.takeIf { it.isNotBlank() },
            operator = s.operator.orEmpty(),
            destinations = destinations,
            via = s.destination.orEmpty().firstNotNullOfOrNull { it.via },
            isCancelled = s.isCancelled,
            cancelReason = s.cancelReason,
            delayReason = s.delayReason,
        )
    }

    fun toServiceDetail(dto: ServiceDetailsDto) = ServiceDetail(
        stationName = dto.locationName.orEmpty(),
        crs = dto.crs.orEmpty(),
        operator = dto.operator.orEmpty(),
        platform = dto.platform?.takeIf { it.isNotBlank() },
        scheduled = dto.std,
        expected = dto.etd ?: dto.atd,
        isCancelled = dto.isCancelled,
        cancelReason = dto.cancelReason,
        delayReason = dto.delayReason,
        // Darwin gives one list per portion when a train joins/divides; the first is the main train.
        previousCallingPoints = dto.previousCallingPoints?.firstOrNull()?.callingPoint.orEmpty().map(::toCallingPoint),
        subsequentCallingPoints = dto.subsequentCallingPoints?.firstOrNull()?.callingPoint.orEmpty().map(::toCallingPoint),
    )

    private fun toCallingPoint(c: CallingPointDto) = CallingPoint(
        name = c.locationName.orEmpty(),
        crs = c.crs.orEmpty(),
        scheduled = c.st.orEmpty(),
        expected = c.at ?: c.et,
        hasDeparted = c.at != null,
        isCancelled = c.isCancelled,
    )

    private val BLOCK_TAG = Regex("<\\s*/?\\s*(br|p|div|li)\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val TAG = Regex("<[^>]*>")
    private val SPACES = Regex("\\s+")
    private val ENTITIES = mapOf(
        "&nbsp;" to " ", "&amp;" to "&", "&lt;" to "<", "&gt;" to ">",
        "&quot;" to "\"", "&#39;" to "'", "&apos;" to "'",
    )

    /** NRCC messages contain HTML (links, &nbsp;). Reduce to plain text for the car screen. */
    fun htmlToText(html: String): String {
        var s = TAG.replace(BLOCK_TAG.replace(html, " "), "")
        ENTITIES.forEach { (k, v) -> s = s.replace(k, v, ignoreCase = true) }
        return SPACES.replace(s, " ").trim()
    }
}
