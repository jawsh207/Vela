/**
 * Opening the system's page for choosing the home app.
 *
 * Asking Android to make Vela the home app happens in [app.vela.launcher.SetDefaultHomeActivity],
 * the icon Vela shows in app lists, the way Loom asks.
 */
package app.vela.launcher.util

import android.content.Context
import android.content.Intent
import android.provider.Settings

/** Opens the system's Default apps page for the home app, where Vela can be picked by hand. */
fun openHomeSettings(context: Context) {
    runCatching {
        context.startActivity(Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
