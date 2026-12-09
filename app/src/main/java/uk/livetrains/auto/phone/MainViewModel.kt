package uk.livetrains.auto.phone

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import uk.livetrains.auto.data.SettingsRepository
import uk.livetrains.auto.data.StationRepository
import uk.livetrains.auto.data.model.Station

data class MainUiState(
    val favourites: List<Station> = emptyList(),
    val showFavourites: Boolean = true,
    val query: String = "",
    val results: List<Station> = emptyList(),
    val loading: Boolean = true,
)

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(
    private val stations: StationRepository,
    private val settings: SettingsRepository,
) : ViewModel() {

    private val query = MutableStateFlow("")

    private val results = query.mapLatest { stations.search(it, limit = 30) }

    private val favouriteStations = settings.settings.mapLatest { s ->
        s to s.favourites.mapNotNull { stations.byCrs(it) }.sortedBy { it.name }
    }

    val state: StateFlow<MainUiState> =
        combine(favouriteStations, query, results) { (s, favs), q, res ->
            MainUiState(favourites = favs, showFavourites = s.showFavourites, query = q, results = res, loading = false)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MainUiState())

    fun onQueryChange(text: String) { query.value = text }

    fun addFavourite(station: Station) = viewModelScope.launch { settings.addFavourite(station.crs) }

    fun removeFavourite(station: Station) = viewModelScope.launch { settings.removeFavourite(station.crs) }

    fun setShowFavourites(show: Boolean) = viewModelScope.launch { settings.setShowFavourites(show) }
}
