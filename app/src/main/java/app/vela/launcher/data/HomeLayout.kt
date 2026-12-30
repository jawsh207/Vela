/**
 * Pure layout rules for the desktop grid: geometry, free-space search, what happens when one tile
 * is dropped on another, and how the layout moves onto a new grid size. Kept out of the UI so the
 * persisted result can be computed in one DataStore transaction.
 */
package app.vela.launcher.data

import kotlin.math.abs

import java.util.UUID

/**
 * The home screen's shape: columns and rows, how many icons the dock holds, and the app drawer's
 * columns. A new install works the shape out from the display (see [forScreen]).
 */
data class GridConfig(
    val columns: Int = 5,
    val rows: Int = 5,
    val dock: Int = 5,
    val drawerColumns: Int = 5,
) {
    companion object {
        /** Same range as Loom's home screen and dock. */
        val Columns = 3..8

        /** Same range as Loom's home screen rows. */
        val Rows = 3..10

        const val DefaultDock = 5

        /**
         * The grid a device gets before the user chooses one, in the spirit of Loom's stock grid:
         * Launcher3 picks a denser layout for a large display and a looser one for a small phone.
         * The bands are Vela's own; icons then shrink to fit where they need to ([IconSizing]).
         */
        fun forScreen(widthDp: Int, heightDp: Int, smallestWidthDp: Int): GridConfig {
            val tablet = smallestWidthDp >= 600
            val columns = when {
                widthDp >= 840 -> 7
                widthDp >= 600 -> 6
                widthDp >= 400 -> 5
                widthDp >= 330 -> 4
                else -> 3
            }
            val rows = when {
                heightDp >= 1000 -> 6
                heightDp >= 720 -> 5
                heightDp >= 560 -> 4
                else -> 3
            }
            val dock = columns.coerceIn(Columns)
            return GridConfig(
                columns = columns,
                rows = if (tablet) maxOf(rows, 5) else rows,
                dock = dock,
                drawerColumns = columns,
            )
        }
    }
}

/** True when a [spanCols] x [spanRows] block anchored at (col, row) would touch [item]. */
fun overlaps(item: HomeItem, col: Int, row: Int, spanCols: Int, spanRows: Int): Boolean =
    col < item.col + item.spanCols && col + spanCols > item.col &&
        row < item.row + item.spanRows && row + spanRows > item.row

/** The first block with room for a span, or null when the grid is full. */
fun firstFreeCell(
    items: List<HomeItem>,
    spanCols: Int,
    spanRows: Int,
    columns: Int,
    rows: Int,
    page: Int = 0,
): Pair<Int, Int>? {
    if (spanCols > columns || spanRows > rows) return null
    for (row in 0..rows - spanRows) {
        for (col in 0..columns - spanCols) {
            if (items.none { it.page == page && overlaps(it, col, row, spanCols, spanRows) }) {
                return col to row
            }
        }
    }
    return null
}

/**
 * The free block nearest to (col, row) on [page] with room for a span: that very one when it is
 * free, and null when the page has no room at all.
 */
fun nearestFreeCell(
    items: List<HomeItem>,
    col: Int,
    row: Int,
    spanCols: Int,
    spanRows: Int,
    columns: Int,
    rows: Int,
    page: Int,
): Pair<Int, Int>? {
    var best: Pair<Int, Int>? = null
    var bestDistance = Int.MAX_VALUE
    for (r in 0..rows - spanRows) {
        for (c in 0..columns - spanCols) {
            val distance = (c - col) * (c - col) + (r - row) * (r - row)
            if (distance >= bestDistance) continue
            if (items.any { it.page == page && overlaps(it, c, r, spanCols, spanRows) }) continue
            best = c to r
            bestDistance = distance
        }
    }
    return best
}

/**
 * Where [item], held over (col, row) of the page [others] are on, would land. A widget takes the
 * nearest space that is free, null when there is none; an icon goes where it is held, since on another
 * one it makes a folder.
 */
fun landingCell(item: HomeItem, others: List<HomeItem>, col: Int, row: Int, columns: Int, rows: Int): Pair<Int, Int>? {
    if (item.kind != HomeItemKind.WIDGET) return col to row
    // All on one page, whichever it is.
    val there = others.filter { it.id != item.id }.map { it.copy(page = 0) }
    return nearestFreeCell(there, col, row, item.spanCols, item.spanRows, columns, rows, page = 0)
}

/** The desktop with its pages numbered from 0 without gaps, and which page each number is. */
data class TidyPages(val items: List<HomeItem>, val ids: List<Int>)

/**
 * An id for each of [count] pages, from the ones saved so far: a page keeps its id when the pages
 * before it go, which is how the screen knows it is still showing the same one. Pages without an id
 * yet get the next numbers up.
 */
fun pageIdsFor(saved: List<Int>, count: Int): List<Int> {
    val ids = saved.distinct().take(count).toMutableList()
    while (ids.size < count) ids += (ids.maxOrNull() ?: -1) + 1
    return ids
}

/**
 * Takes out the pages with nothing on them and closes the gaps, keeping the others in order. A
 * desktop with nothing on it at all keeps one page.
 */
fun withoutEmptyPages(items: List<HomeItem>, savedIds: List<Int>): TidyPages {
    val used = items.map { it.page }.distinct().sorted()
    val ids = pageIdsFor(savedIds, maxOf(1, (used.lastOrNull() ?: 0) + 1))
    if (used.isEmpty()) return TidyPages(items, ids.take(1))
    val newPage = used.withIndex().associate { (index, page) -> page to index }
    return TidyPages(
        items = items.map { item ->
            val page = newPage.getValue(item.page)
            if (page == item.page) item else item.copy(page = page)
        },
        ids = used.map(ids::get),
    )
}

/** The most pages the home screen can have. */
const val MaxHomePages = 7

/**
 * Whether dragging something past the last of [pages] pages should make a new one for it. Not when
 * the last page is empty already, or would be once [draggedId] (null for an app or dock icon) leaves
 * it: then a new page would be no different.
 */
fun canAddPageFor(items: List<HomeItem>, pages: Int, draggedId: String?): Boolean =
    pages < MaxHomePages && items.any { it.page == pages - 1 && it.id != draggedId }

/** A rectangle of cells on a page: its top-left cell and its size. */
data class CellBlock(val col: Int, val row: Int, val spanCols: Int, val spanRows: Int)

/** The side of a widget being dragged to resize it. */
enum class ResizeEdge { LEFT, TOP, RIGHT, BOTTOM }

/** Whether [item] could fill [block] on its page: inside the grid, with nothing else there. */
fun fitsBlock(items: List<HomeItem>, item: HomeItem, block: CellBlock, columns: Int, rows: Int): Boolean =
    block.spanCols >= 1 && block.spanRows >= 1 && block.col >= 0 && block.row >= 0 &&
        block.col + block.spanCols <= columns && block.row + block.spanRows <= rows &&
        items.none {
            it.id != item.id && it.page == item.page &&
                overlaps(it, block.col, block.row, block.spanCols, block.spanRows)
        }

/**
 * The cells [item] fills after its [edge] is dragged by [cells] (right and down are positive). The
 * other three sides stay put. It goes as far as it can: down to one cell, and out until it meets the
 * edge of the grid or another item.
 */
fun resizedBlock(
    items: List<HomeItem>,
    item: HomeItem,
    edge: ResizeEdge,
    cells: Int,
    columns: Int,
    rows: Int,
): CellBlock {
    val step = if (cells < 0) -1 else 1
    var block = CellBlock(item.col, item.row, item.spanCols, item.spanRows)
    repeat(abs(cells)) {
        val next = when (edge) {
            ResizeEdge.LEFT -> block.copy(col = block.col + step, spanCols = block.spanCols - step)
            ResizeEdge.TOP -> block.copy(row = block.row + step, spanRows = block.spanRows - step)
            ResizeEdge.RIGHT -> block.copy(spanCols = block.spanCols + step)
            ResizeEdge.BOTTOM -> block.copy(spanRows = block.spanRows + step)
        }
        if (!fitsBlock(items, item, next, columns, rows)) return block
        block = next
    }
    return block
}

/**
 * Resolves a drag that ended at (col, row).
 *
 * - empty space: the tile moves there, if its whole span fits;
 * - app on app, app on folder, folder on app or folder on folder: the two become one folder in the
 *   target's cell, which is what makes "drag icons into each other" create folders;
 * - anything involving a widget, or more apps than a folder holds: no-op.
 */
fun resolveHomeDrop(
    items: List<HomeItem>,
    draggedId: String,
    col: Int,
    row: Int,
    columns: Int,
    rows: Int,
    page: Int = 0,
): List<HomeItem> {
    val dragged = items.firstOrNull { it.id == draggedId } ?: return items
    val targetCol = col.coerceIn(0, maxOf(0, columns - dragged.spanCols))
    val targetRow = row.coerceIn(0, maxOf(0, rows - dragged.spanRows))
    val target = items.firstOrNull {
        it.id != dragged.id && it.page == page && it.covers(targetCol, targetRow)
    }

    if (target == null) {
        if (targetCol == dragged.col && targetRow == dragged.row && page == dragged.page) {
            return items
        }
        val blocked = items.any {
            it.id != dragged.id && it.page == page &&
                overlaps(it, targetCol, targetRow, dragged.spanCols, dragged.spanRows)
        }
        if (blocked) return items
        return items.map {
            if (it.id == dragged.id) {
                it.copy(col = targetCol, row = targetRow, page = page)
            } else {
                it
            }
        }
    }

    // Widgets and pinned shortcuts take no part in folders.
    if (!dragged.foldable || !target.foldable) return items

    val draggedKeys = itemAppKeys(dragged)
    val together = (itemAppKeys(target) + draggedKeys).distinct()
    // Too many for one folder: refused, rather than leaving some of them out.
    if (together.isEmpty() || together.size > MaxFolderApps) return items
    // Two icons of the same app have nothing to group.
    if (target.kind == HomeItemKind.APP && together.size == 1) return items
    val folder = foldInto(target, draggedKeys)

    return items.mapNotNull { item ->
        when (item.id) {
            dragged.id -> null
            target.id -> folder
            else -> item
        }
    }
}

/** The most apps a folder holds. */
const val MaxFolderApps = 12

/**
 * Whether dropping [draggedId] on (col, row) of [page] would put more apps in a folder than it
 * holds, which is why [resolveHomeDrop] refuses it.
 */
fun overfillsFolder(items: List<HomeItem>, draggedId: String, col: Int, row: Int, page: Int): Boolean {
    val dragged = items.firstOrNull { it.id == draggedId }?.takeIf { it.foldable } ?: return false
    val target = items.firstOrNull { it.id != draggedId && it.page == page && it.covers(col, row) }
        ?.takeIf { it.foldable } ?: return false
    return (itemAppKeys(target) + itemAppKeys(dragged)).distinct().size > MaxFolderApps
}

/** True for the tiles that can become or join a folder: apps and folders. */
private val HomeItem.foldable: Boolean
    get() = kind == HomeItemKind.APP || kind == HomeItemKind.FOLDER

/** The app keys a tile stands for: its own, or everything inside its folder. */
private fun itemAppKeys(item: HomeItem): List<String> = when (item.kind) {
    HomeItemKind.APP -> listOfNotNull(item.appKey)
    HomeItemKind.FOLDER -> item.folder?.appKeys.orEmpty()
    HomeItemKind.WIDGET, HomeItemKind.SHORTCUT -> emptyList()
}

/**
 * [target] with [extra] apps folded into it: one folder in its cell, keeping the target's id, name and cover mode so adding to a folder never turns it back into a plain one.
 */
private fun foldInto(target: HomeItem, extra: List<String>): HomeItem = HomeItem(
    id = if (target.kind == HomeItemKind.FOLDER) target.id else UUID.randomUUID().toString(),
    kind = HomeItemKind.FOLDER,
    col = target.col,
    row = target.row,
    page = target.page,
    folder = HomeFolder(
        name = target.folder?.name ?: "Folder",
        appKeys = (itemAppKeys(target) + extra).distinct(),
        smart = target.folder?.smart ?: false,
    ),
)

/**
 * [target] with [extra] folded into it, or null when nothing new would arrive or the twelve-app
 * limit would be passed. Shared by the drops that cross between the dock and the desktop.
 */
fun foldKeysInto(target: HomeItem, extra: List<String>): HomeItem? {
    if (!target.foldable) return null
    val existing = itemAppKeys(target)
    val added = extra.filterNot { it in existing }
    if (added.isEmpty() || existing.size + added.size > MaxFolderApps) return null
    return foldInto(target, added)
}

/** A dock slot for a plain app shortcut; the id only has to be stable while it is stored. */
fun dockAppSlot(appKey: String): DockSlot = DockSlot(id = "app:$appKey", appKey = appKey)

/**
 * The same for an app joining [slots]. A folder made out of an app keeps that app's id, even once the
 * app has left it, and no two slots may have the same.
 */
fun newDockSlot(slots: List<DockSlot>, appKey: String): DockSlot {
    val slot = dockAppSlot(appKey)
    return if (slots.any { it.id == slot.id }) slot.copy(id = UUID.randomUUID().toString()) else slot
}

/** Where something is let go over the dock: on the icon of [foldInto], or in a gap, at [index] of its list. */
data class DockSpot(val foldInto: String?, val index: Int)

/**
 * Drops an app dragged out of the drawer onto the dock at [spot]: into the folder there, into a new
 * one with the app there, or into a place of its own while there are fewer than [places] taken. The
 * dock keeps one copy of an app. With anything but [DropResult.Landed] the slots are unchanged.
 */
fun dropAppOnDock(slots: List<DockSlot>, appKey: String, spot: DockSpot, places: Int): Pair<List<DockSlot>, DropResult> {
    if (appKey in dockAppKeys(slots)) return slots to DropResult.AlreadyInDock
    if (spot.foldInto == null) {
        if (slots.size >= places) return slots to DropResult.NoRoom
        val next = slots.toMutableList()
        next.add(spot.index.coerceIn(0, next.size), newDockSlot(slots, appKey))
        return next to DropResult.Landed
    }
    // Folding it in is what the dock does with two of its own, so it joins them for a moment.
    val joining = newDockSlot(slots, appKey)
    val folded = dockFold(slots + joining, joining.id, spot.foldInto)
    return if (folded.size == slots.size) folded to DropResult.Landed else slots to DropResult.NoRoom
}

/**
 * Drops an app dragged out of the drawer onto (col, row) of [page].
 *
 * Empty space: the app takes its own cell. An app or a folder there: the two fold into one folder in
 * that cell, the same rule a desktop drag follows (see [resolveHomeDrop]). Null when the cell holds a
 * widget or lies outside the grid, so the caller can say the space is taken.
 */
fun dropAppOnHome(
    items: List<HomeItem>,
    appKey: String,
    page: Int,
    col: Int,
    row: Int,
    columns: Int,
    rows: Int,
): List<HomeItem>? {
    if (col !in 0 until columns || row !in 0 until rows) return null
    val target = items.firstOrNull { it.page == page && it.covers(col, row) }
    if (target == null) {
        return items + HomeItem(
            id = UUID.randomUUID().toString(),
            kind = HomeItemKind.APP,
            col = col,
            row = row,
            page = page,
            appKey = appKey,
        )
    }
    if (!target.foldable) return null
    if (appKey.isBlank()) return null
    val existing = itemAppKeys(target)
    // Already inside that folder: nothing to change, but the drop still belongs there.
    if (appKey in existing) return items
    // A folder holds twelve apps at most, so a thirteenth has nowhere to go.
    if (existing.size >= MaxFolderApps) return null

    val folder = foldInto(target, listOf(appKey))
    return items.map { item -> if (item.id == target.id) folder else item }
}

/** Every app the dock holds, including the ones inside its folders. */
fun dockAppKeys(slots: List<DockSlot>): List<String> =
    slots.flatMap(::dockSlotAppKeys)

/** The app keys one dock slot stands for: its own shortcut, or everything inside its folder. */
fun dockSlotAppKeys(slot: DockSlot): List<String> =
    slot.folder?.appKeys ?: listOfNotNull(slot.appKey)

/**
 * How a drag between the dock and the desktop ended, so the launcher can explain a refusal instead
 * of guessing why nothing happened.
 */
enum class DropResult {
    /** It landed: moved, or folded into the icon it was dropped on. */
    Landed,

    /** A widget takes no part in folding. */
    Unsupported,

    /** The spot holds a widget, the dock is full, or the folder there is at its twelve-app limit. */
    NoRoom,

    /** The app already sits in the dock, so folding would list it twice. */
    AlreadyInDock,
}

/**
 * Drops one dock slot on another, the dock's version of [resolveHomeDrop]: two apps, an app and a
 * folder, or two folders become one folder in the target's place, and the dragged slot disappears.
 * A folder that is the target keeps its name and cover mode, as on the desktop. Unchanged when
 * together they are more than a folder holds.
 */
fun dockFold(slots: List<DockSlot>, draggedId: String, targetId: String): List<DockSlot> {
    if (draggedId == targetId) return slots
    val dragged = slots.firstOrNull { it.id == draggedId } ?: return slots
    val target = slots.firstOrNull { it.id == targetId } ?: return slots
    val draggedKeys = dragged.folder?.appKeys ?: listOfNotNull(dragged.appKey)
    val targetKeys = target.folder?.appKeys ?: listOfNotNull(target.appKey)
    val merged = (targetKeys + draggedKeys).distinct()
    if (merged.isEmpty() || merged.size > MaxFolderApps) return slots

    val folder = DockSlot(
        id = target.id,
        folder = HomeFolder(
            name = target.folder?.name ?: "Folder",
            appKeys = merged,
            smart = target.folder?.smart ?: false,
        ),
    )
    return slots.mapNotNull { slot ->
        when (slot.id) {
            draggedId -> null
            targetId -> folder
            else -> slot
        }
    }
}

/**
 * Drops one app from a folder. As in Loom, the folder survives down to its last app; only an empty
 * folder disappears, so a folder is never silently un-grouped behind the user's back.
 */
fun removeFolderApp(items: List<HomeItem>, folderId: String, appKey: String): List<HomeItem> =
    items.mapNotNull { item ->
        if (item.id != folderId) {
            item
        } else {
            val folder = item.folder
            if (folder == null) {
                item
            } else {
                val remaining = folder.appKeys.filterNot { it == appKey }
                if (remaining.isEmpty()) null else item.copy(folder = folder.copy(appKeys = remaining))
            }
        }
    }

/** Whether the stored app key [key] belongs to [packageName] in the profile with [serial]. */
fun keyIsPackage(key: String, packageName: String, serial: Long?): Boolean {
    if (key.substringBefore('@').substringBefore('/') != packageName) return false
    val profile = key.substringAfter('@', missingDelimiterValue = "")
    return if (serial == null) profile.isEmpty() else profile == serial.toString()
}

/**
 * The desktop with an uninstalled app gone: its icons, widgets and pinned shortcuts, and its place in
 * folders. A folder it leaves empty goes too; one left with a single app stays, as with
 * [removeFolderApp]. Called only when Android reports the app removed, never for an app that is
 * merely unavailable (a paused work profile or a locked Private Space), whose icons must come back.
 */
fun withoutPackage(items: List<HomeItem>, packageName: String, serial: Long?): List<HomeItem> =
    items.mapNotNull { item ->
        val folder = item.folder
        val shortcut = item.shortcut
        when {
            item.appKey != null && keyIsPackage(item.appKey, packageName, serial) -> null
            // Widgets are only offered from the phone's own user.
            serial == null && item.kind == HomeItemKind.WIDGET &&
                item.widgetProvider?.substringBefore('/') == packageName -> null
            shortcut != null && shortcut.packageName == packageName && shortcut.profileSerial == serial -> null
            folder != null -> {
                val remaining = folder.appKeys.filterNot { keyIsPackage(it, packageName, serial) }
                when {
                    remaining.size == folder.appKeys.size -> item
                    remaining.isEmpty() -> null
                    else -> item.copy(folder = folder.copy(appKeys = remaining))
                }
            }
            else -> item
        }
    }

/** The dock with an uninstalled app gone, by the same rules as [withoutPackage]. */
fun dockWithoutPackage(slots: List<DockSlot>, packageName: String, serial: Long?): List<DockSlot> =
    slots.mapNotNull { slot ->
        val folder = slot.folder
        when {
            slot.appKey != null && keyIsPackage(slot.appKey, packageName, serial) -> null
            folder != null -> {
                val remaining = folder.appKeys.filterNot { keyIsPackage(it, packageName, serial) }
                when {
                    remaining.size == folder.appKeys.size -> slot
                    remaining.isEmpty() -> null
                    else -> slot.copy(folder = folder.copy(appKeys = remaining))
                }
            }
            else -> slot
        }
    }

/** The profile an app key belongs to, by its serial number; null for the phone's own user. */
private fun profileOf(appKey: String): Long? = appKey.substringAfter('@', "").toLongOrNull()

/** The serial numbers of the profiles, other than the phone's own user, with something on the desktop or in the dock. */
fun profilesUsed(items: List<HomeItem>, slots: List<DockSlot>): Set<Long> {
    val apps = items.flatMap(::itemAppKeys) + dockAppKeys(slots)
    return (apps.map(::profileOf) + items.map { it.shortcut?.profileSerial }).filterNotNull().toSet()
}

/**
 * The desktop without what belonged to the profiles with these [serials], once they were removed from
 * the phone: their apps, also in folders, and their pinned shortcuts. A folder left empty goes too.
 * Never for a profile that is only paused or locked, whose apps come back.
 */
fun withoutProfiles(items: List<HomeItem>, serials: Set<Long>): List<HomeItem> =
    items.mapNotNull { item ->
        val folder = item.folder
        when {
            item.appKey?.let(::profileOf) in serials -> null
            item.shortcut?.profileSerial in serials -> null
            folder != null -> {
                val remaining = folder.appKeys.filterNot { profileOf(it) in serials }
                when {
                    remaining.size == folder.appKeys.size -> item
                    remaining.isEmpty() -> null
                    else -> item.copy(folder = folder.copy(appKeys = remaining))
                }
            }
            else -> item
        }
    }

/** The dock without what belonged to removed profiles, by the same rules as [withoutProfiles]. */
fun dockWithoutProfiles(slots: List<DockSlot>, serials: Set<Long>): List<DockSlot> =
    slots.mapNotNull { slot ->
        val folder = slot.folder
        when {
            slot.appKey?.let(::profileOf) in serials -> null
            folder != null -> {
                val remaining = folder.appKeys.filterNot { profileOf(it) in serials }
                when {
                    remaining.size == folder.appKeys.size -> slot
                    remaining.isEmpty() -> null
                    else -> slot.copy(folder = folder.copy(appKeys = remaining))
                }
            }
            else -> slot
        }
    }

/**
 * Which of the widget numbers [ids] that Android keeps for Vela are used nowhere: not on the desktop,
 * not in the feed, and not [waiting] to be placed. They are left when Vela is stopped while a widget
 * is being added, and their apps would go on updating them.
 */
fun abandonedWidgets(ids: Collection<Int>, items: List<HomeItem>, feedWidgetId: Int, waiting: Set<Int>): List<Int> {
    val used = items.mapTo(HashSet()) { it.appWidgetId }
    return ids.filter { it !in used && it != feedWidgetId && it !in waiting }
}

/**
 * What is known of the apps on this phone while a backup is restored: the [keys] of those that can be
 * seen, and the serial numbers of [shutProfiles], whose apps may be hidden right now (Private Space
 * while it is locked, paused work apps). What can't be seen isn't taken for missing.
 */
data class InstalledApps(val keys: Set<String>, val shutProfiles: Set<Long> = emptySet()) {

    /** Whether the app with this key stays; everything does while no apps are known at all. */
    fun keeps(appKey: String): Boolean =
        keys.isEmpty() || appKey in keys || mayBeHidden(appKey.substringAfter('@', "").toLongOrNull())

    /** The same for a pinned shortcut, by the app that published it. */
    fun keeps(shortcut: PinnedShortcut): Boolean =
        keys.isEmpty() || mayBeHidden(shortcut.profileSerial) ||
            keys.any { keyIsPackage(it, shortcut.packageName, shortcut.profileSerial) }

    private fun mayBeHidden(profile: Long?): Boolean = profile != null && profile in shutProfiles
}

/**
 * The dock from a backup without the apps that aren't [installed], so that nothing unseen takes up a
 * place. A folder left empty goes too.
 */
fun dockWithInstalled(slots: List<DockSlot>, installed: InstalledApps): List<DockSlot> =
    slots.mapNotNull { slot ->
        val folder = slot.folder
        if (folder == null) {
            slot.takeIf { it.appKey?.let(installed::keeps) == true }
        } else {
            val kept = folder.appKeys.filter(installed::keeps)
            if (kept.isEmpty()) null else slot.copy(folder = folder.copy(appKeys = kept))
        }
    }

/** The desktop from a backup without the apps and shortcuts that aren't [installed]; widgets stay. */
fun homeWithInstalled(items: List<HomeItem>, installed: InstalledApps): List<HomeItem> =
    items.mapNotNull { item ->
        when (item.kind) {
            HomeItemKind.APP -> item.takeIf { it.appKey?.let(installed::keeps) == true }
            HomeItemKind.FOLDER -> {
                val kept = item.folder?.appKeys.orEmpty().filter(installed::keeps)
                if (kept.isEmpty()) null else item.copy(folder = item.folder?.copy(appKeys = kept))
            }
            HomeItemKind.WIDGET -> item
            HomeItemKind.SHORTCUT -> item.takeIf { it.shortcut?.let(installed::keeps) == true }
        }
    }

/** An app in one profile, and the ids of its shortcuts that should stay pinned. */
data class PinnedIds(val packageName: String, val profileSerial: Long?, val ids: List<String>)

/**
 * The apps that lost a pinned shortcut between [before] and [now], each with those it still has:
 * Android is told which to keep, not which one went.
 */
fun shortcutsToRepin(before: List<PinnedShortcut>, now: List<PinnedShortcut>): List<PinnedIds> {
    fun idsByApp(list: List<PinnedShortcut>) =
        list.groupBy { it.packageName to it.profileSerial }.mapValues { (_, own) -> own.map { it.id }.distinct() }
    val left = idsByApp(now)
    return idsByApp(before).mapNotNull { (app, ids) ->
        val kept = left[app].orEmpty()
        if (kept.containsAll(ids)) null else PinnedIds(app.first, app.second, kept)
    }
}

/**
 * How many columns an open folder lays its [count] apps out in, so the folder is only as big as
 * its contents, as in Launcher3: one app on its own, up to four in two columns, up to nine in
 * three, and more in four.
 */
fun folderColumns(count: Int): Int = when {
    count <= 1 -> 1
    count <= 4 -> 2
    count <= 9 -> 3
    else -> 4
}

/**
 * [keys] with [key] moved to [toIndex] (clamped to the list), the others keeping their order. Used
 * while an app is dragged around inside an open folder. Unchanged when [key] isn't in the list.
 */
fun moveKeyTo(keys: List<String>, key: String, toIndex: Int): List<String> {
    val from = keys.indexOf(key)
    if (from < 0) return keys
    val rest = keys.toMutableList().apply { removeAt(from) }
    rest.add(toIndex.coerceIn(0, rest.size), key)
    return rest
}

/**
 * Takes an app out of the home folder [folderId] and drops it on (col, row) of [page], in one step
 * so the app is never in both places or neither. The drop follows [dropAppOnHome]; null when it
 * can't land there, and then the folder keeps the app.
 */
fun moveFolderAppToHome(
    items: List<HomeItem>,
    folderId: String,
    appKey: String,
    page: Int,
    col: Int,
    row: Int,
    columns: Int,
    rows: Int,
): List<HomeItem>? {
    val folder = items.firstOrNull { it.id == folderId }?.folder ?: return null
    if (appKey !in folder.appKeys) return null
    return dropAppOnHome(removeFolderApp(items, folderId, appKey), appKey, page, col, row, columns, rows)
}

/**
 * The desktop after [migrateLayout]: every item with its new place, and how many pages the
 * layout now needs (more than before when something had to go onto a new page).
 */
data class MigratedLayout(val items: List<HomeItem>, val pages: Int)

/**
 * Moves the desktop onto a new grid without losing anything, following Loom's GridMigration:
 *
 * - each item keeps its cell when it still fits there;
 * - an item that does not goes to the nearest free cell on its own page, then to the first page
 *   with room, then onto a new page at the end;
 * - a widget wider or taller than the new grid shrinks to fit it, never further;
 * - [incoming] items (dock icons that no longer fit a smaller dock) go to the first free cell on
 *   any page, then onto a new page.
 *
 * Nothing is ever dropped or stacked on top of something else, because a new page always has room.
 * [pages] is how many pages the desktop has now.
 */
fun migrateLayout(
    items: List<HomeItem>,
    grid: GridConfig,
    pages: Int = 1,
    incoming: List<HomeItem> = emptyList(),
): MigratedLayout {
    val columns = grid.columns
    val rows = grid.rows
    val boards = HashMap<Int, Array<BooleanArray>>()

    fun board(page: Int) = boards.getOrPut(page) { Array(rows) { BooleanArray(columns) } }

    fun vacant(page: Int, col: Int, row: Int, w: Int, h: Int): Boolean {
        if (col < 0 || row < 0 || col + w > columns || row + h > rows) return false
        val cells = board(page)
        for (r in row until row + h) {
            for (c in col until col + w) {
                if (cells[r][c]) return false
            }
        }
        return true
    }

    fun mark(page: Int, col: Int, row: Int, w: Int, h: Int) {
        val cells = board(page)
        for (r in row until row + h) {
            for (c in col until col + w) cells[r][c] = true
        }
    }

    fun firstFree(page: Int, w: Int, h: Int): Pair<Int, Int>? {
        for (r in 0..rows - h) {
            for (c in 0..columns - w) {
                if (vacant(page, c, r, w, h)) return c to r
            }
        }
        return null
    }

    // The closest free block to where the item used to be; ties go to reading order.
    fun nearest(item: HomeItem): Pair<Int, Int>? {
        var best: Pair<Int, Int>? = null
        var bestDistance = Int.MAX_VALUE
        for (r in 0..rows - item.spanRows) {
            for (c in 0..columns - item.spanCols) {
                if (!vacant(item.page, c, r, item.spanCols, item.spanRows)) continue
                val dc = c - item.col
                val dr = r - item.row
                val distance = dc * dc + dr * dr
                if (distance < bestDistance) {
                    best = c to r
                    bestDistance = distance
                }
            }
        }
        return best
    }

    fun fitted(item: HomeItem) = item.copy(
        page = item.page.coerceAtLeast(0),
        spanCols = item.spanCols.coerceIn(1, columns),
        spanRows = item.spanRows.coerceIn(1, rows),
    )

    val ordered = items.map(::fitted).sortedWith(compareBy({ it.page }, { it.row }, { it.col }))
    var lastPage = maxOf(pages - 1, ordered.maxOfOrNull { it.page } ?: 0, 0)

    val placed = ArrayList<HomeItem>(items.size + incoming.size)
    val homeless = ArrayList<HomeItem>()
    ordered.forEach { item ->
        if (vacant(item.page, item.col, item.row, item.spanCols, item.spanRows)) {
            mark(item.page, item.col, item.row, item.spanCols, item.spanRows)
            placed += item
        } else {
            homeless += item
        }
    }

    fun place(item: HomeItem, spot: Pair<Int, Pair<Int, Int>>) {
        val (page, cell) = spot
        mark(page, cell.first, cell.second, item.spanCols, item.spanRows)
        placed += item.copy(page = page, col = cell.first, row = cell.second)
    }

    fun anyPage(item: HomeItem): Pair<Int, Pair<Int, Int>> =
        (0..lastPage).firstNotNullOfOrNull { page ->
            firstFree(page, item.spanCols, item.spanRows)?.let { page to it }
        } ?: run {
            lastPage += 1
            lastPage to (0 to 0)
        }

    homeless.forEach { item ->
        place(item, nearest(item)?.let { item.page to it } ?: anyPage(item))
    }
    incoming.map(::fitted).forEach { item -> place(item, anyPage(item)) }

    return MigratedLayout(
        items = placed.sortedWith(compareBy({ it.page }, { it.row }, { it.col })),
        pages = lastPage + 1,
    )
}

/**
 * A dock slot as a desktop item, for a dock icon or folder that has to move to the desktop because
 * the dock got smaller. Its cell is a placeholder: [migrateLayout] gives it a real one. Null for an
 * empty slot.
 */
fun dockSlotAsHomeItem(slot: DockSlot): HomeItem? = when {
    slot.folder != null -> HomeItem(
        id = UUID.randomUUID().toString(),
        kind = HomeItemKind.FOLDER,
        col = 0,
        row = 0,
        folder = slot.folder,
    )
    slot.appKey != null -> HomeItem(
        id = UUID.randomUUID().toString(),
        kind = HomeItemKind.APP,
        col = 0,
        row = 0,
        appKey = slot.appKey,
    )
    else -> null
}
