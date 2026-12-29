package com.example.mangaruler

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Build
import android.view.accessibility.AccessibilityEvent

/**
 * Only used to ask the system for a normal screenshot, as if the hardware buttons were pressed.
 * It reads no screen content and reacts to no events.
 */
class ScreenshotService : AccessibilityService() {

    companion object {
        private var instance: ScreenshotService? = null

        val isEnabled: Boolean get() = instance != null

        fun takeScreenshot(): Boolean =
            Build.VERSION.SDK_INT >= 28 &&
                instance?.performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT) == true
    }

    override fun onServiceConnected() {
        instance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}
}
