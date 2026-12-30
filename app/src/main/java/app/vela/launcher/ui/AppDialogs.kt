/**
 * The small naming dialogs: an app's own name, a folder's name and a new drawer tab's name. They
 * share one layout, the family's one-line text dialog, with a line explaining where the name shows.
 */
package app.vela.launcher.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.vela.launcher.R
import app.vela.launcher.data.AppEntry
import app.vela.launcher.data.customLabel

/**
 * A dialog asking for one line of text. [extraButton] sits beside Cancel, for "Use default".
 */
@Composable
fun TextInputDialog(
    title: String,
    initial: String,
    fieldLabel: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    hint: String? = null,
    extraButton: (@Composable () -> Unit)? = null,
) {
    var value by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    singleLine = true,
                    label = { Text(fieldLabel) },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (hint != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = hint,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(value.trim()) }, enabled = value.isNotBlank()) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            Row {
                extraButton?.invoke()
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

/**
 * Gives an app a name of the user's own. Saving the original name (or "Use default") clears the
 * override, so the app goes back to following its label from the package.
 */
@Composable
fun RenameAppDialog(
    entry: AppEntry,
    customName: String?,
    onSave: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    TextInputDialog(
        title = stringResource(R.string.rename_app),
        initial = customName ?: entry.label,
        fieldLabel = stringResource(R.string.name),
        confirmLabel = stringResource(R.string.save),
        hint = stringResource(R.string.rename_app_hint),
        onConfirm = { typed -> onSave(customLabel(typed, entry.ownLabel)) },
        onDismiss = onDismiss,
        extraButton = if (customName != null) {
            { TextButton(onClick = { onSave(null) }) { Text(stringResource(R.string.use_default)) } }
        } else {
            null
        },
    )
}

/** The name dialog Loom shows from a folder's menu. */
@Composable
fun NameFolderDialog(
    initial: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    TextInputDialog(
        title = stringResource(R.string.rename_folder),
        initial = initial,
        fieldLabel = stringResource(R.string.folder_name),
        confirmLabel = stringResource(R.string.save),
        hint = stringResource(R.string.rename_folder_hint),
        onConfirm = onSave,
        onDismiss = onDismiss,
    )
}

/** Names a new drawer tab, as Loom's "+" chip does before it creates one. */
@Composable
fun NewTabDialog(onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    TextInputDialog(
        title = stringResource(R.string.drawer_new_tab),
        initial = "",
        fieldLabel = stringResource(R.string.tab_name),
        confirmLabel = stringResource(R.string.create),
        onConfirm = onCreate,
        onDismiss = onDismiss,
    )
}

/** Asks before something is taken away for good: [title] is the question, [body] what goes with it. */
@Composable
fun ConfirmDialog(title: String, body: String, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    onConfirm()
                },
            ) { Text(confirmLabel, color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
