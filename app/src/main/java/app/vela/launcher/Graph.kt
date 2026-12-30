/**
 * The pieces of the launcher that live as long as the app does, made once per process: settings,
 * the installed apps, the feed and its marks, and the Coming up card.
 */
package app.vela.launcher

import android.net.http.HttpResponseCache
import java.io.File
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.PatternMatcher
import app.vela.launcher.data.AppRepository
import app.vela.launcher.data.Prefs
import app.vela.launcher.feed.AgendaStore
import app.vela.launcher.feed.FeedCache
import app.vela.launcher.feed.FeedLoader
import app.vela.launcher.data.FeedMarkSets
import app.vela.launcher.feed.FeedMarks
import app.vela.launcher.feed.FeedStore
import kotlinx.coroutines.flow.MutableSharedFlow
import app.vela.launcher.ui.IconShapes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The launcher's tiny service locator. One instance per process, created from the application
 * context so nothing holds an Activity leak.
 */
class Graph private constructor(context: Context) {

    val prefs = Prefs(context)
    val apps = AppRepository(context)
    val feedStore = FeedStore(FeedLoader(), FeedCache(context))
    val agenda = AgendaStore(context)
    val feedMarks = FeedMarks(context)

    // Lives as long as the process: keeps the icon shape in step with the saved choice, so every
    // screen (the home screen, the pin dialog) draws the same shape.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    init {
        IconShapes.refreshSystemMask(context)
        // Pictures from feeds and articles are kept on the phone for as long as their website allows.
        scope.launch(Dispatchers.IO) {
            runCatching { HttpResponseCache.install(File(context.cacheDir, "pictures"), PICTURE_CACHE_BYTES) }
        }
        scope.launch {
            prefs.settings.map { it.iconShape }.distinctUntilChanged().collect { IconShapes.select(it) }
        }
        // Wallpaper & style applies its shape as an overlay on Android's own resources; Android
        // says so with this broadcast, as Loom listens for. A configuration change can carry the
        // new resources too, so both re-read the mask.
        val overlays = IntentFilter("android.intent.action.OVERLAY_CHANGED").apply {
            addDataScheme("package")
            addDataSchemeSpecificPart("android", PatternMatcher.PATTERN_LITERAL)
        }
        runCatching {
            context.registerReceiver(
                object : BroadcastReceiver() {
                    override fun onReceive(context: Context, intent: Intent) = IconShapes.refreshSystemMask(context)
                },
                overlays,
                Context.RECEIVER_NOT_EXPORTED,
            )
        }
        context.registerComponentCallbacks(
            object : ComponentCallbacks {
                override fun onConfigurationChanged(newConfig: Configuration) = IconShapes.refreshSystemMask(context)

                @Deprecated("Required by the interface; nothing to free.")
                override fun onLowMemory() = Unit
            },
        )
    }

    private val marksMoved = Mutex()
    private var marksChecked = false

    /**
     * Moves read and starred marks out of the main settings file, where versions before the
     * separate [FeedMarks] store kept them. Runs once per process; cheap after that.
     */
    suspend fun moveLegacyFeedMarks() {
        marksMoved.withLock {
            if (marksChecked) return
            prefs.takeLegacyFeedMarks()?.let { (starred, read) ->
                feedMarks.merge(FeedMarkSets(starred = starred, read = read))
            }
            marksChecked = true
        }
    }

    /**
     * Refreshes the feed with the saved sources and settings, keeping starred articles, then
     * forgets read marks for articles no longer kept. Shared by the panel and the background job.
     */
    suspend fun refreshFeed(force: Boolean) {
        moveLegacyFeedMarks()
        val settings = prefs.settings.first()
        val feeds = prefs.layout.first().feeds
        val starred = feedMarks.current().starred
        feedStore.refresh(feeds, force = force, keepDays = settings.feedKeepDays, keep = starred)
        val state = feedStore.state.value
        if (!state.loading && state.items.isNotEmpty()) {
            feedMarks.pruneRead(state.items.mapTo(HashSet()) { it.id })
        }
    }

    /** Emitted when Home is pressed: true on the home screen itself, false coming back from an app. */
    val homePresses = MutableSharedFlow<Boolean>(extraBufferCapacity = 8)

    /**
     * Asks the home screen to show its settings, passed on by [MainActivity] from Vela's app-list icon. Kept until the
     * home screen reads it, since the request can arrive before the screen is drawn.
     */
    val settingsRequests = MutableSharedFlow<Unit>(replay = 1, extraBufferCapacity = 1)

    /**
     * Whether a widget's own setup screen finished (true) or was backed out of (false). Android
     * returns that answer to the activity, not to Compose, so MainActivity passes it on here. Kept until
     * it is read, since it arrives before the screen is drawn when Vela was restarted meanwhile.
     */
    val widgetConfigResults = MutableSharedFlow<Boolean>(replay = 1, extraBufferCapacity = 4)

    companion object {
        /** The request code a widget's setup screen is started with. */
        const val REQUEST_CONFIGURE_WIDGET = 0x5701

        /** The most room pictures from the web may take on the phone. */
        private const val PICTURE_CACHE_BYTES = 40L * 1024 * 1024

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
