package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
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
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.DataUiState
import com.example.data.GuardianConfig
import com.example.data.RiskLevel
import com.example.data.ThreatScan
import com.example.device.DeviceTelemetryReader
import com.example.device.SafeIntents
import com.example.ui.components.GlassCard
import com.example.ui.components.GlowingPrimaryButton
import com.example.ui.components.StatusBadge
import com.example.ui.components.TelemetryPill
import com.example.ui.theme.AlertCoral
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.OutlineSubtle
import com.example.ui.theme.PlasmaViolet
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceSlate
import com.example.ui.theme.VoidObsidian
import com.example.ui.viewmodel.OmniViewModel

@Composable
fun GuardianScreen(
    viewModel: OmniViewModel,
    onStartSiren: () -> Unit,
    onStopSiren: () -> Unit,
    onSpeak: (String) -> Unit
) {
    val context = LocalContext.current
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val sirenActive by viewModel.sirenActive.collectAsStateWithLifecycle()
    val alertDraft by viewModel.emergencyAlertDraft.collectAsStateWithLifecycle()
    val configUi by viewModel.guardianConfigState.collectAsStateWithLifecycle()
    val threatLoading by viewModel.threatLoading.collectAsStateWithLifecycle()
    val latestThreat by viewModel.latestThreat.collectAsStateWithLifecycle()
    val threatError by viewModel.threatError.collectAsStateWithLifecycle()
    val threatsUi by viewModel.threatsState.collectAsStateWithLifecycle()

    val savedCfg = (configUi as? DataUiState.Success)?.data ?: GuardianConfig()
    var triggerPhrase by remember(savedCfg.triggerPhrase) { mutableStateOf(savedCfg.triggerPhrase) }
    var contactName by remember(savedCfg.contactName) { mutableStateOf(savedCfg.contactName) }
    var contactPhone by remember(savedCfg.contactPhone) { mutableStateOf(savedCfg.contactPhone) }
    var autoSpeak by remember(savedCfg.autoSpeakAlert) { mutableStateOf(savedCfg.autoSpeakAlert) }

    var scanText by remember { mutableStateOf("") }
    var scanBitmap by remember { mutableStateOf<Bitmap?>(null) }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val ok = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (ok) {
            viewModel.updateTelemetry(DeviceTelemetryReader.fetchBestLastKnownLocation(context))
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scanBitmap = SafeIntents.decodeScaledBitmap(context, uri, 1024)
        }
    }

    LaunchedEffect(Unit) {
        val (pct, charging) = DeviceTelemetryReader.readBattery(context)
        val hasFine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (hasFine) {
            viewModel.updateTelemetry(DeviceTelemetryReader.fetchBestLastKnownLocation(context))
        } else {
            viewModel.updateTelemetry(telemetry.copy(batteryPercent = pct, isCharging = charging))
        }
    }

    val strobeAlpha = if (sirenActive) {
        val strobeTransition = rememberInfiniteTransition(label = "siren_strobe")
        val anim by strobeTransition.animateFloat(
            initialValue = 0.08f,
            targetValue = 0.42f,
            animationSpec = infiniteRepeatable(tween(380), RepeatMode.Reverse),
            label = "strobe_alpha"
        )
        anim
    } else 0f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidObsidian)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Hero Banner (img_guardian_radar)
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(152.dp)
                        .clip(RoundedCornerShape(22.dp))
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_guardian_radar),
                        contentDescription = "Guardian Radar Shield",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        VoidObsidian.copy(alpha = 0.25f),
                                        VoidObsidian.copy(alpha = 0.88f)
                                    )
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(16.dp)
                    ) {
                        StatusBadge("HELP-KAIRO RADAR & SHIELD", SignalEmerald)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Guardian Defense Center",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Real battery/GPS lost-phone alerts, siren finder & scam shield",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Live Telemetry Pills (Real Android BatteryManager & LocationManager)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TelemetryPill(
                        label = if (telemetry.isCharging) "Charging" else "Battery",
                        value = "${telemetry.batteryPercent}%",
                        icon = if (telemetry.isCharging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
                        accent = if (telemetry.batteryPercent <= 20) AlertCoral else SignalEmerald,
                        modifier = Modifier.weight(1f)
                    )
                    TelemetryPill(
                        label = "GPS Fix",
                        value = if (telemetry.latitude != null) "LOCKED" else "STANDBY",
                        icon = Icons.Rounded.LocationOn,
                        accent = if (telemetry.latitude != null) ElectricCyan else AmberWarn,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Lost-Phone Actions Card (Video-2 "Help Max" workflow)
            item {
                GlassCard(borderColor = SignalEmerald.copy(alpha = 0.42f)) {
                    Text(
                        text = "Lost-Phone Emergency Locator",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = telemetry.mapsUrl?.let { "Last Fix: $it" } ?: telemetry.locationStatus,
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricCyan
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val hasFine = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.ACCESS_FINE_LOCATION
                                ) == PackageManager.PERMISSION_GRANTED
                                val hasCoarse = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasFine || hasCoarse) {
                                    viewModel.updateTelemetry(
                                        DeviceTelemetryReader.fetchBestLastKnownLocation(context)
                                    )
                                } else {
                                    locationPermissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                        )
                                    )
                                }
                            },
                            border = BorderStroke(1.dp, ElectricCyan),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("locate_phone_button")
                        ) {
                            Icon(Icons.Rounded.LocationOn, null, tint = ElectricCyan, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Locate", color = ElectricCyan)
                        }
                        GlowingPrimaryButton(
                            text = if (sirenActive) "Stop Siren" else "Ring Siren",
                            icon = Icons.Rounded.NotificationsActive,
                            accent = if (sirenActive) AlertCoral else AmberWarn,
                            onClick = { if (sirenActive) onStopSiren() else onStartSiren() },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("siren_toggle_button")
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    GlowingPrimaryButton(
                        text = "Trigger \"${savedCfg.triggerPhrase}\" Alert",
                        icon = Icons.Rounded.Send,
                        accent = SignalEmerald,
                        onClick = {
                            viewModel.updateTelemetry(
                                DeviceTelemetryReader.fetchBestLastKnownLocation(context)
                            )
                            viewModel.triggerEmergencyAlertDraft(onSpeak = onSpeak)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("trigger_help_omni_button")
                    )

                    AnimatedVisibility(visible = !alertDraft.isNullOrBlank()) {
                        Surface(
                            color = AlertCoral.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, AlertCoral.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = alertDraft.orEmpty(),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            SafeIntents.openSmsDraft(
                                                context,
                                                savedCfg.contactPhone,
                                                alertDraft.orEmpty()
                                            )
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = SignalEmerald,
                                            contentColor = VoidObsidian
                                        ),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Send SMS")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            SafeIntents.shareText(
                                                context,
                                                "Kairo Emergency Alert",
                                                alertDraft.orEmpty()
                                            )
                                        },
                                        border = BorderStroke(1.dp, ElectricCyan),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.Share, null, tint = ElectricCyan, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Share", color = ElectricCyan)
                                    }
                                    telemetry.mapsUrl?.let { mapUrl ->
                                        IconButton(
                                            onClick = { SafeIntents.openUrl(context, mapUrl) }
                                        ) {
                                            Icon(
                                                Icons.Rounded.OpenInNew,
                                                contentDescription = "Open Maps",
                                                tint = ElectricCyan
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Trigger Config Card
            item {
                GlassCard {
                    Text(
                        text = "Emergency Trigger Setup",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = triggerPhrase,
                        onValueChange = { triggerPhrase = it },
                        label = { Text("Secret Trigger Phrase") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricCyan,
                            unfocusedBorderColor = OutlineSubtle,
                            focusedContainerColor = SurfaceElevated,
                            unfocusedContainerColor = SurfaceElevated
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = contactName,
                            onValueChange = { contactName = it },
                            label = { Text("Trusted Contact") },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ElectricCyan,
                                unfocusedBorderColor = OutlineSubtle,
                                focusedContainerColor = SurfaceElevated,
                                unfocusedContainerColor = SurfaceElevated
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = contactPhone,
                            onValueChange = { contactPhone = it },
                            label = { Text("Phone #") },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ElectricCyan,
                                unfocusedBorderColor = OutlineSubtle,
                                focusedContainerColor = SurfaceElevated,
                                unfocusedContainerColor = SurfaceElevated
                            ),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Speak alert aloud via TTS",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Switch(checked = autoSpeak, onCheckedChange = { autoSpeak = it })
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = {
                            viewModel.saveGuardianConfig(
                                GuardianConfig(
                                    triggerPhrase = triggerPhrase,
                                    contactName = contactName,
                                    contactPhone = contactPhone,
                                    autoSpeakAlert = autoSpeak
                                )
                            )
                        },
                        border = BorderStroke(1.dp, ElectricCyan),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("save_guardian_config_button")
                    ) {
                        Icon(Icons.Rounded.Save, null, tint = ElectricCyan, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save Guardian Profile", color = ElectricCyan)
                    }
                }
            }

            // Defensive Scam & Link Shield (KaliGPT + SK-Vision safe defensive side)
            item {
                GlassCard(borderColor = PlasmaViolet.copy(alpha = 0.45f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = PlasmaViolet,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = "Defensive Scam & Link Shield",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Paste a suspicious SMS, link, or WhatsApp screenshot for an instant Gemini threat audit.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = scanText,
                        onValueChange = { scanText = it },
                        label = { Text("Message or URL to inspect") },
                        placeholder = { Text("e.g. Your package is held, pay $2 at...") },
                        minLines = 2,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = PlasmaViolet,
                            unfocusedBorderColor = OutlineSubtle,
                            focusedContainerColor = SurfaceElevated,
                            unfocusedContainerColor = SurfaceElevated
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("threat_scan_input")
                    )
                    AnimatedVisibility(visible = scanBitmap != null) {
                        scanBitmap?.let { bmp ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(top = 8.dp)
                            ) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Screenshot for audit",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Screenshot attached",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ElectricCyan,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { scanBitmap = null }) {
                                    Icon(Icons.Rounded.Close, "Remove screenshot", tint = AlertCoral)
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                photoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            border = BorderStroke(1.dp, PlasmaViolet),
                            modifier = Modifier.height(50.dp)
                        ) {
                            Icon(Icons.Rounded.ImageSearch, "Attach screenshot", tint = PlasmaViolet)
                        }
                        GlowingPrimaryButton(
                            text = if (threatLoading) "Scanning..." else "Run Security Audit",
                            icon = Icons.Rounded.Security,
                            accent = PlasmaViolet,
                            enabled = !threatLoading,
                            onClick = { viewModel.analyzeThreat(scanText, scanBitmap) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("run_threat_scan_button")
                        )
                    }
                    if (threatError != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = threatError.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = AlertCoral
                        )
                    }
                }
            }

            latestThreat?.let { scan ->
                item {
                    ThreatReportCard(
                        scan = scan,
                        onCopy = {
                            SafeIntents.copyToClipboard(
                                context,
                                "Threat Verdict",
                                "${scan.riskLevel} (${scan.threatScore}/100): ${scan.verdict}"
                            )
                        }
                    )
                }
            }

            item {
                Text(
                    text = "RECENT THREAT SCANS",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            when (val st = threatsUi) {
                is DataUiState.Loading -> {
                    item {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = PlasmaViolet)
                        }
                    }
                }
                is DataUiState.Error -> {
                    item { Text(st.message, color = AlertCoral, style = MaterialTheme.typography.bodyMedium) }
                }
                is DataUiState.Success -> {
                    if (st.data.isEmpty()) {
                        item {
                            GlassCard {
                                Text(
                                    text = "No security scans yet. Test any suspicious link or SMS above!",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        items(st.data, key = { it.id }) { scan ->
                            val color = riskColor(scan.resolvedRiskLevel())
                            GlassCard(borderColor = color.copy(alpha = 0.35f)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            StatusBadge("${scan.resolvedRiskLevel().label} ${scan.threatScore}", color)
                                            Text(
                                                text = scan.category,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = scan.verdict,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    IconButton(onClick = { viewModel.deleteThreat(scan.id) }) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete scan",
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

        // Full-Screen Siren Strobe Overlay
        AnimatedVisibility(visible = sirenActive) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(AlertCoral.copy(alpha = strobeAlpha)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    color = VoidObsidian.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(2.dp, AlertCoral),
                    modifier = Modifier.padding(24.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = "Siren Active",
                            tint = AlertCoral,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "FIND MY PHONE SIREN",
                            style = MaterialTheme.typography.headlineSmall,
                            color = AlertCoral
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        GlowingPrimaryButton(
                            text = "Silence Alarm",
                            accent = AlertCoral,
                            onClick = onStopSiren,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ThreatReportCard(
    scan: ThreatScan,
    onCopy: () -> Unit
) {
    val color = riskColor(scan.resolvedRiskLevel())
    GlassCard(borderColor = color.copy(alpha = 0.65f)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (scan.resolvedRiskLevel() == RiskLevel.SAFE) {
                        Icons.Rounded.CheckCircle
                    } else {
                        Icons.Rounded.Warning
                    },
                    contentDescription = null,
                    tint = color
                )
                Text(
                    text = "${scan.resolvedRiskLevel().label.uppercase()} • ${scan.threatScore}/100",
                    style = MaterialTheme.typography.titleMedium,
                    color = color,
                    fontWeight = FontWeight.Bold
                )
            }
            IconButton(onClick = onCopy) {
                Icon(Icons.Rounded.ContentCopy, "Copy verdict", tint = ElectricCyan)
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { scan.threatScore.coerceIn(0, 100) / 100f },
            color = color,
            trackColor = SurfaceSlate,
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = scan.category,
            style = MaterialTheme.typography.labelMedium,
            color = ElectricCyan
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = scan.verdict,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (scan.redFlags.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Text("RED FLAGS", style = MaterialTheme.typography.labelSmall, color = AlertCoral)
            scan.redFlags.forEach { flag ->
                Text("• $flag", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            }
        }
        if (scan.safeSteps.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Text("SAFE NEXT STEPS", style = MaterialTheme.typography.labelSmall, color = SignalEmerald)
            scan.safeSteps.forEach { step ->
                Text("• $step", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

private fun riskColor(level: RiskLevel): Color = when (level) {
    RiskLevel.SAFE -> SignalEmerald
    RiskLevel.CAUTION -> AmberWarn
    RiskLevel.HIGH -> AlertCoral
    RiskLevel.CRITICAL -> AlertCoral
}
