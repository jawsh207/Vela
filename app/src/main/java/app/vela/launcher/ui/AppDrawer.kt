/**
 * The app drawer: a full-height sheet that rises from the dock and follows the finger, both on the
 * way up and when pulled back down. Tabs are the user's own categories; "All apps" is always
 * present and is not stored.
 *
 * Laid out like Home in the other apps: a circular search pill at the top with the settings gear
 * at its right edge, the connected tab selector under it, then the grid. The selector ends with
 * a "+" for a new tab, as in Loom. As in Loom, an app that lives in a tab is shown only there, and
 * typing "hidden" lists the apps hidden from the drawer.
 */
package app.vela.launcher.ui

import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Work
import androidx.compose.foundation.lazy.grid.GridItemSpan
import app.vela.launcher.data.ProfileKind
import app.vela.launcher.data.searchByName
import app.vela.launcher.data.ProfileInfo
import app.vela.launcher.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.vela.launcher.data.AppEntry
import app.vela.launcher.data.DrawerTab
import kotlin.math.abs
import kotlin.math.hypot


/** The app drawer: search, tabs, the apps of the chosen tab, and the work and Private Space rows. */
@Composable
fun AppDrawer(
    /** Whether any of it is on screen. It is kept while shut, and starts afresh each time it opens. */
    shown: Boolean,
    apps: List<AppEntry>,
    tabs: List<DrawerTab>,
    activeTabId: String?,
    drawerColumns: Int,
    /** The size of the apps' icons; see [rememberIconSizes]. */
    iconSize: Dp,
    hiddenKeys: Set<String>,
    /** The phone's profiles, for the Private Space section and the work apps switch. */
    profiles: List<ProfileInfo>,
    onSetProfilePaused: (ProfileInfo, Boolean) -> Unit,
    onSelectTab: (String?) -> Unit,
    onAddTab: (String) -> Unit,
    /** The "+" at the end of a tab: choose the apps in the tab with this id. */
    onAddToTab: (String) -> Unit = {},
    onOpenSettings: () -> Unit,
    onLaunch: (AppEntry) -> Unit,
    onLongPressApp: (AppEntry) -> Unit,
    onDragStart: (AppEntry, Offset) -> Unit = { _, _ -> },
    onDragMove: (Offset) -> Unit = {},
    onDragEnd: (AppEntry) -> Unit = {},
    /** A downward pull moved the drawer by this many pixels, down positive, on this screen. */
    onPullDrag: (dropPx: Float, heightPx: Float) -> Unit = { _, _ -> },
    /** The pull ended, at this downward speed in px/s; the parent settles it from where it was left. */
    onPullEnd: (Float) -> Unit = {},
    /**
     * How far the drawer is pushed down from fully open, in pixels. The drawer moves with the
     * finger, so a touch is measured in screen terms by adding this back; measured inside the
     * moving drawer, the finger would seem to barely move.
     */
    slideOffsetPx: () -> Float = { 0f },
    onClose: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var creatingTab by remember { mutableStateOf(false) }
    LaunchedEffect(activeTabId) { query = "" }

    val activeTab = tabs.firstOrNull { it.id == activeTabId }
    val assignedKeys = remember(tabs) { tabs.flatMap { it.appKeys }.toSet() }
    val showingHidden = query.trim().equals("hidden", ignoreCase = true)

    // Private Space apps live only in their own section at the end of All apps, as Android asks
    // of launchers: never in tabs, search results or the hidden list.
    val privateProfile = profiles.firstOrNull { it.kind == ProfileKind.PRIVATE }
    val workProfile = profiles.firstOrNull { it.kind == ProfileKind.WORK }
    val privateApps = remember(apps) { apps.filter { it.profileKind == ProfileKind.PRIVATE } }
    val regularApps = remember(apps) { apps.filter { it.profileKind != ProfileKind.PRIVATE } }

    val visibleApps = remember(regularApps, tabs, activeTabId, query, hiddenKeys, assignedKeys) {
        val apps = regularApps
        val inTab = if (activeTab == null) {
            apps.filter { it.tabKey !in assignedKeys }
        } else {
            apps.filter { it.tabKey in activeTab.appKeys }
        }
        val base = if (showingHidden) {
            apps.filter { it.key in hiddenKeys }
        } else {
            inTab.filter { it.key !in hiddenKeys }
        }
        if (query.isBlank() || showingHidden) {
            base
        } else {
            // Every app, whichever tab it is in: someone searching wants the app, not its tab.
            searchByName(apps.filter { it.key !in hiddenKeys }, query) { it.label }
        }
    }

    val labels = listOf(stringResource(R.string.drawer_all_apps)) + tabs.map { it.name }
    val showProfileSections = activeTab == null && query.isBlank()
    // A tab ends with a "+" for choosing its apps, so it shows even while the tab is still empty.
    val showAddTile = activeTab != null && query.isBlank()
    val selectedIndex = if (activeTab == null) 0 else tabs.indexOfFirst { it.id == activeTab.id } + 1

    fun selectIndex(index: Int) {
        onSelectTab(if (index <= 0) null else tabs[index - 1].id)
    }

    // A downward drag shuts the drawer. One detector watches the whole drawer from its root, in the
    // Initial pass, so it can take a drag before the grid scrolls with it. Above the grid (the
    // handle, the search bar, the tabs) a downward drag is always the drawer's. On the grid it is
    // the drawer's whenever the grid is at its top: from the start, or from the moment a scroll
    // reaches the top with the finger still going down, so one drag can scroll and then close.
    // Once an app has been held, for its menu or to carry it out, the drag is never a pull.
    val gridState = rememberLazyGridState()
    // True from an app's long press until the next touch: the finger is that app's, not the drawer's.
    var appHeld by remember { mutableStateOf(false) }
    // The tabs run the way the language reads, and so does a swipe between them.
    val rightToLeft = LocalLayoutDirection.current == LayoutDirection.Rtl
    val focus = LocalFocusManager.current
    val wasShown = remember { mutableStateOf(shown) }
    LaunchedEffect(shown) {
        // Only on the way out: the home screen may have the focus while the drawer is first built.
        if (!shown && wasShown.value) {
            query = ""
            creatingTab = false
            appHeld = false
            focus.clearFocus()
            gridState.scrollToItem(0)
        }
        wasShown.value = shown
    }
    var heightPx by remember { mutableFloatStateOf(1f) }
    // The drawer's and the grid's layouts, so a drag can be told apart by whether it started on the
    // grid. The grid's place is worked out relative to the drawer when asked, so it stays right
    // while the drawer slides.
    var boxCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var gridCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val pullNow = rememberUpdatedState(onPullDrag)
    val pullEndNow = rememberUpdatedState(onPullEnd)
    val offsetNow = rememberUpdatedState(slideOffsetPx)
    val tracker = remember { VelocityTracker() }

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { heightPx = it.height.toFloat().coerceAtLeast(1f) }
            .onGloballyPositioned { boxCoords = it }
            .pointerInput(Unit) {
                val slop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(
                        requireUnconsumed = false,
                        pass = PointerEventPass.Initial,
                    )
                    // Screen positions: where the finger is in the drawer, plus how far the
                    // drawer itself has been pushed down.
                    fun screenY(y: Float) = y + offsetNow.value()
                    var lastY = screenY(down.position.y)
                    tracker.resetTracking()
                    tracker.addPosition(down.uptimeMillis, Offset(down.position.x, lastY))
                    appHeld = false
                    var pulling = false
                    var movedX = 0f
                    var movedY = 0f
                    var vertical = false
                    var decided = false
                    val box = boxCoords
                    val grid = gridCoords
                    val onGrid = box != null && grid != null && grid.isAttached && box.isAttached &&
                        box.localBoundingBoxOf(grid).contains(down.position)
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        val y = screenY(change.position.y)
                        val dy = y - lastY
                        lastY = y
                        tracker.addPosition(change.uptimeMillis, Offset(change.position.x, y))
                        movedX += change.position.x - change.previousPosition.x
                        movedY += dy
                        if (!decided && hypot(movedX, movedY) > slop) {
                            decided = true
                            vertical = abs(movedY) > abs(movedX)
                        }
                        if (!pulling && decided && vertical && !appHeld && dy > 0f) {
                            val gridAtTop = gridState.firstVisibleItemIndex == 0 &&
                                gridState.firstVisibleItemScrollOffset == 0
                            pulling = !onGrid || gridAtTop
                        }
                        if (pulling) {
                            pullNow.value(dy, heightPx)
                            // Claimed in the Initial pass, so the grid stops scrolling with it.
                            change.consume()
                        }
                    }
                    if (pulling) pullEndNow.value(tracker.calculateVelocity().y)
                }
            },
    ) {
        // The sheet itself starts below the status bar, so its rounded corners show when it's open.
        val corner = rememberSheetCorner()
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .clip(RoundedCornerShape(topStart = corner, topEnd = corner))
                .background(MaterialTheme.colorScheme.background),
        ) {
            // The drag handle, search bar and tabs sit above the grid, where there is nothing to
            // scroll, so a drag here carries the drawer down directly. A vertical drag inside the
            // grid still belongs to the grid until it reaches its top.
            Column(Modifier.fillMaxWidth()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .size(width = 36.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.outlineVariant)
                            .clickable(onClick = onClose),
                    )
                }

                Spacer(Modifier.height(14.dp))

                SearchPill(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = stringResource(R.string.drawer_search),
                    modifier = Modifier.padding(horizontal = PageGutter),
                    icon = Icons.Rounded.Search,
                    trailingIcon = Icons.Rounded.Settings,
                    trailingDescription = stringResource(R.string.home_settings),
                    onTrailingClick = onOpenSettings,
                    onSearch = {
                        if (query.isNotBlank() && !showingHidden) visibleApps.firstOrNull()?.let(onLaunch)
                    },
                )

                Spacer(Modifier.height(12.dp))

                ConnectedTabs(
                    labels = labels,
                    selectedIndex = selectedIndex,
                    onSelect = { index -> selectIndex(index) },
                    modifier = Modifier.padding(horizontal = PageGutter),
                    onAdd = { creatingTab = true },
                )

                Spacer(Modifier.height(12.dp))
            }

            if (showingHidden) {
                SectionHeader(stringResource(R.string.drawer_hidden_apps))
            }

            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    // Where the grid sits, so a drag that starts on it can be told from one that
                    // starts on the header above it.
                    .onGloballyPositioned { gridCoords = it }
                    // Left and right on the grid move between tabs, like Loom.
                    .pointerInput(labels.size, selectedIndex, rightToLeft) {
                        var dragged = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { dragged = 0f },
                            onHorizontalDrag = { _, amount -> dragged += if (rightToLeft) -amount else amount },
                            onDragEnd = {
                                val threshold = 72.dp.toPx()
                                when {
                                    dragged < -threshold && selectedIndex < labels.lastIndex ->
                                        selectIndex(selectedIndex + 1)
                                    dragged > threshold && selectedIndex > 0 ->
                                        selectIndex(selectedIndex - 1)
                                }
                            },
                        )
                    },
            ) {
                if (visibleApps.isEmpty() && !showAddTile &&
                    !(showProfileSections && (privateProfile != null || workProfile != null))
                ) {
                    Box(Modifier.fillMaxSize()) {
                        EmptyState(
                            icon = Icons.Rounded.Search,
                            // A tab is never empty here: it shows its "+" instead.
                            title = stringResource(
                                if (showingHidden) R.string.drawer_no_hidden else R.string.drawer_no_match,
                            ),
                            body = stringResource(
                                if (showingHidden) R.string.drawer_no_hidden_body else R.string.drawer_no_match_body,
                            ),
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(drawerColumns.coerceIn(3, 8)),
                        state = gridState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = PageGutter,
                            end = PageGutter,
                            top = 4.dp,
                            bottom = 28.dp,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(visibleApps, key = { it.key }) { app ->
                            AppTile(
                                app = app,
                                iconSize = iconSize,
                                isHidden = app.key in hiddenKeys,
                                onLaunch = onLaunch,
                                onLongPress = onLongPressApp,
                                onHeld = { appHeld = true },
                                onDragStart = onDragStart,
                                onDragMove = onDragMove,
                                onDragEnd = onDragEnd,
                            )
                        }
                        if (showAddTile && activeTab != null) {
                            item(key = "add-to-tab") {
                                AddAppsTile(iconSize = iconSize, onClick = { onAddToTab(activeTab.id) })
                            }
                        }
                        if (showProfileSections && workProfile != null) {
                            item(key = "work", span = { GridItemSpan(maxLineSpan) }) {
                                ProfileRow(
                                    icon = Icons.Rounded.Work,
                                    title = stringResource(R.string.drawer_work_apps),
                                    summary = stringResource(
                                        if (workProfile.paused) R.string.drawer_work_paused else R.string.drawer_work_on,
                                    ),
                                    checked = !workProfile.paused,
                                    onChange = { on -> onSetProfilePaused(workProfile, !on) },
                                )
                            }
                        }
                        if (showProfileSections && privateProfile != null) {
                            item(key = "private", span = { GridItemSpan(maxLineSpan) }) {
                                ProfileRow(
                                    icon = if (privateProfile.paused) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                    title = stringResource(R.string.drawer_private_space),
                                    summary = stringResource(
                                        if (privateProfile.paused) R.string.drawer_private_locked else R.string.drawer_private_unlocked,
                                    ),
                                    checked = !privateProfile.paused,
                                    onChange = { open -> onSetProfilePaused(privateProfile, !open) },
                                )
                            }
                            if (!privateProfile.paused) {
                                items(privateApps, key = { it.key }) { app ->
                                    AppTile(
                                        app = app,
                                        iconSize = iconSize,
                                        isHidden = false,
                                        onLaunch = onLaunch,
                                        onLongPress = onLongPressApp,
                                        onHeld = { appHeld = true },
                                        onDragStart = onDragStart,
                                        onDragMove = onDragMove,
                                        onDragEnd = onDragEnd,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (creatingTab) {
        NewTabDialog(
            onDismiss = { creatingTab = false },
            onCreate = { name ->
                creatingTab = false
                onAddTab(name)
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppTile(
    app: AppEntry,
    iconSize: Dp,
    isHidden: Boolean,
    onLaunch: (AppEntry) -> Unit,
    onLongPress: (AppEntry) -> Unit,
    onHeld: () -> Unit,
    onDragStart: (AppEntry, Offset) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDragEnd: (AppEntry) -> Unit,
) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    var draggingOut by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .onGloballyPositioned { origin = it.positionInRoot() }
            .clip(RoundedCornerShape(18.dp))
            .tileGestures(
                key = app.key,
                dragThreshold = 12.dp,
                onTap = { onLaunch(app) },
                onLongPress = { onLongPress(app) },
                onHeld = onHeld,
                onDragStart = { draggingOut = false },
                onDrag = { position, _ ->
                    val root = origin + position
                    if (!draggingOut) {
                        draggingOut = true
                        onDragStart(app, root)
                    }
                    onDragMove(root)
                },
                onDragEnd = {
                    draggingOut = false
                    onDragEnd(app)
                },
            )
            .padding(vertical = 8.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AppIcon(app, Modifier.size(iconSize))
        Spacer(Modifier.height(7.dp))
        Text(
            text = if (isHidden) stringResource(R.string.drawer_hidden_label, app.label) else app.label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * A switch row across the drawer's width: pause or resume work apps, lock or unlock Private Space.
 * Unlocking Private Space shows Android's own lock screen first.
 */
@Composable
private fun ProfileRow(
    icon: ImageVector,
    title: String,
    summary: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    ListRow(
        title = title,
        summary = summary,
        icon = icon,
        shape = segmentShape(0, 1),
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
        onClick = { onChange(!checked) },
        trailing = { Switch(checked = checked, onCheckedChange = onChange) },
    )
}

/** The "+" at the end of a drawer tab, laid out like an app, that opens the tab's app checklist. */
@Composable
private fun AddAppsTile(iconSize: Dp, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(iconSize)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Add,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(iconSize * 0.5f),
            )
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = stringResource(R.string.drawer_add_apps),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
