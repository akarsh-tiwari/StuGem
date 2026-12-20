package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.components.IdeBottomTabBar
import com.example.ui.components.IdeSideNavigationRail
import com.example.ui.components.IdeTopChrome
import com.example.ui.screens.ChatTabScreen
import com.example.ui.screens.CodeTabScreen
import com.example.ui.screens.FilesTabScreen
import com.example.ui.screens.GitHubLoginModal
import com.example.ui.screens.GitTabScreen
import com.example.ui.screens.ImportCodeModal
import com.example.ui.screens.LocalWebPreviewModal
import com.example.ui.screens.McpTabScreen
import com.example.ui.screens.NewProjectDialog
import com.example.ui.screens.SettingsOverlayScreen
import com.example.ui.screens.TermTabScreen
import com.example.ui.theme.ObsidianCanvas
import com.example.ui.theme.StuGemTheme
import com.example.viewmodel.IdeTab
import com.example.viewmodel.IdeViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            StuGemTheme {
                StuGemIdeApp()
            }
        }
    }
}

@Composable
fun StuGemIdeApp(
    viewModel: IdeViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.snackbarMessage) {
        state.snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    // BackHandler for secondary overlays so system back returns cleanly to the active IDE tab
    BackHandler(enabled = state.showWebPreviewModal) {
        viewModel.toggleWebPreview(false)
    }
    BackHandler(enabled = state.showSettingsOverlay && !state.showWebPreviewModal) {
        viewModel.toggleSettings(false)
    }
    BackHandler(enabled = state.activeTab != IdeTab.CHAT && !state.showSettingsOverlay && !state.showWebPreviewModal) {
        viewModel.selectTab(IdeTab.CHAT)
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianCanvas)
    ) {
        val isExpandedWidth = maxWidth >= 600.dp

        Scaffold(
            containerColor = ObsidianCanvas,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                IdeTopChrome(
                    state = state,
                    onSelectProject = viewModel::selectProject,
                    onCreateProjectClick = { viewModel.toggleNewProjectDialog(true) },
                    onGitHubChipClick = {
                        if (state.isGitHubConnected) {
                            viewModel.selectTab(IdeTab.GIT)
                        } else {
                            viewModel.openGitHubLoginModal(pendingPush = false)
                        }
                    },
                    onSettingsClick = { viewModel.toggleSettings(true) }
                )
            },
            bottomBar = {
                if (!isExpandedWidth) {
                    IdeBottomTabBar(
                        activeTab = state.activeTab,
                        pendingChangesCount = state.gitStatus?.changes?.size ?: 0,
                        hasPendingCommand = state.pendingCommand != null,
                        onSelectTab = viewModel::selectTab
                    )
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isExpandedWidth) {
                    IdeSideNavigationRail(
                        activeTab = state.activeTab,
                        onSelectTab = viewModel::selectTab
                    )
                }
                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (state.activeTab) {
                        IdeTab.CHAT -> ChatTabScreen(
                            state = state,
                            onDismissSetupBanner = viewModel::dismissSetupBanner,
                            onPromptDraftChange = viewModel::updatePromptDraft,
                            onSubmitPrompt = { viewModel.submitOrQueueInstruction() },
                            onCopyAndOpenAiStudio = { viewModel.copyAndOpenAiStudio(context) },
                            onOpenImportCode = { viewModel.toggleImportCodeModal(true) },
                            onOpenWebPreview = { viewModel.toggleWebPreview(true) },
                            onRestoreCheckpoint = viewModel::restoreLastCheckpoint,
                            onQuickAction = viewModel::triggerQuickAction,
                            onRemoveQueued = viewModel::removeQueuedMessage,
                            onApproveCommand = viewModel::approvePendingCommand,
                            onDenyCommand = viewModel::denyPendingCommand,
                            onPushToGitHubTap = viewModel::onExplicitPushToGitHubTap
                        )

                        IdeTab.FILES -> FilesTabScreen(
                            state = state,
                            onOpenFile = viewModel::openFileInEditor,
                            onCreateEntry = viewModel::createWorkspaceFile,
                            onRenameEntry = viewModel::renameWorkspacePath,
                            onDeleteEntry = viewModel::deleteWorkspacePath,
                            onOpenWebPreview = { viewModel.toggleWebPreview(true) }
                        )

                        IdeTab.CODE -> CodeTabScreen(
                            state = state,
                            onContentChange = viewModel::updateEditorContent,
                            onUndo = viewModel::undoEditor,
                            onRedo = viewModel::redoEditor,
                            onSave = viewModel::saveOpenFile
                        )

                        IdeTab.TERM -> TermTabScreen(
                            state = state,
                            onInputChange = viewModel::updateTerminalInput,
                            onRunCommand = viewModel::runTerminalCommand,
                            onApprovePending = viewModel::approvePendingCommand,
                            onDenyPending = viewModel::denyPendingCommand
                        )

                        IdeTab.GIT -> GitTabScreen(
                            state = state,
                            onToggleStage = viewModel::toggleStageFile,
                            onStageAll = viewModel::stageAllFiles,
                            onCommit = viewModel::commitLocalChanges,
                            onSwitchBranch = viewModel::createOrSwitchBranch,
                            onUpdateRemote = viewModel::updateRemoteConfig,
                            onPushToGitHubTap = viewModel::onExplicitPushToGitHubTap,
                            onRefreshActions = { viewModel.startPollingGitHubActions() }
                        )

                        IdeTab.MCP -> McpTabScreen(
                            state = state,
                            onCopyBearerToken = viewModel::copyBridgeBearerToken,
                            onRotateBearerToken = viewModel::rotateBridgeBearerToken,
                            onRestartPort = viewModel::restartBridgeOnPort,
                            onRefreshMetrics = viewModel::refreshBridgeMetrics,
                            onAddSchedule = viewModel::addStartGateSchedule,
                            onToggleSchedule = viewModel::toggleScheduleEnabled,
                            onTriggerScheduleNow = viewModel::triggerScheduleNow,
                            onDeleteSchedule = viewModel::deleteSchedule
                        )
                    }
                }
            }
        }

        // Full-screen Settings overlay
        if (state.showSettingsOverlay) {
            SettingsOverlayScreen(
                state = state,
                onClose = { viewModel.toggleSettings(false) },
                onPresetSelected = viewModel::setCommandPermissionPreset,
                onSaveGitIdentity = viewModel::updateGitIdentity,
                onConnectGitHub = { viewModel.openGitHubLoginModal(pendingPush = false) },
                onSignOutGitHub = viewModel::signOutGitHub,
                onResetWorkspace = viewModel::resetActiveWorkspace
            )
        }

        // Built-In Localhost Web Preview Modal (strictly 127.0.0.1 only)
        if (state.showWebPreviewModal) {
            LocalWebPreviewModal(
                previewUrl = state.previewUrl,
                onClose = { viewModel.toggleWebPreview(false) }
            )
        }

        // Multi-file Code Import Modal
        if (state.showImportCodeModal) {
            ImportCodeModal(
                onDismiss = { viewModel.toggleImportCodeModal(false) },
                onImportPasted = viewModel::importPastedCode,
                onImportUris = viewModel::importFilesFromUris
            )
        }

        // One-Time GitHub Sign-In Modal (Device Flow + PAT)
        if (state.githubAuthModal.isOpen) {
            GitHubLoginModal(
                state = state,
                onDismiss = viewModel::closeGitHubLoginModal,
                onStartDeviceFlow = { clientId -> viewModel.startGitHubDeviceFlow(clientId, context) },
                onConnectWithPat = viewModel::connectWithPersonalAccessToken
            )
        }

        // Create Project Dialog
        if (state.showNewProjectDialog) {
            NewProjectDialog(
                onDismiss = { viewModel.toggleNewProjectDialog(false) },
                onCreate = viewModel::createProject
            )
        }
    }
}
