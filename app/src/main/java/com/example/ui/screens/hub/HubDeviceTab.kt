package com.example.ui.screens.hub

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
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
import androidx.compose.runtime.LaunchedEffect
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
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.hub.BiometricLockHelper
import com.example.hub.ExpenseParser
import com.example.hub.HubViewModel
import com.example.hub.MediaDjHelper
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
import java.util.Locale

private val PLAYBOOK_SHORTCUTS = listOf(
    "wifi" to "Wi-Fi",
    "bluetooth" to "Bluetooth",
    "display" to "Display",
    "sound" to "Sound",
    "battery_settings" to "Battery",
    "camera" to "Camera",
    "maps" to "Maps",
    "youtube" to "YouTube",
    "whatsapp" to "WhatsApp",
    "dialer" to "Dialer",
    "calculator" to "Calculator",
    "calendar" to "Calendar"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HubDeviceTab(viewModel: HubViewModel) {
    val context = LocalContext.current
    val diag by viewModel.diagnostics.collectAsStateWithLifecycle()
    val torchOn by viewModel.torchOn.collectAsStateWithLifecycle()
    val fastOutcome by viewModel.fastOutcome.collectAsStateWithLifecycle()
    val expenses by viewModel.expenses.collectAsStateWithLifecycle()
    val receiptLoading by viewModel.receiptLoading.collectAsStateWithLifecycle()
    val privateUnlocked by viewModel.privateUnlocked.collectAsStateWithLifecycle()

    var fastInput by rememberSaveable { mutableStateOf("") }
    var expenseInput by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(Unit) {
        viewModel.refreshDiagnostics(context)
    }

    val receiptPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            }.getOrNull()?.let { bmp ->
                viewModel.scanReceipt(bmp)
            }
        }
    }

    val ramRatio = if (diag.ramTotalMb > 0) (diag.ramUsedMb.toFloat() / diag.ramTotalMb.toFloat()).coerceIn(0f, 1f) else 0f
    val storageUsedRatio = if (diag.storageTotalGb > 0f) ((diag.storageTotalGb - diag.storageFreeGb) / diag.storageTotalGb).coerceIn(0f, 1f) else 0f

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // 0. FULL PERMISSIONS & SYSTEM CONTROL CENTER
        HubPermissionsCard(viewModel = viewModel)

        // 1. REAL HARDWARE DIAGNOSTICS + TORCH
        GlassCard(borderColor = ElectricCyan.copy(alpha = 0.35f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Live Hardware Console", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                    Text("${diag.deviceModel} • ${diag.androidVersion}", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
                IconButton(
                    onClick = { viewModel.refreshDiagnostics(context) },
                    modifier = Modifier.testTag("device_refresh_specs")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh device specs", tint = ElectricCyan)
                }
            }
            Spacer(modifier = Modifier.height(10.dp))

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TelemetryPill(
                    label = if (diag.isCharging) "Charging" else "Battery",
                    value = "${diag.batteryPercent}% • ${"%.1f".format(Locale.US, diag.batteryTempC)}°C",
                    icon = Icons.Rounded.BatteryChargingFull,
                    accent = if (diag.batteryPercent < 20) AlertCoral else SignalEmerald,
                    modifier = Modifier.weight(1f)
                )
                TelemetryPill(
                    label = "Health",
                    value = "${diag.batteryHealth} • ${diag.batteryVoltageMv}mV",
                    icon = Icons.Rounded.Bolt,
                    accent = AmberWarn,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Memory, contentDescription = "RAM", tint = ElectricCyan, modifier = Modifier.size(16.dp))
                Text(
                    "RAM: ${diag.ramUsedMb} / ${diag.ramTotalMb} MB",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { ramRatio },
                modifier = Modifier.fillMaxWidth(),
                color = ElectricCyan,
                trackColor = SurfaceElevated
            )

            Spacer(modifier = Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Storage, contentDescription = "Storage", tint = PlasmaViolet, modifier = Modifier.size(16.dp))
                Text(
                    "Storage Free: ${"%.1f".format(Locale.US, diag.storageFreeGb)} GB / ${"%.0f".format(Locale.US, diag.storageTotalGb)} GB",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { storageUsedRatio },
                modifier = Modifier.fillMaxWidth(),
                color = PlasmaViolet,
                trackColor = SurfaceElevated
            )

            Spacer(modifier = Modifier.height(12.dp))
            GlowingPrimaryButton(
                text = if (torchOn) "Flashlight ON — Tap to Turn Off" else "Turn Flashlight ON",
                icon = if (torchOn) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff,
                accent = if (torchOn) AmberWarn else ElectricCyan,
                onClick = { viewModel.toggleTorch(context) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("device_torch_toggle")
            )
        }

        // 2. FAST-PATH COMMAND BAR (Hinglish + Math + Units + Intents + Expenses)
        GlassCard(borderColor = PlasmaViolet.copy(alpha = 0.35f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Terminal, contentDescription = "Fast Command", tint = PlasmaViolet, modifier = Modifier.size(20.dp))
                Text("Fast-Path Command Bar", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
            }
            Text(
                text = "Runs instantly offline: torch on, alarm 7:30 am, youtube lo-fi, 18% of 2500, 10 km to miles, or chai 40.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = fastInput,
                onValueChange = { fastInput = it },
                placeholder = { Text("Type fast command, math, or expense...") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = PlasmaViolet,
                    unfocusedBorderColor = OutlineSubtle,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("device_fast_input")
            )
            Spacer(modifier = Modifier.height(8.dp))
            GlowingPrimaryButton(
                text = "Execute Instantly",
                accent = PlasmaViolet,
                onClick = {
                    viewModel.executeFastCommand(context, fastInput)
                    fastInput = ""
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("device_fast_run")
            )

            fastOutcome?.let { res ->
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = if (res.matched) SignalEmerald.copy(alpha = 0.12f) else SurfaceElevated,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, if (res.matched) SignalEmerald.copy(alpha = 0.5f) else OutlineSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(res.title, style = MaterialTheme.typography.labelLarge, color = if (res.matched) SignalEmerald else AmberWarn, fontWeight = FontWeight.Bold)
                        Text(res.detail, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                    }
                }
            }
        }

        // 3. SAFE APP PLAYBOOK LAUNCHER
        GlassCard(borderColor = OutlineSubtle) {
            Text("Quick App Playbooks", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PLAYBOOK_SHORTCUTS.forEach { (action, label) ->
                    Surface(
                        onClick = { viewModel.quickLaunchIntent(context, action, label) },
                        color = SurfaceElevated,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, OutlineSubtle),
                        modifier = Modifier.testTag("playbook_$action")
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = TextPrimary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)
                        )
                    }
                }
            }
        }

        // 3B. MEDIA DJ REMOTE CONTROLLER
        GlassCard(borderColor = ElectricCyan.copy(alpha = 0.35f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.MusicNote, contentDescription = "Media DJ", tint = ElectricCyan, modifier = Modifier.size(20.dp))
                Text("Media DJ Remote", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
            }
            Text("Controls Spotify, YouTube Music, or active audio with zero permissions.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { viewModel.sendMediaCommand(context, MediaDjHelper.Cmd.PREVIOUS) }, modifier = Modifier.testTag("media_prev")) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous track", tint = TextPrimary)
                }
                IconButton(onClick = { viewModel.sendMediaCommand(context, MediaDjHelper.Cmd.PLAY_PAUSE) }, modifier = Modifier.testTag("media_play_pause")) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Play or pause", tint = ElectricCyan)
                }
                IconButton(onClick = { viewModel.sendMediaCommand(context, MediaDjHelper.Cmd.NEXT) }, modifier = Modifier.testTag("media_next")) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Next track", tint = TextPrimary)
                }
                IconButton(onClick = { viewModel.sendMediaCommand(context, MediaDjHelper.Cmd.VOL_DOWN) }, modifier = Modifier.testTag("media_vol_down")) {
                    Icon(Icons.Rounded.VolumeDown, contentDescription = "Volume down", tint = TextSecondary)
                }
                IconButton(onClick = { viewModel.sendMediaCommand(context, MediaDjHelper.Cmd.VOL_UP) }, modifier = Modifier.testTag("media_vol_up")) {
                    Icon(Icons.Rounded.VolumeUp, contentDescription = "Volume up", tint = SignalEmerald)
                }
                IconButton(onClick = { viewModel.sendMediaCommand(context, MediaDjHelper.Cmd.MUTE) }, modifier = Modifier.testTag("media_mute")) {
                    Icon(Icons.Rounded.VolumeOff, contentDescription = "Toggle mute", tint = AmberWarn)
                }
            }
        }

        // 4. SMART EXPENSE PARSER & RECEIPT OCR (with optional Biometric/PIN Lock)
        GlassCard(borderColor = SignalEmerald.copy(alpha = 0.4f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.ReceiptLong, contentDescription = "Expense Tracker", tint = SignalEmerald, modifier = Modifier.size(20.dp))
                    Text("Smart Expense Parser", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                }
                IconButton(
                    onClick = {
                        if (privateUnlocked) {
                            viewModel.setPrivateLocked(true)
                        } else {
                            val act = findHostActivity(context)
                            if (act != null) {
                                BiometricLockHelper.verify(
                                    activity = act,
                                    title = "Unlock Expense Ledger",
                                    onSuccess = { viewModel.setPrivateLocked(false) },
                                    onError = {}
                                )
                            } else {
                                viewModel.setPrivateLocked(false)
                            }
                        }
                    },
                    modifier = Modifier.testTag("expense_biometric_lock")
                ) {
                    Icon(
                        imageVector = if (privateUnlocked) Icons.Rounded.Lock else Icons.Rounded.Fingerprint,
                        contentDescription = if (privateUnlocked) "Lock expense ledger" else "Unlock with fingerprint or PIN",
                        tint = if (privateUnlocked) TextSecondary else SignalEmerald
                    )
                }
            }
            if (!privateUnlocked) {
                Spacer(modifier = Modifier.height(8.dp))
                GlowingPrimaryButton(
                    text = "Unlock with Biometric / PIN",
                    icon = Icons.Rounded.Fingerprint,
                    accent = SignalEmerald,
                    onClick = {
                        val act = findHostActivity(context)
                        if (act != null) {
                            BiometricLockHelper.verify(
                                activity = act,
                                title = "Unlock Expense Ledger",
                                onSuccess = { viewModel.setPrivateLocked(false) },
                                onError = {}
                            )
                        } else {
                            viewModel.setPrivateLocked(false)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                color = CyanContainer.copy(alpha = 0.55f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = ExpenseParser.summarizeMonth(expenses),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextPrimary,
                    modifier = Modifier.padding(12.dp)
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = expenseInput,
                onValueChange = { expenseInput = it },
                placeholder = { Text("e.g., Chai 40, Uber 180, Recharge 299") },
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
                    .testTag("device_expense_input")
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlowingPrimaryButton(
                    text = "Log Text",
                    accent = SignalEmerald,
                    onClick = {
                        viewModel.parseAndAddExpenses(expenseInput)
                        expenseInput = ""
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("device_expense_add")
                )
                OutlinedButton(
                    onClick = {
                        receiptPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    enabled = !receiptLoading,
                    border = BorderStroke(1.dp, ElectricCyan),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                    modifier = Modifier
                        .height(50.dp)
                        .testTag("device_receipt_scan")
                ) {
                    if (receiptLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = ElectricCyan)
                    } else {
                        Icon(Icons.Rounded.CameraAlt, contentDescription = "Scan receipt photo", tint = ElectricCyan, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Scan Bill", color = ElectricCyan, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (expenses.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                expenses.take(12).forEach { e ->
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
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(e.merchant, style = MaterialTheme.typography.bodyMedium, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                    StatusBadge(text = e.category, color = ElectricCyan)
                                }
                                Text("${e.source} • ${e.txType}", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            }
                            Text(
                                text = (if (e.txType == "CREDIT") "+" else "-") + "₹${e.amount.toInt()}",
                                style = MaterialTheme.typography.titleSmall,
                                color = if (e.txType == "CREDIT") SignalEmerald else AlertCoral,
                                fontWeight = FontWeight.Bold
                            )
                            IconButton(onClick = { viewModel.deleteExpense(e.id) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete expense", tint = TextSecondary)
                            }
                        }
                    }
                }
            }
            }
        }
    }
}

private tailrec fun findHostActivity(ctx: Context?): Activity? = when (ctx) {
    is Activity -> ctx
    is ContextWrapper -> findHostActivity(ctx.baseContext)
    else -> null
}
