package com.buddyapps.ondarafm

import org.junit.Assert.*
import org.junit.Test

class CrashReportPolicyTest {
    private val event = 1_700_000_000_000L
    private fun capture(error: Throwable = IllegalStateException("private")) =
        CrashReportPolicy.capture(event, "0.4.20", 29, 36, error)

    @Test fun capturesOnlyBoundedTechnicalFields() {
        val error = IllegalStateException("SECRET user note", IllegalArgumentException("SECRET cause"))
        error.stackTrace = arrayOf(
            StackTraceElement("com.buddyapps.ondarafm.RadioModel", "probe", "/private/family.wav", 129),
            StackTraceElement("external.user.Name", "unknown", "SECRET_file", 2),
            StackTraceElement("android.app.Activity", "onCreate", "SECRET_file", 5),
            StackTraceElement("com.buddyapps.ondarafm.RadioModel", "PRIVATE TEXT", null, 2)
        )
        val snapshot = capture(error)
        assertEquals("java.lang.IllegalStateException", snapshot.kind)
        assertEquals(2, snapshot.frames.size)
        val raw = CrashReportPolicy.encode(snapshot)
        val report = CrashReportPolicy.report(snapshot, "es.koalasan.ondarafm", "current", 31, 35)
        assertFalse(raw.contains("SECRET"))
        assertFalse(raw.contains("family.wav"))
        assertFalse(report.contains("SECRET"))
        assertFalse(report.contains("PRIVATE TEXT"))
        assertFalse(report.contains("external.user"))
        assertFalse(report.contains(event.toString()))
        assertTrue(report.contains("RadioModel#probe:129"))
        assertTrue(report.contains("0.4.20 (29)"))
        assertTrue(report.contains("Android API: 36"))
    }

    @Test fun boundsTraceAndCanonicalRoundTrip() {
        val error = IllegalStateException()
        error.stackTrace = Array(80) {
            StackTraceElement("com.buddyapps.ondarafm.RadioModel", "probe", "RadioModel.kt", it)
        }
        val snapshot = capture(error)
        assertEquals(CrashReportPolicy.MAX_FRAMES, snapshot.frames.size)
        assertEquals(snapshot, CrashReportPolicy.decode(CrashReportPolicy.encode(snapshot)))
    }

    @Test fun corruptStoredContentIsNotForwarded() {
        val raw = CrashReportPolicy.encode(capture())
        assertNull(CrashReportPolicy.decode("secret"))
        assertNull(CrashReportPolicy.decode(raw.replace("0.4.20", "user@example.test")))
        assertNull(CrashReportPolicy.decode(raw + "external.user.Name|probe|1\n"))
        assertNull(CrashReportPolicy.decode(raw + "android.app.Activity|extra|-5\n"))
        assertNull(CrashReportPolicy.decode("x".repeat(4097)))
        assertNull(CrashReportPolicy.decode(raw.replace("java.lang.IllegalStateException", "not-a-class")))
    }

    @Test fun reviewAndLaterOnlySuppressTheirEvent() {
        val one = capture()
        assertTrue(CrashReportPolicy.shouldPrompt(one, 0, 0, true))
        assertFalse(CrashReportPolicy.shouldPrompt(one, event, 0, true))
        assertFalse(CrashReportPolicy.shouldPrompt(one, 0, event, true))
        assertTrue(CrashReportPolicy.shouldPrompt(one.copy(event = event + 1), event, event, true))
        assertFalse(CrashReportPolicy.shouldPrompt(null, 0, 0, true))
    }

    @Test fun noPromptWhenCarOrPlaybackGuardIsClosed() {
        assertFalse(CrashReportPolicy.shouldPrompt(capture(), 0, 0, false))
    }

    @Test fun expiredFutureAndManuallyCreatedReports() {
        val snapshot = capture()
        assertTrue(CrashReportPolicy.retained(snapshot, event))
        assertTrue(CrashReportPolicy.retained(snapshot, event + 7L * 24 * 60 * 60 * 1000))
        assertFalse(CrashReportPolicy.retained(snapshot, event + 7L * 24 * 60 * 60 * 1000 + 1))
        assertFalse(CrashReportPolicy.retained(snapshot, event - 1))
        val report = CrashReportPolicy.report(null, "es.koalasan.ondarafm", "0.4.20", 29, 36)
        assertTrue(report.contains("0.4.20 (29)"))
        assertFalse(report.contains("Crash:"))
    }
}
