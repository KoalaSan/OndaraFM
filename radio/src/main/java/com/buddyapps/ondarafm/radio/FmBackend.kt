package com.buddyapps.ondarafm.radio

import kotlinx.coroutines.flow.StateFlow

enum class AudioRoute { System, Speaker, Wired, Bluetooth }
enum class Availability { Ready, NoUsbHost, NoReceiver, PermissionNeeded, PermissionDenied, DriverMissing, NoOemApi, RootDisabled, OpenFailed, Disconnected }
enum class BackendKind { Usb, Oem, Root, Demo }

data class Region(val start: Int, val end: Int, val step: Int, val deemphasis: Int) {
    val channels get() = start..end step step
    fun snap(kHz: Int) = (start + ((kHz.coerceIn(start, end) - start + step / 2) / step) * step).coerceIn(start, end)
    fun next(kHz: Int, direction: Int): Int {
        val candidate = snap(kHz) + step * direction
        return when {
            candidate > end -> start
            candidate < start -> end - (end - start) % step
            else -> candidate
        }
    }

    companion object {
        val Europe = Region(87_500, 108_000, 100, 50)
        val Americas = Region(87_900, 107_900, 200, 75)
        val Japan = Region(76_000, 95_000, 100, 50)
        val all = listOf(Europe, Americas, Japan)
    }
}

data class Rds(val ps: String? = null, val rt: String? = null, val pty: Int? = null, val pi: Int? = null)
data class Signal(val quality: Int? = null, val stereo: Boolean? = null)
data class Capabilities(val tuner: Boolean = false, val rds: Boolean = false, val pcm: Boolean = false)
data class FmState(
    val availability: Availability = Availability.NoReceiver,
    val frequency: Int = 87_500,
    val active: Boolean = false,
    val muted: Boolean = false,
    val scanning: Boolean = false,
    val signal: Signal = Signal(),
    val rds: Rds = Rds(),
    val audioRoute: AudioRoute = AudioRoute.System,
)

interface FmBackend {
    val kind: BackendKind
    val capabilities: Capabilities
    val state: StateFlow<FmState>
    suspend fun probe(): Availability
    suspend fun open(): Boolean
    suspend fun close()
    suspend fun tune(kHz: Int)
    suspend fun seek(direction: Int)
    suspend fun scan(onStation: suspend (Int) -> Unit)
    fun mute(muted: Boolean)
    fun audioRoute(): AudioRoute
    fun setRegion(region: Region)
}

fun stationName(manual: String?, metadata: Rds, frequencyLabel: String): String =
    manual?.trim()?.takeIf(String::isNotEmpty) ?: metadata.ps?.trim()?.takeIf(String::isNotEmpty) ?: frequencyLabel
