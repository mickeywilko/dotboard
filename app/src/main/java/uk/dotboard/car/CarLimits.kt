package uk.dotboard.car

import androidx.car.app.CarContext
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.versioning.CarAppApiLevels

/** Rows the host allows in a list. Hosts on car API level 1 don't say; 6 is the usual minimum. */
internal fun CarContext.listRowLimit(): Int =
    if (carAppApiLevel >= CarAppApiLevels.LEVEL_2) {
        getCarService(ConstraintManager::class.java).getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)
    } else {
        6
    }
