package com.example.ui.screens.hub

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PhotoLibrary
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.hub.HubViewModel
import com.example.hub.ImageGenState
import com.example.hub.StudioAspectRatio
import com.example.ui.components.GlassCard
import com.example.ui.components.GlowingPrimaryButton
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AlertCoral
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.OutlineSubtle
import com.example.ui.theme.PlasmaViolet
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

private val STYLE_PRESETS = listOf(
    "YouTube Thumbnail" to "Bold high-contrast YouTube thumbnail style, dramatic rim lighting, ultra crisp subject",
    "Cyberpunk" to "Neon obsidian cyberpunk aesthetic, electric cyan and violet reflections, cinematic 8k",
    "Minimal Logo" to "Flat geometric vector emblem on dark obsidian background, clean iconic symmetry",
    "3D Product" to "Studio 3D render on glossy dark slate pedestal, soft key light, crisp shadows",
    "Anime Portrait" to "Vibrant modern anime character portrait, glowing cyan accents, expressive eyes"
)

@Composable
fun HubImageTab(viewModel: HubViewModel) {
    val context = LocalContext.current
    val state by viewModel.imageState.collectAsStateWithLifecycle()
    val ratio by viewModel.imageRatio.collectAsStateWithLifecycle()

    var prompt by rememberSaveable { mutableStateOf("") }
    var referenceBitmap by remember { mutableStateOf<Bitmap?>(null) }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            referenceBitmap = runCatching {
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            }.getOrNull()
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        GlassCard(borderColor = PlasmaViolet.copy(alpha = 0.45f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Image, contentDescription = "AI Image Studio", tint = PlasmaViolet, modifier = Modifier.size(20.dp))
                Text("AI Image Studio", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
            }
            Text(
                text = "Generate thumbnails, logos, or art — or attach a photo to edit with AI (gemini-nano-banana-2.1).",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioAspectRatio.entries.forEach { r ->
                    FilterChip(
                        selected = ratio == r,
                        onClick = { viewModel.setImageRatio(r) },
                        label = { Text(r.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CyanContainer,
                            selectedLabelColor = ElectricCyan
                        ),
                        modifier = Modifier.testTag("img_ratio_${r.name.lowercase()}")
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                STYLE_PRESETS.forEach { (label, suffix) ->
                    Surface(
                        onClick = {
                            prompt = if (prompt.isBlank()) suffix else "$prompt, $suffix"
                        },
                        color = SurfaceElevated,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, OutlineSubtle)
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricCyan,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it },
                placeholder = { Text(if (referenceBitmap == null) "Describe the image to create..." else "How should AI edit this photo?") },
                minLines = 2,
                maxLines = 4,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = PlasmaViolet,
                    unfocusedBorderColor = OutlineSubtle,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("image_prompt_input")
            )

            Spacer(modifier = Modifier.height(10.dp))

            if (referenceBitmap != null) {
                Surface(
                    color = SurfaceElevated,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Image(
                            bitmap = referenceBitmap!!.asImageBitmap(),
                            contentDescription = "Reference photo for AI edit",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Edit Mode Active", style = MaterialTheme.typography.labelMedium, color = ElectricCyan, fontWeight = FontWeight.Bold)
                            Text("AI will transform this photo using your prompt.", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        }
                        IconButton(onClick = { referenceBitmap = null }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Remove reference photo", tint = TextSecondary)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlowingPrimaryButton(
                    text = if (referenceBitmap != null) "Edit with AI" else "Generate Image",
                    icon = Icons.Rounded.AutoAwesome,
                    accent = PlasmaViolet,
                    enabled = state !is ImageGenState.Loading,
                    onClick = { viewModel.generateStudioImage(prompt, referenceBitmap) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("image_generate_button")
                )
                OutlinedButton(
                    onClick = {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    border = BorderStroke(1.dp, ElectricCyan),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier
                        .height(50.dp)
                        .testTag("image_pick_reference")
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = "Pick photo to edit", tint = ElectricCyan, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Edit", color = ElectricCyan, fontWeight = FontWeight.Bold)
                }
            }
        }

        when (val st = state) {
            is ImageGenState.Idle -> {
                GlassCard(borderColor = OutlineSubtle) {
                    Text(
                        text = "Ready to create — pick a style chip or type your scene above.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }

            is ImageGenState.Loading -> {
                GlassCard(borderColor = ElectricCyan.copy(alpha = 0.45f)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(color = ElectricCyan)
                        Text("Synthesizing image (30–60s)...", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                    }
                }
            }

            is ImageGenState.Error -> {
                GlassCard(borderColor = AlertCoral.copy(alpha = 0.6f)) {
                    StatusBadge(text = "ERROR", color = AlertCoral)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(st.message, style = MaterialTheme.typography.bodySmall, color = AlertCoral)
                }
            }

            is ImageGenState.Success -> {
                GlassCard(borderColor = SignalEmerald.copy(alpha = 0.55f)) {
                    Image(
                        bitmap = st.bitmap.asImageBitmap(),
                        contentDescription = "Generated AI image",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 380.dp)
                            .clip(RoundedCornerShape(14.dp))
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    if (!st.savedMessage.isNullOrBlank()) {
                        StatusBadge(text = st.savedMessage, color = SignalEmerald)
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                    GlowingPrimaryButton(
                        text = "Save to Gallery",
                        icon = Icons.Rounded.Download,
                        accent = SignalEmerald,
                        onClick = { viewModel.saveGeneratedImage(context) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("image_save_gallery")
                    )
                }
            }
        }
    }
}
