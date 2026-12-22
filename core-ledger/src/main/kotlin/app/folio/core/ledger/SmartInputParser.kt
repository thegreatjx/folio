package app.folio.core.ledger

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

enum class ParsedEntryKind {
    EXPENSE,
    INCOME,
    TRANSFER,
    REPAYMENT,
    REIMBURSE,
    LEND,
    BORROW,
    AA,
}

enum class ParsedField {
    AMOUNT,
    CATEGORY,
    ACCOUNT,
    DATE,
}

data class ParserAccountHint(
    val id: String,
    val name: String,
    val bankName: String? = null,
    val cardLast4: String? = null,
    val isLiability: Boolean = false,
)

data class ParserCategoryHint(
    val id: String,
    val name: String,
    val isIncome: Boolean,
)

data class ParsedEntry(
    val kind: ParsedEntryKind,
    val amount: Money?,
    val categoryId: String?,
    val categoryName: String?,
    val accountId: String?,
    val toAccountId: String?,
    val date: LocalDate,
    val note: String,
    val rawSegment: String,
    val confidence: Map<ParsedField, Float>,
    val suggestAa: Boolean = false,
) {
    fun isLowConfidence(field: ParsedField): Boolean = (confidence[field] ?: 1f) < 0.6f
}

/**
 * Zero-boxing open-addressed first-char table for O(L) substring keyword lookup.
 */
private class FastKeywordTable(entries: List<Pair<String, Int>>) {
    private val mask: Int
    private val keys: CharArray
    private val starts: IntArray
    private val ends: IntArray
    private val kws: Array<String>
    private val vals: IntArray

    init {
        val grouped = LinkedHashMap<Char, MutableList<Pair<String, Int>>>()
        for (e in entries) {
            if (e.first.isNotEmpty()) grouped.getOrPut(e.first[0]) { ArrayList(2) }.add(e)
        }
        var cap = 16
        while (cap < grouped.size * 3) cap = cap shl 1
        mask = cap - 1
        keys = CharArray(cap)
        starts = IntArray(cap) { -1 }
        ends = IntArray(cap)
        val flatKws = ArrayList<String>(entries.size)
        val flatVals = ArrayList<Int>(entries.size)
        for ((ch, list) in grouped) {
            var slot = (ch.code * 0x9E3779B9.toInt()) and mask
            while (starts[slot] != -1) slot = (slot + 1) and mask
            keys[slot] = ch
            starts[slot] = flatKws.size
            for (p in list) {
                flatKws.add(p.first)
                flatVals.add(p.second)
            }
            ends[slot] = flatKws.size
        }
        kws = flatKws.toTypedArray()
        vals = flatVals.toIntArray()
    }

    fun matchValue(lower: String): Int {
        val len = lower.length
        for (i in 0 until len) {
            val ch = lower[i]
            var slot = (ch.code * 0x9E3779B9.toInt()) and mask
            while (true) {
                val st = starts[slot]
                if (st == -1) break
                if (keys[slot] == ch) {
                    val en = ends[slot]
                    for (j in st until en) {
                        if (lower.startsWith(kws[j], i)) return vals[j]
                    }
                    break
                }
                slot = (slot + 1) and mask
            }
        }
        return -1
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
                    for (j in st until en) {
                        if (lower.startsWith(kws[j], i)) return j
                    }
                    break
                }
                slot = (slot + 1) and mask
            }
        }
        return -1
    }

    /** Returns bitmask of all trigger bits matched in a single scan over [lower]. */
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
                    for (j in st until en) {
                        if (lower.startsWith(kws[j], i)) bits = bits or vals[j]
                    }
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
        "招商" to arrayOf("招商", "招行", "cmb"),
        "工商" to arrayOf("工商", "工行", "宇宙行", "icbc"),
        "建设" to arrayOf("建设", "建行", "ccb"),
        "农业" to arrayOf("农业", "农行", "abc"),
        "中国" to arrayOf("中国银行", "中行", "boc"),
        "交通" to arrayOf("交通银行", "交行", "bocom"),
        "邮储" to arrayOf("邮储", "邮政", "psbc"),
        "平安" to arrayOf("平安", "pab"),
        "中信" to arrayOf("中信", "citic"),
        "浦发" to arrayOf("浦发", "spdb"),
        "光大" to arrayOf("光大", "ceb"),
        "民生" to arrayOf("民生", "cmbc"),
        "兴业" to arrayOf("兴业", "cib"),
        "广发" to arrayOf("广发", "cgb"),
        "华夏" to arrayOf("华夏", "hxb"),
        "北京" to arrayOf("北京银行", "京行"),
        "上海" to arrayOf("上海银行"),
        "宁波" to arrayOf("宁波银行"),
        "江苏" to arrayOf("江苏银行"),
        "杭州" to arrayOf("杭州银行"),
        "南京" to arrayOf("南京银行"),
        "微众" to arrayOf("微众"),
        "网商" to arrayOf("网商"),
        "微信" to arrayOf("微信", "wx", "零钱"),
        "零钱通" to arrayOf("零钱通"),
        "支付宝" to arrayOf("支付宝", "zfb"),
        "余额宝" to arrayOf("余额宝"),
        "花呗" to arrayOf("花呗"),
        "白条" to arrayOf("白条", "京东白条"),
        "现金" to arrayOf("现金", "纸币"),
    )

    private val expenseCatNames: Array<String> = arrayOf(
        "交通", "餐饮", "购物", "日用", "居住", "娱乐", "通讯", "医疗", "人情", "学习", "订阅", "旅行", "手续费"
    )
    private val expenseKeywords: Array<Array<String>> = arrayOf(
        arrayOf(
            "打车", "滴滴", "网约车", "出租车", "的士", "快车", "专车", "顺风车", "高德打车", "曹操", "t3",
            "地铁", "公交", "轻轨", "单车", "共享单车", "哈啰", "青桔", "美团单车", "高铁", "动车", "火车",
            "加油", "油费", "充电桩", "停车", "过路费", "高速", "洗车", "保养", "车费", "通勤", "轮渡",
        ),
        arrayOf(
            "早餐", "早饭", "午餐", "午饭", "晚餐", "晚饭", "夜宵", "宵夜", "吃饭", "干饭", "聚餐", "请客吃饭",
            "火锅", "烧烤", "烤肉", "麻辣烫", "冒菜", "米线", "拉面", "面条", "牛肉面", "盖饭", "快餐", "外卖",
            "奶茶", "咖啡", "瑞幸", "星巴克", "霸王茶姬", "喜茶", "蜜雪", "茶颜", "可乐", "饮料", "水果",
            "零食", "面包", "蛋糕", "甜品", "麦当劳", "肯德基", "汉堡", "披萨", "日料", "寿司", "炒菜", "食堂",
            "买菜", "菜市场", "生鲜", "盒马", "叮咚", "朴朴", "餐费", "饭钱", "喝茶", "酒水", "小龙虾",
        ),
        arrayOf(
            "淘宝", "天猫", "京东", "拼多多", "抖音商城", "网购", "买衣服", "衣服", "裤子", "鞋", "球鞋",
            "外套", "裙子", "包包", "护肤", "化妆品", "口红", "耳机", "手机", "电脑", "键盘", "鼠标", "数码",
            "电器", "家电", "家具", "首饰", "手表", "眼镜", "快递", "百货", "商场", "逛街", "礼物",
        ),
        arrayOf(
            "超市", "便利店", "711", "全家", "罗森", "美宜佳", "纸巾", "抽纸", "洗发水", "沐浴露", "牙膏",
            "牙刷", "洗衣液", "垃圾袋", "日用品", "生活用品", "理发", "剪头发", "洗护", "清洁", "电池",
        ),
        arrayOf(
            "房租", "租金", "房贷", "物业", "物业费", "水费", "电费", "水电", "燃气", "煤气", "暖气",
            "取暖费", "宽带", "维修", "装修", "保洁", "家政",
        ),
        arrayOf(
            "电影", "电影票", "影院", "游戏", "充值游戏", "steam", "switch", "剧本杀", "密室", "ktv",
            "唱歌", "酒吧", "网吧", "演唱会", "音乐节", "演出", "门票", "游乐园", "台球", "保龄球", "健身",
            "羽毛球", "游泳", "桌游", "按摩", "足浴", "洗脚",
        ),
        arrayOf("话费", "充话费", "流量", "手机费", "联通", "移动", "电信", "宽带费", "电话费"),
        arrayOf(
            "医院", "挂号", "看病", "买药", "药店", "药房", "体检", "牙科", "洗牙", "补牙", "诊所",
            "医疗", "打针", "输液", "保健品", "感冒药",
        ),
        arrayOf("份子钱", "随礼", "礼金", "发红包", "给爸妈", "孝敬", "送礼", "请客", "人情", "过节"),
        arrayOf("买书", "书本", "图书", "课程", "网课", "培训", "报名费", "考试", "文具", "笔记本", "学费", "资料"),
        arrayOf(
            "会员", "vip", "月卡", "季卡", "年卡", "icloud", "chatgpt", "claude", "spotify", "netflix",
            "youtube", "b站大会员", "大会员", "网易云", "qq音乐", "腾讯视频", "爱奇艺", "优酷", "wps",
            "云盘", "百度网盘", "服务器", "域名", "订阅", "梯子", "机场",
        ),
        arrayOf("机票", "飞机", "酒店", "民宿", "宾馆", "住宿", "旅游", "旅行", "景区", "签证", "出游", "跟团"),
        arrayOf("手续费", "提现费", "年费", "利息", "违约金"),
    )

    private val incomeCatNames: Array<String> = arrayOf("工资", "奖金", "理财收益", "副业", "红包礼金")
    private val incomeKeywords: Array<Array<String>> = arrayOf(
        arrayOf("工资", "发薪", "薪水", "薪资", "月薪", "底薪", "发工资", "发钱"),
        arrayOf("奖金", "年终奖", "绩效", "提成", "分红", "津贴", "补贴", "餐补", "房补"),
        arrayOf("利息", "理财", "基金", "股票", "分红", "收益", "股息", "国债", "余额宝收益"),
        arrayOf("副业", "外包", "兼职", "稿费", "接单", "闲鱼", "卖二手", "回血"),
        arrayOf("收红包", "收到红包", "红包", "压岁钱", "礼金", "转账收款"),
    )

    private const val BIT_REPAY = 1 shl 0
    private const val BIT_REIMBURSE = 1 shl 1
    private const val BIT_LEND = 1 shl 2
    private const val BIT_BORROW = 1 shl 3
    private const val BIT_TRANSFER = 1 shl 4
    private const val BIT_INCOME = 1 shl 5
    private const val BIT_AA_HINT = 1 shl 6
    private const val BIT_AA_KIND = 1 shl 7

    private val expenseKwTable = FastKeywordTable(
        expenseKeywords.flatMapIndexed { idx, arr -> arr.map { it to idx } }
    )
    private val incomeKwTable = FastKeywordTable(
        incomeKeywords.flatMapIndexed { idx, arr -> arr.map { it to idx } }
    )
    private val bankAliasTable = FastKeywordTable(
        bankAliases.flatMapIndexed { idx, (_, aliases) -> aliases.map { it to idx } }
    )
    private val triggerTable = FastKeywordTable(buildList {
        for (w in arrayOf("还信用卡", "信用卡还款", "还花呗", "还白条", "还款")) add(w to BIT_REPAY)
        for (w in arrayOf("报销", "垫付", "公司垫付", "代垫")) add(w to BIT_REIMBURSE)
        for (w in arrayOf("借给", "借出")) add(w to BIT_LEND)
        for (w in arrayOf("借入", "借了")) add(w to BIT_BORROW)
        for (w in arrayOf("转到", "转给", "转入", "转账", "提现", "充值到", "存到")) add(w to BIT_TRANSFER)
        for (w in arrayOf("工资", "发薪", "收到", "入账", "奖金", "年终奖", "提成", "分红", "收益", "兼职", "卖二手", "闲鱼", "收到红包", "退款", "退回")) add(w to BIT_INCOME)
        for (w in arrayOf("和朋友", "跟朋友", "和同事", "聚餐", "平摊", "aa")) add(w to BIT_AA_HINT)
        for (w in arrayOf("aa分摊", "aa制")) add(w to BIT_AA_KIND)
    })

    private val relativeDateWords = arrayOf("大前天", "前天", "昨晚", "昨天", "昨日", "今天", "今日", "今晚", "早上", "刚才")
    private val relativeDateOffsets = longArrayOf(-3L, -2L, -1L, -1L, -1L, 0L, 0L, 0L, 0L, 0L)
    private val relativeDateTable = FastKeywordTable(relativeDateWords.mapIndexed { idx, w -> w to idx })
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

        // Zero-regex trailing global modifier scan (e.g. "都用微信", "全部用招行卡")
        var working = raw
        var globalAccountHint: String? = null
        val gmIdx = findGlobalModifier(working)
        if (gmIdx >= 0) {
            val verbIdx = gmIdx ushr 16
            val cutIdx = gmIdx and 0xFFFF
            globalAccountHint = working.substring(verbIdx + 1)
            working = working.substring(0, cutIdx).trim()
        }
        if (working.isEmpty()) return emptyList()

        val segments = ArrayList<String>(4)
        var chunkStart = 0
        val wLen = working.length
        for (i in 0..wLen) {
            val isSep = i == wLen || working[i] == '\n' || working[i] == ';' || working[i] == '；' || working[i] == '、'
            if (isSep) {
                if (i > chunkStart) {
                    val chunk = working.substring(chunkStart, i).trim()
                    if (chunk.isNotEmpty()) splitChunkByAmounts(chunk, segments)
                }
                chunkStart = i + 1
            }
        }

        var carryDate = today
        val results = ArrayList<ParsedEntry>(segments.size)
        for (idx in segments.indices) {
            val seg = segments[idx]
            val dateRes = extractDate(seg, carryDate, today)
            if (dateRes.explicit) carryDate = dateRes.date
            results.add(
                parseSingleSegment(
                    rawSegment = seg,
                    textWithoutDate = dateRes.stripped,
                    date = dateRes.date,
                    hasExplicitDate = dateRes.explicit,
                    globalAccountHint = globalAccountHint,
                    accounts = accounts,
                    categories = categories,
                    defaultAccountId = defaultAccountId,
                )
            )
        }
        return results
    }

    /** Returns packed (verbIdx << 16) | cutIdx, or -1 if no valid trailing global payment modifier. */
    private fun findGlobalModifier(s: String): Int {
        val len = s.length
        if (len < 4) return -1
        // Scan last up to 13 chars backwards for a payment verb 用/走/刷/从/花
        val minScan = (len - 11).coerceAtLeast(1)
        val maxScan = len - 2 // need at least 2 chars after verb
        for (v in maxScan - 1 downTo minScan) {
            val vc = s[v]
            if (vc != '用' && vc != '走' && vc != '刷' && vc != '从' && vc != '花') continue
            // Tail after verb must be 2..10 non-separator non-digit chars
            val tailLen = len - (v + 1)
            if (tailLen !in 2..10) continue
            var tailOk = true
            for (k in v + 1 until len) {
                val c = s[k]
                if (c <= ' ' || c == ',' || c == '，' || c == ';' || c == '；' || c in '0'..'9') {
                    tailOk = false; break
                }
            }
            if (!tailOk) continue
            for (p in globalModPrefixes) {
                val pStart = v - p.length
                if (pStart >= 0 && s.startsWith(p, pStart)) {
                    if (pStart == 0 || isModBoundary(s[pStart - 1])) {
                        return (v shl 16) or pStart
                    }
                }
            }
        }
        return -1
    }

    private fun isModBoundary(c: Char): Boolean =
        c <= ' ' || c == ',' || c == '，' || c == ';' || c == '；'

    private fun splitChunkByAmounts(chunk: String, out: MutableList<String>) {
        // Zero-regex scan for candidate amount end positions
        val len = chunk.length
        var ends: IntArray? = null
        var count = 0
        var i = 0
        while (i < len) {
            val c = chunk[i]
            if (c == '¥' || c == '￥' || c in '0'..'9') {
                val span = scanNumericAmountAt(chunk, i)
                if (span != null) {
                    val s = span.start
                    val e = span.end
                    val isDateOrCard =
                        (e < len && (chunk[e] == '月' || chunk[e] == '日' || chunk[e] == '号')) ||
                        (s >= 2 && (chunk.startsWith("尾号", s - 2) || chunk.startsWith("卡号", s - 2))) ||
                        (e - s == 4 && hasCardPrefix(chunk, s))
                    if (!isDateOrCard) {
                        if (ends == null) ends = IntArray(4)
                        if (count == ends.size) ends = ends.copyOf(count * 2)
                        ends[count++] = e
                    }
                    i = e
                    continue
                }
            } else if (isChineseNumChar(c)) {
                val span = scanChineseAmountAt(chunk, i)
                if (span != null) {
                    if (ends == null) ends = IntArray(4)
                    if (count == ends.size) ends = ends.copyOf(count * 2)
                    ends[count++] = span.end
                    i = span.end
                    continue
                }
            }
            i++
        }
        if (count <= 1) {
            out.add(chunk)
            return
        }
        val arr = ends!!
        var cursor = 0
        for (idx in 0 until count) {
            val segEnd = if (idx == count - 1) len else arr[idx]
            if (segEnd <= cursor) continue
            val piece = trimCommasAndSpace(chunk, cursor, segEnd)
            if (piece.isNotEmpty()) out.add(piece)
            cursor = segEnd
        }
    }

    private data class ScanSpan(val start: Int, val end: Int, val minor: Long)

    private fun scanNumericAmountAt(s: String, startPos: Int): ScanSpan? {
        val len = s.length
        var i = startPos
        // Check lookbehind: not preceded by digit or '.'
        if (i > 0 && (s[i - 1] in '0'..'9' || s[i - 1] == '.')) return null
        if (s[i] == '¥' || s[i] == '￥') {
            i++
            while (i < len && s[i] <= ' ') i++
            if (i >= len || s[i] !in '0'..'9') return null
        }
        val numStart = i
        var intPart = 0L
        var intDigits = 0
        while (i < len && s[i] in '0'..'9') {
            intPart = intPart * 10L + (s[i] - '0')
            intDigits++
            if (intDigits > 8) return null
            i++
        }
        if (intDigits == 0) return null

        var fracPart = 0L
        var fracDigits = 0
        var sawDot = false
        if (i < len && s[i] == '.') {
            if (i + 1 < len && s[i + 1] in '0'..'9') {
                sawDot = true
                i++
                while (i < len && s[i] in '0'..'9') {
                    fracDigits++
                    if (fracDigits > 2) return null
                    fracPart = fracPart * 10L + (s[i] - '0')
                    i++
                }
            } else {
                return null
            }
        }
        // Lookahead: cannot immediately be followed by digit or '.'
        if (i < len && (s[i] in '0'..'9' || s[i] == '.')) return null

        var end = i
        var j = i
        while (j < len && s[j] <= ' ') j++

        var mult = 1L
        if (j < len) {
            val u = s[j]
            if (u == '万' || u == 'w' || u == 'W') {
                mult = 10_000L; j++; end = j
            } else if (u == '千' || u == 'k' || u == 'K') {
                mult = 1_000L; j++; end = j
            }
        }
        var k = j
        while (k < len && s[k] <= ' ') k++

        var maoMinor = 0L
        if (k < len) {
            val u2 = s[k]
            if (u2 == '元') {
                end = k + 1
            } else if (u2 == '块') {
                end = k + 1
                var mPos = k + 1
                while (mPos < len && s[mPos] <= ' ') mPos++
                if (mPos < len && s[mPos] in '0'..'9') {
                    val mStart = mPos
                    var mVal = 0L
                    var mDigits = 0
                    while (mPos < len && s[mPos] in '0'..'9' && mDigits < 2) {
                        mVal = mVal * 10L + (s[mPos] - '0')
                        mDigits++
                        mPos++
                    }
                    if (mPos >= len || (s[mPos] !in '0'..'9' && s[mPos] != '.')) {
                        if (!sawDot && mult == 1L) {
                            maoMinor = if (mDigits == 1) mVal * 1_000L else mVal * 100L
                        }
                        var mEnd = mPos
                        while (mEnd < len && s[mEnd] <= ' ') mEnd++
                        if (mEnd < len && s[mEnd] == '毛') {
                            end = mEnd + 1
                        } else {
                            end = mPos
                        }
                    } else {
                        end = mStart // don't consume partial >2 digit number
                    }
                }
            } else if ((u2 == 'r' || u2 == 'R') && k + 2 < len &&
                (s[k + 1] == 'm' || s[k + 1] == 'M') && (s[k + 2] == 'b' || s[k + 2] == 'B')
            ) {
                end = k + 3
            }
        }
        if (end < len && (s[end] in '0'..'9' || s[end] == '.')) return null

        var minor = intPart * Money.SCALE + fracPart * POW10[4 - fracDigits]
        if (mult != 1L) {
            if (minor > Long.MAX_VALUE / mult) return ScanSpan(startPos, end, 0L)
            minor *= mult
        }
        minor += maoMinor
        return ScanSpan(startPos, end, minor)
    }

    private fun scanChineseAmountAt(s: String, startPos: Int): ScanSpan? {
        val len = s.length
        var i = startPos
        while (i < len && isChineseNumChar(s[i])) i++
        val numEnd = i
        if (numEnd == startPos) return null
        while (i < len && s[i] <= ' ') i++
        if (i >= len || (s[i] != '块' && s[i] != '元')) return null
        val minor = parseChineseNumber(s, startPos, numEnd) ?: return null
        return ScanSpan(startPos, i + 1, minor)
    }

    private fun isChineseNumChar(ch: Char): Boolean =
        ch == '零' || ch == '一' || ch == '二' || ch == '两' || ch == '三' || ch == '四' ||
            ch == '五' || ch == '六' || ch == '七' || ch == '八' || ch == '九' ||
            ch == '十' || ch == '百' || ch == '千' || ch == '万' || ch == '点'

    private fun hasCardPrefix(s: String, idx: Int): Boolean {
        val lo = (idx - 3).coerceAtLeast(0)
        for (i in lo until idx) {
            val c = s[i]
            if (c == '卡' || c == '行') return true
        }
        return false
    }

    private fun trimCommasAndSpace(s: String, start: Int, end: Int): String {
        var a = start
        var b = end
        while (a < b && (s[a] <= ' ' || s[a] == ',' || s[a] == '，')) a++
        while (b > a && (s[b - 1] <= ' ' || s[b - 1] == ',' || s[b - 1] == '，')) b--
        return if (a >= b) "" else s.substring(a, b)
    }

    private fun parseSingleSegment(
        rawSegment: String,
        textWithoutDate: String,
        date: LocalDate,
        hasExplicitDate: Boolean,
        globalAccountHint: String?,
        accounts: List<ParserAccountHint>,
        categories: List<ParserCategoryHint>,
        defaultAccountId: String?,
    ): ParsedEntry {
        val lower = toLowerFast(textWithoutDate)

        // 1. Zero-regex card last4 scan ("尾号6228" / "卡号 6228")
        var explicitLast4: String? = null
        var textNoCard = textWithoutDate
        val cardIdx = findCardLast4(textWithoutDate)
        if (cardIdx >= 0) {
            val cStart = cardIdx and 0xFFFF
            val dStart = cardIdx ushr 16
            explicitLast4 = textWithoutDate.substring(dStart, dStart + 4)
            textNoCard = removeRangeKeepSpace(textWithoutDate, cStart, dStart + 4)
        }

        // 2. Zero-regex amount scan
        val amtSpan = findFirstAmount(textNoCard)
        val amount = amtSpan?.let { Money(it.minor) }
        val textNoAmount = if (amtSpan != null) {
            removeRangeTrimmed(textNoCard, amtSpan.start, amtSpan.end)
        } else {
            textNoCard.trim()
        }

        // 3. Single-pass kind + AA hint detection
        val bits = triggerTable.matchBitmask(lower)
        val kind = detectKindFromBits(bits, lower, textNoAmount)
        val isIncomeKind = kind == ParsedEntryKind.INCOME

        // 4. Account(s)
        val accountSearchSpace = if (globalAccountHint.isNullOrBlank()) textNoAmount else "$textNoAmount $globalAccountHint"
        val (matchedAcc, accConfidence, matchedAccountWord) = matchAccount(
            text = accountSearchSpace,
            explicitLast4 = explicitLast4,
            accounts = accounts,
            defaultAccountId = defaultAccountId,
            preferLiability = kind == ParsedEntryKind.REPAYMENT,
        )

        var fromAccId = matchedAcc?.id ?: defaultAccountId
        var toAccId: String? = null
        if (kind == ParsedEntryKind.REPAYMENT) {
            val liabilityAcc = accounts.firstOrNull { it.isLiability && (matchedAcc == null || it.id == matchedAcc.id) }
                ?: accounts.firstOrNull { it.isLiability }
            val assetAcc = accounts.firstOrNull { !it.isLiability && it.id == defaultAccountId }
                ?: accounts.firstOrNull { !it.isLiability }
            fromAccId = assetAcc?.id ?: defaultAccountId
            toAccId = liabilityAcc?.id
        } else if (kind == ParsedEntryKind.TRANSFER) {
            toAccId = accounts.firstOrNull { it.id != fromAccId }?.id
        }

        // 5. Category
        val (catHint, catConfidence) = matchCategory(textNoAmount, isIncomeKind, categories)

        // 6. Clean note text
        var note = cleanNote(textNoAmount, matchedAccountWord)
        if (note.isEmpty() && catHint != null) note = catHint.name

        val suggestAa = kind == ParsedEntryKind.EXPENSE && (bits and BIT_AA_HINT) != 0

        val confidence = mapOf(
            ParsedField.AMOUNT to if (amount != null && amount.isPositive) 0.98f else 0.2f,
            ParsedField.CATEGORY to catConfidence,
            ParsedField.ACCOUNT to accConfidence,
            ParsedField.DATE to if (hasExplicitDate) 0.98f else 0.85f,
        )

        return ParsedEntry(
            kind = kind,
            amount = amount,
            categoryId = catHint?.id,
            categoryName = catHint?.name,
            accountId = fromAccId,
            toAccountId = toAccId,
            date = date,
            note = note,
            rawSegment = rawSegment,
            confidence = confidence,
            suggestAa = suggestAa,
        )
    }

    private fun findCardLast4(s: String): Int {
        val len = s.length
        for (i in 0 until len - 5) {
            if ((s[i] == '尾' || s[i] == '卡') && s[i + 1] == '号') {
                var j = i + 2
                while (j < len && s[j] <= ' ') j++
                if (j + 4 <= len &&
                    s[j] in '0'..'9' && s[j + 1] in '0'..'9' &&
                    s[j + 2] in '0'..'9' && s[j + 3] in '0'..'9'
                ) {
                    return (j shl 16) or i
                }
            }
        }
        return -1
    }

    private fun findFirstAmount(s: String): ScanSpan? {
        val len = s.length
        var i = 0
        while (i < len) {
            val c = s[i]
            if (c == '¥' || c == '￥' || c in '0'..'9') {
                val span = scanNumericAmountAt(s, i)
                if (span != null) {
                    if (span.minor > 0L) return span
                    i = span.end
                    continue
                }
            }
            i++
        }
        i = 0
        while (i < len) {
            if (isChineseNumChar(s[i])) {
                val span = scanChineseAmountAt(s, i)
                if (span != null && span.minor > 0L) return span
            }
            i++
        }
        return null
    }

    private fun detectKindFromBits(bits: Int, lower: String, text: String): ParsedEntryKind {
        if ((bits and BIT_REPAY) != 0 || hasRepayPattern(text)) return ParsedEntryKind.REPAYMENT
        if ((bits and BIT_REIMBURSE) != 0) return ParsedEntryKind.REIMBURSE
        if ((bits and BIT_LEND) != 0) return ParsedEntryKind.LEND
        if ((bits and BIT_BORROW) != 0 || hasBorrowPattern(text)) return ParsedEntryKind.BORROW
        if ((bits and BIT_TRANSFER) != 0) return ParsedEntryKind.TRANSFER
        if ((bits and BIT_AA_KIND) != 0 || lower.startsWith("aa")) return ParsedEntryKind.AA
        if ((bits and BIT_INCOME) != 0) return ParsedEntryKind.INCOME
        return ParsedEntryKind.EXPENSE
    }

    private fun hasRepayPattern(text: String): Boolean {
        var idx = text.indexOf('还')
        while (idx >= 0) {
            val maxEnd = (idx + 7).coerceAtMost(text.length)
            for (j in idx + 1..maxEnd) {
                if (text.startsWith("信用卡", j) || text.startsWith("花呗", j) || text.startsWith("白条", j)) {
                    return true
                }
            }
            idx = text.indexOf('还', idx + 1)
        }
        return false
    }

    private fun hasBorrowPattern(text: String): Boolean {
        var idx = text.indexOf('向')
        while (idx >= 0) {
            val hi = (idx + 5).coerceAtMost(text.length - 1)
            for (j in idx + 2..hi) {
                if (text[j] == '借') return true
            }
            idx = text.indexOf('向', idx + 1)
        }
        return false
    }

    private fun cleanNote(text: String, matchedAccountWord: String?): String {
        val stripped = if (!matchedAccountWord.isNullOrEmpty()) {
            removeAccountPhrase(text, matchedAccountWord)
        } else {
            text
        }
        val sb = StringBuilder(stripped.length)
        var prevSpace = true
        for (i in stripped.indices) {
            val c = stripped[i]
            val isPunct = c <= ' ' || c == '，' || c == ',' || c == '。' || c == '！' || c == '!' || c == '？' || c == '?'
            if (isPunct) {
                if (!prevSpace) {
                    sb.append(' ')
                    prevSpace = true
                }
            } else {
                sb.append(c)
                prevSpace = false
            }
        }
        if (sb.isNotEmpty() && sb[sb.length - 1] == ' ') sb.setLength(sb.length - 1)
        var res = sb.toString()
        for (prefix in noteLeadPrefixes) {
            if (res.startsWith(prefix)) {
                res = res.substring(prefix.length).trimStart()
                break
            }
        }
        return res
    }

    private fun removeAccountPhrase(text: String, word: String): String {
        var idx = text.indexOf(word)
        if (idx < 0) return text
        val sb = StringBuilder(text.length)
        var cursor = 0
        while (idx >= 0) {
            var start = idx
            if (start > cursor) {
                val prev = text[start - 1]
                if (prev == '用' || prev == '走' || prev == '刷' || prev == '从' || prev == '在') start--
            }
            var end = idx + word.length
            for (suf in accountWordSuffixes) {
                if (text.startsWith(suf, end)) {
                    end += suf.length
                    break
                }
            }
            sb.append(text, cursor, start)
            cursor = end
            idx = text.indexOf(word, cursor)
        }
        sb.append(text, cursor, text.length)
        return sb.toString()
    }

    private fun parseChineseNumber(raw: String, start: Int, end: Int): Long? {
        var dotIdx = -1
        for (i in start until end) {
            if (raw[i] == '点') { dotIdx = i; break }
        }
        val intEnd = if (dotIdx >= 0) dotIdx else end
        val fracStart = if (dotIdx >= 0) dotIdx + 1 else end
        if (intEnd == start && fracStart == end) return null

        var total = 0L
        var current = 0L
        var lastUnit = 1L
        var sawUnit = false
        var sawZero = false
        for (i in start until intEnd) {
            val ch = raw[i]
            val d = chineseDigit(ch)
            if (d >= 0) {
                if (d == 0) { sawZero = true; current = 0L } else { current = d.toLong() }
                continue
            }
            val u = chineseUnit(ch)
            if (u > 0L) {
                sawUnit = true
                sawZero = false
                if (current == 0L && u == 10L) current = 1L
                try {
                    total = if (u == 10_000L) {
                        Math.multiplyExact(Math.addExact(total, current), 10_000L)
                    } else {
                        Math.addExact(total, Math.multiplyExact(current, u))
                    }
                } catch (_: ArithmeticException) {
                    return null
                }
                lastUnit = u
                current = 0L
            } else {
                return null
            }
        }
        if (current > 0L) {
            val add = if (sawUnit && !sawZero && lastUnit >= 100L) current * (lastUnit / 10L) else current
            total = try { Math.addExact(total, add) } catch (_: ArithmeticException) { return null }
        }

        var fracMinor = 0L
        if (fracStart < end) {
            var place = 1_000L
            for (i in fracStart until end) {
                val d = chineseDigit(raw[i])
                if (d < 0) return null
                if (place > 0L) {
                    fracMinor += d * place
                    place /= 10L
                }
            }
        }
        val minor = try {
            Math.addExact(Math.multiplyExact(total, Money.SCALE), fracMinor)
        } catch (_: ArithmeticException) {
            return null
        }
        return if (minor > 0L) minor else null
    }

    private fun chineseDigit(ch: Char): Int = when (ch) {
        '零' -> 0; '一' -> 1; '二', '两' -> 2; '三' -> 3; '四' -> 4
        '五' -> 5; '六' -> 6; '七' -> 7; '八' -> 8; '九' -> 9
        else -> -1
    }

    private fun chineseUnit(ch: Char): Long = when (ch) {
        '十' -> 10L; '百' -> 100L; '千' -> 1_000L; '万' -> 10_000L
        else -> 0L
    }

    private class DateExtract(val date: LocalDate, val explicit: Boolean, val stripped: String)

    private fun extractDate(text: String, fallback: LocalDate, today: LocalDate): DateExtract {
        val len = text.length
        // 1. Explicit "M月d日/号" (zero-regex)
        val mIdx = text.indexOf('月')
        if (mIdx > 0 && text[mIdx - 1] in '0'..'9') {
            var mStart = mIdx - 1
            if (mStart > 0 && text[mStart - 1] in '0'..'9') mStart--
            var dEnd = mIdx + 1
            if (dEnd < len && text[dEnd] in '0'..'9') {
                dEnd++
                if (dEnd < len && text[dEnd] in '0'..'9') dEnd++
                val month = parseSmallInt(text, mStart, mIdx).coerceIn(1, 12)
                val maxDay = LocalDate.of(today.year, month, 1).lengthOfMonth()
                val day = parseSmallInt(text, mIdx + 1, dEnd).coerceIn(1, maxDay)
                val fullEnd = if (dEnd < len && (text[dEnd] == '日' || text[dEnd] == '号')) dEnd + 1 else dEnd
                return DateExtract(LocalDate.of(today.year, month, day), true, removeRangeTrimmed(text, mStart, fullEnd))
            }
        }
        // 2. Relative Chinese words (O(L) zero-boxing table)
        val relEntry = relativeDateTable.matchEntryIndex(text)
        if (relEntry >= 0) {
            val word = relativeDateTable.keywordAt(relEntry)
            val idx = text.indexOf(word)
            val offset = relativeDateOffsets[relativeDateTable.valueAt(relEntry)]
            return DateExtract(today.plusDays(offset), true, removeRangeTrimmed(text, idx, idx + word.length))
        }
        // 3. "(上)?(周|星期)[一..日天]"
        for (i in 0 until len - 1) {
            val c = text[i]
            val dowPos = when {
                c == '周' -> i + 1
                c == '星' && i + 2 < len && text[i + 1] == '期' -> i + 2
                else -> -1
            }
            if (dowPos > 0 && dowPos < len) {
                val dow = when (text[dowPos]) {
                    '一' -> DayOfWeek.MONDAY; '二' -> DayOfWeek.TUESDAY; '三' -> DayOfWeek.WEDNESDAY
                    '四' -> DayOfWeek.THURSDAY; '五' -> DayOfWeek.FRIDAY; '六' -> DayOfWeek.SATURDAY
                    '日', '天' -> DayOfWeek.SUNDAY; else -> null
                }
                if (dow != null) {
                    val isLast = i > 0 && text[i - 1] == '上'
                    val start = if (isLast) i - 1 else i
                    var target = today.with(TemporalAdjusters.previousOrSame(dow))
                    if (isLast) target = target.minusWeeks(1)
                    return DateExtract(target, true, removeRangeTrimmed(text, start, dowPos + 1))
                }
            }
        }
        // 4. "X号"
        val hIdx = text.indexOf('号')
        if (hIdx > 0 && text[hIdx - 1] in '0'..'9') {
            var dStart = hIdx - 1
            if (dStart > 0 && text[dStart - 1] in '0'..'9') dStart--
            if (dStart == 0 || text[dStart - 1] !in '0'..'9') {
                val day = parseSmallInt(text, dStart, hIdx).coerceIn(1, today.lengthOfMonth())
                return DateExtract(today.withDayOfMonth(day), true, removeRangeTrimmed(text, dStart, hIdx + 1))
            }
        }
        return DateExtract(fallback, false, text)
    }

    private fun parseSmallInt(s: String, start: Int, end: Int): Int {
        var v = 0
        for (i in start until end) v = v * 10 + (s[i] - '0')
        return v
    }

    private fun matchAccount(
        text: String,
        explicitLast4: String?,
        accounts: List<ParserAccountHint>,
        defaultAccountId: String?,
        preferLiability: Boolean,
    ): Triple<ParserAccountHint?, Float, String?> {
        if (accounts.isEmpty()) return Triple(null, 0.4f, null)

        if (!explicitLast4.isNullOrBlank()) {
            for (i in accounts.indices) {
                val acc = accounts[i]
                if (acc.cardLast4 == explicitLast4) return Triple(acc, 0.98f, explicitLast4)
            }
        }
        var bestAcc: ParserAccountHint? = null
        var bestLen = 1
        for (i in accounts.indices) {
            val acc = accounts[i]
            val nameLen = acc.name.length
            if (nameLen > bestLen && text.contains(acc.name, ignoreCase = true)) {
                bestAcc = acc
                bestLen = nameLen
            }
        }
        if (bestAcc != null) return Triple(bestAcc, 0.95f, bestAcc.name)

        val lower = toLowerFast(text)
        val entryIdx = bankAliasTable.matchEntryIndex(lower)
        if (entryIdx >= 0) {
            val hitAlias = bankAliasTable.keywordAt(entryIdx)
            val groupIdx = bankAliasTable.valueAt(entryIdx)
            val (canonical, aliases) = bankAliases[groupIdx]
            var firstCand: ParserAccountHint? = null
            var preferredCand: ParserAccountHint? = null
            var candCount = 0
            for (i in accounts.indices) {
                val acc = accounts[i]
                val nameLow = toLowerFast(acc.name)
                val bankLow = acc.bankName?.let(::toLowerFast)
                var matches = nameLow.contains(canonical) || (bankLow != null && bankLow.contains(canonical))
                if (!matches) {
                    for (a in aliases) {
                        if (nameLow.contains(a) || (bankLow != null && bankLow.contains(a))) {
                            matches = true; break
                        }
                    }
                }
                if (matches) {
                    candCount++
                    if (firstCand == null) firstCand = acc
                    if (preferredCand == null) {
                        if (preferLiability && acc.isLiability) preferredCand = acc
                        else if (!preferLiability && acc.id == defaultAccountId) preferredCand = acc
                    }
                }
            }
            if (firstCand != null) {
                val chosen = preferredCand ?: firstCand
                val conf = if (candCount > 1) 0.52f else 0.92f
                return Triple(chosen, conf, hitAlias)
            }
        }

        val fallback = accounts.firstOrNull { it.id == defaultAccountId } ?: accounts[0]
        return Triple(fallback, 0.72f, null)
    }

    private fun matchCategory(
        text: String,
        isIncome: Boolean,
        categories: List<ParserCategoryHint>,
    ): Pair<ParserCategoryHint?, Float> {
        val lower = toLowerFast(text)
        var firstInPool: ParserCategoryHint? = null
        var otherInPool: ParserCategoryHint? = null

        for (i in categories.indices) {
            val c = categories[i]
            if (c.isIncome != isIncome) continue
            if (firstInPool == null) firstInPool = c
            if (otherInPool == null && c.name.contains("其他")) otherInPool = c
            if (lower.contains(toLowerFast(c.name))) return c to 0.96f
        }
        if (firstInPool == null) return null to 0.3f

        val catIdx = if (isIncome) incomeKwTable.matchValue(lower) else expenseKwTable.matchValue(lower)
        if (catIdx >= 0) {
            val catName = if (isIncome) incomeCatNames[catIdx] else expenseCatNames[catIdx]
            for (i in categories.indices) {
                val c = categories[i]
                if (c.isIncome == isIncome && (c.name.contains(catName) || catName.contains(c.name))) {
                    return c to 0.92f
                }
            }
        }

        return (otherInPool ?: firstInPool) to 0.45f
    }

    private fun toLowerFast(s: String): String {
        for (i in s.indices) {
            if (s[i] in 'A'..'Z') return s.lowercase()
        }
        return s
    }

    private fun removeRangeKeepSpace(s: String, start: Int, endExclusive: Int): String =
        s.substring(0, start) + s.substring(endExclusive)

    private fun removeRangeTrimmed(s: String, start: Int, endExclusive: Int): String {
        if (start == 0) return s.substring(endExclusive).trim()
        if (endExclusive == s.length) return s.substring(0, start).trim()
        return (s.substring(0, start) + s.substring(endExclusive)).trim()
    }
}
