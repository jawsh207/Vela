/**
 * Where another app's "Add to home screen" lands: a browser's page, a contact, a chat.
 *
 * Android sends the default home app a request to pin a shortcut and expects it to ask the person.
 * This shows that question as a small dialog over whatever is on screen, and on Add accepts the
 * request and puts the shortcut where there is room on the home screen. With the home screen
 * locked it says so and adds nothing. Widget pin requests aren't taken, so apps don't offer them.
 */
package app.vela.launcher

import android.content.pm.LauncherApps
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.lifecycleScope
import app.vela.launcher.data.HomeItem
import app.vela.launcher.data.HomeItemKind
import app.vela.launcher.data.PinnedShortcut
import app.vela.launcher.ui.rememberSystemIconShape
import app.vela.launcher.ui.theme.VelaTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.UUID

/** Asks whether to pin another app's shortcut to the home screen; see the file description. */
class PinShortcutActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val launcherApps = getSystemService(LauncherApps::class.java)
        val request = runCatching { launcherApps?.getPinItemRequest(intent) }.getOrNull()
        val info = request?.takeIf { it.isValid && it.requestType == LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT }
            ?.shortcutInfo
        if (request == null || info == null) {
            finish()
            return
        }
        val graph = Graph.of(this)
        val label = (info.shortLabel ?: info.longLabel)?.toString()?.takeIf { it.isNotBlank() } ?: info.`package`
        val appLabel = runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(info.`package`, 0)).toString()
        }.getOrDefault(info.`package`)
        val icon = runCatching {
            launcherApps?.getShortcutIconDrawable(info, resources.displayMetrics.densityDpi)
                ?.toBitmap(192, 192)
                ?.asImageBitmap()
        }.getOrNull()

        lifecycleScope.launch {
            val locked = graph.prefs.settings.first().homeLock
            setContent {
                VelaTheme {
                    AlertDialog(
                        onDismissRequest = { finish() },
                        title = { Text(stringResource(R.string.pin_title)) },
                        text = {
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (icon != null) {
                                        Image(
                                            bitmap = icon,
                                            contentDescription = null,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clip(rememberSystemIconShape()),
                                        )
                                        Spacer(Modifier.width(16.dp))
                                    }
                                    Column {
                                        Text(label, style = MaterialTheme.typography.bodyLarge)
                                        Text(
                                            appLabel,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                if (locked) {
                                    Spacer(Modifier.size(16.dp))
                                    Text(
                                        stringResource(R.string.pin_locked),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        },
                        confirmButton = {
                            if (!locked) {
                                TextButton(onClick = { accept(request, info, label, graph) }) {
                                    Text(stringResource(R.string.pin_add))
                                }
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { finish() }) { Text(stringResource(R.string.cancel)) }
                        },
                    )
                }
            }
        }
    }

    private fun accept(
        request: LauncherApps.PinItemRequest,
        info: android.content.pm.ShortcutInfo,
        label: String,
        graph: Graph,
    ) {
        lifecycleScope.launch {
            // Accepting pins the shortcut for Vela; the app may withdraw it, so it is checked first.
            if (runCatching { request.accept() }.getOrDefault(false)) {
                graph.prefs.addHomeItemAnywhere(
                    HomeItem(
                        id = UUID.randomUUID().toString(),
                        kind = HomeItemKind.SHORTCUT,
                        col = 0,
                        row = 0,
                        shortcut = PinnedShortcut(
                            id = info.id,
                            packageName = info.`package`,
                            profileSerial = graph.apps.serialFor(info.userHandle),
                            label = label,
                        ),
                    ),
                    preferredPage = 0,
                )
                Toast.makeText(this@PinShortcutActivity, getString(R.string.pin_added), Toast.LENGTH_SHORT).show()
            }
            finish()
        }
    }
}
