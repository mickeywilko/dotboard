package uk.livetrains.auto.car

import uk.livetrains.auto.domain.DisplayBoard

/** What the car board shows. Decided by pure functions so the rules are unit tested. */
internal sealed interface BoardState {
    data object Loading : BoardState
    data class Content(val title: String, val rows: List<DisplayBoard>) : BoardState
    data class Message(val text: String) : BoardState

    companion object {
        const val TITLE_NEARBY = "Nearby trains"
        const val TITLE_LOCATION_OFF = "Favourites (location off)"
        const val TITLE_FINDING_LOCATION = "Favourites (finding location…)"

        const val MSG_LOCATION_OFF =
            "Location is off. Open UK Live Trains on your phone and allow location, or add favourite stations there."
        const val MSG_WAITING_FOR_LOCATION =
            "Waiting for your location. Check that location is turned on for your phone."
        const val MSG_NO_STATIONS = "No stations found."
        const val MSG_OFFLINE = "No network connection. Departures will update when you're back online."
        const val MSG_UNAVAILABLE = "Departures are unavailable right now. Try Refresh."

        /**
         * Before fetching: with location permission but no fix yet, and no favourites to show,
         * there's nothing to display. Show loading at first, then a message once [locationTimedOut].
         * Returns null when there is something to build.
         */
        fun beforeBuild(
            permitted: Boolean,
            hasLocation: Boolean,
            favouritesShown: Boolean,
            locationTimedOut: Boolean,
        ): BoardState? = when {
            !permitted || hasLocation || favouritesShown -> null
            locationTimedOut -> Message(MSG_WAITING_FOR_LOCATION)
            else -> Loading
        }

        /** After fetching boards for the selected stations. */
        fun afterBuild(
            rows: List<DisplayBoard>,
            permitted: Boolean,
            hasLocation: Boolean,
            online: Boolean,
        ): BoardState = when {
            rows.isEmpty() && !permitted -> Message(MSG_LOCATION_OFF)
            rows.isEmpty() && !hasLocation -> Message(MSG_WAITING_FOR_LOCATION)
            rows.isEmpty() -> Message(MSG_NO_STATIONS)
            rows.none { it.isAvailable } && !online -> Message(MSG_OFFLINE)
            rows.none { it.isAvailable } -> Message(MSG_UNAVAILABLE)
            !permitted -> Content(TITLE_LOCATION_OFF, rows)
            !hasLocation -> Content(TITLE_FINDING_LOCATION, rows)
            else -> Content(TITLE_NEARBY, rows)
        }
    }
}
