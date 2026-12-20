package com.stugem.bridge.client

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.IOException
import java.util.concurrent.TimeUnit

class BridgeHttpClient(
    private val host: String = "127.0.0.1",
    private val port: Int,
    private val bearerTokenProvider: () -> String
) {
    init {
        require(host == "127.0.0.1" || host == "localhost") {
            "BridgeHttpClient strictly connects to localhost (127.0.0.1) only."
        }
    }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val baseUrl: String get() = "http://$host:$port"

    suspend fun getHealth(): Result<BridgeHealthResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("$baseUrl/health")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("Health check failed: HTTP ${resp.code}")
                val body = resp.body?.string().orEmpty()
                BridgeParsers.parseHealth(body)
            }
        }
    }

    suspend fun getQuotaTelemetry(): Result<QuotaTelemetry> = withContext(Dispatchers.IO) {
        runCatching {
            val req = authorizedRequest("$baseUrl/api/quota").get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("Quota fetch failed: HTTP ${resp.code}")
                BridgeParsers.parseQuotaTelemetry(resp.body?.string().orEmpty())
            }
        }
    }

    suspend fun listConnectedAgents(): Result<List<ConnectedAgentInfo>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = authorizedRequest("$baseUrl/api/agents").get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("Agents fetch failed: HTTP ${resp.code}")
                BridgeParsers.parseAgents(resp.body?.string().orEmpty())
            }
        }
    }

    suspend fun executeShell(
        projectId: String,
        command: String,
        approvedRequestId: String? = null
    ): Result<ShellExecutionResult> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = mutableMapOf<String, Any>(
                "projectId" to projectId,
                "command" to command
            )
            if (!approvedRequestId.isNullOrBlank()) {
                payload["approvedRequestId"] = approvedRequestId
            }
            val body = BridgeParsers.toJson(payload).toRequestBody(jsonMediaType)
            val req = authorizedRequest("$baseUrl/api/shell").post(body).build()
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful && resp.code != 403) {
                    throw IOException("Shell HTTP ${resp.code}: $text")
                }
                BridgeParsers.parseShellResult(text)
            }
        }
    }

    suspend fun callMcp(
        method: String,
        params: Map<String, Any> = emptyMap(),
        agentName: String = "StuGem-UI"
    ): Result<Map<String, Any>> = withContext(Dispatchers.IO) {
        runCatching {
            val rpc = mapOf(
                "jsonrpc" to "2.0",
                "id" to System.currentTimeMillis().toString(),
                "method" to method,
                "params" to params
            )
            val body = BridgeParsers.toJson(rpc).toRequestBody(jsonMediaType)
            val req = authorizedRequest("$baseUrl/mcp")
                .header("X-StuGem-Agent-Name", agentName)
                .post(body)
                .build()
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IOException("MCP HTTP ${resp.code}: $text")
                BridgeParsers.parseMap(text)
            }
        }
    }

    fun connectEventStream(
        onEvent: (BridgeStreamEvent) -> Unit,
        onStateChanged: (Boolean) -> Unit
    ): WebSocket {
        val req = authorizedRequest("ws://$host:$port/ws/events").build()
        return client.newWebSocket(
            req,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    onStateChanged(true)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    BridgeParsers.parseEvent(text)?.let(onEvent)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    onStateChanged(false)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    onStateChanged(false)
                }
            }
        )
    }

    private fun authorizedRequest(url: String): Request.Builder {
        return Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${bearerTokenProvider()}")
    }
}
