@file:Suppress("DEPRECATION") // ListTemplate title setter: kept so the app runs on Car API level 1 hosts.

package uk.livetrains.auto.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.versioning.CarAppApiLevels
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import uk.livetrains.auto.appContainer
import uk.livetrains.auto.data.model.CallingPoint
import uk.livetrains.auto.data.model.ServiceDetail
import uk.livetrains.auto.data.model.Train
import uk.livetrains.auto.domain.DepartureFormatter

/** Calling points for one train, from the station it was chosen at onwards. */
class ServiceScreen(
    carContext: CarContext,
    private val train: Train,
    private val fromStation: String,
) : Screen(carContext) {

    private var detail: ServiceDetail? = null
    private var error: String? = null

    init {
        lifecycleScope.launch {
            try {
                detail = carContext.appContainer.departures.serviceDetails(train.serviceId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "Couldn't load calling points. Go back and try again."
            }
            invalidate()
        }
    }

    override fun onGetTemplate(): Template {
        val builder = ListTemplate.Builder()
            .setTitle("${train.scheduled} to ${DepartureFormatter.abbreviate(train.destination, 24)}")
            .setHeaderAction(Action.BACK)

        val d = detail
        when {
            error != null -> builder.setSingleList(ItemList.Builder().setNoItemsMessage(error!!).build())
            d == null -> builder.setLoading(true)
            d.subsequentCallingPoints.isEmpty() ->
                builder.setSingleList(ItemList.Builder().setNoItemsMessage("No further stops after $fromStation.").build())
            else -> builder.setSingleList(callingPointList(d.subsequentCallingPoints))
        }
        return builder.build()
    }

    /**
     * Fits the stops into the host's row limit. A long list keeps the first stops and
     * the final destination, with a "… N more stops" row between them.
     */
    private fun callingPointList(points: List<CallingPoint>): ItemList {
        val limit = rowLimit()
        val shown: List<CallingPoint?> =
            if (points.size <= limit) points
            else points.take(limit - 2) + null + points.last()

        val list = ItemList.Builder()
        shown.forEach { cp ->
            if (cp == null) {
                list.addItem(Row.Builder().setTitle("… ${points.size - (limit - 1)} more stops").build())
            } else {
                list.addItem(callingPointRow(cp))
            }
        }
        return list.build()
    }

    private fun callingPointRow(cp: CallingPoint): Row {
        val status = when {
            cp.isCancelled -> "Cancelled"
            cp.expected == null -> ""
            cp.expected.equals("On time", ignoreCase = true) -> "On time"
            else -> DepartureFormatter.delayMinutes(cp.scheduled, cp.expected)?.let { delay ->
                if (delay > 0) "Expected ${cp.expected} (+$delay)" else "On time"
            } ?: cp.expected
        }
        return Row.Builder()
            .setTitle("${cp.scheduled}  ${cp.name}")
            .apply {
                if (status.isNotEmpty()) {
                    addText(toned(status, if (status == "On time") DepartureFormatter.Tone.Good else DepartureFormatter.Tone.Bad))
                }
            }
            .build()
    }

    private fun rowLimit(): Int =
        if (carContext.carAppApiLevel >= CarAppApiLevels.LEVEL_2) {
            carContext.getCarService(ConstraintManager::class.java)
                .getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)
        } else {
            6
        }.coerceAtLeast(3)
}
