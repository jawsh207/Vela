/**
 * The long-press menus: an app in the drawer, a desktop tile (app, folder, widget or pinned
 * shortcut), a dock slot, an open folder, and empty wallpaper. Each is a bottom sheet of grouped
 * rows in the family's style, with what can't be undone in the error colour at the end.
 */
package app.vela.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.vela.launcher.R
import app.vela.launcher.data.AppEntry
import app.vela.launcher.data.AppShortcut
import app.vela.launcher.data.DrawerTab
import app.vela.launcher.data.GridConfig
import app.vela.launcher.data.HomeFolder
import app.vela.launcher.data.HomeItem
import app.vela.launcher.data.HomeItemKind

/** One row of a menu: what it says, its icon, and whether it removes something. */
private data class MenuRow(
    val icon: ImageVector,
    val label: String,
    val onClick: () -> Unit,
    val destructive: Boolean = false,
)

/** Menu rows as one grouped card, the destructive ones in the error colour. */
@Composable
private fun MenuGroup(rows: List<MenuRow>, modifier: Modifier = Modifier) {
    if (rows.isEmpty()) return
    val error = MaterialTheme.colorScheme.error
    GroupedRows(rows.size, modifier) { index, shape ->
        val row = rows[index]
        ListRow(
            title = row.label,
            shape = shape,
            icon = row.icon,
            iconTint = if (row.destructive) error else null,
            titleColor = if (row.destructive) error else null,
            onClick = row.onClick,
        )
    }
}

@Composable
private fun GroupGap() = Spacer(Modifier.height(12.dp))

/** An app's published shortcuts as one grouped card, under a heading. */
@Composable
private fun ShortcutGroup(shortcuts: List<AppShortcut>, onShortcut: (AppShortcut) -> Unit) {
    if (shortcuts.isEmpty()) return
    SectionLabel(stringResource(R.string.shortcuts))
    GroupedRows(shortcuts.size) { index, shape ->
        val shortcut = shortcuts[index]
        ShortcutRow(shortcut, shape) { onShortcut(shortcut) }
    }
    GroupGap()
}

/** The menu behind a long-pressed app in the drawer. */
@Composable
fun AppActionSheet(
    entry: AppEntry,
    tabs: List<DrawerTab>,
    isOnHome: Boolean,
    isHidden: Boolean,
    isOnDock: Boolean,
    shortcuts: List<AppShortcut>,
    onShortcut: (AppShortcut) -> Unit,
    onToggleTab: (String) -> Unit,
    onAddToHome: () -> Unit,
    onToggleDock: () -> Unit,
    onRename: () -> Unit,
    onToggleHidden: () -> Unit,
    onOpen: () -> Unit,
    onAppInfo: () -> Unit,
    onDismiss: () -> Unit,
) {
    BottomSheet(title = entry.label, subtitle = entry.packageName, onDismiss = onDismiss) {
        ShortcutGroup(shortcuts, onShortcut)
        MenuGroup(
            buildList {
                add(MenuRow(Icons.AutoMirrored.Rounded.OpenInNew, stringResource(R.string.open), onOpen))
                if (!isOnHome) add(MenuRow(Icons.Rounded.Add, stringResource(R.string.add_to_home), onAddToHome))
                add(
                    MenuRow(
                        if (isOnDock) Icons.Rounded.Remove else Icons.Rounded.Add,
                        stringResource(if (isOnDock) R.string.remove_from_dock else R.string.add_to_dock),
                        onToggleDock,
                    ),
                )
                add(MenuRow(Icons.Rounded.Edit, stringResource(R.string.rename), onRename))
                add(
                    MenuRow(
                        if (isHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                        stringResource(if (isHidden) R.string.unhide_from_drawer else R.string.hide_from_drawer),
                        onToggleHidden,
                    ),
                )
                add(MenuRow(Icons.Rounded.Info, stringResource(R.string.app_info), onAppInfo))
            },
        )

        SectionLabel(stringResource(R.string.in_your_tabs))
        if (tabs.isEmpty()) {
            Text(
                text = stringResource(R.string.in_your_tabs_none),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        } else {
            GroupedRows(tabs.size) { index, shape ->
                val tab = tabs[index]
                val selected = entry.tabKey in tab.appKeys
                ListRow(
                    title = tab.name,
                    shape = shape,
                    onClick = { onToggleTab(tab.id) },
                    trailing = { Checkbox(checked = selected, onCheckedChange = { onToggleTab(tab.id) }) },
                )
            }
            Text(
                text = stringResource(R.string.in_your_tabs_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
            )
        }
    }
}

/**
 * The menu behind a long-pressed desktop tile. A widget can be resized here within [grid]; a
 * widget restored from a backup ([HomeItem.appWidgetId] unset) offers [onSetUpWidget].
 */
@Composable
fun HomeItemSheet(
    item: HomeItem,
    app: AppEntry?,
    grid: GridConfig,
    onOpen: () -> Unit,
    onOpenFolder: () -> Unit,
    onSetSmart: (Boolean) -> Unit,
    onAppInfo: () -> Unit,
    onRemove: () -> Unit,
    onResize: (cols: Int, rows: Int) -> Unit,
    onSetUpWidget: (() -> Unit)?,
    shortcuts: List<AppShortcut> = emptyList(),
    onShortcut: (AppShortcut) -> Unit = {},
    pageCount: Int = 1,
    onMoveToPage: (Int) -> Unit = {},
    onDismiss: () -> Unit,
) {
    val title = when (item.kind) {
        HomeItemKind.APP -> app?.label ?: stringResource(R.string.unavailable_app)
        HomeItemKind.FOLDER -> item.folder?.name ?: stringResource(R.string.folder)
        HomeItemKind.WIDGET -> stringResource(R.string.widget)
        HomeItemKind.SHORTCUT -> item.shortcut?.label ?: stringResource(R.string.shortcut)
    }
    val subtitle = when (item.kind) {
        HomeItemKind.APP -> app?.packageName ?: stringResource(R.string.unavailable_app_body)
        HomeItemKind.FOLDER -> pluralStringResource(
            R.plurals.app_count,
            item.folder?.appKeys?.size ?: 0,
            item.folder?.appKeys?.size ?: 0,
        )
        HomeItemKind.WIDGET -> stringResource(R.string.widget_size, item.spanCols, item.spanRows)
        HomeItemKind.SHORTCUT -> item.shortcut?.packageName.orEmpty()
    }

    BottomSheet(title = title, subtitle = subtitle, onDismiss = onDismiss) {
        if (item.kind == HomeItemKind.APP) ShortcutGroup(shortcuts, onShortcut)

        if (item.kind == HomeItemKind.FOLDER) {
            ListRow(
                title = stringResource(R.string.cover_folder),
                summary = stringResource(R.string.cover_folder_summary),
                shape = segmentShape(0, 1),
                onClick = { onSetSmart(item.folder?.smart != true) },
                trailing = { Switch(checked = item.folder?.smart == true, onCheckedChange = onSetSmart) },
            )
            GroupGap()
        }

        if (item.kind == HomeItemKind.WIDGET) {
            WidgetSizeCard(item, grid, onResize)
            GroupGap()
        }

        MenuGroup(
            buildList {
                when (item.kind) {
                    HomeItemKind.APP, HomeItemKind.SHORTCUT ->
                        add(MenuRow(Icons.AutoMirrored.Rounded.OpenInNew, stringResource(R.string.open), onOpen))
                    HomeItemKind.FOLDER ->
                        add(MenuRow(Icons.Rounded.FolderOpen, stringResource(R.string.open_contents), onOpenFolder))
                    HomeItemKind.WIDGET -> if (onSetUpWidget != null) {
                        add(MenuRow(Icons.Rounded.Widgets, stringResource(R.string.set_up_widget), onSetUpWidget))
                    }
                }
                if (app != null) add(MenuRow(Icons.Rounded.Info, stringResource(R.string.app_info), onAppInfo))
                add(
                    MenuRow(
                        Icons.Rounded.Delete,
                        stringResource(if (item.kind == HomeItemKind.WIDGET) R.string.remove_widget else R.string.remove_from_home),
                        onRemove,
                        destructive = true,
                    ),
                )
            },
        )

        if (pageCount > 1 && item.kind != HomeItemKind.WIDGET) {
            SectionLabel(stringResource(R.string.move_to_page))
            Row(
                Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                repeat(pageCount) { index ->
                    FilterChip(
                        selected = item.page == index,
                        onClick = { onMoveToPage(index) },
                        label = { Text("${index + 1}") },
                    )
                }
            }
        }
    }
}

/** Width and height steppers for a desktop widget, in grid cells. */
@Composable
private fun WidgetSizeCard(item: HomeItem, grid: GridConfig, onResize: (Int, Int) -> Unit) {
    GroupedRows(2) { index, shape ->
        val wide = index == 0
        val value = if (wide) item.spanCols else item.spanRows
        val max = if (wide) grid.columns else grid.rows
        ListRow(
            title = stringResource(if (wide) R.string.widget_width else R.string.widget_height),
            shape = shape,
            trailing = {
                SizeStepper(
                    value = value,
                    range = 1..max,
                    label = stringResource(if (wide) R.string.widget_width else R.string.widget_height),
                    onChange = { next ->
                        if (wide) onResize(next, item.spanRows) else onResize(item.spanCols, next)
                    },
                )
            },
        )
    }
}

/** A minus, a number and a plus, for picking a count within [range]. */
@Composable
fun SizeStepper(value: Int, range: IntRange, label: String, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(
            onClick = { onChange(value - 1) },
            enabled = value > range.first,
            modifier = Modifier.size(40.dp),
        ) { Icon(Icons.Rounded.Remove, stringResource(R.string.fewer, label)) }
        Text(
            text = "$value",
            modifier = Modifier.width(40.dp),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        FilledTonalIconButton(
            onClick = { onChange(value + 1) },
            enabled = value < range.last,
            modifier = Modifier.size(40.dp),
        ) { Icon(Icons.Rounded.Add, stringResource(R.string.more, label)) }
    }
}

/**
 * An open folder: its apps, which open on tap, each with a small cross to take it out; then Loom's
 * folder menu: cover mode, rename, and (in the dock) moving the folder along.
 */
@Composable
fun FolderSheet(
    folderId: String,
    folder: HomeFolder,
    appsByKey: Map<String, AppEntry>,
    onLaunch: (AppEntry) -> Unit,
    onSetSmart: (Boolean) -> Unit,
    onRename: (String) -> Unit,
    onRemoveApp: (String) -> Unit,
    onDeleteFolder: () -> Unit,
    onDismiss: () -> Unit,
    onMoveLeft: (() -> Unit)? = null,
    onMoveRight: (() -> Unit)? = null,
) {
    val apps = folder.appKeys.mapNotNull(appsByKey::get)
    var renaming by remember(folderId) { mutableStateOf(false) }

    BottomSheet(
        title = folder.name,
        subtitle = pluralStringResource(R.plurals.app_count, apps.size, apps.size),
        onDismiss = onDismiss,
    ) {
        apps.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { app ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box {
                            AppIcon(
                                app,
                                Modifier
                                    .size(52.dp)
                                    .clickable { onLaunch(app) },
                            )
                            Box(
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(x = 6.dp, y = (-6).dp)
                                    .size(24.dp)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)
                                    .clickable { onRemoveApp(app.key) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.remove_from_folder, app.label),
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = app.label,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
            Spacer(Modifier.height(14.dp))
        }

        ListRow(
            title = stringResource(R.string.cover_folder),
            summary = stringResource(R.string.cover_folder_summary),
            shape = segmentShape(0, 1),
            onClick = { onSetSmart(!folder.smart) },
            trailing = { Switch(checked = folder.smart, onCheckedChange = onSetSmart) },
        )
        GroupGap()
        MenuGroup(
            buildList {
                add(MenuRow(Icons.Rounded.Edit, stringResource(R.string.rename_folder), { renaming = true }))
                onMoveLeft?.let {
                    add(MenuRow(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, stringResource(R.string.move_left), it))
                }
                onMoveRight?.let {
                    add(MenuRow(Icons.AutoMirrored.Rounded.KeyboardArrowRight, stringResource(R.string.move_right), it))
                }
                add(MenuRow(Icons.Rounded.Delete, stringResource(R.string.remove_folder), onDeleteFolder, destructive = true))
            },
        )
    }

    if (renaming) {
        NameFolderDialog(
            initial = folder.name,
            onSave = { name ->
                renaming = false
                onRename(name)
            },
            onDismiss = { renaming = false },
        )
    }
}

/** The menu behind a long-press on a dock slot: order it, open a folder, or take it out. */
@Composable
fun DockItemSheet(
    title: String,
    subtitle: String,
    canMoveLeft: Boolean,
    canMoveRight: Boolean,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onOpenContents: (() -> Unit)?,
    onAppInfo: (() -> Unit)?,
    onRemove: () -> Unit,
    removeLabel: String,
    onDismiss: () -> Unit,
) {
    BottomSheet(title = title, subtitle = subtitle, onDismiss = onDismiss) {
        MenuGroup(
            buildList {
                onOpenContents?.let { add(MenuRow(Icons.Rounded.FolderOpen, stringResource(R.string.open_contents), it)) }
                if (canMoveLeft) {
                    add(MenuRow(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, stringResource(R.string.move_left), onMoveLeft))
                }
                if (canMoveRight) {
                    add(MenuRow(Icons.AutoMirrored.Rounded.KeyboardArrowRight, stringResource(R.string.move_right), onMoveRight))
                }
                onAppInfo?.let { add(MenuRow(Icons.Rounded.Info, stringResource(R.string.app_info), it)) }
                add(MenuRow(Icons.Rounded.Delete, removeLabel, onRemove, destructive = true))
            },
        )
    }
}

/** The menu behind a long-press on empty wallpaper. */
@Composable
fun HomeEmptySheet(
    locked: Boolean,
    lockEnabled: Boolean,
    pageCount: Int = 1,
    onAddWidget: () -> Unit,
    onAddPage: () -> Unit = {},
    onWallpaper: () -> Unit,
    onOpenDrawer: () -> Unit,
    onOpenSettings: () -> Unit,
    onLock: () -> Unit,
    onUnlockForNow: () -> Unit,
    onDismiss: () -> Unit,
) {
    BottomSheet(
        title = stringResource(R.string.desktop),
        subtitle = stringResource(if (locked) R.string.desktop_locked_body else R.string.desktop_body),
        onDismiss = onDismiss,
    ) {
        MenuGroup(
            buildList {
                if (!locked) {
                    add(MenuRow(Icons.Rounded.Widgets, stringResource(R.string.add_widget), onAddWidget))
                    if (pageCount < 7) add(MenuRow(Icons.Rounded.Add, stringResource(R.string.add_page), onAddPage))
                }
                add(MenuRow(Icons.Rounded.Wallpaper, stringResource(R.string.set_wallpaper), onWallpaper))
                add(MenuRow(Icons.Rounded.Apps, stringResource(R.string.open_drawer), onOpenDrawer))
                add(MenuRow(Icons.Rounded.Settings, stringResource(R.string.home_settings), onOpenSettings))
                when {
                    locked -> add(MenuRow(Icons.Rounded.LockOpen, stringResource(R.string.unlock_for_now), onUnlockForNow))
                    // Unlocked for this visit, or never locked: either way this locks it.
                    else -> add(
                        MenuRow(
                            Icons.Rounded.Lock,
                            stringResource(if (lockEnabled) R.string.lock_again else R.string.lock_desktop),
                            onLock,
                        ),
                    )
                }
            },
        )
    }
}

/** A widget restored from a backup, waiting to be set up again on this phone. */
@Composable
fun WidgetPlaceholder(label: String?, onSetUp: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .background(MaterialTheme.colorScheme.surfaceBright.copy(alpha = 0.92f), segmentShape(0, 1))
            .clickable(onClick = onSetUp)
            .padding(12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.Widgets, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(6.dp))
            Text(
                text = label ?: stringResource(R.string.widget),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.tap_to_set_up),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
