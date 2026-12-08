package app.vela.launcher.data

import android.content.Context
import android.content.pm.LauncherApps
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import app.vela.launcher.util.ColoredIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.Collator

/**
 * Reads every launchable activity across the device's profiles through [LauncherApps], which is
 * the API a launcher is meant to use: it exposes work-profile apps without QUERY_ALL_PACKAGES.
 *
 * App icons pass through [ColoredIcons] on the way in, so GrapheneOS's white-tile icons become the
 * app's colour with a white symbol; the in-memory icon cache keeps the redraw once per app.
 */
class AppRepository(private val context: Context) {

    private val launcherApps: LauncherApps? = context.getSystemService(LauncherApps::class.java)
    private val userManager: UserManager? = context.getSystemService(UserManager::class.java)
    private val iconCache = HashMap<String, ImageBitmap?>()
    private var cached: List<AppEntry>? = null

    // An install and the first load can both ask for the list at once; one load at a time keeps
    // the icon cache and the cached list consistent.
    private val loading = Mutex()

    suspend fun load(force: Boolean = false): List<AppEntry> = loading.withLock { loadLocked(force) }

    private suspend fun loadLocked(force: Boolean): List<AppEntry> = withContext(Dispatchers.IO) {
        // A reload follows an install, an update or a profile change, any of which can change an
        // icon as well as the list, so the drawn icons go with the cached list.
        if (force) iconCache.clear()
        cached?.let { if (!force) return@withContext it }
        val launcher = launcherApps ?: return@withContext emptyList()
        val density = context.resources.displayMetrics.densityDpi
        // Big enough for the largest home icon on this screen, so icons stay sharp.
        val iconPx = (ICON_SIZE_DP * context.resources.displayMetrics.density).toInt()
        val me = Process.myUserHandle()
        val out = ArrayList<AppEntry>(128)

        val profiles: List<UserHandle> = runCatching { launcher.profiles }
            .getOrElse { listOf(Process.myUserHandle()) }

        profiles.forEach { user ->
            val serial = if (user == me) {
                null
            } else {
                runCatching { userManager?.getSerialNumberForUser(user) }.getOrNull()
                    ?.takeIf { it >= 0 }
                    ?: user.hashCode().toLong()
            }
            val activities = runCatching { launcher.getActivityList(null, user) }
                .getOrElse { emptyList() }
            activities.forEach { info ->
                val component = info.componentName ?: return@forEach
                val key = appKey(component.packageName, component.className, serial)
                val icon = iconCache.getOrPut(key) {
                    runCatching {
                        val drawable = ColoredIcons.apply(
                            context.resources,
                            component.packageName,
                            info.getIcon(density),
                        ) ?: return@runCatching null
                        // Apps in another profile carry the system's briefcase (or Private
                        // Space) badge, as in every other launcher.
                        val shown = if (serial == null) {
                            drawable
                        } else {
                            context.packageManager.getUserBadgedIcon(drawable, user)
                        }
                        shown.toBitmap(iconPx, iconPx).asImageBitmap()
                    }.getOrNull()
                }
                val label = info.label?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                    ?: component.packageName
                out += AppEntry(
                    label = label,
                    packageName = component.packageName,
                    activityName = component.className,
                    icon = icon,
                    user = user,
                    profileSerial = serial,
                )
            }
        }

        val collator = Collator.getInstance().apply { strength = Collator.PRIMARY }
        val sorted = out
            .distinctBy { it.key }
            .sortedWith(compareBy<AppEntry, String>(collator) { it.label.lowercase() })

        cached = sorted
        sorted
    }

    private companion object {
        /** The largest icon Vela draws is 54 dp; a little over that leaves room for the badge. */
        const val ICON_SIZE_DP = 64
    }

    fun byKey(apps: List<AppEntry>): Map<String, AppEntry> = apps.associateBy { it.key }

    /**
     * Calls [onChange] whenever the set of launchable apps changes: one installed, removed or
     * updated, or a work profile appearing or going away. This is the callback a launcher is
     * meant to use, so a new app shows up in the drawer without the launcher being restarted.
     *
     * The callback arrives on the thread this was called from, which is the caller's main thread.
     * Returns a handle that unregisters it.
     */
    fun watchChanges(onChange: () -> Unit): AutoCloseable {
        val launcher = launcherApps ?: return AutoCloseable { }
        val callback = object : LauncherApps.Callback() {
            override fun onPackageAdded(packageName: String, user: UserHandle) = onChange()
            override fun onPackageRemoved(packageName: String, user: UserHandle) = onChange()
            override fun onPackageChanged(packageName: String, user: UserHandle) = onChange()
            override fun onPackagesAvailable(
                packageNames: Array<out String>,
                user: UserHandle,
                replacing: Boolean,
            ) = onChange()
            override fun onPackagesUnavailable(
                packageNames: Array<out String>,
                user: UserHandle,
                replacing: Boolean,
            ) = onChange()
        }
        return runCatching {
            launcher.registerCallback(callback)
            AutoCloseable { runCatching { launcher.unregisterCallback(callback) } }
        }.getOrElse { AutoCloseable { } }
    }

    /**
     * An app's shortcuts, the same three kinds Launcher3 puts in its long-press popup: dynamic,
     * pinned and the ones declared in the app's manifest. Apps that publish none return an empty
     * list, and a profile that refuses the query is treated the same way.
     */
    suspend fun shortcuts(entry: AppEntry, limit: Int = 5): List<AppShortcut> =
        withContext(Dispatchers.IO) {
            val launcher = launcherApps ?: return@withContext emptyList()
            runCatching {
                val query = LauncherApps.ShortcutQuery().apply {
                    setPackage(entry.packageName)
                    setQueryFlags(
                        LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                            LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED or
                            LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST,
                    )
                }
                val density = context.resources.displayMetrics.densityDpi
                val infos = runCatching { launcher.getShortcuts(query, entry.user) }
                    .getOrNull()
                    .orEmpty()
                infos.asSequence()
                    .mapNotNull { info ->
                        val label = (info.shortLabel ?: info.longLabel)?.toString()?.trim()
                            ?.takeIf { it.isNotEmpty() }
                            ?: return@mapNotNull null
                        val icon = runCatching {
                            launcher.getShortcutIconDrawable(info, density)
                                ?.toBitmap(96, 96)?.asImageBitmap()
                        }.getOrNull()
                        AppShortcut(
                            id = info.id,
                            label = label,
                            icon = icon,
                            packageName = entry.packageName,
                            user = entry.user,
                        )
                    }
                    .distinctBy { it.id }
                    .take(limit)
                    .toList()
            }.getOrDefault(emptyList())
        }
}

/**
 * Fills the dock with the apps people put there first: phone, browser, messages, camera, gallery,
 * then mail, clock and calendar, falling back to the first alphabetised apps so the dock is never
 * empty. [slots] comes from Home settings (3-8 icons).
 */
fun dockDefaults(apps: List<AppEntry>, slots: Int = 5): List<AppEntry> {
    if (apps.isEmpty() || slots <= 0) return emptyList()
    val preferred = listOf(
        Regex("dialer|phone|telecom", RegexOption.IGNORE_CASE),
        Regex("chrome|browser|firefox|brave|opera", RegexOption.IGNORE_CASE),
        Regex("messag|sms|signal|whatsapp|telegram", RegexOption.IGNORE_CASE),
        Regex("camera", RegexOption.IGNORE_CASE),
        Regex("gallery|photos|album", RegexOption.IGNORE_CASE),
        Regex("mail|gmail|k-9|proton", RegexOption.IGNORE_CASE),
        Regex("clock|deskclock", RegexOption.IGNORE_CASE),
        Regex("calendar|etar", RegexOption.IGNORE_CASE),
    )
    val picked = ArrayList<AppEntry>(slots)
    preferred.forEach { pattern ->
        if (picked.size >= slots) return@forEach
        apps.firstOrNull { pattern.containsMatchIn(it.packageName) }?.let { match ->
            if (picked.none { it.key == match.key }) picked += match
        }
    }
    for (app in apps) {
        if (picked.size >= slots) break
        if (picked.none { it.key == app.key }) picked += app
    }
    return picked
}
