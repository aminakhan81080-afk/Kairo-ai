package com.example.ui.screens.hub

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.hub.HubCatalog
import com.example.hub.HubViewModel
import com.example.hub.MemoryHygieneClassifier
import com.example.ui.components.GlassCard
import com.example.ui.components.GlowingPrimaryButton
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.OutlineSubtle
import com.example.ui.theme.PlasmaViolet
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale

@Composable
fun HubPromptsTab(
    viewModel: HubViewModel,
    onAskCoreChat: (String) -> Unit
) {
    val context = LocalContext.current
    val routines by viewModel.routines.collectAsStateWithLifecycle()
    val snippets by viewModel.snippets.collectAsStateWithLifecycle()

    var costDraft by rememberSaveable { mutableStateOf("") }
    var routineTitle by rememberSaveable { mutableStateOf("") }
    var routineCommand by rememberSaveable { mutableStateOf("") }
    var snippetTitle by rememberSaveable { mutableStateOf("") }
    var snippetBody by rememberSaveable { mutableStateOf("") }
    var snippetQuery by rememberSaveable { mutableStateOf("") }

    val inputTokens = remember(costDraft) { HubCatalog.estimateTokenCount(costDraft) }
    val estimatedRows = remember(inputTokens) {
        HubCatalog.estimateCosts(inputTokens = inputTokens.coerceAtLeast(100), outputTokens = 400)
    }
    val filteredSnippets = remember(snippets, snippetQuery) {
        if (snippetQuery.isBlank()) snippets
        else snippets.filter {
            it.title.contains(snippetQuery, ignoreCase = true) ||
                it.body.contains(snippetQuery, ignoreCase = true) ||
                it.tag.contains(snippetQuery, ignoreCase = true)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // 1. PERSONA PRESETS (Incl. Mumbaiya Bro, Mild Friend, Boss, Cyber Defender...)
        GlassCard(borderColor = PlasmaViolet.copy(alpha = 0.4f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = "Persona Presets", tint = PlasmaViolet, modifier = Modifier.size(20.dp))
                Text("Persona & Prompt Library", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
            }
            Text(
                text = "Tap Arena to race 3 models with any persona, or Core to chat directly.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(8.dp))

            HubCatalog.personas.forEach { p ->
                Surface(
                    color = SurfaceElevated,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, OutlineSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(p.name, style = MaterialTheme.typography.titleSmall, color = TextPrimary, fontWeight = FontWeight.Bold)
                                StatusBadge(text = p.badge, color = PlasmaViolet)
                            }
                            IconButton(onClick = { copyHubText(context, p.name, p.samplePrompt) }) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy ${p.name} prompt", tint = TextSecondary)
                            }
                        }
                        Text(p.description, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { viewModel.sendToArenaAndRun(p.samplePrompt) },
                                border = BorderStroke(1.dp, ElectricCyan),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("persona_arena_${p.id}")
                            ) {
                                Text("Arena", color = ElectricCyan, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = { onAskCoreChat(p.samplePrompt) },
                                border = BorderStroke(1.dp, SignalEmerald),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("persona_core_${p.id}")
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send to Core chat", tint = SignalEmerald, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Core", color = SignalEmerald, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // 2. TEMPLATE CARDS
        GlassCard(borderColor = ElectricCyan.copy(alpha = 0.3f)) {
            Text("Starter Prompt Templates", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(8.dp))
            HubCatalog.promptTemplates.forEach { tpl ->
                Surface(
                    color = SurfaceElevated,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, OutlineSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(tpl.title, style = MaterialTheme.typography.bodyMedium, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                StatusBadge(text = tpl.category, color = ElectricCyan)
                            }
                            Text(tpl.content, style = MaterialTheme.typography.bodySmall, color = TextSecondary, maxLines = 2)
                        }
                        IconButton(onClick = { copyHubText(context, tpl.title, tpl.content) }) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy template", tint = ElectricCyan)
                        }
                    }
                }
            }
        }

        // 3. TOKEN & MODEL COST ESTIMATOR
        GlassCard(borderColor = AmberWarn.copy(alpha = 0.4f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Calculate, contentDescription = "Cost Estimator", tint = AmberWarn, modifier = Modifier.size(20.dp))
                Text("Token & Cost Estimator", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = costDraft,
                onValueChange = { costDraft = it },
                placeholder = { Text("Paste any prompt to estimate tokens & cost...") },
                minLines = 2,
                maxLines = 4,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = AmberWarn,
                    unfocusedBorderColor = OutlineSubtle,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("prompts_cost_input")
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Input ≈ $inputTokens tokens (${costDraft.length} chars) • Simulated 400-token reply",
                style = MaterialTheme.typography.labelMedium,
                color = AmberWarn
            )
            Spacer(modifier = Modifier.height(8.dp))
            estimatedRows.forEach { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(row.modelName, style = MaterialTheme.typography.bodySmall, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                        Text(row.tierLabel, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    }
                    Text(
                        text = if (row.isBuiltInFree) "$0 (Built-in)" else "$${String.format(Locale.US, "%.5f", row.estimatedUsd)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (row.isBuiltInFree) SignalEmerald else TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 4. QUICK ROUTINES
        GlassCard(borderColor = SignalEmerald.copy(alpha = 0.35f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Schedule, contentDescription = "Routines", tint = SignalEmerald, modifier = Modifier.size(20.dp))
                Text("Quick Routines", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = routineTitle,
                onValueChange = { routineTitle = it },
                placeholder = { Text("Routine title (e.g., Study Start)") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SignalEmerald,
                    unfocusedBorderColor = OutlineSubtle,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("routine_title_input")
            )
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = routineCommand,
                onValueChange = { routineCommand = it },
                placeholder = { Text("AI prompt or fast device command...") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SignalEmerald,
                    unfocusedBorderColor = OutlineSubtle,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("routine_cmd_input")
            )
            Spacer(modifier = Modifier.height(8.dp))
            GlowingPrimaryButton(
                text = "Save Routine",
                accent = SignalEmerald,
                onClick = {
                    viewModel.addRoutine(routineTitle, "Manual • Tap", routineCommand)
                    routineTitle = ""
                    routineCommand = ""
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("routine_save_button")
            )
            Spacer(modifier = Modifier.height(8.dp))
            routines.forEach { rt ->
                Surface(
                    color = SurfaceElevated,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, OutlineSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(rt.title, style = MaterialTheme.typography.bodyMedium, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                            Text(rt.commandText, style = MaterialTheme.typography.bodySmall, color = TextSecondary, maxLines = 1)
                        }
                        IconButton(onClick = {
                            if (rt.commandText.equals("battery", ignoreCase = true) || rt.commandText.startsWith("torch", ignoreCase = true)) {
                                viewModel.executeFastCommand(context, rt.commandText)
                                viewModel.selectTab(com.example.hub.HubTab.DEVICE)
                            } else {
                                onAskCoreChat(rt.commandText)
                            }
                        }) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Run routine ${rt.title}", tint = SignalEmerald)
                        }
                        IconButton(onClick = { viewModel.deleteRoutine(rt.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete routine", tint = TextSecondary)
                        }
                    }
                }
            }
        }

        // 5. LOCAL KNOWLEDGE SNIPPETS
        GlassCard(borderColor = OutlineSubtle) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.BookmarkAdd, contentDescription = "Knowledge Snippets", tint = ElectricCyan, modifier = Modifier.size(20.dp))
                Text("Local Knowledge Notes", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = snippetTitle,
                onValueChange = { snippetTitle = it },
                placeholder = { Text("Note title") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ElectricCyan,
                    unfocusedBorderColor = OutlineSubtle,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("snippet_title_input")
            )
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = snippetBody,
                onValueChange = { snippetBody = it },
                placeholder = { Text("Save reusable facts, rules, or scripts locally...") },
                minLines = 2,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ElectricCyan,
                    unfocusedBorderColor = OutlineSubtle,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("snippet_body_input")
            )
            Spacer(modifier = Modifier.height(8.dp))
            if (snippetTitle.isNotBlank() || snippetBody.isNotBlank()) {
                val verdict = remember(snippetTitle, snippetBody) {
                    MemoryHygieneClassifier.classify(snippetTitle, snippetBody)
                }
                StatusBadge(
                    text = "${if (verdict.isDurable) "DURABLE" else "LOW SIGNAL"} • ${verdict.category}",
                    color = if (verdict.isDurable) SignalEmerald else AmberWarn
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(verdict.reason, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                Spacer(modifier = Modifier.height(6.dp))
            }
            GlowingPrimaryButton(
                text = "Add Snippet",
                onClick = {
                    viewModel.addSnippet(snippetTitle, "Saved", snippetBody)
                    snippetTitle = ""
                    snippetBody = ""
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("snippet_add_button")
            )
            if (snippets.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = snippetQuery,
                    onValueChange = { snippetQuery = it },
                    placeholder = { Text("Search snippets...") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricCyan,
                        unfocusedBorderColor = OutlineSubtle,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(6.dp))
                filteredSnippets.forEach { sn ->
                    Surface(
                        color = SurfaceElevated,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, OutlineSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(sn.title, style = MaterialTheme.typography.bodyMedium, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                Text(sn.body, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                            IconButton(onClick = { copyHubText(context, sn.title, sn.body) }) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy snippet", tint = ElectricCyan)
                            }
                            IconButton(onClick = { viewModel.deleteSnippet(sn.id) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete snippet", tint = TextSecondary)
                            }
                        }
                    }
                }
            }
        }
    }
}
