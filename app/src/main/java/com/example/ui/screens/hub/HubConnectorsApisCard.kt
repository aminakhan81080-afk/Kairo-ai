package com.example.ui.screens.hub

import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Api
import androidx.compose.material.icons.rounded.Cable
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Visibility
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.hub.ApiProviderConfig
import com.example.hub.ConnectorItem
import com.example.hub.CustomApiClient
import com.example.hub.CustomApiStore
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
import com.example.ui.theme.VoidObsidian
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
fun HubConnectorsAndApisSection(
    onAskCoreChat: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val apiStore = remember(context) { CustomApiStore(context) }

    var providers by remember { mutableStateOf(apiStore.loadProviders()) }
    var activeId by remember { mutableStateOf(apiStore.loadActiveProviderId()) }
    var editingProviderId by remember { mutableStateOf<String?>(CustomApiStore.UNIVERSAL_BRIDGE_ID) }
    var testStatus by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }

    var connectors by remember { mutableStateOf(apiStore.loadConnectors()) }
    var searchQuery by remember { mutableStateOf("") }
    var showAddConnector by remember { mutableStateOf(false) }
    var newConnName by remember { mutableStateOf("") }
    var newConnUrl by remember { mutableStateOf("") }
    var newConnKey by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // 1. CUSTOM AI APIs & BRIDGE CONNECTOR (Universal URL+Key, OpenAI, OpenRouter, Groq)
        GlassCard(borderColor = ElectricCyan.copy(alpha = 0.45f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Api, contentDescription = "AI Providers", tint = ElectricCyan, modifier = Modifier.size(20.dp))
                    Text("AI APIs & Custom Bridge", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                }
                StatusBadge(text = "MULTI-LLM", color = ElectricCyan)
            }
            Text(
                text = "Use Kairo Built-in Gemini (free) OR connect your own Bridge URL + API Key, OpenAI, OpenRouter, or Groq.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(10.dp))

            providers.forEach { p ->
                val isActive = p.id == activeId
                val isExpanded = editingProviderId == p.id
                var urlDraft by remember(p.id, p.baseUrl) { mutableStateOf(p.baseUrl) }
                var keyDraft by remember(p.id, p.apiKey) { mutableStateOf(p.apiKey) }
                var modelDraft by remember(p.id, p.model) { mutableStateOf(p.model) }

                Surface(
                    onClick = { editingProviderId = if (isExpanded) null else p.id },
                    color = if (isActive) CyanContainer.copy(alpha = 0.6f) else SurfaceElevated,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, if (isActive) ElectricCyan else OutlineSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .testTag("api_provider_${p.id}")
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(p.name, style = MaterialTheme.typography.bodyMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                                Text(
                                    text = if (p.isBuiltinGemini) "Default • Firebase AI Logic (No Key Needed)" else "${p.model.ifBlank { "default" }} • ${if (p.apiKey.isNotBlank()) "Key Saved" else "No Key"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isActive) ElectricCyan else TextSecondary
                                )
                            }
                            if (isActive) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = "Active provider", tint = SignalEmerald, modifier = Modifier.size(20.dp))
                            }
                        }

                        AnimatedVisibility(visible = isExpanded) {
                            Column(modifier = Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (!p.isBuiltinGemini) {
                                    OutlinedTextField(
                                        value = urlDraft,
                                        onValueChange = { urlDraft = it },
                                        label = { Text(if (p.isUniversalBridge) "Bridge HTTPS URL" else "Base HTTPS URL") },
                                        placeholder = { Text(if (p.isUniversalBridge) "https://your-server.com (or /api/... path)" else "https://api.openai.com/v1") },
                                        singleLine = true,
                                        colors = fieldColors(ElectricCyan),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth().testTag("api_url_${p.id}")
                                    )
                                    OutlinedTextField(
                                        value = keyDraft,
                                        onValueChange = { keyDraft = it },
                                        label = { Text("API Key (stored privately on device)") },
                                        singleLine = true,
                                        visualTransformation = PasswordVisualTransformation(),
                                        colors = fieldColors(ElectricCyan),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth().testTag("api_key_${p.id}")
                                    )
                                    OutlinedTextField(
                                        value = modelDraft,
                                        onValueChange = { modelDraft = it },
                                        label = { Text("Model ID") },
                                        singleLine = true,
                                        colors = fieldColors(ElectricCyan),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    GlowingPrimaryButton(
                                        text = if (isActive) "Active Provider" else "Use This AI",
                                        accent = SignalEmerald,
                                        onClick = {
                                            val updatedCfg = if (p.isBuiltinGemini) p else p.copy(
                                                baseUrl = urlDraft.trim(),
                                                apiKey = keyDraft.trim(),
                                                model = modelDraft.trim()
                                            )
                                            providers = apiStore.saveProvider(updatedCfg)
                                            apiStore.saveActiveProviderId(p.id)
                                            activeId = p.id
                                            Toast.makeText(context, "${p.name} set active", Toast.LENGTH_SHORT).show()
                                        },
                                        modifier = Modifier.weight(1f).testTag("api_save_${p.id}")
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            val cfg = if (p.isBuiltinGemini) p else p.copy(
                                                baseUrl = urlDraft.trim(),
                                                apiKey = keyDraft.trim(),
                                                model = modelDraft.trim()
                                            )
                                            providers = apiStore.saveProvider(cfg)
                                            testing = true
                                            testStatus = "Testing ${p.name}..."
                                            scope.launch {
                                                val res = CustomApiClient.testConnection(cfg, apiStore)
                                                testing = false
                                                testStatus = res.fold(
                                                    onSuccess = { "✅ $it" },
                                                    onFailure = { "⚠️ ${it.localizedMessage ?: "Failed"}" }
                                                )
                                            }
                                        },
                                        border = BorderStroke(1.dp, ElectricCyan),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.height(50.dp)
                                    ) {
                                        if (testing) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = ElectricCyan)
                                        } else {
                                            Text("Test", color = ElectricCyan, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (!testStatus.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = testStatus.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (testStatus.orEmpty().startsWith("✅")) SignalEmerald else AlertCoral
                )
            }
        }

        // 2. CLAUDE-STYLE CONNECTORS DIRECTORY + ADD CUSTOM CONNECTOR
        GlassCard(borderColor = PlasmaViolet.copy(alpha = 0.45f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Cable, contentDescription = "Connectors", tint = PlasmaViolet, modifier = Modifier.size(20.dp))
                    Text("Connectors", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = { showAddConnector = !showAddConnector },
                    border = BorderStroke(1.dp, PlasmaViolet),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("connectors_add_toggle")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add custom connector", tint = PlasmaViolet, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.size(4.dp))
                    Text("Custom", color = PlasmaViolet, style = MaterialTheme.typography.labelMedium)
                }
            }
            Text(
                text = "${connectors.count { it.connected }} connected • Browse apps or add custom HTTPS webhook/API connectors.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            AnimatedVisibility(visible = showAddConnector) {
                Column(modifier = Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newConnName,
                        onValueChange = { newConnName = it },
                        label = { Text("Connector Name") },
                        singleLine = true,
                        colors = fieldColors(PlasmaViolet),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("connector_new_name")
                    )
                    OutlinedTextField(
                        value = newConnUrl,
                        onValueChange = { newConnUrl = it },
                        label = { Text("HTTPS Endpoint URL") },
                        singleLine = true,
                        colors = fieldColors(PlasmaViolet),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("connector_new_url")
                    )
                    OutlinedTextField(
                        value = newConnKey,
                        onValueChange = { newConnKey = it },
                        label = { Text("Optional Bearer Token / Key") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        colors = fieldColors(PlasmaViolet),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    GlowingPrimaryButton(
                        text = "Add Custom Connector",
                        accent = PlasmaViolet,
                        onClick = {
                            if (newConnName.isBlank() || !newConnUrl.trim().startsWith("https://")) {
                                Toast.makeText(context, "Enter a name and valid https:// URL", Toast.LENGTH_SHORT).show()
                                return@GlowingPrimaryButton
                            }
                            val created = ConnectorItem(
                                id = "cn_${UUID.randomUUID().toString().replace("-", "").take(8)}",
                                name = newConnName.trim().take(36),
                                category = "Custom",
                                description = newConnUrl.trim(),
                                targetUrl = newConnUrl.trim(),
                                apiKey = newConnKey.trim(),
                                connected = true,
                                isCustom = true
                            )
                            val next = listOf(created) + connectors
                            connectors = next
                            apiStore.saveConnectors(next)
                            newConnName = ""
                            newConnUrl = ""
                            newConnKey = ""
                            showAddConnector = false
                        },
                        modifier = Modifier.fillMaxWidth().testTag("connector_save_button")
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search connectors (Gmail, Supabase, n8n...)") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = TextSecondary) },
                singleLine = true,
                colors = fieldColors(PlasmaViolet),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("connector_search_input")
            )
            Spacer(modifier = Modifier.height(8.dp))

            val filtered = connectors.filter {
                searchQuery.isBlank() ||
                    it.name.contains(searchQuery, ignoreCase = true) ||
                    it.category.contains(searchQuery, ignoreCase = true)
            }
            filtered.forEach { conn ->
                Surface(
                    color = SurfaceElevated,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, if (conn.connected) SignalEmerald.copy(alpha = 0.45f) else OutlineSubtle),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(conn.badgeColorHex).copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = conn.name.take(1).uppercase(),
                                style = MaterialTheme.typography.labelLarge,
                                color = Color(conn.badgeColorHex),
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(conn.name, style = MaterialTheme.typography.bodyMedium, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                            Text(conn.description, style = MaterialTheme.typography.labelSmall, color = TextSecondary, maxLines = 1)
                        }
                        IconButton(
                            onClick = {
                                if (conn.isCustom) {
                                    scope.launch {
                                        val res = CustomApiClient.pingConnector(conn)
                                        Toast.makeText(
                                            context,
                                            res.fold({ "${conn.name}: $it" }, { "Ping error: ${it.localizedMessage}" }),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                } else {
                                    runCatching {
                                        val intent = when {
                                            conn.targetUrl == "calendar://new" -> Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
                                            conn.targetUrl.startsWith("mailto:") -> Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
                                            else -> Intent(Intent.ACTION_VIEW, Uri.parse(conn.targetUrl))
                                        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        context.startActivity(intent)
                                    }.onFailure {
                                        Toast.makeText(context, "${conn.name} unavailable", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        ) {
                            Icon(Icons.Rounded.OpenInNew, contentDescription = "Open ${conn.name}", tint = ElectricCyan, modifier = Modifier.size(18.dp))
                        }
                        if (conn.isCustom) {
                            IconButton(onClick = {
                                val next = connectors.filterNot { it.id == conn.id }
                                connectors = next
                                apiStore.saveConnectors(next)
                            }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete connector", tint = TextSecondary, modifier = Modifier.size(18.dp))
                            }
                        }
                        Switch(
                            checked = conn.connected,
                            onCheckedChange = { checked ->
                                val next = connectors.map { if (it.id == conn.id) it.copy(connected = checked) else it }
                                connectors = next
                                apiStore.saveConnectors(next)
                                if (checked) {
                                    val msg = if (conn.isCustom) {
                                        "${conn.name} enabled — tap icon to ping endpoint."
                                    } else {
                                        "${conn.name} pinned — tap icon to launch. Full account read/write needs service OAuth."
                                    }
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Note: Third-party OAuth/MCP write actions require each service's OAuth backend; built-in connectors open apps directly and custom HTTPS connectors ping/store real endpoints.",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )
        }

        // 3. VISION AR & CYBER DEFENSE TUTOR (Safe inspiration from SK-Vision & KaliGPT)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(
                onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                },
                color = SurfaceElevated,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.4f)),
                modifier = Modifier.weight(1f).testTag("sk_vision_media_card")
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.Visibility, contentDescription = "Vision AR", tint = ElectricCyan, modifier = Modifier.size(20.dp))
                    Text("Mixed-Reality Vision", style = MaterialTheme.typography.labelLarge, color = TextPrimary, fontWeight = FontWeight.Bold)
                    Text("Open floating media / pair with Live Call Vision photo Q&A.", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                }
            }
            Surface(
                onClick = {
                    onAskCoreChat("Act as a defensive cybersecurity tutor. Give me a beginner-friendly OWASP Top 10 and Linux hardening checklist with safe learning commands only.")
                },
                color = SurfaceElevated,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, SignalEmerald.copy(alpha = 0.4f)),
                modifier = Modifier.weight(1f).testTag("cyber_defense_tutor_card")
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.Security, contentDescription = "Cyber Defense Tutor", tint = SignalEmerald, modifier = Modifier.size(20.dp))
                    Text("Cyber Defense Tutor", style = MaterialTheme.typography.labelLarge, color = TextPrimary, fontWeight = FontWeight.Bold)
                    Text("Safe ethical learning, Linux defense & OWASP hardening guides.", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                }
            }
        }
    }
}

@Composable
private fun fieldColors(accent: Color) = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = accent,
    unfocusedBorderColor = OutlineSubtle,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    focusedContainerColor = VoidObsidian,
    unfocusedContainerColor = VoidObsidian
)
