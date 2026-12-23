package com.example.hub

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

private const val VM_TAG = "HubViewModel"

class HubViewModel(
    private val store: HubLocalStore,
    private val aiEngine: HubAiEngine = HubAiEngine()
) : ViewModel() {

    private val _selectedTab = MutableStateFlow(HubTab.DEVICE)
    val selectedTab: StateFlow<HubTab> = _selectedTab.asStateFlow()

    private val _hubNotice = MutableStateFlow<String?>(null)
    val hubNotice: StateFlow<String?> = _hubNotice.asStateFlow()

    // --- ARENA STATE ---
    private val _arenaPrompt = MutableStateFlow("")
    val arenaPrompt: StateFlow<String> = _arenaPrompt.asStateFlow()

    private val _arenaStrategy = MutableStateFlow(ThinkingStrategy.FIRST_PRINCIPLES)
    val arenaStrategy: StateFlow<ThinkingStrategy> = _arenaStrategy.asStateFlow()

    private val _arenaBlindMode = MutableStateFlow(true)
    val arenaBlindMode: StateFlow<Boolean> = _arenaBlindMode.asStateFlow()

    private val _arenaResults = MutableStateFlow<List<ArenaParticipantResult>>(emptyList())
    val arenaResults: StateFlow<List<ArenaParticipantResult>> = _arenaResults.asStateFlow()

    private val _arenaVotedSlot = MutableStateFlow<String?>(null)
    val arenaVotedSlot: StateFlow<String?> = _arenaVotedSlot.asStateFlow()

    private val _arenaRunning = MutableStateFlow(false)
    val arenaRunning: StateFlow<Boolean> = _arenaRunning.asStateFlow()

    private val _arenaSynthesis = MutableStateFlow<String?>(null)
    val arenaSynthesis: StateFlow<String?> = _arenaSynthesis.asStateFlow()

    private val _arenaSynthesizing = MutableStateFlow(false)
    val arenaSynthesizing: StateFlow<Boolean> = _arenaSynthesizing.asStateFlow()

    private val _arenaWins = MutableStateFlow(store.loadArenaWins())
    val arenaWins: StateFlow<Map<String, Int>> = _arenaWins.asStateFlow()

    private var arenaJob: Job? = null

    // --- STUDIO STATE (Code Forge + Brain + Workflows) ---
    private val _codeLanguage = MutableStateFlow("Kotlin")
    val codeLanguage: StateFlow<String> = _codeLanguage.asStateFlow()

    private val _codeMode = MutableStateFlow("Generate")
    val codeMode: StateFlow<String> = _codeMode.asStateFlow()

    private val _codeOutput = MutableStateFlow("")
    val codeOutput: StateFlow<String> = _codeOutput.asStateFlow()

    private val _codeLoading = MutableStateFlow(false)
    val codeLoading: StateFlow<Boolean> = _codeLoading.asStateFlow()

    private val _brainPlan = MutableStateFlow(store.loadBrainPlan())
    val brainPlan: StateFlow<BrainPlan?> = _brainPlan.asStateFlow()

    private val _brainLoading = MutableStateFlow(false)
    val brainLoading: StateFlow<Boolean> = _brainLoading.asStateFlow()

    private val _workflowOutput = MutableStateFlow("")
    val workflowOutput: StateFlow<String> = _workflowOutput.asStateFlow()

    private val _workflowLoading = MutableStateFlow(false)
    val workflowLoading: StateFlow<Boolean> = _workflowLoading.asStateFlow()

    private val _activeWorkflowName = MutableStateFlow("")
    val activeWorkflowName: StateFlow<String> = _activeWorkflowName.asStateFlow()

    // --- DEVICE & EXPENSE STATE ---
    private val _diagnostics = MutableStateFlow(DeviceDiagnostics())
    val diagnostics: StateFlow<DeviceDiagnostics> = _diagnostics.asStateFlow()

    private val _torchOn = MutableStateFlow(false)
    val torchOn: StateFlow<Boolean> = _torchOn.asStateFlow()

    private val _fastOutcome = MutableStateFlow<FastPathOutcome?>(null)
    val fastOutcome: StateFlow<FastPathOutcome?> = _fastOutcome.asStateFlow()

    private val _expenses = MutableStateFlow(store.loadExpenses())
    val expenses: StateFlow<List<ExpenseEntry>> = _expenses.asStateFlow()

    private val _receiptLoading = MutableStateFlow(false)
    val receiptLoading: StateFlow<Boolean> = _receiptLoading.asStateFlow()

    // --- PROMPTS / ROUTINES / KNOWLEDGE STATE ---
    private val _routines = MutableStateFlow(store.loadRoutines())
    val routines: StateFlow<List<RoutineItem>> = _routines.asStateFlow()

    private val _snippets = MutableStateFlow(store.loadSnippets())
    val snippets: StateFlow<List<KnowledgeSnippet>> = _snippets.asStateFlow()

    // --- HYBRID IMAGE STUDIO STATE ---
    private val _imageState = MutableStateFlow<ImageGenState>(ImageGenState.Idle)
    val imageState: StateFlow<ImageGenState> = _imageState.asStateFlow()

    private val _imageRatio = MutableStateFlow(StudioAspectRatio.SQUARE)
    val imageRatio: StateFlow<StudioAspectRatio> = _imageRatio.asStateFlow()

    // --- HYBRID DOCS, URL & ARTIFACT STATE ---
    private val _loadedDoc = MutableStateFlow<KnowledgeDoc?>(null)
    val loadedDoc: StateFlow<KnowledgeDoc?> = _loadedDoc.asStateFlow()

    private val _docLoading = MutableStateFlow(false)
    val docLoading: StateFlow<Boolean> = _docLoading.asStateFlow()

    private val _docAnswer = MutableStateFlow("")
    val docAnswer: StateFlow<String> = _docAnswer.asStateFlow()

    private val _urlLoading = MutableStateFlow(false)
    val urlLoading: StateFlow<Boolean> = _urlLoading.asStateFlow()

    private val _urlResult = MutableStateFlow<UrlAnalysisResult?>(null)
    val urlResult: StateFlow<UrlAnalysisResult?> = _urlResult.asStateFlow()

    private val _previewArtifactHtml = MutableStateFlow<String?>(null)
    val previewArtifactHtml: StateFlow<String?> = _previewArtifactHtml.asStateFlow()

    private val _privateUnlocked = MutableStateFlow(true)
    val privateUnlocked: StateFlow<Boolean> = _privateUnlocked.asStateFlow()

    // --- AGENTS, WORKFLOWS, ROUTER, PROMPTS, USAGE & LOGS ---
    private val _agents = MutableStateFlow(store.loadCustomAgents())
    val agents: StateFlow<List<CustomAgent>> = _agents.asStateFlow()

    private val _councilRunning = MutableStateFlow(false)
    val councilRunning: StateFlow<Boolean> = _councilRunning.asStateFlow()

    private val _councilOutputs = MutableStateFlow<List<AgentRunOutput>>(emptyList())
    val councilOutputs: StateFlow<List<AgentRunOutput>> = _councilOutputs.asStateFlow()

    private val _customWorkflows = MutableStateFlow(store.loadCustomWorkflows())
    val customWorkflows: StateFlow<List<WorkflowPipeline>> = _customWorkflows.asStateFlow()

    private val _customPrompts = MutableStateFlow(store.loadCustomPrompts())
    val customPrompts: StateFlow<List<PromptTemplate>> = _customPrompts.asStateFlow()

    private val _routerPreset = MutableStateFlow("Auto")
    val routerPreset: StateFlow<String> = _routerPreset.asStateFlow()

    private val _usageEvents = MutableStateFlow(store.loadUsageEvents())
    val usageEvents: StateFlow<List<UsageEvent>> = _usageEvents.asStateFlow()

    private val _automationLogs = MutableStateFlow(store.loadAutomationLogs())
    val automationLogs: StateFlow<List<AutomationLogEntry>> = _automationLogs.asStateFlow()

    private var councilJob: Job? = null

    fun selectTab(tab: HubTab) {
        _selectedTab.value = tab
    }

    fun clearNotice() {
        _hubNotice.value = null
    }

    fun setArenaPrompt(value: String) {
        _arenaPrompt.value = value
    }

    fun setArenaStrategy(strategy: ThinkingStrategy) {
        _arenaStrategy.value = strategy
    }

    fun toggleBlindMode() {
        _arenaBlindMode.value = !_arenaBlindMode.value
    }

    fun sendToArenaAndRun(prompt: String) {
        val clean = prompt.trim()
        if (clean.isBlank()) return
        _arenaPrompt.value = clean
        _selectedTab.value = HubTab.ARENA
        runArena(clean)
    }

    fun runArena(rawPrompt: String = _arenaPrompt.value) {
        val prompt = rawPrompt.trim()
        if (prompt.isBlank()) {
            _hubNotice.value = "Enter a prompt to launch the 3-model Arena."
            return
        }
        _arenaPrompt.value = prompt
        _arenaVotedSlot.value = null
        _arenaSynthesis.value = null
        _arenaBlindMode.value = true
        _arenaRunning.value = true

        val slots = listOf(
            ArenaParticipantResult(
                slotId = "slot_a",
                blindLabel = "Contender A",
                realName = "Kairo Strategist",
                modelId = HubAiEngine.ID_STRATEGIST,
                roleSummary = "Deep reasoning & structure",
                isLoading = true
            ),
            ArenaParticipantResult(
                slotId = "slot_b",
                blindLabel = "Contender B",
                realName = "Kairo Analyst",
                modelId = HubAiEngine.ID_ANALYST,
                roleSummary = "Balanced critique & clarity",
                isLoading = true
            ),
            ArenaParticipantResult(
                slotId = "slot_c",
                blindLabel = "Contender C",
                realName = "Kairo Speed",
                modelId = HubAiEngine.ID_SPEED,
                roleSummary = "Rapid crisp execution",
                isLoading = true
            )
        ).shuffled()

        _arenaResults.value = slots
        val strategy = _arenaStrategy.value

        arenaJob?.cancel()
        arenaJob = viewModelScope.launch {
            try {
                slots.map { slot ->
                    async {
                        try {
                            val (reply, latency) = aiEngine.runArenaSlot(
                                modelId = slot.modelId,
                                roleHint = slot.roleSummary,
                                strategy = strategy,
                                prompt = prompt
                            )
                            slot.copy(response = reply, latencyMs = latency, isLoading = false, error = null)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w(VM_TAG, "Arena slot ${slot.realName} failed", e)
                            slot.copy(
                                isLoading = false,
                                error = e.localizedMessage ?: "Slot unavailable."
                            )
                        }
                    }
                }.awaitAll().also { finished ->
                    _arenaResults.value = finished
                    val okCount = finished.count { it.error == null && it.response.isNotBlank() }
                    logAction("ARENA", "Ran 3 contenders ($okCount OK)", okCount > 0)
                    finished.filter { it.response.isNotBlank() }.forEach { slot ->
                        recordUsage("Arena", slot.modelId, prompt, slot.response, slot.latencyMs)
                    }
                }
            } finally {
                _arenaRunning.value = false
            }
        }
    }

    fun voteArenaSlot(slotId: String) {
        val current = _arenaResults.value.firstOrNull { it.slotId == slotId } ?: return
        _arenaVotedSlot.value = slotId
        _arenaBlindMode.value = false
        val nextWins = _arenaWins.value.toMutableMap()
        nextWins[current.realName] = (nextWins[current.realName] ?: 0) + 1
        _arenaWins.value = nextWins
        store.saveArenaWins(nextWins)
        _hubNotice.value = "Voted for ${current.realName}"
    }

    fun synthesizeArenaWinner() {
        val ready = _arenaResults.value.filter { it.response.isNotBlank() }
        if (ready.isEmpty()) {
            _hubNotice.value = "Run the Arena first so responses can be synthesized."
            return
        }
        _arenaSynthesizing.value = true
        viewModelScope.launch {
            try {
                _arenaSynthesis.value = aiEngine.synthesizeArena(_arenaPrompt.value, ready)
                _arenaBlindMode.value = false
            } catch (e: TimeoutCancellationException) {
                _hubNotice.value = "Synthesis timed out. Try again."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _hubNotice.value = e.localizedMessage ?: "Synthesis failed."
            } finally {
                _arenaSynthesizing.value = false
            }
        }
    }

    // --- STUDIO ACTIONS ---
    fun setCodeLanguage(lang: String) {
        _codeLanguage.value = lang
    }

    fun setCodeMode(mode: String) {
        _codeMode.value = mode
    }

    fun runCodeForge(input: String) {
        val clean = input.trim()
        if (clean.isBlank()) {
            _hubNotice.value = "Enter a coding prompt or paste code first."
            return
        }
        _codeLoading.value = true
        viewModelScope.launch {
            try {
                val startMs = System.currentTimeMillis()
                val out = aiEngine.runCodeForge(_codeLanguage.value, _codeMode.value, clean)
                _codeOutput.value = out
                recordUsage("Code Forge", HubAiEngine.ID_STRATEGIST, clean, out, System.currentTimeMillis() - startMs)
                logAction("CODE", "${_codeMode.value} (${_codeLanguage.value})", true)
            } catch (e: TimeoutCancellationException) {
                _hubNotice.value = "Code Forge timed out."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _hubNotice.value = e.localizedMessage ?: "Code Forge failed."
            } finally {
                _codeLoading.value = false
            }
        }
    }

    fun generateBrainPlan(goal: String) {
        val clean = goal.trim()
        if (clean.isBlank()) {
            _hubNotice.value = "Enter a goal to decompose into steps."
            return
        }
        _brainLoading.value = true
        viewModelScope.launch {
            try {
                val plan = aiEngine.createBrainPlan(clean)
                _brainPlan.value = plan
                store.saveBrainPlan(plan)
                _hubNotice.value = "Action plan created (${plan.steps.size} steps)"
            } catch (e: TimeoutCancellationException) {
                _hubNotice.value = "Planner timed out."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _hubNotice.value = e.localizedMessage ?: "Failed to build plan."
            } finally {
                _brainLoading.value = false
            }
        }
    }

    fun toggleBrainStep(stepId: String) {
        val plan = _brainPlan.value ?: return
        val updated = plan.copy(
            steps = plan.steps.map { if (it.id == stepId) it.copy(done = !it.done) else it }
        )
        _brainPlan.value = updated
        store.saveBrainPlan(updated)
    }

    fun clearBrainPlan() {
        _brainPlan.value = null
        store.saveBrainPlan(null)
    }

    fun runWorkflow(pipeline: WorkflowPipeline, topic: String) {
        val clean = topic.trim()
        if (clean.isBlank()) {
            _hubNotice.value = "Enter a topic for ${pipeline.name}."
            return
        }
        _workflowLoading.value = true
        _activeWorkflowName.value = pipeline.name
        viewModelScope.launch {
            try {
                val startMs = System.currentTimeMillis()
                val out = aiEngine.runWorkflowPipeline(pipeline, clean)
                _workflowOutput.value = out
                recordUsage("Workflow", HubAiEngine.ID_ANALYST, clean, out, System.currentTimeMillis() - startMs)
                logAction("WORKFLOW", "Ran ${pipeline.name}", true)
            } catch (e: TimeoutCancellationException) {
                _hubNotice.value = "Workflow timed out."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _hubNotice.value = e.localizedMessage ?: "Workflow failed."
            } finally {
                _workflowLoading.value = false
            }
        }
    }

    // --- DEVICE & EXPENSE ACTIONS ---
    fun refreshDiagnostics(context: Context) {
        _diagnostics.value = HubDeviceHelper.readDiagnostics(context)
    }

    fun toggleTorch(context: Context, forceValue: Boolean? = null): String {
        val target = forceValue ?: !_torchOn.value
        val result = HubDeviceHelper.setTorchEnabled(context, target)
        return result.fold(
            onSuccess = { enabled ->
                _torchOn.value = enabled
                val msg = if (enabled) "Flashlight turned ON" else "Flashlight turned OFF"
                _hubNotice.value = msg
                msg
            },
            onFailure = { err ->
                val msg = err.localizedMessage ?: "Flashlight unavailable"
                _hubNotice.value = msg
                msg
            }
        )
    }

    fun executeFastCommand(context: Context, command: String) {
        val mem = HybridShortcuts.extractMemoryIntent(command)
        if (mem != null) {
            addSnippet(mem.first, "Voice/Fast", mem.second)
            _fastOutcome.value = FastPathOutcome(
                matched = true,
                title = "Saved to Local Notes",
                detail = "${mem.first}: ${mem.second}"
            )
            return
        }
        val outcome = HubDeviceHelper.runFastCommand(
            context = context,
            rawInput = command,
            onTorchRequest = { enable -> toggleTorch(context, enable) },
            onExpenseParsed = { parsed -> addExpenses(parsed) }
        )
        _fastOutcome.value = outcome
        logAction("CONTROL", outcome.title, outcome.matched)
    }

    fun sendMediaCommand(context: Context, cmd: MediaDjHelper.Cmd) {
        val outcome = MediaDjHelper.send(context, cmd)
        _fastOutcome.value = outcome
        _hubNotice.value = outcome.detail
    }

    fun scheduleCalendarEvent(context: Context, title: String, detail: String) {
        val outcome = HybridShortcuts.openCalendarDraft(context, title, detail)
        _hubNotice.value = outcome.detail
    }

    fun setPrivateLocked(locked: Boolean) {
        _privateUnlocked.value = !locked
    }

    // --- HYBRID IMAGE STUDIO ACTIONS ---
    fun setImageRatio(ratio: StudioAspectRatio) {
        _imageRatio.value = ratio
    }

    fun generateStudioImage(prompt: String, referenceBitmap: Bitmap? = null) {
        val clean = prompt.trim()
        if (clean.isBlank() && referenceBitmap == null) {
            _hubNotice.value = "Describe an image or pick a photo to edit."
            return
        }
        _imageState.value = ImageGenState.Loading
        val ratio = _imageRatio.value
        viewModelScope.launch {
            try {
                val bmp = if (referenceBitmap != null) {
                    ImageStudioEngine.edit(referenceBitmap, clean, ratio)
                } else {
                    ImageStudioEngine.generate(clean, ratio)
                }
                _imageState.value = ImageGenState.Success(bitmap = bmp, prompt = clean.ifBlank { "Enhanced image" })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _imageState.value = ImageGenState.Error(e.localizedMessage ?: "Image generation failed.")
            }
        }
    }

    fun saveGeneratedImage(context: Context) {
        val current = _imageState.value as? ImageGenState.Success ?: return
        viewModelScope.launch {
            ImageStudioEngine.saveToGallery(context, current.bitmap)
                .onSuccess { msg ->
                    _imageState.value = current.copy(savedMessage = msg)
                    _hubNotice.value = msg
                }
                .onFailure { err ->
                    _hubNotice.value = err.localizedMessage ?: "Save failed."
                }
        }
    }

    // --- HYBRID DOCS, URL & PDF ACTIONS ---
    fun importDocument(context: Context, uri: Uri) {
        _docLoading.value = true
        _docAnswer.value = ""
        viewModelScope.launch {
            try {
                val doc = DocumentRagHelper.loadDocument(context, uri)
                _loadedDoc.value = doc
                _hubNotice.value = "Loaded ${doc.title} (${doc.pageCount} page(s))"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _hubNotice.value = e.localizedMessage ?: "Could not read document."
            } finally {
                _docLoading.value = false
            }
        }
    }

    fun askLoadedDocument(question: String) {
        val doc = _loadedDoc.value
        val q = question.trim()
        if (doc == null) {
            _hubNotice.value = "Import a PDF or TXT document first."
            return
        }
        if (q.isBlank()) {
            _hubNotice.value = "Enter a question about ${doc.title}."
            return
        }
        _docLoading.value = true
        viewModelScope.launch {
            try {
                _docAnswer.value = DocumentRagHelper.askDocument(doc, q)
            } catch (e: TimeoutCancellationException) {
                _hubNotice.value = "Document Q&A timed out."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _hubNotice.value = e.localizedMessage ?: "Failed to answer from document."
            } finally {
                _docLoading.value = false
            }
        }
    }

    fun analyzeSafeUrl(rawUrl: String, goal: String) {
        if (rawUrl.isBlank()) {
            _hubNotice.value = "Paste an HTTPS URL to analyze."
            return
        }
        _urlLoading.value = true
        viewModelScope.launch {
            try {
                _urlResult.value = SafeUrlAnalyzer.analyze(rawUrl, goal)
            } catch (e: TimeoutCancellationException) {
                _hubNotice.value = "URL analysis timed out."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _hubNotice.value = e.localizedMessage ?: "URL analysis failed."
            } finally {
                _urlLoading.value = false
            }
        }
    }

    fun openArtifactPreview(code: String) {
        _previewArtifactHtml.value = ArtifactExtractor.buildPreviewHtml(code)
        _selectedTab.value = HubTab.DOCS
    }

    fun clearArtifactPreview() {
        _previewArtifactHtml.value = null
    }

    fun exportPdfReport(context: Context, title: String, content: String) {
        if (content.isBlank()) {
            _hubNotice.value = "Nothing to export yet."
            return
        }
        viewModelScope.launch {
            PdfReportExporter.exportToDownloads(context, title, content)
                .onSuccess { msg -> _hubNotice.value = msg }
                .onFailure { err -> _hubNotice.value = err.localizedMessage ?: "PDF export failed." }
        }
    }

    fun quickLaunchIntent(context: Context, action: String, label: String) {
        _fastOutcome.value = HubDeviceHelper.openSafeIntent(context, action, label)
    }

    fun parseAndAddExpenses(rawText: String) {
        val parsed = ExpenseParser.parseQuickText(rawText)
        if (parsed.isEmpty()) {
            _hubNotice.value = "Use format like: chai 40, uber 180, recharge 299"
            return
        }
        addExpenses(parsed)
        _hubNotice.value = "Logged ${parsed.size} expense(s)"
    }

    fun scanReceipt(bitmap: Bitmap) {
        _receiptLoading.value = true
        viewModelScope.launch {
            try {
                val entry = aiEngine.parseReceiptImage(bitmap)
                if (entry != null) {
                    addExpenses(listOf(entry))
                    _hubNotice.value = "Scanned ₹${entry.amount.toInt()} at ${entry.merchant}"
                } else {
                    _hubNotice.value = "Could not detect total amount. Try a clearer bill photo."
                }
            } catch (e: TimeoutCancellationException) {
                _hubNotice.value = "Receipt scan timed out."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _hubNotice.value = e.localizedMessage ?: "Receipt scan failed."
            } finally {
                _receiptLoading.value = false
            }
        }
    }

    private fun addExpenses(items: List<ExpenseEntry>) {
        val next = items + _expenses.value
        _expenses.value = next
        store.saveExpenses(next)
    }

    fun deleteExpense(id: String) {
        val next = _expenses.value.filterNot { it.id == id }
        _expenses.value = next
        store.saveExpenses(next)
    }

    // --- ROUTINES & KNOWLEDGE ---
    fun addRoutine(title: String, triggerLabel: String, commandText: String) {
        val t = title.trim()
        val c = commandText.trim()
        if (t.isBlank() || c.isBlank()) {
            _hubNotice.value = "Enter routine title and command."
            return
        }
        val item = RoutineItem(
            id = "rt_${UUID.randomUUID().toString().replace("-", "").take(8)}",
            title = t.take(40),
            triggerLabel = triggerLabel.ifBlank { "Manual • Tap" }.take(24),
            commandText = c.take(300)
        )
        val next = listOf(item) + _routines.value
        _routines.value = next
        store.saveRoutines(next)
        _hubNotice.value = "Routine saved"
    }

    fun deleteRoutine(id: String) {
        val next = _routines.value.filterNot { it.id == id }
        _routines.value = next
        store.saveRoutines(next)
    }

    fun addSnippet(title: String, tag: String, body: String) {
        val t = title.trim()
        val b = body.trim()
        if (t.isBlank() || b.isBlank()) {
            _hubNotice.value = "Enter snippet title and notes."
            return
        }
        val item = KnowledgeSnippet(
            id = "kn_${UUID.randomUUID().toString().replace("-", "").take(8)}",
            title = t.take(50),
            tag = tag.ifBlank { "General" }.take(20),
            body = b.take(800)
        )
        val next = listOf(item) + _snippets.value
        _snippets.value = next
        store.saveSnippets(next)
        _hubNotice.value = "Snippet saved"
    }

    fun deleteSnippet(id: String) {
        val next = _snippets.value.filterNot { it.id == id }
        _snippets.value = next
        store.saveSnippets(next)
    }

    // --- MULTI-AGENT COUNCIL & CUSTOM WORKFLOWS ---
    private fun routedModelId(): String = when (_routerPreset.value) {
        "Fast" -> HubAiEngine.ID_SPEED
        "Coding", "Deep" -> HubAiEngine.ID_STRATEGIST
        else -> HubAiEngine.ID_ANALYST
    }

    fun toggleAgent(id: String) {
        val next = _agents.value.map { if (it.id == id) it.copy(enabled = !it.enabled) else it }
        _agents.value = next
        store.saveCustomAgents(next)
    }

    fun addCustomAgent(name: String, role: String, systemPrompt: String) {
        val n = name.trim()
        val p = systemPrompt.trim()
        if (n.isBlank() || p.isBlank()) {
            _hubNotice.value = "Enter agent name and system instructions."
            return
        }
        val cleanRole = role.trim().ifBlank { "Custom Specialist" }
        val agent = CustomAgent(
            id = "ag_${UUID.randomUUID().toString().replace("-", "").take(8)}",
            name = n.take(40),
            role = cleanRole.take(40),
            description = cleanRole.take(80),
            systemPrompt = p.take(1200),
            enabled = true,
            isBuiltin = false
        )
        val next = _agents.value + agent
        _agents.value = next
        store.saveCustomAgents(next)
        logAction("AGENT", "Created agent ${agent.name}", true)
        _hubNotice.value = "Agent ${agent.name} added"
    }

    fun deleteAgent(id: String) {
        val target = _agents.value.firstOrNull { it.id == id } ?: return
        if (target.isBuiltin) return
        val next = _agents.value.filterNot { it.id == id }
        _agents.value = next
        store.saveCustomAgents(next)
        logAction("AGENT", "Removed agent ${target.name}", true)
    }

    fun runAgentCouncil(rawPrompt: String) {
        val prompt = rawPrompt.trim()
        if (prompt.isBlank()) {
            _hubNotice.value = "Enter a task for your agent council."
            return
        }
        val active = _agents.value.filter { it.enabled }
        if (active.isEmpty()) {
            _hubNotice.value = "Enable at least one agent first."
            return
        }
        val modelId = routedModelId()
        _councilRunning.value = true
        _councilOutputs.value = emptyList()
        councilJob?.cancel()
        councilJob = viewModelScope.launch {
            try {
                val results = active.map { agent ->
                    async {
                        try {
                            val (text, latency) = aiEngine.runAgentRole(agent, prompt, modelId)
                            recordUsage("Agent:${agent.name}", modelId, prompt, text, latency)
                            AgentRunOutput(
                                agentName = agent.name,
                                role = agent.role,
                                output = text,
                                latencyMs = latency
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w(VM_TAG, "Agent ${agent.name} failed", e)
                            AgentRunOutput(
                                agentName = agent.name,
                                role = agent.role,
                                output = "",
                                error = e.localizedMessage ?: "Agent unavailable."
                            )
                        }
                    }
                }.awaitAll()
                _councilOutputs.value = results
                val okCount = results.count { it.error == null && it.output.isNotBlank() }
                logAction("COUNCIL", "Ran ${results.size} agents ($okCount OK)", okCount > 0)
            } finally {
                _councilRunning.value = false
            }
        }
    }

    fun addCustomWorkflow(name: String, stepsCsv: String) {
        val cleanName = name.trim()
        val steps = stepsCsv.split(",", "→", "\n")
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .take(8)
        if (cleanName.isBlank() || steps.size < 2) {
            _hubNotice.value = "Enter a workflow name and at least 2 comma-separated steps."
            return
        }
        val wf = WorkflowPipeline(
            id = "wf_${UUID.randomUUID().toString().replace("-", "").take(8)}",
            name = cleanName.take(40),
            category = "Custom",
            description = steps.joinToString(" → "),
            steps = steps
        )
        val next = listOf(wf) + _customWorkflows.value
        _customWorkflows.value = next
        store.saveCustomWorkflows(next)
        logAction("WORKFLOW", "Saved ${wf.name}", true)
        _hubNotice.value = "Custom workflow saved"
    }

    fun deleteCustomWorkflow(id: String) {
        val next = _customWorkflows.value.filterNot { it.id == id }
        _customWorkflows.value = next
        store.saveCustomWorkflows(next)
    }

    // --- SMART MODEL ROUTER, PROMPTS, USAGE & LOGS ---
    fun setRouterPreset(preset: String) {
        _routerPreset.value = preset
        logAction("ROUTER", "Switched routing preset to $preset", true)
        _hubNotice.value = "Model router: $preset"
    }

    fun addCustomPrompt(title: String, body: String) {
        val t = title.trim()
        val b = body.trim()
        if (t.isBlank() || b.isBlank()) {
            _hubNotice.value = "Enter prompt title and instructions."
            return
        }
        val item = PromptTemplate(
            id = "pr_${UUID.randomUUID().toString().replace("-", "").take(8)}",
            title = t.take(50),
            category = "Custom",
            content = b.take(1500)
        )
        val next = listOf(item) + _customPrompts.value
        _customPrompts.value = next
        store.saveCustomPrompts(next)
        logAction("PROMPT", "Saved ${item.title}", true)
        _hubNotice.value = "Prompt saved"
    }

    fun deleteCustomPrompt(id: String) {
        val next = _customPrompts.value.filterNot { it.id == id }
        _customPrompts.value = next
        store.saveCustomPrompts(next)
    }

    fun logAction(category: String, detail: String, ok: Boolean = true) {
        val entry = AutomationLogEntry(
            id = "lg_${UUID.randomUUID().toString().replace("-", "").take(8)}",
            category = category.take(16).uppercase(),
            detail = detail.take(140),
            ok = ok
        )
        val next = (listOf(entry) + _automationLogs.value).take(30)
        _automationLogs.value = next
        store.saveAutomationLogs(next)
    }

    fun clearLogs() {
        _automationLogs.value = emptyList()
        store.saveAutomationLogs(emptyList())
        _hubNotice.value = "Diagnostic logs cleared"
    }

    private fun recordUsage(
        feature: String,
        modelId: String,
        inputText: String,
        outputText: String,
        latencyMs: Long
    ) {
        val tokensEst = ((inputText.length + outputText.length) / 4).coerceAtLeast(1)
        val event = UsageEvent(
            id = "us_${UUID.randomUUID().toString().replace("-", "").take(8)}",
            feature = feature.take(32),
            modelId = modelId,
            tokensEstimate = tokensEst,
            latencyMs = latencyMs.coerceAtLeast(0L)
        )
        val next = (listOf(event) + _usageEvents.value).take(100)
        _usageEvents.value = next
        store.saveUsageEvents(next)
    }
}
