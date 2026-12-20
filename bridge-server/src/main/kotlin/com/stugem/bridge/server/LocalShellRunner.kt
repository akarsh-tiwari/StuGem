package com.stugem.bridge.server

import com.stugem.bridge.client.ShellExecutionResult
import com.stugem.workspace.LocalGitEngine
import com.stugem.workspace.WorkspaceManager
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Executes workspace shell commands safely inside the active project directory.
 * Strictly prohibits invoking coding CLI engines (agy, gemini, @google/gemini-cli)
 * or headless browser automation (playwright, puppeteer, chromium).
 */
class LocalShellRunner(
    private val workspaceManager: WorkspaceManager
) {
    companion object {
        private val FORBIDDEN_CLI_PATTERNS = listOf(
            Regex("""\bagy\b""", RegexOption.IGNORE_CASE),
            Regex("""\bgemini\b""", RegexOption.IGNORE_CASE),
            Regex("""@google/gemini-cli""", RegexOption.IGNORE_CASE),
            Regex("""\bplaywright\b""", RegexOption.IGNORE_CASE),
            Regex("""\bpuppeteer\b""", RegexOption.IGNORE_CASE)
        )
    }

    fun execute(projectDir: File, rawCommand: String): ShellExecutionResult {
        val started = System.currentTimeMillis()
        val command = rawCommand.trim()
        if (command.isEmpty()) {
            return ShellExecutionResult(command, 1, "", "Empty command.", 0L)
        }

        if (FORBIDDEN_CLI_PATTERNS.any { it.containsMatchIn(command) }) {
            return ShellExecutionResult(
                command = command,
                exitCode = 126,
                stdout = "",
                stderr = "Blocked by StuGem Hybrid Policy: Coding CLIs and browser automation workers are disabled. Write code via the Prompt Composer + AI Studio Custom Tab.",
                durationMs = System.currentTimeMillis() - started
            )
        }

        // Built-in workspace commands guarantee consistent behavior on stock Android without Termux
        val builtIn = tryBuiltInCommand(projectDir, command, started)
        if (builtIn != null) return builtIn

        val shellBinary = when {
            File("/system/bin/sh").exists() -> "/system/bin/sh"
            File("/bin/sh").exists() -> "/bin/sh"
            else -> "sh"
        }

        return try {
            val pb = ProcessBuilder(shellBinary, "-c", command)
                .directory(projectDir)
            // Keep minimal clean environment; never leak app secrets
            val env = pb.environment()
            env.keys.filter {
                it.contains("TOKEN", ignoreCase = true) ||
                    it.contains("SECRET", ignoreCase = true) ||
                    it.contains("PASSWORD", ignoreCase = true)
            }.forEach { env.remove(it) }

            val process = pb.start()
            val finished = process.waitFor(10, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return ShellExecutionResult(
                    command = command,
                    exitCode = 124,
                    stdout = "",
                    stderr = "Command timed out after 10 seconds.",
                    durationMs = System.currentTimeMillis() - started
                )
            }
            val stdout = process.inputStream.bufferedReader().readText().take(32_768)
            val stderr = process.errorStream.bufferedReader().readText().take(16_384)
            ShellExecutionResult(
                command = command,
                exitCode = process.exitValue(),
                stdout = stdout,
                stderr = stderr,
                durationMs = System.currentTimeMillis() - started
            )
        } catch (e: Exception) {
            ShellExecutionResult(
                command = command,
                exitCode = 1,
                stdout = "",
                stderr = e.message ?: "Shell execution error",
                durationMs = System.currentTimeMillis() - started
            )
        }
    }

    private fun tryBuiltInCommand(
        projectDir: File,
        command: String,
        started: Long
    ): ShellExecutionResult? {
        val elapsed = { System.currentTimeMillis() - started }
        val parts = command.split(Regex("\\s+"))
        return when {
            command == "help" -> ShellExecutionResult(
                command = command,
                exitCode = 0,
                stdout = buildString {
                    appendLine("StuGem Local Shell (v${WorkspaceManager.STUGEM_VERSION}, localhost-only)")
                    appendLine("Built-in commands: pwd, ls, cat <path>, git status, git diff, git log, git branch, stugem version, help")
                    appendLine("Standard POSIX /system/bin/sh commands also run inside the active project workspace.")
                }.trim(),
                stderr = "",
                durationMs = elapsed()
            )
            command == "stugem version" -> ShellExecutionResult(
                command = command,
                exitCode = 0,
                stdout = "StuGem ${WorkspaceManager.STUGEM_VERSION} (versionCode ${WorkspaceManager.STUGEM_VERSION_CODE}) — No CLI coding engine",
                stderr = "",
                durationMs = elapsed()
            )
            command == "pwd" -> ShellExecutionResult(
                command = command,
                exitCode = 0,
                stdout = projectDir.absolutePath,
                stderr = "",
                durationMs = elapsed()
            )
            command == "ls" || command == "ls -la" || command == "ls -l" -> {
                val entries = workspaceManager.listFileTree(projectDir)
                val out = if (entries.isEmpty()) {
                    "(empty workspace)"
                } else {
                    entries.joinToString("\n") { entry ->
                        val tag = if (entry.isDirectory) "dir " else "file"
                        "$tag  ${entry.relativePath}  (${entry.sizeBytes}B)"
                    }
                }
                ShellExecutionResult(command, 0, out, "", elapsed())
            }
            parts.size == 2 && parts[0] == "cat" -> {
                runCatching {
                    val text = workspaceManager.readFile(projectDir, parts[1])
                    ShellExecutionResult(command, 0, text, "", elapsed())
                }.getOrElse { ex ->
                    ShellExecutionResult(command, 1, "", ex.message ?: "Cannot read file", elapsed())
                }
            }
            command == "git status" -> {
                val status = LocalGitEngine(projectDir).getStatusSummary()
                val out = buildString {
                    appendLine("On branch ${status.branch}")
                    if (status.remoteUrl.isNotEmpty()) {
                        appendLine("Remote: ${status.remoteUrl}")
                    }
                    if (status.changes.isEmpty()) {
                        appendLine("nothing to commit, working tree clean")
                    } else {
                        appendLine("Changes (${status.changes.size}):")
                        status.changes.forEach { ch ->
                            val stageFlag = if (ch.staged) "[staged]" else "[unstaged]"
                            appendLine("  $stageFlag ${ch.changeType.name.lowercase()}: ${ch.path} (+${ch.addedLines}/-${ch.removedLines})")
                        }
                    }
                }.trim()
                ShellExecutionResult(command, 0, out, "", elapsed())
            }
            command == "git diff" -> {
                val diffs = LocalGitEngine(projectDir).computeWorkingTreeDiffs()
                val out = if (diffs.isEmpty()) {
                    "(no working tree differences)"
                } else {
                    diffs.joinToString("\n\n") { diff ->
                        buildString {
                            appendLine("--- a/${diff.path}")
                            appendLine("+++ b/${diff.path}")
                            diff.lines.forEach { dl ->
                                val prefix = when (dl.type) {
                                    com.stugem.workspace.DiffLineType.ADDED -> "+"
                                    com.stugem.workspace.DiffLineType.REMOVED -> "-"
                                    com.stugem.workspace.DiffLineType.CONTEXT -> " "
                                }
                                appendLine("$prefix${dl.text}")
                            }
                        }.trimEnd()
                    }
                }
                ShellExecutionResult(command, 0, out, "", elapsed())
            }
            command == "git log" -> {
                val commits = LocalGitEngine(projectDir).listCommits()
                val out = if (commits.isEmpty()) {
                    "No commits yet."
                } else {
                    commits.joinToString("\n") { c ->
                        "${c.shortHash} (${c.branch}) ${c.message} — ${c.authorName} <${c.authorEmail}>"
                    }
                }
                ShellExecutionResult(command, 0, out, "", elapsed())
            }
            command == "git branch" -> {
                val status = LocalGitEngine(projectDir).getStatusSummary()
                val out = status.branches.joinToString("\n") { b ->
                    if (b == status.branch) "* $b" else "  $b"
                }
                ShellExecutionResult(command, 0, out, "", elapsed())
            }
            else -> null
        }
    }
}
