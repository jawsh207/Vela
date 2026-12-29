/**
 * Starting things from the home screen: apps, their shortcuts, pinned shortcuts, App info, the
 * uninstall prompt, links and the wallpaper picker. Apps and shortcuts go through LauncherApps so a work or Private Space app
 * starts in its own profile, and open with the system's grow-from-the-icon animation.
 */
package app.vela.launcher.util

import android.app.ActivityOptions
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.os.UserHandle
import android.view.View
import app.vela.launcher.R
import app.vela.launcher.data.AppEntry
import app.vela.launcher.data.AppShortcut

/**
 * Where a launch came from on screen, in window pixels: the app grows out of this square, as it
 * does from Launcher3's icons. Null starts it with the system's default animation.
 */
data class LaunchSource(val view: View, val bounds: Rect)

private fun LaunchSource?.options(): Bundle? = this?.let { source ->
    runCatching {
        ActivityOptions.makeScaleUpAnimation(
            source.view,
            source.bounds.left,
            source.bounds.top,
            source.bounds.width(),
            source.bounds.height(),
        ).toBundle()
    }.getOrNull()
}

/** Launches an app in its own profile, with a plain intent as the fallback for the phone's user. */
fun launchApp(context: Context, entry: AppEntry, source: LaunchSource? = null) {
    val component = ComponentName(entry.packageName, entry.activityName)
    val options = source.options()
    val launcherApps = context.getSystemService(LauncherApps::class.java)
    val started = launcherApps != null && runCatching {
        launcherApps.startMainActivity(component, entry.user, source?.bounds, options)
    }.isSuccess
    if (started || entry.isManagedProfile) return

    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(component)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                .also { intent -> source?.let { intent.sourceBounds = it.bounds } },
            options,
        )
    }
}

/** Runs one of an app's published shortcuts, in the app's own profile. */
fun launchShortcut(context: Context, shortcut: AppShortcut, source: LaunchSource? = null) {
    startShortcut(context, shortcut.packageName, shortcut.id, shortcut.user, source)
}

/** Runs a shortcut by package and id, as pinned shortcuts on the desktop are stored. */
fun startShortcut(
    context: Context,
    packageName: String,
    id: String,
    user: UserHandle,
    source: LaunchSource? = null,
): Boolean {
    val launcherApps = context.getSystemService(LauncherApps::class.java) ?: return false
    return runCatching {
        launcherApps.startShortcut(packageName, id, source?.bounds, source.options(), user)
    }.isSuccess
}

/**
 * Opens a feed article, or any other link, in whatever handles it. Feeds can hold any address at all,
 * and Android answers some with an error of its own kind (a `file:` one, or a screen that isn't open
 * to other apps), so every refusal is let go: a dead link is better than a crashed home screen.
 */
fun openExternal(context: Context, uri: String) {
    val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(uri))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

/** Offers a story's [link] to other apps; [title] goes along for those that take one, such as mail. */
fun shareLink(context: Context, title: String, link: String) {
    val intent = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, title)
        .putExtra(Intent.EXTRA_TEXT, link)
    runCatching { context.startActivity(Intent.createChooser(intent, context.getString(R.string.share_article))) }
}

/**
 * Opens the system wallpaper picker, where the home screen's wallpaper is chosen. Returns false
 * when the device has nothing that handles the intent.
 */
fun openWallpaperPicker(context: Context): Boolean = try {
    context.startActivity(
        Intent(Intent.ACTION_SET_WALLPAPER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
    true
} catch (_: ActivityNotFoundException) {
    false
}

/**
 * Opens the system App Info page for an app, where it can be force-stopped or uninstalled: for a
 * work or Private Space app, the page of that copy.
 */
fun openAppInfo(context: Context, entry: AppEntry) {
    val launcherApps = context.getSystemService(LauncherApps::class.java)
    val component = ComponentName(entry.packageName, entry.activityName)
    val shown = launcherApps != null && runCatching {
        launcherApps.startAppDetailsActivity(component, entry.user, null, null)
    }.isSuccess
    if (shown) return
    runCatching {
        context.startActivity(
            Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(android.net.Uri.parse("package:${entry.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

/**
 * Whether [entry] can be uninstalled: false for apps built into the system, which can only be
 * disabled, as in other launchers. An updated system app still counts as built in.
 */
fun canUninstall(context: Context, entry: AppEntry): Boolean {
    val launcherApps = context.getSystemService(LauncherApps::class.java) ?: return false
    val info = runCatching { launcherApps.getApplicationInfo(entry.packageName, 0, entry.user) }.getOrNull()
        ?: return false
    return info.flags and ApplicationInfo.FLAG_SYSTEM == 0
}

/**
 * Asks Android to uninstall [entry], from its own profile. Android shows its confirmation; if the
 * app goes, Vela hears about it and takes its icons away.
 */
fun uninstallApp(context: Context, entry: AppEntry) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_DELETE, Uri.fromParts("package", entry.packageName, null))
                .putExtra(Intent.EXTRA_USER, entry.user)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
