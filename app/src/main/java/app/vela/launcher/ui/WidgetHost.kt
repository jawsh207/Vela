/**
 * Vela's connection to Android's widget service, and the view each widget is shown in.
 *
 * Android sends widget updates only to a home app that is listening, and quietly stops sending them
 * after a single one couldn't be delivered. Listening again puts that right and brings what was
 * missed, so Vela listens anew each time the home screen comes back into view, as Loom does.
 */
package app.vela.launcher.ui

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.res.Configuration
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Advanceable
import android.widget.RemoteViews
import android.widget.StackView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext

/** The launcher's widget host; see the file description. */
class VelaWidgetHost(context: Context, hostId: Int) : AppWidgetHost(context, hostId) {

    /** Goes up when a widget that couldn't be shown is worth trying again. */
    var checks by mutableIntStateOf(0)
        private set

    /** Goes up when every widget has to be fetched and drawn afresh. */
    var rebuilds by mutableIntStateOf(0)
        private set

    /** Whether the finger now on the screen went down on a list, or a stack of cards, in a widget. */
    var fingerOnList = false
        private set

    private val onScreen = HashSet<VelaWidgetView>()

    /** Whether the drawer, the feed or a page of Vela's hides the home screen, so nothing there need turn. */
    var homeCovered = false
        set(value) {
            if (field == value) return
            field = value
            onScreen.toList().forEach { it.updateTurning() }
        }

    /** Starts receiving updates, beginning with those missed since last time. */
    fun listen() {
        try {
            startListening()
        } catch (e: RuntimeException) {
            // The missed updates come in one parcel, which can be too big to arrive when widgets
            // hold large pictures. By then Android counts Vela as listening, so only the missed
            // ones are lost: each widget is fetched on its own instead.
            Log.w(TAG, "Couldn't take in the missed widget updates", e)
            rebuilds++
        }
        checks++
    }

    /** Stops receiving updates; Android keeps the latest of each widget for the next [listen]. */
    fun rest() {
        try {
            stopListening()
        } catch (e: RuntimeException) {
            Log.w(TAG, "Couldn't stop listening for widgets", e)
        }
    }

    /** A new touch began somewhere on the screen; called before any widget hears of it. */
    fun touchBegan() {
        fingerOnList = false
    }

    override fun onCreateView(context: Context, appWidgetId: Int, appWidget: AppWidgetProviderInfo?): AppWidgetHostView =
        VelaWidgetView(context, this)

    /** [view] came on screen or left it. */
    internal fun onShown(view: VelaWidgetView, shown: Boolean) {
        if (shown) onScreen += view else onScreen -= view
    }

    /** A finger went down on a widget, on a list in it or not. */
    internal fun onTouched(onList: Boolean) {
        fingerOnList = onList
    }

    /** An app with widgets was installed, updated or became available. */
    override fun onProvidersChanged() {
        checks++
    }

    private companion object {
        const val TAG = "VelaWidgetHost"
    }
}

/**
 * One widget on screen. Beyond what Android's own view does, it turns stacks and flippers that leave
 * that to the home app, and notices when a finger goes down on something in it that scrolls.
 */
class VelaWidgetView(
    context: Context,
    private val host: VelaWidgetHost,
) : AppWidgetHostView(context) {

    /**
     * Whether it is the feed's widget rather than one on the home screen. The feed scrolls the same way
     * as a list in the widget and would always take the drag first, so there a touch on a list is kept
     * to the widget from the start.
     */
    var inFeed = false

    private var turning = false

    private val turn = Runnable {
        turning = false
        turnable()?.advance()
        keepTurning()
    }

    override fun updateAppWidget(remoteViews: RemoteViews?) {
        super.updateAppWidget(remoteViews)
        keepTurning()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        host.onShown(this, true)
        keepTurning()
    }

    override fun onDetachedFromWindow() {
        host.onShown(this, false)
        stopTurning()
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) keepTurning() else stopTurning()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            val onList = scrollsAt(event.x, event.y)
            host.onTouched(onList)
            if (onList && inFeed) parent?.requestDisallowInterceptTouchEvent(true)
        }
        return super.dispatchTouchEvent(event)
    }

    /** The part of the widget its app asks the home app to turn, if there is one. */
    private fun turnable(): Advanceable? {
        val id = appWidgetInfo?.autoAdvanceViewId ?: return null
        return if (id == NO_ID) null else findViewById<View>(id) as? Advanceable
    }

    /** What hides the home screen came or went. */
    internal fun updateTurning() {
        if (!inFeed && host.homeCovered) stopTurning() else keepTurning()
    }

    /** Plans the next turn, unless one is planned already: updates must not keep putting it off. */
    private fun keepTurning() {
        if (!isAttachedToWindow || windowVisibility != VISIBLE || (!inFeed && host.homeCovered)) return
        val target = turnable() ?: return
        // An update can bring a new view, which has to be told not to turn by itself as well.
        target.fyiWillBeAdvancedByHostKThx()
        if (turning) return
        turning = true
        postDelayed(turn, TURN_MILLIS)
    }

    private fun stopTurning() {
        turning = false
        removeCallbacks(turn)
    }

    private companion object {
        /** As often as in Loom. */
        const val TURN_MILLIS = 20_000L
    }
}

/** Whether something that scrolls up and down is at ([x], [y]) in this view. */
private fun View.scrollsAt(x: Float, y: Float): Boolean {
    // A list that fits its space has nowhere to go, so a swipe on it is the home screen's.
    if (canScrollVertically(1) || canScrollVertically(-1)) return true
    // Cards are flicked up and down, which Android doesn't count as scrolling.
    if (this is StackView && count > 1) return true
    if (this !is ViewGroup) return false
    return (childCount - 1 downTo 0).any { index ->
        val child = getChildAt(index)
        val childX = x + scrollX - child.left
        val childY = y + scrollY - child.top
        child.visibility == View.VISIBLE &&
            childX >= 0f && childX < child.width && childY >= 0f && childY < child.height &&
            child.scrollsAt(childX, childY)
    }
}

/** A placed widget: what Android knows of it, and its view. Either is null while it can't be had. */
class HostedWidget(val info: AppWidgetProviderInfo?, val view: VelaWidgetView?)

/**
 * The widget with [widgetId], ready to show. One that can't be had (its app is being updated, say) is
 * tried again whenever that may have changed.
 *
 * The view is made again when dark mode or the display size changes. The home screen stays open
 * through those, and an update from the widget's app only refills the views already there, so
 * without this a widget would keep the colours and sizes it was first drawn with.
 */
@Composable
fun rememberHostedWidget(host: VelaWidgetHost, manager: AppWidgetManager, widgetId: Int): HostedWidget {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val night = configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
    var attempt by remember(widgetId) { mutableIntStateOf(0) }
    val hosted = remember(host, manager, widgetId, night, configuration.densityDpi, host.rebuilds, attempt) {
        val info = if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            null
        } else {
            runCatching { manager.getAppWidgetInfo(widgetId) }.getOrNull()
        }
        val view = info?.let {
            runCatching { host.createView(context, widgetId, it) as? VelaWidgetView }.getOrNull()
        }
        HostedWidget(info, view)
    }
    LaunchedEffect(host.checks) {
        if (hosted.view == null && widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) attempt++
    }
    return hosted
}
