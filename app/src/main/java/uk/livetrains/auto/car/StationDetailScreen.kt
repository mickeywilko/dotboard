@file:Suppress("DEPRECATION") // ListTemplate title setter: kept so the app runs on Car API level 1 hosts.

package uk.livetrains.auto.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import uk.livetrains.auto.data.model.Train
import uk.livetrains.auto.domain.DepartureFormatter
import uk.livetrains.auto.domain.DisplayBoard

/** The departures from one station in full. Tap a train for its calling points. */
class StationDetailScreen(carContext: CarContext, private val row: DisplayBoard) : Screen(carContext) {

    override fun onGetTemplate(): Template {
        val station = row.station
        val title = station.name + if (row.isFavourite) " ${DepartureFormatter.FAVOURITE_MARK}" else ""
        val list = ItemList.Builder()
        val board = row.board

        when {
            board == null -> list.setNoItemsMessage("Departures are unavailable for ${station.name}. Go back and tap Refresh.")
            board.trains.isEmpty() -> list.setNoItemsMessage("No departures from ${station.name} in the next 2 hours.")
            else -> {
                board.trains.forEach { list.addItem(trainRow(it)) }
                board.messages.firstOrNull()?.let { message ->
                    list.addItem(Row.Builder().setTitle("Disruption").addText(message).build())
                }
            }
        }
        if (board != null) list.addItem(Row.Builder().setTitle(ATTRIBUTION).build())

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
            .setTitle("${train.scheduled} ${train.destination}")
            .addText(details)
            .apply { reason?.let { addText(it) } }
            .setOnClickListener {
                screenManager.push(ServiceScreen(carContext, train, row.station.name))
            }
            .build()
    }

    companion object {
        const val ATTRIBUTION = "Powered by National Rail Enquiries"
    }
}
