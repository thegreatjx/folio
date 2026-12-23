package app.folio.core.ledger

/**
 * Compact zero-boxing open-addressed first-char keyword table.
 * Pure Kotlin, zero Android/Regex dependencies.
 */
internal class FastKeywordTable(entries: List<Pair<String, Int>>) {
    private val mask: Int
    private val keys: CharArray
    private val starts: IntArray
    private val ends: IntArray
    private val kws: Array<String>
    private val vals: IntArray

    init {
        val grouped = LinkedHashMap<Char, MutableList<Pair<String, Int>>>()
        for (e in entries) if (e.first.isNotEmpty()) grouped.getOrPut(e.first[0]) { ArrayList(2) }.add(e)
        var cap = 16
        while (cap < grouped.size * 3) cap = cap shl 1
        mask = cap - 1
        keys = CharArray(cap)
        starts = IntArray(cap) { -1 }
        ends = IntArray(cap)
        val fk = ArrayList<String>(entries.size)
        val fv = ArrayList<Int>(entries.size)
        for ((ch, list) in grouped) {
            var slot = (ch.code * 0x9E3779B9.toInt()) and mask
            while (starts[slot] != -1) slot = (slot + 1) and mask
            keys[slot] = ch
            starts[slot] = fk.size
            for (p in list) {
                fk.add(p.first)
                fv.add(p.second)
            }
            ends[slot] = fk.size
        }
        kws = fk.toTypedArray()
        vals = fv.toIntArray()
    }

    private fun matchAt(lower: String, pos: Int, kw: String): Boolean {
        val kl = kw.length
        if (pos + kl > lower.length) return false
        if (kl == 1) return true
        if (kl == 2) return lower[pos + 1] == kw[1]
        for (k in 1 until kl) if (lower[pos + k] != kw[k]) return false
        return true
    }

    fun matchValue(lower: String): Int {
        val idx = matchEntryIndex(lower)
        return if (idx >= 0) vals[idx] else -1
    }

    fun matchEntryIndex(lower: String): Int {
        val len = lower.length
        for (i in 0 until len) {
            val ch = lower[i]
            var slot = (ch.code * 0x9E3779B9.toInt()) and mask
            while (true) {
                val st = starts[slot]
                if (st == -1) break
                if (keys[slot] == ch) {
                    val en = ends[slot]
                    for (j in st until en) if (matchAt(lower, i, kws[j])) return j
                    break
                }
                slot = (slot + 1) and mask
            }
        }
        return -1
    }

    fun matchPosAndEntry(lower: String): Int {
        val len = lower.length
        for (i in 0 until len) {
            val ch = lower[i]
            var slot = (ch.code * 0x9E3779B9.toInt()) and mask
            while (true) {
                val st = starts[slot]
                if (st == -1) break
                if (keys[slot] == ch) {
                    val en = ends[slot]
                    for (j in st until en) if (matchAt(lower, i, kws[j])) return (i shl 16) or j
                    break
                }
                slot = (slot + 1) and mask
            }
        }
        return -1
    }

    fun matchBitmask(lower: String): Int {
        var bits = 0
        val len = lower.length
        for (i in 0 until len) {
            val ch = lower[i]
            var slot = (ch.code * 0x9E3779B9.toInt()) and mask
            while (true) {
                val st = starts[slot]
                if (st == -1) break
                if (keys[slot] == ch) {
                    val en = ends[slot]
                    for (j in st until en) if (matchAt(lower, i, kws[j])) bits = bits or vals[j]
                    break
                }
                slot = (slot + 1) and mask
            }
        }
        return bits
    }

    fun keywordAt(entryIdx: Int): String = kws[entryIdx]
    fun valueAt(entryIdx: Int): Int = vals[entryIdx]
}
