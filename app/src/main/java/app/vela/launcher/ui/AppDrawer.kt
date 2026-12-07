/*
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.vela.launcher.data.AppEntry
import app.vela.launcher.data.DrawerTab
import kotlin.math.abs
import kotlin.math.hypot

/** An app being dragged out of the drawer, with the pointer in window coordinates. */
data class DrawerDrag(val app: AppEntry, val position: Offset)

@Composable
fun AppDrawer(
    apps: List<AppEntry>,
    tabs: List<DrawerTab>,
    activeTabId: String?,
    drawerColumns: Int,
    hiddenKeys: Set<String>,
    onSelectTab: (String?) -> Unit,
    onAddTab: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onLaunch: (AppEntry) -> Unit,
    onLongPressApp: (AppEntry) -> Unit,
    onDragStart: (AppEntry, Offset) -> Unit = { _, _ -> },
    onDragMove: (Offset) -> Unit = {},
    onDragEnd: (AppEntry) -> Unit = {},
    onDragCancel: () -> Unit = {},
    /** A downward pull moved the drawer by this many pixels, down positive, on this screen. */
    onPullDrag: (dropPx: Float, heightPx: Float) -> Unit = { _, _ -> },
    /** The pull ended, at this downward speed in px/s; the parent settles it from where it was left. */
    onPullEnd: (Float) -> Unit = {},
    onClose: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var creatingTab by remember { mutableStateOf(false) }
    LaunchedEffect(activeTabId) { query = "" }

    val activeTab = tabs.firstOrNull { it.id == activeTabId }
    val assignedKeys = remember(tabs) { tabs.flatMap { it.appKeys }.toSet() }
    val showingHidden = query.trim().equals("hidden", ignoreCase = true)

    val visibleApps = remember(apps, tabs, activeTabId, query, hiddenKeys, assignedKeys) {
        val inTab = if (activeTab == null) {
            apps.filter { it.key !in assignedKeys }
        } else {
            apps.filter { it.key in activeTab.appKeys }
        }
        val base = if (showingHidden) {
            apps.filter { it.key in hiddenKeys }
        } else {
            inTab.filter { it.key !in hiddenKeys }
        }
        if (query.isBlank() || showingHidden) {
            base
        } else {
            base.filter { it.label.contains(query.trim(), ignoreCase = true) }
        }
    }

    val labels = listOf("All apps") + tabs.map { it.name }
    val selectedIndex = if (activeTab == null) 0 else tabs.indexOfFirst { it.id == activeTab.id } + 1

    fun selectIndex(index: Int) {
        onSelectTab(if (index <= 0) null else tabs[index - 1].id)
    }

    // A downward drag shuts the drawer. One detector watches the whole drawer from its root, in the
    // Initial pass, so it can take a drag before the grid starts scrolling with it: on the grid a
    // downward drag is the drawer's only once the grid has nothing left to scroll back up, and
    // everywhere else (the handle, the search bar, the tabs, an empty tab) there is nothing to
    // scroll, so a downward drag is always the drawer's. It is also the only thing that settles a
    // pull, so a pull can never be cut short while the finger is still down.
    val gridState = rememberLazyGridState()
    var heightPx by remember { mutableFloatStateOf(1f) }
    var pulling by remember { mutableStateOf(false) }
    // This box's origin and the grid's bounds, both in root coordinates, so a drag can be told apart
    // by whether it started on the grid or above it.
    var boxOrigin by remember { mutableStateOf(Offset.Zero) }
    var gridBounds by remember { mutableStateOf(Rect.Zero) }
    val pullNow = rememberUpdatedState(onPullDrag)
    val pullEndNow = rememberUpdatedState(onPullEnd)
    val tracker = remember { VelocityTracker() }

    fun pullBy(distance: Float) {
        // How far the finger went, not where the drawer should be: the slide owns the position and
        // converts this against the height the drawer is moving over.
        pullNow.value(distance, heightPx)
    }

    /** The drag is over: hand the drawer to the parent, with the speed it was released at. */
    fun endPull(velocityY: Float) {
        pulling = false
        pullEndNow.value(velocityY)
    }

    // The same pull for a drag that began as a scroll and reached the top with the finger still
    // moving down, so one continuous drag can scroll the list and then carry the drawer with it.
    val swipeDownToClose = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                // What the grid could not use because it is already at its top is the drawer's.
                if (available.y <= 0f) return Offset.Zero
                pullBy(available.y)
                return Offset(0f, available.y)
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .onSizeChanged { heightPx = it.height.toFloat().coerceAtLeast(1f) }
            .onGloballyPositioned { boxOrigin = it.positionInRoot() }
            .nestedScroll(swipeDownToClose)
            .pointerInput(Unit) {
                val slop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(
                        requireUnconsumed = false,
                        pass = PointerEventPass.Initial,
                    )
                    tracker.resetTracking()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    pulling = false
                    var movedX = 0f
                    var movedY = 0f
                    var decided = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        val delta = change.position - change.previousPosition
                        tracker.addPosition(change.uptimeMillis, change.position)
                        movedX += delta.x
                        movedY += delta.y
                        if (!decided && hypot(movedX, movedY) > slop) {
                            decided = true
                            val onGrid = gridBounds.contains(down.position + boxOrigin)
                            val gridAtTop = gridState.firstVisibleItemIndex == 0 &&
                                gridState.firstVisibleItemScrollOffset == 0
                            // A drag that only gets going after the long-press timeout is a tile
                            // being carried out of the drawer, not a pull.
                            val early = change.uptimeMillis - down.uptimeMillis <
                                viewConfiguration.longPressTimeoutMillis
                            pulling = early && movedY > 0f && abs(movedY) > abs(movedX) &&
                                (!onGrid || gridAtTop)
                        }
                        if (pulling) {
                            // The drawer moves by the raw distance measured above, before this change
                            // is claimed: a pull that read a consumed change would stall at zero.
                            pullBy(delta.y)
                            // Consumed in the Initial pass, so the grid never starts a scroll of its
                            // own for this drag.
                            change.consume()
                        }
                    }
                    endPull(tracker.calculateVelocity().y)
                }
            },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding(),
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
                    placeholder = "Search apps",
                    modifier = Modifier.padding(horizontal = PageGutter),
                    icon = Icons.Rounded.Search,
                    trailingIcon = Icons.Rounded.Settings,
                    trailingDescription = "Home settings",
                    onTrailingClick = onOpenSettings,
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
                SectionLabel(
                    text = "Hidden apps",
                    modifier = Modifier.padding(horizontal = PageGutter, vertical = 4.dp),
                )
            }

            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    // Where the grid sits, so a drag that starts on it can be told from one that
                    // starts on the header above it.
                    .onGloballyPositioned { gridBounds = it.boundsInRoot() }
                    // Left and right on the grid move between tabs, like Loom.
                    .pointerInput(labels.size, selectedIndex) {
                        var dragged = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { dragged = 0f },
                            onHorizontalDrag = { _, amount -> dragged += amount },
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
                if (visibleApps.isEmpty()) {
                    Box(Modifier.fillMaxSize()) {
                        EmptyState(
                            icon = Icons.Rounded.Search,
                            title = when {
                                showingHidden -> "No hidden apps"
                                activeTab == null -> "No apps match"
                                else -> "This tab is empty"
                            },
                            body = when {
                                showingHidden ->
                                    "Long-press an app and choose Hide from drawer. It will show up here."
                                activeTab == null -> "Try a different search."
                                else ->
                                    "Long-press any app to add it to \"${activeTab.name}\", or use the edit button to rename and fill your tabs."
                            },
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
                                iconSize = if (drawerColumns >= 7) 40.dp else 50.dp,
                                isHidden = app.key in hiddenKeys,
                                onLaunch = onLaunch,
                                onLongPress = onLongPressApp,
                                onDragStart = onDragStart,
                                onDragMove = onDragMove,
                                onDragEnd = onDragEnd,
                                onDragCancel = onDragCancel,
                            )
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

/** Names a new drawer tab, as Loom's "+" chip does before it creates one. */
@Composable
private fun NewTabDialog(onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    var value by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New tab") },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                singleLine = true,
                label = { Text("Tab name") },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onCreate(value.trim()) },
                enabled = value.isNotBlank(),
            ) { Text("Create") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppTile(
    app: AppEntry,
    iconSize: androidx.compose.ui.unit.Dp,
    isHidden: Boolean,
    onLaunch: (AppEntry) -> Unit,
    onLongPress: (AppEntry) -> Unit,
    onDragStart: (AppEntry, Offset) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDragEnd: (AppEntry) -> Unit,
    onDragCancel: () -> Unit,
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
            text = if (isHidden) "${app.label} · hidden" else app.label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
