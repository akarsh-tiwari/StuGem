package com.stugem.workspace

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkflowGateStateMachineTest {

    @Test
    fun `start gate blocks autonomous execution until explicit user trigger or enabled schedule`() {
        val gate = WorkflowGateStateMachine()

        // Must be blocked initially (IDLE)
        val initialCheck = gate.assertCanExecuteAutonomousStep()
        assertTrue(initialCheck is GateResult.Blocked)

        // Disabled schedule must NOT start execution
        gate.registerSchedule(
            StartGateSchedule(
                id = "sched_disabled",
                label = "Nightly",
                instruction = "build slumber",
                cronLabel = "Every 60m",
                intervalMinutes = 60,
                enabled = false
            )
        )
        assertTrue(gate.triggerScheduledStart("sched_disabled") is GateResult.Blocked)
        assertTrue(gate.assertCanExecuteAutonomousStep() is GateResult.Blocked)

        // Explicit manual user instruction unlocks execution
        assertTrue(gate.triggerManualStart("build calculator app") is GateResult.Allowed)
        assertTrue(gate.assertCanExecuteAutonomousStep() is GateResult.Allowed)
        assertEquals(ExecutionPhase.RUNNING, gate.snapshot().phase)

        // Enabled schedule also unlocks execution after reset
        gate.resetToIdle()
        assertTrue(gate.assertCanExecuteAutonomousStep() is GateResult.Blocked)
        gate.registerSchedule(
            StartGateSchedule(
                id = "sched_enabled",
                label = "Morning",
                instruction = "build slumber today",
                cronLabel = "Every 60m",
                intervalMinutes = 60,
                enabled = true
            )
        )
        assertTrue(gate.triggerScheduledStart("sched_enabled") is GateResult.Allowed)
        assertTrue(gate.assertCanExecuteAutonomousStep() is GateResult.Allowed)
    }

    @Test
    fun `command permission gate honors preset and requires approval for mutating commands`() {
        val gate = WorkflowGateStateMachine()
        // Default preset: ASK_BEFORE_EVERY_COMMAND
        val askSafe = gate.evaluateCommand("ls", "/tmp", "test")
        assertTrue(askSafe is GateResult.RequiresApproval)

        val requestId = (askSafe as GateResult.RequiresApproval).request.id
        assertTrue(gate.approveCommand(requestId) is GateResult.Allowed)

        // Switch to AUTO_RUN_SAFE_COMMANDS
        gate.setCommandPreset(CommandPermissionPreset.AUTO_RUN_SAFE_COMMANDS)
        assertTrue(gate.evaluateCommand("git status", "/tmp", "test") is GateResult.Allowed)

        // Shell chaining / mutating commands must STILL require approval
        assertTrue(gate.evaluateCommand("rm -rf build", "/tmp", "test") is GateResult.RequiresApproval)
        assertTrue(gate.evaluateCommand("ls && rm -rf .", "/tmp", "test") is GateResult.RequiresApproval)
    }

    @Test
    fun `push permission gate blocks any unapproved push and enforces single-use explicit tap`() {
        val gate = WorkflowGateStateMachine()

        // Cannot push while idle or even after build complete without explicit user tap
        assertTrue(gate.consumePushAuthorization() is GateResult.Blocked)

        gate.markBuildCompleteReadyForPush()
        assertTrue(gate.snapshot().pushGateVisible)
        assertTrue(gate.consumePushAuthorization() is GateResult.Blocked)

        // Explicit user tap grants one single push authorization
        assertTrue(gate.approvePushWithExplicitTap() is GateResult.Allowed)
        assertTrue(gate.consumePushAuthorization() is GateResult.Allowed)

        // Authorization is consumed; a second push without another tap MUST be blocked
        assertTrue(gate.consumePushAuthorization() is GateResult.Blocked)
    }
}
