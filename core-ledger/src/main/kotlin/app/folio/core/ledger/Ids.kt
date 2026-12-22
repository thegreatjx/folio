package app.folio.core.ledger

import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicLong

object UuidV7 {
    private val HEX = "0123456789abcdef".toCharArray()
    private val seedRng = SecureRandom()
    // Packed state: high 48 bits = timestamp ms, low 12 bits = monotonic sub-ms sequence (RFC 9562 Method 1)
    private val state = AtomicLong(0L)

    // Per-thread xoshiro256** seeded with 256 bits from SecureRandom: zero lock contention & ~2ns/UUID
    private class FastSeededRng {
        private var s0: Long
        private var s1: Long
        private var s2: Long
        private var s3: Long

        init {
            val seed = ByteArray(32)
            seedRng.nextBytes(seed)
            s0 = readLong(seed, 0)
            s1 = readLong(seed, 8)
            s2 = readLong(seed, 16)
            s3 = readLong(seed, 24)
            if ((s0 or s1 or s2 or s3) == 0L) s0 = 0x9E3779B97F4A7C15UL.toLong()
        }

        fun nextLong(): Long {
            val result = java.lang.Long.rotateLeft(s1 * 5L, 7) * 9L
            val t = s1 shl 17
            s2 = s2 xor s0
            s3 = s3 xor s1
            s1 = s1 xor s2
            s0 = s0 xor s3
            s2 = s2 xor t
            s3 = java.lang.Long.rotateLeft(s3, 45)
            return result
        }

        private fun readLong(b: ByteArray, off: Int): Long =
            ((b[off].toLong() and 0xFFL) shl 56) or
                ((b[off + 1].toLong() and 0xFFL) shl 48) or
                ((b[off + 2].toLong() and 0xFFL) shl 40) or
                ((b[off + 3].toLong() and 0xFFL) shl 32) or
                ((b[off + 4].toLong() and 0xFFL) shl 24) or
                ((b[off + 5].toLong() and 0xFFL) shl 16) or
                ((b[off + 6].toLong() and 0xFFL) shl 8) or
                (b[off + 7].toLong() and 0xFFL)
    }

    private val localRng = ThreadLocal.withInitial { FastSeededRng() }

    fun next(nowMs: Long = System.currentTimeMillis()): String {
        val clampedMs = nowMs.coerceAtLeast(0L) and 0xFFFF_FFFF_FFFFL
        val packed = state.updateAndGet { prev ->
            val prevMs = prev ushr 12
            val prevSeq = prev and 0xFFFL
            if (clampedMs > prevMs) {
                clampedMs shl 12
            } else if (prevSeq < 0xFFFL) {
                prev + 1L
            } else {
                ((prevMs + 1L) and 0xFFFF_FFFF_FFFFL) shl 12
            }
        }
        val ts = packed ushr 12
        val seq = packed and 0xFFFL
        val msb = (ts shl 16) or (0x7L shl 12) or seq
        val lsb = (localRng.get().nextLong() and 0x3FFF_FFFF_FFFF_FFFFL) or Long.MIN_VALUE

        val out = CharArray(36)
        writeHex(out, 0, msb ushr 32, 8)
        out[8] = '-'
        writeHex(out, 9, msb ushr 16, 4)
        out[13] = '-'
        writeHex(out, 14, msb, 4)
        out[18] = '-'
        writeHex(out, 19, lsb ushr 48, 4)
        out[23] = '-'
        writeHex(out, 24, lsb, 12)
        return String(out)
    }

    private fun writeHex(out: CharArray, offset: Int, value: Long, digits: Int) {
        var v = value
        for (i in offset + digits - 1 downTo offset) {
            out[i] = HEX[(v and 0xFL).toInt()]
            v = v ushr 4
        }
    }
}

object HlcClock {
    private val DIGIT_TENS = CharArray(100) { ('0'.code + it / 10).toChar() }
    private val DIGIT_ONES = CharArray(100) { ('0'.code + it % 10).toChar() }
    private var lastMs: Long = 0L
    private var counter: Int = 0
    private var cachedTs: Long = -1L
    private val cachedTsChars = CharArray(13)

    @Synchronized
    fun now(wallMs: Long = System.currentTimeMillis(), nodeId: String = "local"): String {
        val safeWall = wallMs.coerceAtLeast(0L)
        if (safeWall > lastMs) {
            lastMs = safeWall
            counter = 0
        } else if (counter < 9999) {
            counter += 1
        } else {
            lastMs += 1L
            counter = 0
        }

        val ts = lastMs
        if (ts != cachedTs) {
            cachedTs = ts
            var t = ts
            var i = 12
            while (i >= 1) {
                val q = t / 100L
                val r = (t - q * 100L).toInt()
                cachedTsChars[i] = DIGIT_ONES[r]
                cachedTsChars[i - 1] = DIGIT_TENS[r]
                t = q
                i -= 2
            }
            cachedTsChars[0] = ('0'.code + (t % 10L).toInt()).toChar()
        }

        val nodeLen = nodeId.length
        val buf = CharArray(19 + nodeLen)
        System.arraycopy(cachedTsChars, 0, buf, 0, 13)
        buf[13] = '-'
        val hi = counter / 100
        val lo = counter - hi * 100
        buf[14] = DIGIT_TENS[hi]
        buf[15] = DIGIT_ONES[hi]
        buf[16] = DIGIT_TENS[lo]
        buf[17] = DIGIT_ONES[lo]
        buf[18] = '-'
        nodeId.toCharArray(buf, 19, 0, nodeLen)
        return String(buf)
    }
}
