/**
 * Checking whether Vela is the home app, and opening the system's page for choosing one.
 *
 * Asking Android to make Vela the home app happens in [app.vela.launcher.SetDefaultHomeActivity],
 * the icon Vela shows in app lists, the way Loom asks.
 */
package app.vela.launcher.util

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.provider.Settings

/** Whether Android treats Vela as the home app. */
fun isDefaultHome(context: Context): Boolean {
    val manager = context.getSystemService(RoleManager::class.java) ?: return false
    return manager.isRoleHeld(RoleManager.ROLE_HOME)
}

/** Opens the system's Default apps page for the home app, where Vela can be picked by hand. */
fun openHomeSettings(context: Context) {
    runCatching {
        context.startActivity(Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
