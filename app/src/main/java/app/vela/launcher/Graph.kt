package app.vela.launcher

import android.content.Context
import app.vela.launcher.data.AppRepository
import app.vela.launcher.data.Prefs
import app.vela.launcher.feed.AgendaStore
import app.vela.launcher.feed.FeedCache
import app.vela.launcher.feed.FeedLoader
import app.vela.launcher.feed.FeedStore
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * The launcher's tiny service locator. One instance per process, created from the application
 * context so nothing holds an Activity leak.
 */
class Graph private constructor(context: Context) {

    val prefs = Prefs(context)
    val apps = AppRepository(context)
    val feedStore = FeedStore(FeedLoader(), FeedCache(context))
    val agenda = AgendaStore(context)

    /** Emitted when HOME is pressed while Vela already is the home app. */
    val homePresses = MutableSharedFlow<Unit>(extraBufferCapacity = 8)

    /**
     * Whether a widget's own setup screen finished (true) or was backed out of (false). Android
     * returns that answer to the activity, not to Compose, so MainActivity passes it on here.
     */
    val widgetConfigResults = MutableSharedFlow<Boolean>(extraBufferCapacity = 4)

    companion object {
        /** The request code a widget's setup screen is started with. */
        const val REQUEST_CONFIGURE_WIDGET = 0x5701

        @Volatile
        private var instance: Graph? = null

        fun of(context: Context): Graph {
            instance?.let { return it }
            return synchronized(this) {
                instance ?: Graph(context.applicationContext).also { instance = it }
            }
        }
    }
}
