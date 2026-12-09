package uk.livetrains.auto

import android.app.Application
import android.content.Context
import uk.livetrains.auto.data.CachingDepartureSource
import uk.livetrains.auto.data.DarwinDirectSource
import uk.livetrains.auto.data.LocationSource
import uk.livetrains.auto.data.SettingsRepository
import uk.livetrains.auto.data.StationRepository
import uk.livetrains.auto.domain.BoardBuilder

class TrainsApp : Application() {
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

val Context.appContainer: AppContainer get() = (applicationContext as TrainsApp).container
