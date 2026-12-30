/**
 * Creates, renames and deletes tabs, and picks which apps belong to each one. Every edit goes
 * straight to the preference store, so there is no save button and no way to lose a change by
 * backing out.
 */
package app.vela.launcher.ui

import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.material.icons.rounded.Folder
import app.vela.launcher.R
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.zIndex
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import app.vela.launcher.data.moveKeyTo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
    /** The tabs in a new order, after one was dragged by its handle. */
    onReorder: (List<String>) -> Unit = {},
    /**
     * A tab to open straight away, from the "+" at the end of that tab in the drawer. Backing out
     * of it then goes straight back to the drawer rather than to the list of tabs.
     */
    startTabId: String? = null,
) {
    var openTabId by remember(startTabId) { mutableStateOf(startTabId) }
    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<DrawerTab?>(null) }
    var deleting by remember { mutableStateOf<DrawerTab?>(null) }
    // What is searched for in one tab says nothing about the next.
    var query by remember(openTabId) { mutableStateOf("") }
    val rightToLeft = LocalLayoutDirection.current == LayoutDirection.Rtl

    val openTab = tabs.firstOrNull { it.id == openTabId }

    fun leaveTab() {
        if (startTabId != null) onBack() else openTabId = null
    }

    BackHandler(enabled = openTabId != null) { leaveTab() }

    // Dragging a tab by its handle: the order shown while dragging (and until the saved order
    // catches up), which tab is held, and how far it has been pulled from its place.
    var draft by remember { mutableStateOf<List<DrawerTab>?>(null) }
    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(tabs) { if (draggingId == null) draft = null }
    val shownTabs = draft?.let { order ->
        val byId = tabs.associateBy { it.id }
        order.mapNotNull { byId[it.id] } + tabs.filterNot { tab -> order.any { it.id == tab.id } }
    } ?: tabs
    val currentTabs by rememberUpdatedState(shownTabs)
    // The order saved now, not the one there was when the list first took a touch.
    val savedTabs by rememberUpdatedState(tabs)
    val reorder by rememberUpdatedState(onReorder)
    val listState = rememberLazyListState()
    val handleZonePx = with(LocalDensity.current) { (PageGutter + 56.dp).toPx() }
    val gapPx = with(LocalDensity.current) { SEGMENT_GAP.toPx() }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(Modifier.fillMaxSize()) {
            BackTopBar(
                title = openTab?.name ?: stringResource(R.string.settings_tabs),
                onBack = { if (openTab != null) leaveTab() else onBack() },
            )

            if (openTab == null) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        // A press on a tab's handle (its leading icon) drags the tab. Watched from
                        // the list itself, which doesn't move, in the Initial pass so the row
                        // doesn't also take it as a tap.
                        .pointerInput(rightToLeft) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                val fromStart = if (rightToLeft) size.width - down.position.x else down.position.x
                                if (fromStart > handleZonePx) return@awaitEachGesture
                                val info = listState.layoutInfo
                                fun top(item: LazyListItemInfo) = (item.offset - info.viewportStartOffset).toFloat()
                                val held = info.visibleItemsInfo.firstOrNull { item ->
                                    currentTabs.any { it.id == item.key } &&
                                        down.position.y in top(item)..(top(item) + item.size)
                                } ?: return@awaitEachGesture
                                val heldId = held.key as String
                                down.consume()
                                draft = currentTabs
                                draggingId = heldId
                                dragOffset = 0f
                                var lastY = down.position.y
                                while (true) {
                                    val change = awaitPointerEvent(PointerEventPass.Initial).changes
                                        .firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) break
                                    change.consume()
                                    dragOffset += change.position.y - lastY
                                    lastY = change.position.y
                                    val order = draft ?: break
                                    val index = order.indexOfFirst { it.id == heldId }
                                    val items = listState.layoutInfo.visibleItemsInfo
                                    val start = listState.layoutInfo.viewportStartOffset
                                    val me = items.firstOrNull { it.key == heldId } ?: continue
                                    val myTop = (me.offset - start).toFloat()
                                    val center = myTop + me.size / 2f + dragOffset
                                    val next = order.getOrNull(index + 1)?.let { tab -> items.firstOrNull { it.key == tab.id } }
                                    val prev = order.getOrNull(index - 1)?.let { tab -> items.firstOrNull { it.key == tab.id } }
                                    // Past the middle of a neighbour, the two swap; the held row's
                                    // pull is shortened by the distance its place moved.
                                    if (next != null && center > (next.offset - start) + next.size / 2f) {
                                        draft = order.toMutableList().apply { add(index + 1, removeAt(index)) }
                                        dragOffset -= next.size + gapPx
                                    } else if (prev != null && center < (prev.offset - start) + prev.size / 2f) {
                                        draft = order.toMutableList().apply { add(index - 1, removeAt(index)) }
                                        dragOffset += prev.size + gapPx
                                    }
                                }
                                val finalOrder = draft
                                draggingId = null
                                dragOffset = 0f
                                if (finalOrder != null && finalOrder.map { it.id } != savedTabs.map { it.id }) {
                                    reorder(finalOrder.map { it.id })
                                } else {
                                    draft = null
                                }
                            }
                        },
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

                    itemsIndexed(shownTabs, key = { _, tab -> tab.id }) { index, tab ->
                        val held = tab.id == draggingId
                        val ids = shownTabs.map { it.id }
                        val moveUp = stringResource(R.string.move_up)
                        val moveDown = stringResource(R.string.move_down)
                        ListRow(
                            // TalkBack can't drag a handle, so the same moves are offered as actions.
                            modifier = Modifier.semantics {
                                customActions = listOfNotNull(
                                    CustomAccessibilityAction(moveUp) {
                                        onReorder(moveKeyTo(ids, tab.id, index - 1))
                                        true
                                    }.takeIf { index > 0 },
                                    CustomAccessibilityAction(moveDown) {
                                        onReorder(moveKeyTo(ids, tab.id, index + 1))
                                        true
                                    }.takeIf { index < ids.lastIndex },
                                )
                            }.then(
                                if (held) {
                                    Modifier
                                        .zIndex(1f)
                                        .graphicsLayer {
                                            translationY = dragOffset
                                            shadowElevation = 6.dp.toPx()
                                        }
                                } else {
                                    Modifier.animateItem()
                                },
                            ),
                            shape = segmentShape(index, shownTabs.size),
                            title = tab.name,
                            icon = Icons.Rounded.DragIndicator,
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
                                    IconButton(onClick = { deleting = tab }) {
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

    deleting?.let { tab ->
        ConfirmDialog(
            title = stringResource(R.string.tabs_delete_ask),
            body = stringResource(R.string.tabs_delete_ask_body, tab.name),
            confirmLabel = stringResource(R.string.delete),
            onConfirm = { onDelete(tab) },
            onDismiss = { deleting = null },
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
