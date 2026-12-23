package com.example

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.OmniRepository
import com.example.data.configureAppCheck
import com.example.device.OmniSpeechController
import com.example.device.SirenAlertController
import com.example.ui.auth.onGoogleSignInClicked
import com.example.ui.auth.signOutOmni
import com.example.hub.CustomApiStore
import com.example.hub.HubDeviceHelper
import com.example.hub.HubLocalStore
import com.example.hub.HubViewModel
import com.example.ui.screens.BrowserPilotScreen
import com.example.ui.screens.GuardianScreen
import com.example.ui.screens.KairoHubScreen
import com.example.ui.screens.LiveVoiceOverlay
import com.example.ui.screens.MemoryVaultScreen
import com.example.ui.screens.VoiceCoreScreen
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.OmniTheme
import com.example.ui.theme.SurfaceSlate
import com.example.ui.theme.VoidObsidian
import com.example.ui.viewmodel.OmniViewModel
import com.example.voice.GeminiNeuralTtsEngine
import com.example.voice.KairoLiveVoiceSession
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

private enum class OmniDestination(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
) {
    ORB("Core", Icons.Rounded.AutoAwesome, Icons.Outlined.AutoAwesome, "nav_core"),
    PILOT("Pilot", Icons.Rounded.Public, Icons.Outlined.Public, "nav_pilot"),
    GUARDIAN("Shield", Icons.Rounded.Shield, Icons.Outlined.Shield, "nav_shield"),
    VAULT("Vault", Icons.Rounded.Memory, Icons.Outlined.Memory, "nav_vault"),
    HUB("Hub", Icons.Rounded.Widgets, Icons.Outlined.Widgets, "nav_hub")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // CRITICAL: Configure Firebase App Check with launch intent before setContent/ViewModels.
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            OmniTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = VoidObsidian
                ) {
                    OmniAppRoot()
                }
            }
        }
    }
}

@Composable
private fun OmniAppRoot() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    key(user?.uid ?: "guest") {
        OmniWorkspace(
            userId = user?.uid ?: "guest",
            isSignedIn = user != null,
            userEmail = user?.email.orEmpty(),
            userDisplayName = user?.displayName.orEmpty(),
            onAuthChanged = { currentUser = Firebase.auth.currentUser }
        )
    }
}

@Composable
private fun OmniWorkspace(
    userId: String,
    isSignedIn: Boolean,
    userEmail: String,
    userDisplayName: String,
    onAuthChanged: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val apiStore = remember(context) { CustomApiStore(context.applicationContext) }

    val viewModel: OmniViewModel = viewModel(
        key = userId,
        factory = viewModelFactory {
            initializer {
                OmniViewModel(
                    repository = OmniRepository(context.applicationContext),
                    apiStore = apiStore
                )
            }
        }
    )

    val hubViewModel: HubViewModel = viewModel(
        key = "hub_$userId",
        factory = viewModelFactory {
            initializer {
                HubViewModel(store = HubLocalStore(context.applicationContext))
            }
        }
    )

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var partialTranscript by remember { mutableStateOf("") }
    var showLiveVoice by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    LaunchedEffect(statusBanner) {
        val msg = statusBanner
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusBanner()
        }
    }

    val neuralTts = remember(context) {
        GeminiNeuralTtsEngine(
            context = context,
            onSpeakingChanged = { speaking -> viewModel.setSpeaking(speaking) },
            onAudioLevelChanged = { level -> viewModel.setAudioLevel(level) }
        )
    }

    val speechController = remember(context) {
        OmniSpeechController(
            context = context,
            onPartial = { partialTranscript = it },
            onResult = { finalText ->
                partialTranscript = ""
                viewModel.sendChatMessage(finalText, null) { reply ->
                    neuralTts.speak(reply, viewModel.selectedVoice.value)
                }
            },
            onError = { err ->
                partialTranscript = ""
                Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
            },
            onListeningChanged = { listening -> viewModel.setListening(listening) }
        )
    }

    val sirenController = remember(context) {
        SirenAlertController(context)
    }

    val liveVoiceSession = remember(context) {
        KairoLiveVoiceSession(context).apply {
            onTurnCompleted = { uText, aText ->
                viewModel.appendLiveVoiceTurn(uText, aText)
                hubViewModel.logAction("LIVE", "Voice turn logged", true)
            }
            onExecuteDeviceCommand = { cmd ->
                val outcome = HubDeviceHelper.runFastCommand(
                    context = context,
                    rawInput = cmd,
                    onTorchRequest = { enable -> hubViewModel.toggleTorch(context, enable) },
                    onExpenseParsed = { _ -> hubViewModel.parseAndAddExpenses(cmd) }
                )
                hubViewModel.logAction("LIVE_CMD", outcome.title, outcome.matched)
                "${outcome.title}: ${outcome.detail}"
            }
            onRememberFact = { title, detail ->
                hubViewModel.addSnippet(title, "Live Voice", detail)
                viewModel.addMemory(title, detail, com.example.data.MemoryCategory.FACT, false)
                hubViewModel.logAction("MEMORY", "Saved: $title", true)
                "Saved $title to Kairo memory."
            }
        }
    }

    LaunchedEffect(Unit) {
        liveVoiceSession.setVoice(viewModel.selectedVoice.value)
    }

    DisposableEffect(Unit) {
        onDispose {
            speechController.stop()
            neuralTts.release()
            sirenController.stopSiren()
            liveVoiceSession.release()
        }
    }

    BackHandler(enabled = selectedTab != 0) {
        selectedTab = 0
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp
        val destinations = OmniDestination.entries
        val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0

        Scaffold(
            containerColor = VoidObsidian,
            contentWindowInsets = WindowInsets.systemBars,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail && !imeVisible) {
                    NavigationBar(
                        containerColor = SurfaceSlate,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        destinations.forEachIndexed { idx, dest ->
                            val selected = selectedTab == idx
                            NavigationBarItem(
                                selected = selected,
                                onClick = { selectedTab = idx },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = ElectricCyan,
                                    selectedTextColor = ElectricCyan,
                                    indicatorColor = CyanContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag(dest.tag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
                    .imePadding()
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = SurfaceSlate,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        destinations.forEachIndexed { idx, dest ->
                            val selected = selectedTab == idx
                            NavigationRailItem(
                                selected = selected,
                                onClick = { selectedTab = idx },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = ElectricCyan,
                                    selectedTextColor = ElectricCyan,
                                    indicatorColor = CyanContainer
                                ),
                                modifier = Modifier.testTag(dest.tag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (selectedTab) {
                        0 -> VoiceCoreScreen(
                            viewModel = viewModel,
                            onStartVoiceCapture = { speechController.startListening() },
                            onStopVoiceCapture = { speechController.stop() },
                            onSpeakText = { neuralTts.speak(it, viewModel.selectedVoice.value) },
                            onStopSpeaking = { neuralTts.stop() },
                            onOpenLiveVoice = {
                                speechController.stop()
                                neuralTts.stop()
                                liveVoiceSession.setVoice(viewModel.selectedVoice.value)
                                showLiveVoice = true
                                liveVoiceSession.start(
                                    systemPrompt = viewModel.buildLiveSystemPrompt(),
                                    recentContext = viewModel.recentChatSummary()
                                )
                            },
                            onOpenHub = { selectedTab = 4 },
                            onVoiceSelected = { voice ->
                                liveVoiceSession.setVoice(voice)
                            },
                            partialTranscript = partialTranscript
                        )

                        1 -> BrowserPilotScreen(viewModel = viewModel)

                        2 -> GuardianScreen(
                            viewModel = viewModel,
                            onStartSiren = {
                                sirenController.startSiren()
                                viewModel.setSirenActive(true)
                            },
                            onStopSiren = {
                                sirenController.stopSiren()
                                viewModel.setSirenActive(false)
                            },
                            onSpeak = { neuralTts.speak(it, viewModel.selectedVoice.value) }
                        )

                        3 -> MemoryVaultScreen(
                            viewModel = viewModel,
                            isSignedIn = isSignedIn,
                            userEmail = userEmail,
                            userDisplayName = userDisplayName,
                            onSignIn = {
                                onGoogleSignInClicked(
                                    context = context,
                                    credentialManager = credentialManager,
                                    scope = scope,
                                    onAuthSuccess = {
                                        onAuthChanged()
                                        Toast.makeText(context, "Cloud Vault synced", Toast.LENGTH_SHORT).show()
                                    },
                                    onAuthError = { msg ->
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    },
                                    onAuthCancelled = {}
                                )
                            },
                            onSignOut = {
                                speechController.stop()
                                neuralTts.stop()
                                sirenController.stopSiren()
                                liveVoiceSession.stop()
                                showLiveVoice = false
                                signOutOmni(credentialManager, scope) {
                                    onAuthChanged()
                                }
                            }
                        )

                        4 -> KairoHubScreen(
                            hubViewModel = hubViewModel,
                            onAskCoreChat = { prompt ->
                                selectedTab = 0
                                viewModel.sendChatMessage(prompt, null) { reply ->
                                    neuralTts.speak(reply, viewModel.selectedVoice.value)
                                }
                            },
                            onShowMessage = { msg ->
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                }
            }
        }

        if (showLiveVoice) {
            LiveVoiceOverlay(
                session = liveVoiceSession,
                onRetry = {
                    liveVoiceSession.start(
                        systemPrompt = viewModel.buildLiveSystemPrompt(),
                        recentContext = viewModel.recentChatSummary()
                    )
                },
                onClose = {
                    liveVoiceSession.stop()
                    showLiveVoice = false
                },
                onVoiceSelected = { voice ->
                    viewModel.setSelectedVoice(voice)
                }
            )
        }
    }
}
