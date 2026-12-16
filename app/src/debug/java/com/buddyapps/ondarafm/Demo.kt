package com.buddyapps.ondarafm

import com.buddyapps.ondarafm.radio.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

fun createDemoBackend(): FmBackend = DemoBackend()

private class DemoBackend : FmBackend {
    override val kind = BackendKind.Demo
    override val capabilities = Capabilities(tuner = true, rds = true, pcm = false)
    override val state = MutableStateFlow(FmState(availability = Availability.Ready))
    private var region = Region.Europe

    override suspend fun probe() = Availability.Ready
    override suspend fun open(): Boolean {
        state.update { it.copy(active = true) }
        tune(state.value.frequency)
        return true
    }
    override suspend fun close() { state.update { it.copy(active = false, rds = Rds(), signal = Signal()) } }
    override suspend fun tune(kHz: Int) {
        val frequency = region.snap(kHz)
        state.update { it.copy(frequency = frequency, signal = Signal(), rds = Rds()) }
        delay(120)
        if (state.value.active) state.update {
            it.copy(rds = Rds(ps = "DEMO FM", rt = "DEMO • RDS", pty = 10, pi = 0x7FFF), signal = Signal(75, true))
        }
    }
    override suspend fun seek(direction: Int) { tune(region.next(state.value.frequency, direction)) }
    override suspend fun scan(onStation: suspend (Int) -> Unit) {
        state.update { it.copy(scanning = true) }
        try { repeat(6) { delay(250) } }
        finally { state.update { it.copy(scanning = false) } }
    }
    override fun mute(muted: Boolean) { state.update { it.copy(muted = muted) } }
    override fun audioRoute() = AudioRoute.System
    override fun setRegion(region: Region) { this.region = region }
}
