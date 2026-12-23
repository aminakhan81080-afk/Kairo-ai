package com.example.ui.viewmodel

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AvatarState
import com.example.data.ChatMessage
import com.example.data.ContentCampaign
import com.example.data.DataUiState
import com.example.data.DeviceTelemetry
import com.example.data.GuardianConfig
import com.example.data.MemoryCategory
import com.example.data.MemoryItem
import com.example.data.OmniAiEngine
import com.example.data.OmniRepository
import com.example.data.PilotActionLog
import com.example.data.SoulProfile
import com.example.data.ThreatScan
import com.example.hub.CustomApiClient
import com.example.hub.CustomApiStore
import com.example.voice.KairoVoiceOption
import com.example.voice.voiceOptionById
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.content
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

private const val TAG = "OmniViewModel"

class OmniViewModel(
    private val repository: OmniRepository,
    private val apiStore: CustomApiStore? = null,
    private val aiEngine: OmniAiEngine = OmniAiEngine()
) : ViewModel() {

    private fun <T> Flow<T>.toDataUiState(fallbackMsg: String): StateFlow<DataUiState<T>> =
        map<T, DataUiState<T>> { DataUiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                emit(DataUiState.Error(root.message ?: fallbackMsg))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = DataUiState.Loading
            )

    val soulState: StateFlow<DataUiState<SoulProfile>> =
        repository.observeSoul().toDataUiState("Failed to load Soul persona.")

    val memoriesState: StateFlow<DataUiState<List<MemoryItem>>> =
        repository.observeMemories().toDataUiState("Failed to load Remember Vault.")

    val campaignsState: StateFlow<DataUiState<List<ContentCampaign>>> =
        repository.observeCampaigns().toDataUiState("Failed to load campaigns.")

    val guardianConfigState: StateFlow<DataUiState<GuardianConfig>> =
        repository.observeGuardianConfig().toDataUiState("Failed to load Guardian config.")

    val threatsState: StateFlow<DataUiState<List<ThreatScan>>> =
        repository.observeThreatScans().toDataUiState("Failed to load threat logs.")

    // --- LIVE AVATAR & CHAT STATE ---
    private val _avatarState = MutableStateFlow(AvatarState.IDLE)
    val avatarState: StateFlow<AvatarState> = _avatarState.asStateFlow()

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    private val _selectedVoice = MutableStateFlow(
        voiceOptionById(apiStore?.loadSelectedVoiceId() ?: "Aoede")
    )
    val selectedVoice: StateFlow<KairoVoiceOption> = _selectedVoice.asStateFlow()

    private val _activeProviderName = MutableStateFlow(
        apiStore?.activeProvider()?.name ?: "Gemini Core"
    )
    val activeProviderName: StateFlow<String> = _activeProviderName.asStateFlow()

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _chatError = MutableStateFlow<String?>(null)
    val chatError: StateFlow<String?> = _chatError.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val aiHistory = mutableListOf<Content>()
    private var chatJob: Job? = null

    // --- BROWSER PILOT & CONTENT STUDIO ---
    private val _pilotUrl = MutableStateFlow("https://en.m.wikipedia.org/wiki/Artificial_intelligence")
    val pilotUrl: StateFlow<String> = _pilotUrl.asStateFlow()

    private val _pilotPageTitle = MutableStateFlow("")
    val pilotPageTitle: StateFlow<String> = _pilotPageTitle.asStateFlow()

    private val _pilotWorking = MutableStateFlow(false)
    val pilotWorking: StateFlow<Boolean> = _pilotWorking.asStateFlow()

    private val _pilotTakeControl = MutableStateFlow(true)
    val pilotTakeControl: StateFlow<Boolean> = _pilotTakeControl.asStateFlow()

    private val _pilotStatusText = MutableStateFlow("Ready — load a page or run Auto-Audit")
    val pilotStatusText: StateFlow<String> = _pilotStatusText.asStateFlow()

    private val _pilotAnalysis = MutableStateFlow<String?>(null)
    val pilotAnalysis: StateFlow<String?> = _pilotAnalysis.asStateFlow()

    private val _pilotLogs = MutableStateFlow<List<PilotActionLog>>(emptyList())
    val pilotLogs: StateFlow<List<PilotActionLog>> = _pilotLogs.asStateFlow()

    private val _campaignLoading = MutableStateFlow(false)
    val campaignLoading: StateFlow<Boolean> = _campaignLoading.asStateFlow()

    private val _generatedCampaign = MutableStateFlow<ContentCampaign?>(null)
    val generatedCampaign: StateFlow<ContentCampaign?> = _generatedCampaign.asStateFlow()

    private val _pilotError = MutableStateFlow<String?>(null)
    val pilotError: StateFlow<String?> = _pilotError.asStateFlow()

    private var pilotJob: Job? = null

    // --- GUARDIAN & DEFENSIVE SHIELD ---
    private val _telemetry = MutableStateFlow(DeviceTelemetry())
    val telemetry: StateFlow<DeviceTelemetry> = _telemetry.asStateFlow()

    private val _sirenActive = MutableStateFlow(false)
    val sirenActive: StateFlow<Boolean> = _sirenActive.asStateFlow()

    private val _emergencyAlertDraft = MutableStateFlow<String?>(null)
    val emergencyAlertDraft: StateFlow<String?> = _emergencyAlertDraft.asStateFlow()

    private val _threatLoading = MutableStateFlow(false)
    val threatLoading: StateFlow<Boolean> = _threatLoading.asStateFlow()

    private val _latestThreat = MutableStateFlow<ThreatScan?>(null)
    val latestThreat: StateFlow<ThreatScan?> = _latestThreat.asStateFlow()

    private val _threatError = MutableStateFlow<String?>(null)
    val threatError: StateFlow<String?> = _threatError.asStateFlow()

    private fun currentSoul(): SoulProfile =
        (soulState.value as? DataUiState.Success)?.data ?: SoulProfile()

    private fun currentMemories(): List<MemoryItem> =
        (memoriesState.value as? DataUiState.Success)?.data ?: emptyList()

    private fun currentGuardian(): GuardianConfig =
        (guardianConfigState.value as? DataUiState.Success)?.data ?: GuardianConfig()

    fun clearStatusBanner() {
        _statusBanner.value = null
    }

    fun setListening(active: Boolean) {
        _isListening.value = active
        syncAvatarState()
    }

    fun setSpeaking(active: Boolean) {
        _isSpeaking.value = active
        if (!active) _audioLevel.value = 0f
        syncAvatarState()
    }

    fun setAudioLevel(level: Float) {
        _audioLevel.value = level.coerceIn(0f, 1f)
    }

    fun setSelectedVoice(voice: KairoVoiceOption) {
        _selectedVoice.value = voice
        apiStore?.saveSelectedVoiceId(voice.id)
    }

    fun refreshActiveProvider() {
        _activeProviderName.value = apiStore?.activeProvider()?.name ?: "Gemini Core"
    }

    fun setSirenActive(active: Boolean) {
        _sirenActive.value = active
        syncAvatarState()
    }

    private fun syncAvatarState() {
        _avatarState.value = when {
            _sirenActive.value -> AvatarState.ALERT
            _isListening.value -> AvatarState.LISTENING
            _isSpeaking.value -> AvatarState.SPEAKING
            _pilotWorking.value || _campaignLoading.value -> AvatarState.PILOTING
            chatJob?.isActive == true || _threatLoading.value -> AvatarState.THINKING
            else -> AvatarState.IDLE
        }
    }

    var universalTaskPlanner: (suspend (String) -> String?)? = null

    suspend fun planActionJson(plannerSystemPrompt: String, userPrompt: String): String =
        runCatching { aiEngine.generateQuickActionPlan(plannerSystemPrompt, userPrompt) }
            .onFailure { Log.e(TAG, "planActionJson failed: ${it.message}", it) }
            .getOrDefault("")

    fun sendChatMessage(
        prompt: String,
        image: Bitmap? = null,
        onRunDeviceCommand: ((String) -> String?)? = null,
        onSpeakReply: (String) -> Unit
    ) {
        val trimmed = prompt.trim()
        if (trimmed.isBlank() && image == null) return

        // Check if user typed their Help-Omni trigger directly in chat!
        val trigger = currentGuardian().triggerPhrase.trim()
        if (trigger.isNotBlank() && trimmed.contains(trigger, ignoreCase = true)) {
            triggerEmergencyAlertDraft(onSpeak = onSpeakReply)
        }

        // Route compound multi-app commands straight to KairoAutonomousTaskRunner; otherwise try instant fast-path first
        val isMultiTask = image == null &&
            com.example.hub.MultiAppTaskSplitter.splitIntoIndependentSubTasks(trimmed).size > 1
        val localOutcomeNote = if (image == null && !isMultiTask && onRunDeviceCommand != null) {
            onRunDeviceCommand(trimmed)
        } else null

        _chatError.value = null
        val userMsg = ChatMessage(
            id = UUID.randomUUID().toString(),
            isUser = true,
            text = trimmed.ifBlank { "Analyze attached image" },
            imagePreview = image
        )
        val assistantMsgId = UUID.randomUUID().toString()
        val placeholder = ChatMessage(
            id = assistantMsgId,
            isUser = false,
            text = "",
            isStreaming = true
        )
        _messages.value = _messages.value + userMsg + placeholder

        chatJob?.cancel()
        chatJob = viewModelScope.launch {
            syncAvatarState()
            try {
                val soul = currentSoul()
                val memories = currentMemories()
                val persona = _selectedVoice.value
                val activeProvider = apiStore?.activeProvider()
                if (activeProvider != null) {
                    _activeProviderName.value = activeProvider.name
                }
                val finalOutcomeNote = localOutcomeNote ?: if (
                    image == null &&
                    universalTaskPlanner != null &&
                    (isMultiTask || com.example.hub.KairoUniversalTaskEngine.looksActionOriented(trimmed))
                ) {
                    runCatching { universalTaskPlanner?.invoke(trimmed) }.getOrNull()
                } else {
                    null
                }
                val promptForModel = if (!finalOutcomeNote.isNullOrBlank()) {
                    "User asked: \"$trimmed\".\nReal Android device result: $finalOutcomeNote.\nRespond naturally in 1-2 short sentences matching your exact persona & gender grammar. Report ONLY this real result honestly (never pretend an action worked if the result says OFF/unavailable/not found/stopped)."
                } else trimmed
                val reply = if (activeProvider != null && !activeProvider.isBuiltinGemini && image == null) {
                    val sysPrompt = aiEngine.composeSystemPrompt(soul, memories, persona.personaPrompt, persona.genderGrammarRule)
                    CustomApiClient.sendChat(activeProvider, sysPrompt, promptForModel, apiStore).getOrThrow()
                } else {
                    aiEngine.streamChatReply(
                        soul = soul,
                        memories = memories,
                        history = aiHistory.toList(),
                        userPrompt = promptForModel,
                        image = image,
                        personaHint = persona.personaPrompt,
                        genderRule = persona.genderGrammarRule,
                        onChunk = { accumulated ->
                            _messages.value = _messages.value.map { msg ->
                                if (msg.id == assistantMsgId) {
                                    msg.copy(text = accumulated, isStreaming = true)
                                } else msg
                            }
                        }
                    )
                }
                if (reply.isNotBlank()) {
                    _messages.value = _messages.value.map { msg ->
                        if (msg.id == assistantMsgId) {
                            msg.copy(text = reply, isStreaming = false)
                        } else msg
                    }
                    if (image == null) {
                        aiHistory.add(content("user") { text(trimmed) })
                        aiHistory.add(content("model") { text(reply) })
                        if (aiHistory.size > 24) {
                            aiHistory.removeAt(0)
                            aiHistory.removeAt(0)
                        }
                    }
                    if (soul.voiceEnabled) {
                        onSpeakReply(reply)
                    }
                } else {
                    _messages.value = _messages.value.filterNot { it.id == assistantMsgId }
                    _chatError.value = "Empty response from Kairo AI core."
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Chat timed out", e)
                _messages.value = _messages.value.filterNot { it.id == assistantMsgId }
                _chatError.value = "Response timed out. Please try again."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Chat failed", e)
                _messages.value = _messages.value.filterNot { it.id == assistantMsgId }
                _chatError.value = e.localizedMessage ?: "AI core error. Please check connection."
            } finally {
                chatJob = null
                syncAvatarState()
            }
        }
    }

    fun clearChat() {
        chatJob?.cancel()
        aiHistory.clear()
        _messages.value = emptyList()
        _chatError.value = null
        syncAvatarState()
    }

    fun appendLiveVoiceTurn(userText: String, aiText: String) {
        val u = userText.trim()
        val a = aiText.trim()
        val additions = mutableListOf<ChatMessage>()
        if (u.isNotBlank()) {
            additions += ChatMessage(
                id = UUID.randomUUID().toString(),
                isUser = true,
                text = u
            )
            aiHistory.add(content("user") { text(u) })
        }
        if (a.isNotBlank()) {
            additions += ChatMessage(
                id = UUID.randomUUID().toString(),
                isUser = false,
                text = a,
                isStreaming = false
            )
            aiHistory.add(content("model") { text(a) })
        }
        if (additions.isNotEmpty()) {
            _messages.value = _messages.value + additions
            while (aiHistory.size > 24) {
                aiHistory.removeAt(0)
            }
        }
    }

    fun recentChatSummary(): String = _messages.value
        .takeLast(6)
        .joinToString("\n") { msg ->
            "${if (msg.isUser) "User" else "Kairo"}: ${msg.text.take(180)}"
        }

    fun buildLiveSystemPrompt(): String {
        val soul = currentSoul()
        val persona = _selectedVoice.value
        val memories = currentMemories().take(8).joinToString("; ") { "${it.title}: ${it.content.take(90)}" }
        return buildString {
            appendLine(persona.genderGrammarRule)
            appendLine("You are ${persona.displayName} (inside ${soul.assistantName}), tone: ${soul.resolvedTone().label}, preferred language: ${soul.resolvedLanguage().label}.")
            appendLine(persona.personaPrompt)
            appendLine(soul.systemPrompt)
            if (memories.isNotBlank()) {
                appendLine("Known Vault facts: $memories")
            }
            appendLine(persona.genderGrammarRule)
        }
    }

    // --- PILOT ACTIONS ---
    fun updatePilotUrl(url: String) {
        val cleaned = url.trim()
        if (cleaned.isBlank()) return
        val normalized = if (cleaned.startsWith("http://") || cleaned.startsWith("https://")) {
            cleaned
        } else {
            "https://$cleaned"
        }
        _pilotUrl.value = normalized
        addPilotLog("NAVIGATE", normalized)
    }

    fun updatePilotPageMeta(url: String, title: String) {
        _pilotUrl.value = url
        _pilotPageTitle.value = title
    }

    fun setPilotTakeControl(manual: Boolean) {
        _pilotTakeControl.value = manual
        if (manual) {
            _pilotWorking.value = false
            _pilotStatusText.value = "You have manual control of the browser"
            addPilotLog("CONTROL", "User took control")
        } else {
            _pilotStatusText.value = "Pilot HUD armed — ready to inspect"
        }
        syncAvatarState()
    }

    fun stopPilot() {
        pilotJob?.cancel()
        _pilotWorking.value = false
        _pilotTakeControl.value = true
        _pilotStatusText.value = "Stopped by user"
        addPilotLog("STOP", "Pilot sequence halted")
        syncAvatarState()
    }

    fun addPilotLog(action: String, detail: String) {
        val entry = PilotActionLog(
            id = UUID.randomUUID().toString(),
            action = action,
            detail = detail
        )
        _pilotLogs.value = (listOf(entry) + _pilotLogs.value).take(20)
    }

    fun analyzeCurrentPage(url: String, title: String, snippet: String, goal: String) {
        _pilotError.value = null
        _pilotWorking.value = true
        _pilotTakeControl.value = false
        _pilotStatusText.value = "Working... inspecting ${url.removePrefix("https://").take(28)}"
        addPilotLog("INSPECT", "Captured ${snippet.length} chars from ${title.ifBlank { url }}")
        pilotJob?.cancel()
        pilotJob = viewModelScope.launch {
            syncAvatarState()
            try {
                val report = aiEngine.analyzeWebPage(
                    url = url,
                    title = title,
                    extractedSnippet = snippet,
                    goal = goal,
                    language = currentSoul().resolvedLanguage()
                )
                _pilotAnalysis.value = report
                _pilotStatusText.value = "Audit complete — tap Take Control to act"
                addPilotLog("REPORT", "AI strategy report generated")
            } catch (e: TimeoutCancellationException) {
                _pilotError.value = "Page audit timed out."
                _pilotStatusText.value = "Timed out"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Page analysis failed", e)
                _pilotError.value = e.localizedMessage ?: "Audit failed."
                _pilotStatusText.value = "Audit failed"
            } finally {
                _pilotWorking.value = false
                syncAvatarState()
            }
        }
    }

    fun generateContentCampaign(topic: String) {
        val clean = topic.trim()
        if (clean.isBlank()) {
            _pilotError.value = "Enter a video or post topic first."
            return
        }
        _pilotError.value = null
        _campaignLoading.value = true
        addPilotLog("STUDIO", "Drafting campaign: $clean")
        viewModelScope.launch {
            syncAvatarState()
            try {
                val campaign = aiEngine.generateCampaign(
                    topic = clean,
                    language = currentSoul().resolvedLanguage()
                )
                _generatedCampaign.value = campaign
                repository.saveCampaign(campaign).onSuccess {
                    _statusBanner.value = "Campaign saved to Vault"
                }
                addPilotLog("PUBLISHED_DRAFT", campaign.title)
            } catch (e: TimeoutCancellationException) {
                _pilotError.value = "Campaign generation timed out."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Campaign generation failed", e)
                _pilotError.value = e.localizedMessage ?: "Failed to generate campaign."
            } finally {
                _campaignLoading.value = false
                syncAvatarState()
            }
        }
    }

    fun deleteCampaign(id: String) {
        viewModelScope.launch {
            repository.deleteCampaign(id).onFailure {
                _statusBanner.value = it.localizedMessage ?: "Delete failed"
            }
        }
    }

    // --- GUARDIAN & THREAT SHIELD ---
    fun updateTelemetry(t: DeviceTelemetry) {
        _telemetry.value = t
    }

    fun saveGuardianConfig(config: GuardianConfig) {
        viewModelScope.launch {
            repository.saveGuardianConfig(config)
                .onSuccess { _statusBanner.value = "Guardian profile saved" }
                .onFailure { _statusBanner.value = it.localizedMessage ?: "Save failed" }
        }
    }

    fun triggerEmergencyAlertDraft(onSpeak: ((String) -> Unit)? = null) {
        val t = _telemetry.value
        val cfg = currentGuardian()
        val locLine = t.mapsUrl ?: "Location unavailable (enable GPS & tap Locate)"
        val chargingTag = if (t.isCharging) "Charging" else "Battery"
        val alert = buildString {
            appendLine("🚨 KAIRO EMERGENCY ALERT 🚨")
            appendLine("Trigger: ${cfg.triggerPhrase}")
            appendLine("$chargingTag: ${t.batteryPercent}%")
            appendLine("Live Location: $locLine")
            if (t.accuracyMeters != null) {
                appendLine("Accuracy: ±${t.accuracyMeters.toInt()}m")
            }
        }.trim()
        _emergencyAlertDraft.value = alert
        if (cfg.autoSpeakAlert) {
            onSpeak?.invoke("Emergency alert prepared. Battery at ${t.batteryPercent} percent.")
        }
    }

    fun clearEmergencyDraft() {
        _emergencyAlertDraft.value = null
    }

    fun analyzeThreat(text: String, screenshot: Bitmap?) {
        if (text.isBlank() && screenshot == null) {
            _threatError.value = "Paste a suspicious message/URL or attach a screenshot."
            return
        }
        _threatError.value = null
        _threatLoading.value = true
        viewModelScope.launch {
            syncAvatarState()
            try {
                val scan = aiEngine.analyzeThreat(
                    suspiciousText = text,
                    screenshot = screenshot,
                    language = currentSoul().resolvedLanguage()
                )
                _latestThreat.value = scan
                repository.saveThreatScan(scan).onSuccess {
                    _statusBanner.value = "Scan logged to Guardian Vault"
                }
            } catch (e: TimeoutCancellationException) {
                _threatError.value = "Security scan timed out. Try again."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Threat scan failed", e)
                _threatError.value = e.localizedMessage ?: "Security scan failed."
            } finally {
                _threatLoading.value = false
                syncAvatarState()
            }
        }
    }

    fun deleteThreat(id: String) {
        viewModelScope.launch {
            repository.deleteThreatScan(id)
        }
    }

    // --- SOUL & REMEMBER VAULT ---
    fun saveSoul(profile: SoulProfile) {
        viewModelScope.launch {
            repository.saveSoul(profile)
                .onSuccess { _statusBanner.value = "Soul persona synced" }
                .onFailure { _statusBanner.value = it.localizedMessage ?: "Failed to save Soul" }
        }
    }

    fun addMemory(title: String, content: String, category: MemoryCategory, pinned: Boolean) {
        viewModelScope.launch {
            repository.addMemory(title, content, category, pinned)
                .onSuccess { _statusBanner.value = "Saved to Remember Vault" }
                .onFailure { _statusBanner.value = it.localizedMessage ?: "Failed to save memory" }
        }
    }

    fun toggleMemoryPin(id: String, currentPinned: Boolean) {
        viewModelScope.launch {
            repository.toggleMemoryPin(id, !currentPinned)
        }
    }

    fun deleteMemory(id: String) {
        viewModelScope.launch {
            repository.deleteMemory(id)
        }
    }
}
