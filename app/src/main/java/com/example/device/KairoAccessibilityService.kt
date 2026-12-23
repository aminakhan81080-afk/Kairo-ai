package com.example.device

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Opt-in, user-controlled Accessibility Helper for Kairo.
 * Lets Kairo perform safe global navigation actions (Home, Back, Recents,
 * Notifications, Quick Settings) only when triggered by the user, and displays
 * connection status inside Kairo's Control Center.
 * Does NOT read private screen text, passwords, or perform covert actions.
 */
class KairoAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _connected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString().orEmpty()
            if (pkg.isNotBlank()) {
                _activePackage.value = pkg
            }
        }
    }

    override fun onInterrupt() {
        // No continuous work to interrupt.
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        _connected.value = false
        super.onDestroy()
    }

    companion object {
        @Volatile
        private var instance: KairoAccessibilityService? = null

        private val _connected = MutableStateFlow(false)
        val connected: StateFlow<Boolean> = _connected.asStateFlow()

        private val _activePackage = MutableStateFlow("")
        val activePackage: StateFlow<String> = _activePackage.asStateFlow()

        fun performSafeAction(globalAction: Int): Boolean {
            val svc = instance ?: return false
            return runCatching { svc.performGlobalAction(globalAction) }.getOrDefault(false)
        }
    }
}
