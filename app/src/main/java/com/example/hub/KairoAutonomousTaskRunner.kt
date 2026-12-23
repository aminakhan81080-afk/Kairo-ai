package com.example.hub

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.example.device.KairoAccessibilityService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

private const val TAG = "KairoAutoTaskRunner"

/**
 * Multi-Step Autonomous Phone Task & Multi-Tasking Engine for Kairo.
 * Ported cleanly from Vexor's AutonomousTaskRunner architecture:
 * - Splits compound multi-app commands ("Instagram pe SRK khol phir YouTube par song chalao") into
 *   sequential sub-tasks with fresh history & step counters per app
 * - Fast deterministic step-0 shortcuts (Instagram profiles, cross-app search deep links, WhatsApp, Call, SMS)
 * - Live Accessibility tree loop (up to 12 steps/sub-task) with popup auto-dismiss, YouTube ad guard,
 *   risky-popup safety stops, ActionMacroCache sub-1s repeat taps, and LoopBreaker
 * - Plans next step via Universal AI Bridge (`POST /api/v1/device-plan`) when active, OR seamlessly
 *   via Kairo's built-in Firebase AI Logic JSON planner (zero API key needed!)
 */
object KairoAutonomousTaskRunner {

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _statusText = MutableStateFlow("")
    val statusText: StateFlow<String> = _statusText.asStateFlow()

    private val cancelRequested = AtomicBoolean(false)
    private val taskGeneration = AtomicLong(0L)

    @Volatile
    private var activeJob: Job? = null

    fun cancelActiveTask() {
        taskGeneration.incrementAndGet()
        cancelRequested.set(true)
        activeJob?.cancel()
        activeJob = null
        _isRunning.value = false
        _statusText.value = ""
    }

    suspend fun runTask(
        context: Context,
        goal: String,
        apiStore: CustomApiStore?,
        localFastExec: (String) -> FastPathOutcome,
        aiJsonPlanner: suspend (systemPrompt: String, userPrompt: String) -> String,
        maxStepsPerSubTask: Int = 10
    ): String? = withContext(Dispatchers.Default) {
        val cleanGoal = goal.trim()
        if (cleanGoal.isBlank()) return@withContext null

        if (AppPlaybookGuard.requiresDoubleConfirmation(cleanGoal)) {
            return@withContext "Safety Confirm Required: '$cleanGoal' destructive/sensitive action hai. Pakka karna ho to 'confirm' bol kar dobara boliye."
        }

        // Preempt any previous running autonomous task cleanly
        activeJob?.takeIf { it.isActive }?.let {
            cancelRequested.set(true)
            it.cancel()
        }
        val myGen = taskGeneration.incrementAndGet()
        cancelRequested.set(false)
        _isRunning.value = true
        _statusText.value = "Planning: ${cleanGoal.take(40)}"

        val subTasks = MultiAppTaskSplitter.splitIntoIndependentSubTasks(
            rawGoal = cleanGoal,
            maxStepsPerSubTask = maxStepsPerSubTask.coerceIn(1, 12)
        )

        coroutineScope {
            activeJob = coroutineContext[Job]
            try {
                ActionIdempotencyGuard.isGlobalTaskActive.set(true)
                if (subTasks.size <= 1) {
                    val sub = subTasks.firstOrNull() ?: DeviceSubTask("sub_1", cleanGoal, "")
                    return@coroutineScope runSingleSubTask(
                        context = context,
                        sub = sub,
                        apiStore = apiStore,
                        localFastExec = localFastExec,
                        aiJsonPlanner = aiJsonPlanner
                    )
                }

                // Sequential Multi-App Queue
                val results = mutableListOf<String>()
                for ((idx, sub) in subTasks.withIndex()) {
                    if (cancelRequested.get()) {
                        results.add("Stopped after $idx/${subTasks.size} tasks.")
                        break
                    }
                    _statusText.value = "Task ${idx + 1}/${subTasks.size}: ${sub.appHint.ifBlank { sub.goal.take(24) }}"
                    val res = runSingleSubTask(
                        context = context,
                        sub = sub,
                        apiStore = apiStore,
                        localFastExec = localFastExec,
                        aiJsonPlanner = aiJsonPlanner
                    )
                    results.add("${sub.appHint.ifBlank { "Task ${idx + 1}" }} → ${res ?: "No action matched"}")
                    if (idx < subTasks.lastIndex) delay(450L)
                }
                "Multi-Task (${subTasks.size}): ${results.joinToString(" | ")}"
            } catch (_: CancellationException) {
                "Task Cancelled: Active automation rok diya."
            } finally {
                ActionIdempotencyGuard.isGlobalTaskActive.set(false)
                if (taskGeneration.get() == myGen) {
                    activeJob = null
                    _isRunning.value = false
                    _statusText.value = ""
                }
            }
        }
    }

    private suspend fun runSingleSubTask(
        context: Context,
        sub: DeviceSubTask,
        apiStore: CustomApiStore?,
        localFastExec: (String) -> FastPathOutcome,
        aiJsonPlanner: suspend (systemPrompt: String, userPrompt: String) -> String
    ): String? {
        val goal = sub.goal.trim()
        val lower = goal.lowercase(Locale.ROOT)

        // Step 0A: Instant deterministic fast-path (WhatsApp, Call, SMS, IG Profile, Cross-app search, torch, math, etc.)
        val fast = localFastExec(goal)
        if (fast.matched || fast.title != "No local match") {
            return "${fast.title}: ${fast.detail}"
        }

        // Step 0B: If app hint exists & not currently open, try launching the app immediately before step loop
        val hintedPkg = resolvePackageForHint(context, sub.appHint)
        val a11yReady = KairoAccessibilityService.isConnected()

        // If Accessibility is OFF, fall back cleanly to KairoUniversalTaskEngine single-shot launch/deep-link
        if (!a11yReady) {
            val plannerPrompt = KairoUniversalTaskEngine.buildPlannerPrompt(context)
            val rawPlan = runCatching { aiJsonPlanner(plannerPrompt, goal) }.getOrDefault("")
            val executed = KairoUniversalTaskEngine.executeRawPlanJson(
                context = context,
                rawResponse = rawPlan,
                onTorchRequest = { _ -> "Use device controls" },
                onExpenseParsed = { }
            )
            return executed ?: if (hintedPkg != null) {
                val ok = launchPackageClean(context, hintedPkg)
                if (ok) "Opened ${sub.appHint}. Turn ON 'Kairo Assistant Helper' in Hub → Control for multi-step inside-app tapping & typing."
                else null
            } else {
                null
            }
        }

        // Step 0C: Open target app first when requested ("Instagram open karke ...") so Step 1 inspects the right app!
        if (hintedPkg != null && !KairoAccessibilityService.activePackage.value.contains(hintedPkg, ignoreCase = true)) {
            if (launchPackageClean(context, hintedPkg)) {
                _statusText.value = "Opening ${sub.appHint}..."
                KairoAccessibilityService.awaitSettledScreen("", System.currentTimeMillis(), maxTimeoutMs = 2000L)
            }
        }

        val history = mutableListOf<String>()
        val loopBreaker = LoopBreaker()
        var popupDismissed = false
        var adWaits = 0
        var usedSearchMacro = false
        val activeProvider = apiStore?.activeProvider()
        val isNavOrCloseGoal = Regex("""\b(close|back|home|exit|band|exit)\b""").containsMatchIn(lower)

        for (step in 1..sub.maxSteps) {
            if (cancelRequested.get()) return "Task cancelled."
            val stepStart = System.currentTimeMillis()
            _statusText.value = "${sub.appHint.ifBlank { "Task" }} • Step $step/${sub.maxSteps}"

            // Guard 1: Auto-dismiss nuisance popups once per transition
            if (!popupDismissed) {
                val dismissed = KairoAccessibilityService.dismissCommonPopup()
                if (dismissed != null) {
                    popupDismissed = true
                    KairoAccessibilityService.awaitSettledScreen("", stepStart, maxTimeoutMs = 1200L)
                    history.add(formatStepHistoryLine(step, "popup_dismiss", target = dismissed, status = StepOutcomeStatus.OK_CHANGED))
                    continue
                }
            }

            val snap = KairoAccessibilityService.captureIndexedScreen(maxDepth = 20, maxNodes = 60)
            val (screenW, screenH) = KairoAccessibilityService.getScreenSize()
            val visibleBlob = snap.nodes.joinToString(" ") { "${it.text} ${it.desc}" }

            // Guard 2: YouTube player-only ad skip / bounded wait
            if (!isNavOrCloseGoal && snap.packageName.contains("youtube", ignoreCase = true)) {
                when (AppPlaybookGuard.detectYouTubePlayerAdState(snap.nodes, screenW, screenH)) {
                    YouTubeAdState.SKIPPABLE_AD -> {
                        adWaits = 0
                        val skipped = KairoAccessibilityService.skipYouTubeAdIfActive()
                        if (skipped) KairoAccessibilityService.awaitSettledScreen(snap.stateHash, stepStart, 1200L)
                        history.add(formatStepHistoryLine(step, "youtube_skip_ad", target = "Skip", status = if (skipped) StepOutcomeStatus.OK_CHANGED else StepOutcomeStatus.FAILED_NO_CHANGE))
                        continue
                    }
                    YouTubeAdState.NON_SKIPPABLE_AD -> if (adWaits < 3) {
                        adWaits++
                        delay(1200L)
                        history.add(formatStepHistoryLine(step, "youtube_ad_wait", target = "$adWaits/3", status = StepOutcomeStatus.SKIPPED))
                        continue
                    }
                    YouTubeAdState.NONE -> adWaits = 0
                }
            }

            // Guard 3: Risky popup safety stop
            AppPlaybookGuard.detectRiskyPopup(snap.packageName, visibleBlob)?.let { return it }

            // Guard 4: Sub-1s ActionMacroCache hit for search icon
            if (!usedSearchMacro && step == 1 && (lower.contains("search") || lower.contains("dhund") || lower.contains("find"))) {
                val macro = ActionMacroCache.getEntry(context, snap.packageName, "search_icon")
                val cachedNode = macro?.let { ActionMacroCache.findMatchingNode(snap.nodes, it, screenW, screenH) }
                if (cachedNode != null) {
                    usedSearchMacro = true
                    val ok = KairoAccessibilityService.tapByRef(cachedNode.ref)
                    val after = KairoAccessibilityService.awaitSettledScreen(snap.stateHash, stepStart, 1200L)
                    val changed = ok && after.stateHash != snap.stateHash
                    history.add(formatStepHistoryLine(step, "macro_search_tap", cachedNode.ref, cachedNode.label, if (changed) StepOutcomeStatus.OK_CHANGED else StepOutcomeStatus.FAILED_NO_CHANGE))
                    if (changed) {
                        popupDismissed = false
                        continue
                    }
                }
            }

            // Ask planner for next SINGLE atomic step (Universal AI Bridge device-plan first, then Firebase AI Logic)
            val playbook = AppPlaybookGuard.compactPlaybookHint(snap.packageName)
            val goalWithHint = if (playbook.isNotBlank()) "$goal\n$playbook" else goal
            val rawDecision = (if (activeProvider != null && activeProvider.isUniversalBridge && activeProvider.apiKey.isNotBlank()) {
                CustomApiClient.planDeviceStep(
                    config = activeProvider,
                    goal = goalWithHint,
                    foregroundPackage = snap.packageName,
                    screenNodesJson = snap.toNodesJsonArray(55),
                    history = history,
                    screenWidthPx = screenW,
                    screenHeightPx = screenH
                )
            } else null) ?: runCatching {
                aiJsonPlanner(STEP_PLANNER_SYSTEM_PROMPT, buildStepUserPrompt(goalWithHint, snap, history))
            }.getOrNull()

            val decision = parseStepDecision(rawDecision.orEmpty())
            if (decision == null) {
                Log.w(TAG, "Unparseable planner step $step: ${rawDecision?.take(140)}")
                return "Planner could not read the next step on ${snap.packageName.substringAfterLast('.')}."
            }

            val act = decision.action.lowercase(Locale.US).trim()
            if (act == "done") {
                return decision.reason.ifBlank { "Task completed: $goal" }
            }
            if (act == "failed" || act == "none") {
                return decision.reason.ifBlank { "Could not complete '$goal' on current screen." }
            }

            if (decision.ref != null && loopBreaker.shouldAbortForRefLoop(decision.ref)) {
                return "Stopped to avoid repeating the same tap (#${decision.ref}) with no screen change."
            }
            if (act == "go_back" && loopBreaker.shouldAbortForBackLoop()) {
                return "Stopped to avoid going back repeatedly."
            }

            val targetNode = decision.ref?.let { r -> snap.nodes.firstOrNull { it.ref == r } }
            val useCoordFallback = decision.ref != null && loopBreaker.shouldTryCoordFallbackOnce(decision.ref)

            val execOk = if (useCoordFallback && targetNode != null) {
                KairoAccessibilityService.tapCoordinates(targetNode.centerX, targetNode.centerY)
            } else {
                executeStepAction(context, decision, snap, screenW, screenH)
            }

            val afterSnap = if (act != "wait_ms") {
                val maxWait = if (act in setOf("open_app", "type_ref", "type_text", "open_url")) 2000L else 1200L
                KairoAccessibilityService.awaitSettledScreen(snap.stateHash, stepStart, maxTimeoutMs = maxWait)
            } else {
                delay(decision.ms.coerceIn(300L, 2000L))
                snap
            }

            val changed = act == "wait_ms" || (execOk && afterSnap.stateHash != snap.stateHash)
            val status = if (execOk && changed) StepOutcomeStatus.OK_CHANGED else StepOutcomeStatus.FAILED_NO_CHANGE
            if (changed) {
                popupDismissed = false
                if (targetNode != null && act == "tap_ref" && targetNode.desc.contains("search", ignoreCase = true)) {
                    ActionMacroCache.saveEntry(
                        context,
                        ActionMacroEntry(
                            packageName = snap.packageName,
                            flowType = "search_icon",
                            viewId = targetNode.id,
                            contentDesc = targetNode.desc,
                            region = ActionMacroCache.computeRegion(targetNode.bounds, screenW, screenH)
                        )
                    )
                }
            }

            loopBreaker.recordStepResult(act, decision.ref, changed)
            val elapsed = System.currentTimeMillis() - stepStart
            history.add(formatStepHistoryLine(step, act, decision.ref, decision.text.ifBlank { decision.target }, status))
            KairoDiagnosticLog.record(
                DiagnosticStepLog(step, act, decision.ref, elapsed, changed, if (rawDecision != null) "AI" else "LOCAL", status.name)
            )
            if (loopBreaker.shouldAbortForStall()) {
                return "Stopped after 4 steps with no screen change. Last: ${history.lastOrNull().orEmpty()}"
            }
        }
        return "Reached step limit (${sub.maxSteps}) for '${sub.appHint.ifBlank { goal.take(24) }}'. Last: ${history.lastOrNull().orEmpty()}"
    }

    private suspend fun executeStepAction(
        context: Context,
        d: StepDecision,
        snap: IndexedScreenSnapshot,
        screenW: Int,
        screenH: Int
    ): Boolean = when (d.action.lowercase(Locale.US).trim()) {
        "tap_ref" -> d.ref?.let { KairoAccessibilityService.tapByRef(it) } ?: false
        "type_ref" -> {
            val txt = d.text.ifBlank { d.target }
            if (txt.isBlank()) false
            else if (d.ref != null) KairoAccessibilityService.typeByRef(d.ref, txt, d.submit)
            else KairoAccessibilityService.typeIntoEditable(txt, d.submit)
        }
        "type_text" -> KairoAccessibilityService.typeIntoEditable(d.text.ifBlank { d.target }, d.submit)
        "tap_text" -> KairoAccessibilityService.findAndClickText(d.text.ifBlank { d.target })
        "double_tap" -> {
            val node = d.ref?.let { r -> snap.nodes.firstOrNull { it.ref == r } }
            KairoAccessibilityService.doubleTapCoordinates(
                node?.centerX ?: (screenW * 0.5f),
                node?.centerY ?: (screenH * 0.45f)
            )
        }
        "long_press" -> {
            val node = d.ref?.let { r -> snap.nodes.firstOrNull { it.ref == r } } ?: return false
            KairoAccessibilityService.longPressCoordinates(node.centerX, node.centerY, d.ms.coerceIn(450L, 2000L))
        }
        "scroll" -> {
            val forward = d.direction.lowercase(Locale.US) != "up"
            KairoAccessibilityService.scrollScreen(forward) || KairoAccessibilityService.swipeHumanized(
                screenW * 0.5f,
                if (forward) screenH * 0.72f else screenH * 0.30f,
                screenW * 0.5f,
                if (forward) screenH * 0.28f else screenH * 0.72f
            )
        }
        "swipe" -> {
            val dir = d.direction.lowercase(Locale.US)
            when (dir) {
                "left" -> KairoAccessibilityService.swipeHumanized(screenW * 0.8f, screenH * 0.5f, screenW * 0.2f, screenH * 0.5f)
                "right" -> KairoAccessibilityService.swipeHumanized(screenW * 0.2f, screenH * 0.5f, screenW * 0.8f, screenH * 0.5f)
                "up" -> KairoAccessibilityService.swipeHumanized(screenW * 0.5f, screenH * 0.72f, screenW * 0.5f, screenH * 0.28f)
                else -> KairoAccessibilityService.swipeHumanized(screenW * 0.5f, screenH * 0.28f, screenW * 0.5f, screenH * 0.72f)
            }
        }
        "press_enter" -> KairoAccessibilityService.pressEnterOrSubmit()
        "go_back" -> KairoAccessibilityService.performBack()
        "go_home" -> KairoAccessibilityService.performHome()
        "recents" -> KairoAccessibilityService.performSafeAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
        "open_app" -> {
            val pkg = resolvePackageForHint(context, d.target.ifBlank { d.text })
            if (pkg != null) launchPackageClean(context, pkg) else false
        }
        "open_url" -> {
            val url = d.url.ifBlank { d.text }
            if (url.startsWith("https://") || url.startsWith("instagram://") || url.startsWith("spotify:")) {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    true
                }.getOrDefault(false)
            } else false
        }
        "wait_ms" -> true
        else -> false
    }

    private fun resolvePackageForHint(context: Context, appHint: String): String? {
        val h = appHint.trim().lowercase(Locale.ROOT)
        if (h.isBlank()) return null
        val known = mapOf(
            "instagram" to "com.instagram.android",
            "whatsapp" to "com.whatsapp",
            "youtube" to "com.google.android.youtube",
            "spotify" to "com.spotify.music",
            "telegram" to "org.telegram.messenger",
            "chrome" to "com.android.chrome",
            "amazon" to "in.amazon.mShop.android.shopping",
            "flipkart" to "com.flipkart.android",
            "zomato" to "com.application.zomato",
            "swiggy" to "in.swiggy.android",
            "gmail" to "com.google.android.gm",
            "maps" to "com.google.android.apps.maps",
            "settings" to "com.android.settings"
        )
        known[h]?.let { return it }
        return runCatching {
            val pm = context.packageManager
            val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(mainIntent, 0)
                .firstOrNull { ri ->
                    ri.loadLabel(pm).toString().lowercase(Locale.ROOT).contains(h)
                }?.activityInfo?.packageName
        }.getOrNull()
    }

    private fun launchPackageClean(context: Context, pkg: String): Boolean = runCatching {
        val intent = context.packageManager.getLaunchIntentForPackage(pkg) ?: return@runCatching false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        context.startActivity(intent)
        true
    }.getOrDefault(false)

    private data class StepDecision(
        val action: String,
        val ref: Int? = null,
        val text: String = "",
        val target: String = "",
        val url: String = "",
        val direction: String = "down",
        val submit: Boolean = true,
        val ms: Long = 700L,
        val reason: String = ""
    )

    private fun parseStepDecision(raw: String): StepDecision? {
        val cleaned = raw.trim()
            .removePrefix("```json").removePrefix("```")
            .removeSuffix("```").trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return runCatching {
            val o = JSONObject(cleaned.substring(start, end + 1))
            val action = o.optString("action").ifBlank { return@runCatching null }
            val refVal = if (o.has("ref") && !o.isNull("ref")) o.optInt("ref").takeIf { it > 0 } else null
            StepDecision(
                action = action,
                ref = refVal,
                text = o.optString("text"),
                target = o.optString("target").ifBlank { o.optString("app") },
                url = o.optString("url"),
                direction = o.optString("direction", "down"),
                submit = o.optBoolean("submit", true),
                ms = o.optLong("ms", 700L),
                reason = o.optString("reason").ifBlank { o.optString("message") }
            )
        }.getOrNull()
    }

    private fun buildStepUserPrompt(
        goal: String,
        snap: IndexedScreenSnapshot,
        history: List<String>
    ): String = buildString {
        appendLine("GOAL: $goal")
        appendLine("ACTIVE_APP: ${snap.packageName}")
        appendLine("SCREEN_ELEMENTS:")
        appendLine(snap.toPromptSummary(48))
        if (history.isNotEmpty()) {
            appendLine("RECENT_STEPS:")
            history.takeLast(6).forEach { appendLine(it) }
        }
        appendLine("Return ONLY one JSON object for the NEXT single atomic action.")
    }

    private const val STEP_PLANNER_SYSTEM_PROMPT = """
You are Kairo's Android UI automation planner.
Look at the GOAL, ACTIVE_APP, and numbered SCREEN_ELEMENTS ([ref] "label" #id (click/input/scroll)).
Output STRICT JSON ONLY (no markdown, no explanation outside JSON) with this schema:
{"action":"tap_ref|type_ref|tap_text|type_text|double_tap|long_press|scroll|swipe|press_enter|open_app|open_url|go_back|go_home|recents|wait_ms|done|failed","ref":null,"text":"","target":"","url":"","direction":"down|up|left|right","submit":true,"ms":700,"reason":""}
Rules:
1. Prefer "tap_ref" / "type_ref" using exact numeric refs from SCREEN_ELEMENTS.
2. When goal is visibly achieved on screen, immediately output {"action":"done","reason":"Short honest Hinglish summary"}.
3. Never repeat a FAILED_NO_CHANGE step — try an alternative element, scroll, or output "failed".
4. Never tap password fields, payment confirm buttons, delete-all, or captcha bypasses.
5. Keep actions atomic (one step per turn).
"""
}
