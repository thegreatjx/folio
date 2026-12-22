package app.folio.core.ledger

import org.junit.Assert.assertEquals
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
        ParserCategoryHint("cat-other", "其他", false),
        ParserCategoryHint("cat-salary", "工资", true),
        ParserCategoryHint("cat-inc-other", "其他收入", true),
    )

    @Test
    fun `parses taxi expense accurately`() {
        val list = SmartInputParser.parse("打车 13 元", accounts, categories, "acc-wechat", today)
        assertEquals(1, list.size)
        val e = list.first()
        assertEquals(ParsedEntryKind.EXPENSE, e.kind)
        assertEquals(Money.ofYuan(13), e.amount)
        assertEquals("cat-transport", e.categoryId)
        assertEquals("acc-wechat", e.accountId)
        assertEquals(today, e.date)
    }

    @Test
    fun `parses yesterday hotpot with bank alias and suggests AA`() {
        val list = SmartInputParser.parse("昨天和朋友吃火锅 268 用招行卡", accounts, categories, "acc-wechat", today)
        assertEquals(1, list.size)
        val e = list.first()
        assertEquals(ParsedEntryKind.EXPENSE, e.kind)
        assertEquals(Money.ofYuan(268), e.amount)
        assertEquals("cat-food", e.categoryId)
        assertEquals("acc-cmb-debit", e.accountId)
        assertEquals(today.minusDays(1), e.date)
        assertTrue(e.isLowConfidence(ParsedField.ACCOUNT))
        assertTrue(e.suggestAa)
    }

    @Test
    fun `parses salary income`() {
        val list = SmartInputParser.parse("发工资 15000", accounts, categories, "acc-cmb-debit", today)
        assertEquals(1, list.size)
        val e = list.first()
        assertEquals(ParsedEntryKind.INCOME, e.kind)
        assertEquals(Money.ofYuan(15000), e.amount)
        assertEquals("cat-salary", e.categoryId)
    }

    @Test
    fun `splits multiple entries in one line and applies global account modifier`() {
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
    fun `parses colloquial chinese numbers and yuan-jiao`() {
        val a = SmartInputParser.parse("打车 13块5", accounts, categories, "acc-wechat", today)
        assertEquals(Money.parse("13.50"), a.first().amount)

        val b = SmartInputParser.parse("买衣服 一千二元", accounts, categories, "acc-wechat", today)
        assertEquals(Money.ofYuan(1200), b.first().amount)
        assertEquals("cat-shopping", b.first().categoryId)
    }

    @Test
    fun `parses credit card repayment trigger`() {
        val list = SmartInputParser.parse("还招行信用卡 3000", accounts, categories, "acc-cmb-debit", today)
        assertEquals(1, list.size)
        assertEquals(ParsedEntryKind.REPAYMENT, list.first().kind)
        assertEquals(Money.ofYuan(3000), list.first().amount)
        assertEquals("acc-cmb-credit", list.first().toAccountId)
    }
}
