package com.stugem.bridge.client

import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import com.stugem.workspace.DiffChangeType
import com.stugem.workspace.DiffLine
import com.stugem.workspace.DiffLineType
import com.stugem.workspace.FileDiff

object BridgeParsers {
    val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val mapType = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    private val mapAdapter = moshi.adapter<Map<String, Any>>(mapType)

    fun parseHealth(json: String): BridgeHealthResponse {
        val adapter = moshi.adapter(BridgeHealthResponse::class.java)
        return adapter.fromJson(json)
            ?: throw IllegalArgumentException("Invalid bridge health payload")
    }

    fun parseQuotaTelemetry(json: String): QuotaTelemetry {
        val adapter = moshi.adapter(QuotaTelemetry::class.java)
        return adapter.fromJson(json)
            ?: throw IllegalArgumentException("Invalid quota telemetry payload")
    }

    fun parseShellResult(json: String): ShellExecutionResult {
        val adapter = moshi.adapter(ShellExecutionResult::class.java)
        return adapter.fromJson(json)
            ?: throw IllegalArgumentException("Invalid shell execution payload")
    }

    fun parseEvent(json: String): BridgeStreamEvent? {
        val adapter = moshi.adapter(BridgeStreamEvent::class.java)
        return runCatching { adapter.fromJson(json) }.getOrNull()
    }

    fun parseAgents(json: String): List<ConnectedAgentInfo> {
        val listType = Types.newParameterizedType(List::class.java, ConnectedAgentInfo::class.java)
        val adapter = moshi.adapter<List<ConnectedAgentInfo>>(listType)
        return adapter.fromJson(json) ?: emptyList()
    }

    fun parseMap(json: String): Map<String, Any> {
        return mapAdapter.fromJson(json) ?: emptyMap()
    }

    fun toJson(value: Any): String {
        val adapter = moshi.adapter(Any::class.java)
        return adapter.toJson(value)
    }

    /**
     * Parses standard unified diff text into structured FileDiff cards.
     */
    fun parseUnifiedDiff(rawDiff: String): List<FileDiff> {
        val result = mutableListOf<FileDiff>()
        var currentPath: String? = null
        var changeType = DiffChangeType.MODIFIED
        var lines = mutableListOf<DiffLine>()
        var oldNum = 1
        var newNum = 1
        var added = 0
        var removed = 0

        fun flush() {
            val path = currentPath ?: return
            result += FileDiff(
                path = path,
                changeType = changeType,
                addedLines = added,
                removedLines = removed,
                lines = lines.toList()
            )
            currentPath = null
            changeType = DiffChangeType.MODIFIED
            lines = mutableListOf()
            added = 0
            removed = 0
        }

        val hunkRegex = Regex("""^@@ -(\d+)(?:,\d+)? \+(\d+)(?:,\d+)? @@""")

        for (rawLine in rawDiff.lines()) {
            when {
                rawLine.startsWith("--- ") -> {
                    if (rawLine.trim() == "--- /dev/null") {
                        changeType = DiffChangeType.CREATED
                    }
                }
                rawLine.startsWith("+++ ") -> {
                    flush()
                    val target = rawLine.removePrefix("+++ ").trim()
                    if (target == "/dev/null") {
                        changeType = DiffChangeType.DELETED
                    } else {
                        currentPath = target.removePrefix("b/")
                    }
                }
                rawLine.startsWith("diff --git ") -> {
                    flush()
                    val parts = rawLine.split(" ")
                    if (parts.size >= 4) {
                        currentPath = parts[3].removePrefix("b/")
                    }
                }
                rawLine.startsWith("@@ ") -> {
                    val match = hunkRegex.find(rawLine)
                    if (match != null) {
                        oldNum = match.groupValues[1].toIntOrNull() ?: 1
                        newNum = match.groupValues[2].toIntOrNull() ?: 1
                    }
                }
                currentPath != null && rawLine.startsWith("+") && !rawLine.startsWith("+++") -> {
                    lines += DiffLine(DiffLineType.ADDED, null, newNum++, rawLine.drop(1))
                    added++
                }
                currentPath != null && rawLine.startsWith("-") && !rawLine.startsWith("---") -> {
                    lines += DiffLine(DiffLineType.REMOVED, oldNum++, null, rawLine.drop(1))
                    removed++
                }
                currentPath != null && rawLine.startsWith(" ") -> {
                    lines += DiffLine(DiffLineType.CONTEXT, oldNum++, newNum++, rawLine.drop(1))
                }
            }
        }
        flush()
        return result
    }
}
