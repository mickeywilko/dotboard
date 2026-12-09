package uk.dotboard.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * In-memory DataStore. The real file-backed one relies on Android file APIs that
 * aren't available in JVM unit tests; SettingsRepository's logic is what's tested here.
 */
class InMemoryPreferencesStore : DataStore<Preferences> {
    private val state = MutableStateFlow(emptyPreferences())
    private val mutex = Mutex()
    override val data: Flow<Preferences> = state

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
        mutex.withLock { transform(state.value).also { state.value = it } }
}

class SettingsRepositoryTest {
    private val repo = SettingsRepository(InMemoryPreferencesStore())

    @Test
    fun `defaults are no favourites and favourites shown`() = runTest {
        assertEquals(Settings(favourites = emptySet(), showFavourites = true, showCountdown = false), repo.current())
    }

    @Test
    fun `add and remove favourites, upper-cased and deduped`() = runTest {
        repo.addFavourite("btn")
        repo.addFavourite("BTN")
        repo.addFavourite("LWS")
        assertEquals(setOf("BTN", "LWS"), repo.current().favourites)

        repo.removeFavourite("btn")
        assertEquals(setOf("LWS"), repo.current().favourites)
    }

    @Test
    fun `toggle flips showFavourites without touching favourites`() = runTest {
        repo.addFavourite("BTN")
        assertFalse(repo.toggleShowFavourites())
        assertFalse(repo.current().showFavourites)
        assertEquals(setOf("BTN"), repo.current().favourites)

        assertTrue(repo.toggleShowFavourites())
        repo.setShowFavourites(false)
        assertFalse(repo.current().showFavourites)
    }

    @Test
    fun `countdown setting is saved independently`() = runTest {
        repo.setShowCountdown(true)
        assertTrue(repo.current().showCountdown)
        assertTrue(repo.current().showFavourites)
        repo.setShowCountdown(false)
        assertFalse(repo.current().showCountdown)
    }
}
