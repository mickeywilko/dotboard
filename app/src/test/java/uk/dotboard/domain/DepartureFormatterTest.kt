package uk.dotboard.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import uk.dotboard.data.model.Train

class DepartureFormatterTest {

    private fun train(
        std: String = "14:02",
        etd: String = "On time",
        dest: String = "London Victoria",
        platform: String? = "3",
        cancelled: Boolean = false,
    ) = Train("id", std, etd, platform, "Southern", listOf(dest), isCancelled = cancelled)

    @Test
    fun `summary matches the brief's example format`() {
        val trains = listOf(
            train("14:02", "On time", "London Victoria", "3"),
            train("14:10", "14:13", "Lewes", null),
            train("14:15", "Cancelled", "London Bridge", "4", cancelled = true),
        )
        assertEquals("14:02 Victoria P3 · 14:10 Lewes +3 · 14:15 Lon Bridge ✕", DepartureFormatter.summary(trains))
    }

    @Test
    fun `status for delays, unknown delays and early running`() {
        assertNull(DepartureFormatter.shortStatus(train(etd = "On time")))
        assertEquals("+7", DepartureFormatter.shortStatus(train(std = "14:02", etd = "14:09")))
        assertNull(DepartureFormatter.shortStatus(train(std = "14:02", etd = "14:01")))
        assertEquals("Delayed", DepartureFormatter.shortStatus(train(etd = "Delayed")))
        assertEquals("✕", DepartureFormatter.shortStatus(train(etd = "Cancelled")))
    }

    @Test
    fun `delay crosses midnight`() {
        assertEquals(5, DepartureFormatter.delayMinutes("23:58", "00:03"))
        assertEquals(-2, DepartureFormatter.delayMinutes("00:01", "23:59"))
        assertNull(DepartureFormatter.delayMinutes("14:00", "Delayed"))
    }

    @Test
    fun `long status`() {
        assertEquals("On time", DepartureFormatter.longStatus(train()))
        assertEquals("Expected 14:13 (+11 min)", DepartureFormatter.longStatus(train(etd = "14:13")))
        assertEquals("Cancelled", DepartureFormatter.longStatus(train(cancelled = true, etd = "Cancelled")))
        assertEquals("Delayed", DepartureFormatter.longStatus(train(etd = "Delayed")))
    }

    @Test
    fun `cancelled trains omit platform`() {
        assertEquals("14:02 Victoria ✕", DepartureFormatter.short(train(cancelled = true, etd = "Cancelled")))
    }

    @Test
    fun `abbreviations`() {
        assertEquals("Victoria", DepartureFormatter.abbreviate("London Victoria"))
        assertEquals("Lon Bridge", DepartureFormatter.abbreviate("London Bridge"))
        assertEquals("Gatwick Airport", DepartureFormatter.abbreviate("Gatwick Airport"))
        assertEquals("Southampton Ctl", DepartureFormatter.abbreviate("Southampton Central"))
        assertEquals("Ashford Intl", DepartureFormatter.abbreviate("Ashford International"))
        assertEquals("Llanfairpwllgwy…", DepartureFormatter.abbreviate("Llanfairpwllgwyngyll"))
        assertEquals(
            "Littlehampton&Eastbourne",
            DepartureFormatter.shortDestination(train().copy(destinations = listOf("Littlehampton", "Eastbourne"))),
        )
    }

    @Test
    fun `distance in miles`() {
        assertEquals("0.3 mi", DepartureFormatter.distance(488.0))
        assertEquals("1.2 mi", DepartureFormatter.distance(1_931.0))
        assertEquals("12 mi", DepartureFormatter.distance(19_312.0))
    }

    @Test
    fun `coloured pieces join back to the summary, times amber and problems red`() {
        val trains = listOf(train("14:02"), train("14:10", "14:13", "Lewes", null), train("14:15", "Cancelled", cancelled = true))
        val parts = DepartureFormatter.summaryParts(trains)
        assertEquals(DepartureFormatter.summary(trains), parts.joinToString("") { it.first })
        assertEquals(listOf("14:02", "14:10", "14:15"), parts.filter { it.second == DepartureFormatter.Tone.Time }.map { it.first })
        assertEquals(listOf("+3", "✕"), parts.filter { it.second == DepartureFormatter.Tone.Bad }.map { it.first })
    }

    @Test
    fun `status tone`() {
        assertEquals(DepartureFormatter.Tone.Good, DepartureFormatter.statusTone(train(etd = "On time")))
        assertEquals(DepartureFormatter.Tone.Bad, DepartureFormatter.statusTone(train(etd = "14:05")))
        assertEquals(DepartureFormatter.Tone.Bad, DepartureFormatter.statusTone(train(etd = "Delayed")))
        assertEquals(DepartureFormatter.Tone.Bad, DepartureFormatter.statusTone(train(etd = "Cancelled", cancelled = true)))
    }

    @Test
    fun `summary can show minutes to go`() {
        val trains = listOf(train("14:02"), train("14:10", "14:13", "Lewes", null), train("14:15", "Cancelled", cancelled = true))
        assertEquals(
            "2 min Victoria P3 · 13 min Lewes +3 · 14:15 Victoria ✕",
            DepartureFormatter.summaryParts(trains, countdownAt = "14:00").joinToString("") { it.first },
        )
    }
}
