package com.example.device

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Opt-in, user-controlled Accessibility Helper for Kairo across ALL apps.
 * Performs safe global actions (Home, Back, Recents, Notifications, Quick Settings)
 * and user-triggered UI helpers (tap visible label, search inside any app, type + submit,
 * scroll, or return a brief visible label summary when explicitly asked).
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
         * Called strictly on explicit user request or task planning when enabled.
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
        fun findAndClickText(targetText: String, exactOrWholeWordOnly: Boolean = false): Boolean {
            val svc = instance ?: return false
            val query = targetText.trim().lowercase(Locale.ROOT)
            if (query.isBlank()) return false
            val root = svc.rootInActiveWindow ?: return false
            return try {
                val match = findBestTextNode(root, query, exactOrWholeWordOnly) ?: return false
                clickNodeOrAncestor(match)
            } finally {
                @Suppress("DEPRECATION")
                runCatching { root.recycle() }
            }
        }

        /**
         * Finds and clicks a search tab/button/bar in ANY app (Instagram, YouTube, Zomato,
         * Amazon, Flipkart, Telegram, Settings, Chrome, Spotify, etc.).
         */
        fun findAndClickSearchTrigger(): Boolean {
            val svc = instance ?: return false
            val root = svc.rootInActiveWindow ?: return false
            return try {
                val searchIds = listOf(
                    "search_tab", "action_bar_search_edit_text", "search_src_text",
                    "search_box", "search_bar", "search_button", "action_search",
                    "menu_search", "et_search", "search_input", "rs_search_src_text",
                    "search_edit_text", "chrome_search"
                )
                val searchLabels = listOf(
                    "search and explore", "search", "explore", "find", "khoj", "dhundo"
                )
                val node = findNodeByIds(root, searchIds)
                    ?: searchLabels.firstNotNullOfOrNull { findBestTextNode(root, it) }
                    ?: return false
                clickNodeOrAncestor(node)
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
         * Sets text inside the currently focused or first editable non-password input field,
         * and optionally submits IME Enter / Search.
         */
        fun typeIntoEditable(text: String, submit: Boolean = false): Boolean {
            val svc = instance ?: return false
            if (text.isBlank()) return false
            val root = svc.rootInActiveWindow ?: return false
            return try {
                val target = findEditableNode(root) ?: return false
                val args = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
                }
                target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                val typed = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                if (submit && typed) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        target.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
                    } else {
                        findBestTextNode(root, "search")?.let { clickNodeOrAncestor(it) }
                    }
                }
                typed
            } finally {
                @Suppress("DEPRECATION")
                runCatching { root.recycle() }
            }
        }

        /**
         * Presses IME Enter/Search on focused input or clicks common submit buttons.
         */
        fun pressEnterOrSubmit(): Boolean {
            val svc = instance ?: return false
            val root = svc.rootInActiveWindow ?: return false
            return try {
                val focused = findEditableNode(root)
                if (focused != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    if (focused.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)) {
                        return true
                    }
                }
                listOf("send", "search", "go", "submit", "done").any { label ->
                    val n = findBestTextNode(root, label)
                    n != null && clickNodeOrAncestor(n)
                }
            } finally {
                @Suppress("DEPRECATION")
                runCatching { root.recycle() }
            }
        }

        /**
         * Cross-app automated search helper: waits for the target app to come to foreground,
         * opens its search bar/tab if needed, types [query], and submits Enter.
         */
        suspend fun automateSearchInActiveApp(
            expectedPackage: String?,
            query: String,
            timeoutMs: Long = 4500L
        ): Boolean {
            if (!isConnected() || query.isBlank()) return false
            val deadline = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < deadline) {
                val cur = _activePackage.value
                if (expectedPackage.isNullOrBlank() || cur.contains(expectedPackage, ignoreCase = true)) {
                    break
                }
                delay(220L)
            }
            delay(500L)
            // Try typing directly first (if search bar is already focused/visible)
            if (typeIntoEditable(query, submit = true)) {
                return true
            }
            // Otherwise tap search icon/tab, wait briefly, then type & submit
            if (findAndClickSearchTrigger()) {
                delay(650L)
                if (typeIntoEditable(query, submit = true)) {
                    return true
                }
                // Some apps (like Instagram Explore) require a second tap on the top search box
                if (findAndClickSearchTrigger()) {
                    delay(450L)
                    return typeIntoEditable(query, submit = true)
                }
            }
            return false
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

        private fun findNodeByIds(
            root: AccessibilityNodeInfo,
            idSubstrings: List<String>
        ): AccessibilityNodeInfo? {
            val stack = ArrayDeque<AccessibilityNodeInfo>()
            stack.add(root)
            while (stack.isNotEmpty()) {
                val node = stack.removeLast()
                if (node.isPassword || !node.isVisibleToUser) continue
                val vid = node.viewIdResourceName?.lowercase(Locale.ROOT).orEmpty()
                if (vid.isNotBlank() && idSubstrings.any { vid.contains(it) }) {
                    return node
                }
                for (i in 0 until node.childCount) {
                    node.getChild(i)?.let { stack.add(it) }
                }
            }
            return null
        }

        private fun findBestTextNode(
            root: AccessibilityNodeInfo,
            query: String,
            exactOrWholeWordOnly: Boolean = false
        ): AccessibilityNodeInfo? {
            var wholeWordMatch: AccessibilityNodeInfo? = null
            var containsMatch: AccessibilityNodeInfo? = null
            val wordBoundaryRx = Regex("(^|[^\\p{L}0-9])${Regex.escape(query)}($|[^\\p{L}0-9])")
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
                if (wholeWordMatch == null &&
                    ((text.length in 1..40 && wordBoundaryRx.containsMatchIn(text)) ||
                        (desc.length in 1..40 && wordBoundaryRx.containsMatchIn(desc)))
                ) {
                    wholeWordMatch = node
                }
                if (!exactOrWholeWordOnly && containsMatch == null &&
                    (text.contains(query) || desc.contains(query)) &&
                    (text.isNotBlank() || desc.isNotBlank())
                ) {
                    containsMatch = node
                }
                for (i in 0 until node.childCount) {
                    node.getChild(i)?.let { stack.add(it) }
                }
            }
            return wholeWordMatch ?: if (exactOrWholeWordOnly) null else containsMatch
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
