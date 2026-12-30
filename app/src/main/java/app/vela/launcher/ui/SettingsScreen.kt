/**
 * Home settings, as in Loom: notification dots, the grid, drawer tabs, the feed, gestures, app
 * names, new apps on the home screen, backup and restore, rotation and the home screen lock. The
 * root page and each sub-page are grouped cards under headings, the same as the family's settings.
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Accessibility
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.RssFeed
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.vela.launcher.R
import app.vela.launcher.data.GridConfig
import app.vela.launcher.data.LauncherSettings
import app.vela.launcher.data.LayoutData
import app.vela.launcher.util.Licences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class SettingsPage { Root, Grid, Feed, Gestures, Backup, Licences }

/** Home settings; see the file description. Changes go straight to [vm]. */
@Composable
fun SettingsScreen(
    vm: LauncherViewModel,
    settings: LauncherSettings,
    layout: LayoutData,
    notificationAccess: Boolean,
    accessibilityEnabled: Boolean,
    onOpenNotificationAccess: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onEditTabs: () -> Unit,
    onManageFeeds: () -> Unit,
    onImportBackup: (Uri) -> Unit,
    onBack: () -> Unit,
) {
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri -> if (uri != null) vm.exportBackup(uri) }
    // A backup that was picked, until the person confirms that it may replace what is there.
    var restoring by remember { mutableStateOf<Uri?>(null) }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> restoring = uri }
    var page by remember { mutableStateOf(SettingsPage.Root) }
    var pickingRefresh by remember { mutableStateOf(false) }
    var pickingKeep by remember { mutableStateOf(false) }
    var pickingTextSize by remember { mutableStateOf(false) }
    val grid = layout.grid
    val s = settings

    BackHandler(enabled = page != SettingsPage.Root) { page = SettingsPage.Root }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        when (page) {
            SettingsPage.Root -> SettingsPage(stringResource(R.string.home_settings), onBack = onBack) {
                section(R.string.settings_section_home) {
                    add {
                        SwitchRow(
                            Icons.Rounded.Notifications,
                            stringResource(R.string.settings_dots),
                            stringResource(R.string.settings_dots_summary),
                            s.notificationDots,
                            it,
                        ) { on -> vm.edit { setNotificationDots(on) } }
                    }
                    add {
                        NavRow(
                            Icons.Rounded.GridView,
                            stringResource(R.string.settings_grid),
                            stringResource(R.string.settings_grid_summary, grid.columns, grid.rows, grid.dock, grid.drawerColumns),
                            it,
                        ) { page = SettingsPage.Grid }
                    }
                    add {
                        SwitchRow(
                            Icons.Rounded.Title,
                            stringResource(R.string.settings_labels),
                            stringResource(R.string.settings_labels_summary),
                            s.showHomeLabels,
                            it,
                        ) { on -> vm.edit { setShowHomeLabels(on) } }
                    }
                    add {
                        SwitchRow(
                            Icons.Rounded.Add,
                            stringResource(R.string.settings_add_new_apps),
                            stringResource(R.string.settings_add_new_apps_summary),
                            s.addNewApps,
                            it,
                        ) { on -> vm.edit { setAddNewApps(on) } }
                    }
                }
                if (s.notificationDots && !notificationAccess) {
                    item {
                        AccessCard(
                            Icons.Rounded.Notifications,
                            stringResource(R.string.settings_dots_access),
                            stringResource(R.string.settings_dots_access_body),
                            onOpenNotificationAccess,
                        )
                    }
                }
                section(R.string.settings_section_drawer_feed) {
                    add {
                        NavRow(
                            Icons.Rounded.Folder,
                            stringResource(R.string.settings_tabs),
                            if (layout.tabs.isEmpty()) {
                                stringResource(R.string.settings_tabs_none)
                            } else {
                                pluralStringResource(R.plurals.settings_tab_count, layout.tabs.size, layout.tabs.size)
                            },
                            it,
                            onEditTabs,
                        )
                    }
                    add {
                        NavRow(
                            Icons.Rounded.RssFeed,
                            stringResource(R.string.settings_feed),
                            if (!s.feedEnabled) {
                                stringResource(R.string.off)
                            } else {
                                pluralStringResource(R.plurals.settings_feed_on, layout.feeds.size, layout.feeds.size)
                            },
                            it,
                        ) { page = SettingsPage.Feed }
                    }
                    add {
                        NavRow(
                            Icons.Rounded.Gesture,
                            stringResource(R.string.settings_gestures),
                            stringResource(R.string.settings_gestures_summary),
                            it,
                        ) { page = SettingsPage.Gestures }
                    }
                }
                section(R.string.settings_section_layout) {
                    add {
                        SwitchRow(
                            Icons.Rounded.ScreenRotation,
                            stringResource(R.string.settings_rotation),
                            stringResource(R.string.settings_rotation_summary),
                            s.rotateHome,
                            it,
                        ) { on -> vm.edit { setRotateHome(on) } }
                    }
                    add {
                        SwitchRow(
                            Icons.Rounded.Lock,
                            stringResource(R.string.lock_desktop),
                            stringResource(R.string.settings_lock_summary),
                            s.homeLock,
                            it,
                        ) { on -> vm.setHomeLock(on) }
                    }
                    add {
                        NavRow(
                            Icons.Rounded.Backup,
                            stringResource(R.string.settings_backup),
                            stringResource(R.string.settings_backup_summary),
                            it,
                        ) { page = SettingsPage.Backup }
                    }
                }
                section(R.string.settings_section_about) {
                    add {
                        NavRow(
                            Icons.Rounded.Info,
                            stringResource(R.string.settings_licences),
                            stringResource(R.string.settings_licences_summary),
                            it,
                        ) { page = SettingsPage.Licences }
                    }
                }
            }

            SettingsPage.Grid -> SettingsPage(stringResource(R.string.settings_grid), onBack = { page = SettingsPage.Root }) {
                item { GridPreviews(grid) }
                section(R.string.settings_grid_home) {
                    add { StepperRow(stringResource(R.string.settings_columns), grid.columns, GridConfig.Columns, it) { n -> vm.setGrid(grid.copy(columns = n)) } }
                    add { StepperRow(stringResource(R.string.settings_rows), grid.rows, GridConfig.Rows, it) { n -> vm.setGrid(grid.copy(rows = n)) } }
                    add { StepperRow(stringResource(R.string.settings_dock_icons), grid.dock, GridConfig.Columns, it) { n -> vm.setGrid(grid.copy(dock = n)) } }
                }
                section(R.string.settings_grid_drawer) {
                    add {
                        StepperRow(stringResource(R.string.settings_columns), grid.drawerColumns, GridConfig.Columns, it) { n ->
                            vm.setGrid(grid.copy(drawerColumns = n))
                        }
                    }
                }
                item { Hint(stringResource(R.string.settings_grid_hint)) }
            }

            SettingsPage.Gestures -> SettingsPage(stringResource(R.string.settings_gestures), onBack = { page = SettingsPage.Root }) {
                section(null) {
                    add {
                        SwitchRow(
                            Icons.Rounded.TouchApp,
                            stringResource(R.string.settings_double_tap),
                            stringResource(R.string.settings_double_tap_summary),
                            s.doubleTapLock,
                            it,
                        ) { on -> vm.edit { setDoubleTapLock(on) } }
                    }
                    add {
                        SwitchRow(
                            Icons.Rounded.ExpandMore,
                            stringResource(R.string.settings_swipe_down),
                            stringResource(R.string.settings_swipe_down_summary),
                            s.swipeDownNotifications,
                            it,
                        ) { on -> vm.edit { setSwipeDownNotifications(on) } }
                    }
                }
                if (!accessibilityEnabled && (s.doubleTapLock || s.swipeDownNotifications)) {
                    item {
                        AccessCard(
                            Icons.Rounded.Accessibility,
                            stringResource(R.string.settings_gestures_access),
                            stringResource(R.string.settings_gestures_access_body),
                            onOpenAccessibility,
                        )
                    }
                }
            }

            SettingsPage.Feed -> SettingsPage(stringResource(R.string.settings_feed), onBack = { page = SettingsPage.Root }) {
                section(R.string.settings_section_page) {
                    add {
                        SwitchRow(
                            Icons.Rounded.RssFeed,
                            stringResource(R.string.settings_feed_page),
                            stringResource(R.string.settings_feed_page_summary),
                            s.feedEnabled,
                            it,
                        ) { on -> vm.edit { setFeedEnabled(on) } }
                    }
                    add {
                        SwitchRow(
                            Icons.Rounded.Image,
                            stringResource(R.string.settings_large_images),
                            stringResource(R.string.settings_large_images_summary),
                            s.feedLargeImages,
                            it,
                        ) { on -> vm.edit { setFeedLargeImages(on) } }
                    }
                    add {
                        NavRow(
                            Icons.Rounded.TextFields,
                            stringResource(R.string.settings_text_size),
                            stringResource(TEXT_SIZES.getOrElse(s.feedTextSize) { TEXT_SIZES[1] }),
                            it,
                        ) { pickingTextSize = true }
                    }
                }
                section(R.string.settings_section_top) {
                    add {
                        SwitchRow(
                            Icons.Rounded.Widgets,
                            stringResource(R.string.settings_widget_first),
                            stringResource(R.string.settings_widget_first_summary),
                            s.feedWidgetFirst,
                            it,
                        ) { on -> vm.edit { setFeedWidgetFirst(on) } }
                    }
                }
                section(R.string.settings_section_refreshing) {
                    add {
                        NavRow(
                            Icons.Rounded.Schedule,
                            stringResource(R.string.settings_refresh),
                            stringResource(refreshLabel(s.feedRefreshMinutes)),
                            it,
                        ) { pickingRefresh = true }
                    }
                    add {
                        SwitchRow(
                            Icons.Rounded.Wifi,
                            stringResource(R.string.settings_wifi_only),
                            stringResource(R.string.settings_wifi_only_summary),
                            s.feedWifiOnly,
                            it,
                        ) { on -> vm.edit { setFeedWifiOnly(on) } }
                    }
                    add {
                        NavRow(
                            Icons.Rounded.DeleteSweep,
                            stringResource(R.string.settings_keep),
                            keepLabel(s.feedKeepDays),
                            it,
                        ) { pickingKeep = true }
                    }
                }
                section(R.string.settings_section_sources) {
                    add {
                        NavRow(
                            Icons.Rounded.ViewAgenda,
                            stringResource(R.string.settings_sources),
                            pluralStringResource(R.plurals.settings_source_count, layout.feeds.size, layout.feeds.size),
                            it,
                            onManageFeeds,
                        )
                    }
                }
            }

            SettingsPage.Backup -> SettingsPage(stringResource(R.string.settings_backup), onBack = { page = SettingsPage.Root }) {
                section(null) {
                    add {
                        NavRow(
                            Icons.Rounded.Save,
                            stringResource(R.string.settings_backup_save),
                            stringResource(R.string.settings_backup_save_summary),
                            it,
                        ) { exportLauncher.launch("vela-backup.zip") }
                    }
                    add {
                        NavRow(
                            Icons.Rounded.FileUpload,
                            stringResource(R.string.settings_backup_restore),
                            stringResource(R.string.settings_backup_restore_summary),
                            it,
                        ) {
                            importLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                        }
                    }
                }
                item { Hint(stringResource(R.string.settings_backup_hint)) }
            }

            SettingsPage.Licences -> LicencesPage(onBack = { page = SettingsPage.Root })
        }
    }

    restoring?.let { uri ->
        AlertDialog(
            onDismissRequest = { restoring = null },
            title = { Text(stringResource(R.string.settings_backup_restore_ask)) },
            text = { Text(stringResource(R.string.settings_backup_restore_ask_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        restoring = null
                        onImportBackup(uri)
                    },
                ) { Text(stringResource(R.string.restore)) }
            },
            dismissButton = {
                TextButton(onClick = { restoring = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
    if (pickingKeep) {
        ChoiceDialog(
            title = stringResource(R.string.settings_keep),
            options = KEEP_OPTIONS.map { days -> days to keepLabel(days) },
            selected = s.feedKeepDays,
            onPick = { days -> vm.edit { setFeedKeepDays(days) } },
            onDismiss = { pickingKeep = false },
        )
    }
    if (pickingRefresh) {
        ChoiceDialog(
            title = stringResource(R.string.settings_refresh),
            options = REFRESH_OPTIONS.map { minutes -> minutes to stringResource(refreshLabel(minutes)) },
            selected = s.feedRefreshMinutes,
            onPick = { minutes -> vm.edit { setFeedRefreshMinutes(minutes) } },
            onDismiss = { pickingRefresh = false },
        )
    }
    if (pickingTextSize) {
        ChoiceDialog(
            title = stringResource(R.string.settings_text_size),
            options = TEXT_SIZES.mapIndexed { index, label -> index to stringResource(label) },
            selected = s.feedTextSize,
            onPick = { step -> vm.edit { setFeedTextSize(step) } },
            onDismiss = { pickingTextSize = false },
        )
    }
}

/** Who made what Vela is built with, then the licences in full. */
@Composable
private fun LicencesPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val credits by produceState(emptyList<String>()) {
        value = withContext(Dispatchers.IO) { Licences.read(context, Licences.CREDITS) }
    }
    val licences by produceState(emptyList<Pair<String, List<String>>>()) {
        value = withContext(Dispatchers.IO) {
            Licences.texts.map { (name, file) -> name to Licences.read(context, file) }
        }
    }
    SettingsPage(stringResource(R.string.settings_licences), onBack) {
        items(credits) { Hint(it) }
        licences.forEach { (name, paragraphs) ->
            item { SectionHeader(name, start = 16.dp) }
            items(paragraphs) { Hint(it) }
        }
    }
}

/** Rows collected for one grouped card; each gets the shape of its place in the card. */
private class SectionRows {
    val rows = mutableListOf<@Composable (androidx.compose.ui.graphics.Shape) -> Unit>()

    fun add(row: @Composable (androidx.compose.ui.graphics.Shape) -> Unit) {
        rows += row
    }
}

/** A heading (none when [title] is null) and its rows as one grouped card. */
private fun LazyListScope.section(title: Int?, build: SectionRows.() -> Unit) {
    val rows = SectionRows().apply(build).rows
    if (title != null) {
        item { SectionHeader(stringResource(title), start = 16.dp) }
    } else {
        item { Spacer(Modifier.height(8.dp)) }
    }
    rows.forEachIndexed { index, row ->
        item {
            Box(Modifier.padding(bottom = if (index < rows.lastIndex) SEGMENT_GAP else 0.dp)) {
                row(segmentShape(index, rows.size))
            }
        }
    }
}

/** One settings page: the family's top bar with back, then its grouped rows. */
@Composable
private fun SettingsPage(
    title: String,
    onBack: () -> Unit,
    content: LazyListScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        BackTopBar(title = title, onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = PageGutter, end = PageGutter, top = 0.dp, bottom = 32.dp),
            content = {
                content()
                item { Spacer(Modifier.navigationBarsPadding()) }
            },
        )
    }
}

@Composable
private fun SwitchRow(
    icon: ImageVector,
    title: String,
    summary: String,
    checked: Boolean,
    shape: androidx.compose.ui.graphics.Shape,
    onChange: (Boolean) -> Unit,
) {
    ListRow(
        title = title,
        summary = summary,
        icon = icon,
        shape = shape,
        onClick = { onChange(!checked) },
        trailing = { Switch(checked = checked, onCheckedChange = onChange) },
    )
}

@Composable
private fun NavRow(
    icon: ImageVector,
    title: String,
    summary: String,
    shape: androidx.compose.ui.graphics.Shape,
    onClick: () -> Unit,
) {
    ListRow(
        title = title,
        summary = summary,
        icon = icon,
        shape = shape,
        onClick = onClick,
        trailing = {
            Icon(
                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    )
}

@Composable
private fun StepperRow(
    label: String,
    value: Int,
    range: IntRange,
    shape: androidx.compose.ui.graphics.Shape,
    onChange: (Int) -> Unit,
) {
    ListRow(
        title = label,
        shape = shape,
        trailing = { SizeStepper(value = value, range = range, label = label, onChange = onChange) },
    )
}

/** A card in the accent colour asking for an Android permission a feature needs. */
@Composable
private fun AccessCard(icon: ImageVector, title: String, body: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = segmentShape(0, 1),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(body, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** A dialog of radio choices; picking one closes it. */
@Composable
private fun <T> ChoiceDialog(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onPick: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                options.forEach { (value, label) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onDismiss()
                                onPick(value)
                            }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = value == selected,
                            onClick = {
                                onDismiss()
                                onPick(value)
                            },
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private val TEXT_SIZES = listOf(
    R.string.text_size_small,
    R.string.text_size_normal,
    R.string.text_size_large,
    R.string.text_size_larger,
    R.string.text_size_largest,
)

private val REFRESH_OPTIONS = listOf(0, 60, 180, 360, 720, 1440)

private val KEEP_OPTIONS = listOf(7, 30, 90, 365)

@Composable
private fun keepLabel(days: Int): String = when (days) {
    7 -> stringResource(R.string.keep_week)
    365 -> stringResource(R.string.keep_year)
    else -> pluralStringResource(R.plurals.keep_days, days, days)
}

private fun refreshLabel(minutes: Int): Int = when (minutes) {
    0 -> R.string.refresh_manual
    60 -> R.string.refresh_hour
    180 -> R.string.refresh_3h
    360 -> R.string.refresh_6h
    720 -> R.string.refresh_12h
    else -> R.string.refresh_day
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
            title = stringResource(R.string.settings_grid_home),
            subtitle = stringResource(R.string.settings_grid_home_preview, grid.columns, grid.rows, grid.dock),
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
            title = stringResource(R.string.settings_grid_drawer),
            subtitle = pluralStringResource(R.plurals.settings_columns, grid.drawerColumns, grid.drawerColumns),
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
            color = MaterialTheme.colorScheme.surfaceBright,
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
