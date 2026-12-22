package app.folio.data.db

import app.folio.core.ledger.AccountSubType
import app.folio.core.ledger.AccountType
import app.folio.core.ledger.HlcClock
import app.folio.core.ledger.Money

object SeedData {
    const val DEFAULT_LEDGER_ID = "ledger-default"

    const val ACC_DEBIT_CARD = "acc-debit-main"
    const val ACC_WECHAT = "acc-wechat-wallet"
    const val ACC_ALIPAY = "acc-alipay-balance"
    const val ACC_CASH = "acc-cash"

    const val ACC_CREDIT_CARD = "acc-credit-main"
    const val ACC_HUABEI = "acc-huabei"

    const val ACC_YUEBAO = "acc-yuebao"
    const val ACC_LINGQIANTONG = "acc-lingqiantong"

    const val ACC_REIMBURSE = "acc-receivable-reimburse"
    const val ACC_LEND = "acc-receivable-lend"
    const val ACC_BORROW = "acc-payable-borrow"

    const val CAT_EXP_FOOD = "cat-exp-food"
    const val CAT_EXP_DAILY = "cat-exp-daily"
    const val CAT_EXP_TRANSPORT = "cat-exp-transport"
    const val CAT_EXP_SHOPPING = "cat-exp-shopping"
    const val CAT_EXP_HOUSING = "cat-exp-housing"
    const val CAT_EXP_ENTERTAINMENT = "cat-exp-entertainment"
    const val CAT_EXP_TELECOM = "cat-exp-telecom"
    const val CAT_EXP_MEDICAL = "cat-exp-medical"
    const val CAT_EXP_SOCIAL = "cat-exp-social"
    const val CAT_EXP_EDUCATION = "cat-exp-education"
    const val CAT_EXP_SUBSCRIPTION = "cat-exp-subscription"
    const val CAT_EXP_TRAVEL = "cat-exp-travel"
    const val CAT_EXP_FEE = "cat-exp-fee"
    const val CAT_EXP_OTHER = "cat-exp-other"

    const val CAT_INC_SALARY = "cat-inc-salary"
    const val CAT_INC_BONUS = "cat-inc-bonus"
    const val CAT_INC_INVEST = "cat-inc-invest"
    const val CAT_INC_SIDE = "cat-inc-side"
    const val CAT_INC_GIFT = "cat-inc-gift"
    const val CAT_INC_OTHER = "cat-inc-other"

    const val EQ_OPENING = "eq-opening"
    const val EQ_ADJUST = "eq-adjust"

    fun defaultLedger(): LedgerEntity = LedgerEntity(
        id = DEFAULT_LEDGER_ID,
        name = "日常账本",
        baseCurrency = "CNY",
        sortOrder = 0,
        updatedHlc = HlcClock.now(),
    )

    fun defaultAccounts(): List<AccountEntity> {
        val hlc = HlcClock.now()
        fun acc(
            id: String,
            name: String,
            subType: AccountSubType,
            iconKey: String,
            sort: Int,
            bankCode: String? = null,
            bankName: String? = null,
            brandColorHex: String? = null,
            cardLast4: String? = null,
            creditLimitYuan: Long? = null,
            billingDay: Int? = null,
            repaymentDay: Int? = null,
            typeOverride: AccountType = subType.defaultType,
        ) = AccountEntity(
            id = id,
            ledgerId = DEFAULT_LEDGER_ID,
            name = name,
            accountType = typeOverride.name,
            subType = subType.name,
            cardLast4 = cardLast4,
            creditLimitMinor = creditLimitYuan?.let { Money.ofYuan(it).minor },
            billingDay = billingDay,
            repaymentDay = repaymentDay,
            iconKey = iconKey,
            sortOrder = sort,
            updatedHlc = hlc,
            bankCode = bankCode,
            bankName = bankName,
            brandColorHex = brandColorHex,
        )

        return listOf(
            // Liquid assets
            acc(
                ACC_DEBIT_CARD,
                "招商银行储蓄卡",
                AccountSubType.DEBIT_CARD,
                "bank",
                10,
                bankCode = "CMB",
                bankName = "招商银行",
                brandColorHex = "#C8161D",
            ),
            acc(
                ACC_WECHAT,
                "微信零钱",
                AccountSubType.WECHAT_WALLET,
                "chat_circle",
                20,
                bankCode = "WECHAT",
                bankName = "微信支付",
                brandColorHex = "#07C160",
            ),
            acc(
                ACC_ALIPAY,
                "支付宝余额",
                AccountSubType.ALIPAY_BALANCE,
                "wallet",
                30,
                bankCode = "ALIPAY",
                bankName = "支付宝",
                brandColorHex = "#1677FF",
            ),
            acc(
                ACC_CASH,
                "现金",
                AccountSubType.CASH,
                "money",
                40,
                bankCode = "CASH",
                bankName = "现金钱包",
                brandColorHex = "#2B9E78",
            ),

            // Credit & liabilities
            acc(
                ACC_CREDIT_CARD,
                "招商银行信用卡",
                AccountSubType.CREDIT_CARD,
                "credit_card",
                110,
                bankCode = "CMB",
                bankName = "招商银行",
                brandColorHex = "#C8161D",
                creditLimitYuan = 30_000,
                billingDay = 10,
                repaymentDay = 28,
            ),
            acc(
                ACC_HUABEI,
                "花呗",
                AccountSubType.ALIPAY_HUABEI,
                "sparkle",
                120,
                bankCode = "HUABEI",
                bankName = "蚂蚁花呗",
                brandColorHex = "#1890FF",
                creditLimitYuan = 10_000,
                billingDay = 1,
                repaymentDay = 9,
            ),

            // Savings / MMF
            acc(
                ACC_YUEBAO,
                "余额宝",
                AccountSubType.ALIPAY_YUEBAO,
                "piggy_bank",
                210,
                bankCode = "YUEBAO",
                bankName = "支付宝余额宝",
                brandColorHex = "#E06A2B",
            ),
            acc(
                ACC_LINGQIANTONG,
                "零钱通",
                AccountSubType.WECHAT_LINGQIANTONG,
                "trend_up",
                220,
                bankCode = "LINGQIANTONG",
                bankName = "微信零钱通",
                brandColorHex = "#0AA85B",
            ),

            // Receivables & payables
            acc(ACC_REIMBURSE, "待报销", AccountSubType.RECEIVABLE, "receipt", 310),
            acc(ACC_LEND, "借出应收", AccountSubType.RECEIVABLE, "hand_coins", 320),
            acc(ACC_BORROW, "借入应付", AccountSubType.PAYABLE, "arrows_left_right", 330),

            // Expense categories
            acc(CAT_EXP_FOOD, "餐饮", AccountSubType.EXPENSE_CATEGORY, "fork_knife", 1010),
            acc(CAT_EXP_TRANSPORT, "交通", AccountSubType.EXPENSE_CATEGORY, "train", 1020),
            acc(CAT_EXP_SHOPPING, "购物", AccountSubType.EXPENSE_CATEGORY, "shopping_bag", 1030),
            acc(CAT_EXP_DAILY, "日用", AccountSubType.EXPENSE_CATEGORY, "basket", 1040),
            acc(CAT_EXP_HOUSING, "居住", AccountSubType.EXPENSE_CATEGORY, "house", 1050),
            acc(CAT_EXP_ENTERTAINMENT, "娱乐", AccountSubType.EXPENSE_CATEGORY, "film_strip", 1060),
            acc(CAT_EXP_TELECOM, "通讯", AccountSubType.EXPENSE_CATEGORY, "device_mobile", 1070),
            acc(CAT_EXP_MEDICAL, "医疗", AccountSubType.EXPENSE_CATEGORY, "first_aid", 1080),
            acc(CAT_EXP_SOCIAL, "人情", AccountSubType.EXPENSE_CATEGORY, "gift", 1090),
            acc(CAT_EXP_EDUCATION, "学习", AccountSubType.EXPENSE_CATEGORY, "book_open", 1100),
            acc(CAT_EXP_SUBSCRIPTION, "订阅", AccountSubType.EXPENSE_CATEGORY, "repeat", 1110),
            acc(CAT_EXP_TRAVEL, "旅行", AccountSubType.EXPENSE_CATEGORY, "airplane", 1120),
            acc(CAT_EXP_FEE, "手续费", AccountSubType.EXPENSE_CATEGORY, "percent", 1130),
            acc(CAT_EXP_OTHER, "其他", AccountSubType.EXPENSE_CATEGORY, "dots_three", 1140),

            // Income categories
            acc(CAT_INC_SALARY, "工资", AccountSubType.INCOME_CATEGORY, "briefcase", 2010),
            acc(CAT_INC_BONUS, "奖金", AccountSubType.INCOME_CATEGORY, "trophy", 2020),
            acc(CAT_INC_INVEST, "理财收益", AccountSubType.INCOME_CATEGORY, "chart_line_up", 2030),
            acc(CAT_INC_SIDE, "副业", AccountSubType.INCOME_CATEGORY, "laptop", 2040),
            acc(CAT_INC_GIFT, "红包礼金", AccountSubType.INCOME_CATEGORY, "envelope", 2050),
            acc(CAT_INC_OTHER, "其他收入", AccountSubType.INCOME_CATEGORY, "plus_circle", 2060),

            // Equity
            acc(EQ_OPENING, "期初余额", AccountSubType.EQUITY_OPENING, "scales", 9010),
            acc(EQ_ADJUST, "余额校准", AccountSubType.EQUITY_ADJUST, "sliders", 9020),
        )
    }
}
