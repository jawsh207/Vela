/**
 * Add, group, import and remove the feeds behind the panel.
 *
 * Feeds can sit in named folders, as Loom's can, and the whole list travels as OPML so it can move
 * between Vela and any other reader.
 */
package app.vela.launcher.ui

import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FileDownload
import app.vela.launcher.R
import androidx.compose.ui.res.stringResource
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.RssFeed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.vela.launcher.data.DefaultFeeds
import app.vela.launcher.data.FeedSource
import app.vela.launcher.util.Http
import app.vela.launcher.util.hostOf

/** The list of feed sources, grouped by folder, with adding, folders, OPML and suggested feeds. */
@Composable
fun FeedSourcesScreen(
    feeds: List<FeedSource>,
    onBack: () -> Unit,
    onAdd: (name: String, url: String, folder: String?) -> Unit,
    onRemove: (FeedSource) -> Unit,
    onSetFolder: (FeedSource, String?) -> Unit,
    onRename: (FeedSource, String) -> Unit,
    onRestoreDefaults: () -> Unit,
    onImportOpml: (Uri) -> Unit,
    onExportOpml: (Uri) -> Unit,
) {
    var adding by remember { mutableStateOf(false) }
    var folderTarget by remember { mutableStateOf<FeedSource?>(null) }
    var renaming by remember { mutableStateOf<FeedSource?>(null) }
    var removing by remember { mutableStateOf<FeedSource?>(null) }

    val exportOpml = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/x-opml"),
    ) { uri -> if (uri != null) onExportOpml(uri) }
    val importOpml = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) onImportOpml(uri) }

    val folders = remember(feeds) {
        feeds.mapNotNull { it.folder?.trim()?.takeIf { name -> name.isNotEmpty() } }
            .distinct()
            .sorted()
    }
    // Unfiled feeds first, then the folders alphabetically.
    val groups = remember(feeds) {
        feeds.groupBy { feed -> feed.folder?.trim()?.takeIf { it.isNotEmpty() } }
            .entries
            .sortedWith(compareBy({ it.key != null }, { it.key.orEmpty().lowercase() }))
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(Modifier.fillMaxSize()) {
            BackTopBar(title = stringResource(R.string.settings_sources), onBack = onBack)

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = PageGutter, end = PageGutter, top = 0.dp, bottom = 104.dp),
            ) {
                item {
                    Text(
                        text = stringResource(R.string.sources_intro),
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (feeds.isEmpty()) {
                    item {
                        EmptyState(
                            icon = Icons.Rounded.RssFeed,
                            title = stringResource(R.string.sources_empty),
                            body = stringResource(R.string.sources_empty_body),
                        )
                    }
                }

                groups.forEach { (folder, sources) ->
                    item { SectionHeader(folder ?: stringResource(R.string.sources_unfiled), start = 16.dp) }
                    itemsIndexed(sources, key = { _, feed -> feed.id }) { index, feed ->
                        Box(Modifier.padding(bottom = if (index < sources.lastIndex) SEGMENT_GAP else 0.dp)) {
                            ListRow(
                                title = feed.name,
                                summary = hostOf(feed.url),
                                shape = segmentShape(index, sources.size),
                                icon = Icons.Rounded.RssFeed,
                                onClick = { renaming = feed },
                                trailing = {
                                    IconButton(onClick = { folderTarget = feed }) {
                                        Icon(
                                            Icons.Rounded.Folder,
                                            contentDescription = stringResource(R.string.sources_move_to_folder, feed.name),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    IconButton(onClick = { removing = feed }) {
                                        Icon(
                                            Icons.Rounded.Delete,
                                            contentDescription = stringResource(R.string.sources_remove, feed.name),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                },
                            )
                        }
                    }
                }

                item { SectionHeader(stringResource(R.string.sources_opml), start = 16.dp) }
                item {
                    val restore = feeds.none { feed -> DefaultFeeds.sources.any { it.url == feed.url } }
                    val rows = 2 + if (restore) 1 else 0
                    GroupedRows(rows) { index, shape ->
                        when (index) {
                            0 -> ListRow(
                                title = stringResource(R.string.sources_import),
                                summary = stringResource(R.string.sources_opml_summary),
                                icon = Icons.Rounded.FileDownload,
                                shape = shape,
                                onClick = { importOpml.launch(arrayOf("*/*")) },
                            )
                            1 -> ListRow(
                                title = stringResource(R.string.sources_export),
                                icon = Icons.Rounded.FileUpload,
                                shape = shape,
                                onClick = { exportOpml.launch("vela-feeds.opml") },
                            )
                            else -> ListRow(
                                title = stringResource(R.string.sources_restore_defaults),
                                icon = Icons.Rounded.Restore,
                                shape = shape,
                                onClick = onRestoreDefaults,
                            )
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { adding = true },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(PageGutter),
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ) {
            Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.sources_add))
        }
    }

    if (adding) {
        AddFeedDialog(
            existing = feeds,
            folders = folders,
            onDismiss = { adding = false },
            onAdd = { name, url, folder ->
                adding = false
                onAdd(name, url, folder)
            },
        )
    }

    removing?.let { feed ->
        ConfirmDialog(
            title = stringResource(R.string.sources_remove_ask),
            body = stringResource(R.string.sources_remove_ask_body, feed.name),
            confirmLabel = stringResource(R.string.remove),
            onConfirm = { onRemove(feed) },
            onDismiss = { removing = null },
        )
    }

    renaming?.let { feed ->
        TextInputDialog(
            title = stringResource(R.string.sources_rename),
            initial = feed.name,
            fieldLabel = stringResource(R.string.sources_name),
            confirmLabel = stringResource(R.string.save),
            hint = hostOf(feed.url),
            onConfirm = { name ->
                renaming = null
                onRename(feed, name)
            },
            onDismiss = { renaming = null },
        )
    }

    folderTarget?.let { feed ->
        FolderDialog(
            feed = feed,
            folders = folders,
            onDismiss = { folderTarget = null },
            onSave = { folder ->
                folderTarget = null
                onSetFolder(feed, folder)
            },
        )
    }
}

@Composable
private fun AddFeedDialog(
    existing: List<FeedSource>,
    folders: List<String>,
    onDismiss: () -> Unit,
    onAdd: (name: String, url: String, folder: String?) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var folder by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<Int?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sources_add)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        problem = null
                    },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.sources_name)) },
                    shape = RoundedCornerShape(16.dp),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = {
                        url = it
                        problem = null
                    },
                    singleLine = true,
                    placeholder = { Text("https://example.com") },
                    shape = RoundedCornerShape(16.dp),
                )
                OutlinedTextField(
                    value = folder,
                    onValueChange = { folder = it },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.sources_folder_optional)) },
                    shape = RoundedCornerShape(16.dp),
                )
                if (folders.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.sources_folders, folders.joinToString(", ")),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = problem?.let { stringResource(it) } ?: stringResource(R.string.sources_url_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (problem != null) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val address = Http.addressOf(url)
                    when {
                        url.isBlank() -> problem = R.string.sources_needs_url
                        address == null -> problem = R.string.sources_bad_address
                        existing.any { it.url == address } -> problem = R.string.sources_already_added
                        else -> onAdd(
                            name.trim().ifEmpty { hostOf(address) },
                            address,
                            folder.trim().takeIf { it.isNotEmpty() },
                        )
                    }
                },
                enabled = url.isNotBlank(),
            ) { Text(stringResource(R.string.pin_add)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun FolderDialog(
    feed: FeedSource,
    folders: List<String>,
    onDismiss: () -> Unit,
    onSave: (String?) -> Unit,
) {
    var folder by remember(feed.id) { mutableStateOf(feed.folder.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sources_folder_for, feed.name)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = folder,
                    onValueChange = { folder = it },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.folder_name)) },
                    shape = RoundedCornerShape(16.dp),
                )
                if (folders.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.sources_existing, folders.joinToString(", ")),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = stringResource(R.string.sources_folder_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(folder.trim().takeIf { it.isNotEmpty() }) }) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
