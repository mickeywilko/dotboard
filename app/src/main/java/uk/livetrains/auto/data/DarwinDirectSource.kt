package uk.livetrains.auto.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.URLBuilder
import io.ktor.http.appendPathSegments
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import uk.livetrains.auto.BuildConfig
import uk.livetrains.auto.data.darwin.DarwinMapper
import uk.livetrains.auto.data.model.ServiceDetail
import uk.livetrains.auto.data.model.StationBoard

/** Base URL + consumer key for one Rail Data Marketplace subscription. */
data class RdmEndpoint(val baseUrl: String, val apiKey: String) {
    val isConfigured: Boolean get() = baseUrl.isNotBlank() && apiKey.isNotBlank()
}

/**
 * Calls Darwin LDBWS directly via the Rail Data Marketplace. Each product
 * (departures, service details) has its own base URL and key.
 */
class DarwinDirectSource(
    private val client: HttpClient,
    private val departures: RdmEndpoint,
    private val service: RdmEndpoint,
    private val apiKeyHeader: String = "x-apikey",
) : DepartureSource {

    override suspend fun departures(crs: List<String>, rows: Int): Map<String, StationBoard> = coroutineScope {
        crs.map { it.uppercase() }.distinct()
            .map { code -> async { code to fetchBoardOrNull(code, rows) } }
            .awaitAll()
            .mapNotNull { (code, board) -> board?.let { code to it } }
            .toMap()
    }

    private suspend fun fetchBoardOrNull(crs: String, rows: Int): StationBoard? = try {
        fetchBoard(crs, rows)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null // Reported to the UI as "Unavailable" for this station only.
    }

    private suspend fun fetchBoard(crs: String, rows: Int): StationBoard {
        val url = URLBuilder(departures.baseUrl).appendPathSegments("GetDepartureBoard", crs).buildString()
        val response = client.get(url) {
            header(apiKeyHeader, departures.apiKey)
            parameter("numRows", rows)
        }
        return DarwinMapper.parseBoard(response.okBody(), crs)
    }

    override suspend fun serviceDetails(serviceId: String): ServiceDetail {
        try {
            val url = URLBuilder(service.baseUrl).appendPathSegments("GetServiceDetails", serviceId).buildString()
            val response = client.get(url) { header(apiKeyHeader, service.apiKey) }
            return DarwinMapper.parseServiceDetails(response.okBody())
        } catch (e: CancellationException) {
            throw e
        } catch (e: DepartureException) {
            throw e
        } catch (e: Exception) {
            throw DepartureException("Couldn't load service details", e)
        }
    }

    private suspend fun HttpResponse.okBody(): String {
        if (!status.isSuccess()) throw DepartureException("HTTP ${status.value} from ${call.request.url.encodedPath}")
        return bodyAsText()
    }

    companion object {
        /** Production instance configured from BuildConfig (i.e. local.properties). */
        fun fromBuildConfig(): DarwinDirectSource = DarwinDirectSource(
            client = defaultClient(),
            departures = RdmEndpoint(BuildConfig.RDM_DEPARTURES_URL, BuildConfig.RDM_DEPARTURES_KEY),
            service = RdmEndpoint(BuildConfig.RDM_SERVICE_URL, BuildConfig.RDM_SERVICE_KEY),
        )

        fun defaultClient(): HttpClient = HttpClient(OkHttp) {
            expectSuccess = false
            install(HttpTimeout) {
                requestTimeoutMillis = 15_000
                connectTimeoutMillis = 10_000
            }
            defaultRequest {
                // The RDM gateway rejects some default client user agents.
                header(HttpHeaders.UserAgent, "uk-live-trains/${BuildConfig.VERSION_NAME}")
                header(HttpHeaders.Accept, "application/json")
            }
        }
    }
}
