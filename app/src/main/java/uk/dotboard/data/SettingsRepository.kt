package uk.dotboard.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class Settings(
    /** Favourite station CRS codes, upper case. */
    val favourites: Set<String> = emptySet(),
    /** When false, favourites are hidden from the boards but not deleted. */
    val showFavourites: Boolean = true,
    /** Show minutes to go ("Due", "4 min") instead of departure times, on the phone and in the car. */
    val showCountdown: Boolean = false,
)

/** User settings, shared by the phone UI and the car screens (same process, same DataStore). */
class SettingsRepository(private val store: DataStore<Preferences>) {

    val settings: Flow<Settings> = store.data
        .map { prefs ->
            Settings(
                favourites = prefs[FAVOURITES].orEmpty(),
                showFavourites = prefs[SHOW_FAVOURITES] ?: true,
                showCountdown = prefs[SHOW_COUNTDOWN] ?: false,
            )
        }
        .distinctUntilChanged()

    suspend fun current(): Settings = settings.first()

    suspend fun addFavourite(crs: String) {
        store.edit { it[FAVOURITES] = it[FAVOURITES].orEmpty() + crs.uppercase() }
    }

    suspend fun removeFavourite(crs: String) {
        store.edit { it[FAVOURITES] = it[FAVOURITES].orEmpty() - crs.uppercase() }
    }

    suspend fun setShowFavourites(show: Boolean) {
        store.edit { it[SHOW_FAVOURITES] = show }
    }

    suspend fun setShowCountdown(show: Boolean) {
        store.edit { it[SHOW_COUNTDOWN] = show }
    }

    /** Flips [Settings.showFavourites] atomically and returns the new value. */
    suspend fun toggleShowFavourites(): Boolean {
        var now = true
        store.edit { prefs ->
            now = !(prefs[SHOW_FAVOURITES] ?: true)
            prefs[SHOW_FAVOURITES] = now
        }
        return now
    }

    companion object {
        private val FAVOURITES = stringSetPreferencesKey("favourites")
        private val SHOW_FAVOURITES = booleanPreferencesKey("show_favourites")
        private val SHOW_COUNTDOWN = booleanPreferencesKey("show_countdown")

        fun create(context: Context) = SettingsRepository(context.applicationContext.settingsDataStore)
    }
}

/** Must be a single instance per process, hence the top-level delegate. */
private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")
