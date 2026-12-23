package com.example.hub

import android.graphics.Bitmap

enum class HubTab(val label: String, val tag: String) {
    DEVICE("Control", "hub_tab_device"),
    ARENA("Arena", "hub_tab_arena"),
    AGENTS("Agents", "hub_tab_agents"),
    STUDIO("Studio", "hub_tab_studio"),
    IMAGE("Image", "hub_tab_image"),
    DOCS("Docs", "hub_tab_docs"),
    PLUGINS("Plugins", "hub_tab_plugins"),
    PROMPTS("Prompts", "hub_tab_prompts")
}

data class CustomAgent(
    val id: String,
    val name: String,
    val role: String,
    val description: String,
    val systemPrompt: String,
    val enabled: Boolean = false,
    val isBuiltin: Boolean = false
)

data class AgentRunOutput(
    val agentName: String,
    val role: String,
    val output: String,
    val latencyMs: Long = 0L,
    val error: String? = null
)

data class UsageEvent(
    val id: String,
    val feature: String,
    val modelId: String,
    val tokensEstimate: Int,
    val latencyMs: Long,
    val timestampMs: Long = System.currentTimeMillis()
)

data class AutomationLogEntry(
    val id: String,
    val category: String,
    val detail: String,
    val ok: Boolean = true,
    val timestampMs: Long = System.currentTimeMillis()
)

enum class ThinkingStrategy(val label: String, val hint: String) {
    FIRST_PRINCIPLES(
        "First Principles",
        "Deconstruct the problem to fundamental truths and question hidden assumptions."
    ),
    STEP_BY_STEP(
        "Step-by-Step",
        "Verify intermediate logic, calculations, and edge cases sequentially."
    ),
    SKEPTIC(
        "Stress-Test",
        "Look for failure modes, counter-evidence, and hidden trade-offs first."
    ),
    CREATIVE(
        "Lateral",
        "Hunt for non-obvious shortcuts, high-leverage designs, and fresh angles."
    )
}

enum class StudioAspectRatio(val label: String) {
    SQUARE("1:1"),
    LANDSCAPE("16:9"),
    PORTRAIT("9:16")
}

sealed interface ImageGenState {
    data object Idle : ImageGenState
    data object Loading : ImageGenState
    data class Success(val bitmap: Bitmap, val prompt: String, val savedMessage: String? = null) : ImageGenState
    data class Error(val message: String) : ImageGenState
}

data class ExtractedArtifact(
    val id: String,
    val title: String,
    val language: String,
    val code: String,
    val isPreviewableHtml: Boolean
)

data class KnowledgeDoc(
    val id: String,
    val title: String,
    val sourceType: String,
    val pageCount: Int,
    val charCount: Int,
    val textContent: String,
    val firstPagePreview: Bitmap? = null
)

data class UrlAnalysisResult(
    val url: String,
    val title: String,
    val summary: String
)

data class MemoryHygieneVerdict(
    val isDurable: Boolean,
    val category: String,
    val reason: String
)

data class ArenaParticipantResult(
    val slotId: String,
    val blindLabel: String,
    val realName: String,
    val modelId: String,
    val roleSummary: String,
    val response: String = "",
    val latencyMs: Long = 0L,
    val isLoading: Boolean = false,
    val error: String? = null
)

data class BrainStep(
    val id: String,
    val title: String,
    val detail: String,
    val priority: String = "P1",
    val estimate: String = "20m",
    val done: Boolean = false
)

data class BrainPlan(
    val id: String,
    val goal: String,
    val summary: String,
    val steps: List<BrainStep>,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class WorkflowPipeline(
    val id: String,
    val name: String,
    val category: String,
    val description: String,
    val steps: List<String>
)

data class ExpenseEntry(
    val id: String,
    val amount: Double,
    val merchant: String,
    val category: String,
    val txType: String = "DEBIT",
    val source: String = "Quick Log",
    val note: String = "",
    val timestampMs: Long = System.currentTimeMillis()
)

data class DeviceDiagnostics(
    val batteryPercent: Int = 0,
    val isCharging: Boolean = false,
    val batteryTempC: Float = 0f,
    val batteryVoltageMv: Int = 0,
    val batteryHealth: String = "Good",
    val ramUsedMb: Long = 0L,
    val ramTotalMb: Long = 0L,
    val storageFreeGb: Float = 0f,
    val storageTotalGb: Float = 0f,
    val androidVersion: String = "",
    val deviceModel: String = ""
)

data class FastPathOutcome(
    val matched: Boolean,
    val title: String,
    val detail: String
)

data class PersonaPreset(
    val id: String,
    val name: String,
    val badge: String,
    val description: String,
    val samplePrompt: String
)

data class PromptTemplate(
    val id: String,
    val title: String,
    val category: String,
    val content: String
)

data class RoutineItem(
    val id: String,
    val title: String,
    val triggerLabel: String,
    val commandText: String,
    val enabled: Boolean = true
)

data class KnowledgeSnippet(
    val id: String,
    val title: String,
    val tag: String,
    val body: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class ModelCostEstimate(
    val modelName: String,
    val tierLabel: String,
    val ratePerMillionUsd: Double,
    val estimatedUsd: Double,
    val isBuiltInFree: Boolean
)
