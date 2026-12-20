package com.stugem.bridge.client

import com.stugem.workspace.DiffChangeType
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class BridgeParsersTest {

    @Test
    fun `parses health and honest zero-antigravity quota telemetry`() {
        val healthJson = """
            {"status":"ok","version":"0.1.0","versionCode":1,"host":"127.0.0.1","port":8765,"cliSupervisorEnabled":false,"uptimeSeconds":12,"connectedAgentsCount":1}
        """.trimIndent()
        val health = BridgeParsers.parseHealth(healthJson)
        assertEquals("0.1.0", health.version)
        assertEquals(1, health.versionCode)
        assertEquals(false, health.cliSupervisorEnabled)

        val quotaJson = """
            {"promptsComposedCount":3,"importsAppliedCount":2,"commandsExecutedCount":4,"pushesCompletedCount":1,"antigravityQuotaUsed":0,"aiStudioNote":"Daily browser quota","sessionStartedEpochMs":1000}
        """.trimIndent()
        val quota = BridgeParsers.parseQuotaTelemetry(quotaJson)
        assertEquals(0, quota.antigravityQuotaUsed)
        assertEquals(3, quota.promptsComposedCount)
    }

    @Test
    fun `parses unified diff into structured FileDiff`() {
        val raw = """
            --- a/App.kt
            +++ b/App.kt
            @@ -1,2 +1,2 @@
             fun version() =
            -    "0.0.1"
            +    "0.1.0"
        """.trimIndent()
        val diffs = BridgeParsers.parseUnifiedDiff(raw)
        assertEquals(1, diffs.size)
        assertEquals("App.kt", diffs[0].path)
        assertEquals(DiffChangeType.MODIFIED, diffs[0].changeType)
        assertEquals(1, diffs[0].addedLines)
        assertEquals(1, diffs[0].removedLines)
    }

    @Test
    fun `bridge client rejects non-localhost host`() {
        try {
            BridgeHttpClient(host = "192.168.1.50", port = 8765, bearerTokenProvider = { "tok" })
            fail("Expected IllegalArgumentException for remote host")
        } catch (_: IllegalArgumentException) {
            // Expected
        }
    }
}
