package com.example.viewmodel

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CustomTabsLauncher
import com.example.data.DevicePollResult
import com.example.data.GitHubRestClient
import com.example.data.SecureTokenStore
import com.example.data.SettingsRepository
import com.example.data.TokenExpiredException
import com.stugem.bridge.client.BridgeHttpClient
import com.stugem.bridge.client.BridgeStreamEvent
import com.stugem.bridge.server.LocalBridgeServer
import com.stugem.workspace.CheckpointEngine
import com.stugem.workspace.CommandPermissionPreset
import com.stugem.workspace.GateResult
import com.stugem.workspace.LocalGitEngine
import com.stugem.workspace.MasterPromptBuilder
import com.stugem.workspace.ProjectScaffoldType
import com.stugem.workspace.ProjectScaffolder
import com.stugem.workspace.StartGateSchedule
import com.stugem.workspace.WorkflowGateStateMachine
import com.stugem.workspace.WorkspaceManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.WebSocket
import java.io.File
import java.util.UUID

class IdeViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext: Context = application.applicationContext
    private val settingsRepo = SettingsRepository(appContext)
    private val tokenStore = SecureTokenStore(appContext)
    private val githubClient = GitHubRestClient()

    private val workspacesRoot = File(appContext.filesDir, "stugem_workspaces")
    private val workspaceManager = WorkspaceManager(workspacesRoot)
    private val gateStateMachine = WorkflowGateStateMachine()

    private val bridgeServer = LocalBridgeServer(
        workspaceManager = workspaceManager,
        gateStateMachine = gateStateMachine,
        activeProjectIdProvider = { _uiState.value.activeProject?.id ?: "calculator-web" }
    )

    private var bridgeClient: BridgeHttpClient? = null
    private var eventWebSocket: WebSocket? = null
    private var devicePollJob: Job? = null
    private var actionsPollJob: Job? = null

    private val _uiState = MutableStateFlow(
        IdeUiState(
            githubUsername = tokenStore.getGitHubUsername(),
            githubAuthModal = GitHubAuthModalState(oauthClientId = tokenStore.getOAuthClientId())
        )
    )
    val uiState: StateFlow<IdeUiState> = _uiState.asStateFlow()

    init {
        initializeWorkspaceAndBridge()
        observeSettings()
    }

    private fun observeSettings() {
        viewModelScope.launch {
            settingsRepo.settingsFlow.collect { settings ->
                gateStateMachine.setCommandPreset(settings.commandPreset)
                _uiState.update { current ->
                    current.copy(
                        settings = settings,
                        showSetupBanner = !settings.setupCheckDismissed
                    )
                }
            }
        }
    }

    private fun initializeWorkspaceAndBridge() {
        viewModelScope.launch(Dispatchers.IO) {
            var projects = workspaceManager.listProjects()
            if (projects.isEmpty()) {
                workspaceManager.createProject(
                    name = "calculator-web",
                    type = ProjectScaffoldType.WEB_APP
                )
                workspaceManager.createProject(
                    name = "stugem-android-starter",
                    type = ProjectScaffoldType.ANDROID_COMPOSE
                )
                projects = workspaceManager.listProjects()
            }

            val boundPort = bridgeServer.start(_uiState.value.settings.bridgePort)
            val client = BridgeHttpClient(
                host = "127.0.0.1",
                port = boundPort,
                bearerTokenProvider = { bridgeServer.currentBearerToken() }
            )
            bridgeClient = client
            connectBridgeWebSocket(client)

            val active = projects.firstOrNull()
            withContext(Dispatchers.Main) {
                _uiState.update { state ->
                    state.copy(
                        projects = projects,
                        activeProject = active,
                        bridgeHealth = bridgeServer.getHealth(),
                        bridgeBearerToken = bridgeServer.currentBearerToken(),
                        quotaTelemetry = bridgeServer.getQuotaTelemetry(),
                        connectedAgents = bridgeServer.listConnectedAgents(),
                        schedules = gateStateMachine.listSchedules(),
                        chatItems = listOf(
                            ChatTimelineItem.AgentUpdate(
                                id = nextId("welcome"),
                                timestampMs = System.currentTimeMillis(),
                                title = "StuGem Workspace Ready (v${WorkspaceManager.STUGEM_VERSION})",
                                body = "Local bridge listening on 127.0.0.1:$boundPort (zero coding CLI, zero Antigravity quota). Type an instruction below to compose your prompt and launch AI Studio in Chrome Custom Tabs, then import returned files for automatic diffs, checkpoints, and 1-tap GitHub Push."
                            )
                        )
                    )
                }
                if (active != null) {
                    refreshActiveProjectState(active.id, autoOpenFirstFile = true)
                }
            }
        }
    }

    private fun connectBridgeWebSocket(client: BridgeHttpClient) {
        eventWebSocket?.close(1000, "Reconnect")
        eventWebSocket = client.connectEventStream(
            onEvent = { event -> handleBridgeEvent(event) },
            onStateChanged = { connected ->
                _uiState.update { it.copy(bridgeConnectedWs = connected) }
            }
        )
    }

    private fun handleBridgeEvent(event: BridgeStreamEvent) {
        _uiState.update { state ->
            val updatedAgents = bridgeServer.listConnectedAgents()
            val updatedQuota = bridgeServer.getQuotaTelemetry()
            val updatedHealth = bridgeServer.getHealth()
            val updatedPending = gateStateMachine.snapshot().pendingCommand
            val newItems = if (event.type == "gate.command_approval_required" && updatedPending != null) {
                state.chatItems + ChatTimelineItem.CommandGateCard(
                    id = updatedPending.id,
                    timestampMs = event.timestampMs,
                    request = updatedPending
                )
            } else {
                state.chatItems
            }
            state.copy(
                connectedAgents = updatedAgents,
                quotaTelemetry = updatedQuota,
                bridgeHealth = updatedHealth,
                pendingCommand = updatedPending,
                executionPhase = gateStateMachine.snapshot().phase,
                chatItems = newItems
            )
        }
    }

    fun selectTab(tab: IdeTab) {
        _uiState.update { it.copy(activeTab = tab) }
        if (tab == IdeTab.GIT || tab == IdeTab.FILES) {
            _uiState.value.activeProject?.id?.let { refreshActiveProjectState(it, false) }
        }
        if (tab == IdeTab.MCP) {
            refreshBridgeMetrics()
        }
    }

    fun dismissSetupBanner() {
        viewModelScope.launch { settingsRepo.dismissSetupCheck() }
        _uiState.update { it.copy(showSetupBanner = false) }
    }

    fun toggleSettings(open: Boolean) {
        _uiState.update { it.copy(showSettingsOverlay = open) }
    }

    fun toggleWebPreview(open: Boolean) {
        _uiState.update { it.copy(showWebPreviewModal = open) }
    }

    fun toggleImportCodeModal(open: Boolean) {
        _uiState.update { it.copy(showImportCodeModal = open) }
    }

    fun toggleNewProjectDialog(open: Boolean) {
        _uiState.update { it.copy(showNewProjectDialog = open) }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun updatePromptDraft(text: String) {
        _uiState.update { it.copy(promptDraft = text) }
    }

    // --- Project & File Operations ---

    fun selectProject(projectId: String) {
        val target = _uiState.value.projects.firstOrNull { it.id == projectId } ?: return
        _uiState.update { it.copy(activeProject = target, codeEditor = CodeEditorState()) }
        refreshActiveProjectState(projectId, autoOpenFirstFile = true)
    }

    fun createProject(name: String, type: ProjectScaffoldType) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val s = _uiState.value.settings
            val created = workspaceManager.createProject(
                name = cleanName,
                type = type,
                authorName = s.gitAuthorName,
                authorEmail = s.gitAuthorEmail
            )
            val all = workspaceManager.listProjects()
            withContext(Dispatchers.Main) {
                _uiState.update {
                    it.copy(
                        projects = all,
                        activeProject = created,
                        showNewProjectDialog = false,
                        snackbarMessage = "Created project '${created.name}'"
                    )
                }
                refreshActiveProjectState(created.id, autoOpenFirstFile = true)
            }
        }
    }

    fun refreshActiveProjectState(projectId: String, autoOpenFirstFile: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            val dir = workspaceManager.resolveProjectDir(projectId)
            val tree = workspaceManager.listFileTree(dir)
            val gitEngine = LocalGitEngine(dir)
            val gitStatus = gitEngine.getStatusSummary()
            val diffs = gitEngine.computeWorkingTreeDiffs()
            val checkpoints = CheckpointEngine(dir).listCheckpoints()

            val currentOpen = _uiState.value.codeEditor.openFilePath
            val fileToOpen = when {
                currentOpen != null && tree.any { !it.isDirectory && it.relativePath == currentOpen } -> currentOpen
                autoOpenFirstFile -> tree.firstOrNull { !it.isDirectory }?.relativePath
                else -> null
            }
            val loadedContent = fileToOpen?.let {
                runCatching { workspaceManager.readFile(dir, it) }.getOrNull()
            }

            withContext(Dispatchers.Main) {
                _uiState.update { state ->
                    val updatedEditor = if (fileToOpen != null && loadedContent != null &&
                        (state.codeEditor.openFilePath != fileToOpen || !state.codeEditor.isDirty)
                    ) {
                        CodeEditorState(
                            openFilePath = fileToOpen,
                            content = loadedContent,
                            savedContent = loadedContent
                        )
                    } else {
                        state.codeEditor
                    }
                    state.copy(
                        fileTree = tree,
                        gitStatus = gitStatus,
                        workingDiffs = diffs,
                        checkpoints = checkpoints,
                        codeEditor = updatedEditor,
                        quotaTelemetry = bridgeServer.getQuotaTelemetry(),
                        bridgeHealth = bridgeServer.getHealth()
                    )
                }
            }
        }
    }

    fun openFileInEditor(relativePath: String) {
        val projectId = _uiState.value.activeProject?.id ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val dir = workspaceManager.resolveProjectDir(projectId)
            val content = runCatching { workspaceManager.readFile(dir, relativePath) }.getOrNull() ?: return@launch
            withContext(Dispatchers.Main) {
                _uiState.update {
                    it.copy(
                        codeEditor = CodeEditorState(
                            openFilePath = relativePath,
                            content = content,
                            savedContent = content
                        ),
                        activeTab = IdeTab.CODE
                    )
                }
            }
        }
    }

    fun updateEditorContent(newContent: String) {
        _uiState.update { state ->
            val ed = state.codeEditor
            if (ed.content == newContent) return@update state
            val nextUndo = (ed.undoStack + ed.content).takeLast(40)
            state.copy(
                codeEditor = ed.copy(
                    content = newContent,
                    undoStack = nextUndo,
                    redoStack = emptyList()
                )
            )
        }
    }

    fun undoEditor() {
        _uiState.update { state ->
            val ed = state.codeEditor
            val prev = ed.undoStack.lastOrNull() ?: return@update state
            state.copy(
                codeEditor = ed.copy(
                    content = prev,
                    undoStack = ed.undoStack.dropLast(1),
                    redoStack = (ed.redoStack + ed.content).takeLast(40)
                )
            )
        }
    }

    fun redoEditor() {
        _uiState.update { state ->
            val ed = state.codeEditor
            val next = ed.redoStack.lastOrNull() ?: return@update state
            state.copy(
                codeEditor = ed.copy(
                    content = next,
                    undoStack = (ed.undoStack + ed.content).takeLast(40),
                    redoStack = ed.redoStack.dropLast(1)
                )
            )
        }
    }

    fun saveOpenFile() {
        val projectId = _uiState.value.activeProject?.id ?: return
        val ed = _uiState.value.codeEditor
        val path = ed.openFilePath ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val dir = workspaceManager.resolveProjectDir(projectId)
            CheckpointEngine(dir).createSnapshot("Before saving $path")
            workspaceManager.writeFile(dir, path, ed.content)
            withContext(Dispatchers.Main) {
                _uiState.update {
                    it.copy(
                        codeEditor = it.codeEditor.copy(savedContent = ed.content),
                        snackbarMessage = "Saved $path"
                    )
                }
                refreshActiveProjectState(projectId, false)
            }
        }
    }

    fun createWorkspaceFile(relativePath: String, isDirectory: Boolean) {
        val projectId = _uiState.value.activeProject?.id ?: return
        val clean = relativePath.trim().removePrefix("/")
        if (clean.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val dir = workspaceManager.resolveProjectDir(projectId)
                if (isDirectory) {
                    workspaceManager.createDirectory(dir, clean)
                } else {
                    workspaceManager.writeFile(dir, clean, "")
                }
            }.onSuccess {
                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(snackbarMessage = "Created $clean") }
                    refreshActiveProjectState(projectId, false)
                    if (!isDirectory) openFileInEditor(clean)
                }
            }.onFailure { err ->
                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(snackbarMessage = err.message ?: "Create failed") }
                }
            }
        }
    }

    fun renameWorkspacePath(oldPath: String, newPath: String) {
        val projectId = _uiState.value.activeProject?.id ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val dir = workspaceManager.resolveProjectDir(projectId)
                workspaceManager.renamePath(dir, oldPath, newPath)
            }.onSuccess {
                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(snackbarMessage = "Renamed to $newPath") }
                    refreshActiveProjectState(projectId, false)
                }
            }.onFailure { err ->
                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(snackbarMessage = err.message ?: "Rename failed") }
                }
            }
        }
    }

    fun deleteWorkspacePath(relativePath: String) {
        val projectId = _uiState.value.activeProject?.id ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val dir = workspaceManager.resolveProjectDir(projectId)
                CheckpointEngine(dir).createSnapshot("Before deleting $relativePath")
                workspaceManager.deletePath(dir, relativePath)
            }.onSuccess {
                withContext(Dispatchers.Main) {
                    _uiState.update { state ->
                        val nextEd = if (state.codeEditor.openFilePath == relativePath) CodeEditorState() else state.codeEditor
                        state.copy(codeEditor = nextEd, snackbarMessage = "Deleted $relativePath")
                    }
                    refreshActiveProjectState(projectId, false)
                }
            }
        }
    }

    // --- Hybrid Prompt Composer + AI Studio Custom Tab Flow + Message Queue ---

    fun submitOrQueueInstruction(instructionOverride: String? = null) {
        val text = (instructionOverride ?: _uiState.value.promptDraft).trim()
        if (text.isEmpty()) return

        if (_uiState.value.isStreamingTurn) {
            _uiState.update {
                it.copy(
                    messageQueue = it.messageQueue + text,
                    promptDraft = "",
                    snackbarMessage = "Queued next prompt (${it.messageQueue.size + 1} waiting)"
                )
            }
            return
        }

        val project = _uiState.value.activeProject ?: return
        _uiState.update { it.copy(promptDraft = "", isStreamingTurn = true) }

        viewModelScope.launch(Dispatchers.IO) {
            // 1. Enforce START-GATE via explicit user instruction
            gateStateMachine.triggerManualStart(text)

            // 2. Automatic pre-turn checkpoint snapshot
            val dir = workspaceManager.resolveProjectDir(project.id)
            val checkpoint = CheckpointEngine(dir).createSnapshot("Before prompt: ${text.take(40)}")

            // 3. Build complete ready-to-paste prompt with MasterPromptBuilder
            val existingPaths = workspaceManager.listFileTree(dir)
                .filterNot { it.isDirectory }
                .map { it.relativePath }
            val readyPrompt = MasterPromptBuilder.buildReadyToPastePrompt(text, project, existingPaths)
            bridgeServer.recordPromptComposed()

            val userItem = ChatTimelineItem.UserInstruction(
                id = nextId("usr"),
                timestampMs = System.currentTimeMillis(),
                instruction = text,
                composedPrompt = readyPrompt
            )
            val cpNotice = ChatTimelineItem.CheckpointNotice(
                id = nextId("cp"),
                timestampMs = System.currentTimeMillis(),
                checkpoint = checkpoint
            )
            val responseId = nextId("agt")

            withContext(Dispatchers.Main) {
                copyToClipboard("StuGem Prompt", readyPrompt)
                _uiState.update { state ->
                    state.copy(
                        lastBuiltPrompt = readyPrompt,
                        executionPhase = gateStateMachine.snapshot().phase,
                        chatItems = state.chatItems + cpNotice + userItem + ChatTimelineItem.AgentUpdate(
                            id = responseId,
                            timestampMs = System.currentTimeMillis(),
                            title = "Prompt Ready for AI Studio",
                            body = "",
                            isStreaming = true
                        )
                    )
                }
            }

            // Stream honest guidance into chat timeline
            val fullReply = "Checkpoint saved (${checkpoint.fileCount} files). Full GitHub-ready prompt copied to clipboard. Tap \"Copy & Open AI Studio\" to launch AI Studio in Chrome Custom Tabs, tap Run once, then tap \"Import Code\" to apply returned files as structured diff cards."
            val chunks = fullReply.chunked(28)
            val builder = StringBuilder()
            for (chunk in chunks) {
                builder.append(chunk)
                val snapshotText = builder.toString()
                withContext(Dispatchers.Main) {
                    _uiState.update { state ->
                        state.copy(
                            chatItems = state.chatItems.map { item ->
                                if (item.id == responseId && item is ChatTimelineItem.AgentUpdate) {
                                    item.copy(body = snapshotText, isStreaming = true)
                                } else item
                            }
                        )
                    }
                }
                delay(24)
            }

            withContext(Dispatchers.Main) {
                _uiState.update { state ->
                    state.copy(
                        isStreamingTurn = false,
                        quotaTelemetry = bridgeServer.getQuotaTelemetry(),
                        chatItems = state.chatItems.map { item ->
                            if (item.id == responseId && item is ChatTimelineItem.AgentUpdate) {
                                item.copy(isStreaming = false)
                            } else item
                        }
                    )
                }
                refreshActiveProjectState(project.id, false)
                drainNextQueuedPromptIfAny()
            }
        }
    }

    private fun drainNextQueuedPromptIfAny() {
        val next = _uiState.value.messageQueue.firstOrNull() ?: return
        _uiState.update { it.copy(messageQueue = it.messageQueue.drop(1)) }
        submitOrQueueInstruction(next)
    }

    fun removeQueuedMessage(index: Int) {
        _uiState.update { state ->
            state.copy(messageQueue = state.messageQueue.filterIndexed { i, _ -> i != index })
        }
    }

    fun copyAndOpenAiStudio(context: Context, promptText: String = _uiState.value.lastBuiltPrompt) {
        if (promptText.isNotBlank()) {
            copyToClipboard("StuGem Prompt", promptText)
        }
        val opened = CustomTabsLauncher.openExternalUrl(context, CustomTabsLauncher.AI_STUDIO_URL)
        _uiState.update {
            it.copy(
                snackbarMessage = if (opened) {
                    "Prompt copied — AI Studio opened in browser"
                } else {
                    "Prompt copied — open aistudio.google.com in your browser"
                }
            )
        }
    }

    fun triggerQuickAction(action: String) {
        when (action) {
            "/test" -> requestCommandExecution("git status", "Quick action /test workspace check")
            "/fix-errors" -> submitOrQueueInstruction("Inspect compilation or layout errors in the active project and return complete fixed files.")
            "restore" -> restoreLastCheckpoint()
        }
    }

    // --- Code Import (Paste or SAF Document Picker) -> Diff Cards + Push Gate ---

    fun importPastedCode(rawPayload: String, fallbackPath: String) {
        val projectId = _uiState.value.activeProject?.id ?: return
        if (rawPayload.isBlank()) return

        viewModelScope.launch(Dispatchers.IO) {
            val dir = workspaceManager.resolveProjectDir(projectId)
            val imported = workspaceManager.importCodePayload(
                projectDir = dir,
                rawPayload = rawPayload,
                fallbackPath = fallbackPath.ifBlank { "imported/Main.kt" },
                checkpointLabel = "Before code import"
            )
            bridgeServer.recordImportApplied()
            gateStateMachine.markBuildCompleteReadyForPush()

            val diffItem = ChatTimelineItem.FileDiffGroup(
                id = nextId("diff"),
                timestampMs = System.currentTimeMillis(),
                summary = "Imported ${imported.diffs.size} file(s) from AI Studio output",
                diffs = imported.diffs,
                checkpointId = imported.checkpoint.id
            )
            withContext(Dispatchers.Main) {
                _uiState.update { state ->
                    state.copy(
                        showImportCodeModal = false,
                        pushGateVisible = gateStateMachine.snapshot().pushGateVisible,
                        executionPhase = gateStateMachine.snapshot().phase,
                        quotaTelemetry = bridgeServer.getQuotaTelemetry(),
                        chatItems = state.chatItems + diffItem,
                        snackbarMessage = "Imported ${imported.diffs.size} file(s). Review diffs or Push to GitHub."
                    )
                }
                refreshActiveProjectState(projectId, false)
            }
        }
    }

    fun importFilesFromUris(uris: List<Uri>) {
        val projectId = _uiState.value.activeProject?.id ?: return
        if (uris.isEmpty()) return

        viewModelScope.launch(Dispatchers.IO) {
            val dir = workspaceManager.resolveProjectDir(projectId)
            val checkpoint = CheckpointEngine(dir).createSnapshot("Before SAF file import (${uris.size} files)")
            val diffs = mutableListOf<com.stugem.workspace.FileDiff>()

            for (uri in uris) {
                val fileName = resolveDisplayName(uri) ?: "imported_${System.currentTimeMillis()}.txt"
                val content = appContext.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: continue
                diffs += workspaceManager.writeFile(dir, fileName, content)
            }

            if (diffs.isNotEmpty()) {
                bridgeServer.recordImportApplied()
                gateStateMachine.markBuildCompleteReadyForPush()
                val diffItem = ChatTimelineItem.FileDiffGroup(
                    id = nextId("diff"),
                    timestampMs = System.currentTimeMillis(),
                    summary = "Imported ${diffs.size} file(s) from device",
                    diffs = diffs,
                    checkpointId = checkpoint.id
                )
                withContext(Dispatchers.Main) {
                    _uiState.update { state ->
                        state.copy(
                            showImportCodeModal = false,
                            pushGateVisible = true,
                            executionPhase = gateStateMachine.snapshot().phase,
                            chatItems = state.chatItems + diffItem,
                            snackbarMessage = "Imported ${diffs.size} file(s) cleanly"
                        )
                    }
                    refreshActiveProjectState(projectId, false)
                }
            }
        }
    }

    fun restoreLastCheckpoint() {
        val projectId = _uiState.value.activeProject?.id ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val dir = workspaceManager.resolveProjectDir(projectId)
            val restored = CheckpointEngine(dir).restoreLastCheckpoint()
            withContext(Dispatchers.Main) {
                if (restored != null) {
                    _uiState.update { state ->
                        state.copy(
                            chatItems = state.chatItems + ChatTimelineItem.CheckpointNotice(
                                id = nextId("cpr"),
                                timestampMs = System.currentTimeMillis(),
                                checkpoint = restored,
                                restored = true
                            ),
                            snackbarMessage = "Restored checkpoint: ${restored.label}"
                        )
                    }
                    refreshActiveProjectState(projectId, false)
                } else {
                    _uiState.update { it.copy(snackbarMessage = "No checkpoints available yet") }
                }
            }
        }
    }

    // --- Command Permission Gate & Local Terminal ---

    fun updateTerminalInput(text: String) {
        _uiState.update { it.copy(terminalInput = text) }
    }

    fun runTerminalCommand(commandOverride: String? = null) {
        val cmd = (commandOverride ?: _uiState.value.terminalInput).trim()
        if (cmd.isEmpty()) return
        _uiState.update { it.copy(terminalInput = "") }
        requestCommandExecution(cmd, "Local shell command")
    }

    fun requestCommandExecution(command: String, reason: String) {
        val projectId = _uiState.value.activeProject?.id ?: return
        val client = bridgeClient ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val result = client.executeShell(projectId, command).getOrNull() ?: return@launch
            val pending = gateStateMachine.snapshot().pendingCommand
            withContext(Dispatchers.Main) {
                if (result.blockedByGate && pending != null) {
                    _uiState.update { state ->
                        state.copy(
                            pendingCommand = pending,
                            executionPhase = gateStateMachine.snapshot().phase,
                            chatItems = state.chatItems + ChatTimelineItem.CommandGateCard(
                                id = pending.id,
                                timestampMs = System.currentTimeMillis(),
                                request = pending
                            ),
                            terminalEntries = state.terminalEntries + TerminalEntry(
                                id = nextId("term"),
                                command = command,
                                stdout = "",
                                stderr = "Paused by Command Permission Gate — approve in Chat or below.",
                                exitCode = 126,
                                durationMs = 0L,
                                timestampMs = System.currentTimeMillis(),
                                blockedByGate = true
                            )
                        )
                    }
                } else {
                    appendTerminalResult(result)
                }
            }
        }
    }

    fun approvePendingCommand(requestId: String) {
        val pending = _uiState.value.pendingCommand ?: return
        if (pending.id != requestId) return
        val projectId = _uiState.value.activeProject?.id ?: return
        val client = bridgeClient ?: return

        viewModelScope.launch(Dispatchers.IO) {
            val decision = gateStateMachine.approveCommand(requestId)
            if (decision !is GateResult.Allowed) return@launch
            val execResult = client.executeShell(projectId, pending.command, approvedRequestId = requestId).getOrNull()
            withContext(Dispatchers.Main) {
                _uiState.update { state ->
                    val summary = execResult?.let {
                        val combined = (it.stdout + "\n" + it.stderr).trim().take(220)
                        "Exit ${it.exitCode} (${it.durationMs}ms)${if (combined.isNotEmpty()) ": $combined" else ""}"
                    } ?: "Executed"
                    state.copy(
                        pendingCommand = null,
                        executionPhase = gateStateMachine.snapshot().phase,
                        quotaTelemetry = bridgeServer.getQuotaTelemetry(),
                        chatItems = state.chatItems.map { item ->
                            if (item is ChatTimelineItem.CommandGateCard && item.id == requestId) {
                                item.copy(
                                    status = CommandCardStatus.APPROVED_EXECUTED,
                                    outputSummary = summary
                                )
                            } else item
                        }
                    )
                }
                if (execResult != null) appendTerminalResult(execResult)
                refreshActiveProjectState(projectId, false)
            }
        }
    }

    fun denyPendingCommand(requestId: String) {
        gateStateMachine.denyCommand(requestId)
        _uiState.update { state ->
            state.copy(
                pendingCommand = null,
                executionPhase = gateStateMachine.snapshot().phase,
                chatItems = state.chatItems.map { item ->
                    if (item is ChatTimelineItem.CommandGateCard && item.id == requestId) {
                        item.copy(
                            status = CommandCardStatus.DENIED,
                            outputSummary = "Denied by user."
                        )
                    } else item
                },
                snackbarMessage = "Command denied"
            )
        }
    }

    private fun appendTerminalResult(res: com.stugem.bridge.client.ShellExecutionResult) {
        _uiState.update { state ->
            state.copy(
                quotaTelemetry = bridgeServer.getQuotaTelemetry(),
                terminalEntries = state.terminalEntries + TerminalEntry(
                    id = nextId("term"),
                    command = res.command,
                    stdout = res.stdout,
                    stderr = res.stderr,
                    exitCode = res.exitCode,
                    durationMs = res.durationMs,
                    timestampMs = System.currentTimeMillis(),
                    blockedByGate = res.blockedByGate
                )
            )
        }
    }

    // --- Local Git Operations ---

    fun toggleStageFile(path: String, currentlyStaged: Boolean) {
        val projectId = _uiState.value.activeProject?.id ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val git = LocalGitEngine(workspaceManager.resolveProjectDir(projectId))
            if (currentlyStaged) git.unstageFile(path) else git.stageFile(path)
            withContext(Dispatchers.Main) { refreshActiveProjectState(projectId, false) }
        }
    }

    fun stageAllFiles() {
        val projectId = _uiState.value.activeProject?.id ?: return
        viewModelScope.launch(Dispatchers.IO) {
            LocalGitEngine(workspaceManager.resolveProjectDir(projectId)).stageAll()
            withContext(Dispatchers.Main) { refreshActiveProjectState(projectId, false) }
        }
    }

    fun commitLocalChanges(message: String) {
        val projectId = _uiState.value.activeProject?.id ?: return
        val clean = message.trim()
        if (clean.isEmpty()) return
        val s = _uiState.value.settings
        viewModelScope.launch(Dispatchers.IO) {
            val git = LocalGitEngine(workspaceManager.resolveProjectDir(projectId))
            git.stageAll()
            val commit = git.commit(clean, s.gitAuthorName, s.gitAuthorEmail)
            gateStateMachine.markBuildCompleteReadyForPush()
            withContext(Dispatchers.Main) {
                _uiState.update {
                    it.copy(
                        pushGateVisible = true,
                        executionPhase = gateStateMachine.snapshot().phase,
                        snackbarMessage = "Committed ${commit.shortHash} as ${commit.authorName}"
                    )
                }
                refreshActiveProjectState(projectId, false)
            }
        }
    }

    fun createOrSwitchBranch(branchName: String) {
        val projectId = _uiState.value.activeProject?.id ?: return
        if (branchName.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            LocalGitEngine(workspaceManager.resolveProjectDir(projectId)).createAndCheckoutBranch(branchName)
            withContext(Dispatchers.Main) {
                _uiState.update { it.copy(snackbarMessage = "Switched to branch $branchName") }
                refreshActiveProjectState(projectId, false)
            }
        }
    }

    fun updateRemoteConfig(owner: String, repo: String) {
        val projectId = _uiState.value.activeProject?.id ?: return
        viewModelScope.launch(Dispatchers.IO) {
            LocalGitEngine(workspaceManager.resolveProjectDir(projectId)).setRemote(owner, repo)
            withContext(Dispatchers.Main) {
                _uiState.update { it.copy(snackbarMessage = "Remote updated: $owner/$repo") }
                refreshActiveProjectState(projectId, false)
            }
        }
    }

    // --- Push Permission Gate + First-Time GitHub OAuth + GitHub Actions Monitor ---

    fun armPushGateBanner() {
        gateStateMachine.markBuildCompleteReadyForPush()
        _uiState.update {
            it.copy(
                pushGateVisible = true,
                executionPhase = gateStateMachine.snapshot().phase
            )
        }
    }

    /**
     * Mandatory single-tap Push Permission Gate entry point.
     * No git push EVER executes without this explicit user tap.
     */
    fun onExplicitPushToGitHubTap() {
        val token = tokenStore.getGitHubToken()
        val username = tokenStore.getGitHubUsername()
        if (token.isNullOrBlank() || username.isNullOrBlank()) {
            _uiState.update {
                it.copy(
                    githubAuthModal = it.githubAuthModal.copy(
                        isOpen = true,
                        pendingPushAfterLogin = true,
                        errorMessage = null,
                        statusMessage = "One-time GitHub login required before your first push."
                    )
                )
            }
            return
        }

        // Ensure push gate is explicitly approved and consumed atomically
        if (!gateStateMachine.snapshot().pushGateVisible) {
            gateStateMachine.markBuildCompleteReadyForPush()
        }
        val approved = gateStateMachine.approvePushWithExplicitTap()
        if (approved !is GateResult.Allowed) return
        val consumed = gateStateMachine.consumePushAuthorization()
        if (consumed !is GateResult.Allowed) return

        executeAuthorizedPush(token, username)
    }

    private fun executeAuthorizedPush(token: String, username: String) {
        val project = _uiState.value.activeProject ?: return
        val settings = _uiState.value.settings
        _uiState.update { it.copy(isPushingToGitHub = true, lastPushMessage = "Pushing to GitHub...") }

        viewModelScope.launch(Dispatchers.IO) {
            val dir = workspaceManager.resolveProjectDir(project.id)
            // Ensure Android projects always carry fail-closed .github/workflows/build.yml
            if (project.type == ProjectScaffoldType.ANDROID_COMPOSE) {
                val workflowFile = File(dir, ".github/workflows/build.yml")
                if (!workflowFile.exists()) {
                    workspaceManager.writeFile(
                        dir,
                        ".github/workflows/build.yml",
                        ProjectScaffolder.generateAndroidActionsWorkflow(project.name)
                    )
                }
            }

            val gitEngine = LocalGitEngine(dir)
            val status = gitEngine.getStatusSummary()
            val owner = status.remoteOwner.ifBlank { username }
            val repo = status.remoteRepo.ifBlank { project.id }
            val commitMsg = if (status.changes.isNotEmpty()) {
                "Update ${project.name} workspace"
            } else {
                status.commits.firstOrNull()?.message ?: "Update ${project.name} (v${WorkspaceManager.STUGEM_VERSION})"
            }

            val files = workspaceManager.listAllProjectFiles(dir)
            val pushResult = githubClient.pushWorkspace(
                token = token,
                owner = owner,
                repoName = repo,
                branch = status.branch,
                files = files,
                commitMessage = commitMsg,
                authorName = settings.gitAuthorName,
                authorEmail = settings.gitAuthorEmail
            )

            pushResult.onSuccess { outcome ->
                val localCommit = gitEngine.commit(commitMsg, settings.gitAuthorName, settings.gitAuthorEmail)
                gitEngine.markPushed(localCommit.hash, outcome.owner, outcome.repo)
                bridgeServer.recordPushCompleted()
                withContext(Dispatchers.Main) {
                    val createdNote = if (outcome.createdNewRepo) " (created repo)" else ""
                    _uiState.update { state ->
                        state.copy(
                            isPushingToGitHub = false,
                            pushGateVisible = false,
                            executionPhase = gateStateMachine.snapshot().phase,
                            quotaTelemetry = bridgeServer.getQuotaTelemetry(),
                            lastPushMessage = "Pushed ${outcome.commitSha.take(7)} to ${outcome.owner}/${outcome.repo}$createdNote",
                            snackbarMessage = "Pushed to ${outcome.owner}/${outcome.repo} — monitoring GitHub Actions"
                        )
                    }
                    refreshActiveProjectState(project.id, false)
                    startPollingGitHubActions(outcome.owner, outcome.repo)
                }
            }.onFailure { err ->
                withContext(Dispatchers.Main) {
                    if (err is TokenExpiredException) {
                        tokenStore.clearGitHubCredentials()
                        _uiState.update { state ->
                            state.copy(
                                isPushingToGitHub = false,
                                githubUsername = null,
                                githubAuthModal = state.githubAuthModal.copy(
                                    isOpen = true,
                                    pendingPushAfterLogin = true,
                                    errorMessage = "GitHub token expired or revoked. Sign in again to push."
                                )
                            )
                        }
                    } else {
                        _uiState.update { state ->
                            state.copy(
                                isPushingToGitHub = false,
                                pushGateVisible = true,
                                lastPushMessage = "Push failed: ${err.message}",
                                snackbarMessage = "GitHub push failed: ${err.message}"
                            )
                        }
                    }
                }
            }
        }
    }

    fun startPollingGitHubActions(ownerOverride: String? = null, repoOverride: String? = null) {
        val token = tokenStore.getGitHubToken() ?: return
        val status = _uiState.value.gitStatus
        val owner = (ownerOverride ?: status?.remoteOwner ?: _uiState.value.githubUsername).orEmpty()
        val repo = (repoOverride ?: status?.remoteRepo ?: _uiState.value.activeProject?.id).orEmpty()
        if (owner.isBlank() || repo.isBlank()) return

        actionsPollJob?.cancel()
        actionsPollJob = viewModelScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) { _uiState.update { it.copy(isPollingActions = true) } }
            repeat(12) {
                if (!isActive) return@repeat
                val res = githubClient.fetchWorkflowRuns(token, owner, repo)
                res.onSuccess { runs ->
                    withContext(Dispatchers.Main) {
                        _uiState.update { it.copy(workflowRuns = runs) }
                    }
                    val latest = runs.firstOrNull()
                    if (latest != null && latest.status == "completed") {
                        withContext(Dispatchers.Main) { _uiState.update { it.copy(isPollingActions = false) } }
                        return@launch
                    }
                }.onFailure { err ->
                    if (err is TokenExpiredException) {
                        tokenStore.clearGitHubCredentials()
                        withContext(Dispatchers.Main) {
                            _uiState.update {
                                it.copy(
                                    githubUsername = null,
                                    isPollingActions = false,
                                    snackbarMessage = "GitHub token revoked; please reconnect."
                                )
                            }
                        }
                        return@launch
                    }
                }
                delay(10_000L)
            }
            withContext(Dispatchers.Main) { _uiState.update { it.copy(isPollingActions = false) } }
        }
    }

    // --- GitHub OAuth Device Flow + Personal Access Token Login ---

    fun openGitHubLoginModal(pendingPush: Boolean = false) {
        _uiState.update {
            it.copy(
                githubAuthModal = it.githubAuthModal.copy(
                    isOpen = true,
                    pendingPushAfterLogin = pendingPush,
                    errorMessage = null
                )
            )
        }
    }

    fun closeGitHubLoginModal() {
        devicePollJob?.cancel()
        _uiState.update {
            it.copy(
                githubAuthModal = it.githubAuthModal.copy(
                    isOpen = false,
                    isPolling = false,
                    deviceCode = null,
                    errorMessage = null
                )
            )
        }
    }

    fun startGitHubDeviceFlow(clientId: String, context: Context) {
        val cleanId = clientId.trim()
        if (cleanId.isEmpty()) {
            _uiState.update {
                it.copy(
                    githubAuthModal = it.githubAuthModal.copy(
                        errorMessage = "Enter your GitHub OAuth App Client ID, or paste a personal access token below."
                    )
                )
            }
            return
        }
        tokenStore.saveOAuthClientId(cleanId)
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    githubAuthModal = it.githubAuthModal.copy(
                        oauthClientId = cleanId,
                        isPolling = true,
                        errorMessage = null,
                        statusMessage = "Requesting device code from GitHub..."
                    )
                )
            }
            val codeRes = githubClient.requestDeviceCode(cleanId)
            codeRes.onFailure { err ->
                _uiState.update {
                    it.copy(
                        githubAuthModal = it.githubAuthModal.copy(
                            isPolling = false,
                            errorMessage = err.message ?: "Could not start Device Flow"
                        )
                    )
                }
            }.onSuccess { deviceCode ->
                copyToClipboard("GitHub Device Code", deviceCode.userCode)
                _uiState.update {
                    it.copy(
                        githubAuthModal = it.githubAuthModal.copy(
                            deviceCode = deviceCode,
                            statusMessage = "Code ${deviceCode.userCode} copied! Authorize in browser."
                        )
                    )
                }
                CustomTabsLauncher.openExternalUrl(context, deviceCode.verificationUri)
                pollForDeviceAccessToken(cleanId, deviceCode.deviceCode, deviceCode.intervalSeconds)
            }
        }
    }

    private fun pollForDeviceAccessToken(clientId: String, deviceCode: String, initialIntervalSec: Int) {
        devicePollJob?.cancel()
        devicePollJob = viewModelScope.launch {
            var intervalSec = initialIntervalSec.coerceAtLeast(5)
            repeat(60) {
                delay(intervalSec * 1000L)
                when (val poll = githubClient.pollDeviceToken(clientId, deviceCode)) {
                    is DevicePollResult.Pending -> Unit
                    is DevicePollResult.SlowDown -> intervalSec = poll.newIntervalSeconds.coerceAtLeast(intervalSec + 2)
                    is DevicePollResult.Error -> {
                        _uiState.update {
                            it.copy(
                                githubAuthModal = it.githubAuthModal.copy(
                                    isPolling = false,
                                    errorMessage = poll.message
                                )
                            )
                        }
                        return@launch
                    }
                    is DevicePollResult.Success -> {
                        verifyAndStoreGitHubToken(poll.accessToken)
                        return@launch
                    }
                }
            }
        }
    }

    fun connectWithPersonalAccessToken(token: String) {
        val clean = token.trim()
        if (clean.isEmpty()) {
            _uiState.update {
                it.copy(githubAuthModal = it.githubAuthModal.copy(errorMessage = "Token cannot be empty"))
            }
            return
        }
        viewModelScope.launch { verifyAndStoreGitHubToken(clean) }
    }

    private suspend fun verifyAndStoreGitHubToken(token: String) {
        _uiState.update {
            it.copy(githubAuthModal = it.githubAuthModal.copy(statusMessage = "Verifying token with GitHub..."))
        }
        val userRes = githubClient.verifyUser(token)
        userRes.onFailure { err ->
            _uiState.update {
                it.copy(
                    githubAuthModal = it.githubAuthModal.copy(
                        isPolling = false,
                        errorMessage = err.message ?: "Token verification failed"
                    )
                )
            }
        }.onSuccess { user ->
            tokenStore.saveGitHubToken(token, user.login)
            val shouldPushNow = _uiState.value.githubAuthModal.pendingPushAfterLogin
            _uiState.update {
                it.copy(
                    githubUsername = user.login,
                    githubAuthModal = it.githubAuthModal.copy(
                        isOpen = false,
                        isPolling = false,
                        deviceCode = null,
                        pendingPushAfterLogin = false,
                        errorMessage = null
                    ),
                    snackbarMessage = "Connected GitHub account @${user.login}"
                )
            }
            if (shouldPushNow) {
                onExplicitPushToGitHubTap()
            }
        }
    }

    fun signOutGitHub() {
        tokenStore.clearGitHubCredentials()
        actionsPollJob?.cancel()
        _uiState.update {
            it.copy(
                githubUsername = null,
                workflowRuns = emptyList(),
                isPollingActions = false,
                snackbarMessage = "Signed out of GitHub"
            )
        }
    }

    // --- MCP Server, Token, Port, Start-Gate Schedules & Settings ---

    fun refreshBridgeMetrics() {
        _uiState.update {
            it.copy(
                bridgeHealth = bridgeServer.getHealth(),
                bridgeBearerToken = bridgeServer.currentBearerToken(),
                quotaTelemetry = bridgeServer.getQuotaTelemetry(),
                connectedAgents = bridgeServer.listConnectedAgents(),
                schedules = gateStateMachine.listSchedules()
            )
        }
    }

    fun rotateBridgeBearerToken() {
        val next = bridgeServer.rotateBearerToken()
        _uiState.update {
            it.copy(
                bridgeBearerToken = next,
                snackbarMessage = "Local MCP bearer token rotated"
            )
        }
    }

    fun copyBridgeBearerToken() {
        copyToClipboard("StuGem MCP Bearer Token", _uiState.value.bridgeBearerToken)
        _uiState.update { it.copy(snackbarMessage = "Bearer token copied to clipboard") }
    }

    fun restartBridgeOnPort(newPort: Int) {
        val safePort = newPort.coerceIn(1024, 65535)
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepo.setBridgePort(safePort)
            bridgeServer.stop()
            val bound = bridgeServer.start(safePort)
            val client = BridgeHttpClient(
                host = "127.0.0.1",
                port = bound,
                bearerTokenProvider = { bridgeServer.currentBearerToken() }
            )
            bridgeClient = client
            connectBridgeWebSocket(client)
            withContext(Dispatchers.Main) {
                _uiState.update {
                    it.copy(
                        bridgeHealth = bridgeServer.getHealth(),
                        snackbarMessage = "Local bridge restarted on 127.0.0.1:$bound"
                    )
                }
            }
        }
    }

    fun addStartGateSchedule(label: String, instruction: String, intervalMinutes: Int) {
        if (label.isBlank() || instruction.isBlank()) return
        val sched = StartGateSchedule(
            id = nextId("sched"),
            label = label.trim(),
            instruction = instruction.trim(),
            cronLabel = "Every ${intervalMinutes.coerceAtLeast(5)}m",
            intervalMinutes = intervalMinutes.coerceAtLeast(5),
            enabled = true
        )
        gateStateMachine.registerSchedule(sched)
        _uiState.update {
            it.copy(
                schedules = gateStateMachine.listSchedules(),
                snackbarMessage = "Added Start-Gate schedule '${sched.label}'"
            )
        }
    }

    fun toggleScheduleEnabled(scheduleId: String) {
        val current = gateStateMachine.listSchedules().firstOrNull { it.id == scheduleId } ?: return
        gateStateMachine.registerSchedule(current.copy(enabled = !current.enabled))
        _uiState.update { it.copy(schedules = gateStateMachine.listSchedules()) }
    }

    fun deleteSchedule(scheduleId: String) {
        gateStateMachine.removeSchedule(scheduleId)
        _uiState.update { it.copy(schedules = gateStateMachine.listSchedules()) }
    }

    fun triggerScheduleNow(scheduleId: String) {
        val res = gateStateMachine.triggerScheduledStart(scheduleId)
        val sched = gateStateMachine.listSchedules().firstOrNull { it.id == scheduleId }
        if (res is GateResult.Allowed && sched != null) {
            _uiState.update {
                it.copy(
                    schedules = gateStateMachine.listSchedules(),
                    activeTab = IdeTab.CHAT
                )
            }
            submitOrQueueInstruction(sched.instruction)
        } else if (res is GateResult.Blocked) {
            _uiState.update { it.copy(snackbarMessage = res.reason) }
        }
    }

    fun setCommandPermissionPreset(preset: CommandPermissionPreset) {
        gateStateMachine.setCommandPreset(preset)
        viewModelScope.launch { settingsRepo.setCommandPreset(preset) }
    }

    fun updateGitIdentity(name: String, email: String) {
        viewModelScope.launch {
            settingsRepo.setGitIdentity(name, email)
            _uiState.update { it.copy(snackbarMessage = "Git author identity saved") }
        }
    }

    fun resetActiveWorkspace() {
        val project = _uiState.value.activeProject ?: return
        viewModelScope.launch(Dispatchers.IO) {
            workspaceManager.deleteProject(project.id)
            val s = _uiState.value.settings
            val recreated = workspaceManager.createProject(
                name = project.name,
                type = project.type,
                authorName = s.gitAuthorName,
                authorEmail = s.gitAuthorEmail
            )
            val all = workspaceManager.listProjects()
            withContext(Dispatchers.Main) {
                _uiState.update {
                    it.copy(
                        projects = all,
                        activeProject = recreated,
                        snackbarMessage = "Workspace '${recreated.name}' reset cleanly"
                    )
                }
                refreshActiveProjectState(recreated.id, autoOpenFirstFile = true)
            }
        }
    }

    private fun copyToClipboard(label: String, text: String) {
        val clipboard = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return appContext.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
        }
    }

    private fun nextId(prefix: String): String =
        "${prefix}_${UUID.randomUUID().toString().take(8)}"

    override fun onCleared() {
        super.onCleared()
        devicePollJob?.cancel()
        actionsPollJob?.cancel()
        eventWebSocket?.close(1000, "ViewModel cleared")
        bridgeServer.stop()
    }
}
