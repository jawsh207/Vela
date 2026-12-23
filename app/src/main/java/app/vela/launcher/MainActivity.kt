/**
 * The home activity Android starts when Home is pressed. It shows the launcher screen over the
 * wallpaper, keeps the status and navigation bar icons readable against it, and passes Home presses
 * and widget setup results on to the screen.
 */
package app.vela.launcher

import app.vela.launcher.ui.IconShapes
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.graphics.ColorUtils
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import app.vela.launcher.ui.LauncherScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The launcher activity. It is the HOME target, so Android starts or reuses it many times a day;
 * `singleTask` plus `stateNotNeeded` keeps it cheap.
 */
class MainActivity : ComponentActivity() {

    private val graph by lazy { Graph.of(this) }
    private val wallpaper by lazy { WallpaperManager.getInstance(this) }
    private val mainHandler = Handler(Looper.getMainLooper())

    /** Whether the wallpaper needs dark bar icons; null until it has been read. */
    private var wallpaperDarkIcons: Boolean? = null

    /** Whether the panel covering the wallpaper needs dark bar icons; null while none does. */
    private var panelDarkIcons: Boolean? = null

    /** The system re-sends the colours whenever the wallpaper, or a live wallpaper's palette, changes. */
    private val colorsListener = WallpaperManager.OnColorsChangedListener { colors, which ->
        if (which and WallpaperManager.FLAG_SYSTEM != 0) applyBarIcons(colors)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // The theme leaves the window background transparent but does not switch the wallpaper on:
        // that is a theme attribute, and every dialog and sheet window copies its theme from this
        // activity, so it would also show the wallpaper behind popups. The flag on this window
        // alone keeps the wallpaper behind home and nowhere else.
        window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        setContent {
            LauncherScreen(
                onBarIcons = { dark ->
                    panelDarkIcons = dark
                    updateBarIcons()
                },
            )
        }
        if (savedInstanceState == null) takeSettingsRequest(intent)
    }

    override fun onStart() {
        super.onStart()
        runCatching { wallpaper.addOnColorsChangedListener(colorsListener, mainHandler) }
        refreshBarIcons()
        // Coming back from Wallpaper & style: pick up a new icon shape straight away.
        IconShapes.refreshSystemMask(this)
    }

    override fun onStop() {
        runCatching { wallpaper.removeOnColorsChangedListener(colorsListener) }
        super.onStop()
    }

    /**
     * Icon colours follow the wallpaper rather than the system light/dark setting: this screen is
     * mostly wallpaper, so a bright wallpaper needs dark bar icons and a dark one needs light icons,
     * whatever theme the rest of the phone is in. While the drawer, the feed or another panel covers
     * the wallpaper, they suit that panel instead.
     *
     * `getWallpaperColors` goes through IPC and may calculate the palette the first time, so it is
     * read off the main thread and applied when it arrives.
     */
    private fun refreshBarIcons() {
        lifecycleScope.launch {
            val colors = withContext(Dispatchers.IO) {
                runCatching {
                    wallpaper.getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
                }.getOrNull()
            }
            applyBarIcons(colors)
        }
    }

    private fun applyBarIcons(colors: WallpaperColors?) {
        wallpaperDarkIcons = if (colors != null) prefersDarkIcons(colors) else systemPrefersDarkIcons()
        updateBarIcons()
    }

    /** Before the wallpaper has been read the icons stay as Android first set them. */
    private fun updateBarIcons() {
        val darkIcons = panelDarkIcons ?: wallpaperDarkIcons ?: return
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = darkIcons
            isAppearanceLightNavigationBars = darkIcons
        }
    }

    /**
     * Exactly one rule decides, chosen by where the palette came from, so the two can never
     * contradict each other. A palette the system built from the wallpaper picture already answers
     * this question in its hints, and that answer is final. Only a palette with no analysis at all
     * (some live wallpapers) is judged by its dominant colour instead.
     */
    private fun prefersDarkIcons(colors: WallpaperColors): Boolean {
        val hints = colors.colorHints
        if (hints != 0) return hints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0
        return ColorUtils.calculateLuminance(colors.primaryColor.toArgb()) > 0.5
    }

    /**
     * Used when there is no palette to read at all: some live wallpapers report none, and the read
     * itself can fail. Falling back to the system light/dark appearance (what `enableEdgeToEdge()`
     * starts from) is deliberate — keeping the last wallpaper's answer would leave stale icons on
     * screen after a switch to a wallpaper that reports nothing.
     */
    private fun systemPrefersDarkIcons(): Boolean {
        val nightMode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return nightMode != Configuration.UI_MODE_NIGHT_YES
    }

    /**
     * A widget's own setup screen can only be started through AppWidgetHost, which reports back
     * here rather than to an ActivityResult launcher, so the answer is passed on to the screen.
     */
    @Deprecated("AppWidgetHost.startAppWidgetConfigureActivityForResult answers only here.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == Graph.REQUEST_CONFIGURE_WIDGET) {
            graph.widgetConfigResults.tryEmit(resultCode == RESULT_OK)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        takeSettingsRequest(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) {
            // Told apart the way Loom does: coming back from an app closes what was left open, and
            // only pressing Home on the home screen itself goes to the first page.
            val broughtBack = intent.flags and Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT != 0
            graph.homePresses.tryEmit(hasWindowFocus() && !broughtBack)
        }
    }

    /** Passes on a request from Vela's app-list icon to show the settings. */
    private fun takeSettingsRequest(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_SETTINGS, false) == true) {
            graph.settingsRequests.tryEmit(Unit)
            intent.removeExtra(EXTRA_OPEN_SETTINGS)
        }
    }

    /** Constants other screens use to open this one. */
    companion object {
        /** A boolean extra: show Vela's settings once the home screen is up. */
        const val EXTRA_OPEN_SETTINGS = "app.vela.launcher.OPEN_SETTINGS"
    }
}
