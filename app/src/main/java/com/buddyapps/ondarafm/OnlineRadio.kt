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
        OnlineStation("activafm", "Activa FM", "https://stream.emisorasmusicales.net/listen/activa_fm/activafm.mp3?dist=espanafm"),
        OnlineStation("babyradio", "Baby Radio", "https://srv6022.dns-lcinternet.com:8033/stream?dist=espanafm"),
        OnlineStation("cadena100", "Cadena 100", "https://stream.zeno.fm/129gp05ccchvv?dist=espanafm"),
        OnlineStation("dial", "Cadena Dial", "https://playerservices.streamtheworld.com/api/livestream-redirect/CADENADIAL.mp3?dist=espanafm"),
        OnlineStation("ser", "Cadena SER", "https://playerservices.streamtheworld.com/api/livestream-redirect/SER_MADRID.mp3?dist=espanafm"),
        OnlineStation("canalfiesta", "Canal Fiesta Radio", "https://rtva-live-radio.flumotion.com/rtva/cfr.mp3?dist=espanafm"),
        OnlineStation("canalsurradio", "Canal Sur Radio", "https://rtva-live-radio.flumotion.com/rtva/csr.mp3?dist=espanafm"),
        OnlineStation("capital", "Radio Capital", "https://mdstrm.com/audio/67d2a8685ae4234de49e40f6/icecast.audio?dist=espanafm"),
        OnlineStation("3catinfo", "3Cat Info", "https://directes-radio-int.3catdirectes.cat/live-content/catalunya-informacio-hls/bitrate_1.m3u8?dist=espanafm"),
        OnlineStation("catalunyaradio", "Catalunya Ràdio", "https://shoutcast.ccma.cat/ccma/catalunyaradioHD.mp3?dist=espanafm"),
        OnlineStation("catmusica", "Catalunya Música", "https://shoutcast.ccma.cat/ccma/catalunyamusicaHD.mp3?dist=espanafm"),
        OnlineStation("cope", "COPE", "https://net1-cope-rrcast.flumotion.com/cope/net1.mp3?dist=espanafm"),
        OnlineStation("corazonfm", "Corazon FM", "https://stream.emisorasmusicales.net/listen/corazon_fm/corazonfm.mp3?dist=espanafm"),
        OnlineStation("esenciafm", "Esencia FM", "https://stream.emisorasmusicales.net/radio/8040/esenciafm.mp3?dist=espanafm"),
        OnlineStation("esenciaradio", "Esencia Radio", "https://stream-22.zeno.fm/qaxnuxap0rquv?dist=espanafm"),
        OnlineStation("esradio", "esRadio", "https://libertaddigital-radio-live1.flumotion.com/libertaddigital/ld-live1-low.mp3?dist=espanafm"),
        OnlineStation("flaixbac", "Ràdio Flaixbac", "https://mdstrm.com/audio/65afe517d47dc208abd053d2/icecast.audio?dist=espanafm"),
        OnlineStation("flaixfm", "Flaix FM", "https://mdstrm.com/audio/65afe4a0357cec56667ac739/icecast.audio?dist=espanafm"),
        OnlineStation("flamenco", "Flamenco Radio", "https://rtva-live-radio.flumotion.com/rtva/flamenco.mp3"),
        OnlineStation("motiva", "Motiva", "https://stream.guadigo.es/listen/motiva/motiva.mp3"),
        OnlineStation("gozadera", "Gozadera FM", "https://azura.abcorp.es/radio/8030/live?dist=espanafm"),
        OnlineStation("goldfm", "Gold FM", "https://stream.emisorasmusicales.net/radio/8050/goldfm.mp3?dist=espanafm"),
        OnlineStation("hitfm", "Hit FM", "https://adhandler.kissfmradio.cires21.com/get_link?url=https://bbhitfm.kissfmradio.cires21.com/bbhitfm.mp3&dist=espanafm"),
        OnlineStation("ibiza", "Ibiza Global Radio", "https://listenssl.ibizaglobalradio.com:8024/stream?dist=espanafm"),
        OnlineStation("icat", "iCat", "https://shoutcast.ccma.cat/ccma/icatHD.mp3?dist=espanafm"),
        OnlineStation("intereconomia", "Radio Intereconomía", "https://streaming.intereconomia.com/siliconorg?dist=espanafm"),
        OnlineStation("kiss", "Kiss FM", "https://adhandler.kissfmradio.cires21.com/get_link?url=https://bbkissfm.kissfmradio.cires21.com/bbkissfm.mp3&dist=espanafm"),
        OnlineStation("jazzworld", "Jazz World", "https://playerservices.streamtheworld.com/api/livestream-redirect/JAZZANDWORLD.mp3?dist=espanafm"),
        OnlineStation("laflamenca", "La Flamenca", "https://stream.emisorasmusicales.net/listen/la_flamenca/laflamenca.mp3?dist=espanafm"),
        OnlineStation("locafm", "Loca FM", "https://s3.we4stream.com:2020/stream/locafm?dist=espanafm"),
        OnlineStation("locafmtechno", "Loca FM Techno", "https://s2.we4stream.com/listen/loca_techo/live?dist=espanafm"),
        OnlineStation("los40", "Los 40", "https://playerservices.streamtheworld.com/api/livestream-redirect/LOS40.mp3?dist=espanafm"),
        OnlineStation("los40classic", "Los 40 Classic", "https://playerservices.streamtheworld.com/api/livestream-redirect/LOS40_CLASSIC.mp3?dist=espanafm"),
        OnlineStation("los40dance", "Los 40 Dance", "https://playerservices.streamtheworld.com/api/livestream-redirect/LOS40_DANCE.mp3?dist=espanafm"),
        OnlineStation("los40urban", "Los 40 Urban", "https://playerservices.streamtheworld.com/api/livestream-redirect/LOS40_URBAN.mp3?dist=espanafm"),
        OnlineStation("megastar", "Megastar FM", "https://megastar-cope-rrcast.flumotion.com/cope/megastar.mp3?dist=espanafm"),
        OnlineStation("muybuena", "Muy Buena", "https://stream.emisorasmusicales.net/listen/muybuena/muybuena.mp3?dist=espanafm"),
        OnlineStation("nostalgia", "Nostalgia FM", "https://azura.abcorp.es:8040/live?dist=espanafm"),
        OnlineStation("ondacero", "Onda Cero", "https://atres-live.ondacero.es/live/ondacero/bitrate_1.m3u8?dist=espanafm"),
        OnlineStation("partyfm", "Party FM", "https://stream.emisorasmusicales.net/listen/party_fm/partyfm.mp3?dist=espanafm"),
        OnlineStation("rac1", "RAC1", "https://playerservices.streamtheworld.com/api/livestream-redirect/RAC_1.mp3?dist=espanafm"),
        OnlineStation("rac105", "RAC 105", "https://playerservices.streamtheworld.com/api/livestream-redirect/RAC105.mp3?dist=espanafm"),
        OnlineStation("radioandalucia", "Radio Andalucía", "https://rtva-live-radio.flumotion.com/rtva/rai.mp3?dist=espanafm"),
        OnlineStation("radiocapital", "Ràdio Capital Catalunya", "https://radio.martiproduccions.com/capitalhd?dist=espanafm"),
        OnlineStation("radiole", "Radiolé", "https://playerservices.streamtheworld.com/api/livestream-redirect/RADIOLE.mp3?dist=espanafm"),
        OnlineStation("radiom", "Radio Marca", "https://playerservices.streamtheworld.com/api/livestream-redirect/RADIOMARCA_NACIONAL.mp3?dist=espanafm"),
        OnlineStation("rne", "RNE Radio Nacional", "https://dispatcher.rndfnk.com/crtve/rne1/main/mp3/high?dist=espanafm"),
        OnlineStation("radio3", "RNE Radio 3", "https://dispatcher.rndfnk.com/crtve/rner3/main/mp3/high?dist=espanafm"),
        OnlineStation("rne4", "RNE Ràdio 4", "https://dispatcher.rndfnk.com/crtve/rner4/main/mp3/high?dist=espanafm"),
        OnlineStation("radio5", "RNE Radio 5", "https://dispatcher.rndfnk.com/crtve/rne5/main/mp3/high?dist=espanafm"),
        OnlineStation("clasica", "RNE Radio Clásica", "https://dispatcher.rndfnk.com/crtve/rnerc/main/mp3/high?dist=espanafm"),
        OnlineStation("rockfm", "Rock FM", "https://rockfm-cope-rrcast.flumotion.com/cope/rockfm.mp3?dist=espanafm"),
        OnlineStation("xtrafm", "Xtra FM", "https://hls1.eu.peppermindmedia.com/xtrafm/south/XtraFMSouth.m3u8?dist=espanafm"),
    )

    fun find(id: String?) = stations.firstOrNull { it.id == id }

    fun search(query: String): List<OnlineStation> {
        val normalized = query.trim()
        if (normalized.isEmpty()) return stations
        return stations.filter { it.name.contains(normalized, ignoreCase = true) || it.id.contains(normalized, ignoreCase = true) }
    }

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
