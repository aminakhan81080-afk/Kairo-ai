package com.example.hub

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Lightweight local JSON persistence for Kairo Hub features.
 * Keeps existing deployed Firestore rules and collections 100% untouched.
 */
class HubLocalStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadExpenses(): List<ExpenseEntry> = runCatching {
        val raw = prefs.getString(KEY_EXPENSES, "[]").orEmpty()
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    ExpenseEntry(
                        id = o.optString("id", UUID.randomUUID().toString()),
                        amount = o.optDouble("amount", 0.0),
                        merchant = o.optString("merchant", "Expense"),
                        category = o.optString("category", "Other"),
                        txType = o.optString("txType", "DEBIT"),
                        source = o.optString("source", "Quick Log"),
                        note = o.optString("note", ""),
                        timestampMs = o.optLong("timestampMs", System.currentTimeMillis())
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    fun saveExpenses(items: List<ExpenseEntry>) {
        val arr = JSONArray()
        items.take(200).forEach { e ->
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("amount", e.amount)
                    put("merchant", e.merchant)
                    put("category", e.category)
                    put("txType", e.txType)
                    put("source", e.source)
                    put("note", e.note)
                    put("timestampMs", e.timestampMs)
                }
            )
        }
        prefs.edit().putString(KEY_EXPENSES, arr.toString()).apply()
    }

    fun loadBrainPlan(): BrainPlan? = runCatching {
        val raw = prefs.getString(KEY_BRAIN_PLAN, "").orEmpty()
        if (raw.isBlank()) return null
        val o = JSONObject(raw)
        val stepsArr = o.optJSONArray("steps") ?: JSONArray()
        val steps = buildList {
            for (i in 0 until stepsArr.length()) {
                val s = stepsArr.optJSONObject(i) ?: continue
                add(
                    BrainStep(
                        id = s.optString("id", UUID.randomUUID().toString()),
                        title = s.optString("title", "Step"),
                        detail = s.optString("detail", ""),
                        priority = s.optString("priority", "P1"),
                        estimate = s.optString("estimate", "20m"),
                        done = s.optBoolean("done", false)
                    )
                )
            }
        }
        BrainPlan(
            id = o.optString("id", UUID.randomUUID().toString()),
            goal = o.optString("goal", ""),
            summary = o.optString("summary", ""),
            steps = steps,
            createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis())
        )
    }.getOrNull()

    fun saveBrainPlan(plan: BrainPlan?) {
        if (plan == null) {
            prefs.edit().remove(KEY_BRAIN_PLAN).apply()
            return
        }
        val stepsArr = JSONArray()
        plan.steps.forEach { s ->
            stepsArr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("title", s.title)
                    put("detail", s.detail)
                    put("priority", s.priority)
                    put("estimate", s.estimate)
                    put("done", s.done)
                }
            )
        }
        val obj = JSONObject().apply {
            put("id", plan.id)
            put("goal", plan.goal)
            put("summary", plan.summary)
            put("steps", stepsArr)
            put("createdAtMs", plan.createdAtMs)
        }
        prefs.edit().putString(KEY_BRAIN_PLAN, obj.toString()).apply()
    }

    fun loadRoutines(): List<RoutineItem> = runCatching {
        val raw = prefs.getString(KEY_ROUTINES, null) ?: return defaultRoutines()
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    RoutineItem(
                        id = o.optString("id", UUID.randomUUID().toString()),
                        title = o.optString("title", "Routine"),
                        triggerLabel = o.optString("triggerLabel", "Manual"),
                        commandText = o.optString("commandText", ""),
                        enabled = o.optBoolean("enabled", true)
                    )
                )
            }
        }
    }.getOrElse { defaultRoutines() }

    fun saveRoutines(items: List<RoutineItem>) {
        val arr = JSONArray()
        items.take(100).forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("title", r.title)
                    put("triggerLabel", r.triggerLabel)
                    put("commandText", r.commandText)
                    put("enabled", r.enabled)
                }
            )
        }
        prefs.edit().putString(KEY_ROUTINES, arr.toString()).apply()
    }

    fun loadSnippets(): List<KnowledgeSnippet> = runCatching {
        val raw = prefs.getString(KEY_SNIPPETS, "[]").orEmpty()
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    KnowledgeSnippet(
                        id = o.optString("id", UUID.randomUUID().toString()),
                        title = o.optString("title", "Note"),
                        tag = o.optString("tag", "General"),
                        body = o.optString("body", ""),
                        createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis())
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    fun saveSnippets(items: List<KnowledgeSnippet>) {
        val arr = JSONArray()
        items.take(150).forEach { s ->
            arr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("title", s.title)
                    put("tag", s.tag)
                    put("body", s.body)
                    put("createdAtMs", s.createdAtMs)
                }
            )
        }
        prefs.edit().putString(KEY_SNIPPETS, arr.toString()).apply()
    }

    fun loadArenaWins(): Map<String, Int> = runCatching {
        val raw = prefs.getString(KEY_ARENA_WINS, "{}").orEmpty()
        val o = JSONObject(raw)
        buildMap {
            o.keys().forEach { key -> put(key, o.optInt(key, 0)) }
        }
    }.getOrDefault(emptyMap())

    fun saveArenaWins(wins: Map<String, Int>) {
        val o = JSONObject()
        wins.forEach { (k, v) -> o.put(k, v) }
        prefs.edit().putString(KEY_ARENA_WINS, o.toString()).apply()
    }

    private fun defaultRoutines(): List<RoutineItem> = listOf(
        RoutineItem(
            id = "rt_morning",
            title = "Morning Brief",
            triggerLabel = "Daily • Tap",
            commandText = "Give me a sharp 3-point morning plan: top priority, quick win, and one focus rule for today."
        ),
        RoutineItem(
            id = "rt_creator",
            title = "Shorts Hook Sprint",
            triggerLabel = "Creator • Tap",
            commandText = "Write 5 viral 2-second YouTube Shorts hooks in Hinglish on AI tips that save time."
        ),
        RoutineItem(
            id = "rt_battery",
            title = "Battery Checkup",
            triggerLabel = "Device • Fast",
            commandText = "battery"
        )
    )

    fun loadCustomAgents(): List<CustomAgent> = runCatching {
        val raw = prefs.getString(KEY_AGENTS, null) ?: return defaultAgents()
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    CustomAgent(
                        id = o.optString("id", UUID.randomUUID().toString()),
                        name = o.optString("name", "Agent"),
                        role = o.optString("role", "Specialist"),
                        description = o.optString("description", ""),
                        systemPrompt = o.optString("systemPrompt", ""),
                        enabled = o.optBoolean("enabled", false),
                        isBuiltin = o.optBoolean("isBuiltin", false)
                    )
                )
            }
        }.ifEmpty { defaultAgents() }
    }.getOrElse { defaultAgents() }

    fun saveCustomAgents(items: List<CustomAgent>) {
        val arr = JSONArray()
        items.take(40).forEach { a ->
            arr.put(
                JSONObject().apply {
                    put("id", a.id)
                    put("name", a.name)
                    put("role", a.role)
                    put("description", a.description)
                    put("systemPrompt", a.systemPrompt)
                    put("enabled", a.enabled)
                    put("isBuiltin", a.isBuiltin)
                }
            )
        }
        prefs.edit().putString(KEY_AGENTS, arr.toString()).apply()
    }

    fun loadCustomWorkflows(): List<WorkflowPipeline> = runCatching {
        val raw = prefs.getString(KEY_WORKFLOWS, "[]").orEmpty()
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val stepsArr = o.optJSONArray("steps") ?: JSONArray()
                val steps = buildList {
                    for (j in 0 until stepsArr.length()) add(stepsArr.optString(j))
                }
                add(
                    WorkflowPipeline(
                        id = o.optString("id", UUID.randomUUID().toString()),
                        name = o.optString("name", "Workflow"),
                        category = o.optString("category", "Custom"),
                        description = o.optString("description", ""),
                        steps = steps
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    fun saveCustomWorkflows(items: List<WorkflowPipeline>) {
        val arr = JSONArray()
        items.take(40).forEach { w ->
            val stepsArr = JSONArray().apply { w.steps.forEach { put(it) } }
            arr.put(
                JSONObject().apply {
                    put("id", w.id)
                    put("name", w.name)
                    put("category", w.category)
                    put("description", w.description)
                    put("steps", stepsArr)
                }
            )
        }
        prefs.edit().putString(KEY_WORKFLOWS, arr.toString()).apply()
    }

    fun loadCustomPrompts(): List<PromptTemplate> = runCatching {
        val raw = prefs.getString(KEY_PROMPTS, "[]").orEmpty()
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    PromptTemplate(
                        id = o.optString("id", UUID.randomUUID().toString()),
                        title = o.optString("title", "Prompt"),
                        category = o.optString("category", "Custom"),
                        content = o.optString("content", "")
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    fun saveCustomPrompts(items: List<PromptTemplate>) {
        val arr = JSONArray()
        items.take(80).forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("title", p.title)
                    put("category", p.category)
                    put("content", p.content)
                }
            )
        }
        prefs.edit().putString(KEY_PROMPTS, arr.toString()).apply()
    }

    fun loadUsageEvents(): List<UsageEvent> = runCatching {
        val raw = prefs.getString(KEY_USAGE, "[]").orEmpty()
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    UsageEvent(
                        id = o.optString("id", UUID.randomUUID().toString()),
                        feature = o.optString("feature", "AI"),
                        modelId = o.optString("modelId", "gemini-4-hydrogen"),
                        tokensEstimate = o.optInt("tokensEstimate", 0),
                        latencyMs = o.optLong("latencyMs", 0L),
                        timestampMs = o.optLong("timestampMs", System.currentTimeMillis())
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    fun saveUsageEvents(items: List<UsageEvent>) {
        val arr = JSONArray()
        items.take(100).forEach { u ->
            arr.put(
                JSONObject().apply {
                    put("id", u.id)
                    put("feature", u.feature)
                    put("modelId", u.modelId)
                    put("tokensEstimate", u.tokensEstimate)
                    put("latencyMs", u.latencyMs)
                    put("timestampMs", u.timestampMs)
                }
            )
        }
        prefs.edit().putString(KEY_USAGE, arr.toString()).apply()
    }

    fun loadAutomationLogs(): List<AutomationLogEntry> = runCatching {
        val raw = prefs.getString(KEY_LOGS, "[]").orEmpty()
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    AutomationLogEntry(
                        id = o.optString("id", UUID.randomUUID().toString()),
                        category = o.optString("category", "Action"),
                        detail = o.optString("detail", ""),
                        ok = o.optBoolean("ok", true),
                        timestampMs = o.optLong("timestampMs", System.currentTimeMillis())
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    fun saveAutomationLogs(items: List<AutomationLogEntry>) {
        val arr = JSONArray()
        items.take(30).forEach { l ->
            arr.put(
                JSONObject().apply {
                    put("id", l.id)
                    put("category", l.category)
                    put("detail", l.detail)
                    put("ok", l.ok)
                    put("timestampMs", l.timestampMs)
                }
            )
        }
        prefs.edit().putString(KEY_LOGS, arr.toString()).apply()
    }

    private fun defaultAgents(): List<CustomAgent> = listOf(
        CustomAgent("ag_researcher", "Researcher", "Research & Evidence", "Investigates facts, benchmarks, and verifiable insights.", "You are Lead Researcher. Prioritize concrete facts, uncertainty flags, and clear evidence.", true, true),
        CustomAgent("ag_analyst", "Analyst", "Strategic Analysis", "Breaks down trade-offs, risks, numbers, and second-order effects.", "You are Principal Analyst. Deconstruct trade-offs, edge cases, and decision criteria quantitatively.", true, true),
        CustomAgent("ag_coder", "Coder", "Systems Engineering", "Produces clean, idiomatic, production-ready code.", "You are Staff Software Engineer. Write clean, modular, type-safe, bug-resistant code.", false, true),
        CustomAgent("ag_debugger", "Debugger", "Root-Cause & Security", "Hunts subtle bugs, race conditions, and security issues.", "You are Principal Debugger & Security Auditor. Surface flaws, edge cases, and minimal safe fixes.", false, true),
        CustomAgent("ag_writer", "Writer", "Executive Writing", "Crafts sharp, structured prose without fluff.", "You are Senior Editor. Produce crisp, high-impact prose tailored to the user's goal.", false, true),
        CustomAgent("ag_planner", "Planner", "Execution Roadmap", "Turns ambitious goals into phased milestones.", "You are Execution Architect. Break objectives into sequenced milestones with dependencies.", false, true),
        CustomAgent("ag_summarizer", "Summarizer", "Distillation", "Compresses long content into executive briefs.", "You are Executive Summarizer. Distill dense info into key takeaways and action items.", false, true),
        CustomAgent("ag_reviewer", "Reviewer", "Critical Peer Review", "Stress-tests claims and surfaces blind spots.", "You are Critical Reviewer. Challenge weak assumptions and offer concrete improvements.", false, true),
        CustomAgent("ag_verifier", "Verifier", "Fact-Check & Accuracy", "Cross-checks logic chains and calculations.", "You are Fact-Checker. Verify calculations, claims, and logical consistency step by step.", true, true)
    )

    companion object {
        private const val PREFS_NAME = "kairo_hub_prefs"
        private const val KEY_EXPENSES = "expenses_json"
        private const val KEY_BRAIN_PLAN = "brain_plan_json"
        private const val KEY_ROUTINES = "routines_json"
        private const val KEY_SNIPPETS = "snippets_json"
        private const val KEY_ARENA_WINS = "arena_wins_json"
        private const val KEY_AGENTS = "custom_agents_json"
        private const val KEY_WORKFLOWS = "custom_workflows_json"
        private const val KEY_PROMPTS = "custom_prompts_json"
        private const val KEY_USAGE = "usage_events_json"
        private const val KEY_LOGS = "automation_logs_json"
    }
}
