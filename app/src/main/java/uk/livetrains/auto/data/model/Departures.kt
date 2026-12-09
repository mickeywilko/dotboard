package uk.livetrains.auto.data.model

/**
 * App-owned models. UI and domain code use only these, never raw Darwin JSON,
 * so the data source can be swapped (e.g. for a proxy) without touching the UI.
 */

/** Departures from one station. */
data class StationBoard(
    val crs: String,
    val name: String,
    val trains: List<Train>,
    /** Service disruption messages for this station, as plain text. */
    val messages: List<String> = emptyList(),
)

/** One departing train. Times are "HH:MM" strings in UK local time. */
data class Train(
    val serviceId: String,
    /** Scheduled time of departure, "HH:MM". */
    val scheduled: String,
    /**
     * Expected departure as Darwin gives it: "On time", "Delayed", "Cancelled" or "HH:MM".
     * Display text, not parsed strictly.
     */
    val expected: String,
    /** Null when the platform isn't known (or not published for this station). */
    val platform: String?,
    val operator: String,
    /** Destination name(s); more than one when the train divides. */
    val destinations: List<String>,
    /** e.g. "via Gatwick Airport", when given. */
    val via: String? = null,
    val isCancelled: Boolean = false,
    val cancelReason: String? = null,
    val delayReason: String? = null,
) {
    val destination: String get() = destinations.joinToString(" & ").ifEmpty { "Unknown" }
}

/** Full details for one service, from the station it was requested at. */
data class ServiceDetail(
    val stationName: String,
    val crs: String,
    val operator: String,
    val platform: String?,
    val scheduled: String?,
    /** Expected ("On time", "HH:MM", ...) or, once departed, the actual departure. */
    val expected: String?,
    val isCancelled: Boolean,
    val cancelReason: String?,
    val delayReason: String?,
    /** Stops before this station (already called at, or due to). */
    val previousCallingPoints: List<CallingPoint>,
    /** Stops after this station. */
    val subsequentCallingPoints: List<CallingPoint>,
)

data class CallingPoint(
    val name: String,
    val crs: String,
    val scheduled: String,
    /** Expected ("On time", "Delayed", "HH:MM") or actual time if already passed. */
    val expected: String?,
    /** True when [expected] is an actual (already happened) time. */
    val hasDeparted: Boolean,
    val isCancelled: Boolean,
)
