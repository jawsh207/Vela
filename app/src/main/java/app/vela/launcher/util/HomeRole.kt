/**
 * Checking whether Vela is the home app, and asking Android to make it one.
 */
package app.vela.launcher.util

import android.app.Activity
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.provider.Settings

/**
 * Whether Android treats Vela as the home app, and Loom's prompt to make it one.
 *
 * Without the role, pressing HOME never shows Vela, which is the single most confusing thing about
 * a freshly installed launcher, so Vela asks once and remembers the answer.
 */
fun isDefaultHome(context: Context): Boolean {
    val manager = context.getSystemService(RoleManager::class.java) ?: return false
    return manager.isRoleHeld(RoleManager.ROLE_HOME)
}

/** Asks Android to make Vela the home app: the system's role prompt, or its settings page. */
fun requestDefaultHome(context: Context, activity: Activity?) {
    val manager = context.getSystemService(RoleManager::class.java)
    if (manager != null && manager.isRoleAvailable(RoleManager.ROLE_HOME)) {
        val intent = manager.createRequestRoleIntent(RoleManager.ROLE_HOME)
        runCatching {
            if (activity != null) {
                activity.startActivity(intent)
            } else {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        return
    }
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
