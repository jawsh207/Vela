/**
 * What the system's Wallpaper & style app asks the home app, so its icon shape picker and its
 * "app names" switch work with Vela as they do with Loom.
 *
 * The picker finds this through the `com.android.launcher3.grid.control` entry on Vela's home
 * activity, then asks for the shapes Vela offers (`/shape_options`) and tells it which one was
 * picked (`/shape`). It also reads and sets whether names show under home screen icons
 * (`/workspace_items_label_hidden`). Vela's grid is set in Home settings, so it lists no grid
 * options here, and it has no themed icons to offer. Only callers holding BIND_WALLPAPER (the
 * system's wallpaper and style apps) may use it.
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
                            if (shape.key == selected) 1 else 0,
                        ),
                    )
                }
            }
            // Columns with no rows: the picker shows no grid choices for Vela.
            LIST_OPTIONS -> MatrixCursor(
                arrayOf("name", "grid_title", "rows", "cols", "preview_count", KEY_IS_DEFAULT, "grid_icon_id"),
            )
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
            // The picker sends the new value to the path it reads from, or to the set_ path.
            LABELS_HIDDEN, SET_LABELS_HIDDEN -> {
                val hidden = values?.getAsBoolean(KEY_BOOLEAN_VALUE) ?: return 0
                runBlocking { graph.prefs.setShowHomeLabels(!hidden) }
                true
            }
            else -> false
        }
        if (done) requireNotNull(context).contentResolver.notifyChange(uri, null)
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
