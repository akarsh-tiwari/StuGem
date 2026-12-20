package com.example.ui.screens

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.CustomTabsLauncher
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
import com.example.ui.theme.RoseError
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.IdeUiState
import com.stugem.workspace.CommandPermissionPreset
import com.stugem.workspace.ProjectScaffoldType
import com.stugem.workspace.WorkspaceManager

@Composable
fun SettingsOverlayScreen(
    state: IdeUiState,
    onClose: () -> Unit,
    onPresetSelected: (CommandPermissionPreset) -> Unit,
    onSaveGitIdentity: (String, String) -> Unit,
    onConnectGitHub: () -> Unit,
    onSignOutGitHub: () -> Unit,
    onResetWorkspace: () -> Unit
) {
    var authorName by remember(state.settings.gitAuthorName) { mutableStateOf(state.settings.gitAuthorName) }
    var authorEmail by remember(state.settings.gitAuthorEmail) { mutableStateOf(state.settings.gitAuthorEmail) }
    var confirmReset by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianCanvas)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(PanelSurface)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose, modifier = Modifier.testTag("settings_back_button")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Close settings", tint = TextPrimary)
            }
            Text("StuGem Settings", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Spacer(Modifier.weight(1f))
            Text(
                text = "v${WorkspaceManager.STUGEM_VERSION} (code ${WorkspaceManager.STUGEM_VERSION_CODE})",
                fontFamily = MonoFontFamily,
                fontSize = 11.sp,
                color = CyanPrimary,
                modifier = Modifier.padding(end = 12.dp)
            )
        }
        HorizontalDivider(color = BorderHairline)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Command Permission Preset
            item {
                SettingsSectionCard(title = "Command Permission Gate") {
                    CommandPermissionPreset.entries.forEach { preset ->
                        val title = when (preset) {
                            CommandPermissionPreset.ASK_BEFORE_EVERY_COMMAND -> "Ask before every command (Default)"
                            CommandPermissionPreset.AUTO_RUN_SAFE_COMMANDS -> "Auto-run safe read-only commands"
                        }
                        val subtitle = when (preset) {
                            CommandPermissionPreset.ASK_BEFORE_EVERY_COMMAND -> "Every shell or MCP command requires Approve & Run."
                            CommandPermissionPreset.AUTO_RUN_SAFE_COMMANDS -> "Auto-runs read-only commands (ls, pwd, git status/diff/log); asks for mutating commands."
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPresetSelected(preset) }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = state.settings.commandPreset == preset,
                                onClick = { onPresetSelected(preset) }
                            )
                            Column(modifier = Modifier.padding(start = 6.dp)) {
                                Text(title, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                        }
                    }
                }
            }

            // Honest AI Studio Quota & Browser Session Transparency
            item {
                SettingsSectionCard(title = "AI Studio & Quota Architecture") {
                    Text(
                        text = "• Code writing runs in AI Studio (daily quota resets in your browser).\n• StuGem uses ZERO Antigravity quota and installs NO coding CLI engine.\n• Google account sign-in happens exclusively in Chrome Custom Tabs / system browser — never inside an Android WebView, and StuGem stores no Google credentials.",
                        style = MaterialTheme.typography.bodySmall,
                        lineHeight = 19.sp,
                        color = TextSecondary
                    )
                }
            }

            // GitHub Account Status
            item {
                SettingsSectionCard(title = "GitHub Account (Keystore Protected)") {
                    if (state.isGitHubConnected) {
                        Text(
                            text = "Connected as @${state.githubUsername}. Token encrypted with Android Keystore AES-256-GCM.",
                            style = MaterialTheme.typography.bodySmall,
                            color = EmeraldSuccess
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = onSignOutGitHub,
                            border = BorderStroke(1.dp, RoseError)
                        ) {
                            Text("Sign Out GitHub", color = RoseError)
                        }
                    } else {
                        Text(
                            text = "Not connected yet. You can link GitHub now or wait until your first tap on Push to GitHub.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = onConnectGitHub,
                            colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary, contentColor = CyanOnPrimary)
                        ) {
                            Text("Connect GitHub")
                        }
                    }
                }
            }

            // Git Author Identity
            item {
                SettingsSectionCard(title = "Git Commit Identity (Zero AI Attribution)") {
                    Text(
                        text = "Every local and GitHub commit uses strictly this author name and email.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = authorName,
                        onValueChange = { authorName = it },
                        label = { Text("Git Author Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = authorEmail,
                        onValueChange = { authorEmail = it },
                        label = { Text("Git Author Email") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { onSaveGitIdentity(authorName, authorEmail) },
                        colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary, contentColor = CyanOnPrimary)
                    ) {
                        Text("Save Git Identity")
                    }
                }
            }

            // Diagnostics & Reset
            item {
                SettingsSectionCard(title = "Workspace Diagnostics") {
                    val h = state.bridgeHealth
                    Text(
                        text = "Bridge: ${h?.host ?: "127.0.0.1"}:${h?.port ?: state.settings.bridgePort} (${h?.status ?: "idle"})\nWebSocket stream: ${if (state.bridgeConnectedWs) "connected" else "reconnecting"}\nActive project: ${state.activeProject?.name ?: "none"}\nCheckpoints stored: ${state.checkpoints.size}",
                        fontFamily = MonoFontFamily,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { confirmReset = true },
                        border = BorderStroke(1.dp, RoseError)
                    ) {
                        Text("Reset Active Workspace", color = RoseError)
                    }
                }
            }
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            containerColor = ElevatedCard,
            title = { Text("Reset active workspace?", color = RoseError) },
            text = { Text("This recreates the active project from its starter scaffold.", color = TextSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        confirmReset = false
                        onResetWorkspace()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoseError, contentColor = ObsidianCanvas)
                ) { Text("Reset") }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = PanelSurface,
        border = BorderStroke(1.dp, BorderHairline)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = CyanPrimary)
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

/**
 * Built-In Web Preview Modal strictly confined to 127.0.0.1 / localhost preview URLs.
 * Never loads Google or any external URL.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LocalWebPreviewModal(
    previewUrl: String,
    onClose: () -> Unit
) {
    var reloadNonce by remember { mutableStateOf(0) }
    var blockedNavigationMsg by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianCanvas)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(PanelSurface)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose, modifier = Modifier.testTag("close_web_preview_button")) {
                Icon(Icons.Default.Close, "Close Preview", tint = TextPrimary)
            }
            Icon(Icons.Default.Lock, null, tint = EmeraldSuccess, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Localhost Web Preview", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                Text(previewUrl, fontFamily = MonoFontFamily, fontSize = 10.sp, color = EmeraldSuccess, maxLines = 1)
            }
            IconButton(onClick = { reloadNonce++ }) {
                Icon(Icons.Default.Refresh, "Reload preview", tint = CyanPrimary)
            }
        }
        blockedNavigationMsg?.let { msg ->
            Surface(color = AmberWarning.copy(alpha = 0.15f)) {
                Text(
                    text = msg,
                    style = MaterialTheme.typography.labelMedium,
                    color = AmberWarning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp)
                )
            }
        }
        HorizontalDivider(color = BorderHairline)

        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val host = request?.url?.host?.lowercase()
                            val scheme = request?.url?.scheme?.lowercase()
                            val isLoopback = (host == "127.0.0.1" || host == "localhost") && scheme == "http"
                            if (!isLoopback) {
                                blockedNavigationMsg = "Blocked external navigation (${request?.url}). Web Preview is strictly localhost-only."
                                return true
                            }
                            return false
                        }
                    }
                    loadUrl(previewUrl)
                }
            },
            update = { webView ->
                if (reloadNonce > 0) {
                    webView.loadUrl(previewUrl)
                }
            }
        )
    }
}

@Composable
fun ImportCodeModal(
    onDismiss: () -> Unit,
    onImportPasted: (String, String) -> Unit,
    onImportUris: (List<Uri>) -> Unit
) {
    var payload by remember { mutableStateOf("") }
    var fallbackPath by remember { mutableStateOf("imported/GeneratedFile.kt") }
    val documentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onImportUris(uris)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ElevatedCard,
        title = { Text("Import Code into Workspace", color = TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Paste AI Studio output (multi-file `--- path ---` blocks supported) or pick downloaded files via Android SAF.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                OutlinedButton(
                    onClick = { documentPicker.launch(arrayOf("text/*", "application/json", "*/*")) },
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, CyanPrimary.copy(alpha = 0.6f))
                ) {
                    Icon(Icons.Default.FolderOpen, null, tint = CyanPrimary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Pick Files from Downloads / Device", color = CyanPrimary)
                }
                OutlinedTextField(
                    value = fallbackPath,
                    onValueChange = { fallbackPath = it },
                    label = { Text("Fallback path (if single block)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = payload,
                    onValueChange = { payload = it },
                    label = { Text("Paste returned code blocks here") },
                    minLines = 5,
                    maxLines = 8,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("import_code_payload_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onImportPasted(payload, fallbackPath) },
                enabled = payload.isNotBlank(),
                modifier = Modifier.testTag("confirm_import_code_button"),
                colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary, contentColor = CyanOnPrimary)
            ) { Text("Import & Show Diffs") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun GitHubLoginModal(
    state: IdeUiState,
    onDismiss: () -> Unit,
    onStartDeviceFlow: (String) -> Unit,
    onConnectWithPat: (String) -> Unit
) {
    val modal = state.githubAuthModal
    val context = LocalContext.current
    var clientId by remember(modal.oauthClientId) { mutableStateOf(modal.oauthClientId) }
    var patInput by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ElevatedCard,
        title = { Text("One-Time GitHub Sign-In", color = TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Credentials are encrypted in Android Keystore. All future pushes execute immediately on a single tap.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                modal.statusMessage?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = CyanPrimary)
                }
                modal.errorMessage?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = RoseError)
                }

                modal.deviceCode?.let { dc ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = EmeraldContainer,
                        border = BorderStroke(1.dp, EmeraldSuccess)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("Enter this code on GitHub:", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                            Text(
                                text = dc.userCode,
                                fontFamily = MonoFontFamily,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                color = EmeraldSuccess
                            )
                            if (modal.isPolling) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = EmeraldSuccess)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Waiting for browser authorization...", fontSize = 11.sp, color = TextPrimary)
                                }
                            }
                        }
                    }
                }

                Text("Option 1: GitHub OAuth Device Flow (Browser)", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                OutlinedTextField(
                    value = clientId,
                    onValueChange = { clientId = it },
                    label = { Text("GitHub OAuth App Client ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { onStartDeviceFlow(clientId) },
                    enabled = !modal.isPolling,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary, contentColor = CyanOnPrimary)
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Start Browser Device Login")
                }

                HorizontalDivider(color = BorderHairline)
                Text("Option 2: GitHub Personal Access Token (repo + workflow)", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                OutlinedButton(
                    onClick = { CustomTabsLauncher.openExternalUrl(context, CustomTabsLauncher.GITHUB_TOKEN_CREATE_URL) },
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, BorderHairline)
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, null, tint = CyanPrimary, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Create Token in Browser", color = CyanPrimary, fontSize = 12.sp)
                }
                OutlinedTextField(
                    value = patInput,
                    onValueChange = { patInput = it },
                    label = { Text("Paste GitHub token") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("github_pat_input")
                )
                Button(
                    onClick = { onConnectWithPat(patInput) },
                    enabled = patInput.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("github_pat_connect_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldSuccess, contentColor = ObsidianCanvas)
                ) {
                    Text("Save & Connect GitHub")
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun NewProjectDialog(
    onDismiss: () -> Unit,
    onCreate: (String, ProjectScaffoldType) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf(ProjectScaffoldType.ANDROID_COMPOSE) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ElevatedCard,
        title = { Text("New Workspace Project", color = TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Project name (e.g., slumber-app)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProjectScaffoldType.entries.forEach { type ->
                        val active = type == selectedType
                        Surface(
                            onClick = { selectedType = type },
                            shape = RoundedCornerShape(8.dp),
                            color = if (active) CyanContainer else ObsidianCanvas,
                            border = BorderStroke(1.dp, if (active) CyanPrimary else BorderHairline),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = if (type == ProjectScaffoldType.ANDROID_COMPOSE) "Android Compose\n(+ Actions CI)" else "Web App\n(+ Local Preview)",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (active) CyanPrimary else TextSecondary,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name, selectedType) },
                enabled = name.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary, contentColor = CyanOnPrimary)
            ) { Text("Create Project") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
