package com.stugem.bridge.client

data class BridgeHealthResponse(
    val status: String,
    val version: String,
    val versionCode: Int,
    val host: String,
    val port: Int,
    val cliSupervisorEnabled: Boolean,
    val uptimeSeconds: Long,
    val connectedAgentsCount: Int
)

data class QuotaTelemetry(
    val promptsComposedCount: Int = 0,
    val importsAppliedCount: Int = 0,
    val commandsExecutedCount: Int = 0,
    val pushesCompletedCount: Int = 0,
    val antigravityQuotaUsed: Int = 0,
    val aiStudioNote: String = "Code writing runs in AI Studio (daily quota). StuGem uses zero Antigravity quota.",
    val sessionStartedEpochMs: Long = System.currentTimeMillis()
)

data class ConnectedAgentInfo(
    val agentId: String,
    val name: String,
    val clientVersion: String,
    val connectedAtEpochMs: Long,
    val lastSeenEpochMs: Long,
    val requestsHandled: Int
)

data class ShellExecutionResult(
    val command: String,
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val durationMs: Long,
    val blockedByGate: Boolean = false,
    val pendingRequestId: String? = null
)

data class BridgeStreamEvent(
    val type: String,
    val timestampMs: Long,
    val summary: String,
    val details: Map<String, String> = emptyMap()
)
