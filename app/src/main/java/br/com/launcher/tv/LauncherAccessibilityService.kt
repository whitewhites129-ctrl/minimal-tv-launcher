package br.com.launcher.tv

import android.accessibilityservice.AccessibilityService
import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import br.com.launcher.tv.core.HomeRoleController

/**
 * Routes only the global HOME key to Launcher Lite.
 *
 * All other keys are passed through unchanged so the OEM settings key/panel
 * remains under system control. HOME is consumed only after the launch request
 * succeeds; repeated DOWN events never start duplicate activities.
 */
class LauncherAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        val role = HomeRoleController(this).snapshot()
        Log.i(TAG, "HOME router connected; HOME state=${role.state}")
        enforceScreenTimeout()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        // Reapply the system timeout while any other app is in the foreground.
        enforceScreenTimeout()

        val packageName = event.packageName?.toString() ?: return
        if (packageName == "com.android.systemui" ||
            packageName == "com.google.android.apps.tv.launcherx" ||
            packageName == "com.google.android.tvlauncher"
        ) {
            Log.d(TAG, "Observed window transition: $packageName")
        }
    }

    private fun enforceScreenTimeout() {
        val prefs = getSharedPreferences("launcher_v2", MODE_PRIVATE)
        if (!prefs.getBoolean("keep_screen_awake", false)) return
        if (!Settings.System.canWrite(this)) return

        try {
            val current = Settings.System.getInt(
                contentResolver,
                Settings.System.SCREEN_OFF_TIMEOUT
            )
            if (current != Int.MAX_VALUE) {
                if (!prefs.contains("original_screen_off_timeout")) {
                    prefs.edit().putInt("original_screen_off_timeout", current).apply()
                }
                val updated = Settings.System.putInt(
                    contentResolver,
                    Settings.System.SCREEN_OFF_TIMEOUT,
                    Int.MAX_VALUE
                )
                Log.i(TAG, "Automatic screen timeout protection applied; success=$updated")
            }
        } catch (error: Exception) {
            Log.e(TAG, "Unable to update the system screen timeout", error)
        }
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_HOME) return false

        // Consume HOME's release and repeats, but launch only once on first DOWN.
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0) {
            return true
        }

        return try {
            val launch = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            startActivity(launch)
            Log.i(TAG, "HOME routed to Launcher Lite")
            true
        } catch (error: ActivityNotFoundException) {
            Log.e(TAG, "Unable to open Launcher Lite from HOME; passing HOME through", error)
            false
        } catch (error: SecurityException) {
            Log.e(TAG, "Security restriction while opening Launcher Lite; passing HOME through", error)
            false
        }
    }

    override fun onInterrupt() {
        Log.i(TAG, "HOME router interrupted")
    }

    private companion object {
        const val TAG = "LauncherLite.Accessibility"
    }
}
