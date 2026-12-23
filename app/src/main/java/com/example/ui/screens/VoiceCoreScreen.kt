package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.ChatMessage
import com.example.data.DataUiState
import com.example.data.MemoryCategory
import com.example.data.SoulProfile
import com.example.data.SoulTone
import com.example.device.SafeIntents
import com.example.ui.components.GlassCard
import com.example.ui.components.OmniOrbStage
import com.example.ui.theme.AlertCoral
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.OutlineSubtle
import com.example.ui.theme.PlasmaViolet
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceSlate
import com.example.ui.theme.VoidObsidian
import com.example.ui.viewmodel.OmniViewModel
import com.example.voice.KAIRO_LIVE_VOICES
import com.example.voice.KairoVoiceOption

private val QUICK_PROMPTS = listOf(
    "YouTube Short hook idea banao",
    "Help kairo",
    "Scam SMS kaise pahchane?",
    "Aaj ka productivity plan banao",
    "Summarize my Remember Vault"
)

@Composable
fun VoiceCoreScreen(
    viewModel: OmniViewModel,
    onStartVoiceCapture: () -> Unit,
    onStopVoiceCapture: () -> Unit,
    onSpeakText: (String) -> Unit,
    onStopSpeaking: () -> Unit,
    onOpenLiveVoice: () -> Unit,
    onOpenHub: () -> Unit,
    onVoiceSelected: (KairoVoiceOption) -> Unit = {},
    onRunDeviceCommand: ((String) -> String?)? = null,
    partialTranscript: String
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0

    val avatarState by viewModel.avatarState.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val isListening by viewModel.isListening.collectAsStateWithLifecycle()
    val isSpeaking by viewModel.isSpeaking.collectAsStateWithLifecycle()
    val audioLevel by viewModel.audioLevel.collectAsStateWithLifecycle()
    val selectedVoice by viewModel.selectedVoice.collectAsStateWithLifecycle()
    val activeProviderName by viewModel.activeProviderName.collectAsStateWithLifecycle()
    val chatError by viewModel.chatError.collectAsStateWithLifecycle()
    val soulUi by viewModel.soulState.collectAsStateWithLifecycle()
    val soul = (soulUi as? DataUiState.Success)?.data ?: SoulProfile()
    val autoTaskRunning by com.example.hub.KairoAutonomousTaskRunner.isRunning.collectAsStateWithLifecycle()
    val autoTaskStatus by com.example.hub.KairoAutonomousTaskRunner.statusText.collectAsStateWithLifecycle()

    var inputText by remember { mutableStateOf("") }
    var attachedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    val listState = rememberLazyListState()

    LaunchedEffect(Unit) {
        viewModel.refreshActiveProvider()
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            attachedBitmap = SafeIntents.decodeScaledBitmap(context, uri, 1024)
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onStartVoiceCapture()
        }
    }

    val liveMicPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onOpenLiveVoice()
        }
    }

    val triggerLiveVoice: () -> Unit = {
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPerm) {
            onOpenLiveVoice()
        } else {
            liveMicPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(messages.size, imeVisible) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex + if (imeVisible) 0 else 1)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidObsidian)
    ) {
        // Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = if (imeVisible) 6.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (imeVisible) {
                    Image(
                        painter = painterResource(id = selectedVoice.avatarResId),
                        contentDescription = "${selectedVoice.displayName} avatar",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                    )
                } else {
                    Surface(
                        shape = CircleShape,
                        color = VoidObsidian,
                        border = BorderStroke(
                            1.dp,
                            Brush.linearGradient(listOf(PlasmaViolet, ElectricCyan))
                        ),
                        modifier = Modifier
                            .size(38.dp)
                            .testTag("header_kairo_logo")
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_kairo_logo),
                            contentDescription = "Kairo AI logo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(1.dp)
                                .clip(CircleShape)
                        )
                    }
                }
                Column {
                    Text(
                        text = soul.assistantName.uppercase(),
                        style = MaterialTheme.typography.headlineSmall,
                        color = ElectricCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${selectedVoice.displayName} • ${selectedVoice.vibe} • $activeProviderName",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    onClick = triggerLiveVoice,
                    color = SignalEmerald.copy(alpha = 0.16f),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, SignalEmerald.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("header_live_voice_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhoneInTalk,
                            contentDescription = "Start Live Voice Call",
                            tint = SignalEmerald,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "LIVE",
                            style = MaterialTheme.typography.labelSmall,
                            color = SignalEmerald,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                IconButton(
                    onClick = {
                        if (isSpeaking) onStopSpeaking()
                        viewModel.saveSoul(soul.copy(voiceEnabled = !soul.voiceEnabled))
                    },
                    modifier = Modifier.testTag("toggle_voice_button")
                ) {
                    Icon(
                        imageVector = if (soul.voiceEnabled) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff,
                        contentDescription = if (soul.voiceEnabled) "Mute AI voice" else "Enable AI voice",
                        tint = if (soul.voiceEnabled) ElectricCyan else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (messages.isNotEmpty()) {
                    IconButton(
                        onClick = { viewModel.clearChat() },
                        modifier = Modifier.testTag("clear_chat_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = "Clear chat",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        AnimatedVisibility(visible = autoTaskRunning) {
            Surface(
                color = PlasmaViolet.copy(alpha = 0.16f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, PlasmaViolet.copy(alpha = 0.65f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("automation_running_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = ElectricCyan
                    )
                    Text(
                        text = autoTaskStatus.ifBlank { "Running phone automation..." },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { com.example.hub.KairoAutonomousTaskRunner.cancelActiveTask() },
                        modifier = Modifier.testTag("automation_stop_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = "Stop active automation task",
                            tint = AlertCoral,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Avatar Hero Stage (collapses cleanly while typing so keyboard never covers chat)
            if (!imeVisible) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        OmniOrbStage(
                            avatarState = avatarState,
                            orbSize = if (messages.isEmpty()) 172.dp else 112.dp,
                            avatarClosedResId = selectedVoice.avatarClosedResId,
                            avatarOpenResId = selectedVoice.avatarOpenResId,
                            audioLevel = audioLevel
                        )
                        AnimatedVisibility(visible = isListening && partialTranscript.isNotBlank()) {
                            Surface(
                                color = SignalEmerald.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, SignalEmerald.copy(alpha = 0.45f)),
                                modifier = Modifier.padding(top = 8.dp)
                            ) {
                                Text(
                                    text = "“$partialTranscript”",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = SignalEmerald,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Prominent Real-Time Live Voice Call Button
                        Surface(
                            onClick = triggerLiveVoice,
                            shape = CircleShape,
                            color = Color.Transparent,
                            border = BorderStroke(1.5.dp, Brush.horizontalGradient(listOf(SignalEmerald, ElectricCyan))),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(CircleShape)
                                .background(Brush.horizontalGradient(listOf(SignalEmerald.copy(alpha = 0.22f), ElectricCyan.copy(alpha = 0.20f))))
                                .testTag("start_live_voice_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PhoneInTalk,
                                    contentDescription = "Start Live Voice Chat",
                                    tint = SignalEmerald,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Start Live Voice Call",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = ElectricCyan,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // 6 Distinct Voice & Avatar Persona Chips (Female ↔ Male avatar swap)
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(horizontal = 4.dp)
                        ) {
                            items(KAIRO_LIVE_VOICES, key = { it.id }) { voice ->
                                val selected = selectedVoice.id == voice.id
                                Surface(
                                    onClick = {
                                        viewModel.setSelectedVoice(voice)
                                        onVoiceSelected(voice)
                                    },
                                    color = if (selected) PlasmaViolet.copy(alpha = 0.22f) else SurfaceSlate,
                                    shape = CircleShape,
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) ElectricCyan else OutlineSubtle
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("core_voice_chip_${voice.id.lowercase()}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Image(
                                            painter = painterResource(id = voice.avatarResId),
                                            contentDescription = voice.displayName,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(CircleShape)
                                        )
                                        Text(
                                            text = voice.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (selected) ElectricCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        // Mood chips
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(horizontal = 4.dp)
                        ) {
                            items(SoulTone.entries) { tone ->
                                val selected = soul.resolvedTone() == tone
                                Surface(
                                    color = if (selected) ElectricCyan.copy(alpha = 0.18f) else SurfaceSlate,
                                    shape = CircleShape,
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) ElectricCyan else OutlineSubtle
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 40.dp)
                                        .clickable {
                                            viewModel.saveSoul(soul.copy(tone = tone.name))
                                        }
                                        .testTag("tone_chip_${tone.name.lowercase()}")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = tone.label,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (selected) ElectricCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (messages.isEmpty()) {
                item {
                    GlassCard(
                        borderColor = PlasmaViolet.copy(alpha = 0.35f)
                    ) {
                        Text(
                            text = "Speak, type, or show a screenshot",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Kairo remembers your Soul Persona & Vault facts, talks back in real time, inspects photos via Gemini Vision, and runs your Guardian trigger phrase.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(QUICK_PROMPTS) { prompt ->
                                Surface(
                                    color = SurfaceElevated,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, OutlineSubtle),
                                    modifier = Modifier.clickable {
                                        viewModel.sendChatMessage(prompt, null, onRunDeviceCommand, onSpeakText)
                                    }
                                ) {
                                    Text(
                                        text = prompt,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = ElectricCyan,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            onClick = onOpenHub,
                            color = PlasmaViolet.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, PlasmaViolet.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("core_open_hub_shortcut")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Widgets,
                                    contentDescription = "Open Kairo Hub",
                                    tint = PlasmaViolet,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Open Kairo Hub (All Merged Features)",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Control • Agents • Arena • Studio • Image • Docs • Plugins",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ElectricCyan
                                    )
                                }
                            }
                        }
                    }
                }
            }

            items(messages, key = { it.id }) { msg ->
                ChatBubble(
                    message = msg,
                    onSpeak = { onSpeakText(msg.text) },
                    onSaveMemory = {
                        viewModel.addMemory(
                            title = msg.text.take(48).replace("\n", " "),
                            content = msg.text.take(900),
                            category = MemoryCategory.FACT,
                            pinned = false
                        )
                    }
                )
            }

            if (chatError != null) {
                item {
                    Surface(
                        color = AlertCoral.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, AlertCoral.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = chatError.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = AlertCoral,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }

        // Attached Vision Preview
        AnimatedVisibility(visible = attachedBitmap != null) {
            attachedBitmap?.let { bmp ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Attached vision photo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Vision photo ready for Gemini",
                        style = MaterialTheme.typography.labelMedium,
                        color = ElectricCyan,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { attachedBitmap = null }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Remove photo",
                            tint = AlertCoral
                        )
                    }
                }
            }
        }

        // Composer Bar
        Surface(
            color = SurfaceSlate,
            border = BorderStroke(1.dp, OutlineSubtle),
            shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = {
                        photoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier.testTag("vision_picker_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ImageSearch,
                        contentDescription = "Pick image for Vision Q&A",
                        tint = PlasmaViolet
                    )
                }

                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = {
                        Text(
                            text = "Ask Kairo anything...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricCyan,
                        unfocusedBorderColor = OutlineSubtle,
                        focusedContainerColor = SurfaceElevated,
                        unfocusedContainerColor = SurfaceElevated,
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("voice_chat_input")
                )

                // Voice Mic Toggle
                Surface(
                    color = if (isListening) AlertCoral else SignalEmerald.copy(alpha = 0.16f),
                    shape = CircleShape,
                    border = BorderStroke(
                        1.dp,
                        if (isListening) AlertCoral else SignalEmerald.copy(alpha = 0.55f)
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable {
                            if (isListening) {
                                onStopVoiceCapture()
                            } else {
                                val hasPerm = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasPerm) {
                                    onStartVoiceCapture()
                                } else {
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        }
                        .testTag("mic_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            contentDescription = if (isListening) "Stop listening" else "Start voice input",
                            tint = if (isListening) VoidObsidian else SignalEmerald,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // Send Button
                Surface(
                    color = ElectricCyan,
                    shape = CircleShape,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable {
                            val toSend = inputText
                            val img = attachedBitmap
                            inputText = ""
                            attachedBitmap = null
                            viewModel.sendChatMessage(toSend, img, onRunDeviceCommand, onSpeakText)
                        }
                        .testTag("send_chat_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send message",
                            tint = VoidObsidian,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatBubble(
    message: ChatMessage,
    onSpeak: () -> Unit,
    onSaveMemory: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (message.isUser) Alignment.End else Alignment.Start
    ) {
        Surface(
            color = if (message.isUser) {
                PlasmaViolet.copy(alpha = 0.24f)
            } else {
                SurfaceSlate
            },
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (message.isUser) 18.dp else 4.dp,
                bottomEnd = if (message.isUser) 4.dp else 18.dp
            ),
            border = BorderStroke(
                1.dp,
                if (message.isUser) PlasmaViolet.copy(alpha = 0.5f) else OutlineSubtle
            ),
            modifier = Modifier.widthIn(max = 320.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                if (message.imagePreview != null) {
                    Image(
                        bitmap = message.imagePreview.asImageBitmap(),
                        contentDescription = "Message image",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                if (message.isStreaming && message.text.isBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = ElectricCyan,
                            strokeWidth = 2.dp
                        )
                        Text(
                            text = "Thinking...",
                            style = MaterialTheme.typography.labelMedium,
                            color = ElectricCyan
                        )
                    }
                } else {
                    Text(
                        text = message.text,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                if (!message.isUser && !message.isStreaming && message.text.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Surface(
                            color = SurfaceElevated,
                            shape = CircleShape,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable(onClick = onSpeak)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = "Speak reply",
                                    tint = ElectricCyan,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Speak",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ElectricCyan
                                )
                            }
                        }
                        Surface(
                            color = SurfaceElevated,
                            shape = CircleShape,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable(onClick = onSaveMemory)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.BookmarkAdd,
                                    contentDescription = "Save to Remember Vault",
                                    tint = SignalEmerald,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Remember",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SignalEmerald
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
