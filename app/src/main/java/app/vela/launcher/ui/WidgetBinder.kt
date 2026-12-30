/**
 * Placing widgets, from the widget picker to the cell they land in.
 *
 * Android asks three things of a launcher before a widget shows anything: an id from the launcher's
 * widget host, permission to bind that id to the provider (asked once per provider, on a system
 * screen), and, for widgets that have one, the widget's own setup screen. This walks a widget
 * through those steps and then puts it in the feed, on the desktop, or into a placeholder a
 * restored backup left. Ids that end up unused are handed back to the host, also those a stopped Vela
 * left behind.
 */
package app.vela.launcher.ui

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Intent
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import app.vela.launcher.Graph
import app.vela.launcher.R
import app.vela.launcher.data.GridConfig
import app.vela.launcher.data.abandonedWidgets
import app.vela.launcher.data.cellsFor
import app.vela.launcher.data.widgetCells
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The launcher's one widget host; its id must stay the same so placed widgets keep working. */
const val WIDGET_HOST_ID = 0x56454C41

/** How many cells a widget takes. */
data class WidgetSpan(val cols: Int, val rows: Int)

/** Where a widget that is being placed should end up. */
sealed interface WidgetTarget {
    /** The slot at the top of the feed. */
    data object Feed : WidgetTarget

    /** The first free space on the desktop page being shown. */
    data object Home : WidgetTarget

    /** Where it was dropped on the desktop: the free space nearest to that cell. */
    data class Cell(val page: Int, val col: Int, val row: Int) : WidgetTarget

    /** A placeholder a restored backup left on the desktop, by its item id. */
    data class Placeholder(val itemId: String) : WidgetTarget
}

/**
 * The steps from a picked widget to a placed one; see the file description. Create it with
 * [rememberWidgetBinder].
 */
class WidgetBinder internal constructor(
    val host: VelaWidgetHost,
    val manager: AppWidgetManager,
    private val vm: LauncherViewModel,
    private val scope: CoroutineScope,
    private val activity: Activity?,
    /** The widget waiting for an answer from another screen, which outlives this one. */
    private val pending: PendingWidgetStore,
) {
    internal var currentPage: Int = 0
    internal var grid: GridConfig = GridConfig()
    internal var screenWidthDp: Int = 0
    internal var screenHeightDp: Int = 0
    /** Pixels in a dp. */
    internal var density: Float = 1f
    /** Called with the new item's id once a widget is on the desktop. */
    internal var onPlaced: (String) -> Unit = {}
    internal var bindLauncher: ActivityResultLauncher<Intent>? = null

    /** A message for the feed's widget slot when placing its widget failed. */
    var feedError by mutableStateOf<UiText?>(null)
        private set

    /** Whether Android's permission question was opened from here, so its answer will arrive here. */
    private var asked = false

    /** Widgets being placed since Vela started, so [freeAbandoned] never takes one for left over. */
    private val inHand = HashSet<Int>()

    /** The widget waiting at [step], which waits no longer. */
    private fun answered(step: PendingWidget.Step): PendingWidget? =
        pending.widget?.takeIf { it.step == step }?.also {
            inHand += it.id
            pending.widget = null
        }

    /** The provider a placeholder stands for, when it is still installed. */
    fun providerFor(flattened: String?): AppWidgetProviderInfo? {
        val component = flattened?.let(ComponentName::unflattenFromString) ?: return null
        return runCatching { manager.installedProviders.firstOrNull { it.provider == component } }.getOrNull()
    }

    /** Starts placing [info] at [target]: bind, ask permission if needed, set up, then place. */
    fun bind(info: AppWidgetProviderInfo, target: WidgetTarget) {
        if (target == WidgetTarget.Feed) feedError = null
        val id = host.allocateAppWidgetId()
        inHand += id
        val allowed = runCatching { manager.bindAppWidgetIdIfAllowed(id, info.provider) }.getOrDefault(false)
        if (allowed) {
            setUp(target, id, info)
            return
        }
        // The framework needs the person to confirm binding this provider to Vela once.
        pending.widget = PendingWidget(PendingWidget.Step.BIND, id, info.provider.flattenToString(), target)
        val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
        }
        asked = true
        val opened = runCatching { bindLauncher?.launch(intent) }.isSuccess && bindLauncher != null
        if (!opened) {
            pending.widget = null
            release(id)
            fail(target, UiText.Res(R.string.msg_widget_no_permission_screen))
        }
    }

    internal fun onBindResult(result: ActivityResult) {
        val (_, id, provider, target) = answered(PendingWidget.Step.BIND) ?: return
        val info = boundProvider(id, provider)
        if (info != null) {
            setUp(target, id, info)
        } else {
            release(id)
            fail(
                target,
                UiText.Res(
                    if (result.resultCode == Activity.RESULT_OK) R.string.msg_widget_not_bound else R.string.msg_widget_declined,
                ),
            )
        }
    }

    /**
     * The home screen is back in front. A permission question asked before Vela was restarted has been
     * answered by now, but the answer went to the screen that asked; whether the widget may be shown
     * can still be seen.
     */
    internal fun onBack() {
        if (asked) return
        val (_, id, provider, target) = answered(PendingWidget.Step.BIND) ?: return
        val info = boundProvider(id, provider)
        if (info != null) setUp(target, id, info) else release(id)
    }

    /**
     * What Android knows of the widget [id], once it belongs to [provider]; null if it doesn't. Android's
     * question binds the widget itself when the answer is yes, and binding it a second time is refused,
     * so it is looked up first.
     */
    private fun boundProvider(id: Int, provider: String): AppWidgetProviderInfo? {
        val wanted = ComponentName.unflattenFromString(provider) ?: return null
        fun current() = runCatching { manager.getAppWidgetInfo(id) }.getOrNull()?.takeIf { it.provider == wanted }
        current()?.let { return it }
        val bound = runCatching { manager.bindAppWidgetIdIfAllowed(id, wanted) }.getOrDefault(false)
        return if (bound) current() ?: providerFor(provider) else null
    }

    /**
     * Opens the widget's own setup screen if it has one (a weather widget's place, a notes widget's
     * note), the way Launcher3 does; widgets that say setup is optional go straight in.
     */
    private fun setUp(target: WidgetTarget, id: Int, info: AppWidgetProviderInfo) {
        val optional = info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0
        val activity = activity
        if (info.configure == null || optional || activity == null) {
            place(target, id, info)
            return
        }
        pending.widget = PendingWidget(PendingWidget.Step.SETUP, id, info.provider.flattenToString(), target)
        val started = runCatching {
            host.startAppWidgetConfigureActivityForResult(activity, id, 0, Graph.REQUEST_CONFIGURE_WIDGET, null)
        }.isSuccess
        if (!started) {
            // The setup screen could not be opened; place the widget as it is rather than lose it.
            pending.widget = null
            place(target, id, info)
        }
    }

    internal fun onSetupResult(done: Boolean) {
        val (_, id, provider, target) = answered(PendingWidget.Step.SETUP) ?: return
        val info = providerFor(provider)
        // Backed out of setup: the widget would show nothing useful, so it is not placed.
        if (done && info != null) place(target, id, info) else release(id)
    }

    private fun place(target: WidgetTarget, id: Int, info: AppWidgetProviderInfo) {
        scope.launch {
            // Back from a setup screen, Vela may have only just started again.
            val layout = vm.layout.first { it.loaded }
            when (target) {
                WidgetTarget.Feed -> {
                    feedError = null
                    // The one it replaces would go on being updated, unseen.
                    val replaced = layout.feedWidgetId
                    vm.setFeedWidget(id)
                    if (replaced != id) release(replaced)
                }
                WidgetTarget.Home -> placeOnHome(target, id, info, layout.grid, currentPage, near = null)
                is WidgetTarget.Cell ->
                    placeOnHome(target, id, info, layout.grid, target.page, near = target.col to target.row)
                is WidgetTarget.Placeholder -> vm.fillWidgetPlaceholder(target.itemId, id)
            }
        }
    }

    private suspend fun placeOnHome(
        target: WidgetTarget,
        id: Int,
        info: AppWidgetProviderInfo,
        grid: GridConfig,
        page: Int,
        near: Pair<Int, Int>?,
    ) {
        val (cols, rows) = spanFor(info, grid)
        val placed = vm.placeHomeWidget(id, info.provider.flattenToString(), page, cols, rows, near)
        if (placed != null) {
            onPlaced(placed)
        } else {
            release(id)
            fail(target, UiText.Res(R.string.msg_widget_no_room))
        }
    }

    /** Hands a widget id back to the host, so its provider stops updating it. */
    fun release(id: Int) {
        if (id > 0) runCatching { host.deleteAppWidgetId(id) }
    }

    /**
     * Turns widgets Android no longer knows here into placeholders to set up again. After a move to a
     * new phone the layout comes back with the old phone's widget ids, which mean nothing on this one.
     */
    internal suspend fun checkPlacedWidgets() {
        val layout = vm.layout.first { it.loaded }
        val known = runCatching { host.appWidgetIds.toSet() }.getOrNull() ?: return
        val lost = layout.homeItems.filter { item ->
            val provider = item.widgetProvider?.let(ComponentName::unflattenFromString)
            // Without knowing which widget it was, there would be nothing to offer in its place.
            if (item.appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID || provider == null) return@filter false
            // A number can also have been given out again here, to a widget of another app.
            val info = runCatching { manager.getAppWidgetInfo(item.appWidgetId) }.getOrNull()
            item.appWidgetId !in known || (info != null && info.provider.packageName != provider.packageName)
        }
        if (lost.isNotEmpty()) vm.unsetWidgets(lost.map { it.id }.toSet())
    }

    /**
     * Lets go of widgets that never got a place because Vela was stopped while they were being added;
     * see [abandonedWidgets]. Only those from before this start count, looked at again after a while,
     * so nothing that is just being placed or restored is touched.
     */
    internal suspend fun freeAbandoned() {
        val before = runCatching { host.appWidgetIds.toList() }.getOrNull() ?: return
        delay(SETTLE_MILLIS)
        val layout = vm.layout.first { it.loaded }
        val waiting = inHand + setOfNotNull(pending.widget?.id)
        abandonedWidgets(before, layout.homeItems, layout.feedWidgetId, waiting).forEach(::release)
    }

    /** Takes the feed's widget away. */
    fun clearFeed(currentId: Int) {
        release(currentId)
        vm.setFeedWidget(AppWidgetManager.INVALID_APPWIDGET_ID)
    }

    private fun fail(target: WidgetTarget, message: UiText) {
        if (target == WidgetTarget.Feed) {
            feedError = message
        } else {
            vm.show(message)
        }
    }

    /**
     * How many cells a widget takes: the number its provider asks for, or else what its size needs
     * of the cells this screen gives the grid; see [widgetCells]. Android gives the provider's sizes
     * in pixels, while the grid is worked out in dp.
     */
    fun spanFor(info: AppWidgetProviderInfo, grid: GridConfig = this.grid): WidgetSpan {
        val gap = 6f
        val cellWidth = ((screenWidthDp - 2 * 16 - gap * (grid.columns - 1)) / grid.columns).coerceAtLeast(24f)
        // The top bar, page dots, dock and paddings take roughly this much before the grid starts.
        val chrome = 200f
        val cellHeight = ((screenHeightDp - chrome - gap * (grid.rows - 1)) / grid.rows)
            .coerceAtLeast(cellWidth + 18f)
        fun colsFor(widthPx: Int) = cellsFor(widthPx / density, cellWidth, gap, grid.columns)
        fun rowsFor(heightPx: Int) = cellsFor(heightPx / density, cellHeight, gap, grid.rows)
        val (cols, rows) = widgetCells(
            needs = colsFor(info.minWidth) to rowsFor(info.minHeight),
            smallest = colsFor(info.minResizeWidth) to rowsFor(info.minResizeHeight),
            target = info.targetCellWidth to info.targetCellHeight,
            columns = grid.columns,
            rows = grid.rows,
        )
        return WidgetSpan(cols, rows)
    }

    private companion object {
        /** How long after the start [freeAbandoned] looks. */
        const val SETTLE_MILLIS = 10_000L
    }
}

/** The screen's [WidgetBinder], with its host listening while the home screen is in view. */
@Composable
fun rememberWidgetBinder(
    vm: LauncherViewModel,
    currentPage: Int,
    grid: GridConfig,
    onPlaced: (String) -> Unit,
): WidgetBinder {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    val configuration = LocalConfiguration.current
    val graph = remember { Graph.of(context) }
    val binder = remember {
        WidgetBinder(
            host = VelaWidgetHost(context, WIDGET_HOST_ID),
            manager = AppWidgetManager.getInstance(context),
            vm = vm,
            scope = scope,
            activity = activity,
            pending = PendingWidgetStore(context),
        )
    }
    binder.currentPage = currentPage
    binder.onPlaced = onPlaced
    binder.grid = grid
    binder.screenWidthDp = configuration.screenWidthDp
    binder.screenHeightDp = configuration.screenHeightDp
    binder.density = LocalDensity.current.density
    binder.bindLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result -> binder.onBindResult(result) }

    // Anew each time the home screen comes back into view, which also mends a connection Android
    // has given up on; see [VelaWidgetHost].
    LifecycleStartEffect(binder) {
        binder.host.listen()
        onStopOrDispose { binder.host.rest() }
    }
    LifecycleResumeEffect(binder) {
        binder.onBack()
        onPauseOrDispose { }
    }
    LaunchedEffect(binder) {
        binder.checkPlacedWidgets()
        binder.freeAbandoned()
    }
    LaunchedEffect(binder) {
        graph.widgetConfigResults.collect { done ->
            graph.widgetConfigResults.resetReplayCache()
            binder.onSetupResult(done)
        }
    }
    return binder
}
