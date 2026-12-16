package com.buddyapps.ondarafm.radio

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class FmCoreTest {
    @Test fun regionGridsAndWrap() {
        assertEquals(87_500, Region.Europe.next(108_000, 1))
        assertEquals(108_000, Region.Europe.next(87_500, -1))
        assertEquals(107_900, Region.Americas.next(87_900, -1))
        assertEquals(90_100, Region.Americas.snap(90_145))
        assertEquals(76_000, Region.Japan.next(95_000, 1))
    }

    @Test fun stationPriorityAndLength() {
        val name = "  Nombre manual de una emisora con varias palabras  "
        assertEquals(name.trim(), stationName(name, Rds(ps = "RADIO"), "99.9 MHz"))
        assertEquals("RADIO", stationName(" ", Rds(ps = "RADIO   "), "99.9 MHz"))
        assertEquals("99.9 MHz", stationName(null, Rds(), "99.9 MHz"))
    }

    @Test fun completeRepeatedPsAndPiChange() {
        val data = RdsGroups()
        val words = intArrayOf(0x4F4E, 0x4441, 0x5241, 0x2020)
        for (i in 0..2) data.group(0x5301, i, 0, words[i])
        assertNull(data.data.ps)
        data.group(0x5301, 3, 0, words[3])
        assertNull(data.data.ps)
        for (i in 0..3) data.group(0x5301, i, 0, words[i])
        assertEquals("ONDARA", data.data.ps)
        data.group(0x5302, 0, 0, words[0])
        assertNull(data.data.ps)
    }

    @Test fun partialRadioTextAndNewABFlag() {
        val data = RdsGroups()
        data.group(0x5301, 0x2001, 0x410D, 0x2020)
        assertNull(data.data.rt)
        data.group(0x5301, 0x2000, 0x484F, 0x4C41)
        assertEquals("HOLAA", data.data.rt)
        data.group(0x5301, 0x2011, 0x410D, 0x2020)
        assertNull(data.data.rt)
    }

    @Test fun crcRejectsInterruptedGroupsAndAcceptsValidGroups() {
        val received = mutableListOf<List<Int>>()
        val parser = RdsBlocks { a, b, c, d -> received.add(listOf(a, b, c, d)) }
        val payload = listOf(0x5301, 0x2000, 0x484F, 0x4C41)
        val offsets = listOf(0x0FC, 0x198, 0x168, 0x1B4)
        val encoded = payload.zip(offsets).map { (word, offset) ->
            (word shl 10) or (RdsBlocks.syndrome(word shl 10) xor offset)
        }
        fun feed(words: List<Int>) {
            words.forEach { word -> (25 downTo 0).forEach { parser.bit((word ushr it) and 1) } }
        }
        feed(encoded.take(2))
        feed(listOf(encoded[2] xor 4, encoded[3]))
        assertTrue(received.isEmpty())
        feed(encoded)
        assertEquals(listOf(payload), received)
    }

    @Test fun wbfmToneReachesPcmWithExpectedFrequency() {
        val demod = WidebandFm(50)
        val iq = ByteArray(32_768)
        val pcm = ShortArray(2048)
        val received = mutableListOf<Int>()
        var phase = 0.0
        var sampleNumber = 0
        repeat(15) { block ->
            for (index in iq.indices step 2) {
                val modulation = 30_000 * sin(2 * PI * 1000 * sampleNumber / 960_000)
                phase += 2 * PI * (-240_000 + modulation) / 960_000
                iq[index] = (127.5 + 84 * cos(phase)).roundToInt().toByte()
                iq[index + 1] = (127.5 + 84 * sin(phase)).roundToInt().toByte()
                sampleNumber++
            }
            val count = demod.decode(iq, iq.size, pcm)
            if (block > 1) for (index in 0 until count step 2) received.add(pcm[index].toInt())
        }
        assertTrue(received.maxOf { abs(it) } > 3000)
        val crossings = received.zipWithNext().count { (left, right) -> left <= 0 && right > 0 }
        assertEquals(1000.0, crossings * 48_000.0 / received.size, 35.0)
        assertTrue((demod.reception.quality ?: 0) > 85)
        assertFalse(demod.reception.stereo ?: true)
    }
}
