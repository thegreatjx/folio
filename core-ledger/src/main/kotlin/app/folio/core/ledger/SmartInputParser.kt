package app.folio.core.ledger

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

enum class ParsedEntryKind { EXPENSE, INCOME, TRANSFER, REPAYMENT, REIMBURSE, LEND, BORROW, AA }
enum class ParsedField { AMOUNT, CATEGORY, ACCOUNT, DATE }

data class ParserAccountHint(
    val id: String, val name: String, val bankName: String? = null,
    val cardLast4: String? = null, val isLiability: Boolean = false,
)

data class ParserCategoryHint(val id: String, val name: String, val isIncome: Boolean)

data class ParsedEntry(
    val kind: ParsedEntryKind, val amount: Money?, val categoryId: String?, val categoryName: String?,
    val accountId: String?, val toAccountId: String?, val date: LocalDate, val note: String,
    val rawSegment: String, val confidence: Map<ParsedField, Float>, val suggestAa: Boolean = false,
) {
    fun isLowConfidence(field: ParsedField): Boolean = (confidence[field] ?: 1f) < 0.6f
}

/** Zero-HashMap 4-float confidence map: 1 tiny object instead of LinkedHashMap + 4 Pair + 4 Node + 4 boxed Float. */
private class ConfidenceMap(
    private val amt: Float, private val cat: Float, private val acc: Float, private val date: Float,
) : AbstractMap<ParsedField, Float>() {
    override val size: Int get() = 4
    override fun containsKey(key: ParsedField): Boolean = true
    override fun get(key: ParsedField): Float = when (key) {
        ParsedField.AMOUNT -> amt; ParsedField.CATEGORY -> cat; ParsedField.ACCOUNT -> acc; ParsedField.DATE -> date
    }
    override val entries: Set<Map.Entry<ParsedField, Float>>
        get() = setOf(
            java.util.AbstractMap.SimpleImmutableEntry(ParsedField.AMOUNT, amt),
            java.util.AbstractMap.SimpleImmutableEntry(ParsedField.CATEGORY, cat),
            java.util.AbstractMap.SimpleImmutableEntry(ParsedField.ACCOUNT, acc),
            java.util.AbstractMap.SimpleImmutableEntry(ParsedField.DATE, date),
        )
}

/** Compact zero-boxing open-addressed first-char table. Discards source lists after init (single copy in RAM). */
private class FastKeywordTable(entries: List<Pair<String, Int>>) {
    private val mask: Int
    private val keys: CharArray
    private val starts: IntArray
    private val ends: IntArray
    private val kws: Array<String>
    private val vals: IntArray

    init {
        val grouped = LinkedHashMap<Char, MutableList<Pair<String, Int>>>()
        for (e in entries) if (e.first.isNotEmpty()) grouped.getOrPut(e.first[0]) { ArrayList(2) }.add(e)
        var cap = 16; while (cap < grouped.size * 3) cap = cap shl 1
        mask = cap - 1; keys = CharArray(cap); starts = IntArray(cap) { -1 }; ends = IntArray(cap)
        val fk = ArrayList<String>(entries.size); val fv = ArrayList<Int>(entries.size)
        for ((ch, list) in grouped) {
            var slot = (ch.code * 0x9E3779B9.toInt()) and mask
            while (starts[slot] != -1) slot = (slot + 1) and mask
            keys[slot] = ch; starts[slot] = fk.size
            for (p in list) { fk.add(p.first); fv.add(p.second) }
            ends[slot] = fk.size
        }
        kws = fk.toTypedArray(); vals = fv.toIntArray()
    }

    private fun matchAt(lower: String, pos: Int, kw: String): Boolean {
        val kl = kw.length
        if (pos + kl > lower.length) return false
        if (kl == 2) return lower[pos + 1] == kw[1]
        for (k in 1 until kl) if (lower[pos + k] != kw[k]) return false
        return true
    }

    fun matchValue(lower: String): Int {
        val idx = matchEntryIndex(lower); return if (idx >= 0) vals[idx] else -1
    }

    fun matchEntryIndex(lower: String): Int {
        val len = lower.length
        for (i in 0 until len) {
            val ch = lower[i]
            var slot = (ch.code * 0x9E3779B9.toInt()) and mask
            while (true) {
                val st = starts[slot]; if (st == -1) break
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
                val st = starts[slot]; if (st == -1) break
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
        var bits = 0; val len = lower.length
        for (i in 0 until len) {
            val ch = lower[i]
            var slot = (ch.code * 0x9E3779B9.toInt()) and mask
            while (true) {
                val st = starts[slot]; if (st == -1) break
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

object SmartInputParser {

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
        "网商" to arrayOf("网商"), "微信" to arrayOf("微信", "wx", "零钱"), "零钱通" to arrayOf("零钱通"),
        "支付宝" to arrayOf("支付宝", "zfb"), "余额宝" to arrayOf("余额宝"), "花呗" to arrayOf("花呗"),
        "白条" to arrayOf("白条", "京东白条"), "现金" to arrayOf("现金", "纸币"),
    )

    private val expenseCatNames = arrayOf("交通", "餐饮", "购物", "日用", "居住", "娱乐", "通讯", "医疗", "人情", "学习", "订阅", "旅行", "手续费")
    private val incomeCatNames = arrayOf("工资", "奖金", "理财收益", "副业", "红包礼金")

    private const val BIT_REPAY = 1; private const val BIT_REIMBURSE = 2; private const val BIT_LEND = 4
    private const val BIT_BORROW = 8; private const val BIT_TRANSFER = 16; private const val BIT_INCOME = 32
    private const val BIT_AA_HINT = 64; private const val BIT_AA_KIND = 128

    // Build compact tables from transient literals so raw keyword arrays are GC'd (zero duplicate static memory)
    private val expenseKwTable = FastKeywordTable(buildList {
        fun add(idx: Int, vararg ws: String) { for (w in ws) add(w to idx) }
        add(0, "打车", "滴滴", "网约车", "出租车", "的士", "快车", "专车", "顺风车", "高德打车", "曹操", "t3",
            "地铁", "公交", "轻轨", "单车", "共享单车", "哈啰", "青桔", "美团单车", "高铁", "动车", "火车",
            "加油", "油费", "充电桩", "停车", "过路费", "高速", "洗车", "保养", "车费", "通勤", "轮渡")
        add(1, "早餐", "早饭", "午餐", "午饭", "晚餐", "晚饭", "夜宵", "宵夜", "吃饭", "干饭", "聚餐", "请客吃饭",
            "火锅", "烧烤", "烤肉", "麻辣烫", "冒菜", "米线", "拉面", "面条", "牛肉面", "盖饭", "快餐", "外卖",
            "奶茶", "咖啡", "瑞幸", "星巴克", "霸王茶姬", "喜茶", "蜜雪", "茶颜", "可乐", "饮料", "水果",
            "零食", "面包", "蛋糕", "甜品", "麦当劳", "肯德基", "汉堡", "披萨", "日料", "寿司", "炒菜", "食堂",
            "买菜", "菜市场", "生鲜", "盒马", "叮咚", "朴朴", "餐费", "饭钱", "喝茶", "酒水", "小龙虾")
        add(2, "淘宝", "天猫", "京东", "拼多多", "抖音商城", "网购", "买衣服", "衣服", "裤子", "鞋", "球鞋",
            "外套", "裙子", "包包", "护肤", "化妆品", "口红", "耳机", "手机", "电脑", "键盘", "鼠标", "数码",
            "电器", "家电", "家具", "首饰", "手表", "眼镜", "快递", "百货", "商场", "逛街", "礼物")
        add(3, "超市", "便利店", "711", "全家", "罗森", "美宜佳", "纸巾", "抽纸", "洗发水", "沐浴露", "牙膏",
            "牙刷", "洗衣液", "垃圾袋", "日用品", "生活用品", "理发", "剪头发", "洗护", "清洁", "电池")
        add(4, "房租", "租金", "房贷", "物业", "物业费", "水费", "电费", "水电", "燃气", "煤气", "暖气",
            "取暖费", "宽带", "维修", "装修", "保洁", "家政")
        add(5, "电影", "电影票", "影院", "游戏", "充值游戏", "steam", "switch", "剧本杀", "密室", "ktv",
            "唱歌", "酒吧", "网吧", "演唱会", "音乐节", "演出", "门票", "游乐园", "台球", "保龄球", "健身",
            "羽毛球", "游泳", "桌游", "按摩", "足浴", "洗脚")
        add(6, "话费", "充话费", "流量", "手机费", "联通", "移动", "电信", "宽带费", "电话费")
        add(7, "医院", "挂号", "看病", "买药", "药店", "药房", "体检", "牙科", "洗牙", "补牙", "诊所",
            "医疗", "打针", "输液", "保健品", "感冒药")
        add(8, "份子钱", "随礼", "礼金", "发红包", "给爸妈", "孝敬", "送礼", "请客", "人情", "过节")
        add(9, "买书", "书本", "图书", "课程", "网课", "培训", "报名费", "考试", "文具", "笔记本", "学费", "资料")
        add(10, "会员", "vip", "月卡", "季卡", "年卡", "icloud", "chatgpt", "claude", "spotify", "netflix",
            "youtube", "b站大会员", "大会员", "网易云", "qq音乐", "腾讯视频", "爱奇艺", "优酷", "wps",
            "云盘", "百度网盘", "服务器", "域名", "订阅", "梯子", "机场")
        add(11, "机票", "飞机", "酒店", "民宿", "宾馆", "住宿", "旅游", "旅行", "景区", "签证", "出游", "跟团")
        add(12, "手续费", "提现费", "年费", "利息", "违约金")
    })

    private val incomeKwTable = FastKeywordTable(buildList {
        fun add(idx: Int, vararg ws: String) { for (w in ws) add(w to idx) }
        add(0, "工资", "发薪", "薪水", "薪资", "月薪", "底薪", "发工资", "发钱")
        add(1, "奖金", "年终奖", "绩效", "提成", "分红", "津贴", "补贴", "餐补", "房补")
        add(2, "利息", "理财", "基金", "股票", "分红", "收益", "股息", "国债", "余额宝收益")
        add(3, "副业", "外包", "兼职", "稿费", "接单", "闲鱼", "卖二手", "回血")
        add(4, "收红包", "收到红包", "红包", "压岁钱", "礼金", "转账收款")
    })

    private val bankAliasTable = FastKeywordTable(bankAliases.flatMapIndexed { i, (_, a) -> a.map { it to i } })

    private val triggerTable = FastKeywordTable(buildList {
        fun add(bit: Int, vararg ws: String) { for (w in ws) add(w to bit) }
        add(BIT_REPAY, "还信用卡", "信用卡还款", "还花呗", "还白条", "还款")
        add(BIT_REIMBURSE, "报销", "垫付", "公司垫付", "代垫")
        add(BIT_LEND, "借给", "借出")
        add(BIT_BORROW, "借入", "借了")
        add(BIT_TRANSFER, "转到", "转给", "转入", "转账", "提现", "充值到", "存到")
        add(BIT_INCOME, "工资", "发薪", "收到", "入账", "奖金", "年终奖", "提成", "分红", "收益", "兼职", "卖二手", "闲鱼", "收到红包", "退款", "退回")
        add(BIT_AA_HINT, "和朋友", "跟朋友", "和同事", "聚餐", "平摊", "aa")
        add(BIT_AA_KIND, "aa分摊", "aa制")
    })

    private val relativeDateOffsets = longArrayOf(-3L, -2L, -1L, -1L, -1L, 0L, 0L, 0L, 0L, 0L)
    private val relativeDateTable = FastKeywordTable(
        listOf("大前天", "前天", "昨晚", "昨天", "昨日", "今天", "今日", "今晚", "早上", "刚才").mapIndexed { i, w -> w to i }
    )
    private val noteLeadPrefixes = arrayOf("花了", "花费", "消费", "付了", "买了", "支出", "收入", "用了")
    private val accountWordSuffixes = arrayOf("储蓄卡", "信用卡", "银行卡", "银行", "支付", "卡")
    private val globalModPrefixes = arrayOf("全部", "统一", "一共", "都", "全")
    private val POW10 = longArrayOf(1L, 10L, 100L, 1_000L, 10_000L)

    fun parse(
        input: String,
        accounts: List<ParserAccountHint>,
        categories: List<ParserCategoryHint>,
        defaultAccountId: String?,
        today: LocalDate = LocalDate.now(),
    ): List<ParsedEntry> {
        val raw = input.trim()
        if (raw.isEmpty()) return emptyList()

        var working = raw
        var globalAccountHint: String? = null
        val gmIdx = findGlobalModifier(working)
        if (gmIdx >= 0) {
            globalAccountHint = working.substring((gmIdx ushr 16) + 1)
            working = working.substring(0, gmIdx and 0xFFFF).trim()
        }
        if (working.isEmpty()) return emptyList()

        // Fast path: check if there are any explicit delimiters or multiple amounts
        var hasDelim = false
        for (i in working.indices) {
            val c = working[i]
            if (c == '\n' || c == ';' || c == '；' || c == '、') { hasDelim = true; break }
        }
        if (!hasDelim) {
            val multiEnds = findMultiAmountEnds(working)
            if (multiEnds == null) {
                return listOf(parseSegment(working, today, today, globalAccountHint, accounts, categories, defaultAccountId).first)
            }
            val out = ArrayList<ParsedEntry>(multiEnds.size)
            var carry = today; var cursor = 0
            for (idx in multiEnds.indices) {
                val segEnd = if (idx == multiEnds.lastIndex) working.length else multiEnds[idx]
                if (segEnd <= cursor) continue
                val piece = trimCommasAndSpace(working, cursor, segEnd)
                if (piece.isNotEmpty()) {
                    val (entry, nextCarry) = parseSegment(piece, carry, today, globalAccountHint, accounts, categories, defaultAccountId)
                    carry = nextCarry; out.add(entry)
                }
                cursor = segEnd
            }
            return out
        }

        val results = ArrayList<ParsedEntry>(4)
        var carry = today; var chunkStart = 0; val wLen = working.length
        for (i in 0..wLen) {
            if (i == wLen || working[i] == '\n' || working[i] == ';' || working[i] == '；' || working[i] == '、') {
                if (i > chunkStart) {
                    val chunk = working.substring(chunkStart, i).trim()
                    if (chunk.isNotEmpty()) {
                        val ends = findMultiAmountEnds(chunk)
                        if (ends == null) {
                            val (e, nc) = parseSegment(chunk, carry, today, globalAccountHint, accounts, categories, defaultAccountId)
                            carry = nc; results.add(e)
                        } else {
                            var cursor = 0
                            for (idx in ends.indices) {
                                val segEnd = if (idx == ends.lastIndex) chunk.length else ends[idx]
                                if (segEnd <= cursor) continue
                                val piece = trimCommasAndSpace(chunk, cursor, segEnd)
                                if (piece.isNotEmpty()) {
                                    val (e, nc) = parseSegment(piece, carry, today, globalAccountHint, accounts, categories, defaultAccountId)
                                    carry = nc; results.add(e)
                                }
                                cursor = segEnd
                            }
                        }
                    }
                }
                chunkStart = i + 1
            }
        }
        return results
    }

    private fun parseSegment(
        rawSegment: String, carryDate: LocalDate, today: LocalDate, globalAccountHint: String?,
        accounts: List<ParserAccountHint>, categories: List<ParserCategoryHint>, defaultAccountId: String?,
    ): Pair<ParsedEntry, LocalDate> {
        // 1. Date extraction (zero-regex)
        var parsedDate = carryDate; var hasExplicitDate = false; var textWithoutDate = rawSegment
        val dRes = extractDateRange(rawSegment, today)
        if (dRes != null) {
            parsedDate = dRes.date; hasExplicitDate = true
            textWithoutDate = removeRangeTrimmed(rawSegment, dRes.start, dRes.end)
        }
        val nextCarry = if (hasExplicitDate) parsedDate else carryDate
        val lower = toLowerFast(textWithoutDate)

        // 2. Card last4
        var explicitLast4: String? = null; var textNoCard = textWithoutDate
        val cardIdx = findCardLast4(textWithoutDate)
        if (cardIdx >= 0) {
            val dStart = cardIdx ushr 16
            explicitLast4 = textWithoutDate.substring(dStart, dStart + 4)
            textNoCard = textWithoutDate.substring(0, cardIdx and 0xFFFF) + textWithoutDate.substring(dStart + 4)
        }

        // 3. Amount (packed scan, zero Span object)
        var amtMinor = 0L; var amtStart = -1; var amtEnd = -1
        val len = textNoCard.length
        var i = 0
        while (i < len) {
            val c = textNoCard[i]
            if (c == '¥' || c == '￥' || c in '0'..'9') {
                val end = scanNumericEnd(textNoCard, i)
                if (end > i) {
                    val m = lastScannedMinor
                    if (m > 0L) { amtMinor = m; amtStart = i; amtEnd = end; break }
                    i = end; continue
                }
            }
            i++
        }
        if (amtMinor <= 0L) {
            i = 0
            while (i < len) {
                if (isChineseNumChar(textNoCard[i])) {
                    val end = scanChineseEnd(textNoCard, i)
                    if (end > i && lastScannedMinor > 0L) { amtMinor = lastScannedMinor; amtStart = i; amtEnd = end; break }
                }
                i++
            }
        }
        val amount = if (amtMinor > 0L) Money(amtMinor) else null
        val textNoAmount = if (amtStart >= 0) removeRangeTrimmed(textNoCard, amtStart, amtEnd) else textNoCard.trim()

        // 4. Kind + AA hint in single scan
        val bits = triggerTable.matchBitmask(lower)
        val kind = when {
            (bits and BIT_REPAY) != 0 || hasRepayPattern(textNoAmount) -> ParsedEntryKind.REPAYMENT
            (bits and BIT_REIMBURSE) != 0 -> ParsedEntryKind.REIMBURSE
            (bits and BIT_LEND) != 0 -> ParsedEntryKind.LEND
            (bits and BIT_BORROW) != 0 || hasBorrowPattern(textNoAmount) -> ParsedEntryKind.BORROW
            (bits and BIT_TRANSFER) != 0 -> ParsedEntryKind.TRANSFER
            (bits and BIT_AA_KIND) != 0 || lower.startsWith("aa") -> ParsedEntryKind.AA
            (bits and BIT_INCOME) != 0 -> ParsedEntryKind.INCOME
            else -> ParsedEntryKind.EXPENSE
        }
        val isIncome = kind == ParsedEntryKind.INCOME

        // 5. Account match (zero ignoreCase/Triple overhead)
        val accSpace = if (globalAccountHint.isNullOrBlank()) textNoAmount else "$textNoAmount $globalAccountHint"
        val accLower = toLowerFast(accSpace)
        var matchedAcc: ParserAccountHint? = null; var accConf = 0.72f; var matchedAccWord: String? = null
        if (accounts.isEmpty()) {
            accConf = 0.4f
        } else {
            if (!explicitLast4.isNullOrBlank()) {
                for (i in accounts.indices) {
                    val a = accounts[i]
                    if (a.cardLast4 == explicitLast4) { matchedAcc = a; accConf = 0.98f; matchedAccWord = explicitLast4; break }
                }
            }
            if (matchedAcc == null) {
                var bestLen = 1
                for (i in accounts.indices) {
                    val a = accounts[i]
                    if (a.name.length > bestLen && accLower.indexOf(toLowerFast(a.name)) >= 0) {
                        matchedAcc = a; bestLen = a.name.length; accConf = 0.95f; matchedAccWord = a.name
                    }
                }
            }
            if (matchedAcc == null) {
                val eIdx = bankAliasTable.matchEntryIndex(accLower)
                if (eIdx >= 0) {
                    val (canonical, aliases) = bankAliases[bankAliasTable.valueAt(eIdx)]
                    var firstC: ParserAccountHint? = null; var prefC: ParserAccountHint? = null; var cCnt = 0
                    val prefLiab = kind == ParsedEntryKind.REPAYMENT
                    for (i in accounts.indices) {
                        val a = accounts[i]
                        val nL = toLowerFast(a.name); val bL = a.bankName?.let(::toLowerFast)
                        var hit = nL.indexOf(canonical) >= 0 || (bL != null && bL.indexOf(canonical) >= 0)
                        if (!hit) for (al in aliases) if (nL.indexOf(al) >= 0 || (bL != null && bL.indexOf(al) >= 0)) { hit = true; break }
                        if (hit) {
                            cCnt++
                            if (firstC == null) firstC = a
                            if (prefC == null && ((prefLiab && a.isLiability) || (!prefLiab && a.id == defaultAccountId))) prefC = a
                        }
                    }
                    if (firstC != null) {
                        matchedAcc = prefC ?: firstC
                        accConf = if (cCnt > 1) 0.52f else 0.92f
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
            fromAccId = asset?.id ?: defaultAccountId; toAccId = liab?.id
        } else if (kind == ParsedEntryKind.TRANSFER) {
            toAccId = accounts.firstOrNull { it.id != fromAccId }?.id
        }

        // 6. Category match (indexed loop + fast indexOf)
        val catLower = toLowerFast(textNoAmount)
        var catHint: ParserCategoryHint? = null; var catConf = 0.3f
        var firstPool: ParserCategoryHint? = null; var otherPool: ParserCategoryHint? = null
        for (i in categories.indices) {
            val c = categories[i]
            if (c.isIncome != isIncome) continue
            if (firstPool == null) firstPool = c
            if (otherPool == null && c.name.indexOf("其他") >= 0) otherPool = c
            if (catLower.indexOf(toLowerFast(c.name)) >= 0) { catHint = c; catConf = 0.96f; break }
        }
        if (catHint == null && firstPool != null) {
            val cIdx = if (isIncome) incomeKwTable.matchValue(catLower) else expenseKwTable.matchValue(catLower)
            if (cIdx >= 0) {
                val targetName = if (isIncome) incomeCatNames[cIdx] else expenseCatNames[cIdx]
                for (i in categories.indices) {
                    val c = categories[i]
                    if (c.isIncome == isIncome && (c.name.indexOf(targetName) >= 0 || targetName.indexOf(c.name) >= 0)) {
                        catHint = c; catConf = 0.92f; break
                    }
                }
            }
            if (catHint == null) { catHint = otherPool ?: firstPool; catConf = 0.45f }
        }

        var note = cleanNote(textNoAmount, matchedAccWord)
        if (note.isEmpty() && catHint != null) note = catHint.name

        val entry = ParsedEntry(
            kind = kind, amount = amount, categoryId = catHint?.id, categoryName = catHint?.name,
            accountId = fromAccId, toAccountId = toAccId, date = parsedDate, note = note,
            rawSegment = rawSegment,
            confidence = ConfidenceMap(if (amount != null) 0.98f else 0.2f, catConf, accConf, if (hasExplicitDate) 0.98f else 0.85f),
            suggestAa = kind == ParsedEntryKind.EXPENSE && (bits and BIT_AA_HINT) != 0,
        )
        return entry to nextCarry
    }

    // Thread-local scratch scalar avoids returning wrapper objects from scan helpers
    private val tlMinor = ThreadLocal.withInitial { LongArray(1) }
    private var lastScannedMinor: Long
        get() = tlMinor.get()[0]
        set(v) { tlMinor.get()[0] = v }

    private fun findMultiAmountEnds(chunk: String): IntArray? {
        val len = chunk.length
        var ends: IntArray? = null; var count = 0; var i = 0
        while (i < len) {
            val c = chunk[i]
            if (c == '¥' || c == '￥' || c in '0'..'9') {
                val e = scanNumericEnd(chunk, i)
                if (e > i) {
                    val isDateOrCard = (e < len && (chunk[e] == '月' || chunk[e] == '日' || chunk[e] == '号')) ||
                        (i >= 2 && (chunk.startsWith("尾号", i - 2) || chunk.startsWith("卡号", i - 2))) ||
                        (e - i == 4 && hasCardPrefix(chunk, i))
                    if (!isDateOrCard) {
                        if (ends == null) ends = IntArray(4)
                        if (count == ends.size) ends = ends.copyOf(count * 2)
                        ends[count++] = e
                    }
                    i = e; continue
                }
            } else if (isChineseNumChar(c)) {
                val e = scanChineseEnd(chunk, i)
                if (e > i) {
                    if (ends == null) ends = IntArray(4)
                    if (count == ends.size) ends = ends.copyOf(count * 2)
                    ends[count++] = e
                    i = e; continue
                }
            }
            i++
        }
        return if (count <= 1) null else ends!!.copyOf(count)
    }

    private fun scanNumericEnd(s: String, startPos: Int): Int {
        val len = s.length; var i = startPos
        if (i > 0 && (s[i - 1] in '0'..'9' || s[i - 1] == '.')) return -1
        if (s[i] == '¥' || s[i] == '￥') { i++; while (i < len && s[i] <= ' ') i++; if (i >= len || s[i] !in '0'..'9') return -1 }
        var intPart = 0L; var intDigits = 0
        while (i < len && s[i] in '0'..'9') {
            intPart = intPart * 10L + (s[i] - '0')
            if (++intDigits > 8) return -1
            i++
        }
        if (intDigits == 0) return -1
        var fracPart = 0L; var fracDigits = 0; var sawDot = false
        if (i < len && s[i] == '.') {
            if (i + 1 < len && s[i + 1] in '0'..'9') {
                sawDot = true; i++
                while (i < len && s[i] in '0'..'9') {
                    if (++fracDigits > 2) return -1
                    fracPart = fracPart * 10L + (s[i] - '0'); i++
                }
            } else return -1
        }
        if (i < len && (s[i] in '0'..'9' || s[i] == '.')) return -1

        var end = i; var j = i; while (j < len && s[j] <= ' ') j++
        var mult = 1L
        if (j < len) when (s[j]) { '万', 'w', 'W' -> { mult = 10_000L; j++; end = j }; '千', 'k', 'K' -> { mult = 1_000L; j++; end = j } }
        var k = j; while (k < len && s[k] <= ' ') k++
        var maoMinor = 0L
        if (k < len) {
            val u2 = s[k]
            if (u2 == '元') end = k + 1
            else if (u2 == '块') {
                end = k + 1; var mPos = k + 1; while (mPos < len && s[mPos] <= ' ') mPos++
                if (mPos < len && s[mPos] in '0'..'9') {
                    val mStart = mPos; var mVal = 0L; var mDigits = 0
                    while (mPos < len && s[mPos] in '0'..'9' && mDigits < 2) { mVal = mVal * 10L + (s[mPos] - '0'); mDigits++; mPos++ }
                    if (mPos >= len || (s[mPos] !in '0'..'9' && s[mPos] != '.')) {
                        if (!sawDot && mult == 1L) maoMinor = if (mDigits == 1) mVal * 1_000L else mVal * 100L
                        var mEnd = mPos; while (mEnd < len && s[mEnd] <= ' ') mEnd++
                        end = if (mEnd < len && s[mEnd] == '毛') mEnd + 1 else mPos
                    } else end = mStart
                }
            } else if ((u2 == 'r' || u2 == 'R') && k + 2 < len && (s[k + 1] == 'm' || s[k + 1] == 'M') && (s[k + 2] == 'b' || s[k + 2] == 'B')) end = k + 3
        }
        if (end < len && (s[end] in '0'..'9' || s[end] == '.')) return -1
        var minor = intPart * Money.SCALE + fracPart * POW10[4 - fracDigits]
        if (mult != 1L) { if (minor > Long.MAX_VALUE / mult) { lastScannedMinor = 0L; return end }; minor *= mult }
        lastScannedMinor = minor + maoMinor
        return end
    }

    private fun scanChineseEnd(s: String, startPos: Int): Int {
        val len = s.length; var i = startPos
        while (i < len && isChineseNumChar(s[i])) i++
        val numEnd = i; if (numEnd == startPos) return -1
        while (i < len && s[i] <= ' ') i++
        if (i >= len || (s[i] != '块' && s[i] != '元')) return -1
        val minor = parseChineseNumber(s, startPos, numEnd) ?: return -1
        lastScannedMinor = minor
        return i + 1
    }

    private fun findGlobalModifier(s: String): Int {
        val len = s.length; if (len < 4) return -1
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

    private fun findCardLast4(s: String): Int {
        val len = s.length
        for (i in 0 until len - 5) {
            if ((s[i] == '尾' || s[i] == '卡') && s[i + 1] == '号') {
                var j = i + 2; while (j < len && s[j] <= ' ') j++
                if (j + 4 <= len && s[j] in '0'..'9' && s[j + 1] in '0'..'9' && s[j + 2] in '0'..'9' && s[j + 3] in '0'..'9') return (j shl 16) or i
            }
        }
        return -1
    }

    private class DateHit(val date: LocalDate, val start: Int, val end: Int)

    private fun extractDateRange(text: String, today: LocalDate): DateHit? {
        val len = text.length
        // Single-pass quick pre-scan detects which date markers even exist (90% of inputs exit in ~5ns!)
        var mIdx = -1; var hIdx = -1; var hasRel = false; var hasWk = false
        for (i in 0 until len) {
            when (text[i]) {
                '月' -> if (mIdx < 0) mIdx = i
                '号' -> if (hIdx < 0) hIdx = i
                '周', '星' -> hasWk = true
                '大', '前', '昨', '今', '早', '刚' -> hasRel = true
            }
        }
        if (mIdx > 0 && text[mIdx - 1] in '0'..'9') {
            var mStart = mIdx - 1; if (mStart > 0 && text[mStart - 1] in '0'..'9') mStart--
            var dEnd = mIdx + 1
            if (dEnd < len && text[dEnd] in '0'..'9') {
                dEnd++; if (dEnd < len && text[dEnd] in '0'..'9') dEnd++
                val month = parseSmallInt(text, mStart, mIdx).coerceIn(1, 12)
                val day = parseSmallInt(text, mIdx + 1, dEnd).coerceIn(1, LocalDate.of(today.year, month, 1).lengthOfMonth())
                val fullEnd = if (dEnd < len && (text[dEnd] == '日' || text[dEnd] == '号')) dEnd + 1 else dEnd
                return DateHit(LocalDate.of(today.year, month, day), mStart, fullEnd)
            }
        }
        if (hasRel) {
            val packed = relativeDateTable.matchPosAndEntry(text)
            if (packed >= 0) {
                val idx = packed ushr 16; val entry = packed and 0xFFFF
                val w = relativeDateTable.keywordAt(entry)
                return DateHit(today.plusDays(relativeDateOffsets[relativeDateTable.valueAt(entry)]), idx, idx + w.length)
            }
        }
        if (hasWk) {
            for (i in 0 until len - 1) {
                val dp = when { text[i] == '周' -> i + 1; text[i] == '星' && i + 2 < len && text[i + 1] == '期' -> i + 2; else -> -1 }
                if (dp in 1 until len) {
                    val dow = when (text[dp]) {
                        '一' -> DayOfWeek.MONDAY; '二' -> DayOfWeek.TUESDAY; '三' -> DayOfWeek.WEDNESDAY
                        '四' -> DayOfWeek.THURSDAY; '五' -> DayOfWeek.FRIDAY; '六' -> DayOfWeek.SATURDAY
                        '日', '天' -> DayOfWeek.SUNDAY; else -> null
                    }
                    if (dow != null) {
                        val isLast = i > 0 && text[i - 1] == '上'
                        var target = today.with(TemporalAdjusters.previousOrSame(dow))
                        if (isLast) target = target.minusWeeks(1)
                        return DateHit(target, if (isLast) i - 1 else i, dp + 1)
                    }
                }
            }
        }
        if (hIdx > 0 && text[hIdx - 1] in '0'..'9') {
            var dStart = hIdx - 1; if (dStart > 0 && text[dStart - 1] in '0'..'9') dStart--
            if (dStart == 0 || text[dStart - 1] !in '0'..'9') {
                return DateHit(today.withDayOfMonth(parseSmallInt(text, dStart, hIdx).coerceIn(1, today.lengthOfMonth())), dStart, hIdx + 1)
            }
        }
        return null
    }

    private fun parseChineseNumber(raw: String, start: Int, end: Int): Long? {
        var dotIdx = -1; for (i in start until end) if (raw[i] == '点') { dotIdx = i; break }
        val intEnd = if (dotIdx >= 0) dotIdx else end; val fracStart = if (dotIdx >= 0) dotIdx + 1 else end
        if (intEnd == start && fracStart == end) return null
        var total = 0L; var cur = 0L; var lastU = 1L; var sawU = false; var sawZ = false
        for (i in start until intEnd) {
            val ch = raw[i]
            val d = when (ch) { '零' -> 0; '一' -> 1; '二', '两' -> 2; '三' -> 3; '四' -> 4; '五' -> 5; '六' -> 6; '七' -> 7; '八' -> 8; '九' -> 9; else -> -1 }
            if (d >= 0) { if (d == 0) { sawZ = true; cur = 0L } else cur = d.toLong(); continue }
            val u = when (ch) { '十' -> 10L; '百' -> 100L; '千' -> 1_000L; '万' -> 10_000L; else -> 0L }
            if (u == 0L) return null
            sawU = true; sawZ = false; if (cur == 0L && u == 10L) cur = 1L
            total = try { if (u == 10_000L) Math.multiplyExact(Math.addExact(total, cur), 10_000L) else Math.addExact(total, Math.multiplyExact(cur, u)) } catch (_: ArithmeticException) { return null }
            lastU = u; cur = 0L
        }
        if (cur > 0L) total = try { Math.addExact(total, if (sawU && !sawZ && lastU >= 100L) cur * (lastU / 10L) else cur) } catch (_: ArithmeticException) { return null }
        var fracMinor = 0L; var place = 1_000L
        for (i in fracStart until end) {
            val d = when (raw[i]) { '零' -> 0; '一' -> 1; '二', '两' -> 2; '三' -> 3; '四' -> 4; '五' -> 5; '六' -> 6; '七' -> 7; '八' -> 8; '九' -> 9; else -> -1 }
            if (d < 0) return null
            if (place > 0L) { fracMinor += d * place; place /= 10L }
        }
        val minor = try { Math.addExact(Math.multiplyExact(total, Money.SCALE), fracMinor) } catch (_: ArithmeticException) { return null }
        return if (minor > 0L) minor else null
    }

    private fun cleanNote(text: String, matchedAccountWord: String?): String {
        val stripped = if (!matchedAccountWord.isNullOrEmpty()) removeAccountPhrase(text, matchedAccountWord) else text
        val sb = StringBuilder(stripped.length); var prevSpace = true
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
        var idx = text.indexOf(word); if (idx < 0) return text
        val sb = StringBuilder(text.length); var cursor = 0
        while (idx >= 0) {
            var start = idx
            if (start > cursor && text[start - 1].let { it == '用' || it == '走' || it == '刷' || it == '从' || it == '在' }) start--
            var end = idx + word.length
            for (suf in accountWordSuffixes) if (text.startsWith(suf, end)) { end += suf.length; break }
            sb.append(text, cursor, start); cursor = end; idx = text.indexOf(word, cursor)
        }
        return sb.append(text, cursor, text.length).toString()
    }

    private fun isChineseNumChar(ch: Char): Boolean = ch == '零' || ch == '一' || ch == '二' || ch == '两' || ch == '三' ||
        ch == '四' || ch == '五' || ch == '六' || ch == '七' || ch == '八' || ch == '九' || ch == '十' || ch == '百' || ch == '千' || ch == '万' || ch == '点'

    private fun hasCardPrefix(s: String, idx: Int): Boolean {
        for (i in (idx - 3).coerceAtLeast(0) until idx) if (s[i] == '卡' || s[i] == '行') return true
        return false
    }

    private fun hasRepayPattern(t: String): Boolean {
        var idx = t.indexOf('还')
        while (idx >= 0) {
            for (j in idx + 1..(idx + 7).coerceAtMost(t.length)) if (t.startsWith("信用卡", j) || t.startsWith("花呗", j) || t.startsWith("白条", j)) return true
            idx = t.indexOf('还', idx + 1)
        }
        return false
    }

    private fun hasBorrowPattern(t: String): Boolean {
        var idx = t.indexOf('向')
        while (idx >= 0) {
            for (j in idx + 2..(idx + 5).coerceAtMost(t.length - 1)) if (t[j] == '借') return true
            idx = t.indexOf('向', idx + 1)
        }
        return false
    }

    private fun parseSmallInt(s: String, start: Int, end: Int): Int { var v = 0; for (i in start until end) v = v * 10 + (s[i] - '0'); return v }
    private fun toLowerFast(s: String): String { for (i in s.indices) if (s[i] in 'A'..'Z') return s.lowercase(); return s }
    private fun trimCommasAndSpace(s: String, start: Int, end: Int): String {
        var a = start; var b = end
        while (a < b && (s[a] <= ' ' || s[a] == ',' || s[a] == '，')) a++
        while (b > a && (s[b - 1] <= ' ' || s[b - 1] == ',' || s[b - 1] == '，')) b--
        return if (a >= b) "" else s.substring(a, b)
    }
    private fun removeRangeTrimmed(s: String, start: Int, end: Int): String = when {
        start == 0 -> s.substring(end).trim()
        end == s.length -> s.substring(0, start).trim()
        else -> (s.substring(0, start) + s.substring(end)).trim()
    }
}
