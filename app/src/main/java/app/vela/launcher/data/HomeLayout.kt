/*
 * Pure layout rules for the desktop grid: geometry, free-space search, what happens when one tile
 * is dropped on another, and how the layout moves onto a new grid size. Kept out of the UI so the
 * persisted result can be computed in one DataStore transaction.
 */
package app.vela.launcher.data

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
         * The bands are Vela's own, tuned for its 36–54 dp icons.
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
 * Resolves a drag that ended at (col, row).
 *
 * - empty space: the tile moves there, if its whole span fits;
 * - app on app, app on folder, folder on app or folder on folder: the two become one folder in the
 *   target's cell, which is what makes "drag icons into each other" create folders;
 * - anything involving a widget: no-op.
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

    if (dragged.kind == HomeItemKind.WIDGET || target.kind == HomeItemKind.WIDGET) return items

    val draggedKeys = itemAppKeys(dragged)
    if ((itemAppKeys(target) + draggedKeys).distinct().isEmpty()) return items
    val folder = foldInto(target, draggedKeys)

    return items.mapNotNull { item ->
        when (item.id) {
            dragged.id -> null
            target.id -> folder
            else -> item
        }
    }
}

/** The app keys a tile stands for: its own, or everything inside its folder. */
private fun itemAppKeys(item: HomeItem): List<String> = when (item.kind) {
    HomeItemKind.APP -> listOfNotNull(item.appKey)
    HomeItemKind.FOLDER -> item.folder?.appKeys.orEmpty()
    HomeItemKind.WIDGET -> emptyList()
}

/**
 * [target] with [extra] apps folded into it: one folder in its cell, capped at twelve apps, keeping
 * the target's id, name and cover mode so adding to a folder never turns it back into a plain one.
 */
private fun foldInto(target: HomeItem, extra: List<String>): HomeItem = HomeItem(
    id = if (target.kind == HomeItemKind.FOLDER) target.id else UUID.randomUUID().toString(),
    kind = HomeItemKind.FOLDER,
    col = target.col,
    row = target.row,
    page = target.page,
    folder = HomeFolder(
        name = target.folder?.name ?: "Folder",
        appKeys = (itemAppKeys(target) + extra).distinct().take(12),
        smart = target.folder?.smart ?: false,
    ),
)

/**
 * [target] with [extra] folded into it, or null when nothing new would arrive or the twelve-app
 * limit would be passed. Shared by the drops that cross between the dock and the desktop.
 */
fun foldKeysInto(target: HomeItem, extra: List<String>): HomeItem? {
    if (target.kind == HomeItemKind.WIDGET) return null
    val existing = itemAppKeys(target)
    val added = extra.filterNot { it in existing }
    if (added.isEmpty() || existing.size + added.size > 12) return null
    return foldInto(target, added)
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
    if (target.kind == HomeItemKind.WIDGET) return null
    if (appKey.isBlank()) return null
    val existing = itemAppKeys(target)
    // Already inside that folder: nothing to change, but the drop still belongs there.
    if (appKey in existing) return items
    // A folder holds twelve apps at most, so a thirteenth has nowhere to go.
    if (existing.size >= 12) return null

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
 * A folder that is the target keeps its name and cover mode, as on the desktop.
 */
fun dockFold(slots: List<DockSlot>, draggedId: String, targetId: String): List<DockSlot> {
    if (draggedId == targetId) return slots
    val dragged = slots.firstOrNull { it.id == draggedId } ?: return slots
    val target = slots.firstOrNull { it.id == targetId } ?: return slots
    val draggedKeys = dragged.folder?.appKeys ?: listOfNotNull(dragged.appKey)
    val targetKeys = target.folder?.appKeys ?: listOfNotNull(target.appKey)
    val merged = (targetKeys + draggedKeys).distinct().take(12)
    if (merged.isEmpty()) return slots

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

/**
 * Moves the desktop onto a new grid, the way Loom's GridMigration does:
 *
 * - everything keeps its cell when that cell still fits;
 * - anything that does not goes to the first free cell in reading order;
 * - widgets wider or taller than the new grid shrink to fit, then to a single cell if needed;
 * - nothing is dropped. If the grid is genuinely full, the remainder keeps a clamped position.
 *
 * The dock is a separate stored list of app keys, so migration never moves dock icons; a smaller
 * dock trims that list from the right instead.
 */
fun migrateHome(items: List<HomeItem>, grid: GridConfig): List<HomeItem> {
    if (items.isEmpty()) return items
    // Each page migrates on its own: filling page 0 never pushes page 1's icons around.
    return items.groupBy { it.page }
        .toSortedMap()
        .flatMap { (page, pageItems) -> migratePage(pageItems, page, grid) }
        .sortedWith(compareBy({ it.page }, { it.row }, { it.col }))
}

private fun migratePage(items: List<HomeItem>, page: Int, grid: GridConfig): List<HomeItem> {
    if (items.isEmpty()) return items
    val columns = grid.columns
    val rows = grid.rows
    val occupied = Array(rows) { BooleanArray(columns) }

    fun vacant(col: Int, row: Int, w: Int, h: Int): Boolean {
        if (col < 0 || row < 0 || col + w > columns || row + h > rows) return false
        for (c in col until col + w) {
            for (r in row until row + h) {
                if (occupied[r][c]) return false
            }
        }
        return true
    }

    fun mark(col: Int, row: Int, w: Int, h: Int) {
        for (c in col until col + w) {
            for (r in row until row + h) occupied[r][c] = true
        }
    }

    fun findFree(w: Int, h: Int): Pair<Int, Int>? {
        for (r in 0..rows - h) {
            for (c in 0..columns - w) {
                if (vacant(c, r, w, h)) return c to r
            }
        }
        return null
    }

    val ordered = items
        .map { item ->
            item.copy(
                page = page,
                spanCols = item.spanCols.coerceIn(1, columns),
                spanRows = item.spanRows.coerceIn(1, rows),
            )
        }
        .sortedWith(compareBy({ it.row }, { it.col }))

    val placed = ArrayList<HomeItem>(ordered.size)
    val homeless = ArrayList<HomeItem>(ordered.size)

    ordered.forEach { item ->
        if (vacant(item.col, item.row, item.spanCols, item.spanRows)) {
            mark(item.col, item.row, item.spanCols, item.spanRows)
            placed += item
        } else {
            homeless += item
        }
    }

    homeless.forEach { item ->
        val spot = findFree(item.spanCols, item.spanRows) ?: findFree(1, 1)
        if (spot != null) {
            val w = if (findFree(item.spanCols, item.spanRows) != null) item.spanCols else 1
            val h = if (findFree(item.spanCols, item.spanRows) != null) item.spanRows else 1
            mark(spot.first, spot.second, w, h)
            placed += item.copy(
                page = page,
                col = spot.first,
                row = spot.second,
                spanCols = w,
                spanRows = h,
            )
        } else {
            placed += item.copy(
                page = page,
                col = item.col.coerceIn(0, columns - 1),
                row = item.row.coerceIn(0, rows - 1),
            )
        }
    }

    return placed.sortedWith(compareBy({ it.row }, { it.col }))
}
