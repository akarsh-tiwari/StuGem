package com.stugem.workspace

import java.io.File
import java.io.IOException

class WorkspaceManager(
    val workspacesRoot: File
) {
    companion object {
        const val META_DIR = ".stugem-meta"
        const val STUGEM_VERSION = "0.1.0"
        const val STUGEM_VERSION_CODE = 1
    }

    init {
        if (!workspacesRoot.exists()) {
            workspacesRoot.mkdirs()
        }
    }

    fun resolveProjectDir(projectId: String): File {
        val sanitized = sanitizeProjectId(projectId)
        val candidate = File(workspacesRoot, sanitized).canonicalFile
        val rootCanonical = workspacesRoot.canonicalFile
        if (candidate.path != rootCanonical.path &&
            !candidate.path.startsWith(rootCanonical.path + File.separator)
        ) {
            throw SecurityException("Project path escapes workspace root: $projectId")
        }
        return candidate
    }

    fun resolveSafePath(projectDir: File, relativePath: String): File {
        val normalized = relativePath.trim().removePrefix("/")
        if (normalized.isEmpty()) {
            throw IllegalArgumentException("File path must not be empty")
        }
        if (normalized.contains("\u0000")) {
            throw SecurityException("Null byte in path")
        }
        val canonicalRoot = projectDir.canonicalFile
        val target = File(canonicalRoot, normalized).canonicalFile
        if (!target.path.startsWith(canonicalRoot.path + File.separator)) {
            throw SecurityException("Path traversal blocked: $relativePath")
        }
        val rel = target.path.removePrefix(canonicalRoot.path + File.separator)
        if (rel == META_DIR || rel.startsWith("$META_DIR${File.separator}")) {
            throw SecurityException("Direct access to internal metadata directory is forbidden")
        }
        return target
    }

    fun listProjects(): List<WorkspaceProject> {
        val dirs = workspacesRoot.listFiles { f -> f.isDirectory && !f.name.startsWith(".") }
            ?.sortedBy { it.name.lowercase() }
            ?: emptyList()
        return dirs.map { dir ->
            val type = if (File(dir, "app/build.gradle.kts").exists() ||
                File(dir, "build.gradle.kts").exists()
            ) {
                ProjectScaffoldType.ANDROID_COMPOSE
            } else {
                ProjectScaffoldType.WEB_APP
            }
            val gitEngine = LocalGitEngine(dir)
            val status = gitEngine.getStatusSummary()
            WorkspaceProject(
                id = dir.name,
                name = dir.name,
                type = type,
                rootPath = dir.absolutePath,
                branch = status.branch,
                remoteOwner = status.remoteOwner,
                remoteRepo = status.remoteRepo,
                createdAtEpochMs = dir.lastModified()
            )
        }
    }

    fun createProject(
        name: String,
        type: ProjectScaffoldType,
        authorName: String = "StuGem Developer",
        authorEmail: String = "developer@example.local"
    ): WorkspaceProject {
        val id = sanitizeProjectId(name)
        val projectDir = resolveProjectDir(id)
        if (!projectDir.exists()) {
            projectDir.mkdirs()
        }
        ProjectScaffolder.scaffoldProject(projectDir, id, name.ifBlank { id }, type)
        val gitEngine = LocalGitEngine(projectDir)
        gitEngine.ensureInitialized(id)
        gitEngine.stageAll()
        gitEngine.commit(
            message = "Initial $name scaffold (v$STUGEM_VERSION)",
            authorName = authorName,
            authorEmail = authorEmail
        )
        CheckpointEngine(projectDir).createSnapshot("Initial project scaffold")
        return WorkspaceProject(
            id = id,
            name = id,
            type = type,
            rootPath = projectDir.absolutePath,
            branch = "main",
            remoteRepo = id,
            createdAtEpochMs = System.currentTimeMillis()
        )
    }

    fun deleteProject(projectId: String): Boolean {
        val dir = resolveProjectDir(projectId)
        return if (dir.exists()) dir.deleteRecursively() else false
    }

    fun listFileTree(projectDir: File): List<WorkspaceFileEntry> {
        if (!projectDir.exists()) return emptyList()
        val results = mutableListOf<WorkspaceFileEntry>()
        val canonicalRoot = projectDir.canonicalFile

        fun walk(current: File, depth: Int) {
            val children = current.listFiles()
                ?.filter { it.name != META_DIR && it.name != ".git" }
                ?.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() })
                ?: return

            for (child in children) {
                val rel = child.canonicalFile.path
                    .removePrefix(canonicalRoot.path + File.separator)
                    .replace(File.separatorChar, '/')
                results += WorkspaceFileEntry(
                    relativePath = rel,
                    name = child.name,
                    isDirectory = child.isDirectory,
                    sizeBytes = if (child.isFile) child.length() else 0L,
                    depth = depth,
                    lastModifiedMs = child.lastModified()
                )
                if (child.isDirectory) {
                    walk(child, depth + 1)
                }
            }
        }

        walk(canonicalRoot, 0)
        return results
    }

    fun readFile(projectDir: File, relativePath: String): String {
        val file = resolveSafePath(projectDir, relativePath)
        if (!file.exists() || !file.isFile) {
            throw IOException("File not found: $relativePath")
        }
        return file.readText(Charsets.UTF_8)
    }

    fun writeFile(projectDir: File, relativePath: String, content: String): FileDiff {
        val file = resolveSafePath(projectDir, relativePath)
        val existed = file.exists() && file.isFile
        val oldContent = if (existed) file.readText(Charsets.UTF_8) else ""
        file.parentFile?.mkdirs()
        file.writeText(content, Charsets.UTF_8)
        return DiffCalculator.computeDiff(
            path = relativePath.trim().removePrefix("/"),
            oldContent = if (existed) oldContent else null,
            newContent = content
        )
    }

    fun createDirectory(projectDir: File, relativePath: String): Boolean {
        val dir = resolveSafePath(projectDir, relativePath)
        return dir.mkdirs()
    }

    fun renamePath(projectDir: File, oldRelativePath: String, newRelativePath: String): Boolean {
        val source = resolveSafePath(projectDir, oldRelativePath)
        val target = resolveSafePath(projectDir, newRelativePath)
        if (!source.exists()) {
            throw IOException("Source path does not exist: $oldRelativePath")
        }
        target.parentFile?.mkdirs()
        return source.renameTo(target)
    }

    fun deletePath(projectDir: File, relativePath: String): FileDiff? {
        val target = resolveSafePath(projectDir, relativePath)
        if (!target.exists()) return null
        val diff = if (target.isFile) {
            DiffCalculator.computeDiff(
                path = relativePath.trim().removePrefix("/"),
                oldContent = target.readText(Charsets.UTF_8),
                newContent = null
            )
        } else {
            null
        }
        if (target.isDirectory) {
            target.deleteRecursively()
        } else {
            target.delete()
        }
        return diff
    }

    fun listAllProjectFiles(projectDir: File): Map<String, String> {
        val canonicalRoot = projectDir.canonicalFile
        val output = linkedMapOf<String, String>()
        if (!canonicalRoot.exists()) return output
        canonicalRoot.walkTopDown()
            .onEnter { dir -> dir.name != META_DIR && dir.name != ".git" }
            .filter { it.isFile }
            .sortedBy { it.path }
            .forEach { file ->
                val rel = file.canonicalFile.path
                    .removePrefix(canonicalRoot.path + File.separator)
                    .replace(File.separatorChar, '/')
                output[rel] = file.readText(Charsets.UTF_8)
            }
        return output
    }

    /**
     * Parses multi-file outputs pasted from AI Studio (supporting `--- path/to/file ---`,
     * `### path/to/file`, `**path/to/file**`, or `// FILE: path/to/file` before fenced blocks),
     * creates an automatic pre-import checkpoint, writes all files, and returns structured diffs.
     */
    fun importCodePayload(
        projectDir: File,
        rawPayload: String,
        fallbackPath: String = "imported/Snippet.kt",
        checkpointLabel: String = "Before code import"
    ): ImportedFileResult {
        val checkpoint = CheckpointEngine(projectDir).createSnapshot(checkpointLabel)
        val parsedFiles = parseCodeBlocks(rawPayload, fallbackPath)
        val diffs = parsedFiles.map { (path, content) ->
            writeFile(projectDir, path, content)
        }
        return ImportedFileResult(diffs = diffs, checkpoint = checkpoint)
    }

    fun parseCodeBlocks(rawPayload: String, fallbackPath: String): List<Pair<String, String>> {
        val results = mutableListOf<Pair<String, String>>()
        val headerFenceRegex = Regex(
            pattern = """(?m)^(?:#{1,4}\s+|---\s+|\*\*|File:\s*|Path:\s*)?`?([A-Za-z0-9_.\-/]+\.[A-Za-z0-9]+)`?(?:\s*---|\*\*)?\s*\n```[a-zA-Z0-9_-]*\n([\s\S]*?)```""",
            options = setOf(RegexOption.MULTILINE)
        )
        headerFenceRegex.findAll(rawPayload).forEach { match ->
            val path = match.groupValues[1].trim().removePrefix("/")
            val content = match.groupValues[2].trimEnd('\r')
            if (path.isNotBlank() && !path.contains("..")) {
                results += path to content
            }
        }
        if (results.isNotEmpty()) return results

        val inlineCommentFenceRegex = Regex(
            pattern = """```[a-zA-Z0-9_-]*\n(?://|#|<!--)\s*(?:file|path):\s*([A-Za-z0-9_.\-/]+\.[A-Za-z0-9]+)\s*(?:-->)?\n([\s\S]*?)```""",
            options = setOf(RegexOption.IGNORE_CASE)
        )
        inlineCommentFenceRegex.findAll(rawPayload).forEach { match ->
            val path = match.groupValues[1].trim().removePrefix("/")
            val content = match.groupValues[2].trimEnd('\r')
            if (path.isNotBlank() && !path.contains("..")) {
                results += path to content
            }
        }
        if (results.isNotEmpty()) return results

        val genericFence = Regex("""```[a-zA-Z0-9_-]*\n([\s\S]*?)```""").find(rawPayload)
        val finalContent = genericFence?.groupValues?.get(1) ?: rawPayload
        return listOf(fallbackPath.trim().removePrefix("/") to finalContent)
    }

    fun sanitizeProjectId(name: String): String {
        val cleaned = name.trim()
            .lowercase()
            .replace(Regex("[^a-z0-9_-]+"), "-")
            .trim('-')
        return cleaned.ifEmpty { "stugem-project" }
    }
}

object DiffCalculator {
    fun computeDiff(path: String, oldContent: String?, newContent: String?): FileDiff {
        val changeType = when {
            oldContent == null -> DiffChangeType.CREATED
            newContent == null -> DiffChangeType.DELETED
            else -> DiffChangeType.MODIFIED
        }

        val oldLines = oldContent?.split("\n") ?: emptyList()
        val newLines = newContent?.split("\n") ?: emptyList()

        if (changeType == DiffChangeType.CREATED) {
            val lines = newLines.mapIndexed { idx, line ->
                DiffLine(DiffLineType.ADDED, null, idx + 1, line)
            }
            return FileDiff(path, changeType, lines.size, 0, lines)
        }

        if (changeType == DiffChangeType.DELETED) {
            val lines = oldLines.mapIndexed { idx, line ->
                DiffLine(DiffLineType.REMOVED, idx + 1, null, line)
            }
            return FileDiff(path, changeType, 0, lines.size, lines)
        }

        // LCS-based unified diff for crisp, accurate line-by-line additions & removals
        val m = oldLines.size
        val n = newLines.size
        // Guard against huge files by falling back to simple comparison above 600 lines
        if (m * n > 360_000) {
            val diffLines = mutableListOf<DiffLine>()
            val maxLen = maxOf(m, n)
            var added = 0
            var removed = 0
            for (i in 0 until maxLen) {
                val o = oldLines.getOrNull(i)
                val nw = newLines.getOrNull(i)
                if (o == nw && o != null) {
                    diffLines += DiffLine(DiffLineType.CONTEXT, i + 1, i + 1, o)
                } else {
                    if (o != null) {
                        diffLines += DiffLine(DiffLineType.REMOVED, i + 1, null, o)
                        removed++
                    }
                    if (nw != null) {
                        diffLines += DiffLine(DiffLineType.ADDED, null, i + 1, nw)
                        added++
                    }
                }
            }
            return FileDiff(path, changeType, added, removed, diffLines)
        }

        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in m - 1 downTo 0) {
            for (j in n - 1 downTo 0) {
                dp[i][j] = if (oldLines[i] == newLines[j]) {
                    dp[i + 1][j + 1] + 1
                } else {
                    maxOf(dp[i + 1][j], dp[i][j + 1])
                }
            }
        }

        val diffLines = mutableListOf<DiffLine>()
        var i = 0
        var j = 0
        var added = 0
        var removed = 0
        while (i < m && j < n) {
            when {
                oldLines[i] == newLines[j] -> {
                    diffLines += DiffLine(DiffLineType.CONTEXT, i + 1, j + 1, oldLines[i])
                    i++
                    j++
                }
                dp[i + 1][j] >= dp[i][j + 1] -> {
                    diffLines += DiffLine(DiffLineType.REMOVED, i + 1, null, oldLines[i])
                    removed++
                    i++
                }
                else -> {
                    diffLines += DiffLine(DiffLineType.ADDED, null, j + 1, newLines[j])
                    added++
                    j++
                }
            }
        }
        while (i < m) {
            diffLines += DiffLine(DiffLineType.REMOVED, i + 1, null, oldLines[i])
            removed++
            i++
        }
        while (j < n) {
            diffLines += DiffLine(DiffLineType.ADDED, null, j + 1, newLines[j])
            added++
            j++
        }

        return FileDiff(path, changeType, added, removed, diffLines)
    }
}
