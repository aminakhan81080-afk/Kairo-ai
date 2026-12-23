package com.example.ui.screens.hub

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.accessibilityservice.AccessibilityService
import android.app.AppOpsManager
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.LocalEnterFloatingPip
import com.example.device.KairoAccessibilityService
import com.example.device.KairoNotificationListenerService
import com.example.hub.HubTab
import com.example.hub.HubViewModel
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

@Composable
fun HubPermissionsCard(viewModel: HubViewModel) {
    val context = LocalContext.current
    val enterFloatingPip = LocalEnterFloatingPip.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var refreshTick by remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val runtimePerms = remember {
        buildList {
            add(Manifest.permission.RECORD_AUDIO)
            add(Manifest.permission.CAMERA)
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            add(Manifest.permission.READ_CONTACTS)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_CONNECT)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
    }

    val multiLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshTick++
        Toast.makeText(context, "Permission status refreshed", Toast.LENGTH_SHORT).show()
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.selectTab(HubTab.IMAGE)
            Toast.makeText(context, "Photo access verified — ready in Image Studio", Toast.LENGTH_SHORT).show()
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importDocument(context, uri)
            viewModel.selectTab(HubTab.DOCS)
        }
    }

    val micOk = remember(refreshTick) { hasPerm(context, Manifest.permission.RECORD_AUDIO) }
    val camOk = remember(refreshTick) { hasPerm(context, Manifest.permission.CAMERA) }
    val locOk = remember(refreshTick) { hasPerm(context, Manifest.permission.ACCESS_FINE_LOCATION) || hasPerm(context, Manifest.permission.ACCESS_COARSE_LOCATION) }
    val contactsOk = remember(refreshTick) { hasPerm(context, Manifest.permission.READ_CONTACTS) }
    val bluetoothOk = remember(refreshTick) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            hasPerm(context, Manifest.permission.BLUETOOTH_CONNECT)
        } else true
    }
    val notifOk = remember(refreshTick) {
        val runtime = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            hasPerm(context, Manifest.permission.POST_NOTIFICATIONS)
        } else true
        runtime && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
    val pipSupported = remember { Build.VERSION.SDK_INT >= Build.VERSION_CODES.O }
    val usageOk = remember(refreshTick) { isUsageAccessGranted(context) }
    val batteryUnrestrictedOk = remember(refreshTick) { isIgnoringBatteryOpt(context) }
    val defaultAssistOk = remember(refreshTick) { isKairoDefaultAssistant(context) }
    val accessConnected by KairoAccessibilityService.connected.collectAsStateWithLifecycle()
    val notifConnected by KairoNotificationListenerService.connected.collectAsStateWithLifecycle()
    val recentNotifs by KairoNotificationListenerService.recent.collectAsStateWithLifecycle()
    val accessEnabled = remember(refreshTick, accessConnected) {
        isKairoAccessibilityEnabled(context) || accessConnected
    }
    val notifListenerEnabled = remember(refreshTick, notifConnected) {
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName) || notifConnected
    }
    val grantedRuntimeCount = listOf(micOk, camOk, locOk, contactsOk, bluetoothOk, notifOk).count { it }
    val totalRuntimeCount = 6
    val allRuntimeOk = grantedRuntimeCount == totalRuntimeCount

    GlassCard(borderColor = if (allRuntimeOk) SignalEmerald.copy(alpha = 0.55f) else AmberWarn.copy(alpha = 0.55f)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AdminPanelSettings,
                    contentDescription = "Permissions Control Center",
                    tint = if (allRuntimeOk) SignalEmerald else AmberWarn,
                    modifier = Modifier.size(22.dp)
                )
                Column {
                    Text(
                        text = "Permissions & Control Center",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Grant mic, camera, GPS, notifications, files, and system controls",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
            StatusBadge(
                text = if (allRuntimeOk) "CORE OK" else "ACTION",
                color = if (allRuntimeOk) SignalEmerald else AmberWarn
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        GlowingPrimaryButton(
            text = if (allRuntimeOk) "All Runtime Permissions Active" else "Grant Mic, Camera, GPS & Alerts",
            accent = if (allRuntimeOk) SignalEmerald else AmberWarn,
            onClick = { multiLauncher.launch(runtimePerms) },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("grant_all_runtime_permissions")
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Runtime status rows
        PermStatusRow("Microphone (Voice)", Icons.Rounded.Mic, micOk, "Grant") {
            multiLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
        }
        PermStatusRow("Camera (Vision & Bills)", Icons.Rounded.CameraAlt, camOk, "Grant") {
            multiLauncher.launch(arrayOf(Manifest.permission.CAMERA))
        }
        PermStatusRow("Location / GPS (Radar)", Icons.Rounded.LocationOn, locOk, "Grant") {
            multiLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
        PermStatusRow("Contacts (WhatsApp & Calls)", Icons.Rounded.Contacts, contactsOk, "Grant") {
            multiLauncher.launch(arrayOf(Manifest.permission.READ_CONTACTS))
        }
        PermStatusRow("Nearby Devices (BT Headset)", Icons.Rounded.BluetoothAudio, bluetoothOk, "Grant") {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                multiLauncher.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT))
            } else {
                openSettingsSafe(context, Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            }
        }
        PermStatusRow("Notifications", Icons.Rounded.Notifications, notifOk, "Grant") {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasPerm(context, Manifest.permission.POST_NOTIFICATIONS)) {
                multiLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            } else {
                openSettingsSafe(context, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Zero-permission Storage/Files/Photos pickers
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                border = BorderStroke(1.dp, ElectricCyan),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("perm_pick_photos")
            ) {
                Icon(Icons.Rounded.PhotoLibrary, contentDescription = "Pick photos", tint = ElectricCyan, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.size(6.dp))
                Text("Photos", color = ElectricCyan, fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = { filePicker.launch(arrayOf("application/pdf", "text/plain", "text/markdown", "*/*")) },
                border = BorderStroke(1.dp, PlasmaViolet),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("perm_pick_files")
            ) {
                Icon(Icons.Rounded.FolderOpen, contentDescription = "Pick files", tint = PlasmaViolet, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.size(6.dp))
                Text("Files / PDF", color = PlasmaViolet, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Text("SYSTEM ACCESS SHORTCUTS", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(4.dp))

        PermStatusRow("Floating Window (PiP Mode)", Icons.Rounded.PictureInPictureAlt, pipSupported, "Float") {
            enterFloatingPip()
        }
        PermStatusRow("Accessibility Helper (Kairo)", Icons.Rounded.AccessibilityNew, accessEnabled, "Enable") {
            openSettingsSafe(context, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        if (accessEnabled) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    "Home" to AccessibilityService.GLOBAL_ACTION_HOME,
                    "Back" to AccessibilityService.GLOBAL_ACTION_BACK,
                    "Recents" to AccessibilityService.GLOBAL_ACTION_RECENTS,
                    "Shade" to AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
                ).forEach { (label, action) ->
                    OutlinedButton(
                        onClick = {
                            val ok = KairoAccessibilityService.performSafeAction(action)
                            if (!ok) Toast.makeText(context, "Toggle Kairo Assistant Helper ON in Accessibility", Toast.LENGTH_SHORT).show()
                        },
                        border = BorderStroke(1.dp, SignalEmerald.copy(alpha = 0.6f)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("a11y_action_${label.lowercase()}")
                    ) {
                        Text(label, style = MaterialTheme.typography.labelSmall, color = SignalEmerald, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        PermStatusRow("Notification Digest (Kairo)", Icons.Rounded.NotificationsActive, notifListenerEnabled, "Enable") {
            openSettingsSafe(context, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        if (notifListenerEnabled) {
            Surface(
                color = SurfaceElevated,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Recent Alerts (Local Only)", style = MaterialTheme.typography.labelSmall, color = ElectricCyan, fontWeight = FontWeight.Bold)
                        if (recentNotifs.isNotEmpty()) {
                            OutlinedButton(
                                onClick = { KairoNotificationListenerService.clearDigest() },
                                border = BorderStroke(1.dp, OutlineSubtle),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Clear", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            }
                        }
                    }
                    if (recentNotifs.isEmpty()) {
                        Text("Connected — waiting for new notifications.", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    } else {
                        recentNotifs.take(4).forEach { n ->
                            Text(
                                text = "• ${n.title}: ${n.text.take(65)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextPrimary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
        PermStatusRow("Default Assistant / Voice", Icons.Rounded.RecordVoiceOver, defaultAssistOk, "Settings") {
            openSettingsSafe(context, Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
        }
        PermStatusRow("App Usage Access", Icons.Rounded.Speed, usageOk, "Enable") {
            openSettingsSafe(context, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }
        PermStatusRow("Battery Optimization", Icons.Rounded.BatterySaver, batteryUnrestrictedOk, "Settings") {
            openSettingsSafe(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
        PermStatusRow(
            label = "All App Permissions ($grantedRuntimeCount/$totalRuntimeCount Active)",
            icon = Icons.Rounded.Settings,
            granted = allRuntimeOk,
            actionLabel = "Open"
        ) {
            openSettingsSafe(
                context,
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Included & registered: Microphone, Camera, Location, Contacts, Nearby Devices (BT), Notifications, Accessibility Helper, Notification Digest, App Usage Access, Digital Assistant & Battery. Play-restricted permissions (SYSTEM_ALERT_WINDOW, broad Storage/Media, SMS/Call Log) are intentionally replaced with PiP Floating Window, Android Photo Picker/SAF, and safe dial/WhatsApp intents.",
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary
        )
    }
}

@Composable
private fun PermStatusRow(
    label: String,
    icon: ImageVector,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    Surface(
        onClick = onAction,
        color = SurfaceElevated,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (granted) SignalEmerald.copy(alpha = 0.45f) else OutlineSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .heightIn(min = 48.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(icon, contentDescription = label, tint = if (granted) SignalEmerald else ElectricCyan, modifier = Modifier.size(18.dp))
            Text(label, style = MaterialTheme.typography.bodySmall, color = TextPrimary, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            StatusBadge(text = if (granted) "ACTIVE" else actionLabel.uppercase(), color = if (granted) SignalEmerald else AmberWarn)
            Icon(Icons.Rounded.OpenInNew, contentDescription = "Open $label", tint = TextSecondary, modifier = Modifier.size(14.dp))
        }
    }
}

private fun isKairoAccessibilityEnabled(context: Context): Boolean {
    return runCatching {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        enabled.contains("${context.packageName}/", ignoreCase = true)
    }.getOrDefault(false)
}

private fun isUsageAccessGranted(context: Context): Boolean {
    return runCatching {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        mode == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)
}

private fun isIgnoringBatteryOpt(context: Context): Boolean {
    return runCatching {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        pm.isIgnoringBatteryOptimizations(context.packageName)
    }.getOrDefault(false)
}

private fun isKairoDefaultAssistant(context: Context): Boolean {
    return runCatching {
        val assist = Settings.Secure.getString(context.contentResolver, "assistant").orEmpty()
        val voice = Settings.Secure.getString(context.contentResolver, "voice_interaction_service").orEmpty()
        assist.contains(context.packageName) || voice.contains(context.packageName)
    }.getOrDefault(false)
}

private fun hasPerm(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

private fun openSettingsSafe(context: Context, primary: Intent) {
    runCatching {
        primary.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(primary)
    }.onFailure {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            Toast.makeText(context, "Settings screen unavailable on this device.", Toast.LENGTH_SHORT).show()
        }
    }
}
