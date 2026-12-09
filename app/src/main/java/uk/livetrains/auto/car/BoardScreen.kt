@file:Suppress("DEPRECATION") // ListTemplate title/action-strip setters: kept so the app runs on Car API level 1 hosts.

package uk.livetrains.auto.car

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarIcon
import androidx.core.graphics.drawable.IconCompat
import uk.livetrains.auto.R
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.versioning.CarAppApiLevels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import uk.livetrains.auto.appContainer
import uk.livetrains.auto.data.Geo
import uk.livetrains.auto.data.Settings
import uk.livetrains.auto.domain.DepartureFormatter
import uk.livetrains.auto.domain.DisplayBoard
import uk.livetrains.auto.domain.LatLon

private sealed interface BoardState {
    data object Loading : BoardState
    data class Content(val rows: List<DisplayBoard>, val locationOff: Boolean) : BoardState
    data class Message(val text: String) : BoardState
}

/**
 * Main car screen: one row per station (favourites first, then nearest).
 *
 * Always renders a ListTemplate (loading, content and error states alike), so refreshes
 * via invalidate() are template "refreshes" and don't use up the host's step quota.
 * Data is only polled while the screen is STARTED.
 */
class BoardScreen(carContext: CarContext) : Screen(carContext) {

    private val app = carContext.appContainer
    private var state: BoardState = BoardState.Loading
    private var showFavourites = true
    private val manualRefresh = MutableStateFlow(0)

    init {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                val permitted = app.location.hasPermission() // re-checked every time the screen starts
                val locations: Flow<LatLon?> =
                    if (permitted) {
                        app.location.updates()
                            // Only rebuild when we've moved more than 500 m since the last location used.
                            .distinctUntilChanged { old, new -> Geo.distanceMetres(old.lat, old.lon, new.lat, new.lon) < 500 }
                            .onStart<LatLon?> { emit(null) }
                    } else {
                        flowOf(null)
                    }

                combine(app.settings.settings, locations, ticker(AUTO_REFRESH_MILLIS), manualRefresh) { s, loc, _, _ -> s to loc }
                    .collectLatest { (settings, location) -> load(settings, location, permitted) }
            }
        }
    }

    private suspend fun load(settings: Settings, location: LatLon?, permitted: Boolean) {
        showFavourites = settings.showFavourites
        val favouritesShown = settings.showFavourites && settings.favourites.isNotEmpty()
        if (permitted && location == null && !favouritesShown) {
            update(BoardState.Loading) // waiting for the first fix
            return
        }
        val rows = try {
            app.boardBuilder.build(location, settings, maxRows())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
        update(
            when {
                rows.isEmpty() && !permitted -> BoardState.Message(
                    "Location is off. Open UK Live Trains on your phone and allow location, " +
                        "or add favourite stations there.",
                )
                rows.isEmpty() -> BoardState.Message("No stations found.")
                rows.none { it.isAvailable } && !isOnline() -> BoardState.Message("No network connection. Departures will update when you're back online.")
                rows.none { it.isAvailable } -> BoardState.Message("Departures are unavailable right now. Try Refresh.")
                else -> BoardState.Content(rows, locationOff = !permitted)
            },
        )
    }

    private fun update(newState: BoardState) {
        state = newState
        invalidate()
    }

    override fun onGetTemplate(): Template {
        val builder = ListTemplate.Builder()
            .setHeaderAction(Action.APP_ICON)
            .setActionStrip(actionStrip())

        when (val s = state) {
            BoardState.Loading -> builder.setTitle("Trains").setLoading(true)
            is BoardState.Message -> builder.setTitle("Trains")
                .setSingleList(ItemList.Builder().setNoItemsMessage(s.text).build())
            is BoardState.Content -> {
                builder.setTitle(if (s.locationOff) "Favourites (location off)" else "Nearby trains")
                val list = ItemList.Builder()
                s.rows.forEach { list.addItem(stationRow(it)) }
                builder.setSingleList(list.build())
            }
        }
        return builder.build()
    }

    private fun stationRow(row: DisplayBoard): Row {
        val title = buildString {
            append(row.station.name)
            if (row.isFavourite) append(' ').append(DepartureFormatter.FAVOURITE_MARK)
            row.distanceMetres?.let { append(" · ").append(DepartureFormatter.distance(it)) }
        }
        val builder = Row.Builder().setTitle(title)
        val board = row.board
        when {
            board == null -> builder.addText("Unavailable")
            board.trains.isEmpty() -> builder.addText("No departures in the next 2 hours")
            else -> {
                // Two text lines: first two trains, then the third.
                builder.addText(DepartureFormatter.summary(board.trains.take(2)))
                if (board.trains.size > 2) builder.addText(DepartureFormatter.summary(board.trains.drop(2)))
            }
        }
        builder.setOnClickListener { screenManager.push(StationDetailScreen(carContext, row)) }
        return builder.build()
    }

    // Hosts allow at most one titled action in an action strip, so both actions are icon-only.
    private fun actionStrip(): ActionStrip = ActionStrip.Builder()
        .addAction(
            Action.Builder()
                .setIcon(icon(if (showFavourites) R.drawable.ic_star else R.drawable.ic_star_outline))
                .setOnClickListener {
                    lifecycleScope.launch {
                        val shown = app.settings.toggleShowFavourites()
                        CarToast.makeText(carContext, if (shown) "Favourites shown" else "Favourites hidden", CarToast.LENGTH_SHORT).show()
                    }
                }
                .build(),
        )
        .addAction(
            Action.Builder()
                .setIcon(icon(R.drawable.ic_refresh))
                .setOnClickListener {
                    lifecycleScope.launch {
                        app.departures.invalidate()
                        manualRefresh.value++
                    }
                }
                .build(),
        )
        .build()

    private fun icon(res: Int): CarIcon =
        CarIcon.Builder(IconCompat.createWithResource(carContext, res)).build()

    /** The host's limit on list rows; favourites are first, so they survive truncation. */
    private fun maxRows(): Int =
        if (carContext.carAppApiLevel >= CarAppApiLevels.LEVEL_2) {
            carContext.getCarService(ConstraintManager::class.java)
                .getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)
        } else {
            DEFAULT_ROW_LIMIT
        }

    private fun isOnline(): Boolean {
        val cm = carContext.getSystemService(ConnectivityManager::class.java) ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun ticker(periodMillis: Long): Flow<Unit> = flow {
        while (true) {
            emit(Unit)
            delay(periodMillis)
        }
    }

    private companion object {
        const val AUTO_REFRESH_MILLIS = 60_000L
        const val DEFAULT_ROW_LIMIT = 6
    }
}
