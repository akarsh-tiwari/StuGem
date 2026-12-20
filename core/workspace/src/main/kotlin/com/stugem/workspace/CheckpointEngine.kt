package com.stugem.workspace

import java.io.File
import java.util.UUID

/**
 * Automatic workspace snapshot/restore engine.
 * Captures the complete non-metadata workspace tree before every turn or import
 * so 1-tap "Restore Last Checkpoint" reliably reverses creations, edits, and deletions.
 */
class CheckpointEngine(
    private val projectDir: File
) {
    private val checkpointsRoot: File
        get() = File(projectDir, "${WorkspaceManager.META_DIR}/checkpoints").apply { mkdirs() }

    private val indexFile: File
        get() = File(checkpointsRoot, "index.tsv")

    fun createSnapshot(label: String): CheckpointSnapshot {
        val id = "cp_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        val snapshotDir = File(checkpointsRoot, "$id/files").apply { mkdirs() }
        val canonicalRoot = projectDir.canonicalFile

        var fileCount = 0
        canonicalRoot.walkTopDown()
            .onEnter { dir -> dir.name != WorkspaceManager.META_DIR && dir.name != ".git" }
            .filter { it.isFile }
            .forEach { file ->
                val rel = file.canonicalFile.path
                    .removePrefix(canonicalRoot.path + File.separator)
                val dest = File(snapshotDir, rel)
                dest.parentFile?.mkdirs()
                file.copyTo(dest, overwrite = true)
                fileCount++
            }

        val now = System.currentTimeMillis()
        val safeLabel = label.replace("\t", " ").replace("\n", " ").trim().ifEmpty { "Snapshot" }
        val summary = "$fileCount files captured"
        indexFile.appendText("$id\t$now\t$fileCount\t$safeLabel\t$summary\n", Charsets.UTF_8)

        return CheckpointSnapshot(
            id = id,
            label = safeLabel,
            createdAtEpochMs = now,
            fileCount = fileCount,
            summary = summary
        )
    }

    fun listCheckpoints(): List<CheckpointSnapshot> {
        if (!indexFile.exists()) return emptyList()
        return indexFile.readLines(Charsets.UTF_8)
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val parts = line.split("\t")
                if (parts.size < 5) null
                else CheckpointSnapshot(
                    id = parts[0],
                    createdAtEpochMs = parts[1].toLongOrNull() ?: 0L,
                    fileCount = parts[2].toIntOrNull() ?: 0,
                    label = parts[3],
                    summary = parts[4]
                )
            }
            .reversed()
    }

    fun restoreLastCheckpoint(): CheckpointSnapshot? {
        val latest = listCheckpoints().firstOrNull() ?: return null
        restoreCheckpoint(latest.id)
        return latest
    }

    fun restoreCheckpoint(checkpointId: String): Boolean {
        val snapshotDir = File(checkpointsRoot, "$checkpointId/files")
        if (!snapshotDir.exists() || !snapshotDir.isDirectory) return false

        // Remove current workspace files while strictly preserving .stugem-meta
        projectDir.listFiles()?.forEach { child ->
            if (child.name != WorkspaceManager.META_DIR && child.name != ".git") {
                if (child.isDirectory) child.deleteRecursively() else child.delete()
            }
        }

        // Copy snapshot files back into project directory
        val canonicalSnap = snapshotDir.canonicalFile
        canonicalSnap.walkTopDown()
            .filter { it.isFile }
            .forEach { file ->
                val rel = file.canonicalFile.path
                    .removePrefix(canonicalSnap.path + File.separator)
                val dest = File(projectDir, rel)
                dest.parentFile?.mkdirs()
                file.copyTo(dest, overwrite = true)
            }
        return true
    }
}
