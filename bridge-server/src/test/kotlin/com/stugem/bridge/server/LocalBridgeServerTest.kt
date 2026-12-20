package com.stugem.bridge.server

import com.stugem.bridge.client.BridgeHttpClient
import com.stugem.bridge.client.BridgeStreamEvent
import com.stugem.workspace.ProjectScaffoldType
import com.stugem.workspace.WorkflowGateStateMachine
import com.stugem.workspace.WorkspaceManager
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class LocalBridgeServerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var manager: WorkspaceManager
    private lateinit var gate: WorkflowGateStateMachine
    private lateinit var server: LocalBridgeServer
    private lateinit var client: BridgeHttpClient
    private var port: Int = 0

    @Before
    fun setUp() {
        manager = WorkspaceManager(tempFolder.newFolder("bridge_workspaces"))
        manager.createProject("starter", ProjectScaffoldType.WEB_APP)
        gate = WorkflowGateStateMachine()
        server = LocalBridgeServer(
            workspaceManager = manager,
            gateStateMachine = gate,
            activeProjectIdProvider = { "starter" }
        )
        port = server.start(0)
        client = BridgeHttpClient(
            host = "127.0.0.1",
            port = port,
            bearerTokenProvider = { server.currentBearerToken() }
        )
    }

    @After
    fun tearDown() {
        server.stop()
    }

    @Test
    fun `health endpoint reports v0_1_0 localhost and disabled CLI supervisor`() = runBlocking {
        val health = client.getHealth().getOrThrow()
        assertEquals("ok", health.status)
        assertEquals("0.1.0", health.version)
        assertEquals(1, health.versionCode)
        assertEquals("127.0.0.1", health.host)
        assertFalse(health.cliSupervisorEnabled)
    }

    @Test
    fun `protected endpoints reject missing bearer token with 401`() {
        val rawClient = OkHttpClient()
        val req = Request.Builder()
            .url("http://127.0.0.1:$port/api/quota")
            .get()
            .build()
        rawClient.newCall(req).execute().use { resp ->
            assertEquals(401, resp.code)
        }
    }

    @Test
    fun `MCP initialize, tools list, and Start-Gate enforced workspace write`() = runBlocking {
        val initResp = client.callMcp(
            method = "initialize",
            params = mapOf("clientInfo" to mapOf("name" to "MuseAgent", "version" to "2.0")),
            agentName = "MuseAgent"
        ).getOrThrow()
        assertNotNull(initResp["result"])

        val agents = client.listConnectedAgents().getOrThrow()
        assertTrue(agents.any { it.name == "MuseAgent" })

        val toolsResp = client.callMcp("tools/list").getOrThrow()
        assertNotNull(toolsResp["result"])

        // workspace_write MUST fail while Start-Gate is IDLE
        val blockedWrite = client.callMcp(
            method = "tools/call",
            params = mapOf(
                "name" to "workspace_write",
                "arguments" to mapOf("path" to "notes.txt", "content" to "blocked")
            )
        ).getOrThrow()
        assertNotNull(blockedWrite["error"])

        // Arm Start-Gate explicitly -> workspace_write succeeds
        gate.triggerManualStart("Update notes.txt")
        val allowedWrite = client.callMcp(
            method = "tools/call",
            params = mapOf(
                "name" to "workspace_write",
                "arguments" to mapOf("path" to "notes.txt", "content" to "hello mcp")
            )
        ).getOrThrow()
        assertNotNull(allowedWrite["result"])
    }

    @Test
    fun `WebSocket stream connects and receives live broadcast events`() {
        val connectLatch = CountDownLatch(1)
        val eventLatch = CountDownLatch(1)
        var receivedSummary: String? = null

        val ws = client.connectEventStream(
            onEvent = { ev ->
                if (ev.type == "test.broadcast") {
                    receivedSummary = ev.summary
                    eventLatch.countDown()
                }
            },
            onStateChanged = { connected ->
                if (connected) connectLatch.countDown()
            }
        )

        assertTrue("WebSocket should open", connectLatch.await(5, TimeUnit.SECONDS))
        server.broadcastEvent(
            BridgeStreamEvent(
                type = "test.broadcast",
                timestampMs = System.currentTimeMillis(),
                summary = "live event ok"
            )
        )
        assertTrue("Should receive broadcast event", eventLatch.await(5, TimeUnit.SECONDS))
        assertEquals("live event ok", receivedSummary)
        ws.close(1000, "done")
    }

    @Test
    fun `shell endpoint enforces Command Permission Gate and blocks coding CLIs`() = runBlocking {
        // Default preset blocks command until user approves
        val gated = client.executeShell("starter", "ls").getOrThrow()
        assertTrue(gated.blockedByGate)
        assertNotNull(gated.pendingRequestId)

        // Approve and re-run
        gate.approveCommand(gated.pendingRequestId!!)
        val ran = client.executeShell("starter", "ls", approvedRequestId = gated.pendingRequestId).getOrThrow()
        assertEquals(0, ran.exitCode)
        assertTrue(ran.stdout.contains("index.html"))

        // Coding CLI must be blocked even when approved
        val cliGate = client.executeShell("starter", "gemini --help").getOrThrow()
        gate.approveCommand(cliGate.pendingRequestId!!)
        val cliBlocked = client.executeShell("starter", "gemini --help", approvedRequestId = cliGate.pendingRequestId).getOrThrow()
        assertEquals(126, cliBlocked.exitCode)
        assertTrue(cliBlocked.stderr.contains("Hybrid Policy"))
    }
}
