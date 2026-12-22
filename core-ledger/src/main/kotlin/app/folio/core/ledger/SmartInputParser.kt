package app.folio.core.ledger

import java.math.BigDecimal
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

object SmartInputParser {

    private val bankAliases: List<Pair<String, List<String>>> = listOf(
        "招商" to listOf("招商", "招行", "cmb"),
        "工商" to listOf("工商", "工行", "宇宙行", "icbc"),
        "建设" to listOf("建设", "建行", "ccb"),
        "农业" to listOf("农业", "农行", "abc"),
        "中国" to listOf("中国银行", "中行", "boc"),
        "交通" to listOf("交通银行", "交行", "bocom"),
        "邮储" to listOf("邮储", "邮政", "psbc"),
        "平安" to listOf("平安", "pab"),
        "中信" to listOf("中信", "citic"),
        "浦发" to listOf("浦发", "spdb"),
        "光大" to listOf("光大", "ceb"),
        "民生" to listOf("民生", "cmbc"),
        "兴业" to listOf("兴业", "cib"),
        "广发" to listOf("广发", "cgb"),
        "华夏" to listOf("华夏", "hxb"),
        "北京" to listOf("北京银行", "京行"),
        "上海" to listOf("上海银行"),
        "宁波" to listOf("宁波银行"),
        "江苏" to listOf("江苏银行"),
        "杭州" to listOf("杭州银行"),
        "南京" to listOf("南京银行"),
        "微众" to listOf("微众"),
        "网商" to listOf("网商"),
        "微信" to listOf("微信", "wx", "零钱"),
        "零钱通" to listOf("零钱通"),
        "支付宝" to listOf("支付宝", "zfb"),
        "余额宝" to listOf("余额宝"),
        "花呗" to listOf("花呗"),
        "白条" to listOf("白条", "京东白条"),
        "现金" to listOf("现金", "纸币"),
    )

    private val expenseKeywords: List<Pair<String, List<String>>> = listOf(
        "交通" to listOf(
            "打车", "滴滴", "网约车", "出租车", "的士", "快车", "专车", "顺风车", "高德打车", "曹操", "t3",
            "地铁", "公交", "轻轨", "单车", "共享单车", "哈啰", "青桔", "美团单车", "高铁", "动车", "火车",
            "加油", "油费", "充电桩", "停车", "过路费", "高速", "洗车", "保养", "车费", "通勤", "轮渡",
        ),
        "餐饮" to listOf(
            "早餐", "早饭", "午餐", "午饭", "晚餐", "晚饭", "夜宵", "宵夜", "吃饭", "干饭", "聚餐", "请客吃饭",
            "火锅", "烧烤", "烤肉", "麻辣烫", "冒菜", "米线", "拉面", "面条", "牛肉面", "盖饭", "快餐", "外卖",
            "奶茶", "咖啡", "瑞幸", "星巴克", "霸王茶姬", "喜茶", "蜜雪", "茶颜", "可乐", "饮料", "水果",
            "零食", "面包", "蛋糕", "甜品", "麦当劳", "肯德基", "汉堡", "披萨", "日料", "寿司", "炒菜", "食堂",
            "买菜", "菜市场", "生鲜", "盒马", "叮咚", "朴朴", "餐费", "饭钱", "喝茶", "酒水", "小龙虾",
        ),
        "购物" to listOf(
            "淘宝", "天猫", "京东", "拼多多", "抖音商城", "网购", "买衣服", "衣服", "裤子", "鞋", "球鞋",
            "外套", "裙子", "包包", "护肤", "化妆品", "口红", "耳机", "手机", "电脑", "键盘", "鼠标", "数码",
            "电器", "家电", "家具", "首饰", "手表", "眼镜", "快递", "百货", "商场", "逛街", "礼物",
        ),
        "日用" to listOf(
            "超市", "便利店", "711", "全家", "罗森", "美宜佳", "纸巾", "抽纸", "洗发水", "沐浴露", "牙膏",
            "牙刷", "洗衣液", "垃圾袋", "日用品", "生活用品", "理发", "剪头发", "洗护", "清洁", "电池",
        ),
        "居住" to listOf(
            "房租", "租金", "房贷", "物业", "物业费", "水费", "电费", "水电", "燃气", "煤气", "暖气",
            "取暖费", "宽带", "维修", "装修", "保洁", "家政",
        ),
        "娱乐" to listOf(
            "电影", "电影票", "影院", "游戏", "充值游戏", "steam", "switch", "剧本杀", "密室", "ktv",
            "唱歌", "酒吧", "网吧", "演唱会", "音乐节", "演出", "门票", "游乐园", "台球", "保龄球", "健身",
            "羽毛球", "游泳", "桌游", "按摩", "足浴", "洗脚",
        ),
        "通讯" to listOf(
            "话费", "充话费", "流量", "手机费", "联通", "移动", "电信", "宽带费", "电话费",
        ),
        "医疗" to listOf(
            "医院", "挂号", "看病", "买药", "药店", "药房", "体检", "牙科", "洗牙", "补牙", "诊所",
            "医疗", "打针", "输液", "保健品", "感冒药",
        ),
        "人情" to listOf(
            "份子钱", "随礼", "礼金", "发红包", "给爸妈", "孝敬", "送礼", "请客", "人情", "过节",
        ),
        "学习" to listOf(
            "买书", "书本", "图书", "课程", "网课", "培训", "报名费", "考试", "文具", "笔记本", "学费", "资料",
        ),
        "订阅" to listOf(
            "会员", "vip", "月卡", "季卡", "年卡", "icloud", "chatgpt", "claude", "spotify", "netflix",
            "youtube", "b站大会员", "大会员", "网易云", "qq音乐", "腾讯视频", "爱奇艺", "优酷", "wps",
            "云盘", "百度网盘", "服务器", "域名", "订阅", "梯子", "机场",
        ),
        "旅行" to listOf(
            "机票", "飞机", "酒店", "民宿", "宾馆", "住宿", "旅游", "旅行", "景区", "签证", "出游", "跟团",
        ),
        "手续费" to listOf(
            "手续费", "提现费", "年费", "利息", "违约金",
        ),
    )

    private val incomeKeywords: List<Pair<String, List<String>>> = listOf(
        "工资" to listOf("工资", "发薪", "薪水", "薪资", "月薪", "底薪", "发工资", "发钱"),
        "奖金" to listOf("奖金", "年终奖", "绩效", "提成", "分红", "津贴", "补贴", "餐补", "房补"),
        "理财收益" to listOf("利息", "理财", "基金", "股票", "分红", "收益", "股息", "国债", "余额宝收益"),
        "副业" to listOf("副业", "外包", "兼职", "稿费", "接单", "闲鱼", "卖二手", "回血"),
        "红包礼金" to listOf("收红包", "收到红包", "红包", "压岁钱", "礼金", "转账收款"),
    )

    private val incomeTriggers = listOf("工资", "发薪", "收到", "入账", "奖金", "年终奖", "提成", "分红", "收益", "兼职", "卖二手", "闲鱼", "收到红包", "退款", "退回")
    private val repaymentTriggers = listOf("还信用卡", "信用卡还款", "还花呗", "还白条", "还款")
    private val reimburseTriggers = listOf("报销", "垫付", "公司垫付", "代垫")
    private val lendTriggers = listOf("借给", "借出")
    private val borrowTriggers = listOf("借入", "向.*借", "借了")
    private val transferTriggers = listOf("转到", "转给", "转入", "转账", "提现", "充值到", "存到")
    private val aaTriggerHints = listOf("和朋友", "跟朋友", "和同事", "聚餐", "平摊", "aa", "AA")

    private val amountRegex = Regex(
        """(?<![\d.])(?:[¥￥]\s*)?(\d{1,8}(?:\.\d{1,2})?)\s*(万|w|W|千|k|K)?\s*(?:元|块(?:\s*(\d{1,2})\s*毛?)?|rmb|RMB)?(?![\d.])"""
    )
    private val chineseNumRegex = Regex("""([一二两三四五六七八九十百千万点]+)\s*(?:块|元)""")

    fun parse(
        input: String,
        accounts: List<ParserAccountHint>,
        categories: List<ParserCategoryHint>,
        defaultAccountId: String?,
        today: LocalDate = LocalDate.now(),
    ): List<ParsedEntry> {
        val raw = input.trim()
        if (raw.isEmpty()) return emptyList()

        // Extract global trailing modifier such as "都用微信" / "全部用招行卡"
        var working = raw
        var globalAccountHint: String? = null
        val globalModMatch = Regex("""(?:都|全部|统一|一共|全)(?:用|走|刷|从|花)?([^\s,，;；\n\d]{2,10})$""").find(working)
        if (globalModMatch != null) {
            globalAccountHint = globalModMatch.groupValues[1]
            working = working.removeRange(globalModMatch.range).trim()
        }

        // Split by explicit delimiters first (newlines, semicolons, Chinese commas when multiple amounts exist)
        val explicitChunks = working
            .split(Regex("""[\n;；、]+"""))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val segments = mutableListOf<String>()
        for (chunk in explicitChunks) {
            segments.addAll(splitChunkByAmounts(chunk))
        }

        var carryDate = today
        val results = mutableListOf<ParsedEntry>()
        for (seg in segments) {
            val (parsedDate, hasExplicitDate, dateStripped) = extractDate(seg, carryDate, today)
            if (hasExplicitDate) carryDate = parsedDate
            val entry = parseSingleSegment(
                rawSegment = seg,
                textWithoutDate = dateStripped,
                date = parsedDate,
                hasExplicitDate = hasExplicitDate,
                globalAccountHint = globalAccountHint,
                accounts = accounts,
                categories = categories,
                defaultAccountId = defaultAccountId,
            )
            if (entry != null) {
                results.add(entry)
            }
        }
        return results
    }

    private fun splitChunkByAmounts(chunk: String): List<String> {
        // Don't split a single sentence that just happens to have a 4-digit card last4 or date like "12月23日"
        val cleanedForCount = stripDatesAndCardNumbers(chunk)
        val matches = findAmountMatches(cleanedForCount)
        if (matches.size <= 1) return listOf(chunk)

        // Split into multiple segments where each segment ends at (or shortly after) an amount token
        val rawMatches = findAmountMatches(chunk).filterNot { m ->
            val before = chunk.substring(0, m.range.first)
            val after = chunk.substring(m.range.last + 1)
            after.startsWith("月") || after.startsWith("日") || after.startsWith("号") ||
                before.endsWith("尾号") || before.endsWith("卡号") ||
                (m.value.length == 4 && before.takeLast(3).any { it == '卡' || it == '行' })
        }
        if (rawMatches.size <= 1) return listOf(chunk)

        val parts = mutableListOf<String>()
        var cursor = 0
        for (idx in rawMatches.indices) {
            val m = rawMatches[idx]
            val segEnd = if (idx == rawMatches.lastIndex) {
                chunk.length
            } else {
                // Keep trailing short payment qualifier if attached immediately before next item? Usually space separates items.
                m.range.last + 1
            }
            val piece = chunk.substring(cursor, segEnd).trim().trim(',', '，')
            if (piece.isNotEmpty()) parts.add(piece)
            cursor = segEnd
        }
        return if (parts.isEmpty()) listOf(chunk) else parts
    }

    private fun stripDatesAndCardNumbers(text: String): String {
        var s = text
        s = s.replace(Regex("""\d{1,2}月\d{1,2}[日号]?"""), " ")
        s = s.replace(Regex("""\d{1,2}号"""), " ")
        s = s.replace(Regex("""尾号\s*\d{4}"""), " ")
        return s
    }

    private fun findAmountMatches(text: String): List<MatchResult> =
        amountRegex.findAll(text).toList()

    private fun parseSingleSegment(
        rawSegment: String,
        textWithoutDate: String,
        date: LocalDate,
        hasExplicitDate: Boolean,
        globalAccountHint: String?,
        accounts: List<ParserAccountHint>,
        categories: List<ParserCategoryHint>,
        defaultAccountId: String?,
    ): ParsedEntry? {
        val lower = textWithoutDate.lowercase()

        // 1. Detect card last4 before amount parsing so "尾号6228" doesn't get parsed as amount
        val cardLast4Match = Regex("""(?:尾号|卡号)\s*(\d{4})""").find(textWithoutDate)
        val explicitLast4 = cardLast4Match?.groupValues?.get(1)
        val textNoCard = if (cardLast4Match != null) {
            textWithoutDate.removeRange(cardLast4Match.range)
        } else {
            textWithoutDate
        }

        // 2. Parse amount
        val (amount, amountRange) = extractAmount(textNoCard)
        val textNoAmount = if (amountRange != null) {
            textNoCard.removeRange(amountRange).trim()
        } else {
            textNoCard.trim()
        }

        // 3. Detect transaction kind
        val kind = detectKind(lower, textNoAmount)
        val isIncomeKind = kind == ParsedEntryKind.INCOME

        // 4. Match account(s)
        val accountSearchSpace = buildString {
            append(textNoAmount)
            if (!globalAccountHint.isNullOrBlank()) {
                append(' ')
                append(globalAccountHint)
            }
        }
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
            val other = accounts.firstOrNull { it.id != fromAccId }
            toAccId = other?.id
        }

        // 5. Match category
        val (catHint, catConfidence) = matchCategory(
            text = textNoAmount,
            isIncome = isIncomeKind,
            categories = categories,
        )

        // 6. Clean note text
        var note = textNoAmount
        if (matchedAccountWord != null) {
            note = note.replace(Regex("""(?:用|走|刷|从|在)?${Regex.escape(matchedAccountWord)}(?:储蓄卡|信用卡|银行卡|银行|卡|支付)?"""), "")
        }
        note = note
            .replace(Regex("""[，,。！!？?\s]+"""), " ")
            .replace(Regex("""^(?:花了|花费|消费|付了|买了|支出|收入|用了)\s*"""), "")
            .trim()
        if (note.isEmpty() && catHint != null) {
            note = catHint.name
        }

        val suggestAa = kind == ParsedEntryKind.EXPENSE &&
            aaTriggerHints.any { textWithoutDate.contains(it, ignoreCase = true) }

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

    private fun extractAmount(text: String): Pair<Money?, IntRange?> {
        val m = amountRegex.find(text)
        if (m != null) {
            val numStr = m.groupValues[1]
            val unit = m.groupValues[2].lowercase()
            val mao = m.groupValues[3]
            val base = numStr.toBigDecimalOrNull() ?: return null to null
            var yuan = when (unit) {
                "万", "w" -> base.multiply(BigDecimal(10000))
                "千", "k" -> base.multiply(BigDecimal(1000))
                else -> base
            }
            if (mao.isNotEmpty()) {
                val frac = if (mao.length == 1) BigDecimal("0.$mao") else BigDecimal("0.$mao")
                yuan = yuan.add(frac)
            }
            val minor = yuan.multiply(BigDecimal(Money.SCALE)).toLong()
            if (minor > 0L) {
                return Money(minor) to m.range
            }
        }

        val cn = chineseNumRegex.find(text)
        if (cn != null) {
            val valNum = parseChineseNumber(cn.groupValues[1])
            if (valNum != null && valNum > 0.0) {
                val minor = BigDecimal.valueOf(valNum).multiply(BigDecimal(Money.SCALE)).toLong()
                return Money(minor) to cn.range
            }
        }
        return null to null
    }

    private fun parseChineseNumber(raw: String): Double? {
        val digits = mapOf(
            '零' to 0, '一' to 1, '二' to 2, '两' to 2, '三' to 3,
            '四' to 4, '五' to 5, '六' to 6, '七' to 7, '八' to 8, '九' to 9,
        )
        val units = mapOf('十' to 10, '百' to 100, '千' to 1000, '万' to 10000)
        var total = 0L
        var current = 0L
        var lastUnit = 1L
        var sawUnit = false
        for (ch in raw) {
            val d = digits[ch]
            val u = units[ch]
            when {
                d != null -> current = d.toLong()
                u != null -> {
                    sawUnit = true
                    if (current == 0L && u == 10) current = 1L
                    if (u == 10000) {
                        total = (total + current) * 10000L
                    } else {
                        total += current * u
                    }
                    lastUnit = u.toLong()
                    current = 0L
                }
                else -> return null
            }
        }
        // Handle colloquial "一千二" -> 1200, "三百五" -> 350
        if (current > 0L) {
            total += if (sawUnit && lastUnit >= 100L) current * (lastUnit / 10L) else current
        }
        return if (total > 0L) total.toDouble() else null
    }

    private fun extractDate(
        text: String,
        fallback: LocalDate,
        today: LocalDate,
    ): Triple<LocalDate, Boolean, String> {
        var s = text
        // Explicit "M月d日/号"
        Regex("""(\d{1,2})月(\d{1,2})[日号]?""").find(s)?.let { m ->
            val month = m.groupValues[1].toIntOrNull()?.coerceIn(1, 12) ?: today.monthValue
            val maxDay = LocalDate.of(today.year, month, 1).lengthOfMonth()
            val day = m.groupValues[2].toIntOrNull()?.coerceIn(1, maxDay) ?: today.dayOfMonth
            val d = LocalDate.of(today.year, month, day)
            return Triple(d, true, s.removeRange(m.range).trim())
        }
        // Relative Chinese words
        val relative = listOf(
            "大前天" to -3L,
            "前天" to -2L,
            "昨晚" to -1L,
            "昨天" to -1L,
            "昨日" to -1L,
            "今天" to 0L,
            "今日" to 0L,
            "今晚" to 0L,
            "早上" to 0L,
            "刚才" to 0L,
        )
        for ((word, offset) in relative) {
            if (s.contains(word)) {
                return Triple(today.plusDays(offset), true, s.replace(word, "").trim())
            }
        }
        // "上周一..日" or "周一..日"
        Regex("""(上)?(?:周|星期)([一二三四五六日天])""").find(s)?.let { m ->
            val isLastWeek = m.groupValues[1] == "上"
            val dow = when (m.groupValues[2]) {
                "一" -> DayOfWeek.MONDAY
                "二" -> DayOfWeek.TUESDAY
                "三" -> DayOfWeek.WEDNESDAY
                "四" -> DayOfWeek.THURSDAY
                "五" -> DayOfWeek.FRIDAY
                "六" -> DayOfWeek.SATURDAY
                else -> DayOfWeek.SUNDAY
            }
            var target = today.with(TemporalAdjusters.previousOrSame(dow))
            if (isLastWeek) target = target.minusWeeks(1)
            return Triple(target, true, s.removeRange(m.range).trim())
        }
        // "X号"
        Regex("""(?<!\d)(\d{1,2})号""").find(s)?.let { m ->
            val day = m.groupValues[1].toIntOrNull()?.coerceIn(1, today.lengthOfMonth()) ?: today.dayOfMonth
            val d = today.withDayOfMonth(day)
            return Triple(d, true, s.removeRange(m.range).trim())
        }
        return Triple(fallback, false, s)
    }

    private fun detectKind(lower: String, text: String): ParsedEntryKind {
        if (repaymentTriggers.any { lower.contains(it) } ||
            Regex("""还.{0,6}(?:信用卡|花呗|白条)""").containsMatchIn(text)
        ) return ParsedEntryKind.REPAYMENT
        if (reimburseTriggers.any { lower.contains(it) }) return ParsedEntryKind.REIMBURSE
        if (lendTriggers.any { lower.contains(it) }) return ParsedEntryKind.LEND
        if (Regex("""借入|向.{1,4}借""").containsMatchIn(text)) return ParsedEntryKind.BORROW
        if (transferTriggers.any { lower.contains(it) }) return ParsedEntryKind.TRANSFER
        if (lower.startsWith("aa") || lower.contains("aa分摊") || lower.contains("aa制")) return ParsedEntryKind.AA
        if (incomeTriggers.any { lower.contains(it) }) return ParsedEntryKind.INCOME
        return ParsedEntryKind.EXPENSE
    }

    private fun matchAccount(
        text: String,
        explicitLast4: String?,
        accounts: List<ParserAccountHint>,
        defaultAccountId: String?,
        preferLiability: Boolean,
    ): Triple<ParserAccountHint?, Float, String?> {
        if (accounts.isEmpty()) return Triple(null, 0.4f, null)

        // 1. Exact card last4
        if (!explicitLast4.isNullOrBlank()) {
            accounts.firstOrNull { it.cardLast4 == explicitLast4 }?.let {
                return Triple(it, 0.98f, explicitLast4)
            }
        }
        // 2. Direct account name match
        for (acc in accounts.sortedByDescending { it.name.length }) {
            if (acc.name.length >= 2 && text.contains(acc.name, ignoreCase = true)) {
                return Triple(acc, 0.95f, acc.name)
            }
        }
        // 3. Bank alias match
        val lower = text.lowercase()
        for ((canonical, aliases) in bankAliases) {
            val hitAlias = aliases.firstOrNull { lower.contains(it) } ?: continue
            val candidates = accounts.filter { acc ->
                val target = "${acc.name} ${acc.bankName.orEmpty()}".lowercase()
                target.contains(canonical.lowercase()) || aliases.any { target.contains(it) }
            }
            if (candidates.isNotEmpty()) {
                val chosen = if (preferLiability) {
                    candidates.firstOrNull { it.isLiability } ?: candidates.first()
                } else {
                    candidates.firstOrNull { it.id == defaultAccountId } ?: candidates.first()
                }
                val conf = if (candidates.size > 1) 0.52f else 0.92f
                return Triple(chosen, conf, hitAlias)
            }
        }

        // Fallback to default account
        val fallback = accounts.firstOrNull { it.id == defaultAccountId } ?: accounts.first()
        return Triple(fallback, 0.72f, null)
    }

    private fun matchCategory(
        text: String,
        isIncome: Boolean,
        categories: List<ParserCategoryHint>,
    ): Pair<ParserCategoryHint?, Float> {
        val pool = categories.filter { it.isIncome == isIncome }
        if (pool.isEmpty()) return null to 0.3f

        val lower = text.lowercase()
        // 1. Direct category name match
        pool.firstOrNull { lower.contains(it.name.lowercase()) }?.let {
            return it to 0.96f
        }

        // 2. Keyword dictionary match
        val dict = if (isIncome) incomeKeywords else expenseKeywords
        for ((catName, keywords) in dict) {
            if (keywords.any { lower.contains(it) }) {
                val matched = pool.firstOrNull { it.name.contains(catName) || catName.contains(it.name) }
                if (matched != null) return matched to 0.92f
            }
        }

        val other = pool.firstOrNull { it.name.contains("其他") } ?: pool.first()
        return other to 0.45f
    }
}
