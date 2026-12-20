package com.stugem.workspace

enum class ProjectScaffoldType {
    ANDROID_COMPOSE,
    WEB_APP
}

data class WorkspaceProject(
    val id: String,
    val name: String,
    val type: ProjectScaffoldType,
    val rootPath: String,
    val branch: String = "main",
    val remoteOwner: String = "",
    val remoteRepo: String = "",
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

data class WorkspaceFileEntry(
    val relativePath: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val depth: Int,
    val lastModifiedMs: Long
)

enum class DiffChangeType {
    CREATED,
    MODIFIED,
    DELETED
}

enum class DiffLineType {
    CONTEXT,
    ADDED,
    REMOVED
}

data class DiffLine(
    val type: DiffLineType,
    val oldLineNumber: Int?,
    val newLineNumber: Int?,
    val text: String
)

data class FileDiff(
    val path: String,
    val changeType: DiffChangeType,
    val addedLines: Int,
    val removedLines: Int,
    val lines: List<DiffLine>
)

data class CheckpointSnapshot(
    val id: String,
    val label: String,
    val createdAtEpochMs: Long,
    val fileCount: Int,
    val summary: String
)

data class GitFileChange(
    val path: String,
    val changeType: DiffChangeType,
    val staged: Boolean,
    val addedLines: Int,
    val removedLines: Int
)

data class LocalCommit(
    val hash: String,
    val shortHash: String,
    val message: String,
    val authorName: String,
    val authorEmail: String,
    val branch: String,
    val timestampEpochMs: Long,
    val fileCount: Int
)

data class GitStatusSummary(
    val branch: String,
    val branches: List<String>,
    val remoteUrl: String,
    val remoteOwner: String,
    val remoteRepo: String,
    val changes: List<GitFileChange>,
    val commits: List<LocalCommit>,
    val aheadCount: Int
)

enum class CommandPermissionPreset {
    ASK_BEFORE_EVERY_COMMAND,
    AUTO_RUN_SAFE_COMMANDS
}

enum class ExecutionPhase {
    IDLE,
    RUNNING,
    AWAITING_COMMAND_APPROVAL,
    BUILD_COMPLETE_AWAITING_PUSH
}

data class PendingCommandRequest(
    val id: String,
    val command: String,
    val workingDirectory: String,
    val reason: String,
    val isClassifiedSafe: Boolean
)

data class StartGateSchedule(
    val id: String,
    val label: String,
    val instruction: String,
    val cronLabel: String,
    val intervalMinutes: Int,
    val enabled: Boolean,
    val lastTriggeredEpochMs: Long? = null
)

data class ImportedFileResult(
    val diffs: List<FileDiff>,
    val checkpoint: CheckpointSnapshot
)
