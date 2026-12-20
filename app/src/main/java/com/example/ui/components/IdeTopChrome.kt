package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.ElevatedCard
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ObsidianCanvas
import com.example.ui.theme.PanelSurface
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.IdeTab
import com.example.viewmodel.IdeUiState

@Composable
fun IdeTopChrome(
    state: IdeUiState,
    onSelectProject: (String) -> Unit,
    onCreateProjectClick: () -> Unit,
    onGitHubChipClick: () -> Unit,
    onSettingsClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(PanelSurface)
            .statusBarsPadding()
    ) {
        // Row 1: Top App Bar (NO engine switcher toggle — AI Studio is the sole code-writing engine)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painter = painterResource(id = R.drawable.stugem_launcher_fg_1797790772249),
                contentDescription = "StuGem logo",
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(7.dp))
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "StuGem",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "v0.1.0",
                        fontFamily = MonoFontFamily,
                        fontSize = 10.sp,
                        color = CyanPrimary
                    )
                }
                Text(
                    text = "AI Studio daily limits • Zero Antigravity quota",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // GitHub connection status chip (minimum 48.dp touch target via outer Surface)
            Box(
                modifier = Modifier
                    .testTag("github_status_chip")
                    .clickable(onClick = onGitHubChipClick)
                    .padding(horizontal = 4.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (state.isGitHubConnected) EmeraldContainer else ElevatedCard,
                    border = BorderStroke(
                        1.dp,
                        if (state.isGitHubConnected) EmeraldSuccess.copy(alpha = 0.45f) else BorderHairline
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (state.isGitHubConnected) Icons.Default.CloudDone else Icons.Default.CloudOff,
                            contentDescription = "GitHub connection status",
                            tint = if (state.isGitHubConnected) EmeraldSuccess else TextMuted,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = state.githubUsername?.let { "@$it" } ?: "GitHub",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (state.isGitHubConnected) EmeraldSuccess else TextSecondary,
                            maxLines = 1
                        )
                    }
                }
            }

            IconButton(
                onClick = onSettingsClick,
                modifier = Modifier.testTag("settings_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Open Settings",
                    tint = TextPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        HorizontalDivider(color = BorderHairline, thickness = 1.dp)

        // Row 2: Workspace Sub-Bar (Project Dropdown, Branch Badge, Honest Session Quota Pill)
        var projectMenuExpanded by remember { mutableStateOf(false) }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ObsidianCanvas.copy(alpha = 0.7f))
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box {
                Surface(
                    onClick = { projectMenuExpanded = true },
                    modifier = Modifier.testTag("project_selector_dropdown"),
                    shape = RoundedCornerShape(8.dp),
                    color = ElevatedCard,
                    border = BorderStroke(1.dp, BorderHairline)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Folder,
                            contentDescription = null,
                            tint = CyanPrimary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = state.activeProject?.name ?: "No project",
                            fontFamily = MonoFontFamily,
                            fontSize = 11.sp,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            imageVector = Icons.Default.ArrowDropDown,
                            contentDescription = "Switch workspace project",
                            tint = TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                DropdownMenu(
                    expanded = projectMenuExpanded,
                    onDismissRequest = { projectMenuExpanded = false },
                    containerColor = ElevatedCard
                ) {
                    state.projects.forEach { project ->
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(project.name, color = TextPrimary, fontFamily = MonoFontFamily, fontSize = 12.sp)
                                    Text(project.type.name, color = TextMuted, fontSize = 10.sp)
                                }
                            },
                            onClick = {
                                projectMenuExpanded = false
                                onSelectProject(project.id)
                            }
                        )
                    }
                    HorizontalDivider(color = BorderHairline)
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Default.Add, null, tint = CyanPrimary) },
                        text = { Text("New Workspace Project", color = CyanPrimary) },
                        onClick = {
                            projectMenuExpanded = false
                            onCreateProjectClick()
                        }
                    )
                }
            }

            // Git branch badge
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = ElevatedCard,
                border = BorderStroke(1.dp, BorderHairline)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.AccountTree,
                        contentDescription = "Git branch",
                        tint = EmeraldSuccess,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = state.gitStatus?.branch ?: "main",
                        fontFamily = MonoFontFamily,
                        fontSize = 11.sp,
                        color = EmeraldSuccess
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // Honest local session usage pill (never fabricated percentages)
            val q = state.quotaTelemetry
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = CyanContainer.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, CyanPrimary.copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (state.bridgeHealth?.status == "ok") EmeraldSuccess else AmberWarning)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "Session: ${q.promptsComposedCount}P • ${q.importsAppliedCount}I • 0 AG",
                        fontFamily = MonoFontFamily,
                        fontSize = 10.sp,
                        color = CyanPrimary,
                        maxLines = 1
                    )
                }
            }
        }
        HorizontalDivider(color = BorderHairline, thickness = 1.dp)
    }
}

fun tabIcon(tab: IdeTab): ImageVector = when (tab) {
    IdeTab.CHAT -> Icons.AutoMirrored.Filled.Chat
    IdeTab.FILES -> Icons.Default.Folder
    IdeTab.CODE -> Icons.Default.Code
    IdeTab.TERM -> Icons.Default.Terminal
    IdeTab.GIT -> Icons.Default.AccountTree
    IdeTab.MCP -> Icons.Default.Hub
}

@Composable
fun IdeBottomTabBar(
    activeTab: IdeTab,
    pendingChangesCount: Int,
    hasPendingCommand: Boolean,
    onSelectTab: (IdeTab) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(PanelSurface)
            .navigationBarsPadding()
    ) {
        HorizontalDivider(color = BorderHairline, thickness = 1.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IdeTab.entries.forEach { tab ->
                val selected = tab == activeTab
                val showDot = (tab == IdeTab.GIT && pendingChangesCount > 0) ||
                    (tab == IdeTab.CHAT && hasPendingCommand)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .testTag("tab_${tab.name.lowercase()}")
                        .clickable { onSelectTab(tab) }
                        .background(if (selected) CyanContainer.copy(alpha = 0.55f) else PanelSurface)
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box {
                        Icon(
                            imageVector = tabIcon(tab),
                            contentDescription = tab.label,
                            tint = if (selected) CyanPrimary else TextSecondary,
                            modifier = Modifier.size(19.dp)
                        )
                        if (showDot) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .align(Alignment.TopEnd)
                                    .clip(CircleShape)
                                    .background(AmberWarning)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = tab.label,
                        fontSize = 10.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) CyanPrimary else TextSecondary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun IdeSideNavigationRail(
    activeTab: IdeTab,
    onSelectTab: (IdeTab) -> Unit
) {
    NavigationRail(
        containerColor = PanelSurface,
        contentColor = TextPrimary
    ) {
        IdeTab.entries.forEach { tab ->
            val selected = tab == activeTab
            NavigationRailItem(
                selected = selected,
                onClick = { onSelectTab(tab) },
                modifier = Modifier.testTag("rail_tab_${tab.name.lowercase()}"),
                icon = {
                    Icon(
                        imageVector = tabIcon(tab),
                        contentDescription = tab.label,
                        modifier = Modifier.size(20.dp)
                    )
                },
                label = { Text(tab.label, fontSize = 10.sp) },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = CyanPrimary,
                    selectedTextColor = CyanPrimary,
                    indicatorColor = CyanContainer,
                    unselectedIconColor = TextSecondary,
                    unselectedTextColor = TextSecondary
                )
            )
        }
    }
}
