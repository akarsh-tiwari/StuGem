package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Preview
import androidx.compose.material.icons.filled.Queue
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.CodeHighlightUtils
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanOnPrimary
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.DiffAddedBg
import com.example.ui.theme.DiffAddedText
import com.example.ui.theme.DiffRemovedBg
import com.example.ui.theme.DiffRemovedText
import com.example.ui.theme.ElevatedCard
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ObsidianCanvas
import com.example.ui.theme.PanelSurface
import com.example.ui.theme.RoseContainer
import com.example.ui.theme.RoseError
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.ChatTimelineItem
import com.example.viewmodel.CommandCardStatus
import com.example.viewmodel.IdeUiState
import com.stugem.workspace.DiffChangeType
import com.stugem.workspace.DiffLineType
import com.stugem.workspace.FileDiff

@Composable
fun ChatTabScreen(
    state: IdeUiState,
    onDismissSetupBanner: () -> Unit,
    onPromptDraftChange: (String) -> Unit,
    onSubmitPrompt: () -> Unit,
    onCopyAndOpenAiStudio: () -> Unit,
    onOpenImportCode: () -> Unit,
    onOpenWebPreview: () -> Unit,
    onRestoreCheckpoint: () -> Unit,
    onQuickAction: (String) -> Unit,
    onRemoveQueued: (Int) -> Unit,
    onApproveCommand: (String) -> Unit,
    onDenyCommand: (String) -> Unit,
    onPushToGitHubTap: () -> Unit
) {
    val listState = rememberLazyListState()
    val context = LocalContext.current

    LaunchedEffect(state.chatItems.size) {
        if (state.chatItems.isNotEmpty()) {
            listState.animateScrollToItem(state.chatItems.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianCanvas)
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (state.showSetupBanner) {
                item(key = "setup_check_banner") {
                    FirstLaunchSetupCheckCard(
                        port = state.bridgeHealth?.port ?: state.settings.bridgePort,
                        onDismiss = onDismissSetupBanner
                    )
                }
            }

            if (state.pushGateVisible) {
                item(key = "push_gate_banner_chat") {
                    PushPermissionGateBanner(
                        isPushing = state.isPushingToGitHub,
                        isGitHubConnected = state.isGitHubConnected,
                        onPushTap = onPushToGitHubTap
                    )
                }
            }

            items(state.chatItems, key = { it.id }) { item ->
                when (item) {
                    is ChatTimelineItem.UserInstruction -> UserPromptCard(
                        item = item,
                        onOpenAiStudio = onCopyAndOpenAiStudio,
                        onImportCode = onOpenImportCode
                    )

                    is ChatTimelineItem.AgentUpdate -> AgentUpdateCard(item = item)

                    is ChatTimelineItem.FileDiffGroup -> FileDiffGroupCard(
                        group = item,
                        onRestoreCheckpoint = onRestoreCheckpoint
                    )

                    is ChatTimelineItem.CommandGateCard -> CommandApprovalCard(
                        card = item,
                        onApprove = { onApproveCommand(item.id) },
                        onDeny = { onDenyCommand(item.id) }
                    )

                    is ChatTimelineItem.CheckpointNotice -> CheckpointBannerRow(
                        item = item,
                        onRestore = onRestoreCheckpoint
                    )
                }
            }
        }

        // Message queue strip (visible when prompts are queued while streaming)
        if (state.messageQueue.isNotEmpty()) {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(PanelSurface)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(state.messageQueue) { index, queued ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = CyanContainer,
                        border = BorderStroke(1.dp, CyanPrimary.copy(alpha = 0.4f))
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Queue, null, tint = CyanPrimary, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = queued.take(28),
                                style = MaterialTheme.typography.labelMedium,
                                color = TextPrimary,
                                maxLines = 1
                            )
                            IconButton(onClick = { onRemoveQueued(index) }) {
                                Icon(Icons.Default.Close, "Remove queued prompt", tint = TextSecondary, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }
        }

        // Quick-action strip above input
        HorizontalDivider(color = BorderHairline)
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .background(PanelSurface)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item {
                QuickActionChip(
                    label = "Copy & Open AI Studio",
                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                    accent = true,
                    testTag = "quick_open_ai_studio",
                    onClick = onCopyAndOpenAiStudio
                )
            }
            item {
                QuickActionChip(
                    label = "Import Code",
                    icon = Icons.Default.Download,
                    accent = false,
                    testTag = "quick_import_code",
                    onClick = onOpenImportCode
                )
            }
            item {
                QuickActionChip(
                    label = "Restore Last Checkpoint",
                    icon = Icons.Default.History,
                    accent = false,
                    testTag = "quick_restore_checkpoint",
                    onClick = onRestoreCheckpoint
                )
            }
            item {
                QuickActionChip(
                    label = "/test",
                    icon = Icons.Default.PlayArrow,
                    accent = false,
                    testTag = "quick_cmd_test",
                    onClick = { onQuickAction("/test") }
                )
            }
            item {
                QuickActionChip(
                    label = "/fix-errors",
                    icon = Icons.Default.Build,
                    accent = false,
                    testTag = "quick_fix_errors",
                    onClick = { onQuickAction("/fix-errors") }
                )
            }
            item {
                QuickActionChip(
                    label = "Web Preview",
                    icon = Icons.Default.Preview,
                    accent = false,
                    testTag = "quick_web_preview",
                    onClick = onOpenWebPreview
                )
            }
        }

        // Prompt Composer input bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(PanelSurface)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = state.promptDraft,
                onValueChange = onPromptDraftChange,
                modifier = Modifier
                    .weight(1f)
                    .testTag("prompt_composer_input"),
                placeholder = {
                    Text(
                        text = if (state.isStreamingTurn) {
                            "Queue next instruction..."
                        } else {
                            "Instruct StuGem (e.g., build me a calculator app)..."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                },
                maxLines = 4,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = CyanPrimary,
                    unfocusedBorderColor = BorderHairline,
                    focusedContainerColor = ObsidianCanvas,
                    unfocusedContainerColor = ObsidianCanvas,
                    cursorColor = CyanPrimary
                ),
                shape = RoundedCornerShape(12.dp)
            )

            Button(
                onClick = onSubmitPrompt,
                enabled = state.promptDraft.isNotBlank(),
                modifier = Modifier
                    .height(52.dp)
                    .testTag("submit_prompt_button"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CyanPrimary,
                    contentColor = CyanOnPrimary
                ),
                contentPadding = PaddingValues(horizontal = 14.dp)
            ) {
                Icon(
                    imageVector = if (state.isStreamingTurn) Icons.Default.Queue else Icons.AutoMirrored.Filled.Send,
                    contentDescription = if (state.isStreamingTurn) "Queue Next" else "Compose Prompt",
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun FirstLaunchSetupCheckCard(
    port: Int,
    onDismiss: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = EmeraldContainer.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(Icons.Default.CheckCircle, null, tint = EmeraldSuccess, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Workspace Ready — Zero Environment Download",
                    style = MaterialTheme.typography.titleSmall,
                    color = EmeraldSuccess
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Local bridge active on 127.0.0.1:$port • No coding CLI installed • No in-app Google sign-in gate (AI Studio opens in Chrome Custom Tabs) • GitHub login triggers only on your first Push.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
            IconButton(onClick = onDismiss, modifier = Modifier.testTag("dismiss_setup_banner")) {
                Icon(Icons.Default.Close, "Dismiss setup check", tint = TextSecondary, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun PushPermissionGateBanner(
    isPushing: Boolean,
    isGitHubConnected: Boolean,
    onPushTap: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("push_gate_banner"),
        shape = RoundedCornerShape(12.dp),
        color = CyanContainer,
        border = BorderStroke(1.5.dp, CyanPrimary)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Shield, null, tint = CyanPrimary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Build Complete — Push to GitHub?",
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (isGitHubConnected) {
                    "Push Permission Gate active. Nothing pushes until you tap below. Commits use only your Git identity."
                } else {
                    "First push triggers a one-time GitHub login (stored in Android Keystore). Auto-creates repo and starts GitHub Actions APK/AAB build."
                },
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onPushTap,
                enabled = !isPushing,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("push_to_github_button"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CyanPrimary,
                    contentColor = CyanOnPrimary
                ),
                shape = RoundedCornerShape(10.dp)
            ) {
                if (isPushing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = CyanOnPrimary
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Pushing to GitHub...")
                } else {
                    Icon(Icons.Default.CloudUpload, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Push to GitHub")
                }
            }
        }
    }
}

@Composable
private fun UserPromptCard(
    item: ChatTimelineItem.UserInstruction,
    onOpenAiStudio: () -> Unit,
    onImportCode: () -> Unit
) {
    var showFullPrompt by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ElevatedCard,
        border = BorderStroke(1.dp, BorderHairline)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = "INSTRUCTION (START-GATE ARMED)",
                fontFamily = MonoFontFamily,
                fontSize = 10.sp,
                color = CyanPrimary
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = item.instruction,
                style = MaterialTheme.typography.bodyLarge,
                color = TextPrimary,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onOpenAiStudio,
                    modifier = Modifier.testTag("card_open_ai_studio"),
                    colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary, contentColor = CyanOnPrimary),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copy & Open AI Studio", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = onImportCode,
                    modifier = Modifier.testTag("card_import_code"),
                    border = BorderStroke(1.dp, BorderHairline),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Default.Download, null, tint = EmeraldSuccess, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Import Code", fontSize = 12.sp, color = TextPrimary)
                }
            }
            TextButton(onClick = { showFullPrompt = !showFullPrompt }) {
                Text(
                    text = if (showFullPrompt) "Hide ready-to-paste prompt" else "Inspect ready-to-paste prompt",
                    fontSize = 11.sp,
                    color = TextSecondary
                )
            }
            AnimatedVisibility(visible = showFullPrompt) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = ObsidianCanvas,
                    border = BorderStroke(1.dp, BorderHairline)
                ) {
                    Text(
                        text = item.composedPrompt,
                        fontFamily = MonoFontFamily,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = TextSecondary,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AgentUpdateCard(item: ChatTimelineItem.AgentUpdate) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = PanelSurface,
        border = BorderStroke(1.dp, BorderHairline)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = CyanPrimary,
                    modifier = Modifier.weight(1f)
                )
                if (item.isStreaming) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = CyanPrimary
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = item.body,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary
            )
        }
    }
}

@Composable
private fun CheckpointBannerRow(
    item: ChatTimelineItem.CheckpointNotice,
    onRestore: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = ElevatedCard.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, BorderHairline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.History,
                contentDescription = null,
                tint = if (item.restored) EmeraldSuccess else AmberWarning,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (item.restored) "Restored: ${item.checkpoint.label}" else "Checkpoint: ${item.checkpoint.label}",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.checkpoint.summary,
                    fontFamily = MonoFontFamily,
                    fontSize = 10.sp,
                    color = TextMuted
                )
            }
            if (!item.restored) {
                TextButton(
                    onClick = onRestore,
                    modifier = Modifier.testTag("restore_checkpoint_inline")
                ) {
                    Text("Undo", color = AmberWarning, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun FileDiffGroupCard(
    group: ChatTimelineItem.FileDiffGroup,
    onRestoreCheckpoint: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = group.summary,
                style = MaterialTheme.typography.titleSmall,
                color = EmeraldSuccess,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onRestoreCheckpoint) {
                Icon(Icons.Default.History, null, tint = AmberWarning, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("Restore", color = AmberWarning, fontSize = 11.sp)
            }
        }
        group.diffs.forEach { diff ->
            CollapsibleFileDiffCard(diff = diff)
        }
    }
}

@Composable
fun CollapsibleFileDiffCard(
    diff: FileDiff,
    initiallyExpanded: Boolean = false
) {
    var expanded by remember(diff.path) { mutableStateOf(initiallyExpanded) }
    val badgeColor = when (diff.changeType) {
        DiffChangeType.CREATED -> EmeraldSuccess
        DiffChangeType.MODIFIED -> CyanPrimary
        DiffChangeType.DELETED -> RoseError
    }
    val badgeBg = when (diff.changeType) {
        DiffChangeType.CREATED -> EmeraldContainer
        DiffChangeType.MODIFIED -> CyanContainer
        DiffChangeType.DELETED -> RoseContainer
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("diff_card_${diff.path}"),
        shape = RoundedCornerShape(10.dp),
        color = ElevatedCard,
        border = BorderStroke(1.dp, BorderHairline)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 10.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = badgeBg
                ) {
                    Text(
                        text = diff.changeType.name,
                        fontFamily = MonoFontFamily,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = badgeColor,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = diff.path,
                    fontFamily = MonoFontFamily,
                    fontSize = 11.sp,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "+${diff.addedLines}",
                    fontFamily = MonoFontFamily,
                    fontSize = 11.sp,
                    color = EmeraldSuccess
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "-${diff.removedLines}",
                    fontFamily = MonoFontFamily,
                    fontSize = 11.sp,
                    color = RoseError
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse diff" else "Expand diff",
                    tint = TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ObsidianCanvas)
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 6.dp)
                ) {
                    diff.lines.take(80).forEach { line ->
                        val rowBg = when (line.type) {
                            DiffLineType.ADDED -> DiffAddedBg
                            DiffLineType.REMOVED -> DiffRemovedBg
                            DiffLineType.CONTEXT -> ObsidianCanvas
                        }
                        val prefix = when (line.type) {
                            DiffLineType.ADDED -> "+"
                            DiffLineType.REMOVED -> "-"
                            DiffLineType.CONTEXT -> " "
                        }
                        val prefixColor = when (line.type) {
                            DiffLineType.ADDED -> DiffAddedText
                            DiffLineType.REMOVED -> DiffRemovedText
                            DiffLineType.CONTEXT -> TextMuted
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(rowBg)
                                .padding(horizontal = 8.dp, vertical = 1.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = (line.newLineNumber ?: line.oldLineNumber)?.toString()?.padStart(3) ?: "   ",
                                fontFamily = MonoFontFamily,
                                fontSize = 10.sp,
                                color = TextMuted,
                                modifier = Modifier.width(28.dp)
                            )
                            Text(
                                text = prefix,
                                fontFamily = MonoFontFamily,
                                fontSize = 11.sp,
                                color = prefixColor,
                                modifier = Modifier.width(12.dp)
                            )
                            Text(
                                text = CodeHighlightUtils.highlightLine(line.text),
                                fontFamily = MonoFontFamily,
                                fontSize = 11.sp,
                                lineHeight = 15.sp
                            )
                        }
                    }
                    if (diff.lines.size > 80) {
                        Text(
                            text = "... ${diff.lines.size - 80} more lines (open in Code tab to inspect full file)",
                            fontFamily = MonoFontFamily,
                            fontSize = 10.sp,
                            color = TextMuted,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CommandApprovalCard(
    card: ChatTimelineItem.CommandGateCard,
    onApprove: () -> Unit,
    onDeny: () -> Unit
) {
    val borderColor = when (card.status) {
        CommandCardStatus.PENDING -> AmberWarning
        CommandCardStatus.APPROVED_EXECUTED -> EmeraldSuccess
        CommandCardStatus.DENIED -> RoseError
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("command_gate_card_${card.id}"),
        shape = RoundedCornerShape(12.dp),
        color = ElevatedCard,
        border = BorderStroke(1.2.dp, borderColor.copy(alpha = 0.7f))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Security, null, tint = borderColor, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = when (card.status) {
                        CommandCardStatus.PENDING -> "Command Permission Gate"
                        CommandCardStatus.APPROVED_EXECUTED -> "Command Approved & Executed"
                        CommandCardStatus.DENIED -> "Command Denied"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = borderColor
                )
            }
            Spacer(Modifier.height(6.dp))
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = ObsidianCanvas,
                border = BorderStroke(1.dp, BorderHairline)
            ) {
                Text(
                    text = "$ ${card.request.command}",
                    fontFamily = MonoFontFamily,
                    fontSize = 12.sp,
                    color = TextPrimary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp)
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Source: ${card.request.reason}",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            if (card.status == CommandCardStatus.PENDING) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onApprove,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("approve_command_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EmeraldSuccess,
                            contentColor = ObsidianCanvas
                        ),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("Approve & Run")
                    }
                    OutlinedButton(
                        onClick = onDeny,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("deny_command_button"),
                        border = BorderStroke(1.dp, RoseError),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("Deny", color = RoseError)
                    }
                }
            } else if (!card.outputSummary.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = card.outputSummary,
                    fontFamily = MonoFontFamily,
                    fontSize = 11.sp,
                    color = TextSecondary
                )
            }
        }
    }
}

@Composable
private fun QuickActionChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.testTag(testTag),
        shape = RoundedCornerShape(8.dp),
        color = if (accent) CyanContainer else ElevatedCard,
        border = BorderStroke(1.dp, if (accent) CyanPrimary.copy(alpha = 0.6f) else BorderHairline)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (accent) CyanPrimary else TextSecondary,
                modifier = Modifier.size(14.dp)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (accent) CyanPrimary else TextPrimary
            )
        }
    }
}
