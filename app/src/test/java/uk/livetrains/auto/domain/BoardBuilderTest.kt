package uk.livetrains.auto.domain

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import uk.livetrains.auto.data.FakeDepartureSource
import uk.livetrains.auto.data.Settings
import uk.livetrains.auto.data.StationRepository
import uk.livetrains.auto.data.model.Station

class BoardBuilderTest {

    // Brighton area plus two distant favourites.
    private val csv = """
        crs,name,lat,lon
        BTN,Brighton,50.829005,-0.14128
        LRB,London Road (Brighton),50.836683,-0.136417
        HOV,Hove,50.835231,-0.170758
        PRP,Preston Park,50.845934,-0.155232
        MCB,Moulsecoomb,50.846593,-0.118803
        FMR,Falmer,50.862171,-0.087501
        KGX,London Kings Cross,51.530883,-0.122926
        EDB,Edinburgh,55.952393,-3.188228
    """.trimIndent()

    private val brighton = LatLon(50.8247, -0.1426) // clock tower
    private val fake = FakeDepartureSource()

    private fun builder(scope: kotlinx.coroutines.test.TestScope) = BoardBuilder(
        stations = StationRepository({ csv.byteInputStream() }, StandardTestDispatcher(scope.testScheduler)),
        source = fake,
        nearestCount = 5,
    )

    private fun List<DisplayBoard>.codes() = map { it.station.crs }

    @Test
    fun `no favourites shows the 5 nearest, nearest first`() = runTest {
        val rows = builder(this).build(brighton, Settings())
        assertEquals(listOf("BTN", "LRB", "HOV", "PRP", "MCB"), rows.codes())
        assertTrue(rows.none { it.isFavourite })
        assertEquals(488.0, rows[0].distanceMetres!!, 20.0)
    }

    @Test
    fun `favourites come first regardless of distance, then nearest`() = runTest {
        val rows = builder(this).build(brighton, Settings(favourites = setOf("EDB", "KGX")))
        // Favourites ordered by distance: KGX (~78 km) before EDB.
        assertEquals(listOf("KGX", "EDB", "BTN", "LRB", "HOV", "PRP", "MCB"), rows.codes())
        assertEquals(listOf(true, true, false, false, false, false, false), rows.map { it.isFavourite })
    }

    @Test
    fun `a favourite that is also nearby is not duplicated`() = runTest {
        val rows = builder(this).build(brighton, Settings(favourites = setOf("HOV", "KGX")))
        assertEquals(listOf("HOV", "KGX", "BTN", "LRB", "PRP", "MCB"), rows.codes())
        assertEquals(rows.codes().distinct(), rows.codes())
    }

    @Test
    fun `hiding favourites shows only nearest but keeps the star on nearby favourites`() = runTest {
        val rows = builder(this).build(brighton, Settings(favourites = setOf("HOV", "KGX"), showFavourites = false))
        assertEquals(listOf("BTN", "LRB", "HOV", "PRP", "MCB"), rows.codes())
        assertTrue(rows.single { it.station.crs == "HOV" }.isFavourite)
    }

    @Test
    fun `row limit truncates nearest before favourites and skips fetching dropped rows`() = runTest {
        val rows = builder(this).build(brighton, Settings(favourites = setOf("EDB", "KGX")), maxRows = 3)
        assertEquals(listOf("KGX", "EDB", "BTN"), rows.codes())
        assertEquals(listOf(listOf("KGX", "EDB", "BTN")), fake.calls)
    }

    @Test
    fun `failed station shows as unavailable without affecting others`() = runTest {
        fake.failing = setOf("LRB")
        val rows = builder(this).build(brighton, Settings())
        assertFalse(rows.single { it.station.crs == "LRB" }.isAvailable)
        assertNull(rows.single { it.station.crs == "LRB" }.board)
        assertTrue(rows.filter { it.station.crs != "LRB" }.all { it.isAvailable })
    }

    @Test
    fun `unknown location shows favourites only, alphabetically, without distance`() = runTest {
        val rows = builder(this).build(null, Settings(favourites = setOf("KGX", "EDB", "ZZZ")))
        assertEquals(listOf("EDB", "KGX"), rows.codes()) // unknown CRS ZZZ skipped
        assertNull(rows[0].distanceMetres)

        assertTrue(builder(this).build(null, Settings()).isEmpty())
    }

    @Test
    fun `selectStations matches the brief's formula`() {
        fun s(crs: String) = Station(crs, crs, 0.0, 0.0)
        val nearest = listOf(s("A"), s("B"), s("C"))
        val favourites = listOf(s("C"), s("X"))
        val loc = LatLon(0.0, 0.0)
        assertEquals(
            listOf("C", "X", "A", "B"),
            BoardBuilder.selectStations(nearest, favourites, true, loc).map { it.crs },
        )
        assertEquals(listOf("A", "B", "C"), BoardBuilder.selectStations(nearest, favourites, false, loc).map { it.crs })
        assertNotNull(BoardBuilder.selectStations(emptyList(), emptyList(), true, null))
    }
}
