package app.folio.core.ledger

import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicLong

object UuidV7 {
    private val HEX = "0123456789abcdef".toCharArray()
    private val seedRng = SecureRandom()
    // Packed state: high 48 bits = ms timestamp, low 12 bits = RFC 9562 Method 1 monotonic counter
    private val state = AtomicLong(0L)

    private class FastSeededRng {
        private var s0: Long; private var s1: Long; private var s2: Long; private var s3: Long
        init {
            val b = ByteArray(32).also(seedRng::nextBytes)
            fun r(o: Int) = ((b[o].toLong() and 0xFF) shl 56) or ((b[o + 1].toLong() and 0xFF) shl 48) or
                ((b[o + 2].toLong() and 0xFF) shl 40) or ((b[o + 3].toLong() and 0xFF) shl 32) or
                ((b[o + 4].toLong() and 0xFF) shl 24) or ((b[o + 5].toLong() and 0xFF) shl 16) or
                ((b[o + 6].toLong() and 0xFF) shl 8) or (b[o + 7].toLong() and 0xFF)
            s0 = r(0); s1 = r(8); s2 = r(16); s3 = r(24)
            if ((s0 or s1 or s2 or s3) == 0L) s0 = 0x9E3779B97F4A7C15UL.toLong()
        }
        fun nextLong(): Long {
            val res = java.lang.Long.rotateLeft(s1 * 5L, 7) * 9L
            val t = s1 shl 17
            s2 = s2 xor s0; s3 = s3 xor s1; s1 = s1 xor s2; s0 = s0 xor s3
            s2 = s2 xor t; s3 = java.lang.Long.rotateLeft(s3, 45)
            return res
        }
    }

    private val localRng = ThreadLocal.withInitial { FastSeededRng() }

    fun next(nowMs: Long = System.currentTimeMillis()): String {
        val clamped = nowMs.coerceAtLeast(0L) and 0xFFFF_FFFF_FFFFL
        val packed = state.updateAndGet { prev ->
            val pMs = prev ushr 12
            val pSeq = prev and 0xFFFL
            when {
                clamped > pMs -> clamped shl 12
                pSeq < 0xFFFL -> prev + 1L
                else -> ((pMs + 1L) and 0xFFFF_FFFF_FFFFL) shl 12
            }
        }
        val msb = ((packed ushr 12) shl 16) or (0x7L shl 12) or (packed and 0xFFFL)
        val lsb = (localRng.get().nextLong() and 0x3FFF_FFFF_FFFF_FFFFL) or Long.MIN_VALUE
        val out = CharArray(36)
        writeHex(out, 0, msb ushr 32, 8); out[8] = '-'
        writeHex(out, 9, msb ushr 16, 4); out[13] = '-'
        writeHex(out, 14, msb, 4); out[18] = '-'
        writeHex(out, 19, lsb ushr 48, 4); out[23] = '-'
        writeHex(out, 24, lsb, 12)
        return String(out)
    }

    private fun writeHex(out: CharArray, offset: Int, value: Long, digits: Int) {
        var v = value
        for (i in offset + digits - 1 downTo offset) { out[i] = HEX[(v and 0xFL).toInt()]; v = v ushr 4 }
    }
}

object HlcClock {
    private var lastMs: Long = 0L
    private var counter: Int = 0
    private var cachedTs: Long = -1L
    private val cachedTsChars = CharArray(13)

    @Synchronized
    fun now(wallMs: Long = System.currentTimeMillis(), nodeId: String = "local"): String {
        val safeWall = wallMs.coerceAtLeast(0L)
        when {
            safeWall > lastMs -> { lastMs = safeWall; counter = 0 }
            counter < 9999 -> counter++
            else -> { lastMs++; counter = 0 }
        }
        if (lastMs != cachedTs) {
            cachedTs = lastMs
            var t = lastMs
            for (i in 12 downTo 0) {
                val q = t / 10L
                cachedTsChars[i] = ('0'.code + (t - q * 10L).toInt()).toChar()
                t = q
            }
        }
        val nodeLen = nodeId.length
        val buf = CharArray(19 + nodeLen)
        System.arraycopy(cachedTsChars, 0, buf, 0, 13)
        buf[13] = '-'
        var c = counter
        for (i in 17 downTo 14) {
            val q = c / 10
            buf[i] = ('0'.code + (c - q * 10)).toChar()
            c = q
        }
        buf[18] = '-'
        nodeId.toCharArray(buf, 19, 0, nodeLen)
        return String(buf)
    }
}
