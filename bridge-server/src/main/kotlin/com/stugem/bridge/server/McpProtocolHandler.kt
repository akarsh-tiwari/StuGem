package com.stugem.bridge.server

import com.stugem.bridge.client.BridgeStreamEvent
import com.stugem.workspace.CheckpointEngine
import com.stugem.workspace.GateResult
import com.stugem.workspace.LocalGitEngine
import com.stugem.workspace.WorkflowGateStateMachine
import com.stugem.workspace.WorkspaceManager

/**
 * Model Context Protocol (MCP) JSON-RPC 2.0 handler for external local agents
 * (e.g., Muse, Claude Code, custom scripts). Agents operate strictly on workspace files,
 * checkpoints, local Git, and gated commands — never via a coding CLI engine.
 */
class McpProtocolHandler(
    private val workspaceManager: WorkspaceManager,
    private val shellRunner: LocalShellRunner,
    private val gateStateMachine: WorkflowGateStateMachine,
    private val activeProjectIdProvider: () -> String,
    private val onAgentActivity: (agentName: String, clientVersion: String) -> Unit,
    private val onBroadcastEvent: (BridgeStreamEvent) -> Unit
) {
    @Suppress("UNCHECKED_CAST")
    fun handleJsonRpc(
        request: Map<String, Any>,
        headerAgentName: String?
    ): Map<String, Any> {
        val id = request["id"] ?: "0"
        val method = request["method"] as? String
            ?: return rpcError(id, -32600, "Missing JSON-RPC method")
        val params = request["params"] as? Map<String, Any> ?: emptyMap()

        val clientInfo = params["clientInfo"] as? Map<String, Any>
        val agentName = (clientInfo?.get("name") as? String)
            ?.takeIf { it.isNotBlank() }
            ?: headerAgentName?.takeIf { it.isNotBlank() }
            ?: "External-MCP-Agent"
        val clientVersion = (clientInfo?.get("version") as? String) ?: "1.0"
        onAgentActivity(agentName, clientVersion)

        return when (method) {
            "initialize" -> {
                onBroadcastEvent(
                    BridgeStreamEvent(
                        type = "mcp.agent_connected",
                        timestampMs = System.currentTimeMillis(),
                        summary = "MCP agent connected: $agentName ($clientVersion)",
                        details = mapOf("agent" to agentName, "version" to clientVersion)
                    )
                )
                rpcResult(
                    id,
                    mapOf(
                        "protocolVersion" to "2024-11-05",
                        "serverInfo" to mapOf(
                            "name" to "StuGem Local MCP Bridge",
                            "version" to WorkspaceManager.STUGEM_VERSION,
                            "versionCode" to WorkspaceManager.STUGEM_VERSION_CODE
                        ),
                        "capabilities" to mapOf(
                            "tools" to mapOf("listChanged" to false),
                            "resources" to mapOf("subscribe" to false, "listChanged" to false)
                        )
                    )
                )
            }

            "ping" -> rpcResult(id, mapOf("pong" to true, "version" to WorkspaceManager.STUGEM_VERSION))

            "tools/list" -> rpcResult(
                id,
                mapOf(
                    "tools" to listOf(
                        toolSchema("workspace_list", "List files in the active StuGem workspace project"),
                        toolSchema("workspace_read", "Read a file inside the active project", listOf("path")),
                        toolSchema("workspace_write", "Write or update a file with automatic checkpoint", listOf("path", "content")),
                        toolSchema("workspace_delete", "Delete a file in the active project", listOf("path")),
                        toolSchema("checkpoint_create", "Create a workspace checkpoint snapshot", listOf("label")),
                        toolSchema("checkpoint_restore", "Restore the most recent workspace checkpoint"),
                        toolSchema("git_status", "Inspect local Git branch, changes, and commit history"),
                        toolSchema("git_diff", "Compute working tree diffs in the active workspace"),
                        toolSchema("git_commit", "Commit changes locally with user identity (zero AI attribution)", listOf("message", "authorName", "authorEmail")),
                        toolSchema("run_command", "Run a workspace shell command through the Command Permission Gate", listOf("command"))
                    )
                )
            )

            "resources/list" -> {
                val projectId = (params["projectId"] as? String) ?: activeProjectIdProvider()
                val dir = workspaceManager.resolveProjectDir(projectId)
                val resources = workspaceManager.listFileTree(dir)
                    .filterNot { it.isDirectory }
                    .map { entry ->
                        mapOf(
                            "uri" to "stugem://workspace/$projectId/${entry.relativePath}",
                            "name" to entry.relativePath,
                            "mimeType" to "text/plain"
                        )
                    }
                rpcResult(id, mapOf("resources" to resources))
            }

            "tools/call" -> handleToolCall(id, params, agentName)

            else -> rpcError(id, -32601, "Method not found: $method")
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun handleToolCall(
        id: Any,
        params: Map<String, Any>,
        agentName: String
    ): Map<String, Any> {
        val toolName = params["name"] as? String
            ?: return rpcError(id, -32602, "Missing tool name")
        val args = params["arguments"] as? Map<String, Any> ?: emptyMap()
        val projectId = (args["projectId"] as? String)?.takeIf { it.isNotBlank() }
            ?: activeProjectIdProvider()
        val projectDir = workspaceManager.resolveProjectDir(projectId)

        return try {
            val output: Map<String, Any> = when (toolName) {
                "workspace_list" -> {
                    val entries = workspaceManager.listFileTree(projectDir).map {
                        mapOf(
                            "path" to it.relativePath,
                            "isDirectory" to it.isDirectory,
                            "sizeBytes" to it.sizeBytes
                        )
                    }
                    mapOf("projectId" to projectId, "files" to entries)
                }

                "workspace_read" -> {
                    val path = args["path"] as? String
                        ?: return rpcError(id, -32602, "Missing required argument: path")
                    val content = workspaceManager.readFile(projectDir, path)
                    mapOf("path" to path, "content" to content)
                }

                "workspace_write" -> {
                    val gateCheck = gateStateMachine.assertCanExecuteAutonomousStep()
                    if (gateCheck is GateResult.Blocked) {
                        return rpcError(id, -32001, gateCheck.reason)
                    }
                    val path = args["path"] as? String
                        ?: return rpcError(id, -32602, "Missing required argument: path")
                    val content = args["content"] as? String
                        ?: return rpcError(id, -32602, "Missing required argument: content")
                    CheckpointEngine(projectDir).createSnapshot("Before MCP write ($agentName): $path")
                    val diff = workspaceManager.writeFile(projectDir, path, content)
                    onBroadcastEvent(
                        BridgeStreamEvent(
                            type = "workspace.file_updated",
                            timestampMs = System.currentTimeMillis(),
                            summary = "$agentName updated $path (+${diff.addedLines}/-${diff.removedLines})",
                            details = mapOf("path" to path, "agent" to agentName)
                        )
                    )
                    mapOf(
                        "path" to diff.path,
                        "changeType" to diff.changeType.name,
                        "addedLines" to diff.addedLines,
                        "removedLines" to diff.removedLines
                    )
                }

                "workspace_delete" -> {
                    val gateCheck = gateStateMachine.assertCanExecuteAutonomousStep()
                    if (gateCheck is GateResult.Blocked) {
                        return rpcError(id, -32001, gateCheck.reason)
                    }
                    val path = args["path"] as? String
                        ?: return rpcError(id, -32602, "Missing required argument: path")
                    CheckpointEngine(projectDir).createSnapshot("Before MCP delete ($agentName): $path")
                    val diff = workspaceManager.deletePath(projectDir, path)
                    mapOf("deleted" to (diff != null), "path" to path)
                }

                "checkpoint_create" -> {
                    val label = (args["label"] as? String) ?: "MCP Checkpoint ($agentName)"
                    val cp = CheckpointEngine(projectDir).createSnapshot(label)
                    mapOf("id" to cp.id, "label" to cp.label, "fileCount" to cp.fileCount)
                }

                "checkpoint_restore" -> {
                    val restored = CheckpointEngine(projectDir).restoreLastCheckpoint()
                    mapOf(
                        "restored" to (restored != null),
                        "checkpointId" to (restored?.id ?: "")
                    )
                }

                "git_status" -> {
                    val status = LocalGitEngine(projectDir).getStatusSummary()
                    mapOf(
                        "branch" to status.branch,
                        "remoteUrl" to status.remoteUrl,
                        "changesCount" to status.changes.size,
                        "commitsCount" to status.commits.size
                    )
                }

                "git_diff" -> {
                    val diffs = LocalGitEngine(projectDir).computeWorkingTreeDiffs().map {
                        mapOf(
                            "path" to it.path,
                            "changeType" to it.changeType.name,
                            "addedLines" to it.addedLines,
                            "removedLines" to it.removedLines
                        )
                    }
                    mapOf("diffs" to diffs)
                }

                "git_commit" -> {
                    val message = args["message"] as? String
                        ?: return rpcError(id, -32602, "Missing required argument: message")
                    val authorName = (args["authorName"] as? String) ?: "StuGem Developer"
                    val authorEmail = (args["authorEmail"] as? String) ?: "developer@example.local"
                    val git = LocalGitEngine(projectDir)
                    git.stageAll()
                    val commit = git.commit(message, authorName, authorEmail)
                    mapOf(
                        "hash" to commit.hash,
                        "shortHash" to commit.shortHash,
                        "message" to commit.message
                    )
                }

                "run_command" -> {
                    val command = args["command"] as? String
                        ?: return rpcError(id, -32602, "Missing required argument: command")
                    when (val decision = gateStateMachine.evaluateCommand(command, projectDir.absolutePath, "MCP agent $agentName")) {
                        is GateResult.Allowed -> {
                            val res = shellRunner.execute(projectDir, command)
                            mapOf(
                                "exitCode" to res.exitCode,
                                "stdout" to res.stdout,
                                "stderr" to res.stderr
                            )
                        }
                        is GateResult.RequiresApproval -> {
                            onBroadcastEvent(
                                BridgeStreamEvent(
                                    type = "gate.command_approval_required",
                                    timestampMs = System.currentTimeMillis(),
                                    summary = "$agentName requested command: $command",
                                    details = mapOf("requestId" to decision.request.id, "command" to command)
                                )
                            )
                            mapOf(
                                "blockedByGate" to true,
                                "pendingRequestId" to decision.request.id,
                                "message" to "Awaiting explicit user approval in StuGem Chat tab."
                            )
                        }
                        is GateResult.Blocked -> {
                            return rpcError(id, -32002, decision.reason)
                        }
                    }
                }

                else -> return rpcError(id, -32601, "Unknown MCP tool: $toolName")
            }

            rpcResult(
                id,
                mapOf(
                    "content" to listOf(
                        mapOf(
                            "type" to "text",
                            "text" to com.stugem.bridge.client.BridgeParsers.toJson(output)
                        )
                    ),
                    "structuredContent" to output
                )
            )
        } catch (se: SecurityException) {
            rpcError(id, -32003, se.message ?: "Security policy violation")
        } catch (ex: Exception) {
            rpcError(id, -32000, ex.message ?: "Tool execution failed")
        }
    }

    private fun toolSchema(name: String, description: String, required: List<String> = emptyList()): Map<String, Any> {
        val props = required.associateWith { mapOf("type" to "string") }
        return mapOf(
            "name" to name,
            "description" to description,
            "inputSchema" to mapOf(
                "type" to "object",
                "properties" to props,
                "required" to required
            )
        )
    }

    private fun rpcResult(id: Any, result: Map<String, Any>): Map<String, Any> = mapOf(
        "jsonrpc" to "2.0",
        "id" to id,
        "result" to result
    )

    private fun rpcError(id: Any, code: Int, message: String): Map<String, Any> = mapOf(
        "jsonrpc" to "2.0",
        "id" to id,
        "error" to mapOf("code" to code, "message" to message)
    )
}
