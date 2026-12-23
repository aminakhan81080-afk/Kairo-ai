package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.DataUiState
import com.example.data.MemoryCategory
import com.example.data.SoulLanguage
import com.example.data.SoulProfile
import com.example.data.SoulTone
import com.example.ui.components.GlassCard
import com.example.ui.components.GlowingPrimaryButton
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AlertCoral
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.OutlineSubtle
import com.example.ui.theme.PlasmaViolet
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceSlate
import com.example.ui.theme.VoidObsidian
import com.example.ui.viewmodel.OmniViewModel

@Composable
fun MemoryVaultScreen(
    viewModel: OmniViewModel,
    isSignedIn: Boolean,
    userEmail: String,
    userDisplayName: String,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit
) {
    val soulUi by viewModel.soulState.collectAsStateWithLifecycle()
    val memoriesUi by viewModel.memoriesState.collectAsStateWithLifecycle()

    val savedSoul = (soulUi as? DataUiState.Success)?.data ?: SoulProfile()
    var assistantName by remember(savedSoul.assistantName) { mutableStateOf(savedSoul.assistantName) }
    var selectedTone by remember(savedSoul.tone) { mutableStateOf(savedSoul.resolvedTone()) }
    var selectedLanguage by remember(savedSoul.language) { mutableStateOf(savedSoul.resolvedLanguage()) }
    var systemPrompt by remember(savedSoul.systemPrompt) { mutableStateOf(savedSoul.systemPrompt) }
    var voiceEnabled by remember(savedSoul.voiceEnabled) { mutableStateOf(savedSoul.voiceEnabled) }

    var showAddForm by remember { mutableStateOf(false) }
    var newTitle by remember { mutableStateOf("") }
    var newContent by remember { mutableStateOf("") }
    var newCategory by remember { mutableStateOf(MemoryCategory.FACT) }
    var newPinned by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidObsidian),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "SOUL & VAULT",
                        style = MaterialTheme.typography.headlineSmall,
                        color = ElectricCyan
                    )
                    Text(
                        text = "Persistent persona & Remember.md memory graph",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = { showAddForm = !showAddForm },
                    modifier = Modifier.testTag("add_memory_toggle_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Add memory",
                        tint = ElectricCyan
                    )
                }
            }
        }

        // Soul Persona Card (inspired by soul.git)
        item {
            GlassCard(borderColor = PlasmaViolet.copy(alpha = 0.45f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Psychology,
                        contentDescription = null,
                        tint = PlasmaViolet
                    )
                    Text(
                        text = "Soul Persona Core",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = assistantName,
                    onValueChange = { assistantName = it },
                    label = { Text("Companion Name") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricCyan,
                        unfocusedBorderColor = OutlineSubtle,
                        focusedContainerColor = SurfaceElevated,
                        unfocusedContainerColor = SurfaceElevated
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text("PERSONALITY TONE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SoulTone.entries) { tone ->
                        val active = selectedTone == tone
                        Surface(
                            color = if (active) ElectricCyan.copy(alpha = 0.18f) else SurfaceElevated,
                            shape = CircleShape,
                            border = BorderStroke(1.dp, if (active) ElectricCyan else OutlineSubtle),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { selectedTone = tone }
                        ) {
                            Text(
                                text = tone.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (active) ElectricCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text("LANGUAGE MODE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SoulLanguage.entries) { lang ->
                        val active = selectedLanguage == lang
                        Surface(
                            color = if (active) PlasmaViolet.copy(alpha = 0.24f) else SurfaceElevated,
                            shape = CircleShape,
                            border = BorderStroke(1.dp, if (active) PlasmaViolet else OutlineSubtle),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { selectedLanguage = lang }
                        ) {
                            Text(
                                text = lang.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (active) ElectricCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = systemPrompt,
                    onValueChange = { systemPrompt = it },
                    label = { Text("Soul Instructions") },
                    minLines = 2,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PlasmaViolet,
                        unfocusedBorderColor = OutlineSubtle,
                        focusedContainerColor = SurfaceElevated,
                        unfocusedContainerColor = SurfaceElevated
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Auto-speak Gemini replies aloud",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Switch(checked = voiceEnabled, onCheckedChange = { voiceEnabled = it })
                }
                Spacer(modifier = Modifier.height(8.dp))
                GlowingPrimaryButton(
                    text = "Sync Soul to Cloud",
                    icon = Icons.Rounded.Save,
                    accent = PlasmaViolet,
                    onClick = {
                        viewModel.saveSoul(
                            SoulProfile(
                                assistantName = assistantName,
                                tone = selectedTone.name,
                                language = selectedLanguage.name,
                                systemPrompt = systemPrompt,
                                voiceEnabled = voiceEnabled
                            )
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_soul_button")
                )
            }
        }

        // Add Memory Form (inspired by remember.git)
        item {
            AnimatedVisibility(visible = showAddForm) {
                GlassCard(borderColor = SignalEmerald.copy(alpha = 0.45f)) {
                    Text(
                        text = "Add Long-Term Memory",
                        style = MaterialTheme.typography.titleMedium,
                        color = SignalEmerald
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = newTitle,
                        onValueChange = { newTitle = it },
                        label = { Text("Title") },
                        placeholder = { Text("e.g. YouTube Niche") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = SignalEmerald,
                            unfocusedBorderColor = OutlineSubtle,
                            focusedContainerColor = SurfaceElevated,
                            unfocusedContainerColor = SurfaceElevated
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("memory_title_input")
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = newContent,
                        onValueChange = { newContent = it },
                        label = { Text("Remembered detail") },
                        placeholder = { Text("e.g. Make fast 45-second Hinglish scam warning Shorts") },
                        minLines = 2,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = SignalEmerald,
                            unfocusedBorderColor = OutlineSubtle,
                            focusedContainerColor = SurfaceElevated,
                            unfocusedContainerColor = SurfaceElevated
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("memory_content_input")
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(MemoryCategory.entries) { cat ->
                            val active = newCategory == cat
                            Surface(
                                color = if (active) SignalEmerald.copy(alpha = 0.2f) else SurfaceElevated,
                                shape = CircleShape,
                                border = BorderStroke(1.dp, if (active) SignalEmerald else OutlineSubtle),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { newCategory = cat }
                            ) {
                                Text(
                                    text = cat.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (active) SignalEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Pin to top of AI context",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Switch(checked = newPinned, onCheckedChange = { newPinned = it })
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    GlowingPrimaryButton(
                        text = "Save Memory",
                        icon = Icons.Rounded.Add,
                        accent = SignalEmerald,
                        onClick = {
                            if (newTitle.isNotBlank() && newContent.isNotBlank()) {
                                viewModel.addMemory(newTitle, newContent, newCategory, newPinned)
                                newTitle = ""
                                newContent = ""
                                newPinned = false
                                showAddForm = false
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("save_memory_button")
                    )
                }
            }
        }

        // Remember Vault Search
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "REMEMBER.MD VAULT",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Tap + to add",
                    style = MaterialTheme.typography.labelSmall,
                    color = ElectricCyan
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search memories...") },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ElectricCyan,
                    unfocusedBorderColor = OutlineSubtle,
                    focusedContainerColor = SurfaceSlate,
                    unfocusedContainerColor = SurfaceSlate
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }

        when (val st = memoriesUi) {
            is DataUiState.Loading -> {
                item {
                    Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = ElectricCyan)
                    }
                }
            }
            is DataUiState.Error -> {
                item { Text(st.message, color = AlertCoral, style = MaterialTheme.typography.bodyMedium) }
            }
            is DataUiState.Success -> {
                val filtered = st.data.filter {
                    searchQuery.isBlank() ||
                        it.title.contains(searchQuery, ignoreCase = true) ||
                        it.content.contains(searchQuery, ignoreCase = true) ||
                        it.category.contains(searchQuery, ignoreCase = true)
                }
                if (filtered.isEmpty()) {
                    item {
                        GlassCard {
                            Text(
                                text = "Your Remember Vault is empty. Save facts from chat or tap + to teach Kairo things it should never forget.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    items(filtered, key = { it.id }) { mem ->
                        GlassCard(
                            borderColor = if (mem.pinned) ElectricCyan.copy(alpha = 0.55f) else OutlineSubtle
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        StatusBadge(
                                            text = mem.resolvedCategory().label.uppercase(),
                                            color = if (mem.pinned) ElectricCyan else PlasmaViolet
                                        )
                                        if (mem.pinned) {
                                            Text(
                                                text = "PINNED",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = SignalEmerald,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = mem.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = mem.content,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row {
                                    IconButton(
                                        onClick = { viewModel.toggleMemoryPin(mem.id, mem.pinned) }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PushPin,
                                            contentDescription = if (mem.pinned) "Unpin memory" else "Pin memory",
                                            tint = if (mem.pinned) ElectricCyan else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = { viewModel.deleteMemory(mem.id) }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete memory",
                                            tint = AlertCoral
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Account Card
        item {
            Spacer(modifier = Modifier.height(4.dp))
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(ElectricCyan.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Person, null, tint = ElectricCyan)
                        }
                        Column {
                            Text(
                                text = if (isSignedIn) userDisplayName.ifBlank { "Kairo Operator" } else "Guest Mode",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (isSignedIn) {
                                    userEmail.ifBlank { "Google Account Synced" }
                                } else {
                                    "Optional Google sign-in for cloud sync"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (isSignedIn) {
                        OutlinedButton(
                            onClick = onSignOut,
                            border = BorderStroke(1.dp, AlertCoral.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("sign_out_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Logout,
                                contentDescription = "Sign out",
                                tint = AlertCoral,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sign Out", color = AlertCoral)
                        }
                    } else {
                        OutlinedButton(
                            onClick = onSignIn,
                            border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.7f)),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("vault_google_sign_in_button")
                        ) {
                            Text("Sign In", color = ElectricCyan, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
