package app.folio.core.ledger

import kotlinx.serialization.Serializable

@Serializable
enum class AccountType {
    ASSET,
    LIABILITY,
    INCOME,
    EXPENSE,
    EQUITY,
}

@Serializable
enum class AccountSubType(val displayName: String, val defaultType: AccountType) {
    CASH("现金", AccountType.ASSET),
    DEBIT_CARD("银行储蓄卡", AccountType.ASSET),
    WECHAT_WALLET("微信零钱", AccountType.ASSET),
    WECHAT_LINGQIANTONG("微信零钱通", AccountType.ASSET),
    ALIPAY_BALANCE("支付宝余额", AccountType.ASSET),
    ALIPAY_YUEBAO("余额宝", AccountType.ASSET),
    PREPAID("储值与专用", AccountType.ASSET),
    INVESTMENT("理财与投资", AccountType.ASSET),
    RECEIVABLE("应收与待报销", AccountType.ASSET),

    CREDIT_CARD("信用卡", AccountType.LIABILITY),
    ALIPAY_HUABEI("花呗", AccountType.LIABILITY),
    JD_BAITIAO("白条", AccountType.LIABILITY),
    LOAN("分期与贷款", AccountType.LIABILITY),
    PAYABLE("应付款项", AccountType.LIABILITY),

    INCOME_CATEGORY("收入分类", AccountType.INCOME),
    EXPENSE_CATEGORY("支出分类", AccountType.EXPENSE),

    EQUITY_OPENING("期初余额", AccountType.EQUITY),
    EQUITY_ADJUST("余额校准", AccountType.EQUITY),
}

@Serializable
enum class TransactionKind(val label: String) {
    EXPENSE("支出"),
    INCOME("收入"),
    TRANSFER("转账"),
    REPAYMENT("还款"),
    REFUND("退款"),
    REIMBURSE_ADVANCE("待报销垫付"),
    REIMBURSE_SETTLE("报销入账"),
    DEBT_LEND("借出"),
    DEBT_BORROW("借入"),
    DEBT_SETTLE("债务核销"),
    AA_SPLIT("AA 分摊"),
    ADJUST("余额校准"),
}

@Serializable
enum class PaymentChannel(val label: String) {
    NONE("账户直付"),
    WECHAT("微信支付"),
    ALIPAY("支付宝"),
    UNIONPAY("云闪付"),
    BANK_CARD("银行卡"),
    CASH("现金"),
    OTHER("其他渠道"),
}

@Serializable
enum class ReimburseStatus(val label: String) {
    NONE("无"),
    PENDING("待报销"),
    PARTIAL("部分报销"),
    SETTLED("已报销"),
}

@Serializable
enum class TransactionSource {
    MANUAL,
    IMPORT,
    URL_SCHEME,
    RECURRING,
}

data class DraftPosting(
    val id: String = UuidV7.next(),
    val accountId: String,
    val amount: Money,
    val currency: String = "CNY",
    val baseAmount: Money = amount,
    val exchangeRatePpm: Long = 1_000_000L,
    val memo: String? = null,
)

data class DraftTransaction(
    val id: String = UuidV7.next(),
    val ledgerId: String,
    val kind: TransactionKind,
    val occurredAt: Long,
    val postedAt: Long = occurredAt,
    val payee: String? = null,
    val note: String? = null,
    val paymentChannel: PaymentChannel = PaymentChannel.NONE,
    val discount: Money = Money.ZERO,
    val source: TransactionSource = TransactionSource.MANUAL,
    val externalId: String? = null,
    val linkedTxId: String? = null,
    val reimburseStatus: ReimburseStatus = ReimburseStatus.NONE,
    val excludeFromBudget: Boolean = false,
    val excludeFromStats: Boolean = false,
    val postings: List<DraftPosting>,
)

class LedgerValidationException(message: String) : IllegalArgumentException(message)
