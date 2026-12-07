/*
 * Sheets for the desktop: a folder's contents, the menu behind a long-pressed tile, and the menu
 * behind a long-press on empty wallpaper.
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.vela.launcher.data.AppEntry
import app.vela.launcher.data.AppShortcut
import app.vela.launcher.data.HomeFolder
import app.vela.launcher.data.HomeItem
import app.vela.launcher.data.HomeItemKind

/**
 * A folder's contents, plus the switch that turns it into a cover folder. Used for folders on the
 * desktop and in the dock alike; the dock passes [onMoveLeft] and [onMoveRight] so a dock folder
 * can be ordered without dragging it into another one.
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
        subtitle = if (apps.size == 1) "1 app" else "${apps.size} apps",
        onDismiss = onDismiss,
    ) {
        // Exactly Loom's folder menu: cover mode on or off, and rename — nothing else.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Cover folder", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Shows its first app's icon: a tap opens that app, and a swipe up on the tile opens the folder.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            Switch(checked = folder.smart, onCheckedChange = onSetSmart)
        }

        Spacer(Modifier.height(6.dp))

        Row(
            Modifier
                .fillMaxWidth()
                .clickable { renaming = true }
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(12.dp))
            Text("Rename folder", style = MaterialTheme.typography.titleMedium)
        }

        if (onMoveLeft != null) {
            SheetRow(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Move left", onMoveLeft)
        }
        if (onMoveRight != null) {
            SheetRow(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Move right", onMoveRight)
        }

        Spacer(Modifier.height(10.dp))

        apps.chunked(4).forEach { row ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                row.forEach { app ->
                    Column(
                        Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box {
                            AppIcon(
                                app,
                                Modifier
                                    .size(48.dp)
                                    .clickable { onLaunch(app) },
                            )
                            Box(
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(x = 5.dp, y = (-5).dp)
                                    .size(18.dp)
                                    .background(
                                        MaterialTheme.colorScheme.surfaceContainerHighest,
                                        CircleShape,
                                    )
                                    .clickable { onRemoveApp(app.key) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Remove ${app.label} from folder",
                                    modifier = Modifier.size(11.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(5.dp))
                        Text(
                            text = app.label,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
            Spacer(Modifier.height(12.dp))
        }

        TextButton(onClick = onDeleteFolder) {
            Text("Remove folder", color = MaterialTheme.colorScheme.error)
        }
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

/** The menu behind a long-pressed desktop tile. */
@Composable
fun HomeItemSheet(
    item: HomeItem,
    app: AppEntry?,
    onOpen: () -> Unit,
    onOpenFolder: () -> Unit,
    onSetSmart: (Boolean) -> Unit,
    onAppInfo: () -> Unit,
    onRemove: () -> Unit,
    shortcuts: List<AppShortcut> = emptyList(),
    onShortcut: (AppShortcut) -> Unit = {},
    pageCount: Int = 1,
    onMoveToPage: (Int) -> Unit = {},
    onDismiss: () -> Unit,
) {
    val title = when (item.kind) {
        HomeItemKind.APP -> app?.label ?: "Unavailable app"
        HomeItemKind.FOLDER -> item.folder?.name ?: "Folder"
        HomeItemKind.WIDGET -> "Widget"
    }
    val subtitle = when (item.kind) {
        HomeItemKind.APP -> app?.packageName ?: "This app is no longer installed."
        HomeItemKind.FOLDER -> "Long-press and drag to move, or drop apps on it to add them."
        HomeItemKind.WIDGET -> "Placed on the desktop."
    }

    BottomSheet(title = title, subtitle = subtitle, onDismiss = onDismiss) {
        if (item.kind == HomeItemKind.APP && shortcuts.isNotEmpty()) {
            SectionLabel("Shortcuts")
            shortcuts.forEach { shortcut ->
                ShortcutRow(shortcut) { onShortcut(shortcut) }
            }
            Spacer(Modifier.size(8.dp))
        }
        if (item.kind == HomeItemKind.FOLDER) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Smart folder", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Show the first app's icon and open it on tap; swipe up for the contents.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = item.folder?.smart == true,
                    onCheckedChange = onSetSmart,
                )
            }
            Spacer(Modifier.height(8.dp))
        }

        when (item.kind) {
            HomeItemKind.APP -> SheetRow(Icons.Rounded.PlayArrow, "Open", onOpen)
            HomeItemKind.FOLDER -> {
                SheetRow(Icons.Rounded.PlayArrow, "Open", onOpen)
                SheetRow(
                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    "Open contents",
                    onOpenFolder,
                )
            }
            HomeItemKind.WIDGET -> Unit
        }

        if (app != null) {
            SheetRow(Icons.Rounded.Info, "App info", onAppInfo)
        }

        if (pageCount > 1 && item.kind != HomeItemKind.WIDGET) {
            Spacer(Modifier.height(8.dp))
            SectionLabel("Page")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(pageCount) { index ->
                    FilterChip(
                        selected = item.page == index,
                        onClick = { onMoveToPage(index) },
                        label = { Text("${index + 1}") },
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))
        TextButton(onClick = onRemove) {
            Text(
                text = if (item.kind == HomeItemKind.WIDGET) "Remove widget" else "Remove from home",
                color = MaterialTheme.colorScheme.error,
            )
        }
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
        if (canMoveLeft) {
            SheetRow(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Move left", onMoveLeft)
        }
        if (canMoveRight) {
            SheetRow(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Move right", onMoveRight)
        }
        if (onOpenContents != null) {
            SheetRow(Icons.Rounded.PlayArrow, "Open contents", onOpenContents)
        }
        if (onAppInfo != null) {
            SheetRow(Icons.Rounded.Info, "App info", onAppInfo)
        }
        Spacer(Modifier.height(6.dp))
        TextButton(onClick = onRemove) {
            Text(removeLabel, color = MaterialTheme.colorScheme.error)
        }
    }
}

/** The menu behind a long-press on empty wallpaper. */
@Composable
fun HomeEmptySheet(
    locked: Boolean,
    pageCount: Int = 1,
    onAddWidget: () -> Unit,
    onAddPage: () -> Unit = {},
    onWallpaper: () -> Unit,
    onOpenDrawer: () -> Unit,
    onOpenSettings: () -> Unit,
    onLockChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    BottomSheet(
        title = "Desktop",
        subtitle = if (locked) {
            "The layout is locked, so nothing here can be moved or added."
        } else {
            "Long-press an app in the drawer and choose Add to home to pin it here."
        },
        onDismiss = onDismiss,
    ) {
        if (!locked) {
            SheetRow(Icons.Rounded.Widgets, "Add a widget", onAddWidget)
            if (pageCount < 7) {
                SheetRow(Icons.Rounded.Add, "Add a page", onAddPage)
            }
        }
        SheetRow(Icons.Rounded.Wallpaper, "Set wallpaper", onWallpaper)
        SheetRow(Icons.Rounded.Search, "Open the app drawer", onOpenDrawer)
        SheetRow(Icons.Rounded.Settings, "Home settings", onOpenSettings)
        Spacer(Modifier.height(4.dp))
        TextButton(onClick = { onLockChange(!locked) }) {
            Text(if (locked) "Unlock home screen" else "Lock desktop")
        }
    }
}

@Composable
private fun SheetRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.titleMedium)
    }
}
