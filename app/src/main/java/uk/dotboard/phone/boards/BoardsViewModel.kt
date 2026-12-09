package uk.dotboard.phone.boards

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import uk.dotboard.AppContainer
import uk.dotboard.car.BoardState
import uk.dotboard.data.Geo
import uk.dotboard.domain.DisplayBoard
import uk.dotboard.domain.LatLon

/** A station sign: its board plus the calling points of the first train. */
data class PhoneBoard(val display: DisplayBoard, val callingAt: String)

data class BoardsUiState(
    val loading: Boolean = true,
    val boards: List<PhoneBoard> = emptyList(),
    val message: String? = null,
)

/** Same stations and rules as the car board, refreshed every minute while the screen is visible. */
@OptIn(ExperimentalCoroutinesApi::class)
class BoardsViewModel(private val app: AppContainer) : ViewModel() {

    private val permitted = MutableStateFlow(app.location.hasPermission())
    private val refresh = MutableStateFlow(0)

    fun onPermissionChanged(granted: Boolean) { permitted.value = granted }

    /** Minutes to go instead of departure times; saved, and followed by the car board too. */
    val showCountdown: StateFlow<Boolean> = app.settings.settings.map { it.showCountdown }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun setShowCountdown(show: Boolean) {
        viewModelScope.launch { app.settings.setShowCountdown(show) }
    }

    fun refresh() {
        viewModelScope.launch {
            app.departures.invalidate()
            refresh.value++
        }
    }

    private val locations: Flow<Pair<Boolean, LatLon?>> = permitted.flatMapLatest { ok ->
        if (!ok) {
            flowOf(false to null)
        } else {
            app.location.updates()
                .distinctUntilChanged { a, b -> Geo.distanceMetres(a.lat, a.lon, b.lat, b.lon) < 500 }
                .map<LatLon, Pair<Boolean, LatLon?>> { true to it }
                .onStart { emit(true to null) }
        }
    }

    private val locationTimedOut = flow {
        emit(false)
        delay(15_000)
        emit(true)
    }

    private val ticker = flow {
        while (true) {
            emit(Unit)
            delay(60_000)
        }
    }

    val state: StateFlow<BoardsUiState> =
        combine(app.settings.settings, locations, locationTimedOut, ticker, refresh) { s, (ok, loc), timedOut, _, _ ->
            Inputs(s, ok, loc, timedOut)
        }.transformLatest { input ->
            val favouritesShown = input.settings.showFavourites && input.settings.favourites.isNotEmpty()
            when (val early = BoardState.beforeBuild(input.permitted, input.location != null, favouritesShown, input.timedOut)) {
                BoardState.Loading -> { emit(BoardsUiState(loading = true)); return@transformLatest }
                is BoardState.Message -> { emit(BoardsUiState(loading = false, message = early.text)); return@transformLatest }
                else -> Unit
            }
            val rows = try {
                app.boardBuilder.build(input.location, input.settings)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            when (val result = BoardState.afterBuild(rows, input.permitted, input.location != null, online = true)) {
                is BoardState.Message -> emit(BoardsUiState(loading = false, message = result.text))
                else -> {
                    // Show boards straight away, then add "Calling at" once service details arrive.
                    emit(BoardsUiState(loading = false, boards = rows.map { PhoneBoard(it, "") }))
                    emit(BoardsUiState(loading = false, boards = withCallingPoints(rows)))
                }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BoardsUiState())

    private suspend fun withCallingPoints(rows: List<DisplayBoard>): List<PhoneBoard> = coroutineScope {
        rows.map { row ->
            async {
                val first = row.board?.trains?.firstOrNull { !it.isCancelled }
                val text = if (first == null) {
                    ""
                } else {
                    try {
                        BoardLines.callingAt(app.departures.serviceDetails(first.serviceId).subsequentCallingPoints)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        ""
                    }
                }
                PhoneBoard(row, text)
            }
        }.awaitAll()
    }

    private data class Inputs(
        val settings: uk.dotboard.data.Settings,
        val permitted: Boolean,
        val location: LatLon?,
        val timedOut: Boolean,
    )
}
