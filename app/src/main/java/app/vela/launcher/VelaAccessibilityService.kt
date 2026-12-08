/**
 * The one accessibility service Vela ships, and its only job: perform a global action on request.
 *
 * Android only lets an accessibility service turn the screen off (`GLOBAL_ACTION_LOCK_SCREEN`) and
 * open the notification shade (`GLOBAL_ACTION_NOTIFICATIONS`) on behalf of another app, so the home
 * screen's gestures route through here. Unlike a device-admin `lockNow()`, locking this way keeps
 * fingerprint and face unlock working for the next unlock.
 *
 * The service listens to no events and reads no window content; gestures simply stop working when
 * the user has not enabled it, and the settings screen says so.
 */
package app.vela.launcher

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

/** The accessibility service behind the lock and notification gestures; see the file description. */
class VelaAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        instance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    companion object {
        @Volatile
        private var instance: VelaAccessibilityService? = null

        /** True once the user has enabled Vela in Accessibility settings. */
        val isEnabled: Boolean get() = instance != null

        /** Turns the screen off and locks the device. False when the service is off. */
        fun lockScreen(): Boolean = instance?.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) == true

        /** Pulls down the notification shade. False when the service is off. */
        fun openNotifications(): Boolean =
            instance?.performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS) == true
    }
}
