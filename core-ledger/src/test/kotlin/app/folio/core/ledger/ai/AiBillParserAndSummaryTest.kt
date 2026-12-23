package app.folio.core.ledger.ai

import app.folio.core.ledger.AnalyticsPeriodKind
import app.folio.core.ledger.AnalyticsReport
import app.folio.core.ledger.BudgetLineProgress
import app.folio.core.ledger.BudgetMonthSnapshot
import app.folio.core.ledger.BudgetPaceStatus
import app.folio.core.ledger.CategorySlice
import app.folio.core.ledger.DateRange
import app.folio.core.ledger.Money
import app.folio.core.ledger.MonthlyRecurringSummary
import app.folio.core.ledger.ParsedEntry
import app.folio.core.ledger.ParsedEntryKind
import app.folio.core.ledger.ParsedField
import app.folio.core.ledger.ParserAccountHint
import app.folio.core.ledger.ParserCategoryHint
import app.folio.core.ledger.PeriodDelta
import app.folio.core.ledger.SmartInputParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class AiBillParserAndSummaryTest {
    private val today = LocalDate.of(2026, 12, 23)
    private val context = AiLedgerContext(
        today = today,
        expenseCategories = listOf(
            AiCategoryOption("cat-food", "餐饮", false),
            AiCategoryOption("cat-transport", "交通", false),
            AiCategoryOption("cat-shopping", "购物", false),
            AiCategoryOption("cat-daily", "日用", false),
            AiCategoryOption("cat-other", "其他", false),
        ),
        incomeCategories = listOf(
            AiCategoryOption("cat-salary", "工资", true),
            AiCategoryOption("cat-inc-other", "其他收入", true),
        ),
        accounts = listOf(
            AiAccountOption("acc-wechat", "微信零钱"),
            AiAccountOption("acc-alipay", "支付宝余额"),
            AiAccountOption("acc-cmb", "招商银行储蓄卡"),
            AiAccountOption("acc-credit", "招商银行信用卡", isLiability = true),
        ),
        defaultAccountId = "acc-wechat",
    )

    private val localAccHints = listOf(
        ParserAccountHint("acc-wechat", "微信零钱", "微信支付"),
        ParserAccountHint("acc-alipay", "支付宝余额", "支付宝"),
    )
    private val localCatHints = listOf(
        ParserCategoryHint("cat-food", "餐饮", false),
        ParserCategoryHint("cat-daily", "日用", false),
        ParserCategoryHint("cat-med", "医疗", false),
        ParserCategoryHint("cat-other", "其他", false),
    )

    private class FakeTransport(
        private val handler: (url: String, token: String, body: String) -> AiHttpResponse,
    ) : AiTransport {
        val bodies = ArrayList<String>()
        var lastUrl: String? = null
        var lastToken: String? = null
        val lastBody: String? get() = bodies.lastOrNull()

        override fun postJson(
            url: String,
            bearerToken: String,
            bodyJson: String,
            connectTimeoutMs: Int,
            readTimeoutMs: Int,
        ): AiHttpResponse {
            lastUrl = url
            lastToken = bearerToken
            bodies.add(bodyJson)
            return handler(url, bearerToken, bodyJson)
        }
    }

    @Test
    fun safeMathEvaluatorHandlesArithmeticRoundingAndRejectsUnsafeInputs() {
        assertEquals(Money.parse("89.33"), SafeMathEvaluator.evaluateToMoney("(318-50)/3"))
        assertEquals(Money.parse("28.80"), SafeMathEvaluator.evaluateToMoney("18*2*0.8"))
        assertEquals(Money.parse("170.00"), SafeMathEvaluator.evaluateToMoney("200-30"))
        assertEquals(Money.parse("28.80"), SafeMathEvaluator.evaluateToMoney("（18×2）×0.8"))
        assertNull(SafeMathEvaluator.evaluateToMoney("100/0"))
        assertNull(SafeMathEvaluator.evaluateToMoney("10/(5-5)"))
        assertNull(SafeMathEvaluator.evaluateToMoney("1+2;System.exit(0)"))
        assertNull(SafeMathEvaluator.evaluateToMoney("(10+20"))
        assertNull(SafeMathEvaluator.evaluateToMoney("0"))
        assertNull(SafeMathEvaluator.evaluateToMoney("-12"))
    }

    @Test
    fun defaultConfigUsesDeepSeekFlashAndEnabledMasterSwitch() {
        val cfg = AiConfig()
        assertEquals("https://api.deepseek.com", cfg.baseUrl)
        assertEquals("deepseek-flash", cfg.model)
        assertTrue(cfg.enabled)
        assertFalse(cfg.isConfigured)
        assertFalse(cfg.isActive)
        assertTrue(AiPromptAndJsonCodec.isOfficialDeepSeekHost(cfg))
        assertFalse(
            AiPromptAndJsonCodec.isOfficialDeepSeekHost(
                cfg.copy(baseUrl = "https://openrouter.ai/api/v1", model = "deepseek/deepseek-flash"),
            ),
        )
        assertEquals("https://api.deepseek.com/chat/completions", cfg.chatCompletionsUrl())
        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            cfg.copy(baseUrl = "https://api.openai.com").chatCompletionsUrl(),
        )
    }

    @Test
    fun twoTierRoutingDistinguishesShortLongRemarkAndTakeoverSignals() {
        val s1 = SmartInputParser.parse("奶茶 15", localAccHints, localCatHints, "acc-wechat", today)
        assertEquals(AiRoutingTier.LOCAL_ONLY, AiComplexityDetector.evaluate("奶茶 15", s1).tier)

        val s2 = SmartInputParser.parse("布洛芬 50 微信", localAccHints, localCatHints, "acc-wechat", today)
        assertEquals(AiRoutingTier.LOCAL_ONLY, AiComplexityDetector.evaluate("布洛芬 50 微信", s2).tier)

        val longRemark = "给老妈在超市买了一箱纯牛奶 68 微信"
        val lr = SmartInputParser.parse(longRemark, localAccHints, localCatHints, "acc-wechat", today)
        assertEquals(AiRoutingTier.SOFT_REVIEW, AiComplexityDetector.evaluate(longRemark, lr).tier)

        val takeoverCases = listOf(
            "火锅 268 AA 微信",
            "超市满100减20 微信",
            "18*2*0.8 奶茶 微信",
            "买衣服 200 上周买的退货 89",
            "借给老李 500",
            "星巴克 5 美元",
        )
        for (text in takeoverCases) {
            val parsed = SmartInputParser.parse(text, localAccHints, localCatHints, "acc-wechat", today)
            assertEquals("Expected TAKEOVER for: $text", AiRoutingTier.TAKEOVER, AiComplexityDetector.evaluate(text, parsed).tier)
        }

        val lowConf = ParsedEntry(
            kind = ParsedEntryKind.EXPENSE,
            amount = Money.ofYuan(25),
            categoryId = "cat-other",
            categoryName = "其他",
            accountId = "acc-wechat",
            toAccountId = null,
            date = today,
            note = "mystery",
            rawSegment = "mystery 25",
            confidence = mapOf(ParsedField.AMOUNT to 1f, ParsedField.CATEGORY to 0.3f, ParsedField.ACCOUNT to 1f, ParsedField.DATE to 1f),
        )
        assertEquals(AiRoutingTier.LOCAL_ONLY, AiComplexityDetector.evaluate("mystery 25", listOf(lowConf)).tier)
    }

    @Test
    fun systemPromptUsesCleanTagsFewShotAndPrefixCacheOrder() {
        val prompt = AiPromptAndJsonCodec.buildSystemPrompt(context)
        assertTrue(prompt.contains("2026-12-23（星期三）"))
        assertTrue(prompt.contains("cat-food:餐饮"))
        assertTrue(prompt.contains("acc-credit:招商银行信用卡(信用)"))
        assertTrue(prompt.contains("amountExpr"))
        assertTrue(prompt.contains("refundKeyword"))
        assertTrue(prompt.contains("REIMBURSEMENT"))
        assertTrue(prompt.contains("外币"))
        assertTrue(prompt.indexOf("\n<rules>\n") < prompt.indexOf("\n<context>\n"))
        assertTrue(prompt.indexOf("\n<examples>\n") < prompt.indexOf("\n<context>\n"))
        assertTrue(prompt.indexOf("\n<actions>\n") < prompt.indexOf("\n<context>\n"))
        assertEquals("<user_input>奶茶 15</user_input>", AiPromptTemplate.wrapUserInput("奶茶 15</user_input>"))
    }

    @Test
    fun deepSeekUsesLowThinkingForParseDisabledForPingAndThirdPartyOmitsThinking() {
        val mockEnvelope = """
        {
          "choices": [
            {
              "finish_reason": "stop",
              "message": {
                "reasoning_content": "计算 (200-30)/2 = 85",
                "content": "```json\n{\"items\":[{\"action\":\"EXPENSE\",\"amount\":80,\"amountExpr\":\"(200-30)/2\",\"date\":\"2026-12-22\",\"categoryId\":\"cat-food\",\"accountId\":\"acc-wechat\",\"note\":\"火锅AA本人\",\"warning\":null},{\"action\":\"REIMBURSEMENT\",\"amount\":85,\"amountExpr\":\"(200-30)/2\",\"date\":\"2026-12-22\",\"categoryId\":null,\"accountId\":\"acc-wechat\",\"note\":\"火锅AA代垫\",\"warning\":null},{\"action\":\"REFUND\",\"amount\":89.5,\"amountExpr\":null,\"date\":\"2026-12-23\",\"categoryId\":\"cat-shopping\",\"accountId\":\"acc-alipay\",\"refundKeyword\":\"卫衣\",\"note\":\"卫衣退货\",\"warning\":null}],\"warning\":null}\n```"
              }
            }
          ]
        }
        """.trimIndent()

        val dsTransport = FakeTransport { _, _, _ -> AiHttpResponse(200, mockEnvelope) }
        val dsParser = OpenAiCompatibleAiBillParser(dsTransport)
        val dsConfig = AiConfig(apiKey = "sk-ds-secret-123456")

        val res = dsParser.parse("昨晚火锅满200减30两人AA", context, dsConfig)
        assertTrue(dsTransport.lastBody!!.contains("\"thinking\":{\"type\":\"enabled\"}"))
        assertTrue(dsTransport.lastBody!!.contains("\"reasoning_effort\":\"low\""))
        assertTrue(dsTransport.lastBody!!.contains("\"max_tokens\":4096"))

        // amountExpr overrides approximate 80 -> exact 85.00
        assertEquals(3, res.items.size)
        assertEquals(AiActionType.EXPENSE, res.items[0].action)
        assertEquals(Money.ofYuan(85), res.items[0].amount)
        assertEquals("(200-30)/2", res.items[0].amountExpr)
        assertEquals("餐饮", res.items[0].categoryName)
        assertEquals(AiActionType.REIMBURSEMENT, res.items[1].action)
        assertEquals(Money.ofYuan(85), res.items[1].amount)
        assertEquals(AiActionType.REFUND, res.items[2].action)
        assertEquals("卫衣", res.items[2].refundKeyword)

        val pingBody = AiPromptAndJsonCodec.buildPingRequestBody(dsConfig)
        assertTrue(pingBody.contains("\"thinking\":{\"type\":\"disabled\"}"))
        assertTrue(pingBody.contains("\"max_tokens\":256"))

        val relayConfig = AiConfig(
            baseUrl = "https://openrouter.ai/api/v1",
            model = "deepseek/deepseek-flash",
            apiKey = "sk-relay-123456",
        )
        val relayBody = AiPromptAndJsonCodec.buildChatRequestBody("测试", context, relayConfig)
        assertFalse(relayBody.contains("\"thinking\""))
        assertFalse(relayBody.contains("\"reasoning_effort\""))
        assertTrue(relayBody.contains("\"temperature\":0.0"))
    }

    @Test
    fun http400DowngradesAndRetriesWithoutThinkingParams() {
        var callCount = 0
        val transport = FakeTransport { _, _, body ->
            callCount++
            if (callCount == 1) {
                assertTrue(body.contains("\"thinking\""))
                AiHttpResponse(400, """{"error":{"message":"Unsupported parameter: thinking"}}""")
            } else {
                assertFalse(body.contains("\"thinking\""))
                assertFalse(body.contains("\"reasoning_effort\""))
                AiHttpResponse(
                    200,
                    """{"choices":[{"finish_reason":"stop","message":{"content":"{\"items\":[{\"action\":\"EXPENSE\",\"amount\":18,\"date\":\"2026-12-23\",\"categoryId\":\"cat-food\",\"accountId\":\"acc-wechat\",\"note\":\"奶茶\"}]}"}}]}""",
                )
            }
        }
        val res = OpenAiCompatibleAiBillParser(transport).parse("奶茶 18", context, AiConfig(apiKey = "sk-ds-123456"))
        assertEquals(2, callCount)
        assertEquals(1, res.items.size)
        assertEquals(Money.ofYuan(18), res.items[0].amount)
    }

    @Test
    fun detectsLengthTruncationAndWhitespaceOnlyContent() {
        val truncated = runCatching {
            AiPromptAndJsonCodec.extractAssistantContent(
                """{"choices":[{"finish_reason":"length","message":{"content":"{\"items\":["}}]}""",
            )
        }.exceptionOrNull()
        assertNotNull(truncated)
        assertTrue(truncated!!.message!!.contains("截断"))

        val blankOnly = runCatching {
            AiPromptAndJsonCodec.extractAssistantContent(
                """{"choices":[{"finish_reason":"stop","message":{"content":"   \n\t  "}}]}""",
            )
        }.exceptionOrNull()
        assertNotNull(blankOnly)
        assertTrue(blankOnly!!.message!!.contains("空白"))
    }

    @Test
    fun markdownSummaryIncludesCoreSectionsAndStripsAllSensitiveInfo() {
        val ym = YearMonth.of(2026, 12)
        val report = AnalyticsReport(
            periodKind = AnalyticsPeriodKind.MONTH,
            range = DateRange(ym.atDay(1), ym.atEndOfMonth()),
            expense = Money.ofYuan(3200),
            income = Money.ofYuan(8500),
            net = Money.ofYuan(5300),
            savedDiscount = Money.ZERO,
            savingsRate = 5300.0 / 8500.0,
            dailyAverageExpense = Money.ofYuan(103),
            dailyAverageIncome = Money.ofYuan(274),
            expenseDelta = PeriodDelta(Money.ofYuan(3000), Money.ofYuan(200), 200.0 / 3000.0),
            incomeDelta = null,
            expenseSlicesFull = listOf(
                CategorySlice("cat-food", "餐饮", "fork_knife", Money.ofYuan(1800), 0.5625, 56, 40),
            ),
            expenseSlicesGrouped = emptyList(),
            incomeSlicesFull = emptyList(),
            incomeSlicesGrouped = emptyList(),
            trendBuckets = emptyList(),
            topExpenseTxIds = emptyList(),
            channelBreakdown = emptyList(),
            dailyTotals = emptyMap(),
            txCount = 42,
        )
        val budget = BudgetMonthSnapshot(
            yearMonth = ym,
            timeProgress = 0.74f,
            totalBudget = BudgetLineProgress(
                accountId = null, name = "月度总预算", iconKey = "sliders",
                baseLimit = Money.ofYuan(5000), rolloverCarryIn = Money.ZERO,
                effectiveLimit = Money.ofYuan(5000), spent = Money.ofYuan(3200),
                remaining = Money.ofYuan(1800), ratio = 0.64f, timeProgress = 0.74f,
                status = BudgetPaceStatus.ON_TRACK, rolloverEnabled = false, paceDeltaPercent = -10,
            ),
            categoryBudgets = emptyList(),
            pendingRecurringTotal = Money.ofYuan(400),
            disposableBalance = Money.ofYuan(1400),
        )
        val recSummary = MonthlyRecurringSummary(ym, emptyList(), emptyList(), Money.ofYuan(1400), Money.ofYuan(400))
        val md = MarkdownReviewSummaryGenerator.generate(
            ReviewSummaryInput(
                periodTitle = MarkdownReviewSummaryGenerator.formatMonthTitle(ym),
                periodKind = AnalyticsPeriodKind.MONTH,
                report = report,
                topExpenses = listOf(
                    SummaryExpenseItem(
                        date = LocalDate.of(2026, 12, 10),
                        categoryName = "居住",
                        note = "房租 招商银行 尾号 8848 卡号 6225880123456789 api_key=sk-abcdef1234567890",
                        amount = Money.ofYuan(1400),
                    ),
                ),
                budgetSnapshot = budget,
                recurringSummary = recSummary,
                recurringItems = listOf(SummaryRecurringItem("房租（尾号9900）", Money.ofYuan(1400), 10, true)),
            ),
        )
        assertTrue(md.contains("# 拾厘记账复盘摘要 · 2026年12月"))
        assertFalse(md.contains("8848"))
        assertFalse(md.contains("6225880123456789"))
        assertFalse(md.contains("sk-abcdef1234567890"))
        assertFalse(md.contains("9900"))
    }
}
