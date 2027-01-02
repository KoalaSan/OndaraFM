package com.buddyapps.ondarafm

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CrashReportsDeviceTest {
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun savedReportCanBeReviewedOrDiscardedWithoutSendingData() {
        val store = context.getSharedPreferences("ondara_crash_v1", Context.MODE_PRIVATE)
        val snapshot = CrashReportPolicy.capture(System.currentTimeMillis(), BuildConfig.VERSION_NAME,
            BuildConfig.VERSION_CODE, Build.VERSION.SDK_INT, IllegalStateException("PRIVATE_TEST"))
        try {
            store.edit().clear().putString("last_crash", CrashReportPolicy.encode(snapshot)).commit()
            val recovered = CrashReports.read(context)
            assertEquals(snapshot, recovered)
            assertTrue(CrashReportPolicy.shouldPrompt(recovered, CrashReports.reviewed(context), 0L, true))
            CrashReports.markReviewed(context, snapshot.event)
            assertFalse(CrashReportPolicy.shouldPrompt(CrashReports.read(context), CrashReports.reviewed(context), 0L, true))
            assertEquals(snapshot, CrashReports.read(context))
            val report = CrashReports.text(context, recovered)
            assertFalse(report.contains("PRIVATE_TEST"))
            val draft = CrashReports.githubDraft(recovered, report)
            assertEquals(Intent.ACTION_VIEW, draft.action)
            assertEquals("https", draft.data?.scheme)
            assertEquals("github.com", draft.data?.host)
            assertEquals("/KoalaSan/OndaraFM/issues/new", draft.data?.path)
            assertEquals(report, draft.data?.getQueryParameter("body"))
            assertEquals(report, CrashReports.share(report).getStringExtra(Intent.EXTRA_TEXT))
            CrashReports.discard(context, snapshot.event)
            assertNull(CrashReports.read(context))
        } finally { store.edit().clear().commit() }
    }

    @Test fun corruptPreferencesNeverBecomeReportText() {
        val store = context.getSharedPreferences("ondara_crash_v1", Context.MODE_PRIVATE)
        try {
            store.edit().clear().putString("last_crash", "PRIVATE_TEST").commit()
            assertNull(CrashReports.read(context))
            assertFalse(CrashReports.text(context, CrashReports.read(context)).contains("PRIVATE_TEST"))
        } finally { store.edit().clear().commit() }
    }
}
