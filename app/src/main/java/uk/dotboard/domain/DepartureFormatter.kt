package uk.dotboard.domain

import uk.dotboard.data.Geo
import uk.dotboard.data.model.Train
import java.util.Locale
import kotlin.math.roundToInt

/** Text for the car screens. Pure functions, so they're unit tested. */
object DepartureFormatter {

    const val CANCELLED_MARK = "✕"
    const val FAVOURITE_MARK = "★"

    /** "14:02 Victoria P3 · 14:10 Lewes +3 · 14:15 Lon Bridge ✕" */
    fun summary(trains: List<Train>): String = trains.joinToString(" · ", transform = ::short)

    /** How a piece of text should be coloured, like a station board: times amber, problems red. */
    enum class Tone { Plain, Time, Good, Bad }

    /** One train, condensed: time, short destination, platform, then status if not on time. */
    fun short(train: Train): String = shortParts(train).joinToString("") { it.first }

    /**
     * The departure time, or with [countdownAt] ("HH:MM", now) set, minutes until it leaves
     * ("Due", "4 min"), using the expected time when the train is late. Cancelled trains and
     * departures an hour or more away keep the clock time.
     */
    fun timeText(train: Train, countdownAt: String? = null): String {
        if (countdownAt == null || isCancelled(train)) return train.scheduled
        val departs = train.expected.takeIf { delayMinutes(train.scheduled, it) != null } ?: train.scheduled
        val minutes = delayMinutes(countdownAt, departs) ?: return train.scheduled
        return when {
            minutes <= 0 -> "Due"
            minutes < 60 -> "$minutes min"
            else -> train.scheduled
        }
    }

    /** [short], split into coloured pieces. [countdownAt]: see [timeText]. */
    fun shortParts(train: Train, countdownAt: String? = null): List<Pair<String, Tone>> = buildList {
        add(timeText(train, countdownAt) to Tone.Time)
        add(" " + shortDestination(train) to Tone.Plain)
        if (!isCancelled(train)) train.platform?.let { add(" P$it" to Tone.Plain) }
        shortStatus(train)?.let { add(" " to Tone.Plain); add(it to Tone.Bad) }
    }

    /** [summary], split into coloured pieces. */
    fun summaryParts(trains: List<Train>, countdownAt: String? = null): List<Pair<String, Tone>> =
        trains.flatMapIndexed { i, t -> (if (i > 0) listOf(" · " to Tone.Plain) else emptyList()) + shortParts(t, countdownAt) }

    /** Colour for [longStatus]: green on time, red when cancelled or late. */
    fun statusTone(train: Train): Tone {
        if (isCancelled(train)) return Tone.Bad
        val expected = train.expected.trim()
        val delay = delayMinutes(train.scheduled, expected)
        return when {
            expected.equals("On time", ignoreCase = true) -> Tone.Good
            delay != null -> if (delay > 0) Tone.Bad else Tone.Good
            expected.isEmpty() -> Tone.Plain
            else -> Tone.Bad
        }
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
