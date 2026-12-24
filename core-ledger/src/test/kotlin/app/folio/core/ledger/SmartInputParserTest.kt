package app.folio.core.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SmartInputParserTest {

    private val today = LocalDate.of(2026, 12, 23)

    private val accounts = listOf(
        ParserAccountHint("acc-cmb-debit", "招商银行储蓄卡", "招商银行", "6228", false),
        ParserAccountHint("acc-cmb-credit", "招商银行信用卡", "招商银行", "8888", true),
        ParserAccountHint("acc-wechat", "微信零钱", "微信", null, false),
        ParserAccountHint("acc-alipay", "支付宝余额", "支付宝", null, false),
    )

    private val categories = listOf(
        ParserCategoryHint("cat-food", "餐饮", false),
        ParserCategoryHint("cat-transport", "交通", false),
        ParserCategoryHint("cat-shopping", "购物", false),
        ParserCategoryHint("cat-daily", "日用", false),
        ParserCategoryHint("cat-housing", "居住", false),
        ParserCategoryHint("cat-entertainment", "娱乐", false),
        ParserCategoryHint("cat-telecom", "通讯", false),
        ParserCategoryHint("cat-medical", "医疗", false),
        ParserCategoryHint("cat-social", "人情", false),
        ParserCategoryHint("cat-other", "其他", false),
        ParserCategoryHint("cat-salary", "工资", true),
        ParserCategoryHint("cat-side", "副业", true),
        ParserCategoryHint("cat-inc-other", "其他收入", true),
    )

    private fun parseOne(
        text: String,
        cats: List<ParserCategoryHint> = categories,
        rules: List<ParserCategoryRule> = emptyList(),
        defaultAcc: String = "acc-wechat",
    ): ParsedEntry {
        val list = SmartInputParser.parse(text, accounts, cats, defaultAcc, today, rules)
        assertEquals("Expected 1 entry for '$text'", 1, list.size)
        return list.first()
    }

    @Test
    fun `01 parses bare eating phrase without amount`() {
        val e = parseOne("吃饭")
        assertEquals(ParsedEntryKind.EXPENSE, e.kind)
        assertNull(e.amount)
        assertEquals("cat-food", e.categoryId)
        assertEquals("吃饭", e.note)
    }

    @Test
    fun `02 parses beef noodle attached to amount without space`() {
        val e = parseOne("牛肉面3块")
        assertEquals(ParsedEntryKind.EXPENSE, e.kind)
        assertEquals(Money.ofYuan(3), e.amount)
        assertEquals("cat-food", e.categoryId)
    }

    @Test
    fun `03 parses chi-mian via L3 verb-object generalization`() {
        val e = parseOne("吃面 15")
        assertEquals(ParsedEntryKind.EXPENSE, e.kind)
        assertEquals(Money.ofYuan(15), e.amount)
        assertEquals("cat-food", e.categoryId)
    }

    @Test
    fun `04 parses ice cream and falls back to food when no snack category exists`() {
        val e = parseOne("吃冰淇淋 8 元")
        assertEquals(ParsedEntryKind.EXPENSE, e.kind)
        assertEquals(Money.ofYuan(8), e.amount)
        assertEquals("cat-food", e.categoryId)
    }

    @Test
    fun `05 parses ice cream into snack category dynamically via L4 when present`() {
        val customCats = categories + ParserCategoryHint("cat-snack", "零食", false)
        val e = parseOne("吃冰淇淋 8 元", cats = customCats)
        assertEquals(Money.ofYuan(8), e.amount)
        assertEquals("cat-snack", e.categoryId)
    }

    @Test
    fun `06 intercepts chi-yao counter-example into medical instead of food`() {
        val e = parseOne("吃药 35")
        assertEquals(ParsedEntryKind.EXPENSE, e.kind)
        assertEquals(Money.ofYuan(35), e.amount)
        assertEquals("cat-medical", e.categoryId)
    }

    @Test
    fun `07 intercepts facial mask counter-example into daily instead of food`() {
        val e = parseOne("买面膜 99")
        assertEquals(ParsedEntryKind.EXPENSE, e.kind)
        assertEquals(Money.ofYuan(99), e.amount)
        assertEquals("cat-daily", e.categoryId)
    }

    @Test
    fun `08 intercepts facial mask into personal care via L4 when present`() {
        val customCats = categories + ParserCategoryHint("cat-care", "个护", false)
        val e = parseOne("买面膜 99", cats = customCats)
        assertEquals("cat-care", e.categoryId)
    }

    @Test
    fun `09 parses drink mango pomelo sago via L2 and L4`() {
        val e = parseOne("喝杨枝甘露 19")
        assertEquals(Money.ofYuan(19), e.amount)
        assertEquals("cat-food", e.categoryId)

        val drinkCats = categories + ParserCategoryHint("cat-drink", "饮品", false)
        val e2 = parseOne("喝杨枝甘露 19", cats = drinkCats)
        assertEquals("cat-drink", e2.categoryId)
    }

    @Test
    fun `10 parses ride bus or car into transport`() {
        val e = parseOne("坐车 3 元")
        assertEquals(ParsedEntryKind.EXPENSE, e.kind)
        assertEquals(Money.ofYuan(3), e.amount)
        assertEquals("cat-transport", e.categoryId)
    }

    @Test
    fun `11 parses vx alias as wechat account with coffee`() {
        val e = parseOne("vx 咖啡 18", defaultAcc = "acc-cmb-debit")
        assertEquals(ParsedEntryKind.EXPENSE, e.kind)
        assertEquals(Money.ofYuan(18), e.amount)
        assertEquals("acc-wechat", e.accountId)
        assertEquals("cat-food", e.categoryId)
    }

    @Test
    fun `12 parses leading plus sign as income`() {
        val e = parseOne("+8500 工资", defaultAcc = "acc-cmb-debit")
        assertEquals(ParsedEntryKind.INCOME, e.kind)
        assertEquals(Money.ofYuan(8500), e.amount)
        assertEquals("cat-salary", e.categoryId)
    }

    @Test
    fun `13 parses refund as REFUND kind rather than ordinary INCOME`() {
        val e = parseOne("退款 49.9")
        assertEquals(ParsedEntryKind.REFUND, e.kind)
        assertEquals(Money.parse("49.90"), e.amount)
        assertEquals("cat-other", e.categoryId)
    }

    @Test
    fun `14 parses taobao refund and maps offset category to shopping`() {
        val e = parseOne("淘宝退款 49.9")
        assertEquals(ParsedEntryKind.REFUND, e.kind)
        assertEquals(Money.parse("49.90"), e.amount)
        assertEquals("cat-shopping", e.categoryId)
    }

    @Test
    fun `15 splits multiple entries and applies global account modifier`() {
        val list = SmartInputParser.parse("早餐 8 午饭 25 打车 13 都用微信", accounts, categories, "acc-cmb-debit", today)
        assertEquals(3, list.size)
        assertEquals(Money.ofYuan(8), list[0].amount)
        assertEquals("cat-food", list[0].categoryId)
        assertEquals("acc-wechat", list[0].accountId)
        assertEquals(Money.ofYuan(25), list[1].amount)
        assertEquals("cat-food", list[1].categoryId)
        assertEquals("acc-wechat", list[1].accountId)
        assertEquals(Money.ofYuan(13), list[2].amount)
        assertEquals("cat-transport", list[2].categoryId)
        assertEquals("acc-wechat", list[2].accountId)
    }

    @Test
    fun `16 L1 self-learning rule overrides built-in L2 and L3 rules`() {
        val rules = listOf(
            ParserCategoryRule("瑞幸", "cat-social", hitCount = 3),
            ParserCategoryRule("公司食堂", "cat-daily", hitCount = 2),
        )
        val e1 = parseOne("瑞幸 18", rules = rules)
        assertEquals("cat-social", e1.categoryId)
        assertEquals(0.99f, e1.confidence[ParsedField.CATEGORY] ?: 0f, 0.001f)

        val e2 = parseOne("公司食堂 14", rules = rules)
        assertEquals("cat-daily", e2.categoryId)
    }

    @Test
    fun `17 L1 prefers longer keyword and higher hitCount on tie`() {
        val rules = listOf(
            ParserCategoryRule("咖啡", "cat-daily", hitCount = 10),
            ParserCategoryRule("手冲咖啡", "cat-entertainment", hitCount = 1),
        )
        val e = parseOne("手冲咖啡 38", rules = rules)
        assertEquals("cat-entertainment", e.categoryId)
    }

    @Test
    fun `18 intercepts chi-xi and herbal medicine counter-examples`() {
        assertEquals("cat-social", parseOne("吃席 500").categoryId)
        assertEquals("cat-medical", parseOne("喝中药 120").categoryId)
        assertEquals("cat-daily", parseOne("洗面奶 68").categoryId)
    }

    @Test
    fun `19 generalizes unlisted food and drinks via L3 verb-object`() {
        assertEquals("cat-food", parseOne("吃冒烤鸭 48").categoryId)
        assertEquals("cat-food", parseOne("点了个外卖 32").categoryId)
        val drinkCats = categories + ParserCategoryHint("cat-drink", "饮品", false)
        assertEquals("cat-drink", parseOne("喝生椰拿铁 16", cats = drinkCats).categoryId)
    }

    @Test
    fun `20 generalizes transport and utility recharge verbs via L3`() {
        assertEquals("cat-transport", parseOne("搭公交 2").categoryId)
        assertEquals("cat-transport", parseOne("乘大巴 35").categoryId)
        assertEquals("cat-telecom", parseOne("充话费 50").categoryId)
        assertEquals("cat-housing", parseOne("充电费 200").categoryId)
    }

    @Test
    fun `21 parses taxi expense accurately`() {
        val e = parseOne("打车 13 元")
        assertEquals(ParsedEntryKind.EXPENSE, e.kind)
        assertEquals(Money.ofYuan(13), e.amount)
        assertEquals("cat-transport", e.categoryId)
        assertEquals("acc-wechat", e.accountId)
        assertEquals(today, e.date)
    }

    @Test
    fun `22 parses yesterday hotpot with bank alias and suggests AA`() {
        val e = parseOne("昨天和朋友吃火锅 268 用招行卡")
        assertEquals(ParsedEntryKind.EXPENSE, e.kind)
        assertEquals(Money.ofYuan(268), e.amount)
        assertEquals("cat-food", e.categoryId)
        assertEquals("acc-cmb-debit", e.accountId)
        assertEquals(today.minusDays(1), e.date)
        assertTrue(e.isLowConfidence(ParsedField.ACCOUNT))
        assertTrue(e.suggestAa)
    }

    @Test
    fun `23 parses colloquial chinese numbers and yuan-jiao`() {
        assertEquals(Money.parse("13.50"), parseOne("打车 13块5").amount)
        val b = parseOne("买衣服 一千二元")
        assertEquals(Money.ofYuan(1200), b.amount)
        assertEquals("cat-shopping", b.categoryId)
    }

    @Test
    fun `24 parses credit card repayment trigger`() {
        val e = parseOne("还招行信用卡 3000", defaultAcc = "acc-cmb-debit")
        assertEquals(ParsedEntryKind.REPAYMENT, e.kind)
        assertEquals(Money.ofYuan(3000), e.amount)
        assertEquals("acc-cmb-credit", e.toAccountId)
    }

    @Test
    fun `25 parses amount-first input and alipay alias`() {
        val e1 = parseOne("38.8 买菜")
        assertEquals(Money.parse("38.80"), e1.amount)
        assertEquals("cat-food", e1.categoryId)

        val e2 = parseOne("zfb 房租 2500", defaultAcc = "acc-wechat")
        assertEquals("acc-alipay", e2.accountId)
        assertEquals("cat-housing", e2.categoryId)
    }

    @Test
    fun `26 parses relative dates including day before yesterday and last friday`() {
        val e1 = parseOne("前天 打车 18")
        assertEquals(today.minusDays(2), e1.date)
        assertEquals("cat-transport", e1.categoryId)

        val e2 = parseOne("上周五 电影 69")
        assertEquals(LocalDate.of(2026, 12, 11), e2.date)
        assertEquals("cat-entertainment", e2.categoryId)
    }

    @Test
    fun `27 parses trailing plus sign income and card last4`() {
        val e1 = parseOne("兼职 +320")
        assertEquals(ParsedEntryKind.INCOME, e1.kind)
        assertEquals(Money.ofYuan(320), e1.amount)
        assertEquals("cat-side", e1.categoryId)

        val e2 = parseOne("尾号8888 咖啡 28")
        assertEquals("acc-cmb-credit", e2.accountId)
        assertEquals(Money.ofYuan(28), e2.amount)
    }

    @Test
    fun `28 extracts clean learning keyword from note`() {
        assertEquals("瑞幸咖啡", SmartInputParser.extractLearningKeyword("瑞幸咖啡", "vx 瑞幸咖啡 18"))
        assertEquals("公司食堂", SmartInputParser.extractLearningKeyword("", "公司食堂 15.5"))
    }

    @Test
    fun `29 uses right-hand value for arithmetic expression with equals`() {
        val e = parseOne("午饭 200-30=170")
        assertEquals(ParsedEntryKind.EXPENSE, e.kind)
        assertEquals(Money.ofYuan(170), e.amount)
        assertEquals("午饭", e.note)
        assertEquals("cat-food", e.categoryId)
    }

    @Test
    fun `30 evaluates arithmetic expression without equals`() {
        val e = parseOne("买菜 25+18")
        assertEquals(Money.ofYuan(43), e.amount)
        assertEquals("买菜", e.note)
        assertEquals("cat-food", e.categoryId)
    }

    @Test
    fun `31 keeps arithmetic expression intact in multi-entry input`() {
        val list = SmartInputParser.parse(
            "早餐 8 午饭 200-30=170",
            accounts,
            categories,
            "acc-wechat",
            today,
        )
        assertEquals(2, list.size)
        assertEquals(Money.ofYuan(8), list[0].amount)
        assertEquals("早餐", list[0].note)
        assertEquals(Money.ofYuan(170), list[1].amount)
        assertEquals("午饭", list[1].note)
    }

    @Test
    fun `32 evaluates multiplication expression before trailing note`() {
        val e = parseOne("3*15 奶茶")
        assertEquals(Money.ofYuan(45), e.amount)
        assertEquals("奶茶", e.note)
        assertEquals("cat-food", e.categoryId)
    }

    @Test
    fun `33 keeps iso date and signed income out of arithmetic evaluation`() {
        val dateEntry = parseOne("2026-05-01 午饭 25")
        assertEquals(Money.ofYuan(25), dateEntry.amount)

        val income = parseOne("+5000 工资")
        assertEquals(ParsedEntryKind.INCOME, income.kind)
        assertEquals(Money.ofYuan(5000), income.amount)
    }

    @Test
    fun `34 keeps short date from splitting the following amount`() {
        val list = SmartInputParser.parse("12-23 奶茶 15 微信", accounts, categories, "acc-wechat", today)
        assertEquals(1, list.size)
        assertEquals(Money.ofYuan(15), list[0].amount)
    }

    @Test
    fun `35 parses numeric dates with and without year and rejects invalid calendar dates`() {
        val iso = parseOne("2026-05-01 午饭 25")
        assertEquals(LocalDate.of(2026, 5, 1), iso.date)
        assertEquals(Money.ofYuan(25), iso.amount)
        assertEquals("午饭", iso.note)

        val slashFull = parseOne("2025/02/28 午饭 25")
        assertEquals(LocalDate.of(2025, 2, 28), slashFull.date)
        assertEquals(Money.ofYuan(25), slashFull.amount)

        val shortFull = parseOne("12-23 奶茶 15")
        assertEquals(LocalDate.of(2026, 12, 23), shortFull.date)
        assertEquals(Money.ofYuan(15), shortFull.amount)
        assertEquals("奶茶", shortFull.note)

        val shortSingleDay = parseOne("12-3 奶茶 15")
        assertEquals(LocalDate.of(2026, 12, 3), shortSingleDay.date)
        assertEquals(Money.ofYuan(15), shortSingleDay.amount)
        assertEquals("奶茶", shortSingleDay.note)

        val shortSlash = parseOne("12/3 奶茶 15")
        assertEquals(LocalDate.of(2026, 12, 3), shortSlash.date)
        assertEquals(Money.ofYuan(15), shortSlash.amount)

        val crossYear = SmartInputParser.parse("12-28 跨年饭 120", accounts, categories, "acc-wechat", LocalDate.of(2026, 1, 5)).single()
        assertEquals(LocalDate.of(2025, 12, 28), crossYear.date)
        assertEquals(Money.ofYuan(120), crossYear.amount)

        val invalidLeap = parseOne("2026-02-29 午饭 25")
        assertEquals(today, invalidLeap.date)
        assertEquals(Money.ofYuan(25), invalidLeap.amount)

        val invalidShort = parseOne("04-31 奶茶 15")
        assertEquals(today, invalidShort.date)
        assertEquals(Money.ofYuan(15), invalidShort.amount)

        val arithmeticSub = parseOne("买菜 10-2")
        assertEquals(today, arithmeticSub.date)
        assertEquals(Money.ofYuan(8), arithmeticSub.amount)

        val arithmeticEq = parseOne("奶茶 12-3=9")
        assertEquals(today, arithmeticEq.date)
        assertEquals(Money.ofYuan(9), arithmeticEq.amount)
    }

    @Test
    fun `36 avoids battery size misparsed as day while keeping explicit day header`() {
        val battery = parseOne("买5号电池 10")
        assertEquals(today, battery.date)
        assertEquals(Money.ofYuan(10), battery.amount)
        assertEquals("cat-daily", battery.categoryId)

        val batteryNoAmount = parseOne("买5号电池")
        assertEquals(today, batteryNoAmount.date)
        assertNull(batteryNoAmount.amount)

        val explicitDay = parseOne("5号 午饭 25")
        assertEquals(LocalDate.of(2026, 12, 5), explicitDay.date)
        assertEquals(Money.ofYuan(25), explicitDay.amount)
        assertEquals("午饭", explicitDay.note)
    }

    @Test
    fun `37 scans all month characters so yueka prefix does not block date`() {
        val e = parseOne("月卡续费 12月31日 30")
        assertEquals(LocalDate.of(2026, 12, 31), e.date)
        assertEquals(Money.ofYuan(30), e.amount)
        assertEquals("月卡续费", e.note)

        val noAmt = parseOne("月卡续费 12月31日")
        assertEquals(LocalDate.of(2026, 12, 31), noAmt.date)
        assertNull(noAmt.amount)
    }

    @Test
    fun `38 parses next weekday into next calendar week without falling into past`() {
        // today = Wed 2026-12-23 -> next calendar week is Mon 2026-12-28 .. Sun 2027-01-03
        val nextMon = parseOne("下周一 团建 200")
        assertEquals(LocalDate.of(2026, 12, 28), nextMon.date)
        assertTrue(nextMon.date.isAfter(today))
        assertEquals("团建", nextMon.note)
        assertEquals(Money.ofYuan(200), nextMon.amount)

        val nextFri = parseOne("下星期五 房租 3000")
        assertEquals(LocalDate.of(2027, 1, 1), nextFri.date)
        assertTrue(nextFri.date.isAfter(today))
        assertEquals("房租", nextFri.note)

        val plainMon = parseOne("周一 咖啡 18")
        assertEquals(LocalDate.of(2026, 12, 21), plainMon.date)
    }

    @Test
    fun `39 ignores quantifier numbers and supports sub-yuan units and four decimals`() {
        val cups = parseOne("买2杯咖啡 30")
        assertEquals(Money.ofYuan(30), cups.amount)
        assertEquals("cat-food", cups.categoryId)

        val cupsNoAmt = parseOne("买2杯咖啡")
        assertNull(cupsNoAmt.amount)

        val quantifierCases = listOf(
            "买3份外卖 60" to Money.ofYuan(60),
            "买5个苹果 12" to Money.ofYuan(12),
            "买2瓶水 6" to Money.ofYuan(6),
            "买2张电影票 90" to Money.ofYuan(90),
            "买3件衣服 299" to Money.ofYuan(299),
            "买2盒牛奶 24" to Money.ofYuan(24),
            "买1袋大米 45" to Money.ofYuan(45),
            "洗车3次 100" to Money.ofYuan(100),
            "住5天酒店 1200" to Money.ofYuan(1200),
            "4人聚餐 400" to Money.ofYuan(400),
            "买2斤草莓 38" to Money.ofYuan(38),
            "买3支笔 15" to Money.ofYuan(15),
            "停车30分钟 5" to Money.ofYuan(5),
        )
        for ((text, expected) in quantifierCases) {
            assertEquals("Failed for '$text'", expected, parseOne(text).amount)
        }

        assertEquals(Money.parse("0.50"), parseOne("塑料袋 5毛").amount)
        assertEquals(Money.parse("0.50"), parseOne("塑料袋 5角").amount)
        assertEquals(Money.parse("0.05"), parseOne("利息 5分").amount)
        assertEquals(Money.ofYuan(15000), parseOne("工资 1.5万").amount)
        assertEquals(Money.ofYuan(2500), parseOne("兼职 2.5k").amount)

        assertEquals(Money.parse("12.3456"), parseOne("基金收益 12.3456").amount)
        assertEquals(Money.parse("0.0025"), parseOne("手续费 0.0025").amount)
        assertEquals(Money.parse("1.2350"), parseOne("手续费 1.2345+0.0005").amount)
    }

    @Test
    fun `40 distinguishes income transfer received-transfer and standalone AA`() {
        assertEquals(ParsedEntryKind.INCOME, parseOne("收入 500").kind)
        assertEquals(Money.ofYuan(500), parseOne("收入 500").amount)
        assertEquals(ParsedEntryKind.INCOME, parseOne("收款 500").kind)
        assertEquals(ParsedEntryKind.INCOME, parseOne("进账 500").kind)

        val recvTransfer = parseOne("收到转账 100")
        assertEquals(ParsedEntryKind.INCOME, recvTransfer.kind)
        assertEquals(Money.ofYuan(100), recvTransfer.amount)

        val zhuanLai = parseOne("转来 100")
        assertEquals(ParsedEntryKind.INCOME, zhuanLai.kind)
        assertEquals(Money.ofYuan(100), zhuanLai.amount)

        val plainTransfer = parseOne("转账 100")
        assertEquals(ParsedEntryKind.TRANSFER, plainTransfer.kind)
        assertEquals(Money.ofYuan(100), plainTransfer.amount)
        assertNull(plainTransfer.toAccountId)

        val aarons = parseOne("aarons coffee 30")
        assertEquals(ParsedEntryKind.EXPENSE, aarons.kind)
        assertEquals(Money.ofYuan(30), aarons.amount)
        assertFalse(aarons.suggestAa)

        val standaloneAa = parseOne("AA 聚餐 200")
        assertEquals(ParsedEntryKind.AA, standaloneAa.kind)
        assertEquals(Money.ofYuan(200), standaloneAa.amount)

        val trailingAa = parseOne("火锅 AA 200")
        assertEquals(ParsedEntryKind.EXPENSE, trailingAa.kind)
        assertTrue(trailingAa.suggestAa)
    }

    @Test
    fun `41 resolves dual accounts for transfer and repayment and matches longer bank aliases first`() {
        val richAccounts = accounts + listOf(
            ParserAccountHint("acc-icbc-debit", "工商银行储蓄卡", "工商银行", "1111", false),
            ParserAccountHint("acc-cmbc", "民生银行储蓄卡", "民生银行", "2222", false),
            ParserAccountHint("acc-boc", "中国银行储蓄卡", "中国银行", "3333", false),
            ParserAccountHint("acc-bocom", "交通银行储蓄卡", "交通银行", "4444", false),
        )

        val transfer = SmartInputParser.parse("从招行转到工行 1000", richAccounts, categories, "acc-wechat", today).single()
        assertEquals(ParsedEntryKind.TRANSFER, transfer.kind)
        assertEquals(Money.ofYuan(1000), transfer.amount)
        assertEquals("acc-cmb-debit", transfer.accountId)
        assertEquals("acc-icbc-debit", transfer.toAccountId)

        val repay = SmartInputParser.parse("用支付宝还招行信用卡 3000", richAccounts, categories, "acc-wechat", today).single()
        assertEquals(ParsedEntryKind.REPAYMENT, repay.kind)
        assertEquals(Money.ofYuan(3000), repay.amount)
        assertEquals("acc-alipay", repay.accountId)
        assertEquals("acc-cmb-credit", repay.toAccountId)

        val repayReversed = SmartInputParser.parse("招行信用卡还款 用支付宝 3000", richAccounts, categories, "acc-wechat", today).single()
        assertEquals(ParsedEntryKind.REPAYMENT, repayReversed.kind)
        assertEquals("acc-alipay", repayReversed.accountId)
        assertEquals("acc-cmb-credit", repayReversed.toAccountId)

        val destOnlyTransfer = SmartInputParser.parse("转到工行 500", richAccounts, categories, "acc-wechat", today).single()
        assertEquals(ParsedEntryKind.TRANSFER, destOnlyTransfer.kind)
        assertEquals("acc-wechat", destOnlyTransfer.accountId)
        assertEquals("acc-icbc-debit", destOnlyTransfer.toAccountId)

        val cmbc = SmartInputParser.parse("cmbc 咖啡 20", richAccounts, categories, "acc-wechat", today).single()
        assertEquals("acc-cmbc", cmbc.accountId)

        val cmb = SmartInputParser.parse("cmb 咖啡 20", richAccounts, categories, "acc-wechat", today).single()
        assertEquals("acc-cmb-debit", cmb.accountId)

        val bocom = SmartInputParser.parse("bocom 咖啡 20", richAccounts, categories, "acc-wechat", today).single()
        assertEquals("acc-bocom", bocom.accountId)

        val boc = SmartInputParser.parse("boc 咖啡 20", richAccounts, categories, "acc-wechat", today).single()
        assertEquals("acc-boc", boc.accountId)
    }
}
