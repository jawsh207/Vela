/**
 * Vela's icon in app lists, Loom's way of asking to be the home app.
 *
 * The home screen itself ([MainActivity]) isn't listed in app drawers; this see-through screen is.
 * Each time it's opened while Vela isn't the home app, it shows Android's "set as default home app"
 * dialog straight away. Android only shows that dialog to an app that waits for its answer, so it is
 * opened with an activity result. Android also stops showing it after it has been turned down a few
 * times and answers "no" at once; then the system's Default apps page opens instead. When Vela
 * already is the home app, the icon opens Vela's settings.
 */
package app.vela.launcher

import android.app.role.RoleManager
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import app.vela.launcher.util.openHomeSettings

/** Asks Android to make Vela the home app, or opens Vela's settings; see the file description. */
class SetDefaultHomeActivity : ComponentActivity() {

    private var requestedAt = 0L

    private val askForRole = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        when {
            // Vela is the home app now: going home shows it.
            result.resultCode == RESULT_OK -> goHome(openSettings = false)
            SystemClock.uptimeMillis() - requestedAt < NO_DIALOG_MS -> openHomeSettings(this)
            else -> Unit
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Recreated while Android's dialog is showing: its answer still arrives here.
        if (savedInstanceState != null) return
        val roles = getSystemService(RoleManager::class.java)
        when {
            roles == null || !roles.isRoleAvailable(RoleManager.ROLE_HOME) -> {
                openHomeSettings(this)
                finish()
            }
            roles.isRoleHeld(RoleManager.ROLE_HOME) -> {
                goHome(openSettings = true)
                finish()
            }
            else -> {
                requestedAt = SystemClock.uptimeMillis()
                runCatching { askForRole.launch(roles.createRequestRoleIntent(RoleManager.ROLE_HOME)) }
                    .onFailure {
                        openHomeSettings(this)
                        finish()
                    }
            }
        }
    }

    private fun goHome(openSettings: Boolean) {
        // Started directly rather than as HOME, which would count as a Home press and close
        // whatever the home screen opens.
        startActivity(
            Intent(this, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_OPEN_SETTINGS, openSettings)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private companion object {
        /** A "no" faster than this means Android answered without showing its dialog. */
        const val NO_DIALOG_MS = 400L
    }
}
