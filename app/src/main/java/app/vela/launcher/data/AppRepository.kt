/**
 * The installed apps, from every profile on the phone: personal, work and Private Space. Also the
 * profiles themselves, app shortcuts, and the icons of shortcuts pinned to the home screen.
 */
package app.vela.launcher.data

import android.content.Context
import android.content.pm.LauncherApps
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import app.vela.launcher.ui.IconShapes
import app.vela.launcher.util.ColoredIcons
import app.vela.launcher.util.IconRenderer
import kotlinx.coroutines.Dispatchers
import java.util.concurrent.ConcurrentHashMap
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
    // Drawn icons by app key. Package callbacks (main thread) drop entries while a load (IO
    // thread) fills them, hence a concurrent map; a holder lets "no icon" be remembered too.
    private val iconCache = ConcurrentHashMap<String, DrawnIcon>()
    private var cacheShape: String? = null
    private var cached: List<AppEntry>? = null

    // An install and the first load can both ask for the list at once; one load at a time keeps
    // the icon cache and the cached list consistent.
    private val loading = Mutex()

    suspend fun load(force: Boolean = false): List<AppEntry> = loading.withLock { loadLocked(force) }

    private suspend fun loadLocked(force: Boolean): List<AppEntry> = withContext(Dispatchers.IO) {
        cached?.let { if (!force) return@withContext it }
        // Icons are kept across reloads; only a new shape redraws them all. An installed or
        // updated app's own icons were already dropped by [watchChanges].
        val shapeKey = IconShapes.current.value.pathData
        if (shapeKey != cacheShape) {
            iconCache.clear()
            cacheShape = shapeKey
        }
        val launcher = launcherApps ?: return@withContext emptyList()
        val density = context.resources.displayMetrics.densityDpi
        // Big enough for the largest home icon on this screen, so icons stay sharp.
        val iconPx = (ICON_SIZE_DP * context.resources.displayMetrics.density).toInt()
        val me = Process.myUserHandle()
        // The shape picked in Wallpaper & style; the cache is cleared when it changes.
        val shape = IconShapes.currentPath()
        val out = ArrayList<AppEntry>(128)

        val profiles: List<UserHandle> = runCatching { launcher.profiles }
            .getOrElse { listOf(Process.myUserHandle()) }

        profiles.forEach { user ->
            val profile = describe(user, me)
            val serial = profile.serial
            val activities = runCatching { launcher.getActivityList(null, user) }
                .getOrElse { emptyList() }
            activities.forEach { info ->
                val component = info.componentName ?: return@forEach
                val key = appKey(component.packageName, component.className, serial)
                val icon = iconCache.getOrPut(key) {
                    DrawnIcon(
                        runCatching {
                            val drawable = ColoredIcons.apply(
                                context.resources,
                                component.packageName,
                                info.getIcon(density),
                            ) ?: return@runCatching null
                            // The work badge is drawn over the icon by AppIcon rather than into it,
                            // since the icon's shape would cut it off.
                            IconRenderer.render(drawable, iconPx, shape).asImageBitmap()
                        }.getOrNull()
                    )
                }.bitmap
                val label = info.label?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                    ?: component.packageName
                out += AppEntry(
                    label = label,
                    packageName = component.packageName,
                    activityName = component.className,
                    icon = icon,
                    user = user,
                    profileSerial = serial,
                    profileKind = profile.kind,
                    paused = profile.paused,
                )
            }
        }

        val sorted = inNameOrder(out.distinctBy { it.key })

        cached = sorted
        sorted
    }

    /** The profile a stored serial number stands for; null when that profile is gone. */
    fun userForSerial(serial: Long?): UserHandle? =
        if (serial == null) {
            Process.myUserHandle()
        } else {
            runCatching { userManager?.getUserForSerialNumber(serial) }.getOrNull()
        }

    /** The serial number stored for [user]; null for the phone's own user. */
    fun serialFor(user: UserHandle): Long? = describe(user, Process.myUserHandle()).serial

    /**
     * A pinned shortcut's current icon, asked of the app that published it. Null when the app no
     * longer offers that shortcut or its profile is locked.
     */
    suspend fun pinnedShortcutIcon(shortcut: PinnedShortcut): ImageBitmap? = withContext(Dispatchers.IO) {
        val launcher = launcherApps ?: return@withContext null
        val user = userForSerial(shortcut.profileSerial) ?: return@withContext null
        runCatching {
            val query = LauncherApps.ShortcutQuery().apply {
                setPackage(shortcut.packageName)
                setShortcutIds(listOf(shortcut.id))
                setQueryFlags(
                    LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST,
                )
            }
            val info = launcher.getShortcuts(query, user)?.firstOrNull() ?: return@runCatching null
            val px = (ICON_SIZE_DP * context.resources.displayMetrics.density).toInt()
            launcher.getShortcutIconDrawable(info, context.resources.displayMetrics.densityDpi)
                ?.let { IconRenderer.render(it, px, IconShapes.currentPath()) }
                ?.asImageBitmap()
        }.getOrNull()
    }

    /** Tells Android which shortcuts each of [apps] still has pinned here; the others are let go. */
    suspend fun unpin(apps: List<PinnedIds>) = withContext(Dispatchers.IO) {
        apps.forEach { app ->
            // Refused while the profile is locked, or when the app itself is gone.
            val user = userForSerial(app.profileSerial) ?: return@forEach
            runCatching { launcherApps?.pinShortcuts(app.packageName, app.ids, user) }
        }
    }

    /** Drops the drawn icons of [packageName] in every profile, so its new icon is drawn. */
    private fun forget(packageName: String) {
        iconCache.keys.removeAll { it.startsWith("$packageName/") }
    }

    /** Every profile with apps a launcher may show, with whether each is paused or locked. */
    fun profiles(): List<ProfileInfo> {
        val launcher = launcherApps ?: return emptyList()
        val me = Process.myUserHandle()
        return runCatching { launcher.profiles }.getOrElse { listOf(me) }.map { describe(it, me) }
    }

    private fun describe(user: UserHandle, me: UserHandle): ProfileInfo {
        if (user == me) return ProfileInfo(user, null, ProfileKind.PERSONAL, paused = false)
        val serial = runCatching { userManager?.getSerialNumberForUser(user) }.getOrNull()
            ?.takeIf { it >= 0 }
            ?: user.hashCode().toLong()
        // LauncherApps tells a launcher the profile's type from Android 15 on; the type names are
        // the platform's own strings, written out so a renamed constant cannot break the match.
        val type = runCatching { launcherApps?.getLauncherUserInfo(user)?.userType }.getOrNull()
        val kind = when (type) {
            USER_TYPE_PRIVATE -> ProfileKind.PRIVATE
            USER_TYPE_MANAGED -> ProfileKind.WORK
            null -> ProfileKind.WORK
            else -> ProfileKind.OTHER
        }
        val paused = runCatching { userManager?.isQuietModeEnabled(user) == true }.getOrDefault(false)
        return ProfileInfo(user, serial, kind, paused)
    }

    /**
     * Pauses or resumes work apps, or locks or unlocks Private Space. Android lets the default
     * home app do this; unlocking Private Space shows the system's own lock screen first. False
     * when Android refused (for example when Vela is not the home app).
     */
    fun setProfilePaused(user: UserHandle, paused: Boolean): Boolean =
        runCatching { userManager?.requestQuietModeEnabled(paused, user) == true }.getOrDefault(false)

    private companion object {
        /** The largest icon Vela draws is 61 dp ([IconSizing]); a little over keeps it sharp when scaled. */
        const val ICON_SIZE_DP = 64

        const val USER_TYPE_PRIVATE = "android.os.usertype.profile.PRIVATE"
        const val USER_TYPE_MANAGED = "android.os.usertype.profile.MANAGED"
    }

    fun byKey(apps: List<AppEntry>): Map<String, AppEntry> = apps.associateBy { it.key }

    /**
     * Calls [onChange] whenever the set of launchable apps changes: one installed, removed or
     * updated, or a work profile appearing or going away. A fresh install passes its package and
     * profile, so "Add new apps to home screen" can place it. This is the callback a launcher is
     * meant to use, so a new app shows up in the drawer without the launcher being restarted.
     *
     * An uninstalled app is also passed to [onRemoved], so its icons can be taken away. Android
     * reports that only for a real removal, not for an update or an app that is merely unavailable.
     *
     * The callback arrives on the thread this was called from, which is the caller's main thread.
     * Returns a handle that unregisters it.
     */
    fun watchChanges(
        onRemoved: (packageName: String, user: UserHandle) -> Unit = { _, _ -> },
        onChange: (newPackage: Pair<String, UserHandle>?) -> Unit,
    ): AutoCloseable {
        val launcher = launcherApps ?: return AutoCloseable { }
        val callback = object : LauncherApps.Callback() {
            // Only a fresh install arrives here; an update comes as a change.
            override fun onPackageAdded(packageName: String, user: UserHandle) {
                forget(packageName)
                onChange(packageName to user)
            }
            override fun onPackageRemoved(packageName: String, user: UserHandle) {
                forget(packageName)
                onRemoved(packageName, user)
                onChange(null)
            }
            override fun onPackageChanged(packageName: String, user: UserHandle) {
                forget(packageName)
                onChange(null)
            }
            override fun onPackagesAvailable(
                packageNames: Array<out String>,
                user: UserHandle,
                replacing: Boolean,
            ) {
                packageNames.forEach(::forget)
                onChange(null)
            }
            override fun onPackagesUnavailable(
                packageNames: Array<out String>,
                user: UserHandle,
                replacing: Boolean,
            ) {
                packageNames.forEach(::forget)
                onChange(null)
            }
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
                                ?.let { IconRenderer.render(it, 96, IconShapes.currentPath()) }
                                ?.asImageBitmap()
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

/** [apps] by the name shown, the way the phone's language sorts names. */
fun inNameOrder(apps: List<AppEntry>): List<AppEntry> {
    val collator = Collator.getInstance().apply { strength = Collator.PRIMARY }
    return apps.sortedWith(compareBy<AppEntry, String>(collator) { it.label.lowercase() })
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

/** A drawn icon, or the fact that an app has none, so it isn't asked for again. */
private class DrawnIcon(val bitmap: ImageBitmap?)
