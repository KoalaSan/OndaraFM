package com.buddyapps.ondarafm

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/** Conservatively guard updates during startup, active radio/recording and car mode. */
internal object UpdateInterlock {
    @Volatile var carModeActive = false
    private val radioServices = AtomicInteger(0)
    private val startingUntil = AtomicLong(0L)
    fun startingRadio() { startingUntil.set(SystemClock.elapsedRealtime() + 30_000L) }
    fun serviceStarted() { radioServices.incrementAndGet(); startingUntil.set(0L) }
    fun finishedStarting() { startingUntil.set(0L) }
    fun serviceStopped() { radioServices.updateAndGet { (it - 1).coerceAtLeast(0) } }
    fun serviceActive() = radioServices.get() > 0
    fun startPending() = SystemClock.elapsedRealtime() < startingUntil.get()
    fun idle() = !carModeActive && !serviceActive() && !startPending()
}

/** GitHub-only, user-confirmed updater. Background checks never download or launch installers. */
internal object GitHubUpdates {
    const val ACTION_CHECK = BuildConfig.APPLICATION_ID + ".CHECK_GITHUB_UPDATE"
    const val ACTION_OPEN_UPDATES = BuildConfig.APPLICATION_ID + ".OPEN_GITHUB_UPDATE"
    private const val CHANNEL_ID = "github_updates"
    private const val NOTIFICATION_ID = 14014
    private const val PREFS = "github_updates"
    private const val LAST_CHECK = "last_verified_metadata_check"
    private const val NOTIFIED_TAG = "notified_version_code"
    private const val CHECK_INTERVAL_MS = 12 * 60 * 60 * 1000L
    private const val REPEAT_INTERVAL_MS = 24 * 60 * 60 * 1000L
    private val busy = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _available = MutableStateFlow<String?>(null)
    val available = _available.asStateFlow()
    private val _panel = MutableStateFlow<UpdatePanelState>(UpdatePanelState.Idle)
    val panel = _panel.asStateFlow()
    private val cancelDownload = AtomicReference<AtomicBoolean?>(null)
    val repository: String get() = UpdatePolicy.REPOSITORY

    fun schedule(context: Context) {
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, GitHubUpdateReceiver::class.java).setAction(ACTION_CHECK)
        val pending = PendingIntent.getBroadcast(context, NOTIFICATION_ID, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        alarm.setInexactRepeating(AlarmManager.ELAPSED_REALTIME,
            SystemClock.elapsedRealtime() + REPEAT_INTERVAL_MS, REPEAT_INTERVAL_MS, pending)
    }

    fun checkIfDue(context: Context, force: Boolean = false) {
        val app = context.applicationContext as OndaraApplication
        if (!app.canCheckUpdates()) return
        scope.launch { checkAndNotify(app, force) }
    }

    internal fun checkAndNotify(app: OndaraApplication, force: Boolean = false) {
        if (!app.canCheckUpdates() || !busy.compareAndSet(false, true)) return
        try {
            val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            val last = prefs.getLong(LAST_CHECK, 0L)
            if (!force && now >= last && now - last < CHECK_INTERVAL_MS) return
            val deadline = SystemClock.elapsedRealtime() + 8_000L
            val update = resolve(app, { app.canCheckUpdates() && SystemClock.elapsedRealtime() < deadline }, deadline)
            if (!app.canCheckUpdates()) return
            _available.value = update?.name
            if (_panel.value is UpdatePanelState.Idle || _panel.value is UpdatePanelState.Current || _panel.value is UpdatePanelState.Available) {
                _panel.value = update?.let { UpdatePanelState.Available(it) } ?: UpdatePanelState.Current
            }
            prefs.edit().putLong(LAST_CHECK, now).apply()
            if (update != null && prefs.getLong(NOTIFIED_TAG, -1) != update.code && notifyUpdate(app, update)) {
                prefs.edit().putLong(NOTIFIED_TAG, update.code).apply()
            }
        } catch (_: Exception) {
            // Offline/legacy release/malformed metadata never disrupts radio use.
        } finally { busy.set(false) }
    }

    fun checkNow(activity: MainActivity, safe: () -> Boolean) {
        if (!safe()) return
        if (!busy.compareAndSet(false, true)) {
            message(activity, safe, R.string.update_wait_title, R.string.update_wait_body)
            return
        }
        _panel.value = UpdatePanelState.Checking
        scope.launch {
            try {
                val update = resolve(activity.applicationContext, safe)
                if (safe()) {
                    _available.value = update?.name
                    activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                        .putLong(LAST_CHECK, System.currentTimeMillis()).apply()
                    _panel.value = update?.let { UpdatePanelState.Available(it) } ?: UpdatePanelState.Current
                } else _panel.value = UpdatePanelState.Idle
            } catch (_: Exception) {
                _panel.value = if (safe()) UpdatePanelState.CheckFailed else UpdatePanelState.Idle
            } finally { busy.set(false) }
        }
    }

    fun cancel() { cancelDownload.get()?.set(true) }

    private fun open(url: URL, safe: () -> Boolean, deadline: Long? = null): HttpURLConnection {
        var next = url
        repeat(6) {
            require(safe() && UpdatePolicy.allowedUrl(next))
            val c = next.openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            val timeout = deadline?.let { (it - SystemClock.elapsedRealtime()).coerceIn(1L, 3_000L).toInt() } ?: 7_000
            c.connectTimeout = timeout
            c.readTimeout = timeout
            c.setRequestProperty("User-Agent", "OndaraFM/${BuildConfig.VERSION_NAME}")
            val status = c.responseCode
            if (status in setOf(301, 302, 303, 307, 308)) {
                val location = c.getHeaderField("Location") ?: error("Missing redirect")
                c.disconnect()
                next = URL(next, location)
            } else return c
        }
        error("Too many redirects")
    }

    private fun readBytes(url: String, max: Long, safe: () -> Boolean, missingAllowed: Boolean = false, deadline: Long? = null): ByteArray? {
        val c = open(URL(url), safe, deadline)
        try {
            if (missingAllowed && c.responseCode == 404) return null
            require(c.responseCode == 200)
            return c.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var n: Int
                while (input.read(buffer).also { n = it } != -1) {
                    require(safe() && out.size().toLong() + n <= max)
                    out.write(buffer, 0, n)
                }
                out.toByteArray()
            }
        } finally { c.disconnect() }
    }

    private fun parseRelease(json: JSONObject): UpdatePolicy.Release {
        val assets = json.getJSONArray("assets")
        return UpdatePolicy.Release(json.getString("tag_name"), json.optBoolean("draft"), json.optBoolean("prerelease"),
            (0 until assets.length()).map { i ->
                val a = assets.getJSONObject(i)
                UpdatePolicy.Asset(a.getString("name"), a.optString("state"), a.getString("browser_download_url"),
                    a.getLong("size"), if (a.has("digest") && !a.isNull("digest")) a.getString("digest") else null)
            }, json.optString("body").take(6000))
    }

    private fun resolve(context: Context, safe: () -> Boolean, deadline: Long? = null): UpdatePolicy.Update? {
        val bytes = readBytes("https://api.github.com/repos/${UpdatePolicy.REPOSITORY}/releases/latest", 1024 * 1024L, safe, true, deadline) ?: return null
        val release = parseRelease(JSONObject(String(bytes, Charsets.UTF_8)))
        val manifest = UpdatePolicy.manifest(release) ?: return null
        val metadataBytes = readBytes(manifest.url, UpdatePolicy.MANIFEST_LIMIT, safe, deadline = deadline) ?: return null
        require(metadataBytes.size.toLong() == manifest.size && UpdatePolicy.matchesDigest(hex(MessageDigest.getInstance("SHA-256").digest(metadataBytes)), manifest.digest))
        val metadataJson = JSONObject(String(metadataBytes, Charsets.UTF_8))
        val code = metadataJson.get("versionCode")
        require(code is Int || code is Long)
        val metadata = UpdatePolicy.Metadata(metadataJson.getString("packageName"), (code as Number).toLong(),
            metadataJson.getString("versionName"), metadataJson.getString("apkName"), metadataJson.getString("sha256"))
        return UpdatePolicy.resolve(release, metadata, context.packageName, installed(context).longVersionCode)
    }

    private fun apkFile(context: Context, update: UpdatePolicy.Update): File =
        File(File(context.cacheDir, "suite-updates"), "ondara-update-${update.code}.apk")

    fun download(activity: MainActivity, update: UpdatePolicy.Update, safe: () -> Boolean) {
        if (!safe() || !busy.compareAndSet(false, true)) return
        val cancelled = AtomicBoolean(false)
        cancelDownload.set(cancelled)
        val active = { safe() && !cancelled.get() }
        _panel.value = UpdatePanelState.Downloading(update, 0)
        scope.launch {
            val directory = File(activity.cacheDir, "suite-updates").apply { mkdirs() }
            val apk = apkFile(activity, update)
            val pending = File(directory, "ondara-update-${update.code}.part")
            try {
                directory.listFiles()?.filter { it.name != apk.name && it.name != pending.name }?.forEach { it.delete() }
                require(active())
                if (!apk.isFile || apk.length() != update.size || sha(apk) != update.sha) {
                    apk.delete(); pending.delete()
                    val c = open(URL(update.url), active)
                    try {
                        require(c.responseCode == 200)
                        c.inputStream.use { input -> pending.outputStream().use { out ->
                            val buffer = ByteArray(64 * 1024)
                            var total = 0L
                            var lastProgress = 0L
                            var n: Int
                            while (input.read(buffer).also { n = it } != -1) {
                                total += n
                                require(active() && total <= update.size && total <= UpdatePolicy.APK_LIMIT)
                                out.write(buffer, 0, n)
                                val now = SystemClock.elapsedRealtime()
                                if (now - lastProgress >= 120 || total == update.size) {
                                    _panel.value = UpdatePanelState.Downloading(update, total)
                                    lastProgress = now
                                }
                            }
                            require(total == update.size)
                        } }
                    } finally { c.disconnect() }
                    require(active())
                    _panel.value = UpdatePanelState.Verifying(update)
                    require(sha(pending) == update.sha && active() && pending.renameTo(apk))
                }
                require(active())
                _panel.value = UpdatePanelState.Verifying(update)
                verify(activity, apk, update)
                require(active())
                _panel.value = UpdatePanelState.Ready(update)
            } catch (_: Exception) {
                pending.delete(); apk.delete()
                _panel.value = if (active()) UpdatePanelState.DownloadFailed(update) else UpdatePanelState.Cancelled(update)
            } finally {
                cancelDownload.compareAndSet(cancelled, null)
                busy.set(false)
            }
        }
    }

    @Suppress("DEPRECATION") private fun installed(context: Context): PackageInfo =
        context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
    private fun signers(info: PackageInfo): Set<String> = info.signingInfo?.apkContentsSigners
        ?.map { hex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray())) }?.toSet().orEmpty()
    @Suppress("DEPRECATION") private fun verify(context: Context, apk: File, update: UpdatePolicy.Update) {
        require(apk.isFile && apk.length() == update.size && sha(apk) == update.sha)
        val current = installed(context)
        val archive = context.packageManager.getPackageArchiveInfo(apk.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES) ?: error("Invalid APK")
        require(archive.packageName == UpdatePolicy.PACKAGE && archive.packageName == context.packageName &&
            archive.longVersionCode == update.code && archive.longVersionCode > current.longVersionCode && archive.versionName == update.name)
        val info = archive.applicationInfo ?: error("No application manifest")
        require(info.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0)
        val currentSigners = signers(current)
        require(currentSigners.isNotEmpty() && signers(archive) == currentSigners)
    }
    private fun sha(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            var n: Int
            while (input.read(buffer).also { n = it } != -1) md.update(buffer, 0, n)
        }
        return hex(md.digest())
    }
    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }

    fun install(activity: MainActivity, update: UpdatePolicy.Update, safe: () -> Boolean) {
        val apk = apkFile(activity, update)
        if (!safe()) return
        if (!activity.packageManager.canRequestPackageInstalls()) {
            guardedDialog(activity, safe, AlertDialog.Builder(activity).setTitle(R.string.update_permission_title)
                .setMessage(R.string.update_permission_body).setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.update_open_settings) { _, _ ->
                    if (safe()) runCatching { activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}"))) }
                })
            return
        }
        // Re-hash and check signer again off main immediately before invoking Android's installer.
        if (!busy.compareAndSet(false, true)) return
        scope.launch {
            try {
                require(safe())
                _panel.value = UpdatePanelState.Verifying(update)
                verify(activity, apk, update)
                require(safe())
                _panel.value = UpdatePanelState.Ready(update)
                ui(activity, safe) {
                    try {
                        val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.suiteupdates", apk)
                        activity.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                    } catch (_: Exception) { _panel.value = UpdatePanelState.DownloadFailed(update) }
                }
            } catch (_: Exception) {
                _panel.value = if (safe()) UpdatePanelState.DownloadFailed(update) else UpdatePanelState.Cancelled(update)
            } finally { busy.set(false) }
        }
    }

    /** Dismiss any update dialog immediately when the user leaves safe idle settings. */
    private fun guardedDialog(a: Activity, safe: () -> Boolean, builder: AlertDialog.Builder, onUnsafe: () -> Unit = {}): AlertDialog? {
        if (!safe() || a.isFinishing || a.isDestroyed) return null
        val dialog = builder.create()
        val handler = Handler(Looper.getMainLooper())
        val watch = object : Runnable {
            override fun run() {
                if (!dialog.isShowing) return
                if (!safe() || a.isFinishing || a.isDestroyed) { onUnsafe(); dialog.dismiss() }
                else handler.postDelayed(this, 250)
            }
        }
        dialog.setOnDismissListener { handler.removeCallbacks(watch) }
        dialog.show()
        handler.post(watch)
        return dialog
    }
    private fun ui(a: Activity, safe: () -> Boolean, action: () -> Unit) = a.runOnUiThread {
        if (safe() && !a.isFinishing && !a.isDestroyed) action()
    }
    private fun message(a: Activity, safe: () -> Boolean, title: Int, body: Int) {
        guardedDialog(a, safe, AlertDialog.Builder(a).setTitle(title).setMessage(body).setPositiveButton(android.R.string.ok, null))
    }

    private fun notifyUpdate(context: Context, update: UpdatePolicy.Update): Boolean {
        if ((context.applicationContext as OndaraApplication).canCheckUpdates().not()) return false
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, context.getString(R.string.updates), NotificationManager.IMPORTANCE_LOW)
            .apply { description = context.getString(R.string.updates_source, repository) })
        val open = PendingIntent.getActivity(context, NOTIFICATION_ID,
            Intent(context, MainActivity::class.java).setAction(ACTION_OPEN_UPDATES)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        manager.notify(NOTIFICATION_ID, Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_radio).setContentTitle(context.getString(R.string.update_notification_title))
            .setContentText(context.getString(R.string.update_notification_text, update.name))
            .setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(true).build())
        return true
    }
}

class GitHubUpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        GitHubUpdates.schedule(context)
        // No service starts, installer or dialogue from a receiver.
        val app = context.applicationContext as OndaraApplication
        if (!app.canCheckUpdates()) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try { GitHubUpdates.checkAndNotify(app) } finally { pending.finish() }
        }
    }
}
