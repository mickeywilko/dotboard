@file:Suppress("DEPRECATION") // ListTemplate title/action-strip setters: kept so the app runs on Car API level 1 hosts.

package uk.dotboard.car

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
import uk.dotboard.R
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
import uk.dotboard.appContainer
import uk.dotboard.data.Geo
import uk.dotboard.data.Settings
import uk.dotboard.domain.DepartureFormatter
import uk.dotboard.domain.DisplayBoard
import uk.dotboard.domain.LatLon
import java.time.LocalTime
import java.time.format.DateTimeFormatter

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
    private var showCountdown = false
    private val locationTimedOut = MutableStateFlow(false)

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

                // If no fix arrives in time, say so rather than showing "loading" forever.
                locationTimedOut.value = false
                launch {
                    delay(LOCATION_TIMEOUT_MILLIS)
                    locationTimedOut.value = true
                }

                combine(
                    app.settings.settings, locations, ticker(AUTO_REFRESH_MILLIS), locationTimedOut,
                ) { s, loc, _, timedOut -> Triple(s, loc, timedOut) }
                    .collectLatest { (settings, location, timedOut) -> load(settings, location, permitted, timedOut) }
            }
        }
    }

    private suspend fun load(settings: Settings, location: LatLon?, permitted: Boolean, locationTimedOut: Boolean) {
        showFavourites = settings.showFavourites
        showCountdown = settings.showCountdown
        val favouritesShown = settings.showFavourites && settings.favourites.isNotEmpty()
        BoardState.beforeBuild(permitted, location != null, favouritesShown, locationTimedOut)?.let {
            update(it)
            return
        }
        val rows = try {
            app.boardBuilder.build(location, settings, maxRows())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
        update(BoardState.afterBuild(rows, permitted, hasLocation = location != null, online = isOnline()))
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
            BoardState.Loading -> builder.setTitle("Dotboard").setLoading(true)
            is BoardState.Message -> builder.setTitle("Dotboard")
                .setSingleList(ItemList.Builder().setNoItemsMessage(s.text).build())
            is BoardState.Content -> {
                builder.setTitle(s.title)
                val list = ItemList.Builder()
                s.rows.forEach { list.addItem(stationRow(it)) }
                builder.setSingleList(list.build())
            }
        }
        return builder.build()
    }

    /** "HH:MM" now when minutes to go are on (the phone's clock setting), else null. */
    private fun countdownAt(): String? = if (showCountdown) LocalTime.now().format(HH_MM) else null

    private fun stationRow(row: DisplayBoard): Row {
        val countdownAt = countdownAt()
        val title = buildString {
            append(row.station.name)
            if (row.isFavourite) append(' ').append(DepartureFormatter.FAVOURITE_MARK)
            row.distanceMetres?.let { append(" · ").append(DepartureFormatter.distance(it)) }
        }
        val builder = Row.Builder().setTitle(title)
        val board = row.board
        when {
            board == null -> builder.addText(toned("Unavailable", DepartureFormatter.Tone.Bad))
            board.trains.isEmpty() -> builder.addText("No departures in the next 2 hours")
            else -> {
                // Two text lines: first two trains, then the third.
                builder.addText(DepartureFormatter.summaryParts(board.trains.take(2), countdownAt).toCarText())
                if (board.trains.size > 2) builder.addText(DepartureFormatter.summaryParts(board.trains.drop(2), countdownAt).toCarText())
            }
        }
        builder.setOnClickListener { screenManager.push(StationDetailScreen(carContext, row, countdownAt)) }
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
            // Android Auto allows two header buttons; this took the place of refresh, as the board
            // already refreshes every minute and when you move.
            Action.Builder()
                .setIcon(icon(if (showCountdown) R.drawable.ic_clock_filled else R.drawable.ic_clock))
                .setOnClickListener {
                    lifecycleScope.launch {
                        val on = !app.settings.current().showCountdown
                        app.settings.setShowCountdown(on)
                        CarToast.makeText(carContext, if (on) "Showing minutes to go" else "Showing departure times", CarToast.LENGTH_SHORT).show()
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
        private val HH_MM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
        const val LOCATION_TIMEOUT_MILLIS = 15_000L
        const val DEFAULT_ROW_LIMIT = 6
    }
}
