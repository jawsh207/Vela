/**
 * A widget on its way to the home screen while Android's permission question or the widget's own setup
 * screen is open. It can be written down, because Android may rebuild or restart Vela behind those
 * screens, and the widget would be lost with it.
 */
package app.vela.launcher.ui

import android.content.Context
import androidx.core.content.edit

/** The widget with [id] from [provider] (its component, flattened), waiting at [step], to go to [target]. */
data class PendingWidget(val step: Step, val id: Int, val provider: String, val target: WidgetTarget) {

    /** What is being waited for: permission to show the widget, or its own setup screen. */
    enum class Step { BIND, SETUP }

    /** As text for the saved state; [decode] reads it back. */
    fun encode(): String {
        val where = when (target) {
            WidgetTarget.Feed -> listOf("feed")
            WidgetTarget.Home -> listOf("home")
            is WidgetTarget.Cell -> listOf("cell", target.page, target.col, target.row)
            is WidgetTarget.Placeholder -> listOf("placeholder", target.itemId)
        }
        return (listOf(step.name, id, provider) + where).joinToString("\n")
    }

    companion object {
        /** The widget [encode] wrote down; null when it can't be read. */
        fun decode(text: String): PendingWidget? = runCatching {
            val parts = text.split("\n")
            val target = when (parts[3]) {
                "feed" -> WidgetTarget.Feed
                "home" -> WidgetTarget.Home
                "cell" -> WidgetTarget.Cell(parts[4].toInt(), parts[5].toInt(), parts[6].toInt())
                "placeholder" -> WidgetTarget.Placeholder(parts[4])
                else -> return null
            }
            PendingWidget(Step.valueOf(parts[0]), parts[1].toInt(), parts[2], target)
        }.getOrNull()
    }
}

/**
 * Where the waiting widget is written down. Not in the screen's saved state: Android asks for that only
 * once the screen is hidden, and many setup screens are dialogs that leave some of it in sight.
 */
class PendingWidgetStore(context: Context) {
    private val file = context.applicationContext.getSharedPreferences("pending_widget", Context.MODE_PRIVATE)

    /** The widget that is waiting; null when none is. */
    var widget: PendingWidget?
        get() = file.getString(KEY, null)?.let(PendingWidget::decode)
        set(value) = file.edit { if (value == null) remove(KEY) else putString(KEY, value.encode()) }

    private companion object {
        const val KEY = "widget"
    }
}
