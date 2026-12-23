package com.example.ui.screens.hub

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Preview
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.hub.ArtifactExtractor
import com.example.hub.HubCatalog
import com.example.hub.HubViewModel
import com.example.ui.components.GlassCard
import com.example.ui.components.GlowingPrimaryButton
import com.example.ui.components.StatusBadge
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
import com.example.ui.theme.VioletContainer

private val CODE_LANGUAGES = listOf("Kotlin", "Python", "TypeScript", "HTML/CSS", "SQL", "Bash")
private val CODE_MODES = listOf("Generate", "Debug", "Explain", "Optimize")

@Composable
fun HubStudioTab(viewModel: HubViewModel) {
    val context = LocalContext.current
    val language by viewModel.codeLanguage.collectAsStateWithLifecycle()
    val mode by viewModel.codeMode.collectAsStateWithLifecycle()
    val codeOutput by viewModel.codeOutput.collectAsStateWithLifecycle()
    val codeLoading by viewModel.codeLoading.collectAsStateWithLifecycle()
    val brainPlan by viewModel.brainPlan.collectAsStateWithLifecycle()
    val brainLoading by viewModel.brainLoading.collectAsStateWithLifecycle()
    val workflowOutput by viewModel.workflowOutput.collectAsStateWithLifecycle()
    val workflowLoading by viewModel.workflowLoading.collectAsStateWithLifecycle()
    val activeWorkflowName by viewModel.activeWorkflowName.collectAsStateWithLifecycle()

    var codeInput by rememberSaveable { mutableStateOf("") }
    var goalInput by rememberSaveable { mutableStateOf("") }
    var workflowTopic by rememberSaveable { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // 1. CODE FORGE
        GlassCard(borderColor = ElectricCyan.copy(alpha = 0.35f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Code, contentDescription = "Code Forge", tint = ElectricCyan, modifier = Modifier.size(20.dp))
                Text("Code Forge", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CODE_LANGUAGES.forEach { lang ->
                    FilterChip(
                        selected = lang == language,
                        onClick = { viewModel.setCodeLanguage(lang) },
                        label = { Text(lang, style = MaterialTheme.typography.labelMedium) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CyanContainer,
                            selectedLabelColor = ElectricCyan
                        ),
                        modifier = Modifier.testTag("studio_lang_${lang.lowercase().replace("/", "_")}")
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CODE_MODES.forEach { m ->
                    FilterChip(
                        selected = m == mode,
                        onClick = { viewModel.setCodeMode(m) },
                        label = { Text(m, style = MaterialTheme.typography.labelMedium) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = VioletContainer,
                            selectedLabelColor = PlasmaViolet
                        ),
                        modifier = Modifier.testTag("studio_mode_${m.lowercase()}")
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = codeInput,
                onValueChange = { codeInput = it },
                placeholder = { Text("Describe a function or paste code to $mode...") },
                minLines = 2,
                maxLines = 5,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ElectricCyan,
                    unfocusedBorderColor = OutlineSubtle,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("studio_code_input")
            )
            Spacer(modifier = Modifier.height(10.dp))
            GlowingPrimaryButton(
                text = if (codeLoading) "Forging..." else "Run Code Forge",
                icon = Icons.Rounded.Code,
                enabled = !codeLoading,
                onClick = { viewModel.runCodeForge(codeInput) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("studio_code_run")
            )

            if (codeOutput.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = SurfaceElevated,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, OutlineSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusBadge(text = "$language • $mode", color = ElectricCyan)
                            Row {
                                val firstPreview = ArtifactExtractor.extract(codeOutput).firstOrNull { it.isPreviewableHtml }
                                if (firstPreview != null) {
                                    IconButton(onClick = { viewModel.openArtifactPreview(firstPreview.code) }) {
                                        Icon(Icons.Rounded.Preview, contentDescription = "Live preview HTML/SVG", tint = ElectricCyan)
                                    }
                                }
                                IconButton(onClick = { viewModel.exportPdfReport(context, "Kairo Code $language", codeOutput) }) {
                                    Icon(Icons.Rounded.PictureAsPdf, contentDescription = "Export code PDF", tint = SignalEmerald)
                                }
                                IconButton(onClick = { copyHubText(context, "Kairo Code", codeOutput) }) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy code output", tint = TextPrimary)
                                }
                                IconButton(onClick = { shareHubText(context, codeOutput) }) {
                                    Icon(Icons.Rounded.Share, contentDescription = "Share code output", tint = TextPrimary)
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = codeOutput,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = TextPrimary
                        )
                    }
                }
            }
        }

        // 2. AUTONOMOUS BRAIN PLANNER
        GlassCard(borderColor = PlasmaViolet.copy(alpha = 0.4f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.AccountTree, contentDescription = "Autonomous Brain", tint = PlasmaViolet, modifier = Modifier.size(20.dp))
                    Text("Autonomous Brain Planner", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                }
                if (brainPlan != null) {
                    IconButton(
                        onClick = { viewModel.clearBrainPlan() },
                        modifier = Modifier.testTag("studio_brain_clear")
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Clear plan", tint = TextSecondary)
                    }
                }
            }
            Text(
                text = "Turn any big goal into a prioritized P0/P1/P2 execution checklist saved on device.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = goalInput,
                onValueChange = { goalInput = it },
                placeholder = { Text("e.g., Launch my first YouTube Shorts channel in 7 days") },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = PlasmaViolet,
                    unfocusedBorderColor = OutlineSubtle,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("studio_goal_input")
            )
            Spacer(modifier = Modifier.height(10.dp))
            GlowingPrimaryButton(
                text = if (brainLoading) "Planning..." else "Build Action Plan",
                accent = PlasmaViolet,
                enabled = !brainLoading,
                onClick = { viewModel.generateBrainPlan(goalInput) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("studio_brain_run")
            )

            val plan = brainPlan
            if (plan != null) {
                Spacer(modifier = Modifier.height(12.dp))
                val doneCount = plan.steps.count { it.done }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = plan.goal,
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    StatusBadge(text = "$doneCount/${plan.steps.size} DONE", color = SignalEmerald)
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(text = plan.summary, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                Spacer(modifier = Modifier.height(8.dp))
                plan.steps.forEach { step ->
                    val prioColor = when (step.priority) {
                        "P0" -> AlertCoral
                        "P1" -> AmberWarn
                        else -> ElectricCyan
                    }
                    Surface(
                        color = SurfaceElevated,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (step.done) SignalEmerald.copy(alpha = 0.5f) else OutlineSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clickable { viewModel.toggleBrainStep(step.id) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (step.done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                contentDescription = if (step.done) "Step completed" else "Mark step complete",
                                tint = if (step.done) SignalEmerald else TextSecondary,
                                modifier = Modifier.size(22.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    StatusBadge(text = step.priority, color = prioColor)
                                    Text(
                                        text = step.estimate,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextSecondary
                                    )
                                    IconButton(
                                        onClick = { viewModel.scheduleCalendarEvent(context, step.title, step.detail) }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Event,
                                            contentDescription = "Add step to calendar",
                                            tint = ElectricCyan,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = step.title,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        textDecoration = if (step.done) TextDecoration.LineThrough else TextDecoration.None
                                    ),
                                    color = if (step.done) TextSecondary else TextPrimary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (step.detail.isNotBlank()) {
                                    Text(
                                        text = step.detail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. MULTI-STEP WORKFLOW PIPELINES
        GlassCard(borderColor = SignalEmerald.copy(alpha = 0.35f)) {
            Text(
                text = "Agent Workflow Pipelines",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "One-tap multi-stage prompt chains for creators, developers, and learners.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = workflowTopic,
                onValueChange = { workflowTopic = it },
                placeholder = { Text("Enter topic for any pipeline below...") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SignalEmerald,
                    unfocusedBorderColor = OutlineSubtle,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("studio_workflow_topic")
            )
            Spacer(modifier = Modifier.height(10.dp))

            HubCatalog.starterWorkflows.forEach { wf ->
                Surface(
                    color = SurfaceElevated,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, OutlineSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(wf.name, style = MaterialTheme.typography.bodyMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                                StatusBadge(text = wf.category, color = SignalEmerald)
                            }
                            Text(wf.description, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        }
                        IconButton(
                            onClick = { viewModel.runWorkflow(wf, workflowTopic) },
                            enabled = !workflowLoading,
                            modifier = Modifier.testTag("studio_wf_${wf.id}")
                        ) {
                            if (workflowLoading && activeWorkflowName == wf.name) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = SignalEmerald)
                            } else {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Run ${wf.name}", tint = SignalEmerald)
                            }
                        }
                    }
                }
            }

            if (workflowOutput.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = SurfaceElevated,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, SignalEmerald.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusBadge(text = activeWorkflowName.ifBlank { "PIPELINE" }, color = SignalEmerald)
                            Row {
                                IconButton(onClick = { viewModel.exportPdfReport(context, activeWorkflowName.ifBlank { "Kairo Workflow" }, workflowOutput) }) {
                                    Icon(Icons.Rounded.PictureAsPdf, contentDescription = "Export workflow PDF", tint = SignalEmerald)
                                }
                                IconButton(onClick = { copyHubText(context, "Kairo Workflow", workflowOutput) }) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy workflow result", tint = TextPrimary)
                                }
                            }
                        }
                        Text(workflowOutput, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                    }
                }
            }
        }
    }
}
