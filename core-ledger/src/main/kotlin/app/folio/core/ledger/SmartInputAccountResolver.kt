package app.folio.core.ledger

internal data class AccountResolution(
    val fromId: String?,
    val toId: String?,
    val conf: Float,
    val matchedWords: List<String>,
)

internal object SmartInputAccountResolver {

    private data class AccountMention(
        val candidates: List<ParserAccountHint>,
        val start: Int,
        val end: Int,
        val conf: Float,
        val matchedWord: String,
    )

    private val bankAliases: Array<Pair<String, Array<String>>> = arrayOf(
        "招商" to arrayOf("招商", "招行", "cmb"), "工商" to arrayOf("工商", "工行", "宇宙行", "icbc"),
        "建设" to arrayOf("建设", "建行", "ccb"), "农业" to arrayOf("农业", "农行", "abc"),
        "中国" to arrayOf("中国银行", "中行", "boc"), "交通" to arrayOf("交通银行", "交行", "bocom"),
        "邮储" to arrayOf("邮储", "邮政", "psbc"), "平安" to arrayOf("平安", "pab"),
        "中信" to arrayOf("中信", "citic"), "浦发" to arrayOf("浦发", "spdb"),
        "光大" to arrayOf("光大", "ceb"), "民生" to arrayOf("民生", "cmbc"),
        "兴业" to arrayOf("兴业", "cib"), "广发" to arrayOf("广发", "cgb"),
        "华夏" to arrayOf("华夏", "hxb"), "北京" to arrayOf("北京银行", "京行"),
        "上海" to arrayOf("上海银行"), "宁波" to arrayOf("宁波银行"), "江苏" to arrayOf("江苏银行"),
        "杭州" to arrayOf("杭州银行"), "南京" to arrayOf("南京银行"), "微众" to arrayOf("微众"),
        "网商" to arrayOf("网商"), "微信" to arrayOf("微信", "wx", "vx", "零钱"),
        "零钱通" to arrayOf("零钱通"), "支付宝" to arrayOf("支付宝", "zfb"),
        "余额宝" to arrayOf("余额宝"), "花呗" to arrayOf("花呗"),
        "白条" to arrayOf("白条", "京东白条"), "现金" to arrayOf("现金", "纸币"),
    )

    private val bankAliasTable = FastKeywordTable(bankAliases.flatMapIndexed { i, (_, a) -> a.map { it to i } })
    private val noteLeadPrefixes = arrayOf("花了", "花费", "消费", "付了", "买了", "支出", "收入", "用了")
    private val accountWordSuffixes = arrayOf("储蓄卡", "借记卡", "信用卡", "贷记卡", "银行卡", "银行", "支付", "卡")
    private val globalModPrefixes = arrayOf("全部", "统一", "一共", "都", "全")
    private val transferDestCues = arrayOf("充值到", "提现到", "转账到", "转到", "转入", "转给", "存到", "到")
    private val sourceCues = arrayOf("从", "用", "走", "刷")
    private val repayCues = arrayOf("还给", "还")

    fun resolve(
        kind: ParsedEntryKind,
        textNoAmount: String,
        globalAccountHint: String?,
        explicitLast4: String?,
        accounts: List<ParserAccountHint>,
        defaultAccountId: String?,
    ): AccountResolution {
        if (accounts.isEmpty()) return AccountResolution(defaultAccountId, null, 0.4f, emptyList())

        val accSpace = if (globalAccountHint.isNullOrBlank()) textNoAmount else "$textNoAmount $globalAccountHint"
        val accLower = toLowerFast(accSpace)
        val last4Acc = if (!explicitLast4.isNullOrBlank()) accounts.firstOrNull { it.cardLast4 == explicitLast4 } else null
        val mentions = scanMentions(accLower, accounts)

        return when (kind) {
            ParsedEntryKind.TRANSFER -> resolveTransfer(accLower, mentions, last4Acc, explicitLast4, accounts, defaultAccountId)
            ParsedEntryKind.REPAYMENT -> resolveRepayment(accLower, mentions, last4Acc, explicitLast4, accounts, defaultAccountId)
            else -> resolveSingle(mentions, last4Acc, explicitLast4, accounts, defaultAccountId)
        }
    }

    private fun resolveSingle(
        mentions: List<AccountMention>,
        last4Acc: ParserAccountHint?,
        explicitLast4: String?,
        accounts: List<ParserAccountHint>,
        defaultAccountId: String?,
    ): AccountResolution {
        if (last4Acc != null) {
            return AccountResolution(last4Acc.id, null, 0.98f, listOfNotNull(explicitLast4))
        }
        val first = mentions.firstOrNull()
        if (first != null) {
            val picked = pickFromCandidates(first.candidates, preferLiability = false, defaultAccountId = defaultAccountId)
            return AccountResolution(picked.id, null, first.conf, listOf(first.matchedWord))
        }
        val fallback = accounts.firstOrNull { it.id == defaultAccountId } ?: accounts[0]
        return AccountResolution(fallback.id, null, 0.72f, emptyList())
    }

    private fun resolveTransfer(
        accLower: String,
        mentions: List<AccountMention>,
        last4Acc: ParserAccountHint?,
        explicitLast4: String?,
        accounts: List<ParserAccountHint>,
        defaultAccountId: String?,
    ): AccountResolution {
        val ordered = buildList {
            if (last4Acc != null && mentions.none { it.candidates.size == 1 && it.candidates[0].id == last4Acc.id }) {
                add(AccountMention(listOf(last4Acc), -1, -1, 0.98f, explicitLast4.orEmpty()))
            }
            addAll(mentions)
        }
        if (ordered.size >= 2) {
            val srcMention = ordered.firstOrNull { it.start >= 0 && hasCueBefore(accLower, it.start, sourceCues) }
            val dstMention = ordered.firstOrNull { it !== srcMention && it.start >= 0 && hasCueBefore(accLower, it.start, transferDestCues) }
            val fromMention = srcMention ?: ordered.firstOrNull { it !== dstMention } ?: ordered[0]
            val toMention = dstMention ?: ordered.firstOrNull { it !== fromMention } ?: ordered[1]

            val fromAcc = pickFromCandidates(fromMention.candidates, preferLiability = false, defaultAccountId = defaultAccountId)
            val toAcc = pickDistinctCandidate(toMention.candidates, excludeId = fromAcc.id, preferLiability = false, defaultAccountId = defaultAccountId)
            val conf = minOf(fromMention.conf, toMention.conf)
            val words = listOf(fromMention.matchedWord, toMention.matchedWord).filter { it.isNotEmpty() }
            return AccountResolution(fromAcc.id, toAcc?.id, conf, words)
        }
        if (ordered.size == 1) {
            val only = ordered[0]
            val isDestOnly = only.start >= 0 && hasCueBefore(accLower, only.start, transferDestCues)
            if (isDestOnly) {
                val toAcc = pickFromCandidates(only.candidates, preferLiability = false, defaultAccountId = defaultAccountId)
                val fromAcc = accounts.firstOrNull { it.id == defaultAccountId && it.id != toAcc.id }
                    ?: accounts.firstOrNull { !it.isLiability && it.id != toAcc.id }
                    ?: accounts.firstOrNull { it.id != toAcc.id }
                return AccountResolution(fromAcc?.id ?: defaultAccountId, toAcc.id, only.conf, listOf(only.matchedWord))
            }
            val fromAcc = pickFromCandidates(only.candidates, preferLiability = false, defaultAccountId = defaultAccountId)
            return AccountResolution(fromAcc.id, null, minOf(only.conf, 0.55f), listOf(only.matchedWord))
        }
        val fallback = accounts.firstOrNull { it.id == defaultAccountId } ?: accounts[0]
        return AccountResolution(fallback.id, null, 0.55f, emptyList())
    }

    private fun resolveRepayment(
        accLower: String,
        mentions: List<AccountMention>,
        last4Acc: ParserAccountHint?,
        explicitLast4: String?,
        accounts: List<ParserAccountHint>,
        defaultAccountId: String?,
    ): AccountResolution {
        val ordered = buildList {
            if (last4Acc != null && mentions.none { it.candidates.size == 1 && it.candidates[0].id == last4Acc.id }) {
                add(AccountMention(listOf(last4Acc), -1, -1, 0.98f, explicitLast4.orEmpty()))
            }
            addAll(mentions)
        }

        var toMention = ordered.firstOrNull { m ->
            m.candidates.any { it.isLiability } && m.start >= 0 && hasCueBefore(accLower, m.start, repayCues)
        } ?: ordered.firstOrNull { m ->
            m.candidates.all { it.isLiability }
        }
        if (toMention == null) {
            toMention = ordered.lastOrNull { m ->
                m.candidates.any { it.isLiability } && !(m.start >= 0 && hasCueBefore(accLower, m.start, sourceCues))
            }
        }

        val fromMention = ordered.firstOrNull { m ->
            m !== toMention && m.candidates.any { !it.isLiability } && m.start >= 0 && hasCueBefore(accLower, m.start, sourceCues)
        } ?: ordered.firstOrNull { m ->
            m !== toMention && m.candidates.any { !it.isLiability }
        }

        val fromAcc = if (fromMention != null) {
            pickFromCandidates(fromMention.candidates.filter { !it.isLiability }, preferLiability = false, defaultAccountId = defaultAccountId)
        } else {
            accounts.firstOrNull { !it.isLiability && it.id == defaultAccountId }
                ?: accounts.firstOrNull { !it.isLiability }
        }

        val toAcc = if (toMention != null) {
            pickFromCandidates(toMention.candidates.filter { it.isLiability }, preferLiability = true, defaultAccountId = defaultAccountId)
        } else {
            accounts.firstOrNull { it.isLiability && it.id != fromAcc?.id }
        }

        val words = buildList {
            if (fromMention != null && fromMention.matchedWord.isNotEmpty()) add(fromMention.matchedWord)
            if (toMention != null && toMention.matchedWord.isNotEmpty()) add(toMention.matchedWord)
        }
        val conf = when {
            fromMention != null && toMention != null -> minOf(fromMention.conf, toMention.conf)
            toMention != null -> toMention.conf
            fromMention != null -> if (accounts.count { it.isLiability } <= 1) fromMention.conf else 0.55f
            else -> 0.55f
        }
        return AccountResolution(fromAcc?.id ?: defaultAccountId, toAcc?.id, conf, words)
    }

    private fun scanMentions(accLower: String, accounts: List<ParserAccountHint>): List<AccountMention> {
        val out = ArrayList<AccountMention>(3)
        val lowerNames = accounts.map { toLowerFast(it.name) }
        val len = accLower.length
        var pos = 0
        while (pos < len) {
            var exactAcc: ParserAccountHint? = null
            var exactLen = 1
            for (i in accounts.indices) {
                val nL = lowerNames[i]
                if (nL.length > exactLen && accLower.startsWith(nL, pos)) {
                    exactAcc = accounts[i]
                    exactLen = nL.length
                }
            }
            if (exactAcc != null) {
                out.add(AccountMention(listOf(exactAcc), pos, pos + exactLen, 0.95f, exactAcc.name))
                pos += exactLen
                continue
            }

            val eIdx = bankAliasTable.matchAtPosition(accLower, pos, asciiWordBoundary = true)
            if (eIdx >= 0) {
                val kw = bankAliasTable.keywordAt(eIdx)
                val (canonical, aliases) = bankAliases[bankAliasTable.valueAt(eIdx)]
                val hits = ArrayList<ParserAccountHint>(4)
                for (i in accounts.indices) {
                    val a = accounts[i]
                    val nL = lowerNames[i]
                    val bL = a.bankName?.let(::toLowerFast)
                    var hit = containsAlias(nL, canonical) || (bL != null && containsAlias(bL, canonical))
                    if (!hit) {
                        for (al in aliases) {
                            if (containsAlias(nL, al) || (bL != null && containsAlias(bL, al))) {
                                hit = true
                                break
                            }
                        }
                    }
                    if (hit) hits.add(a)
                }
                if (hits.isNotEmpty()) {
                    var mentionEnd = pos + kw.length
                    var matchedWord = kw
                    var narrowed: List<ParserAccountHint> = hits
                    if (hits.size > 1) {
                        val walletFiltered = when (canonical) {
                            "微信" -> hits.filter { !it.name.contains("零钱通") }
                            "支付宝" -> hits.filter { !it.name.contains("余额宝") && !it.name.contains("花呗") }
                            else -> hits
                        }
                        if (walletFiltered.isNotEmpty()) narrowed = walletFiltered
                    }
                    val suffixType = matchCardTypeSuffix(accLower, mentionEnd)
                    if (suffixType != null) {
                        val (wantLiability, suffixStr) = suffixType
                        val typed = narrowed.filter { it.isLiability == wantLiability }
                        if (typed.isNotEmpty()) {
                            narrowed = typed
                            mentionEnd += suffixStr.length
                            matchedWord = kw + suffixStr
                        }
                    }
                    val conf = if (narrowed.size > 1) 0.52f else 0.92f
                    out.add(AccountMention(narrowed, pos, mentionEnd, conf, matchedWord))
                    pos = mentionEnd
                    continue
                }
                pos += kw.length
                continue
            }
            pos++
        }
        return out
    }

    private fun matchCardTypeSuffix(accLower: String, pos: Int): Pair<Boolean, String>? = when {
        accLower.startsWith("信用卡", pos) -> true to "信用卡"
        accLower.startsWith("贷记卡", pos) -> true to "贷记卡"
        accLower.startsWith("储蓄卡", pos) -> false to "储蓄卡"
        accLower.startsWith("借记卡", pos) -> false to "借记卡"
        else -> null
    }

    private fun pickFromCandidates(
        candidates: List<ParserAccountHint>,
        preferLiability: Boolean,
        defaultAccountId: String?,
    ): ParserAccountHint {
        return candidates.firstOrNull { (preferLiability && it.isLiability) || (!preferLiability && it.id == defaultAccountId) }
            ?: candidates.firstOrNull { it.isLiability == preferLiability }
            ?: candidates.first()
    }

    private fun pickDistinctCandidate(
        candidates: List<ParserAccountHint>,
        excludeId: String,
        preferLiability: Boolean,
        defaultAccountId: String?,
    ): ParserAccountHint? {
        val diff = candidates.filter { it.id != excludeId }
        if (diff.isEmpty()) return null
        return pickFromCandidates(diff, preferLiability, defaultAccountId)
    }

    private fun hasCueBefore(s: String, pos: Int, cues: Array<String>): Boolean {
        var i = pos - 1
        while (i >= 0 && s[i] <= ' ') i--
        if (i < 0) return false
        for (cue in cues) {
            val start = i - cue.length + 1
            if (start >= 0 && s.startsWith(cue, start)) return true
        }
        return false
    }

    private fun containsAlias(textLower: String, alias: String): Boolean {
        if (!isAsciiWord(alias)) return textLower.indexOf(alias) >= 0
        var idx = textLower.indexOf(alias)
        while (idx >= 0) {
            val leftOk = idx == 0 || !isAsciiLetter(textLower[idx - 1])
            val end = idx + alias.length
            val rightOk = end >= textLower.length || !isAsciiLetter(textLower[end])
            if (leftOk && rightOk) return true
            idx = textLower.indexOf(alias, idx + 1)
        }
        return false
    }

    private fun isAsciiWord(s: String): Boolean {
        for (i in s.indices) if (!isAsciiLetter(s[i])) return false
        return s.isNotEmpty()
    }

    private fun isAsciiLetter(c: Char): Boolean = (c in 'a'..'z') || (c in 'A'..'Z')

    fun findGlobalModifier(s: String): Int {
        val len = s.length
        if (len < 4) return -1
        val minScan = (len - 11).coerceAtLeast(1)
        for (v in len - 3 downTo minScan) {
            val vc = s[v]
            if (vc != '用' && vc != '走' && vc != '刷' && vc != '从' && vc != '花') continue
            if (len - (v + 1) !in 2..10) continue
            var ok = true
            for (k in v + 1 until len) {
                val c = s[k]
                if (c <= ' ' || c == ',' || c == '，' || c == ';' || c == '；' || c in '0'..'9') { ok = false; break }
            }
            if (!ok) continue
            for (p in globalModPrefixes) {
                val ps = v - p.length
                if (ps >= 0 && s.startsWith(p, ps) && (ps == 0 || s[ps - 1] <= ' ' || s[ps - 1] == ',' || s[ps - 1] == '，' || s[ps - 1] == ';' || s[ps - 1] == '；')) {
                    return (v shl 16) or ps
                }
            }
        }
        return -1
    }

    fun findCardLast4(s: String): Int {
        val len = s.length
        for (i in 0 until len - 5) {
            if ((s[i] == '尾' || s[i] == '卡') && s[i + 1] == '号') {
                var j = i + 2
                while (j < len && s[j] <= ' ') j++
                if (j + 4 <= len && s[j] in '0'..'9' && s[j + 1] in '0'..'9' && s[j + 2] in '0'..'9' && s[j + 3] in '0'..'9') {
                    return (j shl 16) or i
                }
            }
        }
        return -1
    }

    fun cleanNote(text: String, matchedAccountWords: List<String>): String {
        var stripped = text
        for (word in matchedAccountWords) {
            if (word.isNotEmpty()) stripped = removeAccountPhrase(stripped, word)
        }
        val sb = StringBuilder(stripped.length)
        var prevSpace = true
        for (i in stripped.indices) {
            val c = stripped[i]
            if (c <= ' ' || c == '，' || c == ',' || c == '。' || c == '！' || c == '!' || c == '？' || c == '?') {
                if (!prevSpace) { sb.append(' '); prevSpace = true }
            } else { sb.append(c); prevSpace = false }
        }
        if (sb.isNotEmpty() && sb[sb.length - 1] == ' ') sb.setLength(sb.length - 1)
        val res = sb.toString()
        for (p in noteLeadPrefixes) if (res.startsWith(p)) return res.substring(p.length).trimStart()
        return res
    }

    private fun removeAccountPhrase(text: String, word: String): String {
        var idx = text.indexOf(word, ignoreCase = true)
        if (idx < 0) return text
        val sb = StringBuilder(text.length)
        var cursor = 0
        while (idx >= 0) {
            var start = idx
            if (start > cursor && text[start - 1].let { it == '用' || it == '走' || it == '刷' || it == '从' || it == '在' }) start--
            var end = idx + word.length
            for (suf in accountWordSuffixes) if (text.startsWith(suf, end)) { end += suf.length; break }
            sb.append(text, cursor, start)
            cursor = end
            idx = text.indexOf(word, cursor, ignoreCase = true)
        }
        return sb.append(text, cursor, text.length).toString()
    }

    fun toLowerFast(s: String): String {
        for (i in s.indices) if (s[i] in 'A'..'Z') return s.lowercase()
        return s
    }
}
