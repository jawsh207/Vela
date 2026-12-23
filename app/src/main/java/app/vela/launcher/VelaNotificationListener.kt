/**
 * The notification listener behind the dots on app icons: it keeps the names of apps with a
 * notification and nothing else.
 */
package app.vela.launcher

import app.vela.launcher.data.appKey
import app.vela.launcher.data.tabKeyOf
import android.content.ComponentName
import android.content.Context
import android.content.Intent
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
 */
class VelaNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        publish()
    }

    override fun onListenerDisconnected() {
        _packages.value = emptySet()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        publish()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        publish()
    }

    private fun publish() {
        val active = runCatching { activeNotifications }.getOrNull()
        val apps = Graph.of(this).apps
        // Usually one or two profiles however many notifications there are, so each is asked for once.
        val serials = active.orEmpty().map { it.user }.distinct().associateWith(apps::serialFor)
        _packages.value = active.orEmpty()
            .mapTo(HashSet()) { tabKeyOf(appKey(it.packageName, activityName = "", serials[it.user])) }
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
