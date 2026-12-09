package uk.dotboard.phone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import uk.dotboard.data.model.CallingPoint
import uk.dotboard.data.model.Train
import uk.dotboard.phone.boards.BoardLines
import uk.dotboard.phone.dotmatrix.BoardColors
import uk.dotboard.phone.dotmatrix.DotFont

class DotMatrixTest {

    @Test
    fun `every glyph is well formed and the alphabet, digits and board symbols are covered`() {
        DotFont.RAW.forEach { (c, _) ->
            val g = DotFont.glyph(c)
            assertTrue("glyph '$c' has no width", g.width > 0)
            var lit = 0
            for (r in 0 until DotFont.GLYPH_ROWS) for (col in 0 until g.width) if (g.isLit(col, r)) lit++
            assertTrue("glyph '$c' is blank", lit > 0)
        }
        val needed = ('A'..'Z') + ('a'..'z') + ('0'..'9') + listOf(':', '(', ')', ',', '.', '&', '-', '\'', '★', '✕', '…')
        needed.forEach { assertTrue("missing glyph '$it'", DotFont.hasGlyph(it)) }
    }

    @Test
    fun `digits share a width so times line up`() {
        val widths = ('0'..'9').map { DotFont.glyph(it).width }.toSet()
        assertEquals(setOf(5), widths)
        assertEquals(DotFont.width("15:27"), DotFont.width("08:00"))
    }

    @Test
    fun `width counts glyphs plus spacing, ellipsize fits`() {
        assertEquals(5 + 1 + 5, DotFont.width("AB"))
        val long = "Llanfairpwllgwyngyll Central"
        val cut = DotFont.ellipsize(long, 60)
        assertTrue(cut.endsWith("…"))
        assertTrue(DotFont.width(cut) <= 60)
        assertEquals("Lewes", DotFont.ellipsize("Lewes", 60))
    }

    @Test
    fun `rasterize clips to the window`() {
        val cols = mutableListOf<Int>()
        DotFont.rasterize("HH", x = -3, clipStart = 0, clipEnd = 4) { c, _ -> cols += c }
        assertTrue(cols.all { it in 0 until 4 })
        assertTrue(cols.isNotEmpty())
    }

    private fun train(etd: String, cancelled: Boolean = false, platform: String? = "2") =
        Train("id", "15:27", etd, platform, "Southeastern", listOf("London Victoria"), isCancelled = cancelled)

    @Test
    fun `status column reads like a station board`() {
        assertEquals("On time" to BoardColors.Amber, BoardLines.status(train("On time")))
        assertEquals("Exp 15:31" to BoardColors.White, BoardLines.status(train("15:31")))
        assertEquals("Delayed" to BoardColors.White, BoardLines.status(train("Delayed")))
        assertEquals("Cancelled" to BoardColors.Red, BoardLines.status(train("Cancelled", cancelled = true)))
    }

    @Test
    fun `train line fits in the board width and hides platform when cancelled`() {
        val line = BoardLines.train(train("15:31"))
        assertEquals(listOf("15:27", "London Victoria", "2", "Exp 15:31"), line.map { it.text })
        line.filter { !it.alignEnd }.forEach { assertTrue(it.col + DotFont.width(it.text) <= BoardLines.COLUMNS) }

        val cancelled = BoardLines.train(train("Cancelled", cancelled = true))
        assertEquals(listOf("15:27", "London Victoria", "Cancelled"), cancelled.map { it.text })
    }

    @Test
    fun `calling at text`() {
        fun cp(name: String, st: String, et: String? = "On time", cancelled: Boolean = false) =
            CallingPoint(name, "XXX", st, et, hasDeparted = false, isCancelled = cancelled)
        assertEquals(
            "Haywards Heath (14:55), Gatwick Airport (15:11) and London Victoria (15:41).",
            BoardLines.callingAt(listOf(cp("Haywards Heath", "14:55"), cp("Gatwick Airport", "15:09", "15:11"), cp("London Victoria", "15:41"))),
        )
        assertEquals("Lewes (14:10) only.", BoardLines.callingAt(listOf(cp("Lewes", "14:10"), cp("Seaford", "14:30", "Cancelled", true))))
        assertEquals("", BoardLines.callingAt(emptyList()))
    }

    @Test
    fun `time column counts down to departure, using the expected time when late`() {
        assertEquals("15:27", BoardLines.timeText(train("On time")))
        assertEquals("4 min", BoardLines.timeText(train("On time"), countdownAt = "15:23"))
        assertEquals("8 min", BoardLines.timeText(train("15:31"), countdownAt = "15:23"))
        assertEquals("Due", BoardLines.timeText(train("On time"), countdownAt = "15:27"))
        assertEquals("Due", BoardLines.timeText(train("On time"), countdownAt = "15:29"))
        assertEquals("15:27", BoardLines.timeText(train("Cancelled", cancelled = true), countdownAt = "15:23"))
        assertEquals("15:27", BoardLines.timeText(train("On time"), countdownAt = "14:00"))
        assertTrue(DotFont.width("59 min") <= 30) // leaves a gap before the destination column
    }
}
