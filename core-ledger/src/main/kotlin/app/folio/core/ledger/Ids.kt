package app.folio.core.ledger

import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

object UuidV7 {
    private val random = SecureRandom()
    private val lastTimestamp = AtomicLong(0L)

    fun next(nowMs: Long = System.currentTimeMillis()): String {
        val ts = lastTimestamp.updateAndGet { prev ->
            if (nowMs > prev) nowMs else prev
        }
        val randBytes = ByteArray(10)
        random.nextBytes(randBytes)

        var msb = (ts and 0xFFFFFFFFFFFFL) shl 16
        msb = msb or (0x7L shl 12)
        msb = msb or (((randBytes[0].toLong() and 0x0FL) shl 8) or (randBytes[1].toLong() and 0xFFL))

        var lsb = 0L
        for (i in 2 until 10) {
            lsb = (lsb shl 8) or (randBytes[i].toLong() and 0xFFL)
        }
        lsb = (lsb and 0x3FFFFFFFFFFFFFFFL) or Long.MIN_VALUE

        return UUID(msb, lsb).toString()
    }
}

object HlcClock {
    private var lastMs: Long = 0L
    private var counter: Int = 0

    @Synchronized
    fun now(wallMs: Long = System.currentTimeMillis(), nodeId: String = "local"): String {
        if (wallMs > lastMs) {
            lastMs = wallMs
            counter = 0
        } else {
            counter += 1
        }
        return "%013d-%04d-%s".format(lastMs, counter, nodeId)
    }
}
