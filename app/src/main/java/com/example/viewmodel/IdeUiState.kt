package com.example.viewmodel

import com.example.data.GitHubDeviceCodeResponse
import com.example.data.GitHubWorkflowRun
import com.example.data.StuGemSettings
import com.stugem.bridge.client.BridgeHealthResponse
import com.stugem.bridge.client.ConnectedAgentInfo
import com.stugem.bridge.client.QuotaTelemetry
import com.stugem.workspace.CheckpointSnapshot
import com.stugem.workspace.ExecutionPhase
import com.stugem.workspace.FileDiff
import com.stugem.workspace.GitStatusSummary
import com.stugem.workspace.PendingCommandRequest
import com.stugem.workspace.StartGateSchedule
import com.stugem.workspace.WorkspaceFileEntry
import com.stugem.workspace.WorkspaceProject

enum class IdeTab(val label: String) {
    CHAT("Chat"),
    FILES("Files"),
    CODE("Code"),
    TERM("Term"),
    GIT("Git"),
    MCP("MCP")
}

sealed class ChatTimelineItem(open val id: String, open val timestampMs: Long) {
    data class UserInstruction(
        override val id: String,
        override val timestampMs: Long,
        val instruction: String,
        val composedPrompt: String
    ) : ChatTimelineItem(id, timestampMs)

    data class AgentUpdate(
        override val id: String,
        override val timestampMs: Long,
        val title: String,
        val body: String,
        val isStreaming: Boolean = false
    ) : ChatTimelineItem(id, timestampMs)

    data class FileDiffGroup(
        override val id: String,
        override val timestampMs: Long,
        val summary: String,
        val diffs: List<FileDiff>,
        val checkpointId: String?
    ) : ChatTimelineItem(id, timestampMs)

    data class CommandGateCard(
        override val id: String,
        override val timestampMs: Long,
        val request: PendingCommandRequest,
        val status: CommandCardStatus = CommandCardStatus.PENDING,
        val outputSummary: String? = null
    ) : ChatTimelineItem(id, timestampMs)

    data class CheckpointNotice(
        override val id: String,
        override val timestampMs: Long,
        val checkpoint: CheckpointSnapshot,
        val restored: Boolean = false
    ) : ChatTimelineItem(id, timestampMs)
}

enum class CommandCardStatus {
    PENDING,
    APPROVED_EXECUTED,
    DENIED
}

data class TerminalEntry(
    val id: String,
    val command: String,
    val stdout: String,
    val stderr: String,
    val exitCode: Int,
    val durationMs: Long,
    val timestampMs: Long,
    val blockedByGate: Boolean = false
)

data class CodeEditorState(
    val openFilePath: String? = null,
    val content: String = "",
    val savedContent: String = "",
    val undoStack: List<String> = emptyList(),
    val redoStack: List<String> = emptyList()
) {
    val isDirty: Boolean get() = openFilePath != null && content != savedContent
    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()
}

data class GitHubAuthModalState(
    val isOpen: Boolean = false,
    val pendingPushAfterLogin: Boolean = false,
    val oauthClientId: String = "",
    val deviceCode: GitHubDeviceCodeResponse? = null,
    val isPolling: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

data class IdeUiState(
    val activeTab: IdeTab = IdeTab.CHAT,
    val settings: StuGemSettings = StuGemSettings(),
    val showSetupBanner: Boolean = true,
    val showSettingsOverlay: Boolean = false,
    val showWebPreviewModal: Boolean = false,
    val showImportCodeModal: Boolean = false,
    val showNewProjectDialog: Boolean = false,

    // Workspace & Files
    val projects: List<WorkspaceProject> = emptyList(),
    val activeProject: WorkspaceProject? = null,
    val fileTree: List<WorkspaceFileEntry> = emptyList(),
    val codeEditor: CodeEditorState = CodeEditorState(),
    val checkpoints: List<CheckpointSnapshot> = emptyList(),

    // Chat, Prompt Composer, Queue & Gates
    val chatItems: List<ChatTimelineItem> = emptyList(),
    val promptDraft: String = "",
    val lastBuiltPrompt: String = "",
    val messageQueue: List<String> = emptyList(),
    val isStreamingTurn: Boolean = false,
    val executionPhase: ExecutionPhase = ExecutionPhase.IDLE,
    val pushGateVisible: Boolean = false,
    val pendingCommand: PendingCommandRequest? = null,

    // Terminal
    val terminalEntries: List<TerminalEntry> = emptyList(),
    val terminalInput: String = "",

    // Git & GitHub
    val gitStatus: GitStatusSummary? = null,
    val workingDiffs: List<FileDiff> = emptyList(),
    val githubUsername: String? = null,
    val githubAuthModal: GitHubAuthModalState = GitHubAuthModalState(),
    val isPushingToGitHub: Boolean = false,
    val lastPushMessage: String? = null,
    val workflowRuns: List<GitHubWorkflowRun> = emptyList(),
    val isPollingActions: Boolean = false,

    // Bridge & MCP
    val bridgeHealth: BridgeHealthResponse? = null,
    val bridgeConnectedWs: Boolean = false,
    val bridgeBearerToken: String = "",
    val quotaTelemetry: QuotaTelemetry = QuotaTelemetry(),
    val connectedAgents: List<ConnectedAgentInfo> = emptyList(),
    val schedules: List<StartGateSchedule> = emptyList(),

    // Feedback snackbar
    val snackbarMessage: String? = null
) {
    val isGitHubConnected: Boolean get() = !githubUsername.isNullOrBlank()
    val previewUrl: String
        get() {
            val port = bridgeHealth?.port?.takeIf { it > 0 } ?: settings.bridgePort
            val projectId = activeProject?.id ?: "calculator-web"
            return "http://127.0.0.1:$port/preview/$projectId/index.html"
        }
}
