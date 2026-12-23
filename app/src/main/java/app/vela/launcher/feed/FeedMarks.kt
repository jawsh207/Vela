/**
 * Read and starred marks for feed articles, in a settings file of their own.
 *
 * They used to sit beside the home screen layout, so marking one article read rewrote the whole
 * layout and redrew the home screen. Here they change on their own. Read marks are trimmed to the
 * articles the feed still keeps after each refresh, so the list stops growing forever; starred
 * marks stay until the article is unstarred.
 */
package app.vela.launcher.feed

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.vela.launcher.data.FeedMarkSets
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.feedMarksStore: DataStore<Preferences> by preferencesDataStore(
    name = "vela_feed_marks",
    // Marks that can't be read are started over, rather than stopping the home screen.
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/** The feed's read and starred marks; see the file description. */
class FeedMarks(context: Context) {

    private val store = context.applicationContext.feedMarksStore

    /** Both sets, passed on only when one of them changes. */
    val marks: Flow<FeedMarkSets> = store.data.map { prefs ->
        FeedMarkSets(starred = prefs[KEY_STARRED].orEmpty(), read = prefs[KEY_READ].orEmpty())
    }.distinctUntilChanged()

    /** The marks as they are now. */
    suspend fun current(): FeedMarkSets = marks.first()

    suspend fun setStarred(id: String, starred: Boolean) {
        store.edit { prefs ->
            val now = prefs[KEY_STARRED].orEmpty()
            prefs[KEY_STARRED] = if (starred) now + id else now - id
        }
    }

    suspend fun setRead(id: String, read: Boolean) {
        store.edit { prefs ->
            val now = prefs[KEY_READ].orEmpty()
            prefs[KEY_READ] = if (read) now + id else now - id
        }
    }

    /** Replaces both sets, for restoring a backup or taking over the old marks. */
    suspend fun replace(sets: FeedMarkSets) {
        store.edit { prefs ->
            prefs[KEY_STARRED] = sets.starred
            prefs[KEY_READ] = sets.read
        }
    }

    /** Adds [sets] to what is already marked, for marks carried over from an older version. */
    suspend fun merge(sets: FeedMarkSets) {
        store.edit { prefs ->
            prefs[KEY_STARRED] = prefs[KEY_STARRED].orEmpty() + sets.starred
            prefs[KEY_READ] = prefs[KEY_READ].orEmpty() + sets.read
        }
    }

    /** Forgets read marks for articles the feed no longer keeps. */
    suspend fun pruneRead(keptIds: Set<String>) {
        store.edit { prefs ->
            val now = prefs[KEY_READ] ?: return@edit
            val trimmed = now.filterTo(HashSet()) { it in keptIds }
            if (trimmed.size != now.size) prefs[KEY_READ] = trimmed
        }
    }

    private companion object {
        val KEY_STARRED = stringSetPreferencesKey("starred")
        val KEY_READ = stringSetPreferencesKey("read")
    }
}
