package com.stugem.bridge.server

import com.stugem.bridge.client.BridgeHealthResponse
import com.stugem.bridge.client.BridgeParsers
import com.stugem.bridge.client.BridgeStreamEvent
import com.stugem.bridge.client.ConnectedAgentInfo
import com.stugem.bridge.client.QuotaTelemetry
import com.stugem.bridge.client.ShellExecutionResult
import com.stugem.workspace.GateResult
import com.stugem.workspace.StartGateSchedule
import com.stugem.workspace.WorkflowGateStateMachine
import com.stugem.workspace.WorkspaceManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Lightweight localhost-only HTTP + RFC 6455 WebSocket + MCP daemon.
 * Strictly binds to 127.0.0.1 and supervises ZERO coding CLI engines.
 */
class LocalBridgeServer(
    val workspaceManager: WorkspaceManager,
    val gateStateMachine: WorkflowGateStateMachine = WorkflowGateStateMachine(),
    private val activeProjectIdProvider: () -> String = { "stugem-starter" }
) {
    private val secureRandom = SecureRandom()
    private val bearerTokenRef = AtomicReference(generateToken())
    private val startedAtEpochMs = System.currentTimeMillis()
    private val shellRunner = LocalShellRunner(workspaceManager)

    private val connectedAgents = ConcurrentHashMap<String, ConnectedAgentInfo>()
    private val wsClients = CopyOnWriteArrayList<OutputStream>()

    private val promptsComposed = AtomicInteger(0)
    private val importsApplied = AtomicInteger(0)
    private val commandsExecuted = AtomicInteger(0)
    private val pushesCompleted = AtomicInteger(0)

    private var serverSocket: ServerSocket? = null
    private var scope: CoroutineScope? = null
    private var acceptJob: Job? = null
    private var schedulerJob: Job? = null

    @Volatile
    var boundPort: Int = 0
        private set

    @Volatile
    var isRunning: Boolean = false
        private set

    private val mcpHandler = McpProtocolHandler(
        workspaceManager = workspaceManager,
        shellRunner = shellRunner,
        gateStateMachine = gateStateMachine,
        activeProjectIdProvider = activeProjectIdProvider,
        onAgentActivity = ::recordAgentActivity,
        onBroadcastEvent = ::broadcastEvent
    )

    fun currentBearerToken(): String = bearerTokenRef.get()

    fun rotateBearerToken(): String {
        val next = generateToken()
        bearerTokenRef.set(next)
        broadcastEvent(
            BridgeStreamEvent(
                type = "security.token_rotated",
                timestampMs = System.currentTimeMillis(),
                summary = "Local MCP/HTTP bearer token rotated"
            )
        )
        return next
    }

    fun recordPromptComposed() {
        promptsComposed.incrementAndGet()
    }

    fun recordImportApplied() {
        importsApplied.incrementAndGet()
    }

    fun recordPushCompleted() {
        pushesCompleted.incrementAndGet()
    }

    fun getQuotaTelemetry(): QuotaTelemetry = QuotaTelemetry(
        promptsComposedCount = promptsComposed.get(),
        importsAppliedCount = importsApplied.get(),
        commandsExecutedCount = commandsExecuted.get(),
        pushesCompletedCount = pushesCompleted.get(),
        antigravityQuotaUsed = 0,
        aiStudioNote = "Code writing runs in AI Studio (daily quota). StuGem uses zero Antigravity quota.",
        sessionStartedEpochMs = startedAtEpochMs
    )

    fun listConnectedAgents(): List<ConnectedAgentInfo> =
        connectedAgents.values.sortedByDescending { it.lastSeenEpochMs }

    fun getHealth(): BridgeHealthResponse = BridgeHealthResponse(
        status = if (isRunning) "ok" else "stopped",
        version = WorkspaceManager.STUGEM_VERSION,
        versionCode = WorkspaceManager.STUGEM_VERSION_CODE,
        host = "127.0.0.1",
        port = boundPort,
        cliSupervisorEnabled = false,
        uptimeSeconds = ((System.currentTimeMillis() - startedAtEpochMs) / 1000L).coerceAtLeast(0L),
        connectedAgentsCount = connectedAgents.size
    )

    /**
     * Starts the bridge strictly on loopback 127.0.0.1.
     * Pass port = 0 to pick an ephemeral port (ideal for automated unit tests).
     */
    @Synchronized
    fun start(requestedPort: Int = 8765): Int {
        if (isRunning) return boundPort
        val loopback = InetAddress.getByName("127.0.0.1")
        val socket = try {
            ServerSocket(requestedPort, 50, loopback)
        } catch (_: Exception) {
            ServerSocket(0, 50, loopback)
        }
        serverSocket = socket
        boundPort = socket.localPort
        isRunning = true

        val serverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = serverScope

        acceptJob = serverScope.launch {
            while (isActive && isRunning) {
                val client = try {
                    socket.accept()
                } catch (_: Exception) {
                    break
                }
                launch { handleClient(client) }
            }
        }

        schedulerJob = serverScope.launch {
            while (isActive && isRunning) {
                delay(30_000L)
                evaluateSchedulesTick()
            }
        }
        return boundPort
    }

    @Synchronized
    fun stop() {
        isRunning = false
        wsClients.clear()
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptJob?.cancel()
        schedulerJob?.cancel()
        scope?.cancel()
        scope = null
    }

    fun broadcastEvent(event: BridgeStreamEvent) {
        val json = BridgeParsers.toJson(event)
        val dead = mutableListOf<OutputStream>()
        for (clientOut in wsClients) {
            try {
                WebSocketFrameCodec.writeTextFrame(clientOut, json)
            } catch (_: Exception) {
                dead += clientOut
            }
        }
        wsClients.removeAll(dead.toSet())
    }

    private fun evaluateSchedulesTick() {
        val now = System.currentTimeMillis()
        for (schedule in gateStateMachine.listSchedules()) {
            if (!schedule.enabled) continue
            val intervalMs = schedule.intervalMinutes.coerceAtLeast(1) * 60_000L
            val last = schedule.lastTriggeredEpochMs ?: 0L
            if (now - last >= intervalMs) {
                val res = gateStateMachine.triggerScheduledStart(schedule.id, now)
                if (res is GateResult.Allowed) {
                    broadcastEvent(
                        BridgeStreamEvent(
                            type = "start_gate.scheduled_trigger",
                            timestampMs = now,
                            summary = "Schedule '${schedule.label}' armed run: ${schedule.instruction}",
                            details = mapOf("scheduleId" to schedule.id)
                        )
                    )
                }
            }
        }
    }

    private fun handleClient(socket: Socket) {
        try {
            socket.soTimeout = 30_000
            val input = BufferedInputStream(socket.getInputStream())
            val output = socket.getOutputStream()

            val requestLine = readLine(input) ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val rawTarget = parts[1]
            val path = rawTarget.substringBefore("?")
            val queryParams = parseQuery(rawTarget.substringAfter("?", ""))

            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] =
                        line.substring(colon + 1).trim()
                }
            }

            // WebSocket upgrade route: /ws/events
            if (method == "GET" && path == "/ws/events" &&
                headers["upgrade"]?.equals("websocket", ignoreCase = true) == true
            ) {
                if (!isAuthorized(headers, queryParams)) {
                    writeJsonResponse(output, 401, "Unauthorized", mapOf("error" to "Invalid or missing bearer token"))
                    return
                }
                val wsKey = headers["sec-websocket-key"]
                if (wsKey.isNullOrBlank()) {
                    writeJsonResponse(output, 400, "Bad Request", mapOf("error" to "Missing Sec-WebSocket-Key"))
                    return
                }
                val acceptKey = WebSocketFrameCodec.computeAcceptKey(wsKey)
                val handshake = buildString {
                    append("HTTP/1.1 101 Switching Protocols\r\n")
                    append("Upgrade: websocket\r\n")
                    append("Connection: Upgrade\r\n")
                    append("Sec-WebSocket-Accept: $acceptKey\r\n")
                    append("\r\n")
                }
                output.write(handshake.toByteArray(Charsets.UTF_8))
                output.flush()
                handleWebSocketSession(socket, input, output)
                return
            }

            val contentLength = headers["content-length"]?.toIntOrNull()?.coerceIn(0, 2_097_152) ?: 0
            val bodyBytes = ByteArray(contentLength)
            var readSoFar = 0
            while (readSoFar < contentLength) {
                val n = input.read(bodyBytes, readSoFar, contentLength - readSoFar)
                if (n == -1) break
                readSoFar += n
            }
            val bodyText = String(bodyBytes, 0, readSoFar, Charsets.UTF_8)

            // Unauthenticated health probe (returns only non-sensitive metadata)
            if (method == "GET" && path == "/health") {
                writeJsonResponse(output, 200, "OK", getHealth())
                return
            }

            // Localhost static preview route for Built-In Web Preview Modal
            if (method == "GET" && path.startsWith("/preview/")) {
                handlePreviewRequest(path, output)
                return
            }

            // Every API and MCP route requires valid bearer token
            if (!isAuthorized(headers, queryParams)) {
                writeJsonResponse(output, 401, "Unauthorized", mapOf("error" to "Bearer token required"))
                return
            }

            when {
                method == "GET" && path == "/api/quota" -> {
                    writeJsonResponse(output, 200, "OK", getQuotaTelemetry())
                }

                method == "GET" && path == "/api/agents" -> {
                    writeJsonResponse(output, 200, "OK", listConnectedAgents())
                }

                method == "GET" && path == "/api/projects" -> {
                    writeJsonResponse(output, 200, "OK", workspaceManager.listProjects())
                }

                method == "GET" && path == "/api/files" -> {
                    val projectId = queryParams["project"] ?: activeProjectIdProvider()
                    val dir = workspaceManager.resolveProjectDir(projectId)
                    writeJsonResponse(output, 200, "OK", workspaceManager.listFileTree(dir))
                }

                method == "GET" && path == "/api/schedules" -> {
                    writeJsonResponse(output, 200, "OK", gateStateMachine.listSchedules())
                }

                method == "POST" && path == "/api/schedules" -> {
                    val payload = BridgeParsers.parseMap(bodyText)
                    val schedule = StartGateSchedule(
                        id = (payload["id"] as? String)?.takeIf { it.isNotBlank() }
                            ?: "sched_${System.currentTimeMillis()}",
                        label = (payload["label"] as? String) ?: "Scheduled Run",
                        instruction = (payload["instruction"] as? String) ?: "",
                        cronLabel = (payload["cronLabel"] as? String) ?: "Every 60m",
                        intervalMinutes = ((payload["intervalMinutes"] as? Number)?.toInt() ?: 60).coerceAtLeast(1),
                        enabled = (payload["enabled"] as? Boolean) ?: true
                    )
                    gateStateMachine.registerSchedule(schedule)
                    writeJsonResponse(output, 200, "OK", schedule)
                }

                method == "DELETE" && path.startsWith("/api/schedules/") -> {
                    val schedId = path.removePrefix("/api/schedules/")
                    gateStateMachine.removeSchedule(schedId)
                    writeJsonResponse(output, 200, "OK", mapOf("deleted" to schedId))
                }

                method == "POST" && path == "/api/shell" -> {
                    val payload = BridgeParsers.parseMap(bodyText)
                    val projectId = (payload["projectId"] as? String)?.takeIf { it.isNotBlank() }
                        ?: activeProjectIdProvider()
                    val command = (payload["command"] as? String) ?: ""
                    val approvedId = payload["approvedRequestId"] as? String
                    val dir = workspaceManager.resolveProjectDir(projectId)

                    val alreadyApproved = !approvedId.isNullOrBlank() &&
                        gateStateMachine.snapshot().approvedCommandIds.contains(approvedId)

                    if (alreadyApproved) {
                        commandsExecuted.incrementAndGet()
                        val result = shellRunner.execute(dir, command)
                        writeJsonResponse(output, 200, "OK", result)
                    } else {
                        when (val gate = gateStateMachine.evaluateCommand(command, dir.absolutePath, "Terminal command")) {
                            is GateResult.Allowed -> {
                                commandsExecuted.incrementAndGet()
                                val result = shellRunner.execute(dir, command)
                                writeJsonResponse(output, 200, "OK", result)
                            }
                            is GateResult.RequiresApproval -> {
                                val blocked = ShellExecutionResult(
                                    command = command,
                                    exitCode = 126,
                                    stdout = "",
                                    stderr = "Command requires user approval (${gate.request.id})",
                                    durationMs = 0L,
                                    blockedByGate = true,
                                    pendingRequestId = gate.request.id
                                )
                                writeJsonResponse(output, 403, "Forbidden", blocked)
                            }
                            is GateResult.Blocked -> {
                                val blocked = ShellExecutionResult(
                                    command = command,
                                    exitCode = 126,
                                    stdout = "",
                                    stderr = gate.reason,
                                    durationMs = 0L,
                                    blockedByGate = true
                                )
                                writeJsonResponse(output, 403, "Forbidden", blocked)
                            }
                        }
                    }
                }

                method == "POST" && path == "/mcp" -> {
                    val rpcReq = BridgeParsers.parseMap(bodyText)
                    val agentHeader = headers["x-stugem-agent-name"]
                    val rpcResp = mcpHandler.handleJsonRpc(rpcReq, agentHeader)
                    writeJsonResponse(output, 200, "OK", rpcResp)
                }

                else -> {
                    writeJsonResponse(output, 404, "Not Found", mapOf("error" to "Route not found: $method $path"))
                }
            }
        } catch (_: Exception) {
            // Connection closed cleanly or timed out
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun handleWebSocketSession(socket: Socket, input: BufferedInputStream, output: OutputStream) {
        socket.soTimeout = 0
        wsClients.add(output)
        try {
            WebSocketFrameCodec.writeTextFrame(
                output,
                BridgeParsers.toJson(
                    BridgeStreamEvent(
                        type = "bridge.connected",
                        timestampMs = System.currentTimeMillis(),
                        summary = "Connected to StuGem Bridge v${WorkspaceManager.STUGEM_VERSION} on 127.0.0.1:$boundPort"
                    )
                )
            )
            while (isRunning && !socket.isClosed) {
                val frame = WebSocketFrameCodec.readFrame(input) ?: break
                when (frame) {
                    is WebSocketFrameCodec.IncomingFrame.Ping ->
                        WebSocketFrameCodec.writePongFrame(output, frame.payload)
                    is WebSocketFrameCodec.IncomingFrame.Close -> break
                    is WebSocketFrameCodec.IncomingFrame.Text -> {
                        if (frame.text == "ping") {
                            WebSocketFrameCodec.writeTextFrame(
                                output,
                                BridgeParsers.toJson(
                                    BridgeStreamEvent(
                                        type = "bridge.pong",
                                        timestampMs = System.currentTimeMillis(),
                                        summary = "pong"
                                    )
                                )
                            )
                        }
                    }
                }
            }
        } finally {
            wsClients.remove(output)
        }
    }

    private fun handlePreviewRequest(path: String, output: OutputStream) {
        val trimmed = path.removePrefix("/preview/")
        val slash = trimmed.indexOf('/')
        val projectId = if (slash == -1) trimmed else trimmed.substring(0, slash)
        val rawFilePath = if (slash == -1) "index.html" else trimmed.substring(slash + 1).ifBlank { "index.html" }
        val decodedPath = URLDecoder.decode(rawFilePath, "UTF-8")

        try {
            val projectDir = workspaceManager.resolveProjectDir(projectId)
            val targetFile = workspaceManager.resolveSafePath(projectDir, decodedPath)
            if (!targetFile.exists() || !targetFile.isFile) {
                writeTextResponse(output, 404, "Not Found", "text/plain; charset=utf-8", "Preview file not found: $decodedPath")
                return
            }
            val bytes = targetFile.readBytes()
            val contentType = guessMimeType(targetFile)
            val header = buildString {
                append("HTTP/1.1 200 OK\r\n")
                append("Content-Type: $contentType\r\n")
                append("Content-Length: ${bytes.size}\r\n")
                append("Cache-Control: no-store\r\n")
                append("Connection: close\r\n\r\n")
            }
            output.write(header.toByteArray(Charsets.UTF_8))
            output.write(bytes)
            output.flush()
        } catch (se: SecurityException) {
            writeTextResponse(output, 403, "Forbidden", "text/plain; charset=utf-8", se.message ?: "Forbidden")
        }
    }

    private fun isAuthorized(headers: Map<String, String>, queryParams: Map<String, String>): Boolean {
        val expected = bearerTokenRef.get().toByteArray(Charsets.UTF_8)
        val authHeader = headers["authorization"]
        val candidate = when {
            authHeader != null && authHeader.startsWith("Bearer ", ignoreCase = true) ->
                authHeader.substring(7).trim()
            !queryParams["token"].isNullOrBlank() -> queryParams["token"]!!.trim()
            else -> return false
        }
        val actual = candidate.toByteArray(Charsets.UTF_8)
        return MessageDigest.isEqual(expected, actual)
    }

    private fun recordAgentActivity(agentName: String, clientVersion: String) {
        val now = System.currentTimeMillis()
        connectedAgents.compute(agentName) { _, existing ->
            if (existing == null) {
                ConnectedAgentInfo(
                    agentId = agentName.lowercase().replace(Regex("[^a-z0-9-]"), "-"),
                    name = agentName,
                    clientVersion = clientVersion,
                    connectedAtEpochMs = now,
                    lastSeenEpochMs = now,
                    requestsHandled = 1
                )
            } else {
                existing.copy(
                    lastSeenEpochMs = now,
                    requestsHandled = existing.requestsHandled + 1
                )
            }
        }
    }

    private fun writeJsonResponse(output: OutputStream, status: Int, reason: String, payload: Any) {
        val json = BridgeParsers.toJson(payload)
        writeTextResponse(output, status, reason, "application/json; charset=utf-8", json)
    }

    private fun writeTextResponse(
        output: OutputStream,
        status: Int,
        reason: String,
        contentType: String,
        body: String
    ) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 $status $reason\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(header.toByteArray(Charsets.UTF_8))
        output.write(bytes)
        output.flush()
    }

    private fun readLine(input: BufferedInputStream): String? {
        val buf = ByteArrayOutputStream()
        var prev = -1
        while (true) {
            val b = input.read()
            if (b == -1) {
                return if (buf.size() == 0) null else buf.toString("UTF-8")
            }
            if (b == '\n'.code) {
                val arr = buf.toByteArray()
                val len = if (prev == '\r'.code && arr.isNotEmpty()) arr.size - 1 else arr.size
                return String(arr, 0, len, Charsets.UTF_8)
            }
            buf.write(b)
            prev = b
        }
    }

    private fun parseQuery(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        return query.split("&").mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) null
            else URLDecoder.decode(pair.substring(0, idx), "UTF-8") to
                URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
        }.toMap()
    }

    private fun guessMimeType(file: File): String = when (file.extension.lowercase()) {
        "html", "htm" -> "text/html; charset=utf-8"
        "css" -> "text/css; charset=utf-8"
        "js", "mjs" -> "application/javascript; charset=utf-8"
        "json" -> "application/json; charset=utf-8"
        "svg" -> "image/svg+xml"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        else -> "text/plain; charset=utf-8"
    }

    private fun generateToken(): String {
        val bytes = ByteArray(24)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
