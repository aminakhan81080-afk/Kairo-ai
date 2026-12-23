package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.hub.HubTab
import com.example.hub.HubViewModel
import com.example.ui.components.StatusBadge
import com.example.ui.screens.hub.HubAgentsTab
import com.example.ui.screens.hub.HubArenaTab
import com.example.ui.screens.hub.HubDeviceTab
import com.example.ui.screens.hub.HubDocsTab
import com.example.ui.screens.hub.HubImageTab
import com.example.ui.screens.hub.HubPluginsTab
import com.example.ui.screens.hub.HubPromptsTab
import com.example.ui.screens.hub.HubStudioTab
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.OutlineSubtle
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun KairoHubScreen(
    hubViewModel: HubViewModel,
    onAskCoreChat: (String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val selectedTab by hubViewModel.selectedTab.collectAsStateWithLifecycle()
    val notice by hubViewModel.hubNotice.collectAsStateWithLifecycle()

    LaunchedEffect(notice) {
        val msg = notice
        if (!msg.isNullOrBlank()) {
            onShowMessage(msg)
            hubViewModel.clearNotice()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Kairo Hub",
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Control • Arena • Agents • Studio • Image • Docs • Plugins • Prompts",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
                StatusBadge(text = "3-IN-1 HYBRID", color = ElectricCyan)
            }

            // Scrollable 6-tab pill switcher
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HubTab.entries.forEach { tab ->
                    val active = selectedTab == tab
                    Surface(
                        onClick = { hubViewModel.selectTab(tab) },
                        color = if (active) CyanContainer else SurfaceElevated,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            if (active) ElectricCyan else OutlineSubtle
                        ),
                        modifier = Modifier.testTag(tab.tag)
                    ) {
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (active) ElectricCyan else TextSecondary,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                        )
                    }
                }
            }

            when (selectedTab) {
                HubTab.DEVICE -> HubDeviceTab(viewModel = hubViewModel)
                HubTab.ARENA -> HubArenaTab(viewModel = hubViewModel)
                HubTab.AGENTS -> HubAgentsTab(viewModel = hubViewModel)
                HubTab.STUDIO -> HubStudioTab(viewModel = hubViewModel)
                HubTab.IMAGE -> HubImageTab(viewModel = hubViewModel)
                HubTab.DOCS -> HubDocsTab(viewModel = hubViewModel)
                HubTab.PLUGINS -> HubPluginsTab(
                    viewModel = hubViewModel,
                    onAskCoreChat = onAskCoreChat
                )
                HubTab.PROMPTS -> HubPromptsTab(
                    viewModel = hubViewModel,
                    onAskCoreChat = onAskCoreChat
                )
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}
