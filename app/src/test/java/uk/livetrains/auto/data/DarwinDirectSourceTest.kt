package uk.livetrains.auto.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Collections

class DarwinDirectSourceTest {

    private val board = javaClass.classLoader!!.getResource("departures_BTN.json")!!.readText()
    private val details = javaClass.classLoader!!.getResource("service_details.json")!!.readText()
    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    private val departures = RdmEndpoint("https://rdm.example/dep/LDBWS/api/20220120", "dep-key")
    private val service = RdmEndpoint("https://rdm.example/svc/LDBWS/api/20220120", "svc-key")

    private val requests = Collections.synchronizedList(mutableListOf<io.ktor.client.request.HttpRequestData>())

    private fun source(handler: (String) -> Pair<HttpStatusCode, String>) = DarwinDirectSource(
        client = HttpClient(MockEngine { req ->
            requests += req
            val (status, body) = handler(req.url.encodedPath)
            respond(body, status, json)
        }),
        departures = departures,
        service = service,
    )

    @Test
    fun `fetches boards in parallel with the departures key and row count`() = runTest {
        val src = source { HttpStatusCode.OK to board }

        val result = src.departures(listOf("BTN", "lws", "BTN"), rows = 3)

        assertEquals(setOf("BTN", "LWS"), result.keys) // deduped, upper-cased
        assertEquals(2, requests.size)
        val req = requests.first { it.url.encodedPath.endsWith("/BTN") }
        assertEquals("/dep/LDBWS/api/20220120/GetDepartureBoard/BTN", req.url.encodedPath)
        assertEquals("3", req.url.parameters["numRows"])
        assertEquals("dep-key", req.headers["x-apikey"])
    }

    @Test
    fun `one failing station does not break the others`() = runTest {
        val src = source { path ->
            when {
                path.endsWith("/BAD") -> HttpStatusCode.InternalServerError to "oops"
                path.endsWith("/JNK") -> HttpStatusCode.OK to "not json"
                else -> HttpStatusCode.OK to board
            }
        }
        val result = src.departures(listOf("BTN", "BAD", "JNK"))
        assertEquals(setOf("BTN"), result.keys)
    }

    @Test
    fun `service details use the service key and encode the id`() = runTest {
        val src = source { HttpStatusCode.OK to details }

        val detail = src.serviceDetails("11497765BRGHTN__")

        assertEquals(3, detail.subsequentCallingPoints.size)
        val req = requests.single()
        assertEquals("/svc/LDBWS/api/20220120/GetServiceDetails/11497765BRGHTN__", req.url.encodedPath)
        assertEquals("svc-key", req.headers["x-apikey"])
    }

    @Test
    fun `service details failure throws DepartureException`() = runTest {
        val src = source { HttpStatusCode.Forbidden to "" }
        try {
            src.serviceDetails("X")
            fail("expected DepartureException")
        } catch (e: DepartureException) {
            assertTrue(e.message!!.contains("403"))
        }
    }
}
