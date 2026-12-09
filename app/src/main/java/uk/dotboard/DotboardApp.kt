package uk.dotboard

import android.app.Application
import android.content.Context
import uk.dotboard.data.CachingDepartureSource
import uk.dotboard.data.DarwinDirectSource
import uk.dotboard.data.LocationSource
import uk.dotboard.data.SettingsRepository
import uk.dotboard.data.StationRepository
import uk.dotboard.domain.BoardBuilder

class DotboardApp : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}

/** Process-wide singletons shared by the phone UI and the car screens. */
class AppContainer(context: Context) {
    val stations: StationRepository = StationRepository.fromAssets(context)
    val settings: SettingsRepository = SettingsRepository.create(context)
    val location: LocationSource = LocationSource(context)

    /** Swap DarwinDirectSource for a proxy-backed source here; nothing else needs to change. */
    val departures: CachingDepartureSource = CachingDepartureSource(DarwinDirectSource.fromBuildConfig())

    val boardBuilder: BoardBuilder = BoardBuilder(stations, departures)
}

val Context.appContainer: AppContainer get() = (applicationContext as DotboardApp).container
