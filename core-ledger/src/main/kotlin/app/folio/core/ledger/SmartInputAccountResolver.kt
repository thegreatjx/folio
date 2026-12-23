package app.folio.core.ledger

internal data class AccountResolution(
    val fromId: String?,
    val toId: String?,
    val conf: Float,
    val matchedWord: String?,
)

internal object SmartInputAccountResolver {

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
    private val accountWordSuffixes = arrayOf("储蓄卡", "信用卡", "银行卡", "银行", "支付", "卡")
    private val globalModPrefixes = arrayOf("全部", "统一", "一共", "都", "全")

    fun resolve(
        kind: ParsedEntryKind,
        textNoAmount: String,
        globalAccountHint: String?,
        explicitLast4: String?,
        accounts: List<ParserAccountHint>,
        defaultAccountId: String?,
    ): AccountResolution {
        val accSpace = if (globalAccountHint.isNullOrBlank()) textNoAmount else "$textNoAmount $globalAccountHint"
        val accLower = toLowerFast(accSpace)
        var matchedAcc: ParserAccountHint? = null
        var accConf = 0.72f
        var matchedAccWord: String? = null
        if (accounts.isEmpty()) {
            accConf = 0.4f
        } else {
            if (!explicitLast4.isNullOrBlank()) {
                accounts.firstOrNull { it.cardLast4 == explicitLast4 }?.let {
                    matchedAcc = it; accConf = 0.98f; matchedAccWord = explicitLast4
                }
            }
            if (matchedAcc == null) {
                var bestLen = 1
                for (a in accounts) {
                    if (a.name.length > bestLen && accLower.indexOf(toLowerFast(a.name)) >= 0) {
                        matchedAcc = a; bestLen = a.name.length; accConf = 0.95f; matchedAccWord = a.name
                    }
                }
            }
            if (matchedAcc == null) {
                val eIdx = bankAliasTable.matchEntryIndex(accLower)
                if (eIdx >= 0) {
                    val (canonical, aliases) = bankAliases[bankAliasTable.valueAt(eIdx)]
                    val hits = ArrayList<ParserAccountHint>(4)
                    for (a in accounts) {
                        val nL = toLowerFast(a.name)
                        val bL = a.bankName?.let(::toLowerFast)
                        var hit = nL.indexOf(canonical) >= 0 || (bL != null && bL.indexOf(canonical) >= 0)
                        if (!hit) for (al in aliases) if (nL.indexOf(al) >= 0 || (bL != null && bL.indexOf(al) >= 0)) { hit = true; break }
                        if (hit) hits.add(a)
                    }
                    // When the user simply says "微信" or "支付宝", prefer the wallet account over
                    // bundled wealth/credit sub-products (零钱通/余额宝/花呗), which have their own exact matches.
                    val narrowed = if (hits.size > 1) {
                        val filtered = when (canonical) {
                            "微信" -> hits.filter { !it.name.contains("零钱通") }
                            "支付宝" -> hits.filter { !it.name.contains("余额宝") && !it.name.contains("花呗") }
                            else -> hits
                        }
                        if (filtered.isNotEmpty()) filtered else hits
                    } else hits
                    if (narrowed.isNotEmpty()) {
                        val prefLiab = kind == ParsedEntryKind.REPAYMENT
                        val prefC = narrowed.firstOrNull { (prefLiab && it.isLiability) || (!prefLiab && it.id == defaultAccountId) }
                        matchedAcc = prefC ?: narrowed.first()
                        accConf = if (narrowed.size > 1) 0.52f else 0.92f
                        matchedAccWord = bankAliasTable.keywordAt(eIdx)
                    }
                }
            }
            if (matchedAcc == null) matchedAcc = accounts.firstOrNull { it.id == defaultAccountId } ?: accounts[0]
        }

        var fromAccId = matchedAcc?.id ?: defaultAccountId
        var toAccId: String? = null
        if (kind == ParsedEntryKind.REPAYMENT) {
            val liab = accounts.firstOrNull { it.isLiability && (matchedAcc == null || it.id == matchedAcc.id) } ?: accounts.firstOrNull { it.isLiability }
            val asset = accounts.firstOrNull { !it.isLiability && it.id == defaultAccountId } ?: accounts.firstOrNull { !it.isLiability }
            fromAccId = asset?.id ?: defaultAccountId
            toAccId = liab?.id
        } else if (kind == ParsedEntryKind.TRANSFER) {
            toAccId = accounts.firstOrNull { it.id != fromAccId }?.id
        }
        return AccountResolution(fromAccId, toAccId, accConf, matchedAccWord)
    }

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

    fun cleanNote(text: String, matchedAccountWord: String?): String {
        val stripped = if (!matchedAccountWord.isNullOrEmpty()) removeAccountPhrase(text, matchedAccountWord) else text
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
