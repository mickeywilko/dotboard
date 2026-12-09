@file:Suppress("DEPRECATION") // ListTemplate title setter: kept so the app runs on Car API level 1 hosts.

package uk.dotboard.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import uk.dotboard.data.model.Train
import uk.dotboard.domain.DepartureFormatter
import uk.dotboard.domain.DisplayBoard

/** The departures from one station in full. Tap a train for its calling points. */
class StationDetailScreen(
    carContext: CarContext,
    private val row: DisplayBoard,
    /** "HH:MM" now when titles show minutes to go; see [DepartureFormatter.timeText]. */
    private val countdownAt: String? = null,
) : Screen(carContext) {

    override fun onGetTemplate(): Template {
        val station = row.station
        val title = station.name + if (row.isFavourite) " ${DepartureFormatter.FAVOURITE_MARK}" else ""
        val list = ItemList.Builder()
        val board = row.board

        when {
            board == null -> list.setNoItemsMessage("Departures are unavailable for ${station.name} right now. The board tries again every minute.")
            board.trains.isEmpty() -> list.setNoItemsMessage("No departures from ${station.name} in the next 2 hours.")
            else -> {
                board.trains.forEach { list.addItem(trainRow(it)) }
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

    private fun trainRow(train: Train): Row {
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
        private const val DATA_SOURCES =
            "Live departures and calling points: National Rail Enquiries (Darwin), via the Rail Data Marketplace. " +
                "Station locations: NaPTAN, Department for Transport, under the Open Government Licence v3.0. " +
                "Times may change; check station information before you travel."
    }
}
