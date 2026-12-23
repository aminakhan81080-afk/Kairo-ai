package com.example.hub

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.UUID

private const val HUB_TAG = "KairoHubAi"
private const val MODEL_STRATEGIST = "gemini-4-hydrogen"
private const val MODEL_ANALYST = "gemini-3.8-flash"
private const val MODEL_SPEED = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 28_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
)

class HubAiEngine {

    private fun isTransient(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(HUB_TAG, "Primary model timed out; falling back to $MODEL_SPEED", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransient(e)) throw e
            Log.w(HUB_TAG, "Primary model transient error; falling back to $MODEL_SPEED", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private fun textModel(
        modelName: String,
        level: ThinkingLevel,
        systemInstruction: String,
        maxTokens: Int = 2048
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            thinkingConfig = thinkingConfig { thinkingLevel = level }
            maxOutputTokens = maxTokens
        },
        systemInstruction = content { text(systemInstruction) }
    )

    private val fallbackTextModel by lazy {
        textModel(MODEL_SPEED, ThinkingLevel.MINIMAL, "You are Kairo Hub, a crisp, helpful AI assistant.")
    }

    suspend fun runArenaSlot(
        modelId: String,
        roleHint: String,
        strategy: ThinkingStrategy,
        prompt: String
    ): Pair<String, Long> {
        val level = if (modelId == MODEL_SPEED) ThinkingLevel.MINIMAL else ThinkingLevel.LOW
        val sys = """
            You are a specialist inside Kairo Multi-AI Arena.
            Role: $roleHint
            Thinking Strategy: ${strategy.label} — ${strategy.hint}
            Keep output high-signal, structured, and easy to scan on mobile. Strictly safe and defensive.
        """.trimIndent()
        val model = textModel(modelId, level, sys, maxTokens = 1600)
        val start = System.currentTimeMillis()
        val text = runWithFallback(model, fallbackTextModel) { m ->
            val sb = StringBuilder()
            m.generateContentStream(prompt).collect { chunk ->
                sb.append(chunk.text.orEmpty())
            }
            sb.toString()
        }
        return text.trim() to (System.currentTimeMillis() - start)
    }

    suspend fun runAgentRole(
        agent: CustomAgent,
        prompt: String,
        modelId: String = MODEL_ANALYST
    ): Pair<String, Long> {
        val level = if (modelId == MODEL_SPEED) ThinkingLevel.MINIMAL else ThinkingLevel.LOW
        val sys = """
            ${agent.systemPrompt}
            Agent Name: ${agent.name} (${agent.role})
            Stay crisp, structured, and actionable for mobile reading. Strictly safe and defensive.
        """.trimIndent()
        val model = textModel(modelId, level, sys, maxTokens = 1400)
        val start = System.currentTimeMillis()
        val text = runWithFallback(model, fallbackTextModel) { m ->
            val sb = StringBuilder()
            m.generateContentStream(prompt).collect { chunk -> sb.append(chunk.text.orEmpty()) }
            sb.toString()
        }
        return text.trim() to (System.currentTimeMillis() - start)
    }

    suspend fun synthesizeArena(
        prompt: String,
        results: List<ArenaParticipantResult>
    ): String {
        val model = textModel(
            MODEL_STRATEGIST,
            ThinkingLevel.LOW,
            "You are Kairo Master Judge. Merge the strongest insights from multiple AI responses into one superior, concise answer.",
            maxTokens = 2048
        )
        val combined = buildString {
            appendLine("User Prompt: $prompt")
            appendLine()
            results.filter { it.response.isNotBlank() }.forEach { r ->
                appendLine("=== ${r.realName} (${r.modelId}) ===")
                appendLine(r.response.take(2200))
                appendLine()
            }
            appendLine("Task: Synthesize the single best final answer. Resolve contradictions, keep concrete steps, and note the winning angle.")
        }
        return runWithFallback(model, fallbackTextModel) { m ->
            val sb = StringBuilder()
            m.generateContentStream(combined).collect { chunk -> sb.append(chunk.text.orEmpty()) }
            sb.toString().trim()
        }
    }

    suspend fun runCodeForge(
        language: String,
        mode: String,
        input: String
    ): String {
        val model = textModel(
            MODEL_STRATEGIST,
            ThinkingLevel.LOW,
            "You are Kairo Code Forge, a senior software engineer. Output clean, bug-free, production-ready code and crisp notes. Never generate malware or exploit payloads.",
            maxTokens = 3072
        )
        val prompt = """
            Language: $language
            Mode: $mode
            Task / Code:
            $input

            Provide:
            1. Brief approach (2 lines)
            2. Final code block or exact fix
            3. Key edge cases / improvements
        """.trimIndent()
        return runWithFallback(model, fallbackTextModel) { m ->
            val sb = StringBuilder()
            m.generateContentStream(prompt).collect { chunk -> sb.append(chunk.text.orEmpty()) }
            sb.toString().trim()
        }
    }

    // --- AUTONOMOUS BRAIN PLANNER ---
    private val brainPlanSchema = Schema.obj(
        properties = mapOf(
            "summary" to Schema.string(description = "1-2 line strategic overview"),
            "steps" to Schema.array(
                Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Actionable step title under 65 chars"),
                        "detail" to Schema.string(description = "Concrete execution instruction"),
                        "priority" to Schema.enumeration(listOf("P0", "P1", "P2")),
                        "estimate" to Schema.string(description = "Short duration like 15m, 1h, 2d")
                    )
                ),
                description = "5 to 7 sequential execution steps"
            )
        )
    )

    private val primaryBrainModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_STRATEGIST,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = brainPlanSchema
                maxOutputTokens = 3072
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
            }
        )
    }

    private val fallbackBrainModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_SPEED,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = brainPlanSchema
                maxOutputTokens = 3072
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            }
        )
    }

    suspend fun createBrainPlan(goal: String): BrainPlan {
        val prompt = """
            Break down this goal into a clear, realistic execution checklist for a mobile-first builder:
            "$goal"
            Prioritize P0 (must do now), P1 (next), P2 (polish).
        """.trimIndent()
        val raw = runWithFallback(primaryBrainModel, fallbackBrainModel) { m ->
            val sb = StringBuilder()
            m.generateContentStream(prompt).collect { chunk -> sb.append(chunk.text.orEmpty()) }
            sb.toString()
        }
        val json = JSONObject(raw)
        val arr = json.optJSONArray("steps")
        val steps = buildList {
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val s = arr.optJSONObject(i) ?: continue
                    add(
                        BrainStep(
                            id = UUID.randomUUID().toString(),
                            title = s.optString("title", "Step ${i + 1}"),
                            detail = s.optString("detail", ""),
                            priority = s.optString("priority", "P1"),
                            estimate = s.optString("estimate", "30m"),
                            done = false
                        )
                    )
                }
            }
        }
        return BrainPlan(
            id = UUID.randomUUID().toString(),
            goal = goal,
            summary = json.optString("summary", "Structured action plan ready."),
            steps = steps.take(10)
        )
    }

    suspend fun runWorkflowPipeline(pipeline: WorkflowPipeline, topic: String): String {
        val model = textModel(
            MODEL_ANALYST,
            ThinkingLevel.LOW,
            "You are Kairo Workflow Orchestrator. Execute every pipeline stage cleanly with numbered headings.",
            maxTokens = 3072
        )
        val stages = pipeline.steps.mapIndexed { idx, s -> "${idx + 1}. $s" }.joinToString("\n")
        val prompt = """
            Pipeline: ${pipeline.name}
            Topic / Input: $topic
            Execute all stages in order and deliver a crisp final output:
            $stages
        """.trimIndent()
        return runWithFallback(model, fallbackTextModel) { m ->
            val sb = StringBuilder()
            m.generateContentStream(prompt).collect { chunk -> sb.append(chunk.text.orEmpty()) }
            sb.toString().trim()
        }
    }

    // --- RECEIPT VISION OCR EXPENSE EXTRACTOR ---
    private val receiptSchema = Schema.obj(
        properties = mapOf(
            "amount" to Schema.double(description = "Total bill amount as a positive number"),
            "merchant" to Schema.string(description = "Store, vendor, or payee name"),
            "category" to Schema.enumeration(listOf("Food", "Travel", "Shopping", "Bills", "Transfer", "Other")),
            "note" to Schema.string(description = "Short item summary or payment note")
        )
    )

    private val receiptModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_SPEED,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = receiptSchema
                maxOutputTokens = 1024
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            }
        )
    }

    suspend fun parseReceiptImage(bitmap: Bitmap): ExpenseEntry? {
        val outbound = content("user") {
            image(bitmap)
            text("Extract the exact total amount, merchant name, category, and short note from this receipt or payment screenshot.")
        }
        val raw = withTimeout(FALLBACK_TIMEOUT_MS) {
            val sb = StringBuilder()
            receiptModel.generateContentStream(outbound).collect { chunk -> sb.append(chunk.text.orEmpty()) }
            sb.toString()
        }
        val obj = JSONObject(raw)
        val amount = obj.optDouble("amount", 0.0)
        if (amount <= 0.0) return null
        return ExpenseEntry(
            id = "ocr_${UUID.randomUUID().toString().replace("-", "").take(10)}",
            amount = amount,
            merchant = obj.optString("merchant", "Receipt Scan").ifBlank { "Receipt Scan" }.take(48),
            category = obj.optString("category", "Other").ifBlank { "Other" },
            txType = "DEBIT",
            source = "Receipt OCR",
            note = obj.optString("note", "Scanned via Kairo Vision").take(80)
        )
    }

    companion object {
        const val ID_STRATEGIST = MODEL_STRATEGIST
        const val ID_ANALYST = MODEL_ANALYST
        const val ID_SPEED = MODEL_SPEED
    }
}
