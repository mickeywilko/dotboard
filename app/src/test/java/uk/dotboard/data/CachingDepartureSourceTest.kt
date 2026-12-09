package uk.dotboard.data

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import uk.dotboard.data.model.ServiceDetail
import uk.dotboard.data.model.StationBoard

/** Records which CRS codes were requested; [failing] codes are omitted from results. */
class FakeDepartureSource(var failing: Set<String> = emptySet()) : DepartureSource {
    val calls = mutableListOf<List<String>>()

    override suspend fun departures(crs: List<String>, rows: Int): Map<String, StationBoard> {
        calls += crs
        return crs.filter { it !in failing }.associateWith { StationBoard(it, "Station $it", emptyList()) }
    }

    val serviceCalls = mutableListOf<String>()

    override suspend fun serviceDetails(serviceId: String): ServiceDetail {
        serviceCalls += serviceId
        if (serviceId in failing) throw DepartureException("failed")
        return ServiceDetail("Station", "XXX", "Op", null, null, null, false, null, null, emptyList(), emptyList())
    }
}

class CachingDepartureSourceTest {
    private var now = 0L
    private val fake = FakeDepartureSource()
    private val cached = CachingDepartureSource(fake, ttlMillis = 30_000, clock = { now })

    @Test
    fun `serves from cache within 30 s and only fetches missing stations`() = runTest {
        cached.departures(listOf("BTN", "LWS"))
        now = 29_999
        val result = cached.departures(listOf("btn", "HOV"))

        assertEquals(setOf("BTN", "HOV"), result.keys)
        assertEquals(listOf(listOf("BTN", "LWS"), listOf("HOV")), fake.calls)
    }

    @Test
    fun `refetches after expiry and after invalidate`() = runTest {
        cached.departures(listOf("BTN"))
        now = 30_000
        cached.departures(listOf("BTN"))
        cached.invalidate()
        cached.departures(listOf("BTN"))
        assertEquals(3, fake.calls.size)
    }

    @Test
    fun `failed stations are not cached`() = runTest {
        fake.failing = setOf("BAD")
        assertEquals(setOf("BTN"), cached.departures(listOf("BTN", "BAD")).keys)
        fake.failing = emptySet()
        assertEquals(setOf("BTN", "BAD"), cached.departures(listOf("BTN", "BAD")).keys)
        assertEquals(listOf(listOf("BTN", "BAD"), listOf("BAD")), fake.calls)
    }

    @Test
    fun `service details are cached for 2 minutes, failures and invalidate are not`() = runTest {
        cached.serviceDetails("A")
        now = 119_999
        cached.serviceDetails("A")
        assertEquals(listOf("A"), fake.serviceCalls)

        now = 120_000
        cached.serviceDetails("A")
        cached.invalidate()
        cached.serviceDetails("A")
        assertEquals(3, fake.serviceCalls.size)

        fake.failing = setOf("B")
        repeat(2) { runCatching { cached.serviceDetails("B") } }
        assertEquals(2, fake.serviceCalls.count { it == "B" })
    }
}
