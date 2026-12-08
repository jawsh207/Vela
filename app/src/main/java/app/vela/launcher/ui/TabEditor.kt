/*
 * Creates, renames and deletes tabs, and picks which apps belong to each one. Every edit goes
 * straight to the preference store, so there is no save button and no way to lose a change by
 * backing out.
 */
package app.vela.launcher.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.vela.launcher.data.AppEntry
import app.vela.launcher.data.DrawerTab

@Composable
fun TabEditorScreen(
    tabs: List<DrawerTab>,
    apps: List<AppEntry>,
    onBack: () -> Unit,
    onCreate: (String) -> Unit,
    onRename: (DrawerTab, String) -> Unit,
    onDelete: (DrawerTab) -> Unit,
    onToggleApp: (String, String) -> Unit,
) {
    var openTabId by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<DrawerTab?>(null) }
    var query by remember { mutableStateOf("") }

    val openTab = tabs.firstOrNull { it.id == openTabId }

    BackHandler(enabled = openTabId != null) { openTabId = null }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(Modifier.fillMaxSize()) {
            TopAppBar(
                title = {
                    Text(
                        text = openTab?.name ?: "Tabs",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { if (openTab != null) openTabId = null else onBack() }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )

            if (openTab == null) {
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
                            text = "Name a tab, then choose the apps inside it.",
                            modifier = Modifier.padding(bottom = 10.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (tabs.isEmpty()) {
                        item {
                            EmptyState(
                                title = "No tabs yet",
                                body = "Tabs are your own categories — \"Social\", \"Work\", \"Games\". Name one, then pick the apps that belong in it.",
                            )
                        }
                    }

                    itemsIndexed(tabs, key = { _, tab -> tab.id }) { index, tab ->
                        SegmentListItem(
                            shape = segmentShape(index, tabs.size),
                            headline = tab.name,
                            supporting = if (tab.appKeys.size == 1) "1 app" else "${tab.appKeys.size} apps",
                            onClick = { openTabId = tab.id },
                            trailing = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { renaming = tab }) {
                                        Icon(
                                            Icons.Rounded.Edit,
                                            contentDescription = "Rename ${tab.name}",
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    IconButton(onClick = { onDelete(tab) }) {
                                        Icon(
                                            Icons.Rounded.Delete,
                                            contentDescription = "Delete ${tab.name}",
                                            modifier = Modifier.size(18.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            },
                        )
                    }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    SearchPill(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = "Find an app",
                        modifier = Modifier.padding(horizontal = PageGutter, vertical = 8.dp),
                        icon = Icons.Rounded.Search,
                    )
                    AppAssignment(
                        tab = openTab,
                        apps = apps,
                        query = query,
                        onToggle = { appKey -> onToggleApp(openTab.id, appKey) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        if (openTab == null) {
            FloatingActionButton(
                onClick = { creating = true },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(PageGutter),
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "New tab")
            }
        }
    }

    if (creating) {
        NameDialog(
            title = "New tab",
            confirm = "Create",
            initial = "",
            onDismiss = { creating = false },
            onConfirm = { name ->
                creating = false
                onCreate(name)
            },
        )
    }

    renaming?.let { tab ->
        NameDialog(
            title = "Rename tab",
            confirm = "Save",
            initial = tab.name,
            onDismiss = { renaming = null },
            onConfirm = { name ->
                renaming = null
                onRename(tab, name)
            },
        )
    }
}

@Composable
private fun AppAssignment(
    tab: DrawerTab,
    apps: List<AppEntry>,
    query: String,
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val filtered = remember(apps, query) {
        if (query.isBlank()) apps else apps.filter { it.label.contains(query.trim(), ignoreCase = true) }
    }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = PageGutter, end = PageGutter, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        itemsIndexed(filtered, key = { _, app -> app.key }) { index, app ->
            val selected = app.tabKey in tab.appKeys
            val shape = segmentShape(index, filtered.size)
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceBright, shape)
                    .clickable { onToggle(app.tabKey) }
                    .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppIcon(app, Modifier.size(38.dp))
                Spacer(Modifier.width(14.dp))
                Text(
                    text = app.label,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Checkbox(checked = selected, onCheckedChange = { onToggle(app.tabKey) })
            }
        }
    }
}

@Composable
private fun NameDialog(
    title: String,
    confirm: String,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                singleLine = true,
                label = { Text("Tab name") },
                shape = RoundedCornerShape(16.dp),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(value.trim()) },
                enabled = value.isNotBlank(),
            ) { Text(confirm) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
