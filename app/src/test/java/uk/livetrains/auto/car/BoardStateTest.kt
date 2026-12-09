package uk.livetrains.auto.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import uk.livetrains.auto.car.BoardState.Companion.afterBuild
import uk.livetrains.auto.car.BoardState.Companion.beforeBuild
import uk.livetrains.auto.data.model.Station
import uk.livetrains.auto.data.model.StationBoard
import uk.livetrains.auto.domain.DisplayBoard

class BoardStateTest {

    private fun row(crs: String, available: Boolean = true) = DisplayBoard(
        station = Station(crs, crs, 0.0, 0.0),
        isFavourite = false,
        distanceMetres = null,
        board = if (available) StationBoard(crs, crs, emptyList()) else null,
    )

    @Test
    fun `waiting for first fix shows loading, then a message after the timeout`() {
        assertEquals(BoardState.Loading, beforeBuild(permitted = true, hasLocation = false, favouritesShown = false, locationTimedOut = false))
        assertEquals(
            BoardState.Message(BoardState.MSG_WAITING_FOR_LOCATION),
            beforeBuild(permitted = true, hasLocation = false, favouritesShown = false, locationTimedOut = true),
        )
    }

    @Test
    fun `builds straight away when there is a fix, favourites to show, or no permission`() {
        assertNull(beforeBuild(permitted = true, hasLocation = true, favouritesShown = false, locationTimedOut = false))
        assertNull(beforeBuild(permitted = true, hasLocation = false, favouritesShown = true, locationTimedOut = false))
        assertNull(beforeBuild(permitted = false, hasLocation = false, favouritesShown = false, locationTimedOut = false))
    }

    @Test
    fun `titles say why only favourites are shown`() {
        val rows = listOf(row("BTN"))
        assertEquals(BoardState.Content(BoardState.TITLE_NEARBY, rows), afterBuild(rows, true, hasLocation = true, online = true))
        assertEquals(BoardState.Content(BoardState.TITLE_FINDING_LOCATION, rows), afterBuild(rows, true, hasLocation = false, online = true))
        assertEquals(BoardState.Content(BoardState.TITLE_LOCATION_OFF, rows), afterBuild(rows, false, hasLocation = false, online = true))
    }

    @Test
    fun `empty and failed results give the right message`() {
        assertEquals(BoardState.Message(BoardState.MSG_LOCATION_OFF), afterBuild(emptyList(), false, false, true))
        assertEquals(BoardState.Message(BoardState.MSG_WAITING_FOR_LOCATION), afterBuild(emptyList(), true, false, true))
        assertEquals(BoardState.Message(BoardState.MSG_NO_STATIONS), afterBuild(emptyList(), true, true, true))

        val allFailed = listOf(row("A", available = false), row("B", available = false))
        assertEquals(BoardState.Message(BoardState.MSG_OFFLINE), afterBuild(allFailed, true, true, online = false))
        assertEquals(BoardState.Message(BoardState.MSG_UNAVAILABLE), afterBuild(allFailed, true, true, online = true))

        val someFailed = listOf(row("A"), row("B", available = false))
        assertEquals(BoardState.Content(BoardState.TITLE_NEARBY, someFailed), afterBuild(someFailed, true, true, online = false))
    }
}
