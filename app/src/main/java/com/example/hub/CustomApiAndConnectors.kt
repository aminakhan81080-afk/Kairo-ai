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

    companion object {
        const val BUILTIN_GEMINI_ID = "builtin_gemini"
        const val UNIVERSAL_BRIDGE_ID = "universal_bridge"
        private const val PREFS = "kairo_custom_api_prefs"
        private const val KEY_ACTIVE_PROVIDER = "active_provider_id"
        private const val KEY_PROVIDERS = "providers_json"
        private const val KEY_CONNECTORS = "connectors_json"
        private const val KEY_VOICE_ID = "selected_voice_id"
    }
}

object CustomApiClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    suspend fun sendChat(
        config: ApiProviderConfig,
        systemPrompt: String,
        userPrompt: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val base = config.baseUrl.trim().trimEnd('/')
            require(base.startsWith("https://")) { "Base URL must start with https://" }

            val endpoint = when {
                base.endsWith("/chat/completions") || base.endsWith("/api/chat") -> base
                config.isUniversalBridge -> "$base/v1/chat/completions"
                else -> "$base/chat/completions"
            }

            val messages = JSONArray().apply {
                if (systemPrompt.isNotBlank()) {
                    put(JSONObject().put("role", "system").put("content", systemPrompt))
                }
                put(JSONObject().put("role", "user").put("content", userPrompt))
            }

            val bodyJson = JSONObject().apply {
                put("model", config.model.ifBlank { "gpt-4o-mini" })
                put("messages", messages)
                if (config.isUniversalBridge) {
                    put("prompt", userPrompt)
                }
            }

            val reqBuilder = Request.Builder()
                .url(endpoint)
                .post(bodyJson.toString().toRequestBody(jsonMedia))
                .addHeader("Accept", "application/json")
            if (config.apiKey.isNotBlank()) {
                val key = config.apiKey.trim()
                reqBuilder.addHeader("Authorization", "Bearer $key")
                if (config.isUniversalBridge) {
                    reqBuilder.addHeader("x-api-key", key)
                }
            }

            http.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    error("HTTP ${resp.code}: ${raw.take(180)}")
                }
                parseReply(raw)
            }
        }
    }

    suspend fun testConnection(config: ApiProviderConfig): Result<String> {
        if (config.isBuiltinGemini) return Result.success("Built-in Gemini ready (no API key needed)")
        return sendChat(config, "Reply briefly.", "Say OK").map { reply ->
            "Connected! Reply: ${reply.take(60)}"
        }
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
        val obj = JSONObject(raw)
        val choices = obj.optJSONArray("choices")
        if (choices != null && choices.length() > 0) {
            val msg = choices.optJSONObject(0)?.optJSONObject("message")?.optString("content")
            if (!msg.isNullOrBlank()) return msg.trim()
            val text = choices.optJSONObject(0)?.optString("text")
            if (!text.isNullOrBlank()) return text.trim()
        }
        for (field in listOf("reply", "response", "text", "content", "output", "message")) {
            val v = obj.optString(field)
            if (v.isNotBlank()) return v.trim()
        }
        return raw.take(600).ifBlank { "Empty response from provider." }
    }
}
