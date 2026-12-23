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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Shield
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
import com.example.device.OmniTtsController
import com.example.device.SirenAlertController
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOutOmni
import com.example.ui.screens.BrowserPilotScreen
import com.example.ui.screens.GuardianScreen
import com.example.ui.screens.MemoryVaultScreen
import com.example.ui.screens.VoiceCoreScreen
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.OmniTheme
import com.example.ui.theme.SurfaceSlate
import com.example.ui.theme.VoidObsidian
import com.example.ui.viewmodel.OmniViewModel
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
    VAULT("Vault", Icons.Rounded.Memory, Icons.Outlined.Memory, "nav_vault")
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
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            OmniWorkspace(
                userId = user.uid,
                userEmail = user.email.orEmpty(),
                userDisplayName = user.displayName.orEmpty()
            )
        }
    }
}

@Composable
private fun OmniWorkspace(
    userId: String,
    userEmail: String,
    userDisplayName: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: OmniViewModel = viewModel(
        key = userId,
        factory = viewModelFactory {
            initializer {
                OmniViewModel(repository = OmniRepository(context.applicationContext))
            }
        }
    )

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var partialTranscript by remember { mutableStateOf("") }
    val snackbarHostState = remember { SnackbarHostState() }

    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    LaunchedEffect(statusBanner) {
        val msg = statusBanner
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusBanner()
        }
    }

    val ttsController = remember(context) {
        OmniTtsController(
            context = context,
            onSpeakingChanged = { speaking -> viewModel.setSpeaking(speaking) }
        )
    }

    val speechController = remember(context) {
        OmniSpeechController(
            context = context,
            onPartial = { partialTranscript = it },
            onResult = { finalText ->
                partialTranscript = ""
                viewModel.sendChatMessage(finalText, null) { reply ->
                    ttsController.speak(reply)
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

    DisposableEffect(Unit) {
        onDispose {
            speechController.stop()
            ttsController.release()
            sirenController.stopSiren()
        }
    }

    BackHandler(enabled = selectedTab != 0) {
        selectedTab = 0
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp
        val destinations = OmniDestination.entries

        Scaffold(
            containerColor = VoidObsidian,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail) {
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
                            onSpeakText = { ttsController.speak(it) },
                            onStopSpeaking = { ttsController.stop() },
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
                            onSpeak = { ttsController.speak(it) }
                        )

                        3 -> MemoryVaultScreen(
                            viewModel = viewModel,
                            userEmail = userEmail,
                            userDisplayName = userDisplayName,
                            onSignOut = {
                                speechController.stop()
                                ttsController.stop()
                                sirenController.stopSiren()
                                signOutOmni(credentialManager, scope)
                            }
                        )
                    }
                }
            }
        }
    }
}
