package uk.dotboard.data

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class StationRepositoryTest {

    private val sampleCsv = """
        crs,name,lat,lon
        BTN,Brighton,50.829005,-0.14128
        LRB,London Road (Brighton),50.836683,-0.136417
        HOV,Hove,50.835231,-0.170758
        "KGX","London Kings Cross",51.530883,-0.122926
        BAD,not a number,abc,0
    """.trimIndent()

    @Test
    fun `parses rows, skips header and malformed lines, handles quotes`() = runTest {
        val repo = StationRepository({ sampleCsv.byteInputStream() }, StandardTestDispatcher(testScheduler))
        val all = repo.all()
        assertEquals(listOf("BTN", "LRB", "HOV", "KGX"), all.map { it.crs })
        assertEquals("London Road (Brighton)", all[1].name)
        assertEquals("London Kings Cross", all[3].name)
    }

    @Test
    fun `nearest orders by distance and limits to n`() = runTest {
        val repo = StationRepository({ sampleCsv.byteInputStream() }, StandardTestDispatcher(testScheduler))
        // Brighton clock tower
        val result = repo.nearest(50.8247, -0.1426, 2)
        assertEquals(listOf("BTN", "LRB"), result.map { it.crs })
    }

    @Test
    fun `nearest with n larger than list returns everything, n of zero returns nothing`() = runTest {
        val repo = StationRepository({ sampleCsv.byteInputStream() }, StandardTestDispatcher(testScheduler))
        assertEquals(4, repo.nearest(51.5, -0.1, 50).size)
        assertTrue(repo.nearest(51.5, -0.1, 0).isEmpty())
    }

    @Test
    fun `byCrs is case insensitive`() = runTest {
        val repo = StationRepository({ sampleCsv.byteInputStream() }, StandardTestDispatcher(testScheduler))
        assertEquals("Hove", repo.byCrs("hov")?.name)
        assertNull(repo.byCrs("ZZZ"))
    }

    @Test
    fun `csv is only read once`() = runTest {
        var opens = 0
        val repo = StationRepository({ opens++; sampleCsv.byteInputStream() }, StandardTestDispatcher(testScheduler))
        repo.all(); repo.nearest(50.8, -0.1, 3); repo.byCrs("BTN")
        assertEquals(1, opens)
    }

    @Test
    fun `search ranks exact CRS, then name prefix, then word prefix, then substring`() = runTest {
        val repo = StationRepository({ sampleCsv.byteInputStream() }, StandardTestDispatcher(testScheduler))
        assertEquals(listOf("HOV"), repo.search("hov").map { it.crs })
        // "Brighton" (name prefix) before "London Road (Brighton)" (word prefix)
        assertEquals(listOf("BTN", "LRB"), repo.search("brig").map { it.crs })
        assertEquals(listOf("KGX", "LRB"), repo.search("london").map { it.crs })
        assertEquals(listOf("KGX"), repo.search("ings cr").map { it.crs })
        assertTrue(repo.search("   ").isEmpty())
        assertEquals(1, repo.search("o", limit = 1).size)
    }

    @Test
    fun `search on bundled csv ignores apostrophes and finds by CRS`() = runTest {
        val repo = StationRepository({ File("src/main/assets/stations.csv").inputStream() }, StandardTestDispatcher(testScheduler))
        assertEquals("KGX", repo.search("king's cross").first().crs)
        assertEquals("Brighton", repo.search("BTN").first().name)
    }

    @Test
    fun `bundled stations csv gives expected nearest stations`() = runTest {
        // Unit tests run with the module directory (app/) as working dir.
        val csv = File("src/main/assets/stations.csv")
        val repo = StationRepository({ csv.inputStream() }, StandardTestDispatcher(testScheduler))

        assertTrue("expected ~2,600 stations", repo.all().size in 2_500..2_800)
        assertEquals(
            listOf("BTN", "LRB", "HOV", "PRP", "MCB"),
            repo.nearest(50.8247, -0.1426, 5).map { it.crs }, // Brighton clock tower
        )
        assertEquals(
            listOf("KGX", "STP"),
            repo.nearest(51.5320, -0.1240, 2).map { it.crs }, // King's Cross concourse
        )
        assertEquals(
            listOf("EDB", "HYM"),
            repo.nearest(55.9486, -3.1999, 2).map { it.crs }, // Edinburgh Castle
        )
    }

    @Test
    fun `bundled csv leaves out codes Darwin can't serve`() = runTest {
        val repo = StationRepository({ File("src/main/assets/stations.csv").inputStream() }, StandardTestDispatcher(testScheduler))
        // Duplicate low-level / Elizabeth line codes (see build_stations.py EXCLUDE).
        for (crs in listOf("SPL", "GCL", "LVL", "PDX", "LSX")) {
            assertEquals("$crs should be excluded", null, repo.byCrs(crs))
        }
        // Reserved-name codes stay: the proxy builds their boards from neighbouring stations.
        for (crs in listOf("BIN", "CON", "PRN")) {
            assertTrue("$crs should be listed", repo.byCrs(crs) != null)
        }
        // St Pancras is still there once, under its main code.
        assertEquals(listOf("STP"), repo.nearest(51.5322, -0.1273, 1).map { it.crs }) // St Pancras LL entrance
    }
}

class GeoTest {
    @Test
    fun `haversine distance matches known value`() {
        // London Kings Cross -> Edinburgh Waverley is ~534 km as the crow flies.
        val d = Geo.distanceMetres(51.530883, -0.122926, 55.952393, -3.188228)
        assertEquals(534_000.0, d, 3_000.0)
        assertEquals(0.0, Geo.distanceMetres(50.0, -1.0, 50.0, -1.0), 1e-9)
    }

    @Test
    fun `metres to miles`() {
        assertEquals(1.0, Geo.metresToMiles(1_609.344), 1e-9)
    }
}
