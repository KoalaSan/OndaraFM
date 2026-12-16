package com.buddyapps.ondarafm

import android.annotation.SuppressLint
import android.app.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.IBinder
import android.os.Build
import com.buddyapps.ondarafm.radio.stationName
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.text.NumberFormat

fun frequencyLabel(kHz: Int): String = "${NumberFormat.getNumberInstance().apply {
    minimumFractionDigits = 1; maximumFractionDigits = 2
}.format(kHz / 1000.0)} MHz"

class RadioService : Service() {
    private val job = SupervisorJob()
    private val scope = CoroutineScope(job + Dispatchers.Main.immediate)
    private val model get() = (application as OndaraApplication).model
    private val audio get() = getSystemService(AudioManager::class.java)
    private lateinit var session: MediaSession
    private var started = false
    private var focusHeld = false
    private var foreground = false
    private val unplugAudio = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { model.usb.mute(true) }
    }
    private val focus by lazy {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener { change ->
                when (change) {
                    AudioManager.AUDIOFOCUS_LOSS -> stopSelf()
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK ->
                        model.usb.suspendAudio(true)
                    AudioManager.AUDIOFOCUS_GAIN -> model.usb.suspendAudio(false)
                }
            }.build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val noisy = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(unplugAudio, noisy, Context.RECEIVER_NOT_EXPORTED)
        else @Suppress("UnspecifiedRegisterReceiverFlag") registerReceiver(unplugAudio, noisy)
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.radio), NotificationManager.IMPORTANCE_LOW))
        session = MediaSession(this, "OndaraFM").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPause() { model.usb.mute(true) }
                override fun onPlay() { model.usb.mute(false) }
                override fun onStop() { stopSelf() }
                override fun onSkipToPrevious() { model.seek(-1) }
                override fun onSkipToNext() { model.seek(1) }
            })
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            STOP -> { stopSelf(); return START_NOT_STICKY }
            PREVIOUS -> { if (started) model.seek(-1); return START_NOT_STICKY }
            NEXT -> { if (started) model.seek(1); return START_NOT_STICKY }
            MUTE -> { if (started) model.mute(); return START_NOT_STICKY }
        }
        if (started) return START_NOT_STICKY
        started = true
        val initial = notification(getString(R.string.connecting), "", false)
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION, initial, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        else startForeground(NOTIFICATION, initial)
        foreground = true
        model.playingJob.value = true
        scope.launch {
            model.awaitRestore()
            if (intent?.getBooleanExtra("alarm", false) == true &&
                model.usb.probe() != com.buddyapps.ondarafm.radio.Availability.Ready) {
                stopSelf()
                return@launch
            }
            val opened = model.usb.open {
                focusHeld = audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
                model.usb.suspendAudio(!focusHeld)
                if (!focusHeld) model.message.tryEmit(R.string.focus_denied)
                focusHeld
            }
            model.playingJob.value = false
            if (!opened) { stopSelf(); return@launch }
            combine(model.usb.state, model.stations) { radio, stations ->
                val title = stationName(stations.firstOrNull { it.frequency == radio.frequency }?.manual,
                    radio.rds, frequencyLabel(radio.frequency))
                Triple(radio.active, title to frequencyLabel(radio.frequency), radio.muted)
            }.distinctUntilChanged().collect { (active, labels, muted) ->
                if (!active) {
                    stopSelf()
                } else {
                    val (title, frequency) = labels
                    session.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title)
                        .putString(MediaMetadata.METADATA_KEY_ARTIST, frequency).build())
                    session.setPlaybackState(PlaybackState.Builder()
                        .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
                            PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP or
                            PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SKIP_TO_NEXT)
                        .setState(if (muted) PlaybackState.STATE_PAUSED else PlaybackState.STATE_PLAYING, 0, if (muted) 0f else 1f)
                        .build())
                    updateMediaNotification(title, frequency, muted)
                }
            }
        }
        return START_NOT_STICKY
    }

    // Notifications that carry an active MediaSession token are exempt on Android 13+.
    @SuppressLint("NotificationPermission")
    private fun updateMediaNotification(title: String, frequency: String, muted: Boolean) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION, notification(title, frequency, muted))
    }

    private fun notification(title: String, subtitle: String, muted: Boolean): Notification {
        fun button(icon: Int, label: Int, command: String) = Notification.Action.Builder(
            android.graphics.drawable.Icon.createWithResource(this, icon), getString(label),
            PendingIntent.getService(this, command.hashCode(),
                Intent(this, RadioService::class.java).setAction(command), PendingIntent.FLAG_IMMUTABLE)
        ).build()
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_radio)
            .setContentTitle(title).setContentText(subtitle)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .setVisibility(Notification.VISIBILITY_PUBLIC).setOnlyAlertOnce(true)
            .addAction(button(android.R.drawable.ic_media_previous, R.string.previous, PREVIOUS))
            .addAction(button(if (muted) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause,
                if (muted) R.string.unmute else R.string.mute, MUTE))
            .addAction(button(android.R.drawable.ic_media_next, R.string.next, NEXT))
            .addAction(button(android.R.drawable.ic_menu_close_clear_cancel, R.string.stop, STOP))
            .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(0, 1, 2))
            .build()
    }

    override fun onDestroy() {
        job.cancel()
        model.playingJob.value = false
        model.cancelScan()
        model.stopRecording()
        if (focusHeld) audio.abandonAudioFocusRequest(focus)
        unregisterReceiver(unplugAudio)
        session.release()
        if (foreground) stopForeground(STOP_FOREGROUND_REMOVE)
        CoroutineScope(Dispatchers.IO).launch { model.usb.close() }
        super.onDestroy()
    }

    companion object {
        const val CHANNEL = "fm_playback"
        const val NOTIFICATION = 21
        const val STOP = "com.buddyapps.ondarafm.STOP"
        const val PREVIOUS = "com.buddyapps.ondarafm.PREVIOUS"
        const val NEXT = "com.buddyapps.ondarafm.NEXT"
        const val MUTE = "com.buddyapps.ondarafm.MUTE"
    }
}
