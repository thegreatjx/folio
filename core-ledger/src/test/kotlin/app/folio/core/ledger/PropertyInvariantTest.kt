package app.folio.core.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.util.Locale
import kotlin.random.Random

class PropertyInvariantTest {

    // --- 1. Money properties & fixed bugs (Long.MIN_VALUE, Locale, round-trip) ---

    @Test
    fun `property - Money formatPlainInput and parse round-trip across random and extreme values`() {
        val rng = Random(202601)
        val extremes = listOf(
            0L, 1L, -1L, 99L, -99L, 100L, -100L, 9999L, -9999L, 10000L, -10000L,
            Long.MAX_VALUE, Long.MIN_VALUE, Long.MIN_VALUE + 1L,
        )
        for (v in extremes) {
            val m = Money(v)
            assertEquals("Round-trip failed for $v", m, Money.parse(m.formatPlainInput()))
        }
        repeat(5_000) {
            val m = Money(rng.nextLong())
            assertEquals(m, Money.parse(m.formatPlainInput()))
        }
    }

    @Test
    fun `property - Money format matches BigDecimal HALF_UP, is locale-independent, and handles Long MIN_VALUE`() {
        val rng = Random(202602)
        val usSymbols = DecimalFormatSymbols(Locale.US)
        val groupedFmt = DecimalFormat("#,##0.00", usSymbols)
        val plainFmt = DecimalFormat("0.00", usSymbols)
        val scaleBd = BigDecimal.valueOf(Money.SCALE)

        val origLocale = Locale.getDefault()
        try {
            // Regression: German/French locales previously broke Money.format() with swapped ',' and '.'
            for (loc in listOf(Locale.GERMANY, Locale.FRANCE, Locale.US, Locale.CHINA)) {
                Locale.setDefault(loc)
                assertEquals("-¥922,337,203,685,477.58", Money(Long.MIN_VALUE).format())
                assertEquals("-¥922337203685477.58", Money(Long.MIN_VALUE).format(withGrouping = false))
                assertEquals("¥1,234.56", Money.ofCents(123456).format())

                repeat(1_000) {
                    val v = rng.nextLong()
                    val m = Money(v)
                    val showSign = rng.nextBoolean()
                    val grouping = rng.nextBoolean()
                    val actual = m.format(showSign = showSign, symbol = "¥", withGrouping = grouping)
                    assertTrue("Double minus bug for $v: $actual", !actual.contains("-¥-"))

                    val absBd = BigDecimal.valueOf(v).abs().divide(scaleBd, 2, RoundingMode.HALF_UP)
                    val prefix = when {
                        v < 0L -> "-¥"
                        showSign && v > 0L -> "+¥"
                        else -> "¥"
                    }
                    val expected = prefix + (if (grouping) groupedFmt else plainFmt).format(absBd)
                    assertEquals("Mismatch for $v in $loc", expected, actual)
                }
            }
        } finally {
            Locale.setDefault(origLocale)
        }
    }

    @Test
    fun `property - Money absolute is non-negative and throws explicitly on Long MIN_VALUE`() {
        val rng = Random(202603)
        repeat(2_000) {
            val v = rng.nextLong()
            if (v == Long.MIN_VALUE) return@repeat
            val m = Money(v)
            assertTrue(m.absolute.minor >= 0L)
            assertEquals(Money.ZERO, m + (-m))
        }
        try {
            Money(Long.MIN_VALUE).absolute
            fail("Expected ArithmeticException for Money(Long.MIN_VALUE).absolute")
        } catch (_: ArithmeticException) {
            // Expected
        }
    }

    // --- 2. Ids properties & fixed bugs (HLC >9999 rollover, Locale, UUIDv7 monotonicity) ---

    @Test
    fun `property - HlcClock strictly monotonic across 25000 calls, counter rollovers, clock skew, and Arabic locale`() {
        val origLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale("ar", "EG"))
            val formatRegex = Regex("""^\d{13}-\d{4}-node$""")
            var prev = HlcClock.now(wallMs = -100L, nodeId = "node")
            assertTrue("Invalid HLC format: $prev", formatRegex.matches(prev))

            val baseWall = 1_800_000_000_000L
            // 25,000 calls at same/skewed wall time forces >2 full rollovers past 9999
            repeat(25_000) { i ->
                val wall = if (i % 5000 == 0) baseWall - 1000L else baseWall
                val cur = HlcClock.now(wall, "node")
                assertTrue("Invalid HLC format: $cur", formatRegex.matches(cur))
                assertTrue("Monotonicity broken at $i: $prev >= $cur", prev < cur)
                prev = cur
            }
        } finally {
            Locale.setDefault(origLocale)
        }
    }

    @Test
    fun `property - UuidV7 strictly monotonic, unique, and RFC 9562 compliant across sub-ms rollovers`() {
        val baseMs = 1_800_000_000_000L
        val seen = HashSet<String>(10_000)
        var prev = UuidV7.next(baseMs)
        seen.add(prev)
        // 10,000 calls at same/decreasing ms forces >2 rollovers past 12-bit sequence (4095)
        repeat(10_000) { i ->
            val ts = if (i % 3 == 0) baseMs - i else baseMs
            val cur = UuidV7.next(ts)
            assertEquals(36, cur.length)
            assertEquals('7', cur[14])
            assertTrue("Bad RFC 9562 variant in $cur", cur[19] in "89ab")
            assertTrue("UUIDv7 monotonicity broken at $i: $prev >= $cur", prev < cur)
            assertTrue("Duplicate UUIDv7: $cur", seen.add(cur))
            prev = cur
        }
    }

    // --- 3. CalculatorEvaluator properties (oracle equivalence + fuzz safety) ---

    @Test
    fun `property - CalculatorEvaluator matches BigDecimal reference oracle on 2000 random expressions`() {
        val rng = Random(202604)
        val ops = charArrayOf('+', '-', '*', '/', '×', '÷')
        repeat(2_000) {
            val termCount = rng.nextInt(1, 7)
            val expr = buildString {
                if (rng.nextInt(5) == 0) append('-')
                repeat(termCount) { idx ->
                    if (idx > 0) {
                        if (rng.nextBoolean()) append(' ')
                        append(ops[rng.nextInt(ops.size)])
                        if (rng.nextBoolean()) append(' ')
                    }
                    val intPart = rng.nextInt(0, 50_000)
                    append(intPart)
                    if (rng.nextBoolean()) {
                        append('.')
                        val decs = rng.nextInt(1, 4)
                        repeat(decs) { append(rng.nextInt(0, 10)) }
                    }
                }
                if (rng.nextInt(4) == 0) append(ops[rng.nextInt(ops.size)])
            }
            val actual = CalculatorEvaluator.evaluate(expr)
            val expected = referenceCalc(expr)
            assertEquals("Mismatch on expr='$expr'", expected, actual)
            if (actual != null) assertTrue("Must be non-negative: $actual", !actual.isNegative)
        }
    }

    @Test
    fun `property - CalculatorEvaluator never throws on arbitrary fuzz strings`() {
        val rng = Random(202605)
        val alphabet = "0123456789+-*/×÷. eE()¥aZ\t\n"
        repeat(1_000) {
            val s = CharArray(rng.nextInt(0, 40)) { alphabet[rng.nextInt(alphabet.length)] }.concatToString()
            val res = CalculatorEvaluator.evaluate(s)
            if (res != null) assertTrue(!res.isNegative)
        }
    }

    private fun referenceCalc(expr: String): Money? {
        val normalized = expr.replace("×", "*").replace("÷", "/").replace(" ", "").trimEnd('+', '-', '*', '/')
        if (normalized.isEmpty()) return null
        val tokens = mutableListOf<String>()
        val num = StringBuilder()
        for (ch in normalized) {
            when {
                ch.isDigit() || ch == '.' -> num.append(ch)
                ch in "+-*/" -> {
                    if (num.isEmpty()) {
                        if (ch == '-' && tokens.isEmpty()) { num.append(ch); continue }
                        return null
                    }
                    tokens.add(num.toString()); num.clear(); tokens.add(ch.toString())
                }
                else -> return null
            }
        }
        if (num.isNotEmpty()) tokens.add(num.toString())
        return try {
            val values = mutableListOf<BigDecimal>()
            val ops = mutableListOf<String>()
            var i = 0
            while (i < tokens.size) {
                val t = tokens[i]
                if (t == "*" || t == "/") {
                    val left = values.removeAt(values.lastIndex)
                    val right = BigDecimal(tokens.getOrNull(i + 1) ?: return null)
                    if (t == "/") {
                        if (right.compareTo(BigDecimal.ZERO) == 0) return null
                        values.add(left.divide(right, 6, RoundingMode.HALF_UP))
                    } else {
                        values.add(left.multiply(right))
                    }
                    i += 2
                } else if (t == "+" || t == "-") {
                    ops.add(t); i++
                } else {
                    values.add(BigDecimal(t)); i++
                }
            }
            var acc = values[0]
            for (idx in ops.indices) {
                acc = if (ops[idx] == "+") acc.add(values[idx + 1]) else acc.subtract(values[idx + 1])
            }
            if (acc < BigDecimal.ZERO) null else Money.ofBigDecimal(acc)
        } catch (_: Exception) {
            null
        }
    }

    // --- 4. LedgerEngine double-entry conservation & bug-fix properties ---

    @Test
    fun `property - all LedgerEngine builders satisfy zero-sum double-entry conservation`() {
        val rng = Random(202606)
        repeat(500) { i ->
            val amt = Money(rng.nextLong(1L, 1_000_000_000L))
            val now = 1_766_400_000_000L + i * 1000L
            val drafts = mutableListOf(
                LedgerEngine.expense("L1", now, "a1", "e1", amt, discount = Money(rng.nextLong(0L, 100_000L))),
                LedgerEngine.income("L1", now, "a1", "i1", amt),
                LedgerEngine.transfer("L1", now, "a1", "a2", amt),
                LedgerEngine.creditRepayment("L1", now, "a1", "l1", amt),
                LedgerEngine.refund("L1", now, "a1", "e1", amt),
                LedgerEngine.reimburseAdvance("L1", now, "a1", "r1", amt),
                LedgerEngine.reimburseSettle("L1", now, "r1", "a1", amt, amt),
                LedgerEngine.debtLend("L1", now, "a1", "r1", amt),
                LedgerEngine.debtBorrow("L1", now, "a1", "p1", amt),
                LedgerEngine.debtCollect("L1", now, "r1", "a1", amt),
            )
            if (amt.minor > 2L) {
                val fee = Money(rng.nextLong(1L, amt.minor))
                drafts += LedgerEngine.transfer("L1", now, "a1", "a2", amt, fee, "e-fee", feeDeductedFromTransfer = true)
                drafts += LedgerEngine.transfer("L1", now, "a1", "a2", amt, fee, "e-fee", feeDeductedFromTransfer = false)
                drafts += LedgerEngine.reimburseSettle("L1", now, "r1", "a1", amt, fee, shortfallExpenseCategoryId = "e1")
                val myShare = Money(amt.minor - fee.minor)
                drafts += LedgerEngine.aaSplit("L1", now, "a1", "e1", amt, myShare, listOf("r1" to fee))
            }
            val curBal = Money(rng.nextLong(-10_000_000L, 10_000_000L))
            val actBal = Money(rng.nextLong(-10_000_000L, 10_000_000L))
            LedgerEngine.balanceAdjustment("L1", now, "a1", "eq1", curBal, actBal)?.let { drafts += it }

            for (tx in drafts) {
                assertTrue(tx.postings.size >= 2)
                var sum = BigInteger.ZERO
                for (p in tx.postings) {
                    assertTrue(!p.amount.isZero && !p.baseAmount.isZero)
                    assertTrue(p.exchangeRatePpm > 0L)
                    assertEquals(p.amount.isPositive, p.baseAmount.isPositive)
                    sum = sum.add(BigInteger.valueOf(p.baseAmount.minor))
                }
                assertEquals(BigInteger.ZERO, sum)
            }
        }
    }

    @Test
    fun `property - LedgerEngine rejects negative aaSplit myShare, self-postings, overflow, and sign mismatch`() {
        val rng = Random(202607)
        // Regression: aaSplit previously silently dropped negative myShare!
        repeat(200) {
            val total = Money(rng.nextLong(10L, 1_000_000L))
            val negShare = Money(-rng.nextLong(1L, 1_000_000L))
            assertValidationFails {
                LedgerEngine.aaSplit("L1", 1000L, "a1", "e1", total, negShare, listOf("r1" to total))
            }
        }
        // Regression: validate is permutation-invariant even when intermediate Long sum overflows
        val extremePostings = listOf(
            DraftPosting(accountId = "a1", amount = Money(Long.MAX_VALUE)),
            DraftPosting(accountId = "a2", amount = Money(1L)),
            DraftPosting(accountId = "a3", amount = Money(-Long.MAX_VALUE)),
            DraftPosting(accountId = "a4", amount = Money(-1L)),
        )
        repeat(20) {
            val shuffled = extremePostings.shuffled(rng)
            LedgerEngine.validate(DraftTransaction(ledgerId = "L1", kind = TransactionKind.TRANSFER, occurredAt = 1L, postings = shuffled))
        }
        // Regression: opposite signs / invalid exchangeRatePpm / blank IDs / self-postings / overflow
        assertValidationFails {
            LedgerEngine.validate(
                DraftTransaction(
                    ledgerId = "L1", kind = TransactionKind.EXPENSE, occurredAt = 1L,
                    postings = listOf(
                        DraftPosting(accountId = "a1", amount = Money(100), baseAmount = Money(-100)),
                        DraftPosting(accountId = "e1", amount = Money(100), baseAmount = Money(100)),
                    ),
                )
            )
        }
        assertValidationFails {
            LedgerEngine.validate(
                DraftTransaction(
                    ledgerId = "L1", kind = TransactionKind.EXPENSE, occurredAt = 1L,
                    postings = listOf(
                        DraftPosting(accountId = "a1", amount = Money(-100), exchangeRatePpm = 0L),
                        DraftPosting(accountId = "e1", amount = Money(100)),
                    ),
                )
            )
        }
        assertValidationFails { LedgerEngine.expense("L1", 1L, "same", "same", Money(100)) }
        assertValidationFails { LedgerEngine.transfer("L1", 1L, "a1", "a2", Money(Long.MAX_VALUE), Money(1), "e1", feeDeductedFromTransfer = false) }
        assertValidationFails { LedgerEngine.balanceAdjustment("L1", 1L, "a1", "eq1", Money(-1), Money(Long.MAX_VALUE)) }
    }

    // --- 5. AnalyticsEngine & AnalyticsIndex properties ---

    @Test
    fun `property - allocateExactPercentages always sums to 100, is monotone, and never overflows`() {
        val rng = Random(202608)
        // Regression: overflow with huge Long values and negative values breaking sum==100
        assertEquals(listOf(50, 50), AnalyticsEngine.allocateExactPercentages(listOf(Long.MAX_VALUE, Long.MAX_VALUE)))
        val withNeg = AnalyticsEngine.allocateExactPercentages(listOf(10L, -1L, -1L))
        assertEquals(100, withNeg.sum())
        assertTrue(withNeg.all { it >= 0 })

        repeat(2_000) {
            val size = rng.nextInt(1, 25)
            val amounts = List(size) {
                when (rng.nextInt(10)) {
                    0 -> 0L
                    1 -> rng.nextLong(1L, Long.MAX_VALUE / 4)
                    else -> rng.nextLong(1L, 10_000_000L)
                }
            }
            val pcts = AnalyticsEngine.allocateExactPercentages(amounts)
            assertEquals(size, pcts.size)
            assertTrue(pcts.all { it in 0..100 })
            if (amounts.any { it > 0L }) {
                assertEquals("Sum != 100 for $amounts -> $pcts", 100, pcts.sum())
            } else {
                assertEquals(0, pcts.sum())
            }
            for (i in amounts.indices) {
                for (j in amounts.indices) {
                    if (amounts[i] > amounts[j] && amounts[j] >= 0L) {
                        assertTrue("Monotonicity broken: ${amounts[i]}->${pcts[i]} vs ${amounts[j]}->${pcts[j]}", pcts[i] >= pcts[j])
                    }
                }
            }
        }
    }

    @Test
    fun `property - groupLongTail handles arbitrary maxVisible without crash and conserves totals`() {
        val rng = Random(202609)
        repeat(300) {
            val n = rng.nextInt(0, 15)
            val rawAmounts = List(n) { rng.nextLong(1L, 1_000_000L) }.sortedDescending()
            val pcts = AnalyticsEngine.allocateExactPercentages(rawAmounts)
            val total = rawAmounts.sum().coerceAtLeast(1L).toDouble()
            val slices = List(n) { i ->
                CategorySlice("c$i", "C$i", "k", Money(rawAmounts[i]), rawAmounts[i] / total, pcts[i], rng.nextInt(1, 20))
            }
            val maxVis = rng.nextInt(-3, 12)
            val grouped = AnalyticsEngine.groupLongTail(slices, maxVisible = maxVis)
            assertEquals(slices.sumOf { it.amount.minor }, grouped.sumOf { it.amount.minor })
            assertEquals(slices.sumOf { it.txCount }, grouped.sumOf { it.txCount })
            if (grouped.isNotEmpty()) {
                assertEquals(100, grouped.sumOf { it.percentInt })
            }
        }
    }

    @Test
    fun `property - AnalyticsEngine sorted-desc binary search matches full scan and conserves all accounting totals`() {
        val rng = Random(202610)
        val accounts = listOf(
            LedgerAccountMeta("a-cash", "Cash", AccountType.ASSET, AccountSubType.CASH, "wallet", Money.ofYuan(10_000), true),
            LedgerAccountMeta("a-cc", "CC", AccountType.LIABILITY, AccountSubType.CREDIT_CARD, "credit_card", -Money.ofYuan(2_000), true),
            LedgerAccountMeta("e-1", "Food", AccountType.EXPENSE, AccountSubType.EXPENSE_CATEGORY, "fork_knife", Money.ZERO, false),
            LedgerAccountMeta("e-2", "Travel", AccountType.EXPENSE, AccountSubType.EXPENSE_CATEGORY, "train", Money.ZERO, false),
            LedgerAccountMeta("i-1", "Salary", AccountType.INCOME, AccountSubType.INCOME_CATEGORY, "briefcase", Money.ZERO, false),
        )
        val accMap = accounts.associateBy { it.id }
        val base = LocalDate.of(2025, 1, 1)

        repeat(60) {
            val txs = List(rng.nextInt(0, 200)) { idx ->
                val d = base.plusDays(rng.nextLong(0, 600))
                val excl = rng.nextInt(10) == 0
                val amt = Money.ofCents(rng.nextLong(1L, 50_000L))
                when (rng.nextInt(4)) {
                    0 -> LedgerTxRecord("t$idx", d, TransactionKind.EXPENSE, PaymentChannel.WECHAT, Money.ZERO, excl,
                        listOf(LedgerPostingRecord("a-cash", AccountType.ASSET, -amt), LedgerPostingRecord("e-${1 + idx % 2}", AccountType.EXPENSE, amt)))
                    1 -> LedgerTxRecord("t$idx", d, TransactionKind.INCOME, PaymentChannel.BANK_CARD, Money.ZERO, excl,
                        listOf(LedgerPostingRecord("i-1", AccountType.INCOME, -amt), LedgerPostingRecord("a-cash", AccountType.ASSET, amt)))
                    2 -> LedgerTxRecord("t$idx", d, TransactionKind.REFUND, PaymentChannel.ALIPAY, Money.ZERO, excl,
                        listOf(LedgerPostingRecord("a-cc", AccountType.LIABILITY, amt), LedgerPostingRecord("e-1", AccountType.EXPENSE, -amt)))
                    else -> LedgerTxRecord("t$idx", d, TransactionKind.TRANSFER, PaymentChannel.NONE, Money.ZERO, excl,
                        listOf(LedgerPostingRecord("a-cash", AccountType.ASSET, -amt), LedgerPostingRecord("a-cc", AccountType.LIABILITY, amt)))
                }
            }
            val sortedDesc = txs.sortedByDescending { it.epochDay }
            val anchor = base.plusDays(rng.nextLong(0, 600))
            val today = LocalDate.of(2026, 6, 15)

            val idx = DailyLedgerIndex.build(accMap.values.toList(), sortedDesc, isSortedDesc = true)
            for (kind in AnalyticsPeriodKind.entries) {
                val range = AnalyticsEngine.resolveRange(kind, anchor, allDates = txs.map { it.localDate })
                val rangeFast = AnalyticsEngine.resolveRangeFromSortedDesc(kind, anchor, null, sortedDesc)
                val rangeIdx = idx.resolveRange(kind, anchor, null)
                assertEquals(range, rangeFast)
                assertEquals(range, rangeIdx)
                val direct = AnalyticsEngine.computeReport(kind, range, txs, accMap, today, isSortedDesc = false)
                val binarySearched = AnalyticsEngine.computeReport(kind, range, sortedDesc, accMap, today, isSortedDesc = true)
                val indexed = idx.computeReport(kind, range, accMap, today)
                assertEquals(direct, binarySearched)
                assertEquals(direct, indexed)
                assertEquals(direct.income - direct.expense, direct.net)
                assertEquals(direct.expense.minor, direct.dailyTotals.values.sumOf { it.first.minor })
                assertEquals(direct.income.minor, direct.dailyTotals.values.sumOf { it.second.minor })
                if (kind == AnalyticsPeriodKind.WEEK || kind == AnalyticsPeriodKind.MONTH || kind == AnalyticsPeriodKind.YEAR) {
                    assertEquals(direct.expense.minor, direct.trendBuckets.sumOf { it.expense.minor })
                    assertEquals(direct.income.minor, direct.trendBuckets.sumOf { it.income.minor })
                }
            }
            // Regression: inverted DateRange must never crash with NoSuchElementException
            val inverted = DateRange(LocalDate.of(2026, 6, 20), LocalDate.of(2026, 5, 1))
            val invReport = AnalyticsEngine.computeReport(AnalyticsPeriodKind.ALL, inverted, txs, accMap, today)
            assertNotNull(invReport)
        }
    }

    @Test
    fun `property - reverse net worth series exactly matches forward-simulated historical ground truth`() {
        val rng = Random(202611)
        val today = LocalDate.of(2026, 12, 23)
        repeat(100) {
            val initA = rng.nextLong(0L, 50_000_000L)
            val initL = -rng.nextLong(0L, 20_000_000L)
            val txs = List(rng.nextInt(0, 150)) { idx ->
                // Include past, today, AND post-dated future transactions
                val d = today.minusDays(rng.nextLong(-15, 540))
                val amt = Money(rng.nextLong(1L, 1_000_000L))
                when (rng.nextInt(3)) {
                    0 -> LedgerTxRecord("t$idx", d, TransactionKind.EXPENSE, PaymentChannel.WECHAT, Money.ZERO, false,
                        listOf(LedgerPostingRecord("a1", AccountType.ASSET, -amt), LedgerPostingRecord("e1", AccountType.EXPENSE, amt)))
                    1 -> LedgerTxRecord("t$idx", d, TransactionKind.EXPENSE, PaymentChannel.ALIPAY, Money.ZERO, false,
                        listOf(LedgerPostingRecord("l1", AccountType.LIABILITY, -amt), LedgerPostingRecord("e1", AccountType.EXPENSE, amt)))
                    else -> LedgerTxRecord("t$idx", d, TransactionKind.INCOME, PaymentChannel.BANK_CARD, Money.ZERO, false,
                        listOf(LedgerPostingRecord("i1", AccountType.INCOME, -amt), LedgerPostingRecord("a1", AccountType.ASSET, amt)))
                }
            }
            var liveA = initA
            var liveL = initL
            for (tx in txs) {
                for (p in tx.postings) {
                    if (p.accountId == "a1") liveA += p.amount.minor
                    if (p.accountId == "l1") liveL += p.amount.minor
                }
            }
            val accounts = listOf(
                LedgerAccountMeta("a1", "Cash", AccountType.ASSET, AccountSubType.CASH, "wallet", Money(liveA), true),
                LedgerAccountMeta("l1", "Card", AccountType.LIABILITY, AccountSubType.CREDIT_CARD, "credit_card", Money(liveL), true),
            )
            val monthsBack = rng.nextInt(2, 18)
            val sortedDesc = txs.sortedByDescending { it.epochDay }
            val idx = DailyLedgerIndex.build(accounts, sortedDesc, isSortedDesc = true)
            val direct = AnalyticsEngine.computeNetWorthSeries(accounts, txs, monthsBack, today, isSortedDesc = false)
            val fastDesc = AnalyticsEngine.computeNetWorthSeries(accounts, sortedDesc, monthsBack, today, isSortedDesc = true)
            val indexed = idx.computeNetWorthSeries(monthsBack, today)
            assertEquals(direct, fastDesc)
            assertEquals(direct, indexed)

            // Verify every checkpoint against forward simulation from init balances
            for (pt in direct) {
                var expA = initA
                var expL = initL
                for (tx in txs) {
                    if (!tx.localDate.isAfter(pt.date)) {
                        for (p in tx.postings) {
                            if (p.accountId == "a1") expA += p.amount.minor
                            if (p.accountId == "l1") expL += p.amount.minor
                        }
                    }
                }
                assertEquals(Money(expA), pt.totalAssets)
                assertEquals(Money(-expL), pt.totalLiabilities)
                assertEquals(Money(expA + expL), pt.netWorth)
            }
        }
    }

    @Test
    fun `property - computeHeatmapLevels preserves domain keys, bounds 0 to 4, and monotonicity`() {
        val rng = Random(202612)
        val base = LocalDate.of(2026, 1, 1)
        repeat(300) {
            val size = rng.nextInt(0, 40)
            val daily = LinkedHashMap<LocalDate, Pair<Money, Money>>()
            for (d in 0 until size) {
                val exp = when (rng.nextInt(5)) {
                    0 -> 0L
                    1 -> -rng.nextLong(1L, 10_000L)
                    else -> rng.nextLong(1L, 100_000_000L)
                }
                daily[base.plusDays(d.toLong())] = Money(exp) to Money.ZERO
            }
            val levels = AnalyticsEngine.computeHeatmapLevels(daily)
            assertEquals("Domain keys must be preserved even for all-zero maps", daily.keys, levels.keys)
            for ((d, lv) in levels) {
                assertTrue(lv in 0..4)
                val exp = daily[d]!!.first.minor
                assertEquals(exp <= 0L, lv == 0)
            }
            val entries = daily.entries.toList()
            for (i in entries.indices) {
                for (j in entries.indices) {
                    if (entries[i].value.first.minor <= entries[j].value.first.minor) {
                        assertTrue(levels[entries[i].key]!! <= levels[entries[j].key]!!)
                    }
                }
            }
        }
    }

    // --- 6. SmartInputParser fuzz safety & fixed bug regressions ---

    @Test
    fun `property - SmartInputParser fixes Chinese zero, decimal point, global modifier false positive, and borrow trigger`() {
        val today = LocalDate.of(2026, 12, 23)
        val accs = listOf(
            ParserAccountHint("a-wx", "微信零钱", "微信", null, false),
            ParserAccountHint("a-cmb", "招商银行储蓄卡", "招商银行", "6228", false),
        )
        val cats = listOf(
            ParserCategoryHint("c-food", "餐饮", false),
            ParserCategoryHint("c-daily", "日用", false),
            ParserCategoryHint("c-travel", "旅行", false),
            ParserCategoryHint("c-other", "其他", false),
        )

        // Bug fix: '零' in Chinese numerals previously parsed "一百零五元" as 5元!
        assertEquals(Money.ofYuan(105), SmartInputParser.parse("吃饭 一百零五元", accs, cats, "a-wx", today).first().amount)
        assertEquals(Money.ofYuan(2005), SmartInputParser.parse("买东西 两千零五块", accs, cats, "a-wx", today).first().amount)
        // Bug fix: '点' in Chinese numerals previously returned null!
        assertEquals(Money.parse("3.50"), SmartInputParser.parse("奶茶 三点五元", accs, cats, "a-wx", today).first().amount)
        assertEquals(Money.parse("12.85"), SmartInputParser.parse("早餐 十二点八五块", accs, cats, "a-wx", today).first().amount)
        // Bug fix: "全家便利店" & "去成都旅游" previously eaten by optional-verb global modifier!
        val qj = SmartInputParser.parse("早餐 15 全家便利店", accs, cats, "a-wx", today).first()
        assertTrue("Note must preserve 全家便利店, got: ${qj.note}", qj.note.contains("全家"))
        val cd = SmartInputParser.parse("500 去成都旅游", accs, cats, "a-wx", today).first()
        assertEquals("c-travel", cd.categoryId)
        assertTrue("Note must preserve 成都旅游, got: ${cd.note}", cd.note.contains("成都旅游"))
        // Bug fix: "13.5块5" must not double-add 0.5 -> 14.0
        assertEquals(Money.parse("13.50"), SmartInputParser.parse("打车 13.5块5", accs, cats, "a-wx", today).first().amount)
        // Bug fix: multi-entry Chinese numerals split properly
        val multiCn = SmartInputParser.parse("早餐八块 午饭二十五块", accs, cats, "a-wx", today)
        assertEquals(2, multiCn.size)
        assertEquals(Money.ofYuan(8), multiCn[0].amount)
        assertEquals(Money.ofYuan(25), multiCn[1].amount)
        // Bug fix: "借了" triggers BORROW while "借给" stays LEND
        assertEquals(ParsedEntryKind.BORROW, SmartInputParser.parse("借了小明 500", accs, cats, "a-wx", today).first().kind)
        assertEquals(ParsedEntryKind.LEND, SmartInputParser.parse("借给小明 500", accs, cats, "a-wx", today).first().kind)
        // Overflow safety on pathological Chinese numerals
        assertNotNull(SmartInputParser.parse("吃饭 一万万万万万块", accs, cats, "a-wx", today))
    }

    @Test
    fun `property - SmartInputParser never throws on 2000 random fuzz inputs and obeys output invariants`() {
        val rng = Random(202613)
        val today = LocalDate.of(2026, 12, 23)
        val accs = listOf(ParserAccountHint("a1", "微信零钱", "微信", "6228", false))
        val cats = listOf(ParserCategoryHint("c1", "餐饮", false), ParserCategoryHint("c2", "工资", true))
        val tokens = listOf(
            "打车", "13.5", "块", "元", "万", "千", "一", "零", "百", "点", "微信", "招行", "尾号6228",
            "昨天", "12月31日", "99月99日", "上周一", "全", "都用", "借了", "借给", "还信用卡", "¥", " ", "，", "\n", "AA", "0", "999999999"
        )
        repeat(2_000) {
            val s = buildString {
                repeat(rng.nextInt(0, 12)) { append(tokens[rng.nextInt(tokens.size)]) }
            }
            val entries = SmartInputParser.parse(s, accs, cats, "a1", today)
            for (e in entries) {
                assertTrue(e.amount == null || e.amount.isPositive)
                for (conf in e.confidence.values) {
                    assertTrue(conf in 0f..1f)
                }
            }
        }
    }

    private fun assertValidationFails(block: () -> Unit) {
        try {
            block()
            fail("Expected LedgerValidationException")
        } catch (_: LedgerValidationException) {
            // Expected
        }
    }
}
