/**
 * Creates, renames and deletes tabs, and picks which apps belong to each one. Every edit goes
 * straight to the preference store, so there is no save button and no way to lose a change by
 * backing out.
 */
package app.vela.launcher.ui

import androidx.compose.material.icons.rounded.Folder
import app.vela.launcher.R
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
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

/** Drawer tabs: naming, renaming and deleting them, and choosing the apps in each. */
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
            BackTopBar(
                title = openTab?.name ?: stringResource(R.string.settings_tabs),
                onBack = { if (openTab != null) openTabId = null else onBack() },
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
                    verticalArrangement = Arrangement.spacedBy(SEGMENT_GAP),
                ) {
                    item {
                        Text(
                            text = stringResource(R.string.tabs_intro),
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (tabs.isEmpty()) {
                        item {
                            EmptyState(
                                icon = Icons.Rounded.Folder,
                                title = stringResource(R.string.tabs_empty),
                                body = stringResource(R.string.tabs_empty_body),
                            )
                        }
                    }

                    itemsIndexed(tabs, key = { _, tab -> tab.id }) { index, tab ->
                        ListRow(
                            shape = segmentShape(index, tabs.size),
                            title = tab.name,
                            icon = Icons.Rounded.Folder,
                            summary = pluralStringResource(R.plurals.app_count, tab.appKeys.size, tab.appKeys.size),
                            onClick = { openTabId = tab.id },
                            trailing = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { renaming = tab }) {
                                        Icon(
                                            Icons.Rounded.Edit,
                                            contentDescription = stringResource(R.string.tabs_rename_named, tab.name),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    IconButton(onClick = { onDelete(tab) }) {
                                        Icon(
                                            Icons.Rounded.Delete,
                                            contentDescription = stringResource(R.string.tabs_delete_named, tab.name),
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
                        placeholder = stringResource(R.string.tabs_find_app),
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
                Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.drawer_new_tab))
            }
        }
    }

    if (creating) {
        NewTabDialog(
            onDismiss = { creating = false },
            onCreate = { name ->
                creating = false
                onCreate(name)
            },
        )
    }

    renaming?.let { tab ->
        TextInputDialog(
            title = stringResource(R.string.tabs_rename),
            initial = tab.name,
            fieldLabel = stringResource(R.string.tab_name),
            confirmLabel = stringResource(R.string.save),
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
        verticalArrangement = Arrangement.spacedBy(SEGMENT_GAP),
    ) {
        itemsIndexed(filtered, key = { _, app -> app.key }) { index, app ->
            val selected = app.tabKey in tab.appKeys
            ListRow(
                title = app.label,
                shape = segmentShape(index, filtered.size),
                onClick = { onToggle(app.tabKey) },
                leading = { AppIcon(app, Modifier.size(40.dp)) },
                trailing = { Checkbox(checked = selected, onCheckedChange = { onToggle(app.tabKey) }) },
            )
        }
    }
}
