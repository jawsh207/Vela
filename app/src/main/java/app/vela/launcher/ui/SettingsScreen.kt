/*
 * Home settings, laid out like Loom's: the root is a short list of grouped cards — notification
 * dots, the grid and drawer tabs, the feed and gestures, backup, then rotation and the home screen
 * lock — and Grid, Gestures, Feed and Backup open as pages of their own with a back arrow.
 *
 * Every change still applies immediately; the grid change also moves the desktop onto its new
 * shape, so there is no Apply button and no way to lose an arrangement.
 */
package app.vela.launcher.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Accessibility
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.vela.launcher.data.GridConfig

/** Where the settings screen is: its root list, or one of the pages it opens. */
private enum class SettingsPage { Root, Grid, Gestures, Feed, Backup }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    grid: GridConfig,
    onGridChange: (GridConfig) -> Unit,
    doubleTapLock: Boolean,
    onDoubleTapLock: (Boolean) -> Unit,
    swipeDownNotifications: Boolean,
    onSwipeDownNotifications: (Boolean) -> Unit,
    rotateHome: Boolean,
    onRotateHome: (Boolean) -> Unit,
    showHomeLabels: Boolean,
    onShowHomeLabels: (Boolean) -> Unit,
    notificationDots: Boolean,
    onNotificationDots: (Boolean) -> Unit,
    notificationAccess: Boolean,
    onOpenNotificationAccess: () -> Unit,
    homeLocked: Boolean,
    onHomeLockChange: (Boolean) -> Unit,
    accessibilityEnabled: Boolean,
    onOpenAccessibility: () -> Unit,
    tabCount: Int,
    onEditTabs: () -> Unit,
    feedCount: Int,
    feedEnabled: Boolean,
    onFeedEnabled: (Boolean) -> Unit,
    feedLargeImages: Boolean,
    onFeedLargeImages: (Boolean) -> Unit,
    feedTextSize: Int,
    onFeedTextSize: (Int) -> Unit,
    feedRefreshMinutes: Int,
    onFeedRefreshMinutes: (Int) -> Unit,
    feedWifiOnly: Boolean,
    onFeedWifiOnly: (Boolean) -> Unit,
    feedWidgetFirst: Boolean,
    onFeedWidgetFirst: (Boolean) -> Unit,
    feedKeepDays: Int,
    onFeedKeepDays: (Int) -> Unit,
    onManageFeeds: () -> Unit,
    onExportBackup: (Uri) -> Unit,
    onImportBackup: (Uri) -> Unit,
    onBack: () -> Unit,
) {
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri -> if (uri != null) onExportBackup(uri) }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) onImportBackup(uri) }
    var page by remember { mutableStateOf(SettingsPage.Root) }
    var pickingRefresh by remember { mutableStateOf(false) }
    var pickingKeep by remember { mutableStateOf(false) }

    BackHandler(enabled = page != SettingsPage.Root) { page = SettingsPage.Root }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        when (page) {
            SettingsPage.Root -> SettingsPage("Home settings", onBack = onBack) {
                item {
                    SwitchRow(
                        title = "Notification dots",
                        supporting = "A dot on the icon of any app with a notification.",
                        checked = notificationDots,
                        onChange = onNotificationDots,
                    )
                }
                if (notificationDots && !notificationAccess) {
                    item {
                        AccessCard(
                            Icons.Rounded.Notifications,
                            "Turn on notification access",
                            "Dots need Android's notification access. Vela reads which apps have a " +
                                "notification, never what it says.",
                            onClick = onOpenNotificationAccess,
                        )
                    }
                }

                item { GroupGap() }
                item {
                    DestinationRow(
                        "Grid",
                        "${grid.columns} × ${grid.rows} · dock ${grid.dock} · " +
                            "${grid.drawerColumns} drawer columns",
                    ) { page = SettingsPage.Grid }
                }
                item {
                    DestinationRow(
                        "Drawer tabs",
                        when (tabCount) {
                            0 -> "Name tabs and choose which apps live in them"
                            1 -> "1 tab"
                            else -> "$tabCount tabs"
                        },
                    ) { onEditTabs() }
                }

                item { GroupGap() }
                item {
                    DestinationRow(
                        "Feed",
                        when {
                            !feedEnabled -> "Off"
                            feedCount == 1 -> "On · 1 source"
                            else -> "On · $feedCount sources"
                        },
                    ) { page = SettingsPage.Feed }
                }
                item {
                    DestinationRow(
                        "Gestures",
                        "Double-tap to lock and swipe down for notifications",
                    ) { page = SettingsPage.Gestures }
                }
                item {
                    SwitchRow(
                        title = "Show app names on home",
                        supporting = "The name under each home screen icon.",
                        checked = showHomeLabels,
                        onChange = onShowHomeLabels,
                    )
                }

                item { GroupGap() }
                item {
                    DestinationRow(
                        "Backup & restore",
                        "Save a .zip of your layout, or restore one",
                    ) { page = SettingsPage.Backup }
                }

                item { GroupGap() }
                item {
                    SwitchRow(
                        title = "Allow home screen rotation",
                        supporting = "The home screen turns with the phone when auto-rotate is on.",
                        checked = rotateHome,
                        onChange = onRotateHome,
                    )
                }
                item {
                    SwitchRow(
                        title = "Lock home screen",
                        supporting = "Stops icons, folders and widgets from being moved, removed or " +
                            "added. Apps still open, and their menus still work.",
                        checked = homeLocked,
                        onChange = onHomeLockChange,
                    )
                }
            }

            SettingsPage.Grid -> SettingsPage("Grid", onBack = { page = SettingsPage.Root }) {
                item { GridPreviews(grid) }

                item { SectionHeading("Home") }
                item {
                    StepperRow("Columns", grid.columns, GridConfig.Columns) {
                        onGridChange(grid.copy(columns = it))
                    }
                }
                item {
                    StepperRow("Rows", grid.rows, GridConfig.Rows) {
                        onGridChange(grid.copy(rows = it))
                    }
                }

                item { SectionHeading("Dock") }
                item {
                    StepperRow("Dock icons", grid.dock, GridConfig.Columns) {
                        onGridChange(grid.copy(dock = it))
                    }
                }

                item { SectionHeading("App drawer") }
                item {
                    StepperRow("Drawer columns", grid.drawerColumns, GridConfig.Columns) {
                        onGridChange(grid.copy(drawerColumns = it))
                    }
                }
                item {
                    Hint(
                        "Changing the home screen keeps everything: an item stays where it is while " +
                            "it still fits and moves to the nearest free spot when it doesn't. " +
                            "Widgets shrink to fit the new grid.",
                    )
                }
            }

            SettingsPage.Gestures -> SettingsPage("Gestures", onBack = { page = SettingsPage.Root }) {
                item {
                    SwitchRow(
                        title = "Double-tap to lock",
                        supporting = "Turns the screen off when you double-tap an empty spot.",
                        checked = doubleTapLock,
                        onChange = onDoubleTapLock,
                    )
                }
                item {
                    SwitchRow(
                        title = "Swipe down for notifications",
                        supporting = "Opens the notification shade from anywhere on home.",
                        checked = swipeDownNotifications,
                        onChange = onSwipeDownNotifications,
                    )
                }
                if (!accessibilityEnabled && (doubleTapLock || swipeDownNotifications)) {
                    item {
                        AccessCard(
                            Icons.Rounded.Accessibility,
                            "Turn on Vela gestures",
                            "Both gestures need Vela's accessibility service. Open Accessibility " +
                                "settings and switch on Vela gestures.",
                            onClick = onOpenAccessibility,
                        )
                    }
                }
            }

            SettingsPage.Feed -> SettingsPage("Feed", onBack = { page = SettingsPage.Root }) {
                item { SectionHeading("Page") }
                item {
                    SwitchRow(
                        title = "Feed page",
                        supporting = "Pull the news in by dragging right anywhere on home. Off by " +
                            "default, like Loom.",
                        checked = feedEnabled,
                        onChange = onFeedEnabled,
                    )
                }
                item {
                    SwitchRow(
                        title = "Large images",
                        supporting = "Full-width pictures in the feed instead of thumbnails.",
                        checked = feedLargeImages,
                        onChange = onFeedLargeImages,
                    )
                }
                item {
                    Column(Modifier.padding(vertical = 8.dp)) {
                        Text(
                            text = "Reader text size",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(Modifier.height(4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Small", "Normal", "Large", "Larger", "Largest")
                                .forEachIndexed { index, label ->
                                    FilterChip(
                                        selected = feedTextSize == index,
                                        onClick = { onFeedTextSize(index) },
                                        label = { Text(label) },
                                    )
                                }
                        }
                    }
                }

                item { SectionHeading("At the top") }
                item {
                    SwitchRow(
                        title = "Widget above Up next",
                        supporting = "Puts the feed widget above the Up next card instead of below " +
                            "it. Drag the handle under the widget to resize it.",
                        checked = feedWidgetFirst,
                        onChange = onFeedWidgetFirst,
                    )
                }

                item { SectionHeading("Refreshing") }
                item {
                    NavigationRow(
                        headline = "Refresh in the background",
                        supporting = refreshLabel(feedRefreshMinutes),
                    ) { pickingRefresh = true }
                }
                item {
                    SwitchRow(
                        title = "Only on Wi-Fi",
                        supporting = "A scheduled refresh waits for an unmetered network.",
                        checked = feedWifiOnly,
                        onChange = onFeedWifiOnly,
                    )
                }
                item {
                    NavigationRow(
                        headline = "Keep articles",
                        supporting = keepLabel(feedKeepDays),
                    ) { pickingKeep = true }
                }

                item { SectionHeading("Sources") }
                item {
                    NavigationRow(
                        headline = "Feed sources",
                        supporting = if (feedCount == 1) {
                            "1 feed · folders, OPML"
                        } else {
                            "$feedCount feeds · folders, OPML"
                        },
                        onClick = onManageFeeds,
                    )
                }
            }

            SettingsPage.Backup -> SettingsPage(
                "Backup & restore",
                onBack = { page = SettingsPage.Root },
            ) {
                item {
                    NavigationRow(
                        headline = "Save a backup",
                        supporting = "Home layout, folders, grid, tabs, renamed and hidden apps, feeds.",
                        onClick = { exportLauncher.launch("vela-backup.zip") },
                    )
                }
                item {
                    NavigationRow(
                        headline = "Restore from a backup",
                        supporting = "Widgets are left out; add them again afterwards.",
                        onClick = {
                            importLauncher.launch(
                                arrayOf(
                                    "application/zip",
                                    "application/json",
                                    "application/octet-stream",
                                ),
                            )
                        },
                    )
                }
                item {
                    Hint(
                        "A backup is a .zip you choose where to keep. Nothing leaves the phone " +
                            "unless you move the file yourself.",
                    )
                }
            }
        }
    }

    if (pickingKeep) {
        AlertDialog(
            onDismissRequest = { pickingKeep = false },
            title = { Text("Keep articles") },
            text = {
                Column {
                    KEEP_OPTIONS.forEach { (days, label) ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    pickingKeep = false
                                    onFeedKeepDays(days)
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = feedKeepDays == days,
                                onClick = {
                                    pickingKeep = false
                                    onFeedKeepDays(days)
                                },
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(label, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pickingKeep = false }) { Text("Cancel") }
            },
        )
    }

    if (pickingRefresh) {
        AlertDialog(
            onDismissRequest = { pickingRefresh = false },
            title = { Text("Refresh the feed") },
            text = {
                Column {
                    REFRESH_OPTIONS.forEach { (minutes, label) ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    pickingRefresh = false
                                    onFeedRefreshMinutes(minutes)
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = feedRefreshMinutes == minutes,
                                onClick = {
                                    pickingRefresh = false
                                    onFeedRefreshMinutes(minutes)
                                },
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(label, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pickingRefresh = false }) { Text("Cancel") }
            },
        )
    }
}

/** One settings page: a top bar with its name and a back arrow, then its grouped rows. */
@Composable
private fun SettingsPage(
    title: String,
    onBack: () -> Unit,
    content: LazyListScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(title) },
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
                bottom = 32.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            content = content,
        )
    }
}

private val REFRESH_OPTIONS = listOf(
    0 to "Manual — refresh when the feed opens",
    60 to "Every hour",
    180 to "Every 3 hours",
    360 to "Every 6 hours",
    720 to "Every 12 hours",
    1440 to "Once a day",
)

private val KEEP_OPTIONS = listOf(
    7 to "One week",
    30 to "30 days",
    90 to "90 days",
    365 to "One year",
)

private fun keepLabel(days: Int): String = when (days) {
    7 -> "One week"
    30 -> "30 days"
    90 -> "90 days"
    365 -> "One year"
    else -> "$days days"
}

private fun refreshLabel(minutes: Int): String = when (minutes) {
    0 -> "Manual — refresh when the feed opens"
    60 -> "Every hour"
    180 -> "Every 3 hours"
    360 -> "Every 6 hours"
    720 -> "Every 12 hours"
    1440 -> "Once a day"
    else -> "Every $minutes minutes"
}

/** The gap Loom leaves between untitled groups of cards. */
@Composable
private fun GroupGap() {
    Spacer(Modifier.height(16.dp))
}

@Composable
private fun SectionHeading(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(start = 8.dp, top = 20.dp, bottom = 6.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun Hint(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** A row that opens one of the pages, drawn the way Loom's preference rows are. */
@Composable
private fun DestinationRow(
    headline: String,
    supporting: String,
    onClick: () -> Unit,
) {
    NavigationRow(headline = headline, supporting = supporting, onClick = onClick)
}

@Composable
private fun NavigationRow(
    headline: String,
    supporting: String,
    onClick: () -> Unit,
) {
    SegmentListItem(
        shape = segmentShape(0, 1),
        headline = headline,
        supporting = supporting,
        onClick = onClick,
        trailing = {
            Icon(
                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
        },
    )
}

/** Loom's tinted card under a switch that needs a system permission switched on. */
@Composable
private fun AccessCard(
    icon: ImageVector,
    title: String,
    body: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 2.dp)
            .clip(segmentShape(0, 1))
            .background(MaterialTheme.colorScheme.primaryContainer)
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

@Composable
private fun StepperRow(
    label: String,
    value: Int,
    range: IntRange,
    onChange: (Int) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(segmentShape(0, 1))
            .background(MaterialTheme.colorScheme.surfaceBright)
            .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        FilledTonalIconButton(
            onClick = { onChange(value - 1) },
            enabled = value > range.first,
            modifier = Modifier.size(40.dp),
        ) {
            Icon(Icons.Rounded.Remove, contentDescription = "Fewer $label")
        }
        Text(
            text = "$value",
            modifier = Modifier.width(42.dp),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        FilledTonalIconButton(
            onClick = { onChange(value + 1) },
            enabled = value < range.last,
            modifier = Modifier.size(40.dp),
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "More $label")
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    supporting: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    SegmentListItem(
        shape = segmentShape(0, 1),
        headline = title,
        supporting = supporting,
        onClick = { onChange(!checked) },
        trailing = { Switch(checked = checked, onCheckedChange = onChange) },
    )
}

/** Two phone-shaped previews, drawn as dots: the home screen with its dock, and the drawer. */
@Composable
private fun GridPreviews(grid: GridConfig) {
    val color = MaterialTheme.colorScheme.primary
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PreviewColumn(
            title = "Home",
            subtitle = "${grid.columns} × ${grid.rows} · dock ${grid.dock}",
            modifier = Modifier.weight(1f),
        ) {
            val dockHeight = size.height * 0.13f
            dots(
                columns = grid.columns,
                rows = grid.rows,
                origin = Offset(0f, 0f),
                area = Size(size.width, size.height - dockHeight - size.height * 0.06f),
                color = color,
            )
            drawRoundRect(
                color.copy(alpha = 0.14f),
                Offset(0f, size.height - dockHeight),
                Size(size.width, dockHeight),
                CornerRadius(dockHeight / 2f),
            )
            dots(
                columns = grid.dock,
                rows = 1,
                origin = Offset(0f, size.height - dockHeight),
                area = Size(size.width, dockHeight),
                color = color,
            )
        }
        PreviewColumn(
            title = "Drawer",
            subtitle = "${grid.drawerColumns} columns",
            modifier = Modifier.weight(1f),
        ) {
            dots(
                columns = grid.drawerColumns,
                rows = 6,
                origin = Offset(0f, size.height * 0.06f),
                area = Size(size.width, size.height * 0.92f),
                color = color,
            )
        }
    }
}

@Composable
private fun PreviewColumn(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    draw: DrawScope.() -> Unit,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.56f),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                onDraw = draw,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(title, style = MaterialTheme.typography.labelLarge)
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun DrawScope.dots(
    columns: Int,
    rows: Int,
    origin: Offset,
    area: Size,
    color: Color,
) {
    if (columns <= 0 || rows <= 0) return
    val cellW = area.width / columns
    val cellH = area.height / rows
    val radius = minOf(cellW, cellH) * 0.3f
    for (row in 0 until rows) {
        for (col in 0 until columns) {
            drawCircle(
                color = color.copy(alpha = 0.75f),
                radius = radius,
                center = Offset(
                    origin.x + cellW * (col + 0.5f),
                    origin.y + cellH * (row + 0.5f),
                ),
            )
        }
    }
}
