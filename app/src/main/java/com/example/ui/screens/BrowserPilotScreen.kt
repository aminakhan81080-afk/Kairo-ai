package com.example.ui.screens

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ContentCampaign
import com.example.data.DataUiState
import com.example.device.SafeIntents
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

private val QUICK_URLS = listOf(
    "YouTube Studio" to "https://studio.youtube.com",
    "AI Wiki" to "https://en.m.wikipedia.org/wiki/Artificial_intelligence",
    "GitHub" to "https://github.com/explore",
    "Trends" to "https://trends.google.com"
)

@OptIn(ExperimentalLayoutApi::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserPilotScreen(viewModel: OmniViewModel) {
    val context = LocalContext.current
    var mode by remember { mutableIntStateOf(0) } // 0 = Live Browser Pilot, 1 = Content Studio

    val pilotUrl by viewModel.pilotUrl.collectAsStateWithLifecycle()
    val pilotTitle by viewModel.pilotPageTitle.collectAsStateWithLifecycle()
    val pilotWorking by viewModel.pilotWorking.collectAsStateWithLifecycle()
    val pilotTakeControl by viewModel.pilotTakeControl.collectAsStateWithLifecycle()
    val pilotStatus by viewModel.pilotStatusText.collectAsStateWithLifecycle()
    val pilotAnalysis by viewModel.pilotAnalysis.collectAsStateWithLifecycle()
    val pilotLogs by viewModel.pilotLogs.collectAsStateWithLifecycle()
    val pilotError by viewModel.pilotError.collectAsStateWithLifecycle()

    val campaignLoading by viewModel.campaignLoading.collectAsStateWithLifecycle()
    val generatedCampaign by viewModel.generatedCampaign.collectAsStateWithLifecycle()
    val savedCampaignsState by viewModel.campaignsState.collectAsStateWithLifecycle()

    var urlDraft by remember(pilotUrl) { mutableStateOf(pilotUrl) }
    var goalInput by remember { mutableStateOf("Extract SEO opportunities & key insights") }
    var topicInput by remember { mutableStateOf("") }
    var webProgress by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidObsidian)
    ) {
        // Header + Mode Toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "BROWSER PILOT",
                    style = MaterialTheme.typography.headlineSmall,
                    color = PlasmaViolet
                )
                Text(
                    text = "Live WebView agent & YouTube/Social Studio",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            StatusBadge(
                text = if (pilotWorking) "WORKING" else if (pilotTakeControl) "MANUAL" else "ARMED",
                color = if (pilotWorking) PlasmaViolet else if (pilotTakeControl) SignalEmerald else ElectricCyan
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ModePillButton(
                label = "Live Pilot",
                icon = Icons.Rounded.Public,
                selected = mode == 0,
                onClick = { mode = 0 },
                modifier = Modifier
                    .weight(1f)
                    .testTag("pilot_tab_browser")
            )
            ModePillButton(
                label = "Content Studio",
                icon = Icons.Rounded.VideoLibrary,
                selected = mode == 1,
                onClick = { mode = 1 },
                modifier = Modifier
                    .weight(1f)
                    .testTag("pilot_tab_studio")
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (mode == 0) {
            // Video-1 Inspired HUD Bar: Working... / Stop / Take control of the browser
            Surface(
                color = SurfaceElevated,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(
                    1.dp,
                    if (pilotWorking) PlasmaViolet else ElectricCyan.copy(alpha = 0.4f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (pilotWorking) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = ElectricCyan,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.SmartToy,
                                    contentDescription = null,
                                    tint = ElectricCyan,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                text = pilotStatus,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        if (pilotWorking) {
                            Button(
                                onClick = { viewModel.stopPilot() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AlertCoral,
                                    contentColor = VoidObsidian
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("pilot_stop_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Stop,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Stop", style = MaterialTheme.typography.labelLarge)
                            }
                        } else {
                            OutlinedButton(
                                onClick = { viewModel.setPilotTakeControl(!pilotTakeControl) },
                                border = BorderStroke(1.dp, ElectricCyan),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("pilot_take_control_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.TouchApp,
                                    contentDescription = null,
                                    tint = ElectricCyan,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (pilotTakeControl) "Control On" else "Take control",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ElectricCyan
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Quick URL Presets
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(QUICK_URLS) { (label, url) ->
                    Surface(
                        color = SurfaceSlate,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, OutlineSubtle),
                        modifier = Modifier.clickable {
                            urlDraft = url
                            viewModel.updatePilotUrl(url)
                            webViewRef?.loadUrl(url)
                        }
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = ElectricCyan,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Address Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedTextField(
                    value = urlDraft,
                    onValueChange = { urlDraft = it },
                    singleLine = true,
                    placeholder = { Text("Enter https:// URL") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricCyan,
                        unfocusedBorderColor = OutlineSubtle,
                        focusedContainerColor = SurfaceSlate,
                        unfocusedContainerColor = SurfaceSlate
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pilot_url_input")
                )
                IconButton(
                    onClick = {
                        viewModel.updatePilotUrl(urlDraft)
                        webViewRef?.loadUrl(viewModel.pilotUrl.value)
                    },
                    modifier = Modifier.testTag("pilot_go_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = "Open URL",
                        tint = ElectricCyan
                    )
                }
                IconButton(onClick = { webViewRef?.reload() }) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Reload page",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (webProgress in 1..99) {
                LinearProgressIndicator(
                    progress = { webProgress / 100f },
                    color = ElectricCyan,
                    trackColor = SurfaceSlate,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Embedded Real WebView
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(SurfaceSlate)
            ) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    val u = url.orEmpty()
                                    val t = view?.title.orEmpty()
                                    if (u.isNotBlank()) {
                                        viewModel.updatePilotPageMeta(u, t)
                                    }
                                }
                            }
                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    webProgress = newProgress
                                }
                            }
                            loadUrl(pilotUrl)
                            webViewRef = this
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Bottom AI Inspect Bar + Report Drawer
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = goalInput,
                        onValueChange = { goalInput = it },
                        singleLine = true,
                        label = { Text("Agent Goal") },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = PlasmaViolet,
                            unfocusedBorderColor = OutlineSubtle,
                            focusedContainerColor = SurfaceSlate,
                            unfocusedContainerColor = SurfaceSlate
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    GlowingPrimaryButton(
                        text = if (pilotWorking) "..." else "Audit",
                        icon = Icons.Rounded.AutoAwesome,
                        enabled = !pilotWorking,
                        accent = PlasmaViolet,
                        onClick = {
                            val wv = webViewRef
                            if (wv != null) {
                                wv.evaluateJavascript(
                                    "(function(){return document.body ? document.body.innerText.slice(0,3500) : '';})()"
                                ) { raw ->
                                    val clean = raw
                                        ?.removeSurrounding("\"")
                                        ?.replace("\\n", "\n")
                                        ?.replace("\\\"", "\"")
                                        .orEmpty()
                                    viewModel.analyzeCurrentPage(
                                        url = wv.url ?: pilotUrl,
                                        title = wv.title ?: pilotTitle,
                                        snippet = clean,
                                        goal = goalInput
                                    )
                                }
                            }
                        },
                        modifier = Modifier.testTag("pilot_audit_button")
                    )
                }

                if (pilotError != null) {
                    Text(
                        text = pilotError.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = AlertCoral
                    )
                }

                AnimatedVisibility(visible = !pilotAnalysis.isNullOrBlank()) {
                    GlassCard(
                        borderColor = PlasmaViolet.copy(alpha = 0.45f),
                        contentPadding = PaddingValues(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "PILOT INTELLIGENCE REPORT",
                                style = MaterialTheme.typography.labelSmall,
                                color = ElectricCyan
                            )
                            IconButton(
                                onClick = {
                                    SafeIntents.copyToClipboard(
                                        context,
                                        "Pilot Report",
                                        pilotAnalysis.orEmpty()
                                    )
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = "Copy report",
                                    tint = ElectricCyan,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Text(
                            text = pilotAnalysis.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 6,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (pilotLogs.isNotEmpty()) {
                    Text(
                        text = "LATEST: [${pilotLogs.first().action}] ${pilotLogs.first().detail}",
                        style = MaterialTheme.typography.labelSmall,
                        color = SignalEmerald,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        } else {
            // CONTENT STUDIO MODE (Video-1 YouTube Shorts / Social Automation Packager)
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    GlassCard(borderColor = ElectricCyan.copy(alpha = 0.38f)) {
                        Text(
                            text = "Autonomous Content Studio",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Generate viral YouTube Shorts titles, hooks, script outlines, SEO tags, hashtags, and comment replies powered by Gemini — saved to your Vault.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedTextField(
                            value = topicInput,
                            onValueChange = { topicInput = it },
                            label = { Text("Video or Reel Topic") },
                            placeholder = { Text("e.g. Fake delivery SMS scam alert") },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ElectricCyan,
                                unfocusedBorderColor = OutlineSubtle,
                                focusedContainerColor = SurfaceElevated,
                                unfocusedContainerColor = SurfaceElevated
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("studio_topic_input")
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        GlowingPrimaryButton(
                            text = if (campaignLoading) "Generating SEO Package..." else "Generate Studio Pack",
                            icon = Icons.Rounded.AutoAwesome,
                            enabled = !campaignLoading,
                            onClick = { viewModel.generateContentCampaign(topicInput) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("studio_generate_button")
                        )
                        if (pilotError != null) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = pilotError.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = AlertCoral
                            )
                        }
                    }
                }

                generatedCampaign?.let { campaign ->
                    item {
                        CampaignDetailCard(
                            campaign = campaign,
                            onCopyAll = {
                                val full = buildCampaignText(campaign)
                                SafeIntents.copyToClipboard(context, "Campaign", full)
                            },
                            onShare = {
                                SafeIntents.shareText(
                                    context,
                                    campaign.title,
                                    buildCampaignText(campaign)
                                )
                            },
                            onOpenStudio = {
                                mode = 0
                                viewModel.updatePilotUrl("https://studio.youtube.com")
                                webViewRef?.loadUrl("https://studio.youtube.com")
                            }
                        )
                    }
                }

                item {
                    Text(
                        text = "SAVED CAMPAIGNS",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                when (val state = savedCampaignsState) {
                    is DataUiState.Loading -> {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = ElectricCyan)
                            }
                        }
                    }
                    is DataUiState.Error -> {
                        item {
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = AlertCoral
                            )
                        }
                    }
                    is DataUiState.Success -> {
                        if (state.data.isEmpty()) {
                            item {
                                GlassCard {
                                    Text(
                                        text = "No campaigns yet. Generate your first YouTube Shorts SEO pack above!",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else {
                            items(state.data, key = { it.id }) { camp ->
                                GlassCard {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = camp.title,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = ElectricCyan
                                            )
                                            Text(
                                                text = camp.topic,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                SafeIntents.copyToClipboard(
                                                    context,
                                                    "Campaign",
                                                    buildCampaignText(camp)
                                                )
                                            }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.ContentCopy,
                                                contentDescription = "Copy campaign",
                                                tint = ElectricCyan
                                            )
                                        }
                                        IconButton(
                                            onClick = { viewModel.deleteCampaign(camp.id) }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = "Delete campaign",
                                                tint = AlertCoral
                                            )
                                        }
                                    }
                                    if (camp.hashtags.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            camp.hashtags.take(6).forEach { tag ->
                                                StatusBadge(tag, PlasmaViolet)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModePillButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (selected) PlasmaViolet.copy(alpha = 0.22f) else SurfaceSlate,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (selected) PlasmaViolet else OutlineSubtle),
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) ElectricCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CampaignDetailCard(
    campaign: ContentCampaign,
    onCopyAll: () -> Unit,
    onShare: () -> Unit,
    onOpenStudio: () -> Unit
) {
    GlassCard(borderColor = SignalEmerald.copy(alpha = 0.45f)) {
        StatusBadge("READY TO PUBLISH", SignalEmerald)
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = campaign.title,
            style = MaterialTheme.typography.titleLarge,
            color = ElectricCyan
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "2s Viral Hook",
            style = MaterialTheme.typography.labelSmall,
            color = PlasmaViolet
        )
        Text(
            text = campaign.hook,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "Script Beats",
            style = MaterialTheme.typography.labelSmall,
            color = PlasmaViolet
        )
        campaign.scriptOutline.forEachIndexed { idx, beat ->
            Text(
                text = "${idx + 1}. $beat",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "Description",
            style = MaterialTheme.typography.labelSmall,
            color = PlasmaViolet
        )
        Text(
            text = campaign.description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "Pinned Comment Reply",
            style = MaterialTheme.typography.labelSmall,
            color = PlasmaViolet
        )
        Text(
            text = campaign.commentReply,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(10.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            campaign.hashtags.forEach { StatusBadge(it, ElectricCyan) }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onCopyAll,
                border = BorderStroke(1.dp, ElectricCyan),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.ContentCopy, null, tint = ElectricCyan, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Copy", color = ElectricCyan)
            }
            OutlinedButton(
                onClick = onShare,
                border = BorderStroke(1.dp, PlasmaViolet),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Share, null, tint = PlasmaViolet, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Share", color = PlasmaViolet)
            }
            GlowingPrimaryButton(
                text = "Studio",
                onClick = onOpenStudio,
                accent = SignalEmerald,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

private fun buildCampaignText(c: ContentCampaign): String = buildString {
    appendLine("TITLE: ${c.title}")
    appendLine()
    appendLine("HOOK: ${c.hook}")
    appendLine()
    appendLine("SCRIPT OUTLINE:")
    c.scriptOutline.forEachIndexed { i, s -> appendLine("${i + 1}. $s") }
    appendLine()
    appendLine("DESCRIPTION:")
    appendLine(c.description)
    appendLine()
    appendLine("HASHTAGS: ${c.hashtags.joinToString(" ")}")
    appendLine("TAGS: ${c.tags.joinToString(", ")}")
    appendLine()
    appendLine("PINNED COMMENT: ${c.commentReply}")
}
