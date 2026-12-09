package uk.livetrains.auto.phone.boards

import uk.livetrains.auto.data.model.CallingPoint
import uk.livetrains.auto.data.model.Train
import uk.livetrains.auto.domain.DepartureFormatter
import uk.livetrains.auto.phone.dotmatrix.BoardColors
import uk.livetrains.auto.phone.dotmatrix.DotFont
import uk.livetrains.auto.phone.dotmatrix.DotText

/**
 * Layout of a departure line, in dots, like a station board:
 * `15:27  London Victoria        1   On time`
 */
object BoardLines {
    const val COLUMNS = 192

    private const val TIME_COL = 0
    private const val DEST_COL = 30
    private const val PLAT_END = 140   // platform right-aligned to here
    private const val STATUS_END = COLUMNS
    private const val DEST_END = 124

    /** Text and colour for the expected-time column. */
    fun status(train: Train): Pair<String, androidx.compose.ui.graphics.Color> {
        if (DepartureFormatter.isCancelled(train)) return "Cancelled" to BoardColors.Red
        val expected = train.expected.trim()
        val delay = DepartureFormatter.delayMinutes(train.scheduled, expected)
        return when {
            expected.equals("On time", ignoreCase = true) -> "On time" to BoardColors.Amber
            delay != null && delay > 0 -> "Exp $expected" to BoardColors.White
            delay != null -> "On time" to BoardColors.Amber
            expected.isEmpty() -> "" to BoardColors.Amber
            else -> expected to BoardColors.White // "Delayed", "No report"…
        }
    }

    fun train(train: Train): List<DotText> {
        val (statusText, statusColor) = status(train)
        val dest = DotFont.ellipsize(train.destination, DEST_END - DEST_COL)
        return buildList {
            add(DotText(train.scheduled, TIME_COL))
            add(DotText(dest, DEST_COL))
            if (!DepartureFormatter.isCancelled(train)) train.platform?.let { add(DotText(it, PLAT_END, alignEnd = true)) }
            if (statusText.isNotEmpty()) add(DotText(statusText, STATUS_END, statusColor, alignEnd = true))
        }
    }

    /** Station name on the left, distance (or ★) on the right. */
    fun header(name: String, isFavourite: Boolean, distance: String?): List<DotText> {
        val right = listOfNotNull(if (isFavourite) "★" else null, distance).joinToString(" ")
        val nameMax = COLUMNS - DotFont.width(right) - 6
        return listOf(DotText(DotFont.ellipsize(name, nameMax), 0)) +
            if (right.isEmpty()) emptyList() else listOf(DotText(right, COLUMNS, alignEnd = true))
    }

    /** "Haywards Heath (14:55), Gatwick Airport (15:09) and London Victoria (15:41)." */
    fun callingAt(points: List<CallingPoint>): String {
        val stops = points.filterNot { it.isCancelled }.map { cp ->
            val time = cp.expected?.takeIf { DepartureFormatter.delayMinutes(cp.scheduled, it) != null } ?: cp.scheduled
            "${cp.name} ($time)"
        }
        return when (stops.size) {
            0 -> ""
            1 -> "${stops[0]} only."
            else -> stops.dropLast(1).joinToString(", ") + " and " + stops.last() + "."
        }
    }
}
