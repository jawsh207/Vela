/*
 * Add, group, import and remove the feeds behind the panel.
 *
 * Feeds can sit in named folders, as Loom's can, and the whole list travels as OPML so it can move
 * between Vela and any other reader.
 */
package app.vela.launcher.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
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
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import app.vela.launcher.data.DefaultFeeds
import app.vela.launcher.data.FeedSource
import app.vela.launcher.util.hostOf

@Composable
fun FeedSourcesScreen(
    feeds: List<FeedSource>,
    onBack: () -> Unit,
    onAdd: (name: String, url: String, folder: String?) -> Unit,
    onRemove: (FeedSource) -> Unit,
    onSetFolder: (FeedSource, String?) -> Unit,
    onRestoreDefaults: () -> Unit,
    onImportOpml: (Uri) -> Unit,
    onExportOpml: (Uri) -> Unit,
) {
    var adding by remember { mutableStateOf(false) }
    var folderTarget by remember { mutableStateOf<FeedSource?>(null) }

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
            TopAppBar(
                title = { Text("Feed sources") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = PageGutter,
                    end = PageGutter,
                    top = 4.dp,
                    bottom = 104.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                item {
                    Text(
                        text = "RSS, Atom and JSON feeds, read over the network. Long-press a feed " +
                            "in the panel for stars, sharing and listening.",
                        modifier = Modifier.padding(bottom = 10.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (feeds.isEmpty()) {
                    item {
                        EmptyState(
                            icon = Icons.Rounded.RssFeed,
                            title = "No sources",
                            body = "Without sources the feed has nothing to show. Add one with the " +
                                "button below.",
                        )
                    }
                }

                groups.forEach { (folder, sources) ->
                    item {
                        Spacer(Modifier.height(10.dp))
                        SectionLabel(folder ?: "Unfiled")
                        Spacer(Modifier.height(2.dp))
                    }
                    itemsIndexed(sources, key = { _, feed -> feed.id }) { index, feed ->
                        SegmentListItem(
                            shape = segmentShape(index, sources.size),
                            headline = feed.name,
                            supporting = hostOf(feed.url),
                            trailing = {
                                IconButton(onClick = { folderTarget = feed }) {
                                    Icon(
                                        Icons.Rounded.Folder,
                                        contentDescription = "Move ${feed.name} to a folder",
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = { onRemove(feed) }) {
                                    Icon(
                                        Icons.Rounded.Delete,
                                        contentDescription = "Remove ${feed.name}",
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            },
                        )
                    }
                }

                item {
                    Spacer(Modifier.height(18.dp))
                    SectionLabel("OPML")
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Move your whole subscription list to or from another reader.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { importOpml.launch(arrayOf("*/*")) }) {
                            Text("Import OPML")
                        }
                        TextButton(onClick = { exportOpml.launch("vela-feeds.opml") }) {
                            Text("Export OPML")
                        }
                    }
                }

                if (feeds.none { feed -> DefaultFeeds.sources.any { it.url == feed.url } }) {
                    item {
                        TextButton(onClick = onRestoreDefaults) {
                            Text("Restore the default sources")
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
            Icon(Icons.Rounded.Add, contentDescription = "Add a feed")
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
    var problem by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a feed") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        problem = null
                    },
                    singleLine = true,
                    placeholder = { Text("Source name") },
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
                    placeholder = { Text("Folder (optional)") },
                    shape = RoundedCornerShape(16.dp),
                )
                if (folders.isNotEmpty()) {
                    Text(
                        text = "Folders: " + folders.joinToString(", "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = problem ?: "A feed address or a site address: Vela looks for the feed " +
                        "a site advertises.",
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
                    val trimmed = url.trim()
                    when {
                        trimmed.isEmpty() -> problem = "A feed needs a URL."
                        !trimmed.startsWith("http") -> problem = "Start the URL with https://"
                        existing.any { it.url == trimmed } -> problem = "That feed is already added."
                        else -> onAdd(
                            name.trim().ifEmpty { hostOf(trimmed) },
                            trimmed,
                            folder.trim().takeIf { it.isNotEmpty() },
                        )
                    }
                },
                enabled = url.isNotBlank(),
            ) { Text("Add") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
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
        title = { Text("Folder for ${feed.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = folder,
                    onValueChange = { folder = it },
                    singleLine = true,
                    placeholder = { Text("Folder name") },
                    shape = RoundedCornerShape(16.dp),
                )
                if (folders.isNotEmpty()) {
                    Text(
                        text = "Existing: " + folders.joinToString(", "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = "An empty name takes this feed out of its folder.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(folder.trim().takeIf { it.isNotEmpty() }) }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
