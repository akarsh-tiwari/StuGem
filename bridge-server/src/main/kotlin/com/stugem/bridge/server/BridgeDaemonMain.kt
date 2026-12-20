package com.stugem.bridge.server

import com.stugem.workspace.WorkspaceManager
import java.io.File

/**
 * Optional standalone JVM entry point for running the StuGem localhost bridge daemon
 * outside the Android app process (e.g., local desktop diagnostics or CI tests).
 */
fun main(args: Array<String>) {
    val port = args.firstOrNull()?.toIntOrNull() ?: 8765
    val workspaceDir = File(System.getProperty("user.home"), ".stugem/workspaces")
    val manager = WorkspaceManager(workspaceDir)
    val server = LocalBridgeServer(workspaceManager = manager)
    val bound = server.start(port)
    println("StuGem Local Bridge Server v${WorkspaceManager.STUGEM_VERSION} listening on http://127.0.0.1:$bound")
    println("CLI supervisor: disabled (hybrid browser workflow only)")
    Thread.currentThread().join()
}
