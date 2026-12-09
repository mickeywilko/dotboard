@file:Suppress("DEPRECATION") // ListTemplate title setter: kept so the app runs on Car API level 1 hosts.

package uk.dotboard.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import uk.dotboard.appContainer
import uk.dotboard.data.model.StationBoard
import uk.dotboard.data.model.Train
import uk.dotboard.domain.DepartureFormatter
import uk.dotboard.domain.DisplayBoard
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * One station's departures: as many as the car's list allows, not just the main board's three.
 * Shows the main board's trains at once, then fetches a longer board, and refreshes every minute
 * while on screen. Tap a train for its calling points.
 */
class StationDetailScreen(
    carContext: CarContext,
    private val row: DisplayBoard,
    /** Titles show minutes to go instead of departure times; see [DepartureFormatter.timeText]. */
    private val showCountdown: Boolean = false,
) : Screen(carContext) {

    private var board: StationBoard? = row.board

    init {
        val app = carContext.appContainer
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    val fetched = try {
                        app.departures.departures(listOf(row.station.crs), departuresWanted())[row.station.crs]
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null
                    }
                    if (fetched != null) {
                        board = fetched
                        invalidate()
                    }
                    delay(REFRESH_MILLIS)
                }
            }
        }
    }

    /** Leave room in the host's list for the Disruption and attribution rows. */
    private fun departuresWanted(): Int = (carContext.listRowLimit() - 2).coerceIn(3, MAX_DEPARTURES)

    override fun onGetTemplate(): Template {
        val station = row.station
        val title = station.name + if (row.isFavourite) " ${DepartureFormatter.FAVOURITE_MARK}" else ""
        val list = ItemList.Builder()
        val board = board
        val countdownAt = if (showCountdown) LocalTime.now().format(HH_MM) else null

        when {
            board == null -> list.setNoItemsMessage("Departures are unavailable for ${station.name} right now. The board tries again every minute.")
            board.trains.isEmpty() -> list.setNoItemsMessage("No departures from ${station.name} in the next 2 hours.")
            else -> {
                val extras = 1 + if (board.messages.isNotEmpty()) 1 else 0
                board.trains.take((carContext.listRowLimit() - extras).coerceAtLeast(1))
                    .forEach { list.addItem(trainRow(it, countdownAt)) }
                board.messages.firstOrNull()?.let { message ->
                    list.addItem(
                        Row.Builder().setTitle("Disruption").addText(message)
                            .setOnClickListener { push("Disruption", board.messages.joinToString(separator = "\n\n")) }
                            .build(),
                    )
                }
            }
        }
        // Every row is tappable on purpose: with untappable rows at the end of the list, Android Auto
        // opens this screen scrolled down towards them instead of at the top.
        if (board != null) {
            list.addItem(Row.Builder().setTitle(ATTRIBUTION).setOnClickListener { push("Data sources", DATA_SOURCES) }.build())
        }

        return ListTemplate.Builder()
            .setTitle(title)
            .setHeaderAction(Action.BACK)
            .setSingleList(list.build())
            .build()
    }

    private fun trainRow(train: Train, countdownAt: String?): Row {
        val details = buildList {
            add(DepartureFormatter.longStatus(train) to DepartureFormatter.statusTone(train))
            train.platform?.takeUnless { DepartureFormatter.isCancelled(train) }?.let { add(" · Platform $it" to DepartureFormatter.Tone.Plain) }
            train.operator.ifBlank { null }?.let { add(" · $it" to DepartureFormatter.Tone.Plain) }
        }.toCarText()
        val reason = train.cancelReason ?: train.delayReason ?: train.via

        return Row.Builder()
            .setTitle("${DepartureFormatter.timeText(train, countdownAt)} ${train.destination}")
            .addText(details)
            .apply { reason?.let { addText(it) } }
            .setOnClickListener {
                screenManager.push(ServiceScreen(carContext, train, row.station.name))
            }
            .build()
    }

    private fun push(title: String, text: String) = screenManager.push(InfoScreen(carContext, title, text))

    companion object {
        const val ATTRIBUTION = "Powered by National Rail Enquiries"
        private const val MAX_DEPARTURES = 10
        private const val REFRESH_MILLIS = 60_000L
        private val HH_MM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
        private const val DATA_SOURCES =
            "Live departures and calling points: National Rail Enquiries (Darwin), via the Rail Data Marketplace. " +
                "Station locations: NaPTAN, Department for Transport, under the Open Government Licence v3.0. " +
                "Times may change; check station information before you travel."
    }
}
