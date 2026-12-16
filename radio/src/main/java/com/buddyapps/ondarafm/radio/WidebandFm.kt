package com.buddyapps.ondarafm.radio

import kotlin.math.*

/** 960 kHz IQ -> 192 kHz multiplex -> 48 kHz stereo PCM. */
internal class WidebandFm(deemphasis: Int) {
    private val channel = lowPass(97, 82_000.0 / 960_000)
    private val audio = lowPass(63, 15_000.0 / 192_000)
    private val iRing = DoubleArray(channel.size)
    private val qRing = DoubleArray(channel.size)
    private val lRing = DoubleArray(audio.size)
    private val rRing = DoubleArray(audio.size)
    private var iqHead = 0
    private var audioHead = 0
    private var iqCount = 0L
    private var mpxCount = 0L
    private var lastI = 0.0
    private var lastQ = 0.0
    private var audioL = 0.0
    private var audioR = 0.0
    private val alpha = 1 - exp(-1.0 / (48_000 * deemphasis * 0.000001))
    private var pilotI = 0.0
    private var pilotQ = 0.0
    private var blend = 0.0
    private var channelPower = 0.0
    private var rawPower = 0.0
    private val groups = RdsGroups()
    private var lockedPhase = -1
    private var lastGroup = 0L
    private val demodulators = Array(8) { phase ->
        RdsPhase(phase) { a, b, c, d ->
            if (phase == lockedPhase || lockedPhase < 0 || mpxCount - lastGroup > 384_000) {
                lockedPhase = phase
                lastGroup = mpxCount
                groups.group(a, b, c, d)
            }
        }
    }
    val metadata get() = groups.data
    val reception: Signal
        get() {
            if (iqCount < 19_200) return Signal()
            val fraction = channelPower / rawPower.coerceAtLeast(1e-8)
            val quality = ((fraction - 0.18) * 142).roundToInt().coerceIn(0, 100)
            return Signal(quality, blend >= 0.45)
        }

    fun decode(iq: ByteArray, length: Int, pcm: ShortArray): Int {
        var samples = 0
        for (index in 0 until length - 1 step 2) {
            val i = ((iq[index].toInt() and 255) - 127.5) / 128
            val q = ((iq[index + 1].toInt() and 255) - 127.5) / 128
            // The RF center is 240 kHz above the selected station. Rotate it to DC.
            when (iqCount.toInt() and 3) {
                0 -> { iRing[iqHead] = i; qRing[iqHead] = q }
                1 -> { iRing[iqHead] = -q; qRing[iqHead] = i }
                2 -> { iRing[iqHead] = -i; qRing[iqHead] = -q }
                else -> { iRing[iqHead] = q; qRing[iqHead] = -i }
            }
            iqHead = increment(iqHead, iRing.size)
            iqCount++
            rawPower += (i * i + q * q - rawPower) * 0.00004
            if (iqCount % 5 != 0L) continue
            val fi = filter(iRing, iqHead, channel)
            val fq = filter(qRing, iqHead, channel)
            channelPower += (fi * fi + fq * fq - channelPower) * 0.0002
            val multiplex = atan2(lastI * fq - lastQ * fi, lastI * fi + lastQ * fq) * (192.0 / (75 * 2 * PI))
            lastI = fi
            lastQ = fq
            val phase = (mpxCount % 192).toInt()
            val cos = pilotCos[phase]
            val sin = pilotSin[phase]
            pilotI += (multiplex * cos - pilotI) * 0.00085
            pilotQ += (multiplex * sin - pilotQ) * 0.00085
            val pilotPower = pilotI * pilotI + pilotQ * pilotQ
            val wanted = ((sqrt(pilotPower) - 0.008) * 60).coerceIn(0.0, 1.0)
            blend += (wanted - blend) * 0.00004
            val stereoCarrier = if (pilotPower > 1e-8) {
                val pilotReal = cos * pilotI + sin * pilotQ
                2 * pilotReal * pilotReal / pilotPower - 1
            } else 0.0
            val difference = 2 * multiplex * stereoCarrier * blend
            lRing[audioHead] = multiplex + difference
            rRing[audioHead] = multiplex - difference
            audioHead = increment(audioHead, audio.size)
            val ir = multiplex * rdsCos[phase]
            val qr = multiplex * rdsSin[phase]
            for (demodulator in demodulators) demodulator.sample(ir, qr)
            mpxCount++
            if (mpxCount % 4 != 0L) continue
            audioL += alpha * (filter(lRing, audioHead, audio) - audioL)
            audioR += alpha * (filter(rRing, audioHead, audio) - audioR)
            pcm[samples++] = (audioL * 24_000).coerceIn(-32768.0, 32767.0).toInt().toShort()
            pcm[samples++] = (audioR * 24_000).coerceIn(-32768.0, 32767.0).toInt().toShort()
        }
        return samples
    }

    private class RdsPhase(phase: Int, group: (Int, Int, Int, Int) -> Unit) {
        private var symbol = phase * 384
        private var x = 0.0
        private var y = 0.0
        private var previousX = 0.0
        private var previousY = 0.0
        private val bits = RdsBlocks(group)
        fun sample(i: Double, q: Double) {
            val polarity = if (symbol < 1536) 1 else -1
            x += i * polarity
            y += q * polarity
            symbol += 19
            if (symbol >= 3072) {
                bits.bit(if (x * previousX + y * previousY < 0) 1 else 0)
                previousX = x
                previousY = y
                x = 0.0
                y = 0.0
                symbol -= 3072
            }
        }
    }

    private companion object {
        val pilotCos = DoubleArray(192) { cos(2 * PI * it * 19 / 192) }
        val pilotSin = DoubleArray(192) { sin(2 * PI * it * 19 / 192) }
        val rdsCos = DoubleArray(192) { cos(2 * PI * it * 57 / 192) }
        val rdsSin = DoubleArray(192) { sin(2 * PI * it * 57 / 192) }
        fun increment(index: Int, size: Int) = if (index + 1 == size) 0 else index + 1
        fun filter(ring: DoubleArray, head: Int, taps: DoubleArray): Double {
            var sum = 0.0
            var index = head
            for (tap in taps) {
                sum += ring[index] * tap
                index = increment(index, ring.size)
            }
            return sum
        }
        fun lowPass(size: Int, cutoff: Double): DoubleArray {
            val taps = DoubleArray(size) { index ->
                val x = index - size / 2
                val ideal = if (x == 0) 2 * cutoff else sin(2 * PI * cutoff * x) / (PI * x)
                ideal * (0.54 - 0.46 * cos(2 * PI * index / (size - 1)))
            }
            val norm = taps.sum()
            for (index in taps.indices) taps[index] /= norm
            return taps
        }
    }
}
