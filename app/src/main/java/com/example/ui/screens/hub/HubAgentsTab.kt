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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GroupWork
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.OutlineSubtle
import com.example.ui.theme.PlasmaViolet
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun HubAgentsTab(viewModel: HubViewModel) {
    val context = LocalContext.current
    val agents by viewModel.agents.collectAsStateWithLifecycle()
    val councilRunning by viewModel.councilRunning.collectAsStateWithLifecycle()
    val councilOutputs by viewModel.councilOutputs.collectAsStateWithLifecycle()
    val customWorkflows by viewModel.customWorkflows.collectAsStateWithLifecycle()
    val workflowLoading by viewModel.workflowLoading.collectAsStateWithLifecycle()

    var councilPrompt by rememberSaveable { mutableStateOf("") }
    var newAgentName by rememberSaveable { mutableStateOf("") }
    var newAgentRole by rememberSaveable { mutableStateOf("") }
    var newAgentPrompt by rememberSaveable { mutableStateOf("") }
    var wfName by rememberSaveable { mutableStateOf("") }
    var wfSteps by rememberSaveable { mutableStateOf("") }
    var customWfTopic by rememberSaveable { mutableStateOf("") }

    val enabledCount = agents.count { it.enabled }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // 1. MULTI-AGENT COUNCIL RUNNER (9 Built-in + Custom Agents)
        GlassCard(borderColor = PlasmaViolet.copy(alpha = 0.5f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.GroupWork, contentDescription = "Multi-Agent Council", tint = PlasmaViolet, modifier = Modifier.size(20.dp))
                    Text("Multi-Agent Council", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                }
                StatusBadge(text = "$enabledCount ACTIVE", color = SignalEmerald)
            }
            Text(
                text = "Toggle specialist agents below and run one prompt across all active agents in parallel.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = councilPrompt,
                onValueChange = { councilPrompt = it },
                placeholder = { Text("Give your agent council a task or problem...") },
                minLines = 2,
                maxLines = 4,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = PlasmaViolet,
                    unfocusedBorderColor = OutlineSubtle,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("agents_council_input")
            )
            Spacer(modifier = Modifier.height(8.dp))
            GlowingPrimaryButton(
                text = if (councilRunning) "Running $enabledCount Agents..." else "Run Active Agents ($enabledCount)",
                icon = Icons.Rounded.PlayArrow,
                accent = PlasmaViolet,
                enabled = !councilRunning && enabledCount > 0,
                onClick = { viewModel.runAgentCouncil(councilPrompt) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("agents_council_run")
            )
        }

        if (councilOutputs.isNotEmpty()) {
            councilOutputs.forEach { res ->
                GlassCard(borderColor = ElectricCyan.copy(alpha = 0.4f), containerColor = CyanContainer.copy(alpha = 0.4f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(res.agentName, style = MaterialTheme.typography.titleSmall, color = ElectricCyan, fontWeight = FontWeight.Bold)
                            Text("${res.role} • ${res.latencyMs}ms", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        }
                        if (res.output.isNotBlank()) {
                            IconButton(onClick = { copyHubText(context, res.agentName, res.output) }) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy agent output", tint = TextPrimary)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = res.error ?: res.output,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (res.error != null) MaterialTheme.colorScheme.error else TextPrimary
                    )
                }
            }
        }

        // 2. ALL 9 SPECIALIST + CUSTOM AGENTS
        GlassCard(borderColor = OutlineSubtle) {
            Text("Specialist Agents", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))
            agents.forEach { agent ->
                Surface(
                    color = SurfaceElevated,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, if (agent.enabled) ElectricCyan.copy(alpha = 0.5f) else OutlineSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(agent.name, style = MaterialTheme.typography.bodyMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                                StatusBadge(text = if (agent.isBuiltin) "CORE" else "CUSTOM", color = if (agent.isBuiltin) ElectricCyan else SignalEmerald)
                            }
                            Text(agent.description.ifBlank { agent.role }, style = MaterialTheme.typography.labelSmall, color = TextSecondary, maxLines = 2)
                        }
                        if (!agent.isBuiltin) {
                            IconButton(onClick = { viewModel.deleteAgent(agent.id) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete custom agent", tint = TextSecondary)
                            }
                        }
                        Switch(
                            checked = agent.enabled,
                            onCheckedChange = { viewModel.toggleAgent(agent.id) },
                            modifier = Modifier.testTag("agent_switch_${agent.id}")
                        )
                    }
                }
            }
        }

        // 3. CREATE CUSTOM AGENT
        GlassCard(borderColor = SignalEmerald.copy(alpha = 0.35f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Add, contentDescription = "Create Agent", tint = SignalEmerald, modifier = Modifier.size(20.dp))
                Text("Create Custom Agent", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = newAgentName,
                onValueChange = { newAgentName = it },
                placeholder = { Text("Agent name (e.g., Growth Hacker)") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = SignalEmerald, unfocusedBorderColor = OutlineSubtle, focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().testTag("agent_new_name")
            )
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = newAgentRole,
                onValueChange = { newAgentRole = it },
                placeholder = { Text("Role (e.g., Shorts Retention Expert)") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = SignalEmerald, unfocusedBorderColor = OutlineSubtle, focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = newAgentPrompt,
                onValueChange = { newAgentPrompt = it },
                placeholder = { Text("System instructions for this agent...") },
                minLines = 2,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = SignalEmerald, unfocusedBorderColor = OutlineSubtle, focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().testTag("agent_new_prompt")
            )
            Spacer(modifier = Modifier.height(8.dp))
            GlowingPrimaryButton(
                text = "Save Custom Agent",
                accent = SignalEmerald,
                onClick = {
                    viewModel.addCustomAgent(newAgentName, newAgentRole, newAgentPrompt)
                    newAgentName = ""
                    newAgentRole = ""
                    newAgentPrompt = ""
                },
                modifier = Modifier.fillMaxWidth().testTag("agent_create_button")
            )
        }

        // 4. CUSTOM WORKFLOW BUILDER
        GlassCard(borderColor = ElectricCyan.copy(alpha = 0.35f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.AccountTree, contentDescription = "Custom Workflows", tint = ElectricCyan, modifier = Modifier.size(20.dp))
                Text("Custom Workflow Builder", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = wfName,
                onValueChange = { wfName = it },
                placeholder = { Text("Workflow name") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = ElectricCyan, unfocusedBorderColor = OutlineSubtle, focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = wfSteps,
                onValueChange = { wfSteps = it },
                placeholder = { Text("Steps separated by commas (e.g., Research, Critique, Script)") },
                minLines = 2,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = ElectricCyan, unfocusedBorderColor = OutlineSubtle, focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
            GlowingPrimaryButton(
                text = "Add Workflow",
                onClick = {
                    viewModel.addCustomWorkflow(wfName, wfSteps)
                    wfName = ""
                    wfSteps = ""
                },
                modifier = Modifier.fillMaxWidth().testTag("workflow_create_button")
            )
            if (customWorkflows.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = customWfTopic,
                    onValueChange = { customWfTopic = it },
                    placeholder = { Text("Topic to run on a custom workflow...") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = ElectricCyan, unfocusedBorderColor = OutlineSubtle, focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(6.dp))
                customWorkflows.forEach { wf ->
                    Surface(
                        color = SurfaceElevated,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, OutlineSubtle),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                    ) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(wf.name, style = MaterialTheme.typography.bodyMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                                Text(wf.steps.joinToString(" → "), style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            }
                            IconButton(
                                onClick = {
                                    viewModel.runWorkflow(wf, customWfTopic)
                                    viewModel.selectTab(com.example.hub.HubTab.STUDIO)
                                },
                                enabled = !workflowLoading
                            ) {
                                if (workflowLoading) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = ElectricCyan)
                                } else {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Run custom workflow", tint = ElectricCyan)
                                }
                            }
                            IconButton(onClick = { viewModel.deleteCustomWorkflow(wf.id) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete workflow", tint = TextSecondary)
                            }
                        }
                    }
                }
            }
        }
    }
}
