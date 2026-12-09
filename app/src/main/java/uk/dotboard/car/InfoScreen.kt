package uk.dotboard.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Template

/** A full-screen message: station notices, data sources. */
class InfoScreen(carContext: CarContext, private val title: String, private val text: String) : Screen(carContext) {
    override fun onGetTemplate(): Template =
        MessageTemplate.Builder(text)
            .setTitle(title)
            .setHeaderAction(Action.BACK)
            .build()
}
