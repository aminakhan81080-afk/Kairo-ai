package com.example.ui.screens.hub

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.hub.HubViewModel
import com.example.hub.ThinkingStrategy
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
import com.example.ui.theme.VioletContainer

@Composable
fun HubArenaTab(viewModel: HubViewModel) {
    val context = LocalContext.current
    val prompt by viewModel.arenaPrompt.collectAsStateWithLifecycle()
    val strategy by viewModel.arenaStrategy.collectAsStateWithLifecycle()
    val blindMode by viewModel.arenaBlindMode.collectAsStateWithLifecycle()
    val results by viewModel.arenaResults.collectAsStateWithLifecycle()
    val votedSlot by viewModel.arenaVotedSlot.collectAsStateWithLifecycle()
    val running by viewModel.arenaRunning.collectAsStateWithLifecycle()
    val synthesis by viewModel.arenaSynthesis.collectAsStateWithLifecycle()
    val synthesizing by viewModel.arenaSynthesizing.collectAsStateWithLifecycle()
    val wins by viewModel.arenaWins.collectAsStateWithLifecycle()

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        GlassCard(borderColor = ElectricCyan.copy(alpha = 0.35f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "3-Model Blind Arena",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Race Strategist, Analyst & Speed side-by-side, vote blind, then synthesize the winner.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
                IconButton(
                    onClick = { viewModel.toggleBlindMode() },
                    modifier = Modifier.testTag("arena_toggle_blind")
                ) {
                    Icon(
                        imageVector = if (blindMode) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (blindMode) "Reveal model identities" else "Hide model identities",
                        tint = ElectricCyan
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ThinkingStrategy.entries.forEach { st ->
                    val selected = st == strategy
                    FilterChip(
                        selected = selected,
                        onClick = { viewModel.setArenaStrategy(st) },
                        label = { Text(st.label, style = MaterialTheme.typography.labelMedium) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = VioletContainer,
                            selectedLabelColor = PlasmaViolet
                        ),
                        modifier = Modifier.testTag("arena_strategy_${st.name.lowercase()}")
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = prompt,
                onValueChange = { viewModel.setArenaPrompt(it) },
                placeholder = { Text("Ask anything to compare 3 AI minds...") },
                minLines = 2,
                maxLines = 4,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ElectricCyan,
                    unfocusedBorderColor = OutlineSubtle,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("arena_prompt_input")
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GlowingPrimaryButton(
                    text = if (running) "Racing..." else "Launch Arena",
                    icon = Icons.Rounded.AutoAwesome,
                    enabled = !running,
                    onClick = { viewModel.runArena() },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("arena_launch_button")
                )
                if (results.any { it.response.isNotBlank() }) {
                    OutlinedButton(
                        onClick = { viewModel.synthesizeArenaWinner() },
                        enabled = !synthesizing,
                        border = BorderStroke(1.dp, PlasmaViolet),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        modifier = Modifier
                            .height(50.dp)
                            .testTag("arena_synthesize_button")
                    ) {
                        if (synthesizing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = PlasmaViolet
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.EmojiEvents,
                                contentDescription = "Synthesize best answer",
                                tint = PlasmaViolet,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Merge", color = PlasmaViolet, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        if (wins.isNotEmpty()) {
            GlassCard(borderColor = OutlineSubtle, contentPadding = PaddingValues(12.dp)) {
                Text(
                    text = "LEADERBOARD",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    wins.entries.sortedByDescending { it.value }.forEach { (name, count) ->
                        StatusBadge(text = "$name: $count", color = SignalEmerald)
                    }
                }
            }
        }

        if (!synthesis.isNullOrBlank()) {
            GlassCard(
                borderColor = SignalEmerald.copy(alpha = 0.6f),
                containerColor = CyanContainer.copy(alpha = 0.55f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusBadge(text = "SYNTHESIZED MASTER ANSWER", color = SignalEmerald)
                    Row {
                        IconButton(
                            onClick = { copyHubText(context, "Kairo Synthesis", synthesis.orEmpty()) },
                            modifier = Modifier.testTag("arena_copy_synthesis")
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy synthesis", tint = TextPrimary)
                        }
                        IconButton(
                            onClick = { shareHubText(context, synthesis.orEmpty()) },
                            modifier = Modifier.testTag("arena_share_synthesis")
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = "Share synthesis", tint = TextPrimary)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = synthesis.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary
                )
            }
        }

        if (results.isEmpty()) {
            GlassCard(borderColor = OutlineSubtle) {
                Text(
                    text = "No race yet",
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Enter a tough question above or send any persona prompt from the Prompts tab to compare 3 specialized Kairo engines.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        } else {
            results.forEachIndexed { idx, slot ->
                val isWinner = votedSlot == slot.slotId
                val title = if (blindMode) "Contender ${'A' + idx}" else slot.realName
                val subtitle = if (blindMode) "Hidden until vote or reveal" else "${slot.modelId} • ${slot.latencyMs}ms"
                GlassCard(
                    borderColor = if (isWinner) SignalEmerald else OutlineSubtle,
                    containerColor = if (isWinner) SignalEmerald.copy(alpha = 0.08f) else SurfaceElevated.copy(alpha = 0.92f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (isWinner) SignalEmerald else ElectricCyan,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                        if (isWinner) {
                            StatusBadge(text = "WINNER", color = SignalEmerald)
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    when {
                        slot.isLoading -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = ElectricCyan
                                )
                                Text("Generating response...", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                        }

                        !slot.error.isNullOrBlank() -> {
                            Text(
                                text = slot.error,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        else -> {
                            Text(
                                text = slot.response,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    onClick = { viewModel.voteArenaSlot(slot.slotId) },
                                    color = if (isWinner) SignalEmerald.copy(alpha = 0.22f) else CyanContainer,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, if (isWinner) SignalEmerald else ElectricCyan.copy(alpha = 0.45f)),
                                    modifier = Modifier.testTag("arena_vote_$idx")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ThumbUp,
                                            contentDescription = "Vote best response",
                                            tint = if (isWinner) SignalEmerald else ElectricCyan,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = if (isWinner) "Voted" else "Vote Best",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (isWinner) SignalEmerald else ElectricCyan,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.weight(1f))
                                IconButton(
                                    onClick = { copyHubText(context, title, slot.response) },
                                    modifier = Modifier.testTag("arena_copy_$idx")
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy response", tint = TextSecondary)
                                }
                                IconButton(
                                    onClick = { shareHubText(context, slot.response) },
                                    modifier = Modifier.testTag("arena_share_$idx")
                                ) {
                                    Icon(Icons.Rounded.Share, contentDescription = "Share response", tint = TextSecondary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun copyHubText(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
}

internal fun shareHubText(context: Context, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, "Share via Kairo"))
    }
}
