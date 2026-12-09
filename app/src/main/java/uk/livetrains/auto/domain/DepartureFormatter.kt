package uk.livetrains.auto.domain

import uk.livetrains.auto.data.Geo
import uk.livetrains.auto.data.model.Train
import java.util.Locale
import kotlin.math.roundToInt

/** Text for the car screens. Pure functions, so they're unit tested. */
object DepartureFormatter {

    const val CANCELLED_MARK = "✕"
    const val FAVOURITE_MARK = "★"

    /** "14:02 Victoria P3 · 14:10 Lewes +3 · 14:15 Lon Bridge ✕" */
    fun summary(trains: List<Train>): String = trains.joinToString(" · ", transform = ::short)

    /** One train, condensed: time, short destination, platform, then status if not on time. */
    fun short(train: Train): String = buildString {
        append(train.scheduled)
        append(' ').append(shortDestination(train))
        if (!isCancelled(train)) train.platform?.let { append(" P").append(it) }
        shortStatus(train)?.let { append(' ').append(it) }
    }

    /** "✕", "+3", "Delayed", or null when on time. */
    fun shortStatus(train: Train): String? {
        if (isCancelled(train)) return CANCELLED_MARK
        val expected = train.expected.trim()
        if (expected.equals("On time", ignoreCase = true) || expected.isEmpty()) return null
        delayMinutes(train.scheduled, expected)?.let { return if (it > 0) "+$it" else null }
        return expected // "Delayed", "No report", etc.
    }

    /** Longer status for the detail screen: "On time", "Expected 14:13 (+3 min)", "Cancelled", "Delayed". */
    fun longStatus(train: Train): String {
        if (isCancelled(train)) return "Cancelled"
        val expected = train.expected.trim()
        val delay = delayMinutes(train.scheduled, expected)
        return when {
            expected.equals("On time", ignoreCase = true) -> "On time"
            delay != null && delay > 0 -> "Expected $expected (+$delay min)"
            delay != null -> "On time"
            expected.isEmpty() -> "No information"
            else -> expected
        }
    }

    fun isCancelled(train: Train) = train.isCancelled || train.expected.equals("Cancelled", ignoreCase = true)

    /** Minutes between two "HH:MM" times, allowing for midnight; null if either isn't a time. */
    fun delayMinutes(scheduled: String, expected: String): Int? {
        val s = minutesOfDay(scheduled) ?: return null
        val e = minutesOfDay(expected) ?: return null
        var diff = e - s
        if (diff < -720) diff += 1440
        if (diff > 720) diff -= 1440
        return diff
    }

    private val TIME = Regex("""^(\d{1,2}):(\d{2})$""")

    private fun minutesOfDay(text: String): Int? {
        val m = TIME.matchEntire(text.trim()) ?: return null
        val (h, min) = m.destructured
        return h.toInt() * 60 + min.toInt()
    }

    fun shortDestination(train: Train): String =
        train.destinations.ifEmpty { listOf("Unknown") }.joinToString("&") { abbreviate(it) }

    /** London termini where "London" can be dropped without ambiguity. */
    private val LONDON_TERMINI = setOf(
        "Victoria", "Waterloo", "Euston", "Paddington", "Liverpool Street", "Kings Cross", "St Pancras",
        "St Pancras International", "Marylebone", "Charing Cross", "Cannon Street", "Blackfriars",
        "Fenchurch Street", "Waterloo East",
    )

    private val WORDS = listOf(
        "International" to "Intl", "Junction" to "Jn", "Parkway" to "Pkwy", "Airport" to "Apt",
        "Central" to "Ctl", "Street" to "St", "Road" to "Rd",
    )

    /** "London Victoria" -> "Victoria", "London Bridge" -> "Lon Bridge", "Gatwick Airport" -> "Gatwick Apt". */
    fun abbreviate(name: String, maxLength: Int = 16): String {
        var s = name.trim()
        if (s.startsWith("London ")) {
            val rest = s.removePrefix("London ")
            s = if (rest in LONDON_TERMINI) rest else "Lon $rest"
        }
        if (s.length > maxLength) {
            for ((long, short) in WORDS) s = s.replace(Regex("\\b$long\\b"), short)
        }
        return if (s.length > maxLength) s.take(maxLength - 1).trimEnd() + "…" else s
    }

    /** "0.3 mi", "1.2 mi", "12 mi". */
    fun distance(metres: Double): String {
        val miles = Geo.metresToMiles(metres)
        return if (miles < 10) String.format(Locale.UK, "%.1f mi", miles) else String.format(Locale.UK, "%d mi", miles.roundToInt())
    }
}
