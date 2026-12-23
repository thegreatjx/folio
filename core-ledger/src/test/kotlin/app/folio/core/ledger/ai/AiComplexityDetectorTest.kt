package app.folio.core.ledger.ai

import app.folio.core.ledger.ParserAccountHint
import app.folio.core.ledger.ParserCategoryHint
import app.folio.core.ledger.ParsedField
import app.folio.core.ledger.SmartInputParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.time.LocalDate

class AiComplexityDetectorTest {
    private val today = LocalDate.of(2026, 12, 23)

    // Mirrors SeedData accounts where 微信零钱 + 零钱通 and 支付宝余额 + 余额宝 coexist.
    private val seedAccounts = listOf(
        ParserAccountHint("acc-debit-main", "招商银行储蓄卡", "招商银行", null, false),
        ParserAccountHint("acc-wechat-wallet", "微信零钱", "微信支付", null, false),
        ParserAccountHint("acc-alipay-balance", "支付宝余额", "支付宝", null, false),
        ParserAccountHint("acc-credit-main", "招商银行信用卡", "招商银行", null, true),
        ParserAccountHint("acc-huabei", "花呗", "蚂蚁花呗", null, true),
        ParserAccountHint("acc-yuebao", "余额宝", "支付宝余额宝", null, false),
        ParserAccountHint("acc-lingqiantong", "零钱通", "微信零钱通", null, false),
    )

    private val seedCategories = listOf(
        ParserCategoryHint("cat-exp-food", "餐饮", false),
        ParserCategoryHint("cat-exp-transport", "交通", false),
        ParserCategoryHint("cat-exp-shopping", "购物", false),
        ParserCategoryHint("cat-exp-daily", "日用", false),
        ParserCategoryHint("cat-exp-medical", "医疗", false),
        ParserCategoryHint("cat-exp-other", "其他", false),
    )

    @Test
    fun everydayShortInputsStayLocalOnlyWithSeedAccounts() {
        val localOnlyCases = listOf(
            "奶茶 15 微信",
            "咖啡 5 元",
            "吃面 15",
            "布洛芬 50 微信",
            "路边摊不知名小吃 18 微信",
            "坐车 3 微信",
            "路边摊 12 微信",
            "未知物品 20",
        )
        for (input in localOnlyCases) {
            val parsed = SmartInputParser.parse(input, seedAccounts, seedCategories, "acc-wechat-wallet", today)
            val signal = AiComplexityDetector.evaluate(input, parsed)
            assertEquals("Expected LOCAL_ONLY for '$input' but got ${signal.tier} (${signal.reasons})", AiRoutingTier.LOCAL_ONLY, signal.tier)
        }
    }

    @Test
    fun dailyKeywordsResolveCorrectCategoryAndHighAccountConfidence() {
        val milkTea = SmartInputParser.parse("奶茶 15 微信", seedAccounts, seedCategories, "acc-debit-main", today).single()
        assertEquals("cat-exp-food", milkTea.categoryId)
        assertEquals("acc-wechat-wallet", milkTea.accountId)
        assertFalse(milkTea.isLowConfidence(ParsedField.CATEGORY))
        assertFalse(milkTea.isLowConfidence(ParsedField.ACCOUNT))

        val coffeeAlipay = SmartInputParser.parse("咖啡 5 支付宝", seedAccounts, seedCategories, "acc-debit-main", today).single()
        assertEquals("cat-exp-food", coffeeAlipay.categoryId)
        assertEquals("acc-alipay-balance", coffeeAlipay.accountId)
        assertFalse(coffeeAlipay.isLowConfidence(ParsedField.ACCOUNT))

        val noodle = SmartInputParser.parse("吃面 15", seedAccounts, seedCategories, "acc-wechat-wallet", today).single()
        assertEquals("cat-exp-food", noodle.categoryId)
        assertFalse(noodle.isLowConfidence(ParsedField.CATEGORY))

        val ride = SmartInputParser.parse("坐车 3", seedAccounts, seedCategories, "acc-wechat-wallet", today).single()
        assertEquals("cat-exp-transport", ride.categoryId)
        assertFalse(ride.isLowConfidence(ParsedField.CATEGORY))

        val medicine = SmartInputParser.parse("布洛芬 50 微信", seedAccounts, seedCategories, "acc-wechat-wallet", today).single()
        assertEquals("cat-exp-medical", medicine.categoryId)
        assertEquals("acc-wechat-wallet", medicine.accountId)
        assertFalse(medicine.isLowConfidence(ParsedField.CATEGORY))
        assertFalse(medicine.isLowConfidence(ParsedField.ACCOUNT))
    }

    @Test
    fun complexTakeoverCasesTriggerTakeover() {
        val takeoverCases = listOf(
            "昨晚火锅 380 满 300 减 50 和朋友两人 AA",
            "dinner 200-30 AA refund 89.5",
            "奶茶 18*2 微信",
            "午饭 32/2",
            "咖啡 $5",
            "买衣服 200 退货 89",
            "帮室友垫付外卖 45",
            "这是一段很长却没有写任何金额的奇怪账单描述",
        )
        for (input in takeoverCases) {
            val parsed = SmartInputParser.parse(input, seedAccounts, seedCategories, "acc-wechat-wallet", today)
            val signal = AiComplexityDetector.evaluate(input, parsed)
            assertEquals("Expected TAKEOVER for '$input' but got ${signal.tier}", AiRoutingTier.TAKEOVER, signal.tier)
        }
    }

    @Test
    fun dateHyphenDoesNotFalselyTriggerMathTakeover() {
        val input = "12-23 奶茶 15 微信"
        val parsed = SmartInputParser.parse(input, seedAccounts, seedCategories, "acc-wechat-wallet", today)
        assertEquals(AiRoutingTier.LOCAL_ONLY, AiComplexityDetector.evaluate(input, parsed).tier)
    }
}
