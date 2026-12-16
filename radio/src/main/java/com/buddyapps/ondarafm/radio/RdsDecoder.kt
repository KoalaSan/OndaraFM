package com.buddyapps.ondarafm.radio

/** IEC 62106 block offsets. A group is emitted only after all four CRCs match. */
internal class RdsBlocks(private val group: (Int, Int, Int, Int) -> Unit) {
    private val offsets = intArrayOf(0x0FC, 0x198, 0x168, 0x1B4)
    private var word = 0
    private var bits = 0
    private var stage = 0
    private val blocks = IntArray(4)

    fun bit(value: Int) {
        word = ((word shl 1) or value) and 0x3FFFFFF
        bits++
        if (bits < 26) return
        val check = syndrome(word)
        val alternateC = stage == 2 && blocks[1] and 0x800 != 0 && check == 0x350
        if (check == offsets[stage] || alternateC) {
            blocks[stage++] = word ushr 10
            bits = 0
            if (stage == 4) {
                group(blocks[0], blocks[1], blocks[2], blocks[3])
                stage = 0
            }
        } else if (stage != 0) {
            stage = 0
            if (check == offsets[0]) {
                blocks[stage++] = word ushr 10
                bits = 0
            }
        } else {
            bits = 26
        }
    }

    companion object {
        fun syndrome(word: Int): Int {
            var remainder = word
            for (shift in 15 downTo 0) {
                if (remainder and (1 shl (shift + 10)) != 0) remainder = remainder xor (0x5B9 shl shift)
            }
            return remainder
        }
    }
}

/** Accumulates complete PS and RadioText groups for the current PI. */
internal class RdsGroups {
    var data = Rds()
        private set
    private val ps = CharArray(8)
    private var psMask = 0
    private var pendingPs: String? = null
    private val rt = CharArray(64)
    private var rtMask = 0
    private var rtMode = -1

    fun group(a: Int, b: Int, c: Int, d: Int) {
        if (a == 0) return
        if (data.pi != a) {
            data = Rds(pi = a)
            psMask = 0
            pendingPs = null
            rtMask = 0
            rtMode = -1
        }
        data = data.copy(pty = (b ushr 5) and 31)
        val versionB = b and 0x800 != 0
        when (b ushr 12) {
            0 -> {
                val segment = b and 3
                put(ps, segment * 2, d)
                psMask = psMask or (1 shl segment)
                if (psMask == 15) {
                    val candidate = String(ps).trim()
                    if (candidate.isNotBlank() && candidate == pendingPs) data = data.copy(ps = candidate)
                    pendingPs = candidate
                    psMask = 0
                }
            }
            2 -> {
                val mode = b and 0x810
                if (mode != rtMode) {
                    rt.fill(' ')
                    rtMask = 0
                    rtMode = mode
                    data = data.copy(rt = null)
                }
                val segment = b and 15
                val width = if (versionB) 2 else 4
                val offset = segment * width
                if (versionB) put(rt, offset, d) else {
                    put(rt, offset, c)
                    put(rt, offset + 2, d)
                }
                rtMask = rtMask or (1 shl segment)
                val limit = width * 16
                val end = (0 until limit).firstOrNull { rt[it] == '\r' } ?: limit
                val count = if (end == limit) 16 else end / width + 1
                val required = (1 shl count) - 1
                if (rtMask and required == required) {
                    data = data.copy(rt = String(rt, 0, end).trim().ifBlank { null })
                }
            }
        }
    }

    private fun put(chars: CharArray, offset: Int, word: Int) {
        chars[offset] = decode(word ushr 8)
        chars[offset + 1] = decode(word and 0xFF)
    }

    private fun decode(code: Int): Char = when (code) {
        13 -> '\r'
        in 32..126 -> code.toChar()
        in 128..255 -> extended[code - 128]
        else -> ' '
    }

    private companion object {
        const val extended = "áàéèíìóòúùÑÇŞβ¡Ĳâäêëîïôöûüñçşğıĳªα©‰Ğěňőπ€£$←↑→↓º¹²³±İńűµ¿÷°¼½¾§ÁÀÉÈÍÌÓÒÚÙŘČŠŽÐĿÂÄÊËÎÏÔÖÛÜřčšžđŀÃÅÆŒŷÝÕØÞŊŔĆŚŹŦðãåæœŵýõøþŋŕćśźŧ "
    }
}
