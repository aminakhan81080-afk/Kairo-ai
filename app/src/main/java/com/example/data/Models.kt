package com.example.data

import android.graphics.Bitmap
import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class SoulTone(val label: String, val promptHint: String) {
    WARM("Warm", "Speak warmly like a brilliant, supportive best friend and co-pilot."),
    CARING("Caring", "Speak with deep genuine care, affection, and fikar (check in softly, comfort when stressed, encourage warmly in natural Hinglish/English)."),
    TACTICAL("Tactical", "Speak crisply, strategically, and concisely like an elite operations commander."),
    HYPE("Hype", "Speak energetically with bold creator momentum and excitement."),
    CALM("Calm", "Speak serenely, reassuringly, and thoughtfully with steady clarity.")
}

enum class SoulLanguage(val label: String, val promptHint: String) {
    HINGLISH("Hinglish", "Reply naturally in crisp Hinglish (Hindi written in Roman letters mixed naturally with English)."),
    ENGLISH("English", "Reply in crisp, modern English."),
    HINDI("Hindi", "Reply naturally in clear Hindi."),
    BILINGUAL("Auto Mix", "Match whichever language the user writes or speaks (English, Hindi, or Hinglish).")
}

enum class MemoryCategory(val label: String) {
    FACT("Fact"),
    PREFERENCE("Preference"),
    GOAL("Goal"),
    RULE("Rule"),
    WORKFLOW("Workflow")
}

enum class RiskLevel(val label: String) {
    SAFE("Safe"),
    CAUTION("Caution"),
    HIGH("High Risk"),
    CRITICAL("Critical")
}

enum class AvatarState(val badge: String) {
    IDLE("STANDBY"),
    LISTENING("LISTENING"),
    THINKING("NEURAL SYNC"),
    SPEAKING("SPEAKING"),
    PILOTING("AUTOPILOT"),
    ALERT("GUARDIAN ALERT")
}

@Keep
@IgnoreExtraProperties
data class SoulProfile(
    val assistantName: String = "Kairo",
    val tone: String = SoulTone.TACTICAL.name,
    val language: String = SoulLanguage.HINGLISH.name,
    val systemPrompt: String = "Be an extraordinary multimodal AI co-pilot combining voice presence, defensive cyber-safety, creator automation, and personal emergency readiness.",
    val voiceEnabled: Boolean = true,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedTone(): SoulTone =
        SoulTone.entries.firstOrNull { it.name == tone } ?: SoulTone.TACTICAL

    fun resolvedLanguage(): SoulLanguage =
        SoulLanguage.entries.firstOrNull { it.name == language } ?: SoulLanguage.HINGLISH
}

@Keep
@IgnoreExtraProperties
data class MemoryItem(
    @DocumentId val id: String = "",
    val title: String = "",
    val content: String = "",
    val category: String = MemoryCategory.FACT.name,
    val pinned: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedCategory(): MemoryCategory =
        MemoryCategory.entries.firstOrNull { it.name == category } ?: MemoryCategory.FACT
}

@Keep
@IgnoreExtraProperties
data class ContentCampaign(
    @DocumentId val id: String = "",
    val topic: String = "",
    val title: String = "",
    val hook: String = "",
    val description: String = "",
    val tags: List<String> = emptyList(),
    val hashtags: List<String> = emptyList(),
    val scriptOutline: List<String> = emptyList(),
    val commentReply: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class GuardianConfig(
    val triggerPhrase: String = "Help kairo",
    val contactName: String = "",
    val contactPhone: String = "",
    val autoSpeakAlert: Boolean = true,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ThreatScan(
    @DocumentId val id: String = "",
    val inputSummary: String = "",
    val riskLevel: String = RiskLevel.SAFE.name,
    val threatScore: Int = 0,
    val category: String = "",
    val verdict: String = "",
    val redFlags: List<String> = emptyList(),
    val safeSteps: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun resolvedRiskLevel(): RiskLevel =
        RiskLevel.entries.firstOrNull { it.name == riskLevel } ?: RiskLevel.SAFE
}

data class ChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val isStreaming: Boolean = false,
    val imagePreview: Bitmap? = null,
    val timestampMs: Long = System.currentTimeMillis()
)

data class PilotActionLog(
    val id: String,
    val action: String,
    val detail: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class DeviceTelemetry(
    val batteryPercent: Int = 0,
    val isCharging: Boolean = false,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracyMeters: Float? = null,
    val locationTimestampMs: Long? = null,
    val locationStatus: String = "Tap Locate to fetch live GPS"
) {
    val mapsUrl: String?
        get() = if (latitude != null && longitude != null) {
            "https://maps.google.com/?q=$latitude,$longitude"
        } else null
}

sealed interface DataUiState<out T> {
    data object Loading : DataUiState<Nothing>
    data class Success<T>(val data: T) : DataUiState<T>
    data class Error(val message: String) : DataUiState<Nothing>
}
