package com.stugem.workspace

import java.util.UUID

sealed class GateResult {
    data class Allowed(val message: String) : GateResult()
    data class RequiresApproval(val request: PendingCommandRequest) : GateResult()
    data class Blocked(val reason: String) : GateResult()
}

data class WorkflowGateSnapshot(
    val phase: ExecutionPhase = ExecutionPhase.IDLE,
    val activeInstruction: String? = null,
    val startedByScheduleId: String? = null,
    val commandPreset: CommandPermissionPreset = CommandPermissionPreset.ASK_BEFORE_EVERY_COMMAND,
    val pendingCommand: PendingCommandRequest? = null,
    val pushGateVisible: Boolean = false,
    val pushExplicitlyApproved: Boolean = false,
    val approvedCommandIds: Set<String> = emptySet()
)

/**
 * Enforces the three mandatory Phase 1 permission gates:
 * 1. START-GATE: No build or multi-step execution starts without explicit user trigger or an enabled schedule.
 * 2. COMMAND PERMISSION GATE: Enforces "Ask before every command" (default) or "Auto-run safe commands".
 * 3. PUSH PERMISSION GATE: No git push may execute without explicit single-tap user approval.
 */
class WorkflowGateStateMachine {
    private var state = WorkflowGateSnapshot()
    private val schedules = mutableMapOf<String, StartGateSchedule>()

    companion object {
        private val SAFE_COMMAND_PREFIXES = listOf(
            "ls",
            "pwd",
            "cat ",
            "head ",
            "tail ",
            "wc ",
            "find ",
            "grep ",
            "git status",
            "git diff",
            "git log",
            "git branch",
            "echo ",
            "date",
            "uname"
        )

        private val UNSAFE_SHELL_METACHARACTERS = listOf(";", "&&", "||", "|", "`", "$(", ">", "<")

        fun isSafeReadOnlyCommand(command: String): Boolean {
            val trimmed = command.trim()
            if (trimmed.isEmpty()) return false
            if (UNSAFE_SHELL_METACHARACTERS.any { trimmed.contains(it) }) return false
            return SAFE_COMMAND_PREFIXES.any { prefix ->
                trimmed == prefix.trim() || trimmed.startsWith(prefix)
            }
        }
    }

    @Synchronized
    fun snapshot(): WorkflowGateSnapshot = state

    @Synchronized
    fun setCommandPreset(preset: CommandPermissionPreset) {
        state = state.copy(commandPreset = preset)
    }

    @Synchronized
    fun registerSchedule(schedule: StartGateSchedule) {
        schedules[schedule.id] = schedule
    }

    @Synchronized
    fun removeSchedule(scheduleId: String) {
        schedules.remove(scheduleId)
    }

    @Synchronized
    fun listSchedules(): List<StartGateSchedule> = schedules.values.toList()

    @Synchronized
    fun triggerManualStart(instruction: String): GateResult {
        val clean = instruction.trim()
        if (clean.isEmpty()) {
            return GateResult.Blocked("START-GATE: Instruction cannot be empty.")
        }
        state = state.copy(
            phase = ExecutionPhase.RUNNING,
            activeInstruction = clean,
            startedByScheduleId = null,
            pendingCommand = null,
            pushGateVisible = false,
            pushExplicitlyApproved = false
        )
        return GateResult.Allowed("Execution started by explicit user instruction.")
    }

    @Synchronized
    fun triggerScheduledStart(scheduleId: String, nowEpochMs: Long = System.currentTimeMillis()): GateResult {
        val schedule = schedules[scheduleId]
            ?: return GateResult.Blocked("START-GATE: Schedule '$scheduleId' not found.")
        if (!schedule.enabled) {
            return GateResult.Blocked("START-GATE: Schedule '${schedule.label}' is disabled.")
        }
        schedules[scheduleId] = schedule.copy(lastTriggeredEpochMs = nowEpochMs)
        state = state.copy(
            phase = ExecutionPhase.RUNNING,
            activeInstruction = schedule.instruction,
            startedByScheduleId = scheduleId,
            pendingCommand = null,
            pushGateVisible = false,
            pushExplicitlyApproved = false
        )
        return GateResult.Allowed("Execution started by schedule '${schedule.label}'.")
    }

    @Synchronized
    fun assertCanExecuteAutonomousStep(): GateResult {
        return when (state.phase) {
            ExecutionPhase.IDLE -> GateResult.Blocked(
                "START-GATE blocked execution: No user instruction or active schedule has started a run."
            )
            ExecutionPhase.AWAITING_COMMAND_APPROVAL -> GateResult.Blocked(
                "Execution paused pending approval for command: ${state.pendingCommand?.command}"
            )
            ExecutionPhase.RUNNING, ExecutionPhase.BUILD_COMPLETE_AWAITING_PUSH ->
                GateResult.Allowed("Run is authorized.")
        }
    }

    @Synchronized
    fun evaluateCommand(
        command: String,
        workingDirectory: String,
        reason: String
    ): GateResult {
        val trimmed = command.trim()
        if (trimmed.isEmpty()) {
            return GateResult.Blocked("Empty command rejected.")
        }
        val safe = isSafeReadOnlyCommand(trimmed)
        if (state.commandPreset == CommandPermissionPreset.AUTO_RUN_SAFE_COMMANDS && safe) {
            return GateResult.Allowed("Auto-approved safe read-only command.")
        }
        val request = PendingCommandRequest(
            id = "cmd_${UUID.randomUUID().toString().take(8)}",
            command = trimmed,
            workingDirectory = workingDirectory,
            reason = reason,
            isClassifiedSafe = safe
        )
        state = state.copy(
            phase = ExecutionPhase.AWAITING_COMMAND_APPROVAL,
            pendingCommand = request
        )
        return GateResult.RequiresApproval(request)
    }

    @Synchronized
    fun approveCommand(requestId: String): GateResult {
        val pending = state.pendingCommand
            ?: return GateResult.Blocked("No command is awaiting approval.")
        if (pending.id != requestId) {
            return GateResult.Blocked("Command approval ID mismatch.")
        }
        state = state.copy(
            phase = if (state.activeInstruction != null) ExecutionPhase.RUNNING else ExecutionPhase.IDLE,
            pendingCommand = null,
            approvedCommandIds = state.approvedCommandIds + requestId
        )
        return GateResult.Allowed("Command approved: ${pending.command}")
    }

    @Synchronized
    fun denyCommand(requestId: String): GateResult {
        val pending = state.pendingCommand
            ?: return GateResult.Blocked("No command is awaiting approval.")
        if (pending.id != requestId) {
            return GateResult.Blocked("Command denial ID mismatch.")
        }
        state = state.copy(
            phase = if (state.activeInstruction != null) ExecutionPhase.RUNNING else ExecutionPhase.IDLE,
            pendingCommand = null
        )
        return GateResult.Blocked("User denied command: ${pending.command}")
    }

    @Synchronized
    fun markBuildCompleteReadyForPush() {
        state = state.copy(
            phase = ExecutionPhase.BUILD_COMPLETE_AWAITING_PUSH,
            pushGateVisible = true,
            pushExplicitlyApproved = false
        )
    }

    @Synchronized
    fun approvePushWithExplicitTap(): GateResult {
        if (!state.pushGateVisible) {
            return GateResult.Blocked("PUSH PERMISSION GATE: Push banner must be active before approving.")
        }
        state = state.copy(pushExplicitlyApproved = true)
        return GateResult.Allowed("Push explicitly approved by user tap.")
    }

    /**
     * Atomically verifies and consumes the one-time push approval token.
     * Guarantees no background or automated git push can ever run without explicit user tap.
     */
    @Synchronized
    fun consumePushAuthorization(): GateResult {
        if (!state.pushExplicitlyApproved) {
            return GateResult.Blocked(
                "PUSH PERMISSION GATE blocked git push: Explicit single-tap user approval is required."
            )
        }
        state = state.copy(
            pushExplicitlyApproved = false,
            pushGateVisible = false,
            phase = ExecutionPhase.IDLE
        )
        return GateResult.Allowed("Push authorization verified and consumed.")
    }

    @Synchronized
    fun resetToIdle() {
        state = state.copy(
            phase = ExecutionPhase.IDLE,
            activeInstruction = null,
            startedByScheduleId = null,
            pendingCommand = null,
            pushGateVisible = false,
            pushExplicitlyApproved = false
        )
    }
}
