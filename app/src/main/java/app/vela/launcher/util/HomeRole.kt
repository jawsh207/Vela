/**
<<<<<<< HEAD
 * Checking whether Vela is the home app, and asking Android to make it one.
 *
 * Android's "set as default home app" dialog only works when it can answer the app that asked,
 * which means opening it with an activity result. Opened any other way it closes at once without
 * showing anything. Android also stops showing it after it has been turned down a few times, and
 * then answers "no" immediately; Vela opens the system's Default apps page instead, as Loom does.
=======
 * Checking whether Vela is the home app, and opening the system's page for choosing one.
 *
 * Asking Android to make Vela the home app happens in [app.vela.launcher.SetDefaultHomeActivity],
 * the icon Vela shows in app lists, the way Loom asks.
>>>>>>> ask-home-like-loom
 */
package app.vela.launcher.util

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** A "no" faster than this means Android answered without showing its dialog. */
private const val NO_DIALOG_MS = 400L

<<<<<<< HEAD
/**
 * Whether Android treats Vela as the home app.
 *
 * Without the role, pressing HOME never shows Vela, which is the single most confusing thing about
 * a freshly installed launcher, so Vela asks once and remembers the answer.
 */
=======
/** Whether Android treats Vela as the home app. */
>>>>>>> ask-home-like-loom
fun isDefaultHome(context: Context): Boolean {
    val manager = context.getSystemService(RoleManager::class.java) ?: return false
    return manager.isRoleHeld(RoleManager.ROLE_HOME)
}

/** Opens the system's Default apps page for the home app, where Vela can be picked by hand. */
fun openHomeSettings(context: Context) {
    runCatching {
        context.startActivity(Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
<<<<<<< HEAD
    }
}

/**
 * Returns an action that asks Android to make Vela the home app: the system's dialog, or the
 * Default apps page when the dialog isn't available or Android won't show it any more.
 */
@Composable
fun rememberRequestDefaultHome(): () -> Unit {
    val context = LocalContext.current
    val requestedAt = remember { longArrayOf(0L) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val tooFast = SystemClock.uptimeMillis() - requestedAt[0] < NO_DIALOG_MS
        if (result.resultCode != Activity.RESULT_OK && tooFast && !isDefaultHome(context)) {
            openHomeSettings(context)
        }
    }
    return remember(launcher) {
        {
            val manager = context.getSystemService(RoleManager::class.java)
            if (manager == null || !manager.isRoleAvailable(RoleManager.ROLE_HOME)) {
                openHomeSettings(context)
            } else if (!manager.isRoleHeld(RoleManager.ROLE_HOME)) {
                requestedAt[0] = SystemClock.uptimeMillis()
                runCatching { launcher.launch(manager.createRequestRoleIntent(RoleManager.ROLE_HOME)) }
                    .onFailure { openHomeSettings(context) }
            }
        }
=======
>>>>>>> ask-home-like-loom
    }
}
