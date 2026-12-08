/**
 * A message for the person, kept as a string resource until it is shown, so code that has no
 * Context at hand (the ViewModel) can still say something in the phone's language.
 */
package app.vela.launcher.ui

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes

/** Text to show later: a string resource with its arguments, or a plural chosen by a count. */
sealed interface UiText {
    /** A plain string resource, filled with [args]. */
    data class Res(@StringRes val id: Int, val args: List<Any> = emptyList()) : UiText

    /** A plural resource picked by [count], which is also its first argument. */
    data class Plural(@PluralsRes val id: Int, val count: Int) : UiText

    /** The text in the phone's language. */
    fun resolve(context: Context): String = when (this) {
        is Res -> context.getString(id, *args.toTypedArray())
        is Plural -> context.resources.getQuantityString(id, count, count)
    }
}
