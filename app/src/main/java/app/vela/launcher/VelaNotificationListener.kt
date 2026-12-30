/**
 * The notification listener behind the dots on app icons: it keeps the names of apps with a
 * notification and nothing else.
 */
package app.vela.launcher

import app.vela.launcher.data.NotifiedApps
import app.vela.launcher.data.appKey
import app.vela.launcher.data.tabKeyOf
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.UserHandle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Loom's notification dots need to know which apps have a notification without reading any of them.
 *
 * A listener service is the only way an app may learn that, so Vela keeps just the package names
 * with an active notification and nothing else: no titles, no text, no icons. The dots are on by
 * default but do nothing until the user grants notification access in system settings.
 *
 * The whole list is asked for once, as Android connects the service; from then on each notification
 * that comes or goes is counted by itself. Android calls all of this on the main thread.
 */
class VelaNotificationListener : NotificationListenerService() {

    private val notified = NotifiedApps()

    /** Each profile's serial number, asked for once: it never changes. */
    private val serials = HashMap<UserHandle, Long?>()

    override fun onListenerConnected() {
        notified.clear()
        runCatching { activeNotifications }.getOrNull().orEmpty().forEach { notified.add(it.key, appOf(it)) }
        _packages.value = notified.apps
    }

    override fun onListenerDisconnected() {
        notified.clear()
        _packages.value = emptySet()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null || sbn.key in notified) return
        notified.add(sbn.key, appOf(sbn))
        _packages.value = notified.apps
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn != null && notified.remove(sbn.key)) _packages.value = notified.apps
    }

    /** The app a notification is from, as [app.vela.launcher.data.AppEntry.tabKey] names it. */
    private fun appOf(sbn: StatusBarNotification): String {
        val serial = serials.getOrPut(sbn.user) { Graph.of(this).apps.serialFor(sbn.user) }
        return tabKeyOf(appKey(sbn.packageName, activityName = "", serial))
    }

    companion object {
        private val _packages = MutableStateFlow<Set<String>>(emptySet())

        /** The apps with a notification, by [app.vela.launcher.data.AppEntry.tabKey]: each profile's copy apart. */
        val packages: StateFlow<Set<String>> = _packages.asStateFlow()

        fun isEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners",
            ) ?: return false
            val component = ComponentName(context, VelaNotificationListener::class.java)
            return flat.split(':').any { entry ->
                entry.contains(context.packageName) ||
                    entry.contains(component.flattenToString(), ignoreCase = true)
            }
        }

        fun requestAccess(context: Context) {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        }
    }
}
