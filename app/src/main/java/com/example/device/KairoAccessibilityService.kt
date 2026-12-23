package com.example.device

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.hub.IndexedScreenNode
import com.example.hub.IndexedScreenSnapshot
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.math.hypot

/**
 * Opt-in, user-controlled Accessibility Helper for Kairo across ALL apps.
 * Supports:
 * - Global actions (Home, Back, Recents, Notifications, Quick Settings)
 * - Indexed screen snapshots with live element refs ([1], [2], ...) for multi-step autonomous tasks
 * - Ref-based tapping & typing, plus humanized Bezier gesture swipes, taps, double-taps, and long-presses
 * - Event-driven screen settle wait, popup auto-dismiss, and YouTube Skip-Ad helper
 * Always skips password fields and performs zero background logging.
 */
class KairoAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _connected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val type = event?.eventType ?: return
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString().orEmpty()
            if (pkg.isNotBlank() && pkg != _activePackage.value) {
                _activePackage.value = pkg
            }
            lastWindowChangeMs.set(System.currentTimeMillis())
        } else if (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            val now = System.currentTimeMillis()
            if (now - lastWindowChangeMs.get() >= 120L) {
                lastWindowChangeMs.set(now)
            }
        }
    }

    override fun onInterrupt() {
        // No continuous work to interrupt.
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        _connected.value = false
        clearIndexedRefs()
        super.onDestroy()
    }

    companion object {
        @Volatile
        private var instance: KairoAccessibilityService? = null

        private val _connected = MutableStateFlow(false)
        val connected: StateFlow<Boolean> = _connected.asStateFlow()

        private val _activePackage = MutableStateFlow("")
        val activePackage: StateFlow<String> = _activePackage.asStateFlow()

        private val lastWindowChangeMs = AtomicLong(0L)
        private val screenVersionCounter = AtomicLong(0L)

        @Volatile
        private var lastIndexedVersion: Long = 0L

        @Volatile
        private var indexedBoundsByRef: Map<Int, Rect> = emptyMap()

        @Volatile
        private var indexedLabelsByRef: Map<Int, String> = emptyMap()

        private fun clearIndexedRefs() {
            indexedBoundsByRef = emptyMap()
            indexedLabelsByRef = emptyMap()
        }

        fun isConnected(): Boolean = instance != null

        fun getScreenSize(): Pair<Int, Int> {
            val svc = instance ?: return 1080 to 2400
            val dm = svc.resources.displayMetrics
            return dm.widthPixels.coerceAtLeast(1) to dm.heightPixels.coerceAtLeast(1)
        }

        fun performSafeAction(globalAction: Int): Boolean {
            val svc = instance ?: return false
            return runCatching { svc.performGlobalAction(globalAction) }.getOrDefault(false)
        }

        fun performBack(): Boolean = performSafeAction(GLOBAL_ACTION_BACK)
        fun performHome(): Boolean = performSafeAction(GLOBAL_ACTION_HOME)

        /**
         * Captures a compact indexed snapshot of all visible non-password interactive/text nodes
         * with stable numeric refs ([1], [2], ...) for autonomous multi-step task planning.
         */
        fun captureIndexedScreen(maxDepth: Int = 16, maxNodes: Int = 48): IndexedScreenSnapshot {
            val svc = instance ?: return IndexedScreenSnapshot("", emptyList(), "disconnected", 0L)
            val root = svc.rootInActiveWindow
                ?: return IndexedScreenSnapshot(_activePackage.value, emptyList(), "empty", 0L)
            return try {
                val pkg = root.packageName?.toString()?.ifBlank { _activePackage.value }.orEmpty()
                if (pkg.isNotBlank()) _activePackage.value = pkg

                val nodes = mutableListOf<IndexedScreenNode>()
                val boundsMap = mutableMapOf<Int, Rect>()
                val labelsMap = mutableMapOf<Int, String>()
                val hashBuilder = StringBuilder(pkg).append('|')
                val nextRef = intArrayOf(1)

                fun traverse(node: AccessibilityNodeInfo?, depth: Int) {
                    if (node == null || depth > maxDepth || nodes.size >= maxNodes) return
                    if (node.isPassword || !node.isVisibleToUser) return

                    val text = node.text?.toString()?.trim().orEmpty()
                    val desc = node.contentDescription?.toString()?.trim().orEmpty()
                    val viewId = node.viewIdResourceName.orEmpty()
                    val clickable = node.isClickable
                    val editable = node.isEditable
                    val scrollable = node.isScrollable

                    if (clickable || editable || scrollable || text.isNotBlank() || desc.isNotBlank()) {
                        val rect = Rect()
                        node.getBoundsInScreen(rect)
                        if (rect.width() > 2 && rect.height() > 2) {
                            val ref = nextRef[0]++
                            nodes.add(
                                IndexedScreenNode(
                                    ref = ref,
                                    text = text.take(80),
                                    desc = desc.take(80),
                                    id = viewId,
                                    className = node.className?.toString().orEmpty(),
                                    clickable = clickable,
                                    editable = editable,
                                    scrollable = scrollable,
                                    bounds = listOf(rect.left, rect.top, rect.right, rect.bottom)
                                )
                            )
                            boundsMap[ref] = Rect(rect)
                            labelsMap[ref] = text.ifBlank { desc }
                            if (nodes.size <= 35) {
                                hashBuilder.append(text.take(16))
                                    .append(desc.take(12))
                                    .append(rect.centerX() / 20)
                                    .append(',')
                                    .append(rect.centerY() / 20)
                                    .append(';')
                            }
                        }
                    }

                    for (i in 0 until node.childCount) {
                        if (nodes.size >= maxNodes) break
                        traverse(node.getChild(i), depth + 1)
                    }
                }

                traverse(root, 0)
                val ver = screenVersionCounter.incrementAndGet()
                lastIndexedVersion = ver
                indexedBoundsByRef = boundsMap
                indexedLabelsByRef = labelsMap
                IndexedScreenSnapshot(
                    packageName = pkg,
                    nodes = nodes,
                    stateHash = hashBuilder.toString().hashCode().toString(),
                    screenVersion = ver
                )
            } finally {
                @Suppress("DEPRECATION")
                runCatching { root.recycle() }
            }
        }

        /**
         * Event-driven settle wait: waits until the screen stops changing (debounceMs) OR
         * changes from [previousHash] within [maxTimeoutMs]. Avoids blind long sleeps.
         */
        suspend fun awaitSettledScreen(
            previousHash: String,
            actionStartedAtMs: Long,
            maxTimeoutMs: Long = 1600L,
            debounceMs: Long = 220L
        ): IndexedScreenSnapshot {
            val deadline = actionStartedAtMs + maxTimeoutMs
            delay(320L)
            var latest = captureIndexedScreen()
            while (System.currentTimeMillis() < deadline) {
                val changed = previousHash.isNotBlank() && latest.stateHash != previousHash
                val quietFor = System.currentTimeMillis() - lastWindowChangeMs.get()
                if (changed && quietFor >= debounceMs) {
                    return latest
                }
                delay(320L)
                latest = captureIndexedScreen()
            }
            return latest
        }

        /**
         * Clicks element [ref] via Accessibility node click first (exact center bounds),
         * falling back to a real gesture tap if the node refuses ACTION_CLICK.
         */
        suspend fun tapByRef(ref: Int): Boolean {
            val bounds = indexedBoundsByRef[ref] ?: return false
            val targetLabel = indexedLabelsByRef[ref].orEmpty()
            val svc = instance ?: return false
            val root = svc.rootInActiveWindow
            if (root != null) {
                try {
                    val node = findNodeByBoundsAndLabel(root, bounds, targetLabel)
                    if (node != null && clickNodeOrAncestor(node)) {
                        return true
                    }
                } finally {
                    @Suppress("DEPRECATION")
                    runCatching { root.recycle() }
                }
            }
            // Safe text-area tap (0.62f width on wide WhatsApp-like rows to avoid DP avatar popup)
            val (w, _) = getScreenSize()
            val tapX = if (bounds.width() > w * 0.6f && bounds.height() in 90..260) {
                bounds.left + bounds.width() * 0.62f
            } else {
                bounds.exactCenterX()
            }
            return tapCoordinates(tapX, bounds.exactCenterY())
        }

        /**
         * Focuses & types [text] into editable ref [ref], optionally clearing first and submitting Enter.
         */
        suspend fun typeByRef(ref: Int, text: String, submitEnter: Boolean = true): Boolean {
            val bounds = indexedBoundsByRef[ref] ?: return typeIntoEditable(text, submitEnter)
            // Tap input field to ensure soft focus first
            tapCoordinates(bounds.exactCenterX(), bounds.exactCenterY())
            delay(220L)
            return typeIntoEditable(text, submitEnter)
        }

        /**
         * Dispatches a single tap at screen pixel coordinates (x, y).
         */
        suspend fun tapCoordinates(x: Float, y: Float): Boolean {
            val svc = instance ?: return false
            val (sw, sh) = getScreenSize()
            val px = x.coerceIn(2f, (sw - 2).coerceAtLeast(2).toFloat())
            val py = y.coerceIn(2f, (sh - 2).coerceAtLeast(2).toFloat())
            val path = Path().apply { moveTo(px, py) }
            val stroke = GestureDescription.StrokeDescription(path, 0L, 65L)
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            return dispatchGestureAsync(svc, gesture)
        }

        /**
         * Native 2-stroke double-tap (for Instagram Reels / Photos / Maps zoom).
         */
        suspend fun doubleTapCoordinates(x: Float, y: Float): Boolean {
            val svc = instance ?: return false
            val (sw, sh) = getScreenSize()
            val px = x.coerceIn(2f, (sw - 2).coerceAtLeast(2).toFloat())
            val py = y.coerceIn(2f, (sh - 2).coerceAtLeast(2).toFloat())
            val p1 = Path().apply { moveTo(px, py) }
            val p2 = Path().apply { moveTo(px + 2f, py + 2f) }
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(p1, 0L, 50L))
                .addStroke(GestureDescription.StrokeDescription(p2, 110L, 50L))
                .build()
            return dispatchGestureAsync(svc, gesture)
        }

        /**
         * Long-press gesture at (x, y) for [holdMs].
         */
        suspend fun longPressCoordinates(x: Float, y: Float, holdMs: Long = 650L): Boolean {
            val svc = instance ?: return false
            val (sw, sh) = getScreenSize()
            val px = x.coerceIn(2f, (sw - 2).coerceAtLeast(2).toFloat())
            val py = y.coerceIn(2f, (sh - 2).coerceAtLeast(2).toFloat())
            val path = Path().apply { moveTo(px, py) }
            val stroke = GestureDescription.StrokeDescription(path, 0L, holdMs.coerceIn(400L, 2500L))
            return dispatchGestureAsync(svc, GestureDescription.Builder().addStroke(stroke).build())
        }

        /**
         * Humanized quadratic Bezier swipe (smooth thumb arc rather than robotic straight line).
         */
        suspend fun swipeHumanized(
            x1: Float,
            y1: Float,
            x2: Float,
            y2: Float,
            durationMs: Long = 360L
        ): Boolean {
            val svc = instance ?: return false
            val (sw, sh) = getScreenSize()
            val sx = x1.coerceIn(4f, (sw - 4).coerceAtLeast(4).toFloat())
            val sy = y1.coerceIn(4f, (sh - 4).coerceAtLeast(4).toFloat())
            val ex = x2.coerceIn(4f, (sw - 4).coerceAtLeast(4).toFloat())
            val ey = y2.coerceIn(4f, (sh - 4).coerceAtLeast(4).toFloat())
            val dx = ex - sx
            val dy = ey - sy
            val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
            val offset = (dist * 0.07f).coerceIn(-60f, 60f)
            val cx = (sx + ex) * 0.5f + (-dy / dist) * offset
            val cy = (sy + ey) * 0.5f + (dx / dist) * offset
            val path = Path().apply {
                moveTo(sx, sy)
                quadTo(cx, cy, ex, ey)
            }
            val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(180L, 1200L))
            return dispatchGestureAsync(svc, GestureDescription.Builder().addStroke(stroke).build())
        }

        private suspend fun dispatchGestureAsync(
            svc: AccessibilityService,
            gesture: GestureDescription
        ): Boolean = withTimeoutOrNull(2500L) {
            suspendCancellableCoroutine { cont ->
                val ok = runCatching {
                    svc.dispatchGesture(
                        gesture,
                        object : GestureResultCallback() {
                            override fun onCompleted(gestureDescription: GestureDescription?) {
                                if (cont.isActive) cont.resume(true)
                            }

                            override fun onCancelled(gestureDescription: GestureDescription?) {
                                if (cont.isActive) cont.resume(false)
                            }
                        },
                        null
                    )
                }.getOrDefault(false)
                if (!ok && cont.isActive) cont.resume(false)
            }
        } ?: false

        /**
         * Auto-dismisses benign nuisance popups ("Not now", "Maybe later", "Skip", "No thanks").
         * Never auto-taps permission Allow/Confirm/Pay buttons!
         */
        fun dismissCommonPopup(): String? {
            val svc = instance ?: return null
            val root = svc.rootInActiveWindow ?: return null
            val dismissLabels = listOf("not now", "maybe later", "no thanks", "skip for now", "later", "got it", "अभी नहीं")
            return try {
                for (label in dismissLabels) {
                    val node = findBestTextNode(root, label, exactOrWholeWordOnly = true)
                    if (node != null && clickNodeOrAncestor(node)) {
                        return label
                    }
                }
                null
            } finally {
                @Suppress("DEPRECATION")
                runCatching { root.recycle() }
            }
        }

        fun skipYouTubeAdIfActive(): Boolean {
            val svc = instance ?: return false
            val root = svc.rootInActiveWindow ?: return false
            return try {
                val skipNode = listOf("skip ad", "skip ads", "skip", "छोड़ें")
                    .firstNotNullOfOrNull { findBestTextNode(root, it, exactOrWholeWordOnly = true) }
                    ?: return false
                clickNodeOrAncestor(skipNode)
            } finally {
                @Suppress("DEPRECATION")
                runCatching { root.recycle() }
            }
        }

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

        fun findAndClickSearchTrigger(): Boolean {
            val svc = instance ?: return false
            val root = svc.rootInActiveWindow ?: return false
            return try {
                val searchIds = listOf(
                    "search_tab", "action_bar_search_edit_text", "search_src_text",
                    "search_box", "search_bar", "search_button", "action_search",
                    "menu_search", "menuitem_search", "my_search_bar", "et_search",
                    "search_input", "rs_search_src_text", "search_edit_text", "chrome_search"
                )
                val searchLabels = listOf(
                    "search and explore", "search", "explore", "find", "khoj", "dhundo", "खोजें"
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
                listOf("send", "भेजें", "search", "go", "submit", "done").any { label ->
                    val n = findBestTextNode(root, label, exactOrWholeWordOnly = true)
                    n != null && clickNodeOrAncestor(n)
                }
            } finally {
                @Suppress("DEPRECATION")
                runCatching { root.recycle() }
            }
        }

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
            if (typeIntoEditable(query, submit = true)) return true
            if (findAndClickSearchTrigger()) {
                delay(650L)
                if (typeIntoEditable(query, submit = true)) return true
                if (findAndClickSearchTrigger()) {
                    delay(450L)
                    return typeIntoEditable(query, submit = true)
                }
            }
            return false
        }

        private fun findNodeByBoundsAndLabel(
            root: AccessibilityNodeInfo,
            targetBounds: Rect,
            targetLabel: String
        ): AccessibilityNodeInfo? {
            val stack = ArrayDeque<AccessibilityNodeInfo>()
            stack.add(root)
            val rect = Rect()
            val cleanTarget = targetLabel.trim().lowercase(Locale.ROOT)
            while (stack.isNotEmpty()) {
                val node = stack.removeLast()
                if (node.isPassword || !node.isVisibleToUser) continue
                node.getBoundsInScreen(rect)
                val samePos = kotlin.math.abs(rect.centerX() - targetBounds.centerX()) <= 18 &&
                    kotlin.math.abs(rect.centerY() - targetBounds.centerY()) <= 18
                if (samePos) {
                    if (cleanTarget.isBlank()) return node
                    val t = node.text?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
                    val d = node.contentDescription?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
                    if (t == cleanTarget || d == cleanTarget || node.isClickable || node.isEditable) {
                        return node
                    }
                }
                for (i in 0 until node.childCount) {
                    node.getChild(i)?.let { stack.add(it) }
                }
            }
            return null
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
            val label = text.ifBlank { desc }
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

                if (text == query || desc == query) return node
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
                    if (current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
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
