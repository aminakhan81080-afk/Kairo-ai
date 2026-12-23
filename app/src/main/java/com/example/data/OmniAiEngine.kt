package com.example.data

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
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

private const val TAG = "OmniAiEngine"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

class OmniAiEngine {

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) ||
                TRANSIENT_PHRASES.any { it in msg }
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
            Log.w(TAG, "Primary model timed out; failing over to $FALLBACK_MODEL", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary model transient error; failing over to $FALLBACK_MODEL", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private fun buildSystemPrompt(
        soul: SoulProfile,
        memories: List<MemoryItem>,
        personaHint: String = "",
        genderRule: String = ""
    ): String {
        val memoryBlock = if (memories.isEmpty()) {
            "No saved user memories yet."
        } else {
            memories.take(12).joinToString("\n") {
                val pin = if (it.pinned) "[PINNED] " else ""
                "- $pin[${it.category}] ${it.title}: ${it.content}"
            }
        }
        val activePersona = personaHint.trim().ifBlank { soul.systemPrompt }
        return """
            ${genderRule.trim()}
            You are ${soul.assistantName}, a hyper-capable multimodal AI companion and mobile operator.
            Voice Character / Speaking Style: $activePersona
            Tone: ${soul.resolvedTone().promptHint}
            Language: ${soul.resolvedLanguage().promptHint}
            Additional Soul Notes: ${soul.systemPrompt}
            Safety Rules: Strictly defensive cybersecurity only. Never generate malware, exploits, jailbreaks, or unauthorized access steps.
            Honesty Rule (CRITICAL): NEVER claim "I am opening it", "bas khul hi raha hai", "ek second dijiye", "network slow hai", or "trying again" unless an actual Android device result was provided to you. If a phone action was NOT executed or failed, say so plainly.
            User Long-Term Memory (Remember Vault):
            $memoryBlock
            ${genderRule.trim()}
        """.trimIndent()
    }

    private fun chatModel(
        modelName: String,
        level: ThinkingLevel,
        systemInstructionText: String
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            thinkingConfig = thinkingConfig { thinkingLevel = level }
            maxOutputTokens = 2048
        },
        systemInstruction = content { text(systemInstructionText) }
    )

    fun composeSystemPrompt(
        soul: SoulProfile,
        memories: List<MemoryItem>,
        personaHint: String = "",
        genderRule: String = ""
    ): String = buildSystemPrompt(soul, memories, personaHint, genderRule)

    /**
     * Ultra-fast structured task planner call used for cross-app Android commands
     * (e.g. "Instagram par Shah Rukh Khan ki profile open kar", "Amazon pe earbuds dhund").
     */
    suspend fun generateQuickActionPlan(
        plannerSystemPrompt: String,
        userPrompt: String
    ): String {
        fun plannerModel(name: String, level: ThinkingLevel): GenerativeModel =
            Firebase.ai.generativeModel(
                modelName = name,
                generationConfig = generationConfig {
                    responseMimeType = "application/json"
                    maxOutputTokens = 320
                    thinkingConfig = thinkingConfig { thinkingLevel = level }
                },
                systemInstruction = content { text(plannerSystemPrompt) }
            )
        val fast = plannerModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL)
        val primary = plannerModel(PRIMARY_MODEL, ThinkingLevel.LOW)
        return runWithFallback(fast, primary) { model ->
            withTimeout(12_000L) {
                model.generateContent(userPrompt).text.orEmpty()
            }
        }
    }

    suspend fun streamChatReply(
        soul: SoulProfile,
        memories: List<MemoryItem>,
        history: List<Content>,
        userPrompt: String,
        image: Bitmap? = null,
        personaHint: String = "",
        genderRule: String = "",
        onChunk: (String) -> Unit
    ): String {
        val sys = buildSystemPrompt(soul, memories, personaHint, genderRule)
        val primary = chatModel(PRIMARY_MODEL, ThinkingLevel.LOW, sys)
        val fallback = chatModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, sys)

        val outbound = content("user") {
            if (image != null) {
                image(image)
            }
            text(userPrompt.ifBlank { "Analyze this image carefully and give actionable insights." })
        }

        return runWithFallback(primary, fallback) { model ->
            val buffer = StringBuilder()
            if (history.isEmpty() || image != null) {
                model.generateContentStream(outbound).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                        onChunk(buffer.toString())
                    }
                }
            } else {
                val chat = model.startChat(history = history)
                chat.sendMessageStream(outbound).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                        onChunk(buffer.toString())
                    }
                }
            }
            buffer.toString()
        }
    }

    // --- STRUCTURED CONTENT STUDIO CAMPAIGN PLANNER ---
    private val campaignSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Punchy YouTube Shorts / Reel title under 75 chars"),
            "hook" to Schema.string(description = "Attention-grabbing 2-second spoken opening hook"),
            "description" to Schema.string(description = "SEO-friendly video description with call-to-action"),
            "tags" to Schema.array(Schema.string(), description = "8 to 12 discoverable SEO tags"),
            "hashtags" to Schema.array(Schema.string(), description = "5 to 8 hashtags starting with #"),
            "scriptOutline" to Schema.array(Schema.string(), description = "4 to 6 crisp beat-by-beat script steps"),
            "commentReply" to Schema.string(description = "Warm engaging reply to pin or respond to viewer comments")
        )
    )

    private fun campaignModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = campaignSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            }
        )

    private val primaryCampaignModel by lazy { campaignModel(PRIMARY_MODEL, ThinkingLevel.LOW) }
    private val fallbackCampaignModel by lazy { campaignModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL) }

    suspend fun generateCampaign(
        topic: String,
        language: SoulLanguage
    ): ContentCampaign {
        val prompt = """
            Create a complete, high-retention YouTube Shorts / social media publishing package for this topic: "$topic".
            Language style: ${language.promptHint}
            Include viral hook, crisp script beats, SEO description, tags, hashtags, and a pinned comment reply template.
        """.trimIndent()

        val rawJson = runWithFallback(primaryCampaignModel, fallbackCampaignModel) { model ->
            val sb = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                sb.append(chunk.text.orEmpty())
            }
            sb.toString()
        }

        val json = JSONObject(rawJson)
        val tagsArr = json.optJSONArray("tags")
        val tags = buildList {
            if (tagsArr != null) for (i in 0 until tagsArr.length()) add(tagsArr.optString(i))
        }
        val hashArr = json.optJSONArray("hashtags")
        val hashtags = buildList {
            if (hashArr != null) for (i in 0 until hashArr.length()) add(hashArr.optString(i))
        }
        val outlineArr = json.optJSONArray("scriptOutline")
        val outline = buildList {
            if (outlineArr != null) for (i in 0 until outlineArr.length()) add(outlineArr.optString(i))
        }
        return ContentCampaign(
            topic = topic,
            title = json.optString("title", topic),
            hook = json.optString("hook", ""),
            description = json.optString("description", ""),
            tags = tags.take(20),
            hashtags = hashtags.take(15),
            scriptOutline = outline.take(12),
            commentReply = json.optString("commentReply", "")
        )
    }

    // --- DEFENSIVE CYBER & SCAM SHIELD ANALYZER ---
    private val threatSchema = Schema.obj(
        properties = mapOf(
            "riskLevel" to Schema.enumeration(listOf("SAFE", "CAUTION", "HIGH", "CRITICAL")),
            "threatScore" to Schema.integer(description = "0 to 100 risk score"),
            "category" to Schema.string(description = "Category like Delivery Scam, Phishing URL, OTP Fraud, or Benign"),
            "verdict" to Schema.string(description = "Clear plain-language safety verdict"),
            "redFlags" to Schema.array(Schema.string(), description = "Up to 5 detected warning indicators"),
            "safeSteps" to Schema.array(Schema.string(), description = "Up to 5 defensive action steps")
        )
    )

    private fun threatModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = threatSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            }
        )

    private val primaryThreatModel by lazy { threatModel(PRIMARY_MODEL, ThinkingLevel.LOW) }
    private val fallbackThreatModel by lazy { threatModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL) }

    suspend fun analyzeThreat(
        suspiciousText: String,
        screenshot: Bitmap?,
        language: SoulLanguage
    ): ThreatScan {
        val outbound = content("user") {
            if (screenshot != null) {
                image(screenshot)
            }
            text(
                """
                Perform a defensive cybersecurity phishing/scam audit on the provided message, URL, or screenshot.
                Language style for verdict & steps: ${language.promptHint}
                Content to inspect: "${suspiciousText.ifBlank { "Inspect the attached screenshot." }}"
                Be precise, honest, and protective. Do not invent threats if it looks benign.
                """.trimIndent()
            )
        }

        val rawJson = runWithFallback(primaryThreatModel, fallbackThreatModel) { model ->
            val sb = StringBuilder()
            model.generateContentStream(outbound).collect { chunk ->
                sb.append(chunk.text.orEmpty())
            }
            sb.toString()
        }

        val json = JSONObject(rawJson)
        val flagsArr = json.optJSONArray("redFlags")
        val flags = buildList {
            if (flagsArr != null) for (i in 0 until flagsArr.length()) add(flagsArr.optString(i))
        }
        val stepsArr = json.optJSONArray("safeSteps")
        val steps = buildList {
            if (stepsArr != null) for (i in 0 until stepsArr.length()) add(stepsArr.optString(i))
        }
        val summary = suspiciousText.trim().take(280).ifBlank {
            if (screenshot != null) "Screenshot security audit" else "Security check"
        }
        return ThreatScan(
            inputSummary = summary,
            riskLevel = json.optString("riskLevel", "CAUTION"),
            threatScore = json.optInt("threatScore", 50).coerceIn(0, 100),
            category = json.optString("category", "Security Check"),
            verdict = json.optString("verdict", "Review complete."),
            redFlags = flags.take(10),
            safeSteps = steps.take(10)
        )
    }

    // --- WEBVIEW PAGE PILOT SEO & INTELLIGENCE ---
    suspend fun analyzeWebPage(
        url: String,
        title: String,
        extractedSnippet: String,
        goal: String,
        language: SoulLanguage
    ): String {
        val primary = chatModel(PRIMARY_MODEL, ThinkingLevel.LOW, "You are Kairo Browser Pilot, an autonomous web analyst and SEO strategist.")
        val fallback = chatModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, "You are Kairo Browser Pilot, an autonomous web analyst and SEO strategist.")
        val prompt = """
            Target URL: $url
            Page Title: $title
            User Goal: ${goal.ifBlank { "Summarize page insights, SEO improvements, and next actions." }}
            Extracted Visible Snapshot:
            ${extractedSnippet.take(3500)}

            Respond in ${language.promptHint} with:
            1. Snapshot summary (2 lines)
            2. Top 3 actionable insights or SEO upgrades
            3. Recommended next browser step
        """.trimIndent()
        return runWithFallback(primary, fallback) { model ->
            val sb = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                sb.append(chunk.text.orEmpty())
            }
            sb.toString()
        }
    }
}
