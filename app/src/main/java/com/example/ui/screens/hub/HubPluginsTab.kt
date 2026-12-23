package com.example.ui.screens.hub

import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.hub.HubViewModel
import com.example.ui.components.GlassCard
import com.example.ui.components.GlowingPrimaryButton
import com.example.ui.components.StatusBadge
import com.example.ui.components.TelemetryPill
import com.example.ui.theme.AlertCoral
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.OutlineSubtle
import com.example.ui.theme.PlasmaViolet
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

private val ROUTER_PRESETS = listOf("Auto", "Fast", "Coding", "Deep")

private val WORKSPACE_PLUGINS = listOf(
    Triple("Gmail", "mailto:", "Compose Email"),
    Triple("Drive", "https://drive.google.com", "Cloud Files"),
    Triple("Docs", "https://docs.google.com", "Documents"),
    Triple("Sheets", "https://sheets.google.com", "Spreadsheets"),
    Triple("Calendar", "calendar://new", "New Event"),
    Triple("GitHub", "https://github.com", "Repositories"),
    Triple("Notion", "https://www.notion.so", "Workspace"),
    Triple("Slack", "https://app.slack.com", "Team Chat"),
    Triple("YouTube Studio", "https://studio.youtube.com", "Creator Hub")
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HubPluginsTab(
    viewModel: HubViewModel,
    onAskCoreChat: (String) -> Unit
) {
    val context = LocalContext.current
    val routerPreset by viewModel.routerPreset.collectAsStateWithLifecycle()
    val usageEvents by viewModel.usageEvents.collectAsStateWithLifecycle()
    val logs by viewModel.automationLogs.collectAsStateWithLifecycle()
    val customPrompts by viewModel.customPrompts.collectAsStateWithLifecycle()

    var promptTitle by rememberSaveable { mutableStateOf("") }
    var promptBody by rememberSaveable { mutableStateOf("") }

    val totalTokens = usageEvents.sumOf { it.tokensEstimate }
    val avgLatency = if (usageEvents.isEmpty()) 0L else usageEvents.sumOf { it.latencyMs } / usageEvents.size

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // 1. SMART MODEL ROUTER & USAGE LEDGER
        GlassCard(borderColor = ElectricCyan.copy(alpha = 0.4f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Router, contentDescription = "Model Router", tint = ElectricCyan, modifier = Modifier.size(20.dp))
                Text("Smart Model Router & Usage", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
            }
            Text(
                text = "Auto-routes requests across Kairo's built-in Gemini Hydrogen, Analyst, and Flash-Lite engines.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ROUTER_PRESETS.forEach { preset ->
                    FilterChip(
                        selected = routerPreset == preset,
                        onClick = { viewModel.setRouterPreset(preset) },
                        label = { Text(preset) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CyanContainer,
                            selectedLabelColor = ElectricCyan
                        ),
                        modifier = Modifier.testTag("router_preset_${preset.lowercase()}")
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TelemetryPill(
                    label = "Hub Calls",
                    value = "${usageEvents.size}",
                    icon = Icons.Rounded.Analytics,
                    accent = ElectricCyan,
                    modifier = Modifier.weight(1f)
                )
                TelemetryPill(
                    label = "Est. Tokens",
                    value = "$totalTokens",
                    icon = Icons.Rounded.Router,
                    accent = SignalEmerald,
                    modifier = Modifier.weight(1f)
                )
            }
            if (avgLatency > 0L) {
                Spacer(modifier = Modifier.height(6.dp))
                Text("Average latency: ${avgLatency}ms • Built-in Firebase AI Logic", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
            }
        }

        // 2. WORKSPACE PLUGINS & INTEGRATIONS
        GlassCard(borderColor = PlasmaViolet.copy(alpha = 0.4f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Extension, contentDescription = "Workspace Plugins", tint = PlasmaViolet, modifier = Modifier.size(20.dp))
                Text("Workspace Plugins", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
            }
            Text("Launch Gmail, Drive, Docs, Sheets, Calendar, GitHub, Notion, Slack & YouTube Studio.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            Spacer(modifier = Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WORKSPACE_PLUGINS.forEach { (name, target, subtitle) ->
                    Surface(
                        onClick = {
                            val ok = runCatching {
                                val intent = when {
                                    target == "calendar://new" -> Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
                                    target.startsWith("mailto:") -> Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
                                    else -> Intent(Intent.ACTION_VIEW, Uri.parse(target))
                                }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                context.startActivity(intent)
                            }.isSuccess
                            viewModel.logAction("PLUGIN", if (ok) "Opened $name" else "$name unavailable", ok)
                            if (!ok) Toast.makeText(context, "$name app unavailable", Toast.LENGTH_SHORT).show()
                        },
                        color = SurfaceElevated,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, OutlineSubtle),
                        modifier = Modifier.testTag("plugin_${name.lowercase().replace(" ", "_")}")
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                            Text(name, style = MaterialTheme.typography.labelMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = ElectricCyan)
                        }
                    }
                }
            }
        }

        // 3. CUSTOM PROMPT LIBRARY MANAGER
        GlassCard(borderColor = SignalEmerald.copy(alpha = 0.35f)) {
            Text("Custom Prompt Manager", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = promptTitle,
                onValueChange = { promptTitle = it },
                placeholder = { Text("Prompt title") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = SignalEmerald, unfocusedBorderColor = OutlineSubtle, focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().testTag("custom_prompt_title")
            )
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = promptBody,
                onValueChange = { promptBody = it },
                placeholder = { Text("Write reusable system or task prompt...") },
                minLines = 2,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = SignalEmerald, unfocusedBorderColor = OutlineSubtle, focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().testTag("custom_prompt_body")
            )
            Spacer(modifier = Modifier.height(8.dp))
            GlowingPrimaryButton(
                text = "Save Prompt",
                accent = SignalEmerald,
                onClick = {
                    viewModel.addCustomPrompt(promptTitle, promptBody)
                    promptTitle = ""
                    promptBody = ""
                },
                modifier = Modifier.fillMaxWidth().testTag("custom_prompt_save")
            )
            if (customPrompts.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                customPrompts.forEach { p ->
                    Surface(
                        color = SurfaceElevated,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, OutlineSubtle),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                    ) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(p.title, style = MaterialTheme.typography.bodyMedium, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                Text(p.content, style = MaterialTheme.typography.labelSmall, color = TextSecondary, maxLines = 2)
                            }
                            IconButton(onClick = { onAskCoreChat(p.content) }) {
                                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send prompt to Core", tint = SignalEmerald)
                            }
                            IconButton(onClick = { copyHubText(context, p.title, p.content) }) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy prompt", tint = ElectricCyan)
                            }
                            IconButton(onClick = { viewModel.deleteCustomPrompt(p.id) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete prompt", tint = TextSecondary)
                            }
                        }
                    }
                }
            }
        }

        // 4. DIAGNOSTIC & AUTOMATION LOG
        GlassCard(borderColor = AmberWarn.copy(alpha = 0.35f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.History, contentDescription = "Automation Log", tint = AmberWarn, modifier = Modifier.size(20.dp))
                    Text("Task & Diagnostic Log", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                }
                if (logs.isNotEmpty()) {
                    IconButton(onClick = { viewModel.clearLogs() }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Clear logs", tint = AmberWarn)
                    }
                }
            }
            if (logs.isEmpty()) {
                Text("No actions logged yet. Run commands, plugins, or agents to track steps here.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            } else {
                logs.take(15).forEach { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusBadge(text = entry.category, color = if (entry.ok) SignalEmerald else AlertCoral)
                        Text(entry.detail, style = MaterialTheme.typography.labelSmall, color = TextPrimary, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
