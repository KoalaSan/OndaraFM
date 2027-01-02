/* SPDX-License-Identifier: Apache-2.0 — KoalaSan Android suite diagnostic reports. */
package com.buddyapps.ondarafm

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import java.util.concurrent.atomic.AtomicBoolean

/** Local JVM/Kotlin uncaught-exception recovery. No network or personal data collected. */
internal object CrashReports {
    private const val PREFS = "ondara_crash_v1"
    private const val RECORD = "last_crash"
    private const val REVIEWED = "reviewed"
    private val installed = AtomicBoolean(false)
    private val writing = AtomicBoolean(false)

    fun install(context: Context) {
        if (!installed.compareAndSet(false, true)) return
        val previous = Thread.getDefaultUncaughtExceptionHandler() ?: return
        val prefs = runCatching { preferences(context) }.getOrNull() ?: return
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                // A simultaneous second crash must not recursively write or replace the first.
                if (writing.compareAndSet(false, true)) {
                    val snapshot = CrashReportPolicy.capture(System.currentTimeMillis(),
                        BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE, Build.VERSION.SDK_INT, error)
                    prefs.edit().putString(RECORD, CrashReportPolicy.encode(snapshot)).commit()
                }
            } catch (_: Throwable) {
                // Preserve Android's handling even if storage/diagnostic parsing fails.
            } finally {
                previous.uncaughtException(thread, error)
            }
        }
    }

    private fun preferences(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun read(context: Context): CrashReportPolicy.Snapshot? = runCatching {
        val prefs = preferences(context)
        val raw = prefs.getString(RECORD, null)
        val snapshot = CrashReportPolicy.decode(raw)
        if (snapshot != null && CrashReportPolicy.retained(snapshot, System.currentTimeMillis())) snapshot
        else {
            if (raw != null) prefs.edit().remove(RECORD).remove(REVIEWED).apply()
            null
        }
    }.getOrNull()

    fun reviewed(context: Context): Long =
        runCatching { preferences(context).getLong(REVIEWED, 0L) }.getOrDefault(0L)

    /** Only suppress the recovery prompt; keep the local report if the external draft was cancelled. */
    fun markReviewed(context: Context, event: Long) {
        runCatching { preferences(context).edit().putLong(REVIEWED, event).apply() }
    }

    fun discard(context: Context, event: Long) {
        runCatching {
            val prefs = preferences(context)
            if (CrashReportPolicy.decode(prefs.getString(RECORD, null))?.event == event)
                prefs.edit().remove(RECORD).remove(REVIEWED).apply()
        }
    }

    fun text(context: Context, snapshot: CrashReportPolicy.Snapshot?) =
        CrashReportPolicy.report(snapshot, context.packageName, BuildConfig.VERSION_NAME,
            BuildConfig.VERSION_CODE, Build.VERSION.SDK_INT)

    fun githubDraft(snapshot: CrashReportPolicy.Snapshot?, body: String): Intent {
        val title = "[Ondara FM ${snapshot?.version ?: BuildConfig.VERSION_NAME}] " +
            if (snapshot == null) "Informe / Report" else "Cierre inesperado / Crash"
        val uri = Uri.Builder().scheme("https").authority("github.com")
            .appendPath("KoalaSan").appendPath("OndaraFM").appendPath("issues").appendPath("new")
            .appendQueryParameter("title", title).appendQueryParameter("body", body).build()
        return Intent(Intent.ACTION_VIEW, uri)
    }

    fun share(body: String): Intent =
        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, body)
}
