package app.vela.launcher.util

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.app.ActivityOptions
import android.content.pm.LauncherApps
import app.vela.launcher.data.AppEntry
import app.vela.launcher.data.AppShortcut

/**
 * Launches an app the way a launcher should: through LauncherApps so work-profile apps start in
 * their own user, with a plain intent as the fallback.
 */
fun launchApp(context: Context, entry: AppEntry) {
    val component = ComponentName(entry.packageName, entry.activityName)
    val options = runCatching {
        ActivityOptions.makeCustomAnimation(context, android.R.anim.fade_in, android.R.anim.fade_out).toBundle()
    }.getOrNull()
    val bounds = Rect(0, 0, 0, 0)

    val launcherApps = context.getSystemService(LauncherApps::class.java)
    val started = launcherApps != null && runCatching {
        launcherApps.startMainActivity(component, entry.user, bounds, options)
    }.isSuccess

    if (started) return

    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(component)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
        )
    }
}

/** Opens a feed article, app details or any other link in whatever handles it. */
fun openExternal(context: Context, uri: String) {
    val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(uri))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // Nothing handles this scheme; dropping it is better than crashing the home screen.
    }
}

/**
 * Opens the system wallpaper picker, where the home screen's wallpaper (and only its) is chosen.
 * Returns false when the device has nothing that handles the intent.
 */
fun openWallpaperPicker(context: Context): Boolean = try {
    context.startActivity(
        Intent(Intent.ACTION_SET_WALLPAPER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
    true
} catch (_: ActivityNotFoundException) {
    false
}

/** Opens the system App Info page for an app, where it can be force-stopped or uninstalled. */
/** Runs one of an app's published shortcuts, in the app's own profile. */
fun launchShortcut(context: Context, shortcut: AppShortcut) {
    val launcherApps = context.getSystemService(LauncherApps::class.java) ?: return
    runCatching {
        launcherApps.startShortcut(
            shortcut.packageName,
            shortcut.id,
            null,
            null,
            shortcut.user,
        )
    }
}

fun openAppInfo(context: Context, entry: AppEntry) {
    runCatching {
        context.startActivity(
            Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(android.net.Uri.parse("package:${entry.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
