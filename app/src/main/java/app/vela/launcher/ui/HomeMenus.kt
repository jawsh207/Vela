/**
 * The long-press menus and the open folder, in the classic launcher style: a small menu beside the
 * icon that was held, with the app's own shortcuts first ("New message", "New note") and its
 * actions under them, for apps in the drawer, on the home screen, in the dock and inside folders,
 * and for folders, widgets, pinned shortcuts and empty wallpaper. An open folder is a card of its
 * apps over the home screen, with its name and a menu for renaming it and its cover mode.
 *
 * The few choices that need more room (which drawer tabs, which page, a widget's size) open a
 * small dialog from the menu.
 */
package app.vela.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import app.vela.launcher.data.folderColumns
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.vela.launcher.R
import app.vela.launcher.data.AppEntry
import app.vela.launcher.data.AppShortcut
import app.vela.launcher.data.DrawerTab
import app.vela.launcher.data.GridConfig
import app.vela.launcher.data.HomeFolder
import app.vela.launcher.data.HomeItem
import app.vela.launcher.data.HomeItemKind

/** An app's shortcuts at the top of its menu, then a line, when it publishes any. */
@Composable
private fun ShortcutsFirst(shortcuts: List<AppShortcut>, onShortcut: (AppShortcut) -> Unit) {
    if (shortcuts.isEmpty()) return
    shortcuts.forEach { shortcut -> PopupShortcut(shortcut) { onShortcut(shortcut) } }
    PopupDivider()
}

/** The menu of a long-pressed app in the drawer. */
@Composable
fun DrawerAppMenu(
    anchor: Offset?,
    shortcuts: List<AppShortcut>,
    isOnHome: Boolean,
    isOnDock: Boolean,
    isHidden: Boolean,
    onShortcut: (AppShortcut) -> Unit,
    onAddToHome: () -> Unit,
    onToggleDock: () -> Unit,
    onTabs: () -> Unit,
    onRename: () -> Unit,
    onToggleHidden: () -> Unit,
    onAppInfo: () -> Unit,
    onDismiss: () -> Unit,
) {
    AnchoredPopup(anchor, onDismiss) {
        ShortcutsFirst(shortcuts, onShortcut)
        if (!isOnHome) PopupAction(Icons.Rounded.Add, stringResource(R.string.add_to_home), onClick = onAddToHome)
        PopupAction(
            if (isOnDock) Icons.Rounded.Remove else Icons.Rounded.Add,
            stringResource(if (isOnDock) R.string.remove_from_dock else R.string.add_to_dock),
            onClick = onToggleDock,
        )
        PopupAction(Icons.Rounded.Folder, stringResource(R.string.in_your_tabs), onClick = onTabs)
        PopupAction(Icons.Rounded.Edit, stringResource(R.string.rename), onClick = onRename)
        PopupAction(
            if (isHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
            stringResource(if (isHidden) R.string.unhide_from_drawer else R.string.hide_from_drawer),
            onClick = onToggleHidden,
        )
        PopupAction(Icons.Rounded.Info, stringResource(R.string.app_info), onClick = onAppInfo)
    }
}

/**
 * The menu of a long-pressed home screen tile: an app, a folder, a widget or a pinned shortcut.
 * [onSetUpWidget] is set for a widget restored from a backup that still needs setting up.
 */
@Composable
fun HomeItemMenu(
    anchor: Offset?,
    item: HomeItem,
    hasApp: Boolean,
    shortcuts: List<AppShortcut>,
    pageCount: Int,
    onShortcut: (AppShortcut) -> Unit,
    onOpenFolder: () -> Unit,
    onRenameFolder: () -> Unit,
    onSetCover: (Boolean) -> Unit,
    onResize: () -> Unit,
    onSetUpWidget: (() -> Unit)?,
    onMovePage: () -> Unit,
    onAppInfo: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    AnchoredPopup(anchor, onDismiss) {
        when (item.kind) {
            HomeItemKind.APP -> ShortcutsFirst(shortcuts, onShortcut)
            HomeItemKind.FOLDER -> {
                PopupTitle(item.folder?.name ?: stringResource(R.string.folder))
                PopupAction(Icons.Rounded.FolderOpen, stringResource(R.string.open_contents), onClick = onOpenFolder)
                PopupAction(Icons.Rounded.Edit, stringResource(R.string.rename_folder), onClick = onRenameFolder)
                val cover = item.folder?.smart == true
                PopupAction(
                    if (cover) Icons.Rounded.Check else Icons.Rounded.Folder,
                    stringResource(if (cover) R.string.cover_folder_off else R.string.cover_folder_on),
                    onClick = { onSetCover(!cover) },
                )
            }
            HomeItemKind.WIDGET -> {
                PopupTitle(stringResource(R.string.widget_size, item.spanCols, item.spanRows))
                if (onSetUpWidget != null) {
                    PopupAction(Icons.Rounded.Widgets, stringResource(R.string.set_up_widget), onClick = onSetUpWidget)
                } else {
                    PopupAction(Icons.Rounded.AspectRatio, stringResource(R.string.resize_widget), onClick = onResize)
                }
            }
            HomeItemKind.SHORTCUT -> PopupTitle(item.shortcut?.label.orEmpty())
        }
        if (pageCount > 1 && item.kind != HomeItemKind.WIDGET) {
            PopupAction(Icons.Rounded.SwapHoriz, stringResource(R.string.move_to_page), onClick = onMovePage)
        }
        if (hasApp) PopupAction(Icons.Rounded.Info, stringResource(R.string.app_info), onClick = onAppInfo)
        PopupAction(
            Icons.Rounded.Delete,
            stringResource(if (item.kind == HomeItemKind.WIDGET) R.string.remove_widget else R.string.remove_from_home),
            destructive = true,
            onClick = onRemove,
        )
    }
}

/** The menu of a long-pressed dock icon: its app's shortcuts, then moving or removing it. */
@Composable
fun DockItemMenu(
    anchor: Offset?,
    folderName: String?,
    shortcuts: List<AppShortcut>,
    onShortcut: (AppShortcut) -> Unit,
    onOpenFolder: (() -> Unit)?,
    onMoveLeft: (() -> Unit)?,
    onMoveRight: (() -> Unit)?,
    onAppInfo: (() -> Unit)?,
    onRemove: () -> Unit,
    removeLabel: String,
    onDismiss: () -> Unit,
) {
    AnchoredPopup(anchor, onDismiss) {
        if (folderName != null) PopupTitle(folderName)
        ShortcutsFirst(shortcuts, onShortcut)
        onOpenFolder?.let { PopupAction(Icons.Rounded.FolderOpen, stringResource(R.string.open_contents), onClick = it) }
        onMoveLeft?.let {
            PopupAction(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, stringResource(R.string.move_left), onClick = it)
        }
        onMoveRight?.let {
            PopupAction(Icons.AutoMirrored.Rounded.KeyboardArrowRight, stringResource(R.string.move_right), onClick = it)
        }
        onAppInfo?.let { PopupAction(Icons.Rounded.Info, stringResource(R.string.app_info), onClick = it) }
        PopupAction(Icons.Rounded.Delete, removeLabel, destructive = true, onClick = onRemove)
    }
}

/** The menu of an app long-pressed inside an open folder. */
@Composable
fun FolderAppMenu(
    anchor: Offset?,
    shortcuts: List<AppShortcut>,
    onShortcut: (AppShortcut) -> Unit,
    onAppInfo: () -> Unit,
    onRemoveFromFolder: () -> Unit,
    onDismiss: () -> Unit,
) {
    AnchoredPopup(anchor, onDismiss) {
        ShortcutsFirst(shortcuts, onShortcut)
        PopupAction(Icons.Rounded.Info, stringResource(R.string.app_info), onClick = onAppInfo)
        PopupAction(
            Icons.Rounded.Remove,
            stringResource(R.string.remove_from_this_folder),
            destructive = true,
            onClick = onRemoveFromFolder,
        )
    }
}

/** The menu behind a long-press on empty wallpaper, opened where the wallpaper was held. */
@Composable
fun HomeMenu(
    anchor: Offset?,
    locked: Boolean,
    lockEnabled: Boolean,
    pageCount: Int,
    onAddWidget: () -> Unit,
    onAddPage: () -> Unit,
    onWallpaper: () -> Unit,
    onOpenDrawer: () -> Unit,
    onOpenSettings: () -> Unit,
    onLock: () -> Unit,
    onUnlockForNow: () -> Unit,
    onDismiss: () -> Unit,
) {
    AnchoredPopup(anchor, onDismiss) {
        if (!locked) {
            PopupAction(Icons.Rounded.Widgets, stringResource(R.string.add_widget), onClick = onAddWidget)
            if (pageCount < 7) PopupAction(Icons.Rounded.Add, stringResource(R.string.add_page), onClick = onAddPage)
        }
        PopupAction(Icons.Rounded.Wallpaper, stringResource(R.string.set_wallpaper), onClick = onWallpaper)
        PopupAction(Icons.Rounded.Apps, stringResource(R.string.open_drawer), onClick = onOpenDrawer)
        PopupAction(Icons.Rounded.Settings, stringResource(R.string.home_settings), onClick = onOpenSettings)
        if (locked) {
            PopupAction(Icons.Rounded.LockOpen, stringResource(R.string.unlock_for_now), onClick = onUnlockForNow)
        } else {
            PopupAction(
                Icons.Rounded.Lock,
                stringResource(if (lockEnabled) R.string.lock_again else R.string.lock_desktop),
                onClick = onLock,
            )
        }
    }
}

/** The widest an app's place in an open folder gets. */
private val FolderCellWidth = 80.dp

/**
 * An open folder, as a classic launcher shows it: a card of its apps over the dimmed home screen,
 * its name at the top. A tap opens an app; a long press opens that app's menu ([onLongPressApp]),
 * and moving on from the long press drags the app to a new place in the folder ([onReorder]) or
 * out of it onto the home screen (the onCarry callbacks; see [FolderGrid]). The ⋮ menu renames the
 * folder, switches cover mode, moves a dock folder along, or removes it.
 */
@Composable
fun FolderCard(
    folderId: String,
    /** The home screen's icon size, used for the apps in the folder too. */
    iconSize: Dp,
    folder: HomeFolder,
    appsByKey: Map<String, AppEntry>,
    onLaunch: (AppEntry) -> Unit,
    onLongPressApp: (AppEntry) -> Unit,
    onSetSmart: (Boolean) -> Unit,
    onRename: (String) -> Unit,
    onDeleteFolder: () -> Unit,
    onDismiss: () -> Unit,
    onMoveLeft: (() -> Unit)? = null,
    onMoveRight: (() -> Unit)? = null,
    canDrag: Boolean = true,
    onPickedUp: () -> Unit = {},
    onReorder: (List<String>) -> Unit = {},
    onCarryOut: (AppEntry, Offset) -> Unit = { _, _ -> },
    onCarryMove: (Offset) -> Unit = {},
    onCarryEnd: (AppEntry) -> Unit = {},
    onCarryCancel: () -> Unit = {},
) {
    val apps = folder.appKeys.mapNotNull(appsByKey::get)
    var renaming by remember(folderId) { mutableStateOf(false) }
    var menuOpen by remember(folderId) { mutableStateOf(false) }
    var cardBounds by remember { mutableStateOf<Rect?>(null) }
    // An app dragged out of the folder: the folder fades so the home screen under it shows, but
    // stays in place, since the finger's gesture belongs to it until it lifts.
    var carryingOut by remember(folderId) { mutableStateOf(false) }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = if (carryingOut) 0f else 1f }
            .background(Color.Black.copy(alpha = 0.32f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.Center,
    ) {
        // As wide as its apps need (see folderColumns), but never so narrow that the name and the
        // ⋮ button have no room, and never wider than the screen allows.
        val columns = folderColumns(apps.size)
        val cellWidth = minOf(FolderCellWidth, (maxWidth - 48.dp - 24.dp) / columns)
        val cardWidth = cellWidth * maxOf(columns, 2) + 24.dp
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = 8.dp,
            modifier = Modifier
                .padding(24.dp)
                .width(cardWidth)
                .onGloballyPositioned { cardBounds = it.boundsInRoot() }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            Column(Modifier.padding(top = 8.dp, bottom = 16.dp)) {
                Row(
                    Modifier.padding(start = 24.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        folder.name,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { renaming = true },
                    )
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Rounded.MoreVert, stringResource(R.string.more_options))
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.rename_folder)) },
                                leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                                onClick = {
                                    menuOpen = false
                                    renaming = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.cover_folder)) },
                                leadingIcon = { Icon(Icons.Rounded.Folder, null) },
                                trailingIcon = { if (folder.smart) Icon(Icons.Rounded.Check, null) },
                                onClick = {
                                    menuOpen = false
                                    onSetSmart(!folder.smart)
                                },
                            )
                            onMoveLeft?.let { move ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.move_left)) },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, null) },
                                    onClick = {
                                        menuOpen = false
                                        move()
                                    },
                                )
                            }
                            onMoveRight?.let { move ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.move_right)) },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
                                    onClick = {
                                        menuOpen = false
                                        move()
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.remove_folder), color = MaterialTheme.colorScheme.error) },
                                leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error) },
                                onClick = {
                                    menuOpen = false
                                    onDeleteFolder()
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    FolderGrid(
                        apps = apps,
                        columns = columns,
                        cellWidth = cellWidth,
                        iconSize = iconSize,
                        canDrag = canDrag,
                        insideFolder = { point -> cardBounds?.contains(point) ?: true },
                        onLaunch = onLaunch,
                        onLongPressApp = onLongPressApp,
                        onPickedUp = onPickedUp,
                        onReorder = onReorder,
                        onCarryOut = { app, point ->
                            carryingOut = true
                            onCarryOut(app, point)
                        },
                        onCarryMove = onCarryMove,
                        onCarryEnd = { app ->
                            carryingOut = false
                            onCarryEnd(app)
                        },
                        onCarryCancel = {
                            carryingOut = false
                            onCarryCancel()
                        },
                    )
                }
            }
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

/** Which drawer tabs an app is in, ticked on and off. */
@Composable
fun TabsDialog(entry: AppEntry, tabs: List<DrawerTab>, onToggle: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.in_your_tabs)) },
        text = {
            if (tabs.isEmpty()) {
                Text(stringResource(R.string.in_your_tabs_none), style = MaterialTheme.typography.bodyMedium)
            } else {
                Column {
                    tabs.forEach { tab ->
                        val selected = entry.tabKey in tab.appKeys
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { onToggle(tab.id) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = selected, onCheckedChange = { onToggle(tab.id) })
                            Text(tab.name, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.in_your_tabs_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.done)) } },
    )
}

/** Picks the page a home screen tile moves to. */
@Composable
fun MovePageDialog(pageCount: Int, current: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.move_to_page)) },
        text = {
            Column {
                repeat(pageCount) { page ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onPick(page) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = page == current, onClick = { onPick(page) })
                        Text(stringResource(R.string.page_number, page + 1), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** A widget's width and height in cells, within the grid. */
@Composable
fun WidgetSizeDialog(item: HomeItem, grid: GridConfig, onResize: (Int, Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.resize_widget)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(true, false).forEach { wide ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val label = stringResource(if (wide) R.string.widget_width else R.string.widget_height)
                        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        SizeStepper(
                            value = if (wide) item.spanCols else item.spanRows,
                            range = 1..(if (wide) grid.columns else grid.rows),
                            label = label,
                            onChange = { next ->
                                if (wide) onResize(next, item.spanRows) else onResize(item.spanCols, next)
                            },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.done)) } },
    )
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
            modifier = Modifier.widthIn(min = 40.dp),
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
