/**
 * What the system's Wallpaper & style app asks the home app, so its icon shape picker and its
 * "app names" switch work with Vela as they do with Loom.
 *
 * The picker finds this through the `com.android.launcher3.grid.control` entry on Vela's home
 * activity. It asks for the shapes Vela offers (`/shape_options`) and the grids (`/list_options`),
 * and the shape and grid screen appears only when both lists have entries. When something is
 * picked it sends the shape and the grid together to `/default_grid` (older pickers send the shape
 * alone to `/shape`); both are taken. A grid picked there changes Vela's grid the same way Home
 * settings does, so nothing on the home screen is lost. It also reads and sets whether names show
 * under home screen icons (`/workspace_items_label_hidden`). Vela has no themed icons to offer.
 * Only callers holding BIND_WALLPAPER (the system's wallpaper and style apps) may use it.
 */
package app.vela.launcher

import android.Manifest
import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import app.vela.launcher.data.GridConfig
import app.vela.launcher.ui.IconShapes
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/** Answers Wallpaper & style's questions about icon shape and app names; see the file description. */
class LauncherCustomizationProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    private fun graph(): Graph {
        val context = requireNotNull(context)
        // The same rule the platform launcher sets: only the system's wallpaper and style apps.
        if (context.checkCallingPermission(Manifest.permission.BIND_WALLPAPER) != PackageManager.PERMISSION_GRANTED) {
            throw SecurityException("Vela's customization provider needs ${Manifest.permission.BIND_WALLPAPER}")
        }
        return Graph.of(context)
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? {
        val graph = graph()
        // A binder thread answering a provider call may wait for the saved settings.
        val settings = runBlocking { graph.prefs.settings.first() }
        return when (uri.path) {
            SHAPE_OPTIONS -> MatrixCursor(arrayOf(KEY_SHAPE_KEY, KEY_SHAPE_TITLE, KEY_PATH, KEY_IS_DEFAULT)).apply {
                // With no choice saved yet, the first shape is reported as the current one.
                val selected = IconShapes.options.firstOrNull { it.key == settings.iconShape }?.key
                    ?: IconShapes.options.first().key
                IconShapes.options.forEach { shape ->
                    addRow(
                        arrayOf<Any>(
                            shape.key,
                            requireNotNull(context).getString(shape.title),
                            shape.pathData,
                            // The picker reads this as the text "true" or "false" (a Boolean
                            // gives that); with 1 or 0 it found no current shape and applied none.
                            shape.key == selected,
                        ),
                    )
                }
            }
            LIST_OPTIONS -> {
                val grid = runBlocking { graph.prefs.layout.first().grid }
                MatrixCursor(
                    arrayOf(KEY_NAME, KEY_GRID_TITLE, KEY_ROWS, KEY_COLS, KEY_PREVIEW_COUNT, KEY_IS_DEFAULT, KEY_GRID_ICON_ID),
                ).apply {
                    gridOptions(grid.columns, grid.rows).forEach { (cols, rows) ->
                        addRow(
                            arrayOf<Any>(
                                gridName(cols, rows),
                                requireNotNull(context).getString(R.string.grid_title, cols, rows),
                                rows,
                                cols,
                                1,
                                // Read as "true" or "false", like the shapes' column.
                                cols == grid.columns && rows == grid.rows,
                                R.drawable.ic_grid_option,
                            ),
                        )
                    }
                }
            }
            LABELS_HIDDEN, GET_LABELS_HIDDEN -> MatrixCursor(arrayOf(KEY_BOOLEAN_VALUE)).apply {
                addRow(arrayOf<Any>(if (settings.showHomeLabels) 0 else 1))
            }
            else -> null
        }
    }

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int {
        val graph = graph()
        val done = when (uri.path) {
            SET_SHAPE -> {
                val key = values?.getAsString(KEY_SHAPE_KEY).orEmpty()
                runBlocking { graph.prefs.setIconShape(key) }
                IconShapes.select(key)
                true
            }
            // Newer pickers apply the shape and the grid together here.
            DEFAULT_GRID -> {
                val shape = values?.getAsString(KEY_SHAPE_KEY)
                if (shape != null && IconShapes.options.any { it.key == shape }) {
                    runBlocking { graph.prefs.setIconShape(shape) }
                    IconShapes.select(shape)
                }
                val name = values?.getAsString(KEY_NAME) ?: values?.getAsString(KEY_GRID_NAME)
                parseGridName(name)?.let { (cols, rows) ->
                    runBlocking {
                        val grid = graph.prefs.layout.first().grid
                        if (grid.columns != cols || grid.rows != rows) {
                            graph.prefs.setGrid(grid.copy(columns = cols, rows = rows))
                        }
                    }
                }
                // Taken whether it carried a shape, a grid or both, so the picker never shows a
                // failure for half of a change it made.
                true
            }
            // The picker sends the new value to the path it reads from, or to the set_ path.
            LABELS_HIDDEN, SET_LABELS_HIDDEN -> {
                val hidden = values?.getAsBoolean(KEY_BOOLEAN_VALUE) ?: return 0
                runBlocking { graph.prefs.setShowHomeLabels(!hidden) }
                true
            }
            else -> false
        }
        if (done) {
            // The picker watches its lists, so it shows the new choice as selected.
            val resolver = requireNotNull(context).contentResolver
            resolver.notifyChange(uri, null)
            listOf(SHAPE_OPTIONS, LIST_OPTIONS).forEach { path ->
                resolver.notifyChange(uri.buildUpon().path(path).build(), null)
            }
        }
        return if (done) 1 else 0
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        graph()
        // Live previews of the home screen aren't offered; the picker shows its own.
        return null
    }

    override fun getType(uri: Uri): String = "vnd.android.cursor.dir/launcher_grid"

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    private companion object {
        /** Grids the picker offers, by columns and rows; the one in use is added when it's another. */
        val GRIDS = listOf(4 to 5, 4 to 6, 5 to 5, 5 to 6, 6 to 6)

        fun gridOptions(columns: Int, rows: Int): List<Pair<Int, Int>> =
            if ((columns to rows) in GRIDS) GRIDS else (GRIDS + (columns to rows)).sortedWith(compareBy({ it.first }, { it.second }))

        fun gridName(cols: Int, rows: Int) = "${cols}x$rows"

        fun parseGridName(name: String?): Pair<Int, Int>? {
            val parts = name?.split('x')?.takeIf { it.size == 2 } ?: return null
            val cols = parts[0].toIntOrNull() ?: return null
            val rows = parts[1].toIntOrNull() ?: return null
            return if (cols in GridConfig.Columns && rows in GridConfig.Rows) cols to rows else null
        }

        const val DEFAULT_GRID = "/default_grid"
        const val KEY_NAME = "name"
        const val KEY_GRID_NAME = "grid_name"
        const val KEY_GRID_TITLE = "grid_title"
        const val KEY_ROWS = "rows"
        const val KEY_COLS = "cols"
        const val KEY_PREVIEW_COUNT = "preview_count"
        const val KEY_GRID_ICON_ID = "grid_icon_id"
        const val SHAPE_OPTIONS = "/shape_options"
        const val SET_SHAPE = "/shape"
        const val LIST_OPTIONS = "/list_options"
        const val LABELS_HIDDEN = "/workspace_items_label_hidden"
        const val GET_LABELS_HIDDEN = "/get_workspace_items_label_hidden"
        const val SET_LABELS_HIDDEN = "/set_workspace_items_label_hidden"
        const val KEY_SHAPE_KEY = "shape_key"
        const val KEY_SHAPE_TITLE = "shape_title"
        const val KEY_PATH = "path"
        const val KEY_IS_DEFAULT = "is_default"
        const val KEY_BOOLEAN_VALUE = "boolean_value"
    }
}
