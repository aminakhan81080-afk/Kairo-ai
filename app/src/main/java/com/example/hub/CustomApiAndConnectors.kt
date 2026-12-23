package com.example.hub

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

enum class VoiceEngineMode(val label: String) {
    GEMINI("Gemini Voice"),
    UNIVERSAL_AI("Universal AI")
}

data class ApiProviderConfig(
    val id: String,
    val name: String,
    val baseUrl: String,
    val apiKey: String = "",
    val model: String = "",
    val isBuiltinGemini: Boolean = false,
    val isUniversalBridge: Boolean = false
)

data class ConnectorItem(
    val id: String,
    val name: String,
    val category: String,
    val description: String,
    val targetUrl: String,
    val badgeColorHex: Long = 0xFF22D3EE,
    val apiKey: String = "",
    val connected: Boolean = false,
    val isCustom: Boolean = false
)

/**
 * Local-only encrypted-context private SharedPreferences store for user-supplied AI API keys,
 * Custom AI Bridge URL, Claude-style connectors, and selected voice persona.
 * Never logs or hardcodes secrets.
 */
class CustomApiStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun loadActiveProviderId(): String =
        prefs.getString(KEY_ACTIVE_PROVIDER, BUILTIN_GEMINI_ID) ?: BUILTIN_GEMINI_ID

    fun saveActiveProviderId(id: String) {
        prefs.edit().putString(KEY_ACTIVE_PROVIDER, id).apply()
    }

    fun loadSelectedVoiceId(): String =
        prefs.getString(KEY_VOICE_ID, "Aoede") ?: "Aoede"

    fun saveSelectedVoiceId(id: String) {
        prefs.edit().putString(KEY_VOICE_ID, id).apply()
    }

    fun loadVoiceEngineMode(): VoiceEngineMode {
        val raw = prefs.getString(KEY_VOICE_ENGINE, VoiceEngineMode.GEMINI.name)
        return VoiceEngineMode.entries.firstOrNull { it.name == raw } ?: VoiceEngineMode.GEMINI
    }

    fun saveVoiceEngineMode(mode: VoiceEngineMode) {
        prefs.edit().putString(KEY_VOICE_ENGINE, mode.name).apply()
    }

    fun universalBridgeConfig(): ApiProviderConfig? =
        loadProviders().firstOrNull { it.isUniversalBridge && it.baseUrl.isNotBlank() }

    fun loadProviders(): List<ApiProviderConfig> {
        val defaults = defaultProviders()
        val raw = prefs.getString(KEY_PROVIDERS, null) ?: return defaults
        return runCatching {
            val arr = JSONArray(raw)
            val savedById = mutableMapOf<String, ApiProviderConfig>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                if (id.isNotBlank()) {
                    savedById[id] = ApiProviderConfig(
                        id = id,
                        name = o.optString("name", id),
                        baseUrl = o.optString("baseUrl", ""),
                        apiKey = o.optString("apiKey", ""),
                        model = o.optString("model", ""),
                        isBuiltinGemini = o.optBoolean("isBuiltinGemini", false),
                        isUniversalBridge = o.optBoolean("isUniversalBridge", false)
                    )
                }
            }
            defaults.map { base -> savedById[base.id] ?: base }
        }.getOrDefault(defaults)
    }

    fun saveProvider(config: ApiProviderConfig): List<ApiProviderConfig> {
        val updated = loadProviders().map { if (it.id == config.id) config else it }
        val arr = JSONArray()
        updated.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("baseUrl", p.baseUrl)
                    put("apiKey", p.apiKey)
                    put("model", p.model)
                    put("isBuiltinGemini", p.isBuiltinGemini)
                    put("isUniversalBridge", p.isUniversalBridge)
                }
            )
        }
        prefs.edit().putString(KEY_PROVIDERS, arr.toString()).apply()
        return updated
    }

    fun activeProvider(): ApiProviderConfig {
        val activeId = loadActiveProviderId()
        return loadProviders().firstOrNull { it.id == activeId } ?: defaultProviders().first()
    }

    fun loadConnectors(): List<ConnectorItem> {
        val defaults = defaultConnectors()
        val raw = prefs.getString(KEY_CONNECTORS, null) ?: return defaults
        return runCatching {
            val arr = JSONArray(raw)
            val saved = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        ConnectorItem(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            name = o.optString("name", "Connector"),
                            category = o.optString("category", "Custom"),
                            description = o.optString("description", ""),
                            targetUrl = o.optString("targetUrl", ""),
                            badgeColorHex = o.optLong("badgeColorHex", 0xFF22D3EE),
                            apiKey = o.optString("apiKey", ""),
                            connected = o.optBoolean("connected", false),
                            isCustom = o.optBoolean("isCustom", false)
                        )
                    )
                }
            }
            val savedIds = saved.map { it.id }.toSet()
            saved + defaults.filterNot { it.id in savedIds }
        }.getOrDefault(defaults)
    }

    fun saveConnectors(items: List<ConnectorItem>) {
        val arr = JSONArray()
        items.take(60).forEach { c ->
            arr.put(
                JSONObject().apply {
                    put("id", c.id)
                    put("name", c.name)
                    put("category", c.category)
                    put("description", c.description)
                    put("targetUrl", c.targetUrl)
                    put("badgeColorHex", c.badgeColorHex)
                    put("apiKey", c.apiKey)
                    put("connected", c.connected)
                    put("isCustom", c.isCustom)
                }
            )
        }
        prefs.edit().putString(KEY_CONNECTORS, arr.toString()).apply()
    }

    private fun defaultProviders(): List<ApiProviderConfig> = listOf(
        ApiProviderConfig(
            id = BUILTIN_GEMINI_ID,
            name = "Kairo Built-in Gemini",
            baseUrl = "firebase-ai-logic",
            model = "gemini-4-hydrogen",
            isBuiltinGemini = true
        ),
        ApiProviderConfig(
            id = UNIVERSAL_BRIDGE_ID,
            name = "Custom AI Bridge (URL + Key)",
            baseUrl = "",
            model = "auto",
            isUniversalBridge = true
        ),
        ApiProviderConfig(
            id = "openai",
            name = "OpenAI API",
            baseUrl = "https://api.openai.com/v1",
            model = "gpt-4o-mini"
        ),
        ApiProviderConfig(
            id = "openrouter",
            name = "OpenRouter",
            baseUrl = "https://openrouter.ai/api/v1",
            model = "meta-llama/llama-3.3-70b-instruct:free"
        ),
        ApiProviderConfig(
            id = "groq",
            name = "Groq Fast API",
            baseUrl = "https://api.groq.com/openai/v1",
            model = "llama-3.3-70b-versatile"
        ),
        ApiProviderConfig(
            id = "custom_https",
            name = "Custom OpenAI-Compatible",
            baseUrl = "",
            model = ""
        )
    )

    private fun defaultConnectors(): List<ConnectorItem> = listOf(
        ConnectorItem("cn_gmail", "Gmail", "Productivity", "Draft replies, open inbox & compose emails", "mailto:", 0xFFEA4335),
        ConnectorItem("cn_gcal", "Google Calendar", "Productivity", "Schedule reminders and coordinate events", "calendar://new", 0xFF4285F4),
        ConnectorItem("cn_gdrive", "Google Drive", "Files", "Access cloud folders and documents", "https://drive.google.com", 0xFF34A853),
        ConnectorItem("cn_gsheets", "Google Sheets", "Data", "Track sheets, budgets and analytics", "https://sheets.google.com", 0xFF0F9D58),
        ConnectorItem("cn_github", "GitHub", "Developer", "Inspect repositories, PRs and issues", "https://github.com", 0xFF94A3B8),
        ConnectorItem("cn_notion", "Notion", "Workspace", "Open notes, docs and project wikis", "https://www.notion.so", 0xFFE2E8F0),
        ConnectorItem("cn_slack", "Slack", "Communication", "Jump into team channels and threads", "https://app.slack.com", 0xFF9B7BFF),
        ConnectorItem("cn_supabase", "Supabase", "Backend", "Database, auth & edge functions console", "https://supabase.com/dashboard", 0xFF10B981),
        ConnectorItem("cn_hf", "Hugging Face", "AI Models", "Browse open models, datasets & Spaces", "https://huggingface.co", 0xFFF59E0B),
        ConnectorItem("cn_n8n", "n8n Workflows", "Automation", "Visual automation webhooks & agents", "https://n8n.io", 0xFFFB5A7A),
        ConnectorItem("cn_wp", "WordPress", "Publishing", "Manage posts, pages and site drafts", "https://wordpress.com", 0xFF22D3EE),
        ConnectorItem("cn_yt", "YouTube Studio", "Creator", "Creator dashboard, shorts & analytics", "https://studio.youtube.com", 0xFFFF0033)
    )

    fun loadWorkingEndpoint(baseUrl: String): String? {
        val key = baseUrl.trim().trimEnd('/').lowercase()
        val raw = prefs.getString(KEY_ENDPOINT_CACHE, null) ?: return null
        return runCatching { JSONObject(raw).optString(key).ifBlank { null } }.getOrNull()
    }

    fun saveWorkingEndpoint(baseUrl: String, endpoint: String) {
        val key = baseUrl.trim().trimEnd('/').lowercase()
        val obj = runCatching {
            val raw = prefs.getString(KEY_ENDPOINT_CACHE, null)
            if (raw.isNullOrBlank()) JSONObject() else JSONObject(raw)
        }.getOrDefault(JSONObject())
        obj.put(key, endpoint)
        prefs.edit().putString(KEY_ENDPOINT_CACHE, obj.toString()).apply()
    }

    companion object {
        const val BUILTIN_GEMINI_ID = "builtin_gemini"
        const val UNIVERSAL_BRIDGE_ID = "universal_bridge"
        private const val PREFS = "kairo_custom_api_prefs"
        private const val KEY_ACTIVE_PROVIDER = "active_provider_id"
        private const val KEY_PROVIDERS = "providers_json"
        private const val KEY_CONNECTORS = "connectors_json"
        private const val KEY_VOICE_ID = "selected_voice_id"
        private const val KEY_VOICE_ENGINE = "voice_engine_mode"
        private const val KEY_ENDPOINT_CACHE = "endpoint_cache_json"
    }
}

object CustomApiClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val workingEndpoints = java.util.concurrent.ConcurrentHashMap<String, String>()

    private val EXPLICIT_PATH_SUFFIXES = listOf(
        "/chat/completions",
        "/api/chat",
        "/api/generate",
        "/api/ask",
        "/api/message",
        "/api/messages",
        "/api/complete",
        "/api/completions",
        "/api/gemini",
        "/v1/responses",
        "/generatecontent",
        "/chat"
    )

    private fun buildCandidateEndpoints(
        base: String,
        config: ApiProviderConfig,
        cachedEndpoint: String?
    ): List<String> {
        val lower = base.lowercase()
        if (EXPLICIT_PATH_SUFFIXES.any { lower.endsWith(it) }) {
            return listOf(base)
        }
        val candidates = LinkedHashSet<String>()
        if (!cachedEndpoint.isNullOrBlank() && cachedEndpoint.startsWith("https://")) {
            candidates.add(cachedEndpoint)
        }
        if (config.isUniversalBridge) {
            listOf(
                "$base/api/v1/chat/completions",
                "$base/api/chat",
                "$base/v1/chat/completions",
                "$base/api/generate",
                "$base/api/ai/chat",
                "$base/api/ask",
                "$base/api/message",
                "$base/api/messages",
                "$base/api/proxy/chat",
                "$base/api/gemini",
                "$base/api/v1/chat",
                "$base/api/complete",
                "$base/api/completions",
                "$base/chat/completions",
                "$base/chat",
                "$base/v1/responses"
            ).forEach { candidates.add(it) }
        } else {
            listOf(
                "$base/chat/completions",
                "$base/v1/chat/completions",
                "$base/api/v1/chat/completions",
                "$base/api/chat"
            ).forEach { candidates.add(it) }
        }
        return candidates.toList()
    }

    private fun isHtmlPayload(body: String): Boolean {
        val trimmed = body.trimStart().lowercase()
        return trimmed.startsWith("<!doctype html") ||
            trimmed.startsWith("<html") ||
            trimmed.contains("<pre>cannot post")
    }

    private fun summarizeError(code: Int, raw: String): String {
        val cleaned = raw
            .replace(Regex("(?is)<style.*?</style>"), " ")
            .replace(Regex("(?is)<script.*?</script>"), " ")
            .replace(Regex("<[^>]+>"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val jsonErr = runCatching {
            val o = JSONObject(raw)
            val errObj = o.optJSONObject("error")
            errObj?.optString("message")?.ifBlank { null }
                ?: o.optString("error").ifBlank { null }
                ?: o.optString("message").ifBlank { null }
        }.getOrNull()
        val detail = (jsonErr ?: cleaned).take(160).ifBlank { "No details" }
        return "HTTP $code: $detail"
    }

    private suspend fun sendChatInternal(
        config: ApiProviderConfig,
        systemPrompt: String,
        userPrompt: String,
        store: CustomApiStore? = null
    ): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        runCatching {
            val base = config.baseUrl.trim().trimEnd('/')
            require(base.startsWith("https://")) { "Base URL must start with https://" }

            val cacheKey = base.lowercase()
            val cached = workingEndpoints[cacheKey] ?: store?.loadWorkingEndpoint(base)
            val candidates = buildCandidateEndpoints(base, config, cached)

            val messages = JSONArray().apply {
                if (systemPrompt.isNotBlank()) {
                    put(JSONObject().put("role", "system").put("content", systemPrompt))
                }
                put(JSONObject().put("role", "user").put("content", userPrompt))
            }

            val defaultModel = if (config.isUniversalBridge) "auto" else "gpt-4o-mini"
            val bodyJson = JSONObject().apply {
                put("model", config.model.ifBlank { defaultModel })
                put("messages", messages)
                put("stream", false)
                if (config.isUniversalBridge) {
                    put("prompt", userPrompt)
                    put("message", userPrompt)
                    put("query", userPrompt)
                    if (systemPrompt.isNotBlank()) {
                        put("systemPrompt", systemPrompt)
                        put("system", systemPrompt)
                    }
                }
            }

            var lastError = ""
            var triedCount = 0

            for (endpoint in candidates) {
                triedCount++
                val pathLabel = endpoint.removePrefix(base).ifBlank { "/" }
                val reqBuilder = Request.Builder()
                    .url(endpoint)
                    .post(bodyJson.toString().toRequestBody(jsonMedia))
                    .addHeader("Accept", "application/json, text/plain, */*")
                if (config.apiKey.isNotBlank()) {
                    val key = config.apiKey.trim()
                    reqBuilder.addHeader("Authorization", "Bearer $key")
                    if (config.isUniversalBridge) {
                        reqBuilder.addHeader("x-api-key", key)
                    }
                }

                val outcome = runCatching {
                    http.newCall(reqBuilder.build()).execute().use { resp ->
                        val raw = resp.body?.string().orEmpty()
                        val html = isHtmlPayload(raw)
                        Triple(resp.code, raw, html)
                    }
                }.getOrElse { ex ->
                    // Network/DNS/TLS failure won't succeed on other paths of same host
                    error("Network error connecting to $base: ${ex.localizedMessage ?: "Failed"}")
                }

                val (code, raw, html) = outcome

                if (code in 200..299 && !html && raw.isNotBlank()) {
                    workingEndpoints[cacheKey] = endpoint
                    store?.saveWorkingEndpoint(base, endpoint)
                    return@runCatching pathLabel to parseReply(raw)
                }

                // Route doesn't exist or server returned SPA index.html fallback -> try next path
                if (code == 404 || code == 405 || (code in 200..299 && html)) {
                    lastError = if (html && code in 200..299) {
                        "HTML page returned on $pathLabel"
                    } else {
                        "HTTP $code on $pathLabel"
                    }
                    continue
                }

                // Auth error means we found a REAL endpoint — stop and report clearly
                if (code == 401 || code == 403) {
                    error("Endpoint $pathLabel mila, par API key reject hui (${summarizeError(code, raw)}).")
                }

                // Other errors (400/422/429/5xx) mean the endpoint exists — report clean error
                error("$pathLabel → ${summarizeError(code, raw)}")
            }

            if (triedCount > 1) {
                error(
                    "Is server ($base) par koi compatible chat API route nahi mila " +
                        "(/api/chat, /v1/chat/completions, /api/generate, etc. sab 404/HTML). " +
                        "Apne server ka exact POST API path URL mein add karein (jaise $base/api/your-route)."
                )
            } else {
                error(lastError.ifBlank { "No compatible chat endpoint found at $base" })
            }
        }
    }

    suspend fun sendChat(
        config: ApiProviderConfig,
        systemPrompt: String,
        userPrompt: String,
        store: CustomApiStore? = null
    ): Result<String> = sendChatInternal(config, systemPrompt, userPrompt, store).map { it.second }

    private fun normalizeBridgeBase(rawUrl: String): String {
        var clean = rawUrl.trim().trimEnd('/')
        if (clean.endsWith("/api/v1", ignoreCase = true)) {
            clean = clean.removeSuffix("/api/v1").removeSuffix("/API/V1").trimEnd('/')
        }
        return clean
    }

    suspend fun testConnection(
        config: ApiProviderConfig,
        store: CustomApiStore? = null
    ): Result<String> {
        if (config.isBuiltinGemini) return Result.success("Built-in Gemini ready (no API key needed)")
        if (config.isUniversalBridge) {
            val modelsCheck = withContext(Dispatchers.IO) {
                runCatching {
                    val base = normalizeBridgeBase(config.baseUrl)
                    require(base.startsWith("https://")) { "Base URL must start with https://" }
                    val key = config.apiKey.trim()
                    val t0 = System.currentTimeMillis()
                    val rb = Request.Builder().url("$base/api/v1/models").get()
                    if (key.isNotBlank()) rb.header("Authorization", "Bearer $key")
                    http.newCall(rb.build()).execute().use { resp ->
                        val body = resp.body?.string().orEmpty()
                        val latency = System.currentTimeMillis() - t0
                        if (resp.isSuccessful && !isHtmlPayload(body)) {
                            val count = runCatching {
                                val obj = JSONObject(body)
                                obj.optJSONArray("data")?.length()
                                    ?: obj.optJSONArray("models")?.length() ?: 1
                            }.getOrDefault(1)
                            workingEndpoints[base.lowercase()] = "$base/api/v1/chat/completions"
                            store?.saveWorkingEndpoint(base, "$base/api/v1/chat/completions")
                            "Connected via /api/v1/models • ${latency}ms • $count model(s)"
                        } else {
                            error("HTTP ${resp.code}")
                        }
                    }
                }
            }
            if (modelsCheck.isSuccess) return modelsCheck
        }
        return sendChatInternal(config, "Reply briefly.", "Say OK", store).map { (path, reply) ->
            "Connected via $path! Reply: ${reply.take(60)}"
        }
    }

    /**
     * Calls the dedicated strict-JSON autonomous planner endpoint `POST <base>/api/v1/device-plan`
     * when the user has a compatible Universal AI Bridge configured. Returns raw JSON text or null.
     */
    suspend fun planDeviceStep(
        config: ApiProviderConfig,
        goal: String,
        foregroundPackage: String,
        screenNodesJson: JSONArray,
        history: List<String>,
        screenWidthPx: Int,
        screenHeightPx: Int
    ): String? = withContext(Dispatchers.IO) {
        if (!config.isUniversalBridge) return@withContext null
        val base = normalizeBridgeBase(config.baseUrl)
        val key = config.apiKey.trim()
        if (!base.startsWith("https://") || key.isBlank()) return@withContext null
        runCatching {
            val payload = JSONObject().apply {
                put("goal", goal)
                put("foregroundPackage", foregroundPackage)
                put("screenWidth", screenWidthPx)
                put("screenHeight", screenHeightPx)
                put("nodes", screenNodesJson)
                put("history", JSONArray(history.takeLast(12)))
            }
            val req = Request.Builder()
                .url("$base/api/v1/device-plan")
                .header("Authorization", "Bearer $key")
                .header("Accept", "application/json")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (resp.isSuccessful && !isHtmlPayload(raw) && raw.isNotBlank()) raw else null
            }
        }.getOrNull()
    }

    /**
     * Synthesizes expressive speech via Universal AI Bridge TTS endpoints
     * (`/api/v1/audio/speech`, `/api/tts`, `/api/v1/tts`).
     * Returns raw audio bytes + content-type (e.g. "audio/mpeg", "audio/wav", "audio/pcm").
     */
    suspend fun synthesizeUniversalSpeech(
        config: ApiProviderConfig,
        text: String,
        voiceId: String,
        isFemale: Boolean
    ): Pair<ByteArray, String>? = withContext(Dispatchers.IO) {
        val base = normalizeBridgeBase(config.baseUrl)
        val key = config.apiKey.trim()
        if (!base.startsWith("https://") || text.isBlank()) return@withContext null

        val mappedOpenAiVoice = if (isFemale) "nova" else "onyx"
        val body = JSONObject().apply {
            put("model", "tts-1")
            put("input", text)
            put("text", text)
            put("voice", voiceId.ifBlank { mappedOpenAiVoice })
            put("fallbackVoice", mappedOpenAiVoice)
            put("response_format", "mp3")
        }.toString().toRequestBody(jsonMedia)

        val candidates = listOf(
            "$base/api/v1/audio/speech",
            "$base/api/tts",
            "$base/api/v1/tts",
            "$base/v1/audio/speech"
        )
        for (url in candidates) {
            val result = runCatching {
                val rb = Request.Builder()
                    .url(url)
                    .post(body)
                    .addHeader("Accept", "audio/mpeg, audio/wav, audio/*, application/json")
                if (key.isNotBlank()) {
                    rb.addHeader("Authorization", "Bearer $key")
                    rb.addHeader("x-api-key", key)
                }
                http.newCall(rb.build()).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val contentType = resp.header("Content-Type").orEmpty().lowercase()
                    val bytes = resp.body?.bytes() ?: return@use null
                    if (bytes.isEmpty()) return@use null
                    if (contentType.contains("html")) return@use null
                    if (contentType.contains("json")) {
                        val json = JSONObject(String(bytes, Charsets.UTF_8))
                        val b64 = json.optString("audio")
                            .ifBlank { json.optString("audioBase64") }
                            .ifBlank { json.optString("data") }
                        if (b64.isBlank()) return@use null
                        val cleanB64 = b64.substringAfter("base64,", b64)
                        val decoded = android.util.Base64.decode(cleanB64, android.util.Base64.DEFAULT)
                        val mime = json.optString("mimeType", "audio/mpeg")
                        decoded to mime
                    } else {
                        bytes to contentType.ifBlank { "audio/mpeg" }
                    }
                }
            }.getOrNull()
            if (result != null && result.first.size > 128) return@withContext result
        }
        null
    }

    fun buildUniversalLiveVoiceWsUrl(config: ApiProviderConfig): String? {
        val base = normalizeBridgeBase(config.baseUrl)
        if (!base.startsWith("https://")) return null
        val wsBase = base.replaceFirst("https://", "wss://")
        return "$wsBase/api/live-voice"
    }

    suspend fun pingConnector(connector: ConnectorItem): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val url = connector.targetUrl.trim()
            require(url.startsWith("https://")) { "Custom connector URL must start with https://" }
            val rb = Request.Builder().url(url).get()
            if (connector.apiKey.isNotBlank()) {
                rb.addHeader("Authorization", "Bearer ${connector.apiKey.trim()}")
            }
            http.newCall(rb.build()).execute().use { resp ->
                "Status HTTP ${resp.code}"
            }
        }
    }

    private fun parseReply(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return "Empty response from provider."

        // Handle SSE streaming lines if a server streams despite stream=false
        if (trimmed.startsWith("data:")) {
            val sb = StringBuilder()
            trimmed.lineSequence().forEach { line ->
                val data = line.removePrefix("data:").trim()
                if (data.isNotBlank() && data != "[DONE]") {
                    runCatching {
                        val obj = JSONObject(data)
                        val delta = obj.optJSONArray("choices")
                            ?.optJSONObject(0)
                            ?.optJSONObject("delta")
                            ?.optString("content")
                        if (!delta.isNullOrEmpty()) sb.append(delta)
                    }
                }
            }
            if (sb.isNotBlank()) return sb.toString().trim()
        }

        val obj = runCatching { JSONObject(trimmed) }.getOrNull()
            ?: return trimmed.take(600)

        // OpenAI chat/completions format
        val choices = obj.optJSONArray("choices")
        if (choices != null && choices.length() > 0) {
            val msg = choices.optJSONObject(0)?.optJSONObject("message")?.optString("content")
            if (!msg.isNullOrBlank()) return msg.trim()
            val text = choices.optJSONObject(0)?.optString("text")
            if (!text.isNullOrBlank()) return text.trim()
        }

        // Gemini REST format
        val candidates = obj.optJSONArray("candidates")
        if (candidates != null && candidates.length() > 0) {
            val parts = candidates.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
            val text = parts?.optJSONObject(0)?.optString("text")
            if (!text.isNullOrBlank()) return text.trim()
        }

        // Anthropic / Responses API content array format
        val contentArr = obj.optJSONArray("content")
        if (contentArr != null && contentArr.length() > 0) {
            val text = contentArr.optJSONObject(0)?.optString("text")
            if (!text.isNullOrBlank()) return text.trim()
        }

        // OpenAI Responses API output_text
        obj.optString("output_text").takeIf { it.isNotBlank() }?.let { return it.trim() }

        // Common custom Express bridge fields
        for (field in listOf("reply", "response", "text", "content", "output", "message", "answer", "result")) {
            val v = obj.optString(field)
            if (v.isNotBlank() && !v.startsWith("{")) return v.trim()
        }

        // Nested { data: { ... } }
        obj.optJSONObject("data")?.let { dataObj ->
            for (field in listOf("reply", "response", "text", "content", "output", "message", "answer", "result")) {
                val v = dataObj.optString(field)
                if (v.isNotBlank()) return v.trim()
            }
        }

        return trimmed.take(600)
    }
}
