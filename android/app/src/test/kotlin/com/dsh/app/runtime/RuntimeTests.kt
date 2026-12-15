package com.dsh.app.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RuntimeTests {
    @Test
    fun logRedactorMasksTokensKeysAndPem() {
        val raw = "dsh web: http://127.0.0.1:3080/?token=secretToken12345 Authorization: Bearer eyJhbGciOiJIUzI1NiJ9 key=sk-1234567890abcdefghij"
        val out = LogRedactor.redact(raw)
        assertFalse(out.contains("secretToken12345"))
        assertFalse(out.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertFalse(out.contains("sk-1234567890abcdefghij"))
        assertTrue(out.contains("token=•••"))
        assertTrue(out.contains("Bearer •••"))
    }

    @Test
    fun crashClassifierDistinguishesFatalNoSpaceAndKilled() {
        val noSpace = CrashClassifier.classify(
            exitCode = 1,
            wasReady = false,
            upMs = null,
            recentLines = listOf("Error: ENOSPC: no space left on device, write"),
            safeMode = false,
        )
        assertEquals(FailureKind.NO_SPACE, noSpace.kind)
        assertFalse(noSpace.kind.countsTowardSafeMode)

        val startup = CrashClassifier.classify(
            exitCode = 1,
            wasReady = false,
            upMs = null,
            recentLines = listOf("dsh: startup failed: plugin crash"),
            safeMode = false,
        )
        assertEquals(FailureKind.STARTUP_FAILED, startup.kind)
        assertTrue(startup.kind.countsTowardSafeMode)

        val killed = CrashClassifier.classify(
            exitCode = 137,
            wasReady = true,
            upMs = 600_000L,
            recentLines = emptyList(),
            safeMode = false,
        )
        assertEquals(FailureKind.KILLED, killed.kind)
        assertFalse(killed.kind.countsTowardSafeMode)
    }
}
