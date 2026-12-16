package com.buddyapps.ondarafm

import android.media.AudioAttributes
import android.media.MediaPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class OnlineStation(val id: String, val name: String, val url: String)

object OnlineCatalog {
    const val directoryUrl = "https://www.espana.fm/mobile/index.php"
    val stations = listOf(
        OnlineStation("rne", "Radio Nacional", "https://dispatcher.rndfnk.com/crtve/rne1/main/mp3/high"),
        OnlineStation("ser", "Cadena SER", "https://playerservices.streamtheworld.com/api/livestream-redirect/CADENASER.mp3"),
        OnlineStation("los40", "LOS40", "https://playerservices.streamtheworld.com/api/livestream-redirect/LOS40.mp3"),
        OnlineStation("dial", "Cadena Dial", "https://playerservices.streamtheworld.com/api/livestream-redirect/CADENADIAL.mp3"),
        OnlineStation("kiss", "Kiss FM", "https://kissfm.kissfmradio.cires21.com/kissfm.mp3"),
        OnlineStation("radio3", "Radio 3", "https://dispatcher.rndfnk.com/crtve/rner3/main/mp3/high"),
        OnlineStation("radio5", "Radio 5", "https://dispatcher.rndfnk.com/crtve/rne5/main/mp3/high"),
        OnlineStation("clasica", "Radio Clásica", "https://dispatcher.rndfnk.com/crtve/rnerc/main/mp3/high"),
    )

    fun find(id: String?) = stations.firstOrNull { it.id == id }

    fun adjacent(station: OnlineStation, direction: Int): OnlineStation =
        stations[Math.floorMod(stations.indexOf(station).coerceAtLeast(0) + direction, stations.size)]
}

enum class OnlinePhase { Idle, Connecting, Playing, Paused, Failed }

data class OnlinePlayback(val station: OnlineStation? = null, val phase: OnlinePhase = OnlinePhase.Idle) {
    val active get() = phase == OnlinePhase.Connecting || phase == OnlinePhase.Playing
}

internal class OnlinePlayer(private val scope: CoroutineScope, private val update: (OnlinePlayback) -> Unit) {
    private var player: MediaPlayer? = null
    private var timeout: Job? = null
    var state = OnlinePlayback()
        private set

    fun connect(station: OnlineStation) {
        release()
        report(station, OnlinePhase.Connecting)
    }

    fun open(station: OnlineStation) {
        connect(station)
        try {
            val next = MediaPlayer()
            player = next
            next.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            next.setOnPreparedListener { prepared ->
                if (player === prepared) {
                    timeout?.cancel()
                    runCatching { prepared.start() }.onSuccess { report(station, OnlinePhase.Playing) }
                        .onFailure { fail(station) }
                }
            }
            next.setOnErrorListener { failed, _, _ ->
                if (player === failed) fail(station)
                true
            }
            next.setOnCompletionListener { ended -> if (player === ended) fail(station) }
            next.setOnInfoListener { current, event, _ ->
                if (player === current) when (event) {
                    MediaPlayer.MEDIA_INFO_BUFFERING_START -> {
                        report(station, OnlinePhase.Connecting)
                        waitForAudio(current, station)
                    }
                    MediaPlayer.MEDIA_INFO_BUFFERING_END -> if (runCatching { current.isPlaying }.getOrDefault(false)) {
                        timeout?.cancel()
                        report(station, OnlinePhase.Playing)
                    }
                }
                false
            }
            next.setDataSource(station.url)
            next.prepareAsync()
            waitForAudio(next, station)
        } catch (_: Exception) {
            fail(station)
        }
    }

    fun pause(station: OnlineStation) {
        release()
        report(station, OnlinePhase.Paused)
    }

    fun stop() {
        release()
        report(null, OnlinePhase.Idle)
    }

    fun fail(station: OnlineStation) {
        release()
        report(station, OnlinePhase.Failed)
    }

    fun release() {
        timeout?.cancel()
        timeout = null
        val previous = player
        player = null
        previous?.release()
    }

    private fun report(station: OnlineStation?, phase: OnlinePhase) {
        val next = OnlinePlayback(station, phase)
        if (state == next) return
        state = next
        update(next)
    }

    private fun waitForAudio(expected: MediaPlayer, station: OnlineStation) {
        timeout?.cancel()
        timeout = scope.launch {
            delay(20_000)
            if (player === expected && state.phase == OnlinePhase.Connecting) fail(station)
        }
    }
}
