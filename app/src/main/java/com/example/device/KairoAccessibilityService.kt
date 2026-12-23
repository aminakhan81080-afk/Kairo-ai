package com.example.device

import android.accessibilityservice.AccessibilityService
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Opt-in, user-controlled Accessibility Helper for Kairo.
 * Performs safe global actions (Home, Back, Recents, Notifications, Quick Settings)
 * and user-triggered UI helpers (tap visible label, scroll, type into focused input,
 * or return a brief visible label summary when explicitly asked).
 * Always skips password fields and performs zero background logging.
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

        fun isConnected(): Boolean = instance != null

        fun performSafeAction(globalAction: Int): Boolean {
            val svc = instance ?: return false
            return runCatching { svc.performGlobalAction(globalAction) }.getOrDefault(false)
        }

        /**
         * Returns a concise summary of visible non-password text labels on the active window.
         * Called strictly on explicit user request ("screen pe kya hai", "read screen").
         */
        fun readVisibleScreenSummary(maxItems: Int = 28): String? {
            val svc = instance ?: return null
            val root = svc.rootInActiveWindow ?: return null
            return try {
                val labels = LinkedHashSet<String>()
                collectVisibleLabels(root, labels, maxItems)
                if (labels.isEmpty()) {
                    "Screen active (${_activePackage.value.ifBlank { "unknown app" }}), no readable text found."
                } else {
                    val pkg = _activePackage.value.substringAfterLast('.').ifBlank { "app" }
                    "Active app: $pkg\nVisible items: ${labels.joinToString(" | ")}"
                }
            } finally {
                @Suppress("DEPRECATION")
                runCatching { root.recycle() }
            }
        }

        /**
         * Finds a visible non-password node matching [targetText] (exact first, then contains)
         * and clicks it or its nearest clickable ancestor.
         */
        fun findAndClickText(targetText: String): Boolean {
            val svc = instance ?: return false
            val query = targetText.trim().lowercase(Locale.ROOT)
            if (query.isBlank()) return false
            val root = svc.rootInActiveWindow ?: return false
            return try {
                val match = findBestTextNode(root, query) ?: return false
                clickNodeOrAncestor(match)
            } finally {
                @Suppress("DEPRECATION")
                runCatching { root.recycle() }
            }
        }

        /**
         * Scrolls the active scrollable container forward (down) or backward (up).
         */
        fun scrollScreen(forward: Boolean): Boolean {
            val svc = instance ?: return false
            val root = svc.rootInActiveWindow ?: return false
            return try {
                val scrollable = findFirstScrollable(root) ?: return false
                val action = if (forward) {
                    AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                } else {
                    AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                }
                scrollable.performAction(action)
            } finally {
                @Suppress("DEPRECATION")
                runCatching { root.recycle() }
            }
        }

        /**
         * Sets text inside the currently focused or first editable non-password input field.
         */
        fun typeIntoEditable(text: String): Boolean {
            val svc = instance ?: return false
            if (text.isBlank()) return false
            val root = svc.rootInActiveWindow ?: return false
            return try {
                val target = findEditableNode(root) ?: return false
                val args = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
                }
                target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            } finally {
                @Suppress("DEPRECATION")
                runCatching { root.recycle() }
            }
        }

        private fun collectVisibleLabels(
            node: AccessibilityNodeInfo?,
            out: LinkedHashSet<String>,
            maxItems: Int
        ) {
            if (node == null || out.size >= maxItems) return
            if (node.isPassword || !node.isVisibleToUser) return

            val text = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            val label = when {
                text.isNotBlank() -> text
                desc.isNotBlank() -> desc
                else -> ""
            }
            if (label.length in 2..60 && !label.startsWith("http", ignoreCase = true)) {
                out.add(label.replace('\n', ' '))
            }
            for (i in 0 until node.childCount) {
                if (out.size >= maxItems) break
                collectVisibleLabels(node.getChild(i), out, maxItems)
            }
        }

        private fun findBestTextNode(
            root: AccessibilityNodeInfo,
            query: String
        ): AccessibilityNodeInfo? {
            var containsMatch: AccessibilityNodeInfo? = null
            val stack = ArrayDeque<AccessibilityNodeInfo>()
            stack.add(root)
            while (stack.isNotEmpty()) {
                val node = stack.removeLast()
                if (node.isPassword || !node.isVisibleToUser) continue

                val text = node.text?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
                val desc = node.contentDescription?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()

                if (text == query || desc == query) {
                    return node
                }
                if (containsMatch == null &&
                    (text.contains(query) || desc.contains(query)) &&
                    (text.isNotBlank() || desc.isNotBlank())
                ) {
                    containsMatch = node
                }
                for (i in 0 until node.childCount) {
                    node.getChild(i)?.let { stack.add(it) }
                }
            }
            return containsMatch
        }

        private fun clickNodeOrAncestor(node: AccessibilityNodeInfo): Boolean {
            var current: AccessibilityNodeInfo? = node
            var depth = 0
            while (current != null && depth < 6) {
                if (current.isClickable && current.isEnabled) {
                    if (current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        return true
                    }
                }
                current = current.parent
                depth++
            }
            return runCatching { node.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
        }

        private fun findFirstScrollable(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            val stack = ArrayDeque<AccessibilityNodeInfo>()
            stack.add(root)
            while (stack.isNotEmpty()) {
                val node = stack.removeFirst()
                if (node.isVisibleToUser && node.isScrollable) return node
                for (i in 0 until node.childCount) {
                    node.getChild(i)?.let { stack.add(it) }
                }
            }
            return null
        }

        private fun findEditableNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (focused != null && focused.isEditable && !focused.isPassword && focused.isVisibleToUser) {
                return focused
            }
            val stack = ArrayDeque<AccessibilityNodeInfo>()
            stack.add(root)
            while (stack.isNotEmpty()) {
                val node = stack.removeFirst()
                if (node.isVisibleToUser && node.isEditable && !node.isPassword) return node
                for (i in 0 until node.childCount) {
                    node.getChild(i)?.let { stack.add(it) }
                }
            }
            return null
        }
    }
}
