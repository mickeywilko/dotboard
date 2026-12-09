package uk.livetrains.auto.data.darwin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Parses real responses saved by scripts/test_api.py --save. */
class DarwinMapperTest {

    private fun resource(name: String): String =
        requireNotNull(javaClass.classLoader!!.getResource(name)) { "missing test resource $name" }.readText()

    @Test
    fun `parses real Brighton departure board`() {
        val board = DarwinMapper.parseBoard(resource("departures_BTN.json"), "btn")

        assertEquals("BTN", board.crs)
        assertEquals("Brighton", board.name)
        assertEquals(3, board.trains.size)

        val victoria = board.trains[0]
        assertEquals("11497765BRGHTN__", victoria.serviceId)
        assertEquals("14:39", victoria.scheduled)
        assertEquals("On time", victoria.expected)
        assertEquals("6", victoria.platform)
        assertEquals("Gatwick Express", victoria.operator)
        assertEquals("London Victoria", victoria.destination)
        assertEquals("via Gatwick Airport", victoria.via)
        assertFalse(victoria.isCancelled)

        val cambridge = board.trains[2]
        assertTrue(cambridge.isCancelled)
        assertEquals("Cancelled", cambridge.expected)
        assertNull("platform is absent from JSON when unknown", cambridge.platform)
        assertTrue(cambridge.cancelReason!!.startsWith("This service has been cancelled"))
    }

    @Test
    fun `NRCC messages are converted to plain text`() {
        val board = DarwinMapper.parseBoard(resource("departures_BTN.json"), "BTN")
        assertEquals(2, board.messages.size)
        val msg = board.messages[0]
        assertTrue(msg, msg.startsWith("Southern services between Fareham and Southampton Central"))
        assertFalse(msg, msg.contains("<") || msg.contains("&nbsp;"))
        assertTrue(msg, msg.endsWith("in the Disruptions area of the National Rail website."))
    }

    @Test
    fun `parses real service details`() {
        val detail = DarwinMapper.parseServiceDetails(resource("service_details.json"))
        assertEquals("Brighton", detail.stationName)
        assertEquals("Gatwick Express", detail.operator)
        assertEquals("6", detail.platform)
        assertEquals("14:39", detail.scheduled)
        assertEquals("On time", detail.expected) // from atd once departed
        assertTrue(detail.previousCallingPoints.isEmpty())
        assertEquals(
            listOf("Haywards Heath", "Gatwick Airport", "London Victoria"),
            detail.subsequentCallingPoints.map { it.name },
        )
        val last = detail.subsequentCallingPoints.last()
        assertEquals("VIC", last.crs)
        assertEquals("15:41", last.scheduled)
        assertEquals("On time", last.expected)
        assertFalse(last.hasDeparted)
    }

    @Test
    fun `handles delays, empty boards, passed calling points and unknown fields`() {
        val board = DarwinMapper.parseBoard(
            """
            {"locationName":"Lewes","crs":"LWS","someNewField":{"x":1},
             "trainServices":[{"serviceID":"A1","std":"14:10","etd":"14:13","platform":"2",
               "operator":"Southern","destination":[{"locationName":"Seaford"}],
               "delayReason":"This train has been delayed by a signalling problem"},
               {"std":"14:20","etd":"On time"}]}
            """.trimIndent(),
            "LWS",
        )
        assertEquals(1, board.trains.size) // service without an ID is dropped
        assertEquals("14:13", board.trains[0].expected)
        assertEquals("Seaford", board.trains[0].destination)
        assertTrue(board.trains[0].delayReason!!.contains("signalling"))

        val empty = DarwinMapper.parseBoard("""{"locationName":"Quiet","crs":"QQQ"}""", "QQQ")
        assertTrue(empty.trains.isEmpty())
        assertTrue(empty.messages.isEmpty())

        val detail = DarwinMapper.parseServiceDetails(
            """
            {"locationName":"Lewes","crs":"LWS","std":"14:10","etd":"Delayed",
             "previousCallingPoints":[{"callingPoint":[{"locationName":"Brighton","crs":"BTN","st":"13:55","at":"13:58"}]}],
             "subsequentCallingPoints":[{"callingPoint":[{"locationName":"Seaford","crs":"SEF","st":"14:30","et":"Cancelled","isCancelled":true}]}]}
            """.trimIndent(),
        )
        assertEquals("Delayed", detail.expected)
        assertTrue(detail.previousCallingPoints.single().hasDeparted)
        assertEquals("13:58", detail.previousCallingPoints.single().expected)
        assertTrue(detail.subsequentCallingPoints.single().isCancelled)
    }

    @Test
    fun `divided train lists both destinations`() {
        val board = DarwinMapper.parseBoard(
            """{"crs":"HHE","trainServices":[{"serviceID":"X","std":"10:00","etd":"On time",
               "destination":[{"locationName":"Littlehampton"},{"locationName":"Eastbourne"}]}]}""",
            "HHE",
        )
        assertEquals("Littlehampton & Eastbourne", board.trains.single().destination)
    }

    @Test
    fun `htmlToText strips tags and entities`() {
        assertEquals(
            "Disruption between A and B. See National Rail website.",
            DarwinMapper.htmlToText("Disruption&nbsp;between A&nbsp;and B. See <a href=\"x\">National Rail website</a>."),
        )
        assertEquals("Line one Line two", DarwinMapper.htmlToText("Line one<br/>Line two"))
    }
}
