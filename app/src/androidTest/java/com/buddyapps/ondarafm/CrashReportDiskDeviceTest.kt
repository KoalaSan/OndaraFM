package com.buddyapps.ondarafm

import android.content.Context
import android.os.Build
import android.os.Process
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/**
 * These methods are intentionally run as separate instrumentation invocations with an app force-stop
 * between them. The second test reads the actual SharedPreferences XML, not the process cache.
 */
@RunWith(AndroidJUnit4::class)
class CrashReportDiskDeviceTest {
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val fixture get() = context.getSharedPreferences("ondara_crash_v1", Context.MODE_PRIVATE)
    private val meta get() = context.getSharedPreferences("crash_qa_meta", Context.MODE_PRIVATE)

    @Test fun writeLegacyNewlineRecordToDisk() {
        val error = IllegalStateException("PRIVATE_SYNTHETIC_MESSAGE")
        error.stackTrace = Array(8) {
            StackTraceElement("com.buddyapps.ondarafm.RadioModel", "probe", "/private/test.wav", it)
        }
        val snapshot = CrashReportPolicy.capture(System.currentTimeMillis(), BuildConfig.VERSION_NAME,
            BuildConfig.VERSION_CODE, Build.VERSION.SDK_INT, error)
        assertTrue(fixture.edit().clear().putString("last_crash", CrashReportPolicy.encode(snapshot) + "\n    ").commit())
        assertTrue(meta.edit().clear().putInt("writer_pid", Process.myPid()).putLong("event", snapshot.event).commit())
    }

    @Test fun readLegacyRecordAfterProcessRestart() {
        val writer = meta.getInt("writer_pid", 0)
        val event = meta.getLong("event", 0L)
        assertTrue("writer process must have run", writer > 0 && event > 0L)
        assertNotEquals("must read from a different process", writer, Process.myPid())
        try {
            val snapshot = requireNotNull(CrashReports.read(context)) { "persisted crash disappeared on restart" }
            assertEquals(event, snapshot.event)
            assertEquals(8, snapshot.frames.size)
            assertTrue(CrashReportPolicy.shouldPrompt(snapshot, CrashReports.reviewed(context), 0L, true))
            val report = CrashReports.text(context, snapshot)
            assertFalse(report.contains("PRIVATE_SYNTHETIC_MESSAGE"))
            assertFalse(report.contains("/private/test.wav"))
            assertTrue(report.contains("RadioModel#probe"))
            CrashReports.discard(context, event)
            assertNull(CrashReports.read(context))
        } finally {
            fixture.edit().clear().commit()
            meta.edit().clear().commit()
        }
    }
}
