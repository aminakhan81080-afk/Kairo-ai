package com.example.ui.screens.hub

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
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
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PhotoLibrary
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
    val notifOk = remember(refreshTick) {
        val runtime = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            hasPerm(context, Manifest.permission.POST_NOTIFICATIONS)
        } else true
        runtime && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
    val overlayOk = remember(refreshTick) { Settings.canDrawOverlays(context) }
    val accessEnabled = remember(refreshTick) {
        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        am?.isEnabled == true
    }
    val allRuntimeOk = micOk && camOk && locOk && notifOk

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

        PermStatusRow("Floating Screen / Overlay", Icons.Rounded.Layers, overlayOk, "Settings") {
            openSettingsSafe(
                context,
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
            )
        }
        PermStatusRow("Accessibility Settings", Icons.Rounded.AccessibilityNew, accessEnabled, "Settings") {
            openSettingsSafe(context, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        PermStatusRow("Notification Access", Icons.Rounded.NotificationsActive, false, "Settings") {
            openSettingsSafe(context, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        PermStatusRow("Default Assistant / Voice", Icons.Rounded.RecordVoiceOver, false, "Settings") {
            openSettingsSafe(context, Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
        }
        PermStatusRow("App Usage Access", Icons.Rounded.Speed, false, "Settings") {
            openSettingsSafe(context, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }
        PermStatusRow("Battery Optimization", Icons.Rounded.BatterySaver, false, "Settings") {
            openSettingsSafe(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
        PermStatusRow("All App Permissions", Icons.Rounded.Settings, false, "Open") {
            openSettingsSafe(
                context,
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Storage & media use Android's safe Photo/File Pickers. Background Accessibility/Overlay/Call services are omitted from the manifest for Google Play policy compliance.",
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
