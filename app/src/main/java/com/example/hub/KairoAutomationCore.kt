package com.example.hub

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Core automation primitives for Kairo:
 * - Hard idempotency & global task mutex (prevents duplicate or colliding device actions)
 * - Indexed screen snapshot model & compact element-ref prompt formatter
 * - Screen-diff loop breaker
 * - Multi-app compound command splitter (sequential sub-task queue)
 * - Local action macro cache (sub-1s repeat selector taps)
 * - Bilingual app playbooks, YouTube ad guard, risky-popup safety stops, destructive confirm guard
 * - Diagnostic step log (last 20 steps)
 */
object ActionIdempotencyGuard {
    const val DEFAULT_TTL_MS = 15_000L
    private val seenStepIds = ConcurrentHashMap<String, Long>()
    private val seenFingerprints = ConcurrentHashMap<String, Long>()

    val globalTaskMutex = Mutex()
    val isGlobalTaskActive = AtomicBoolean(false)

    private val FINGERPRINT_SKIP_ACTIONS = setOf(
        "scroll", "wait_ms", "inspect_screen", "go_back", "tap_ref", "double_tap", "long_press", "swipe"
    )

    fun computeFingerprint(action: String, params: String): String {
        val payload = "${action.trim().lowercase(Locale.US)}|${params.trim().lowercase(Locale.US)}"
        val digest = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }

    fun checkAndMark(
        action: String,
        params: String,
        stepId: String = "",
        nowMs: Long = System.currentTimeMillis(),
        ttlMs: Long = DEFAULT_TTL_MS
    ): Boolean {
        seenStepIds.entries.removeIf { (_, ts) -> (nowMs - ts) >= ttlMs }
        seenFingerprints.entries.removeIf { (_, ts) -> (nowMs - ts) >= ttlMs }

        val cleanStepId = stepId.trim()
        if (cleanStepId.isNotBlank()) {
            val prev = seenStepIds.putIfAbsent(cleanStepId, nowMs)
            if (prev != null && (nowMs - prev) < ttlMs) return false
            seenStepIds[cleanStepId] = nowMs
        }
        val norm = action.trim().lowercase(Locale.US)
        if (norm in FINGERPRINT_SKIP_ACTIONS && cleanStepId.isBlank()) return true
        val fp = computeFingerprint(norm, params)
        val prevFp = seenFingerprints.putIfAbsent(fp, nowMs)
        if (prevFp != null && (nowMs - prevFp) < ttlMs) return false
        seenFingerprints[fp] = nowMs
        return true
    }
}

data class IndexedScreenNode(
    val ref: Int,
    val text: String,
    val desc: String,
    val id: String,
    val className: String,
    val clickable: Boolean,
    val editable: Boolean,
    val scrollable: Boolean,
    val bounds: List<Int>
) {
    val label: String get() = text.ifBlank { desc }.trim()
    val centerX: Float get() = ((bounds.getOrElse(0) { 0 } + bounds.getOrElse(2) { 0 }) * 0.5f)
    val centerY: Float get() = ((bounds.getOrElse(1) { 0 } + bounds.getOrElse(3) { 0 }) * 0.5f)

    fun toJson(): JSONObject = JSONObject().apply {
        put("ref", ref)
        if (text.isNotBlank()) put("text", text.take(80))
        if (desc.isNotBlank()) put("desc", desc.take(80))
        if (id.isNotBlank()) put("id", id)
        put("clickable", clickable)
        put("editable", editable)
        put("scrollable", scrollable)
        put("bounds", JSONArray(bounds))
    }

    fun toCompactLine(): String {
        val flags = buildList {
            if (clickable) add("click")
            if (editable) add("input")
            if (scrollable) add("scroll")
        }.joinToString(",")
        val shortId = id.substringAfterLast('/').take(24)
        val display = label.replace('\n', ' ').take(44)
        return buildString {
            append("[$ref]")
            if (display.isNotBlank()) append(" \"$display\"")
            if (shortId.isNotBlank()) append(" #$shortId")
            if (flags.isNotBlank()) append(" ($flags)")
        }
    }
}

data class IndexedScreenSnapshot(
    val packageName: String,
    val nodes: List<IndexedScreenNode>,
    val stateHash: String,
    val screenVersion: Long
) {
    fun toPromptSummary(maxNodes: Int = 45): String =
        if (nodes.isEmpty()) "No visible interactive elements."
        else nodes.take(maxNodes).joinToString("\n") { it.toCompactLine() }

    fun toNodesJsonArray(maxNodes: Int = 60): JSONArray {
        val arr = JSONArray()
        nodes.take(maxNodes).forEach { arr.put(it.toJson()) }
        return arr
    }
}

enum class StepOutcomeStatus {
    OK_CHANGED,
    FAILED_NO_CHANGE,
    SKIPPED
}

fun formatStepHistoryLine(
    step: Int,
    action: String,
    ref: Int? = null,
    target: String = "",
    status: StepOutcomeStatus
): String {
    val refPart = if (ref != null) " ref=#$ref" else ""
    val cleanTarget = target.trim().replace("\"", "'").take(40)
    val targetPart = if (cleanTarget.isNotBlank()) " (target=\"$cleanTarget\")" else ""
    return "Step $step [$action]$refPart$targetPart -> ${status.name}"
}

class LoopBreaker {
    private val failedCountForRef = mutableMapOf<Int, Int>()
    private var consecutiveGoBackCount = 0
    private var consecutiveNoChangeCount = 0
    private val coordFallbackTriedRefs = mutableSetOf<Int>()

    fun recordStepResult(action: String, ref: Int?, changed: Boolean) {
        val act = action.trim().lowercase(Locale.US)
        consecutiveGoBackCount = if (act == "go_back") consecutiveGoBackCount + 1 else 0
        if (!changed && act != "wait_ms") {
            consecutiveNoChangeCount++
            if (ref != null) failedCountForRef[ref] = (failedCountForRef[ref] ?: 0) + 1
        } else if (changed) {
            consecutiveNoChangeCount = 0
            if (ref != null) failedCountForRef.remove(ref)
        }
    }

    fun shouldTryCoordFallbackOnce(ref: Int): Boolean =
        (failedCountForRef[ref] ?: 0) >= 2 && coordFallbackTriedRefs.add(ref)

    fun shouldAbortForRefLoop(ref: Int): Boolean {
        val count = failedCountForRef[ref] ?: 0
        return count >= 3 || (count >= 2 && ref in coordFallbackTriedRefs)
    }

    fun shouldAbortForBackLoop(): Boolean = consecutiveGoBackCount >= 3
    fun shouldAbortForStall(): Boolean = consecutiveNoChangeCount >= 4
}

data class DeviceSubTask(
    val id: String,
    val goal: String,
    val appHint: String,
    val maxSteps: Int = 12
)

object MultiAppTaskSplitter {
    private val APP_PATTERNS = listOf(
        "Instagram" to Regex("""\b(instagram|insta|ig|reels?)\b""", RegexOption.IGNORE_CASE),
        "WhatsApp" to Regex("""\b(whatsapp|wa)\b""", RegexOption.IGNORE_CASE),
        "YouTube" to Regex("""\b(youtube|yt|shorts?)\b""", RegexOption.IGNORE_CASE),
        "Telegram" to Regex("""\b(telegram|tg)\b""", RegexOption.IGNORE_CASE),
        "Chrome" to Regex("""\b(chrome|browser|google)\b""", RegexOption.IGNORE_CASE),
        "Spotify" to Regex("""\b(spotify)\b""", RegexOption.IGNORE_CASE),
        "Amazon" to Regex("""\b(amazon)\b""", RegexOption.IGNORE_CASE),
        "Flipkart" to Regex("""\b(flipkart)\b""", RegexOption.IGNORE_CASE),
        "Zomato" to Regex("""\b(zomato)\b""", RegexOption.IGNORE_CASE),
        "Swiggy" to Regex("""\b(swiggy)\b""", RegexOption.IGNORE_CASE),
        "Gmail" to Regex("""\b(gmail|mail|email)\b""", RegexOption.IGNORE_CASE),
        "Settings" to Regex("""\b(settings)\b""", RegexOption.IGNORE_CASE),
        "Maps" to Regex("""\b(google\s+maps|maps)\b""", RegexOption.IGNORE_CASE)
    )

    private val SPLIT_REGEX = Regex(
        """\s+(?:then|after\s+that|and\s+then|uske\s+baad|uske\s+bad|aur\s+phir|aur\s+fir|phir|fir|और\s+फिर|फिर|उसके\s+बाद)\s+|\s*;\s*""",
        RegexOption.IGNORE_CASE
    )

    fun detectAppHint(text: String): String =
        APP_PATTERNS.firstOrNull { (_, rx) -> rx.containsMatchIn(text) }?.first.orEmpty()

    /**
     * Splits compound cross-app goals like:
     * "Instagram pe Shah Rukh Khan khol phir YouTube par lofi song chalao"
     * into independent sequential sub-tasks with fresh history & step counters.
     */
    fun splitIntoIndependentSubTasks(
        rawGoal: String,
        explicitAppHint: String = "",
        maxStepsPerSubTask: Int = 12
    ): List<DeviceSubTask> {
        val clean = rawGoal.trim()
        if (clean.isBlank()) return emptyList()
        val rawParts = clean.split(SPLIT_REGEX)
            .map { it.trim().trimEnd('.', ',').trim() }
            .filter { it.isNotBlank() }

        if (rawParts.size <= 1) {
            return listOf(
                DeviceSubTask("sub_1", clean, explicitAppHint.ifBlank { detectAppHint(clean) }, maxStepsPerSubTask)
            )
        }
        val detectedApps = rawParts.map { detectAppHint(it) }
        val distinctApps = detectedApps.filter { it.isNotBlank() }.toSet()
        if (distinctApps.size < 2 && rawParts.size < 2) {
            return listOf(
                DeviceSubTask("sub_1", clean, explicitAppHint.ifBlank { detectedApps.firstOrNull().orEmpty() }, maxStepsPerSubTask)
            )
        }
        // Only split when at least 2 distinct apps OR clear multi-step clauses exist
        if (distinctApps.size < 2) {
            return listOf(
                DeviceSubTask("sub_1", clean, explicitAppHint.ifBlank { detectedApps.firstOrNull { it.isNotBlank() }.orEmpty() }, maxStepsPerSubTask)
            )
        }
        return rawParts.mapIndexed { idx, part ->
            DeviceSubTask(
                id = "sub_${idx + 1}",
                goal = part,
                appHint = detectedApps[idx].ifBlank { if (idx == 0) explicitAppHint else "" },
                maxSteps = maxStepsPerSubTask
            )
        }
    }
}

data class ActionMacroEntry(
    val packageName: String,
    val flowType: String,
    val viewId: String,
    val contentDesc: String,
    val region: String,
    val updatedAtMs: Long = System.currentTimeMillis()
)

object ActionMacroCache {
    private const val PREFS_NAME = "kairo_action_macro_cache"
    private const val KEY_ENTRIES = "macro_entries_json"
    private const val MAX_ENTRIES = 60

    fun computeRegion(bounds: List<Int>, screenW: Int, screenH: Int): String {
        val sw = screenW.coerceAtLeast(1)
        val sh = screenH.coerceAtLeast(1)
        val cx = (bounds.getOrElse(0) { 0 } + bounds.getOrElse(2) { 0 }) * 0.5f / sw
        val cy = (bounds.getOrElse(1) { 0 } + bounds.getOrElse(3) { 0 }) * 0.5f / sh
        return when {
            cy >= 0.82f -> "bottom_nav"
            cy <= 0.16f && cx >= 0.65f -> "top_right"
            cy <= 0.16f && cx <= 0.35f -> "top_left"
            cy <= 0.16f -> "top_bar"
            else -> "center"
        }
    }

    private fun key(pkg: String, flow: String) =
        "${pkg.trim().lowercase(Locale.US)}::${flow.trim().lowercase(Locale.US)}"

    fun saveEntry(context: Context, entry: ActionMacroEntry) {
        if (entry.packageName.isBlank() || entry.flowType.isBlank()) return
        if (entry.viewId.isBlank() && entry.contentDesc.isBlank()) return
        runCatching {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val all = loadAll(prefs)
            all[key(entry.packageName, entry.flowType)] = entry.copy(updatedAtMs = System.currentTimeMillis())
            val arr = JSONArray()
            all.entries.sortedByDescending { it.value.updatedAtMs }.take(MAX_ENTRIES).forEach { (_, it) ->
                arr.put(
                    JSONObject()
                        .put("pkg", it.packageName)
                        .put("flow", it.flowType)
                        .put("viewId", it.viewId)
                        .put("desc", it.contentDesc)
                        .put("region", it.region)
                        .put("ts", it.updatedAtMs)
                )
            }
            prefs.edit().putString(KEY_ENTRIES, arr.toString()).apply()
        }
    }

    fun getEntry(context: Context, packageName: String, flowType: String): ActionMacroEntry? =
        runCatching {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            loadAll(prefs)[key(packageName, flowType)]
        }.getOrNull()

    fun findMatchingNode(
        nodes: List<IndexedScreenNode>,
        entry: ActionMacroEntry,
        screenW: Int,
        screenH: Int
    ): IndexedScreenNode? = nodes.firstOrNull { n ->
        val idMatch = entry.viewId.isNotBlank() && n.id.equals(entry.viewId, ignoreCase = true)
        val descMatch = entry.contentDesc.isNotBlank() && n.desc.equals(entry.contentDesc, ignoreCase = true)
        val regionMatch = entry.region.isBlank() || computeRegion(n.bounds, screenW, screenH) == entry.region
        (idMatch || descMatch) && regionMatch && (n.clickable || n.editable)
    }

    private fun loadAll(prefs: android.content.SharedPreferences): MutableMap<String, ActionMacroEntry> {
        val raw = prefs.getString(KEY_ENTRIES, null).orEmpty()
        val map = LinkedHashMap<String, ActionMacroEntry>()
        if (raw.isBlank()) return map
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val pkg = o.optString("pkg")
                val flow = o.optString("flow")
                if (pkg.isNotBlank() && flow.isNotBlank()) {
                    map[key(pkg, flow)] = ActionMacroEntry(
                        pkg, flow, o.optString("viewId"), o.optString("desc"), o.optString("region"), o.optLong("ts")
                    )
                }
            }
        }
        return map
    }
}

enum class YouTubeAdState {
    NONE,
    SKIPPABLE_AD,
    NON_SKIPPABLE_AD
}

object AppPlaybookGuard {
    private val DESTRUCTIVE_PATTERNS = listOf(
        "delete for everyone", "delete chat", "clear chat", "exit group", "delete status",
        "empty bin", "empty spam", "discard draft", "report spam", "block sender",
        "unsend", "delete post", "delete reel", "delete story", "delete account",
        "deactivate account", "log out", "logout", "unsubscribe",
        "clear watch history", "delete all downloads", "remove member", "factory reset", "uninstall"
    )

    fun requiresDoubleConfirmation(goal: String): Boolean {
        val lower = goal.lowercase(Locale.US)
        val confirmed = lower.contains("confirmed") || lower.contains("confirm kar") ||
            lower.contains("haan delete") || lower.contains("pakka")
        return !confirmed && DESTRUCTIVE_PATTERNS.any { lower.contains(it) }
    }

    fun detectYouTubePlayerAdState(
        nodes: List<IndexedScreenNode>,
        screenW: Int,
        screenH: Int
    ): YouTubeAdState {
        val isLandscape = screenW > screenH
        val playerMaxY = if (isLandscape) screenH else (screenH * 0.45f).toInt()
        val playerBlob = nodes.filter { n ->
            val yTop = n.bounds.getOrElse(1) { 0 }
            val yBottom = n.bounds.getOrElse(3) { 0 }
            yTop < playerMaxY && yBottom <= playerMaxY + 120
        }.joinToString(" ") { "${it.text} ${it.desc}" }.lowercase(Locale.US)

        val hasSkip = Regex("""\b(skip\s+ads?|skip)\b""").containsMatchIn(playerBlob) || playerBlob.contains("छोड़ें")
        val hasCountdown = playerBlob.contains("ad 1 of") || playerBlob.contains("ad 2 of") ||
            playerBlob.contains("video will play after") ||
            (playerBlob.contains("visit advertiser") && playerBlob.contains("sponsored"))
        if (!hasCountdown && !(hasSkip && (playerBlob.contains("sponsored") || playerBlob.contains("my ad centre")))) {
            return YouTubeAdState.NONE
        }
        return if (hasSkip) YouTubeAdState.SKIPPABLE_AD else YouTubeAdState.NON_SKIPPABLE_AD
    }

    fun detectRiskyPopup(packageName: String, visibleBlob: String): String? {
        val pkg = packageName.lowercase(Locale.US)
        val lower = visibleBlob.lowercase(Locale.US)
        return when {
            pkg.contains("instagram") -> when {
                lower.contains("try again later") || lower.contains("we restrict certain activity") ->
                    "Instagram ne temporary action block lagaya hai ('Try again later') — koi blind tap nahi kiya."
                lower.contains("captcha") || lower.contains("confirm you're human") ||
                    lower.contains("two-factor") || lower.contains("security code") ->
                    "Instagram Captcha/2FA popup khula hai — isko khud complete karein."
                else -> null
            }
            pkg.contains("whatsapp") -> when {
                lower.contains("update whatsapp") || lower.contains("back up your messages") ||
                    lower.contains("storage full") ->
                    "WhatsApp pe Update/Backup/Storage popup aaya hai — bina pooche OK nahi dabaya."
                else -> null
            }
            pkg.contains("gm") || pkg.contains("gmail") -> when {
                (lower.contains("urgent") || lower.contains("account suspended")) &&
                    (lower.contains("otp") || lower.contains("verify your bank") || lower.contains("reset password immediately")) ->
                    "Suspicious OTP/Bank warning email dikha — koi link click nahi kiya!"
                else -> null
            }
            else -> null
        }
    }

    fun compactPlaybookHint(packageName: String): String {
        val pkg = packageName.lowercase(Locale.US)
        return when {
            pkg.contains("youtube") -> "Playbook(YouTube): Prefer node refs. Never tap outside Skip during countdown ads."
            pkg.contains("whatsapp") -> "Playbook(WhatsApp): Tap contact text area (~62% width, never DP avatar). Bilingual labels: खोजें/चैट/भेजें."
            pkg.contains("instagram") -> "Playbook(Instagram): Stop on Captcha/2FA/block. Use Search/Explore tab to search profiles."
            pkg.contains("gm") -> "Playbook(Gmail): Never tap suspicious OTP/bank links."
            else -> ""
        }
    }
}

data class DiagnosticStepLog(
    val step: Int,
    val action: String,
    val ref: Int?,
    val elapsedMs: Long,
    val screenChanged: Boolean,
    val source: String,
    val note: String = "",
    val timestampMs: Long = System.currentTimeMillis()
)

object KairoDiagnosticLog {
    private const val MAX_ENTRIES = 20
    private val _entries = MutableStateFlow<List<DiagnosticStepLog>>(emptyList())
    val entries: StateFlow<List<DiagnosticStepLog>> = _entries.asStateFlow()

    fun record(entry: DiagnosticStepLog) {
        _entries.value = (_entries.value + entry).takeLast(MAX_ENTRIES)
    }

    fun clear() {
        _entries.value = emptyList()
    }
}
