package com.buddyapps.ondarafm

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver.PendingResult
import android.content.Context
import android.content.Intent
import android.content.BroadcastReceiver
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import org.json.JSONObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

private data class GitHubRelease(val tag: String, val url: String)

internal object GitHubUpdates {
    const val ACTION_CHECK = "com.buddyapps.ondarafm.CHECK_GITHUB_UPDATE"
    private const val CHANNEL_ID = "github_updates"
    private const val NOTIFICATION_ID = 14014
    private const val PREFS = "github_updates"
    private const val LAST_CHECK = "last_check"
    private const val NOTIFIED_TAG = "notified_tag"
    private const val CHECK_INTERVAL_MS = 12 * 60 * 60 * 1000L
    private const val REPEAT_INTERVAL_MS = 24 * 60 * 60 * 1000L
    private val checking = AtomicBoolean(false)

    val repository: String get() = BuildConfig.GITHUB_REPOSITORY
    val releasesUrl: String get() = "https://github.com/$repository/releases"

    fun schedule(context: Context) {
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, GitHubUpdateReceiver::class.java).setAction(ACTION_CHECK)
        val pending = PendingIntent.getBroadcast(
            context, 14014, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        alarm.setInexactRepeating(
            AlarmManager.ELAPSED_REALTIME,
            SystemClock.elapsedRealtime() + REPEAT_INTERVAL_MS,
            REPEAT_INTERVAL_MS,
            pending,
        )
    }

    fun checkIfDue(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (System.currentTimeMillis() - prefs.getLong(LAST_CHECK, 0L) >= CHECK_INTERVAL_MS) {
            checkNow(context)
        }
    }

    fun checkNow(context: Context) {
        val app = context.applicationContext
        if (!checking.compareAndSet(false, true)) return
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                checkAndNotify(app)
            } finally {
                checking.set(false)
            }
        }
    }

    internal suspend fun checkAndNotify(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val release = runCatching { latestRelease() }.getOrNull()
        prefs.edit().putLong(LAST_CHECK, System.currentTimeMillis()).apply()
        if (release == null || !isNewer(release.tag, BuildConfig.VERSION_NAME)) return
        if (prefs.getString(NOTIFIED_TAG, null) == release.tag) return
        if (notifyUpdate(context, release)) prefs.edit().putString(NOTIFIED_TAG, release.tag).apply()
    }

    private fun latestRelease(): GitHubRelease {
        val connection = (URL("https://api.github.com/repos/$repository/releases/latest").openConnection()
            as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 7_000
            readTimeout = 7_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "OndaraFM/${BuildConfig.VERSION_NAME}")
        }
        return try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) error("GitHub HTTP ${connection.responseCode}")
            val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            GitHubRelease(
                tag = json.optString("tag_name").ifBlank { json.optString("name") },
                url = json.optString("html_url").ifBlank { releasesUrl },
            )
        } finally {
            connection.disconnect()
        }
    }

    private fun isNewer(remote: String, current: String): Boolean {
        val r = versionParts(remote) ?: return false
        val c = versionParts(current) ?: return false
        for (index in 0..2) {
            if (r[index] != c[index]) return r[index] > c[index]
        }
        return false
    }

    private fun versionParts(value: String): List<Int>? {
        val match = Regex("(?:^|[^0-9])(\\d+)(?:\\.(\\d+))?(?:\\.(\\d+))?").find(value) ?: return null
        return listOf(1, 2, 3).map { match.groupValues[it].toIntOrNull() ?: 0 }
    }

    private fun notifyUpdate(context: Context, release: GitHubRelease): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(NotificationChannel(
                CHANNEL_ID, context.getString(R.string.updates), NotificationManager.IMPORTANCE_DEFAULT,
            ).apply { description = context.getString(R.string.updates_source, repository) })
        }
        val open = PendingIntent.getActivity(
            context, NOTIFICATION_ID,
            Intent(Intent.ACTION_VIEW, Uri.parse(release.url)),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_radio)
            .setContentTitle(context.getString(R.string.update_notification_title))
            .setContentText(context.getString(R.string.update_notification_text, release.tag))
            .setStyle(Notification.BigTextStyle().bigText(context.getString(R.string.update_notification_text, release.tag)))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()
        manager.notify(NOTIFICATION_ID, notification)
        return true
    }
}

class GitHubUpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        GitHubUpdates.schedule(context)
        val pending: PendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                GitHubUpdates.checkAndNotify(context.applicationContext)
            } finally {
                pending.finish()
            }
        }
    }
}
