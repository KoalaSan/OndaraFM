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
import com.buddyapps.ondarafm.radio.Availability
import com.buddyapps.ondarafm.radio.stationName
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.text.NumberFormat

fun frequencyLabel(kHz: Int): String = "${NumberFormat.getNumberInstance().apply {
    minimumFractionDigits = 1; maximumFractionDigits = 2
}.format(kHz / 1000.0)} MHz"

class RadioService : Service() {
    private enum class Source { Antenna, Online }

    private val job = SupervisorJob()
    private val scope = CoroutineScope(job + Dispatchers.Main.immediate)
    private val model get() = (application as OndaraApplication).model
    private val audio get() = getSystemService(AudioManager::class.java)
    private lateinit var session: MediaSession
    private var source: Source? = null
    private var playback: Job? = null
    private var focusHeld = false
    private var interrupted = false
    private var resumeOnline = false
    private var foreground = false
    private val player = OnlinePlayer(scope, ::onOnlineState)
    private val unplugAudio = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { setPaused(true) }
    }
    private val focus by lazy {
        // The radio is the foreground audio source in the car.  Requesting
        // exclusive transient focus makes other media apps pause instead of
        // mixing their sound over the tuner.  Calls, alarms and navigation
        // can still take focus according to Android's system policy.
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener { change ->
                when (change) {
                    AudioManager.AUDIOFOCUS_LOSS -> stopSelf()
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                        interrupted = true
                        if (source == Source.Online && player.state.active) {
                            resumeOnline = true
                            player.state.station?.let(player::pause)
                        } else if (source == Source.Antenna) {
                            model.usb.suspendAudio(true)
                        }
                    }
                    AudioManager.AUDIOFOCUS_GAIN -> {
                        interrupted = false
                        if (source == Source.Antenna) model.usb.suspendAudio(false)
                        if (resumeOnline && source == Source.Online) player.state.station?.let(::playOnline)
                    }
                }
            }.build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        UpdateInterlock.serviceStarted()
        val noisy = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(unplugAudio, noisy, Context.RECEIVER_NOT_EXPORTED)
        else @Suppress("UnspecifiedRegisterReceiverFlag") registerReceiver(unplugAudio, noisy)
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.radio), NotificationManager.IMPORTANCE_LOW))
        session = MediaSession(this, "OndaraFM").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPause() { setPaused(true) }
                override fun onPlay() { setPaused(false) }
                override fun onStop() { stopSelf() }
                override fun onSkipToPrevious() { skip(-1) }
                override fun onSkipToNext() { skip(1) }
            })
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        UpdateInterlock.finishedStarting()
        when (intent?.action) {
            STOP -> { stopSelf(); return START_NOT_STICKY }
            STOP_ONLINE -> { if (source != Source.Antenna) stopSelf(); return START_NOT_STICKY }
            PLAY_ONLINE -> {
                val station = OnlineCatalog.find(intent.getStringExtra(ONLINE_STATION))
                if (station != null) playOnline(station) else if (source == null) stopSelf()
                return START_NOT_STICKY
            }
            PREVIOUS -> { skip(-1); return START_NOT_STICKY }
            NEXT -> { skip(1); return START_NOT_STICKY }
            MUTE -> {
                if (source == Source.Online) setPaused(player.state.active)
                else if (source == Source.Antenna) model.mute()
                else stopSelf()
                return START_NOT_STICKY
            }
        }
        val alarm = intent?.getBooleanExtra("alarm", false) == true
        if (alarm && source == Source.Online) {
            scope.launch { if (model.usb.probe() == Availability.Ready) playAntenna(alarm = true) }
        } else playAntenna(alarm)
        return START_NOT_STICKY
    }

    private fun playAntenna(alarm: Boolean) {
        if (source == Source.Antenna) return
        val previous = playback
        source = Source.Antenna
        resumeOnline = false
        player.stop()
        enterForeground(getString(R.string.connecting), getString(R.string.source_antenna), online = false)
        model.playingJob.value = true
        playback = scope.launch {
            previous?.cancelAndJoin()
            model.awaitRestore()
            if (alarm && model.usb.probe() != Availability.Ready) {
                stopSelf()
                return@launch
            }
            val opened = model.usb.open {
                val granted = requestFocus()
                model.usb.suspendAudio(!granted || interrupted)
                granted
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
                    val state = if (muted) PlaybackState.STATE_PAUSED else PlaybackState.STATE_PLAYING
                    publish(title, frequency, state, online = false)
                }
            }
        }
    }

    private fun playOnline(station: OnlineStation) {
        if (source == Source.Online && player.state.station == station && player.state.active) return
        if (model.recordingActive.value) {
            model.online.value = OnlinePlayback()
            model.message.tryEmit(R.string.online_recording_active)
            return
        }
        val previous = playback
        source = Source.Online
        resumeOnline = false
        model.playingJob.value = false
        model.cancelScan()
        model.option(Settings.onlineStation, station.id)
        enterForeground(station.name, getString(R.string.source_online), online = true)
        player.connect(station)
        playback = scope.launch {
            try {
                previous?.cancelAndJoin()
                model.usb.close()
                if (player.state.phase == OnlinePhase.Paused) return@launch
                if (!requestFocus()) {
                    player.fail(station)
                } else if (interrupted) {
                    resumeOnline = true
                    player.pause(station)
                } else {
                    player.open(station)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                player.fail(station)
            }
        }
    }

    private fun requestFocus(): Boolean {
        if (!focusHeld) focusHeld = audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (!focusHeld) model.message.tryEmit(R.string.focus_denied)
        return focusHeld
    }

    private fun abandonFocus() {
        if (focusHeld) audio.abandonAudioFocusRequest(focus)
        focusHeld = false
        interrupted = false
    }

    private fun skip(direction: Int) {
        when (source) {
            Source.Antenna -> model.seek(direction)
            Source.Online -> player.state.station?.let { playOnline(OnlineCatalog.adjacent(it, direction)) }
            null -> stopSelf()
        }
    }

    private fun setPaused(paused: Boolean) {
        when (source) {
            Source.Antenna -> model.usb.mute(paused)
            Source.Online -> player.state.station?.let { station ->
                if (paused) {
                    resumeOnline = false
                    player.pause(station)
                    abandonFocus()
                } else playOnline(station)
            }
            null -> Unit
        }
    }

    private fun onOnlineState(state: OnlinePlayback) {
        model.online.value = state
        val station = state.station ?: return
        if (source != Source.Online) return
        when (state.phase) {
            OnlinePhase.Connecting -> publish(station.name, getString(R.string.source_online), PlaybackState.STATE_BUFFERING, online = true)
            OnlinePhase.Playing -> publish(station.name, getString(R.string.source_online), PlaybackState.STATE_PLAYING, online = true)
            OnlinePhase.Paused -> publish(station.name, getString(R.string.source_online), PlaybackState.STATE_PAUSED, online = true)
            OnlinePhase.Failed -> stopSelf()
            OnlinePhase.Idle -> Unit
        }
    }

    private fun enterForeground(title: String, subtitle: String, online: Boolean) {
        if (foreground) return
        val initial = notification(title, subtitle, paused = false, online)
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION, initial, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        else startForeground(NOTIFICATION, initial)
        foreground = true
    }

    // Android exempts notifications carrying an active MediaSession token.
    @SuppressLint("NotificationPermission")
    private fun publish(title: String, subtitle: String, state: Int, online: Boolean) {
        session.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, subtitle).build())
        session.setPlaybackState(PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
                PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP or
                PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SKIP_TO_NEXT)
            .setState(state, 0, if (state == PlaybackState.STATE_PLAYING) 1f else 0f)
            .build())
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION,
            notification(title, subtitle, state == PlaybackState.STATE_PAUSED, online))
    }

    private fun notification(title: String, subtitle: String, paused: Boolean, online: Boolean): Notification {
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
            .addAction(button(if (paused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause,
                if (online) (if (paused) R.string.online_play else R.string.online_pause)
                else (if (paused) R.string.unmute else R.string.mute), MUTE))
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
        abandonFocus()
        player.release()
        if (model.online.value.phase != OnlinePhase.Failed) model.online.value = OnlinePlayback()
        unregisterReceiver(unplugAudio)
        session.release()
        if (foreground) stopForeground(STOP_FOREGROUND_REMOVE)
        CoroutineScope(Dispatchers.IO).launch {
            try { model.usb.close() } finally { UpdateInterlock.serviceStopped() }
        }
        super.onDestroy()
    }

    companion object {
        const val CHANNEL = "fm_playback"
        const val NOTIFICATION = 21
        const val STOP = "com.buddyapps.ondarafm.STOP"
        const val PREVIOUS = "com.buddyapps.ondarafm.PREVIOUS"
        const val NEXT = "com.buddyapps.ondarafm.NEXT"
        const val MUTE = "com.buddyapps.ondarafm.MUTE"
        const val PLAY_ONLINE = "com.buddyapps.ondarafm.PLAY_ONLINE"
        const val STOP_ONLINE = "com.buddyapps.ondarafm.STOP_ONLINE"
        const val ONLINE_STATION = "onlineStation"
    }
}
