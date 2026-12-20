package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Commit
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.CustomTabsLauncher
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanOnPrimary
import com.example.ui.theme.CyanPrimary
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
import com.example.viewmodel.IdeUiState

@Composable
fun TermTabScreen(
    state: IdeUiState,
    onInputChange: (String) -> Unit,
    onRunCommand: (String?) -> Unit,
    onApprovePending: (String) -> Unit,
    onDenyPending: (String) -> Unit
) {
    val quickCommands = listOf("ls", "pwd", "git status", "git diff", "git log", "stugem version", "help")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianCanvas)
    ) {
        // Quick safe commands strip
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .background(PanelSurface)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(quickCommands) { cmd ->
                Surface(
                    onClick = { onRunCommand(cmd) },
                    shape = RoundedCornerShape(6.dp),
                    color = ElevatedCard,
                    border = BorderStroke(1.dp, BorderHairline)
                ) {
                    Text(
                        text = cmd,
                        fontFamily = MonoFontFamily,
                        fontSize = 11.sp,
                        color = CyanPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                    )
                }
            }
        }
        HorizontalDivider(color = BorderHairline)

        // Pending command approval inline banner inside Term tab too
        state.pendingCommand?.let { pending ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                shape = RoundedCornerShape(10.dp),
                color = AmberContainer,
                border = BorderStroke(1.dp, AmberWarning)
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text(
                        text = "Approval required (${state.settings.commandPreset.name})",
                        style = MaterialTheme.typography.titleSmall,
                        color = AmberWarning
                    )
                    Text(
                        text = "$ ${pending.command}",
                        fontFamily = MonoFontFamily,
                        fontSize = 12.sp,
                        color = TextPrimary,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onApprovePending(pending.id) },
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldSuccess, contentColor = ObsidianCanvas)
                        ) { Text("Approve & Run") }
                        OutlinedButton(
                            onClick = { onDenyPending(pending.id) },
                            border = BorderStroke(1.dp, RoseError)
                        ) { Text("Deny", color = RoseError) }
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (state.terminalEntries.isEmpty()) {
                item {
                    Text(
                        text = "StuGem Local Shell — ${state.activeProject?.rootPath ?: "workspace"}\nType a command or tap a quick chip above. Coding CLI engines are disabled by policy.",
                        fontFamily = MonoFontFamily,
                        fontSize = 12.sp,
                        color = TextMuted
                    )
                }
            }
            items(state.terminalEntries, key = { it.id }) { entry ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = ElevatedCard,
                    border = BorderStroke(1.dp, if (entry.exitCode == 0) BorderHairline else RoseError.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "$ ${entry.command}",
                                fontFamily = MonoFontFamily,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = CyanPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "exit ${entry.exitCode} • ${entry.durationMs}ms",
                                fontFamily = MonoFontFamily,
                                fontSize = 10.sp,
                                color = if (entry.exitCode == 0) EmeraldSuccess else RoseError
                            )
                        }
                        if (entry.stdout.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = entry.stdout,
                                fontFamily = MonoFontFamily,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                color = TextPrimary
                            )
                        }
                        if (entry.stderr.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = entry.stderr,
                                fontFamily = MonoFontFamily,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                color = if (entry.blockedByGate) AmberWarning else RoseError
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = BorderHairline)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(PanelSurface)
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = state.terminalInput,
                onValueChange = onInputChange,
                modifier = Modifier
                    .weight(1f)
                    .testTag("terminal_command_input"),
                placeholder = { Text("Run workspace shell command...", fontFamily = MonoFontFamily, fontSize = 12.sp, color = TextMuted) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFontFamily, color = TextPrimary),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = CyanPrimary,
                    unfocusedBorderColor = BorderHairline,
                    focusedContainerColor = ObsidianCanvas,
                    unfocusedContainerColor = ObsidianCanvas
                )
            )
            Button(
                onClick = { onRunCommand(null) },
                enabled = state.terminalInput.isNotBlank(),
                modifier = Modifier
                    .height(52.dp)
                    .testTag("terminal_run_button"),
                colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary, contentColor = CyanOnPrimary),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(Icons.Default.PlayArrow, "Run command")
            }
        }
    }
}

@Composable
fun GitTabScreen(
    state: IdeUiState,
    onToggleStage: (String, Boolean) -> Unit,
    onStageAll: () -> Unit,
    onCommit: (String) -> Unit,
    onSwitchBranch: (String) -> Unit,
    onUpdateRemote: (String, String) -> Unit,
    onPushToGitHubTap: () -> Unit,
    onRefreshActions: () -> Unit
) {
    val context = LocalContext.current
    val git = state.gitStatus
    var commitMessage by remember { mutableStateOf("") }
    var newBranchDraft by remember { mutableStateOf("") }
    var remoteOwnerDraft by remember(git?.remoteOwner, state.githubUsername) {
        mutableStateOf((git?.remoteOwner?.ifBlank { state.githubUsername.orEmpty() }).orEmpty())
    }
    var remoteRepoDraft by remember(git?.remoteRepo, state.activeProject?.id) {
        mutableStateOf((git?.remoteRepo?.ifBlank { state.activeProject?.id.orEmpty() }).orEmpty())
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianCanvas),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Mandatory 1-tap Push Permission Gate Card
        item(key = "git_push_gate") {
            PushPermissionGateBanner(
                isPushing = state.isPushingToGitHub,
                isGitHubConnected = state.isGitHubConnected,
                onPushTap = onPushToGitHubTap
            )
        }

        state.lastPushMessage?.let { msg ->
            item(key = "last_push_msg") {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = ElevatedCard,
                    border = BorderStroke(1.dp, BorderHairline)
                ) {
                    Text(
                        text = msg,
                        fontFamily = MonoFontFamily,
                        fontSize = 11.sp,
                        color = EmeraldSuccess,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp)
                    )
                }
            }
        }

        // GitHub Actions Build Monitor (APK / AAB artifact & release download links only — never Play auto-publish)
        item(key = "github_actions_monitor") {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = PanelSurface,
                border = BorderStroke(1.dp, BorderHairline)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "GitHub Actions Auto-Build Monitor",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        if (state.isPollingActions) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = CyanPrimary)
                            Spacer(Modifier.width(6.dp))
                        }
                        IconButton(
                            onClick = onRefreshActions,
                            modifier = Modifier.testTag("refresh_actions_button")
                        ) {
                            Icon(Icons.Default.Refresh, "Refresh workflow runs", tint = CyanPrimary)
                        }
                    }
                    Text(
                        text = "Push triggers .github/workflows/build.yml. Download your signed APK/AAB here — Play Store upload is always your manual choice.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(8.dp))
                    if (state.workflowRuns.isEmpty()) {
                        Text(
                            text = "No workflow runs fetched yet. Push to GitHub or tap refresh.",
                            fontFamily = MonoFontFamily,
                            fontSize = 11.sp,
                            color = TextMuted
                        )
                    } else {
                        state.workflowRuns.forEach { run ->
                            val badgeColor = when (run.conclusion ?: run.status) {
                                "success" -> EmeraldSuccess
                                "failure", "cancelled" -> RoseError
                                else -> AmberWarning
                            }
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                shape = RoundedCornerShape(8.dp),
                                color = ElevatedCard,
                                border = BorderStroke(1.dp, BorderHairline)
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = run.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = TextPrimary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = (run.conclusion ?: run.status).uppercase(),
                                            fontFamily = MonoFontFamily,
                                            fontSize = 10.sp,
                                            color = badgeColor
                                        )
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = { CustomTabsLauncher.openExternalUrl(context, run.htmlUrl) },
                                            border = BorderStroke(1.dp, BorderHairline),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.OpenInNew, null, modifier = Modifier.size(14.dp), tint = CyanPrimary)
                                            Spacer(Modifier.width(4.dp))
                                            Text("Run Logs", fontSize = 11.sp, color = TextPrimary)
                                        }
                                        run.releaseDownloadUrl?.let { relUrl ->
                                            Button(
                                                onClick = { CustomTabsLauncher.openExternalUrl(context, relUrl) },
                                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldSuccess, contentColor = ObsidianCanvas),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                            ) {
                                                Icon(Icons.Default.Download, null, modifier = Modifier.size(14.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Release APK/AAB", fontSize = 11.sp)
                                            }
                                        }
                                    }
                                    run.artifacts.forEach { art ->
                                        TextButton(
                                            onClick = { CustomTabsLauncher.openExternalUrl(context, art.htmlDownloadUrl) }
                                        ) {
                                            Icon(Icons.Default.Download, null, tint = EmeraldSuccess, modifier = Modifier.size(14.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("${art.name} (${art.sizeBytes / 1024} KB)", color = EmeraldSuccess, fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Local Staging & Commit Card (strict user identity, zero AI attribution)
        item(key = "git_commit_card") {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = PanelSurface,
                border = BorderStroke(1.dp, BorderHairline)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Working Tree (${git?.changes?.size ?: 0} changed)",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onStageAll) {
                            Text("Stage All", color = CyanPrimary, fontSize = 12.sp)
                        }
                    }
                    git?.changes?.forEach { change ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { onToggleStage(change.path, change.staged) }) {
                                Icon(
                                    imageVector = if (change.staged) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
                                    contentDescription = "Toggle stage ${change.path}",
                                    tint = if (change.staged) EmeraldSuccess else TextMuted
                                )
                            }
                            Text(
                                text = change.path,
                                fontFamily = MonoFontFamily,
                                fontSize = 11.sp,
                                color = TextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "+${change.addedLines}/-${change.removedLines}",
                                fontFamily = MonoFontFamily,
                                fontSize = 10.sp,
                                color = TextSecondary
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = commitMessage,
                        onValueChange = { commitMessage = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("git_commit_message_input"),
                        label = { Text("Commit message (zero AI attribution)") },
                        singleLine = true
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Author: ${state.settings.gitAuthorName} <${state.settings.gitAuthorEmail}>",
                        fontFamily = MonoFontFamily,
                        fontSize = 10.sp,
                        color = TextMuted
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            onCommit(commitMessage)
                            commitMessage = ""
                        },
                        enabled = commitMessage.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("git_commit_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary, contentColor = CyanOnPrimary)
                    ) {
                        Icon(Icons.Default.Commit, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Commit Locally")
                    }
                }
            }
        }

        // Local Diff Viewer
        if (state.workingDiffs.isNotEmpty()) {
            item(key = "git_diffs_header") {
                Text(
                    text = "LOCAL DIFF VIEWER",
                    fontFamily = MonoFontFamily,
                    fontSize = 11.sp,
                    color = TextSecondary
                )
            }
            items(state.workingDiffs, key = { "gitdiff_${it.path}" }) { diff ->
                CollapsibleFileDiffCard(diff = diff, initiallyExpanded = false)
            }
        }

        // Remote & Branch Configuration
        item(key = "git_remote_branch") {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = PanelSurface,
                border = BorderStroke(1.dp, BorderHairline)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Remote & Branch", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = remoteOwnerDraft,
                            onValueChange = { remoteOwnerDraft = it },
                            label = { Text("GitHub Owner") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = remoteRepoDraft,
                            onValueChange = { remoteRepoDraft = it },
                            label = { Text("Repository") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedButton(
                        onClick = { onUpdateRemote(remoteOwnerDraft, remoteRepoDraft) },
                        border = BorderStroke(1.dp, CyanPrimary.copy(alpha = 0.6f))
                    ) {
                        Text("Save Remote Target", color = CyanPrimary)
                    }
                    HorizontalDivider(color = BorderHairline)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = newBranchDraft,
                            onValueChange = { newBranchDraft = it },
                            label = { Text("Branch name (current: ${git?.branch ?: "main"})") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = {
                                onSwitchBranch(newBranchDraft)
                                newBranchDraft = ""
                            },
                            enabled = newBranchDraft.isNotBlank()
                        ) {
                            Icon(Icons.Default.AccountTree, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Checkout")
                        }
                    }
                }
            }
        }

        // Recent Commit Log
        if (!git?.commits.isNullOrEmpty()) {
            item(key = "git_log_card") {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = PanelSurface,
                    border = BorderStroke(1.dp, BorderHairline)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Local Commit History", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        git!!.commits.take(10).forEach { c ->
                            Row(modifier = Modifier.fillMaxWidth()) {
                                Text(c.shortHash, fontFamily = MonoFontFamily, fontSize = 11.sp, color = CyanPrimary)
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(c.message, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                                    Text("${c.authorName} <${c.authorEmail}>", fontFamily = MonoFontFamily, fontSize = 10.sp, color = TextMuted)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
