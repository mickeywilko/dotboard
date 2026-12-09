package uk.livetrains.auto.phone.dotmatrix

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp

/** Colours of an amber LED departure board. */
object BoardColors {
    val Amber = Color(0xFFFFB000)
    val White = Color(0xFFF2F2F2)
    val Red = Color(0xFFFF5A36)
    val OffDot = Color(0xFF2A1E08)
    val Panel = Color(0xFF0B0A08)
    val Bezel = Color(0xFF262626)
}

/** A piece of text placed on a dot line. [col] is the left edge, or the right edge when [alignEnd]. */
@Immutable
data class DotText(val text: String, val col: Int, val color: Color = BoardColors.Amber, val alignEnd: Boolean = false)

/** The dark panel with a bezel that board lines sit on. */
@Composable
fun DotPanel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .border(3.dp, BoardColors.Bezel, RoundedCornerShape(10.dp))
            .background(BoardColors.Panel, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        content = content,
    )
}

/**
 * One line of dot-matrix text, [columns] dots wide. Width fills the parent; dot size follows.
 * Text that would overflow the line is clipped.
 */
@Composable
fun DotLine(items: List<DotText>, columns: Int, modifier: Modifier = Modifier) {
    val dots = remember(items, columns) { layoutDots(items, columns) }
    Canvas(modifier.fillMaxWidth().aspectRatio(columns / DotFont.LINE_ROWS.toFloat())) {
        val pitch = size.width / columns
        drawOffDots(columns, pitch)
        dots.forEach { (color, points) -> drawDots(points, color, pitch, shift = 0) }
    }
}

/** Convenience for a single centred string. */
@Composable
fun DotLineCentered(text: String, columns: Int, color: Color = BoardColors.Amber, modifier: Modifier = Modifier) {
    val col = ((columns - DotFont.width(text)) / 2).coerceAtLeast(0)
    DotLine(listOf(DotText(text, col, color)), columns, modifier)
}

/**
 * A line that scrolls [text] from right to left, like "Calling at:" on station boards.
 * Moves a whole dot at a time, as real LED signs do. [prefix] stays fixed at the left.
 */
@Composable
fun DotMarquee(
    text: String,
    columns: Int,
    modifier: Modifier = Modifier,
    prefix: String = "",
    color: Color = BoardColors.Amber,
    dotsPerSecond: Float = 28f,
) {
    val prefixWidth = if (prefix.isEmpty()) 0 else DotFont.width(prefix) + 4
    val window = columns - prefixWidth
    val textWidth = DotFont.width(text)
    val travel = window + textWidth
    val prefixDots = remember(prefix) { layoutDots(listOf(DotText(prefix, 0, color)), columns) }
    val textDots = remember(text) { layoutDots(listOf(DotText(text, 0, color)), Int.MAX_VALUE) }

    val transition = rememberInfiniteTransition(label = "marquee")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(durationMillis = (travel / dotsPerSecond * 1000).toInt().coerceAtLeast(1000), easing = LinearEasing),
            RepeatMode.Restart,
        ),
        label = "marquee-progress",
    )

    Canvas(modifier.fillMaxWidth().aspectRatio(columns / DotFont.LINE_ROWS.toFloat())) {
        val pitch = size.width / columns
        drawOffDots(columns, pitch)
        prefixDots.forEach { (c, p) -> drawDots(p, c, pitch, shift = 0) }
        val start = prefixWidth + window - (progress * travel).toInt()
        textDots.forEach { (c, p) -> drawDots(p, c, pitch, shift = start, clipStart = prefixWidth, clipEnd = columns) }
    }
}

/** Lit dots per colour, as packed (col, row) pairs. */
private fun layoutDots(items: List<DotText>, columns: Int): List<Pair<Color, IntArray>> =
    items.groupBy { it.color }.map { (color, texts) ->
        val out = ArrayList<Int>()
        texts.forEach { t ->
            val x = if (t.alignEnd) t.col - DotFont.width(t.text) else t.col
            DotFont.rasterize(t.text, x, 0, columns) { col, row -> out += col; out += row }
        }
        color to out.toIntArray()
    }

private fun DrawScope.drawOffDots(columns: Int, pitch: Float) {
    val points = ArrayList<Offset>(columns * DotFont.GLYPH_ROWS)
    for (row in 0 until DotFont.GLYPH_ROWS) for (col in 0 until columns) {
        points += Offset((col + 0.5f) * pitch, (row + 0.5f) * pitch)
    }
    drawPoints(points, PointMode.Points, BoardColors.OffDot, strokeWidth = pitch * 0.72f, cap = StrokeCap.Round)
}

private fun DrawScope.drawDots(
    packed: IntArray,
    color: Color,
    pitch: Float,
    shift: Int,
    clipStart: Int = Int.MIN_VALUE,
    clipEnd: Int = Int.MAX_VALUE,
) {
    val points = ArrayList<Offset>(packed.size / 2)
    var i = 0
    while (i < packed.size) {
        val col = packed[i] + shift
        if (col in clipStart until clipEnd) points += Offset((col + 0.5f) * pitch, (packed[i + 1] + 0.5f) * pitch)
        i += 2
    }
    // A soft glow under each lit dot, then the dot itself.
    drawPoints(points, PointMode.Points, color.copy(alpha = 0.25f), strokeWidth = pitch * 1.05f, cap = StrokeCap.Round)
    drawPoints(points, PointMode.Points, color, strokeWidth = pitch * 0.78f, cap = StrokeCap.Round)
}
