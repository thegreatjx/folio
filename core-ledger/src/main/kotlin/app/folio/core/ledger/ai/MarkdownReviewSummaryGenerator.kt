package app.folio.core.ledger.ai

import app.folio.core.ledger.AnalyticsPeriodKind
import app.folio.core.ledger.AnalyticsReport
import app.folio.core.ledger.BudgetMonthSnapshot
import app.folio.core.ledger.Money
import app.folio.core.ledger.MonthlyRecurringSummary
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToInt

data class SummaryExpenseItem(
    val date: LocalDate,
    val categoryName: String,
    val note: String,
    val amount: Money,
)

data class SummaryRecurringItem(
    val name: String,
    val amount: Money,
    val dueDay: Int,
    val posted: Boolean,
)

data class ReviewSummaryInput(
    val periodTitle: String,
    val periodKind: AnalyticsPeriodKind,
    val report: AnalyticsReport,
    val topExpenses: List<SummaryExpenseItem>,
    val budgetSnapshot: BudgetMonthSnapshot? = null,
    val recurringSummary: MonthlyRecurringSummary? = null,
    val recurringItems: List<SummaryRecurringItem> = emptyList(),
)

object MarkdownReviewSummaryGenerator {
    private val apiKeyRegex = Regex("""\bsk-[A-Za-z0-9_\-]{6,}\b""")
    private val longCardNumberRegex = Regex("""(?<!\d)(?:\d[ -]?){12,19}(?!\d)""")
    private val tailNumberRegex = Regex("""(尾号|卡号|后四位|账户尾号)\s*[:：#]?\s*\d{3,6}""")
    private val parenLast4Regex = Regex("""[（(]\s*\d{4}\s*[)）]""")
    private val secretKvRegex = Regex("""(?i)(api[_-]?key|secret|token|password|passwd|access[_-]?key)\s*[:=：]\s*\S+""")

    fun generate(input: ReviewSummaryInput): String {
        val r = input.report
        val sb = StringBuilder(1024)
        sb.appendLine("# 拾厘记账复盘摘要 · ${input.periodTitle}")
        sb.appendLine()
        sb.appendLine("> 范围：${r.range.start} 至 ${r.range.endInclusive}（共 ${r.range.dayCount} 天，已自动脱敏账户卡号与密钥信息）")
        sb.appendLine()

        sb.appendLine("## 一、收支总览")
        sb.appendLine("- **总支出**：${r.expense.format()}${formatDeltaSuffix(r.expenseDelta?.deltaRatio)}")
        sb.appendLine("- **总收入**：${r.income.format()}${formatDeltaSuffix(r.incomeDelta?.deltaRatio)}")
        sb.appendLine("- **净结余**：${r.net.format()}")
        sb.appendLine("- **结余率**：${r.savingsRate?.let { "${(it * 100.0).roundToInt()}%" } ?: "暂无"}")
        sb.appendLine("- **记账笔数**：${r.txCount} 笔")
        sb.appendLine()

        sb.appendLine("## 二、消费节奏")
        sb.appendLine("- **日均支出**：${r.dailyAverageExpense.format()}")
        val bud = input.budgetSnapshot?.totalBudget
        if (input.periodKind == AnalyticsPeriodKind.MONTH && bud != null) {
            val pct = (bud.ratio * 100f).roundToInt()
            val timePct = (bud.timeProgress * 100f).roundToInt()
            sb.appendLine("- **月度预算**：${bud.effectiveLimit.format()}（已用 $pct%，时间进度 $timePct%，状态：${bud.status.label}）")
            input.budgetSnapshot.disposableBalance?.let {
                sb.appendLine("- **扣固定支出后可支配**：${it.format()}")
            }
        }
        sb.appendLine()

        sb.appendLine("## 三、各分类汇总与占比")
        if (r.expenseSlicesFull.isEmpty()) {
            sb.appendLine("暂无支出分类数据。")
        } else {
            sb.appendLine("| 支出分类 | 金额 | 占比 | 笔数 |")
            sb.appendLine("| --- | ---: | ---: | ---: |")
            for (slice in r.expenseSlicesFull) {
                val pct = String.format(java.util.Locale.US, "%.1f%%", slice.exactRatio * 100.0)
                sb.appendLine("| ${sanitizeSensitiveText(slice.categoryName)} | ${slice.amount.format()} | $pct | ${slice.txCount} |")
            }
        }
        if (r.incomeSlicesFull.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("| 收入分类 | 金额 | 占比 | 笔数 |")
            sb.appendLine("| --- | ---: | ---: | ---: |")
            for (slice in r.incomeSlicesFull) {
                val pct = String.format(java.util.Locale.US, "%.1f%%", slice.exactRatio * 100.0)
                sb.appendLine("| ${sanitizeSensitiveText(slice.categoryName)} | ${slice.amount.format()} | $pct | ${slice.txCount} |")
            }
        }
        sb.appendLine()

        val recSum = input.recurringSummary
        if (recSum != null && input.recurringItems.isNotEmpty()) {
            sb.appendLine("## 四、固定支出")
            sb.appendLine("- **已扣合计**：${recSum.paidTotal.format()} · **待扣合计**：${recSum.pendingTotal.format()}")
            for (item in input.recurringItems) {
                val status = if (item.posted) "已扣" else "待扣"
                sb.appendLine("- [${status}] ${sanitizeSensitiveText(item.name)}：${item.amount.format()}（每月 ${item.dueDay} 日）")
            }
            sb.appendLine()
        }

        sb.appendLine("## ${if (recSum != null && input.recurringItems.isNotEmpty()) "五" else "四"}、Top 支出项")
        if (input.topExpenses.isEmpty()) {
            sb.appendLine("暂无大额支出记录。")
        } else {
            input.topExpenses.take(10).forEachIndexed { idx, item ->
                val cleanNote = sanitizeSensitiveText(item.note).ifBlank { sanitizeSensitiveText(item.categoryName) }
                sb.appendLine("${idx + 1}. ${item.date} · ${sanitizeSensitiveText(item.categoryName)} · $cleanNote · **${item.amount.format()}**")
            }
        }
        return sanitizeSensitiveText(sb.toString().trimEnd())
    }

    fun formatMonthTitle(ym: YearMonth): String = "${ym.year}年${ym.monthValue}月"
    fun formatYearTitle(year: Int): String = "${year}年"

    fun sanitizeSensitiveText(raw: String): String {
        if (raw.isEmpty()) return raw
        return raw
            .replace(apiKeyRegex, "[密钥已隐去]")
            .replace(secretKvRegex) { "${it.groupValues[1]}=[已隐去]" }
            .replace(longCardNumberRegex, "[卡号已隐去]")
            .replace(tailNumberRegex, "")
            .replace(parenLast4Regex, "")
            .replace(Regex(" {2,}"), " ")
            .trim()
    }

    private fun formatDeltaSuffix(ratio: Double?): String {
        val pct = ratio?.let { (it * 100.0).roundToInt() } ?: return ""
        return "（较上期 ${if (pct > 0) "+" else ""}$pct%）"
    }
}
