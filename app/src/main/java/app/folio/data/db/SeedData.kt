package app.folio.data.db

import app.folio.core.ledger.AccountSubType
import app.folio.core.ledger.AccountType
import app.folio.core.ledger.HlcClock
import app.folio.core.ledger.Money
import app.folio.core.ledger.ParserCategoryRule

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

    // 餐饮二级
    const val CAT_EXP_FOOD_MEAL = "cat-exp-food-meal"
    const val CAT_EXP_FOOD_DELIVERY = "cat-exp-food-delivery"
    const val CAT_EXP_FOOD_DRINK = "cat-exp-food-drink"
    const val CAT_EXP_FOOD_SNACK = "cat-exp-food-snack"
    const val CAT_EXP_FOOD_GROCERY = "cat-exp-food-grocery"
    const val CAT_EXP_FOOD_PARTY = "cat-exp-food-party"
    // 交通二级
    const val CAT_EXP_TRANS_TRANSIT = "cat-exp-trans-transit"
    const val CAT_EXP_TRANS_TAXI = "cat-exp-trans-taxi"
    const val CAT_EXP_TRANS_CAR = "cat-exp-trans-car"
    const val CAT_EXP_TRANS_BIKE = "cat-exp-trans-bike"
    const val CAT_EXP_TRANS_RAIL = "cat-exp-trans-rail"
    // 购物二级
    const val CAT_EXP_SHOP_CLOTHES = "cat-exp-shop-clothes"
    const val CAT_EXP_SHOP_DIGITAL = "cat-exp-shop-digital"
    const val CAT_EXP_SHOP_BEAUTY = "cat-exp-shop-beauty"
    const val CAT_EXP_SHOP_HOME = "cat-exp-shop-home"
    // 日用二级
    const val CAT_EXP_DAILY_CLEAN = "cat-exp-daily-clean"
    const val CAT_EXP_DAILY_MARKET = "cat-exp-daily-market"
    const val CAT_EXP_DAILY_PET = "cat-exp-daily-pet"
    const val CAT_EXP_DAILY_HAIR = "cat-exp-daily-hair"
    // 居住二级
    const val CAT_EXP_HOUSING_RENT = "cat-exp-housing-rent"
    const val CAT_EXP_HOUSING_UTILITY = "cat-exp-housing-utility"
    const val CAT_EXP_HOUSING_PROPERTY = "cat-exp-housing-property"
    // 娱乐二级
    const val CAT_EXP_ENT_GAME = "cat-exp-ent-game"
    const val CAT_EXP_ENT_MOVIE = "cat-exp-ent-movie"
    const val CAT_EXP_ENT_SPORT = "cat-exp-ent-sport"
    const val CAT_EXP_ENT_LEISURE = "cat-exp-ent-leisure"
    // 通讯二级
    const val CAT_EXP_TELECOM_PHONE = "cat-exp-telecom-phone"
    const val CAT_EXP_TELECOM_NET = "cat-exp-telecom-net"
    // 医疗二级
    const val CAT_EXP_MED_CLINIC = "cat-exp-med-clinic"
    const val CAT_EXP_MED_DRUG = "cat-exp-med-drug"
    const val CAT_EXP_MED_CHECK = "cat-exp-med-check"
    // 人情二级
    const val CAT_EXP_SOCIAL_REDPACKET = "cat-exp-social-redpacket"
    const val CAT_EXP_SOCIAL_GIFT = "cat-exp-social-gift"
    // 学习二级
    const val CAT_EXP_EDU_BOOK = "cat-exp-edu-book"
    const val CAT_EXP_EDU_COURSE = "cat-exp-edu-course"
    // 订阅二级
    const val CAT_EXP_SUB_MEDIA = "cat-exp-sub-media"
    const val CAT_EXP_SUB_CLOUD = "cat-exp-sub-cloud"
    // 旅行二级
    const val CAT_EXP_TRAVEL_FLIGHT = "cat-exp-travel-flight"
    const val CAT_EXP_TRAVEL_HOTEL = "cat-exp-travel-hotel"
    const val CAT_EXP_TRAVEL_SIGHT = "cat-exp-travel-sight"
    // 收入二级
    const val CAT_INC_SALARY_BASE = "cat-inc-salary-base"
    const val CAT_INC_SALARY_ALLOWANCE = "cat-inc-salary-allowance"
    const val CAT_INC_BONUS_PERF = "cat-inc-bonus-perf"
    const val CAT_INC_BONUS_YEAR = "cat-inc-bonus-year"
    const val CAT_INC_INVEST_DIV = "cat-inc-invest-div"
    const val CAT_INC_INVEST_FUND = "cat-inc-invest-fund"
    const val CAT_INC_SIDE_PARTTIME = "cat-inc-side-parttime"
    const val CAT_INC_SIDE_IDLE = "cat-inc-side-idle"
    const val CAT_INC_GIFT_REDPACKET = "cat-inc-gift-redpacket"
    const val CAT_INC_GIFT_TAX = "cat-inc-gift-tax"

    const val EQ_OPENING = "eq-opening"
    const val EQ_ADJUST = "eq-adjust"

    fun defaultLedger() = LedgerEntity(DEFAULT_LEDGER_ID, "日常账本", "CNY", 0, false, HlcClock.now())

    fun defaultAccounts(ledgerId: String = DEFAULT_LEDGER_ID): List<AccountEntity> {
        val hlc = HlcClock.now()
        val prefix = if (ledgerId == DEFAULT_LEDGER_ID) "" else "$ledgerId:"
        fun acc(
            id: String, name: String, subType: AccountSubType, iconKey: String, sort: Int,
            bankCode: String? = null, bankName: String? = null, color: String? = null,
            limitYuan: Long? = null, billDay: Int? = null, repayDay: Int? = null,
            typeOverride: AccountType = subType.defaultType,
        ) = AccountEntity(
            id = "$prefix$id", ledgerId = ledgerId, name = name, accountType = typeOverride.name,
            subType = subType.name, creditLimitMinor = limitYuan?.let { Money.ofYuan(it).minor },
            billingDay = billDay, repaymentDay = repayDay, iconKey = iconKey, sortOrder = sort,
            updatedHlc = hlc, bankCode = bankCode, bankName = bankName, brandColorHex = color,
        )

        return listOf(
            acc(ACC_DEBIT_CARD, "招商银行储蓄卡", AccountSubType.DEBIT_CARD, "bank", 10, "CMB", "招商银行", "#C8161D"),
            acc(ACC_WECHAT, "微信零钱", AccountSubType.WECHAT_WALLET, "chat_circle", 20, "WECHAT", "微信支付", "#07C160"),
            acc(ACC_ALIPAY, "支付宝余额", AccountSubType.ALIPAY_BALANCE, "wallet", 30, "ALIPAY", "支付宝", "#1677FF"),
            acc(ACC_CASH, "现金", AccountSubType.CASH, "money", 40, "CASH", "现金钱包", "#2B9E78"),
            acc(ACC_CREDIT_CARD, "招商银行信用卡", AccountSubType.CREDIT_CARD, "credit_card", 110, "CMB", "招商银行", "#C8161D", 30_000, 10, 28),
            acc(ACC_HUABEI, "花呗", AccountSubType.ALIPAY_HUABEI, "sparkle", 120, "HUABEI", "蚂蚁花呗", "#1890FF", 10_000, 1, 9),
            acc(ACC_YUEBAO, "余额宝", AccountSubType.ALIPAY_YUEBAO, "piggy_bank", 210, "YUEBAO", "支付宝余额宝", "#E06A2B"),
            acc(ACC_LINGQIANTONG, "零钱通", AccountSubType.WECHAT_LINGQIANTONG, "trend_up", 220, "LINGQIANTONG", "微信零钱通", "#0AA85B"),
            acc(ACC_REIMBURSE, "待报销", AccountSubType.RECEIVABLE, "receipt", 310),
            acc(ACC_LEND, "借出应收", AccountSubType.RECEIVABLE, "hand_coins", 320),
            acc(ACC_BORROW, "借入应付", AccountSubType.PAYABLE, "arrows_left_right", 330),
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
            acc(CAT_INC_SALARY, "工资", AccountSubType.INCOME_CATEGORY, "briefcase", 2010),
            acc(CAT_INC_BONUS, "奖金", AccountSubType.INCOME_CATEGORY, "trophy", 2020),
            acc(CAT_INC_INVEST, "理财收益", AccountSubType.INCOME_CATEGORY, "chart_line_up", 2030),
            acc(CAT_INC_SIDE, "副业", AccountSubType.INCOME_CATEGORY, "laptop", 2040),
            acc(CAT_INC_GIFT, "红包礼金", AccountSubType.INCOME_CATEGORY, "envelope", 2050),
            acc(CAT_INC_OTHER, "其他收入", AccountSubType.INCOME_CATEGORY, "plus_circle", 2060),
            acc(EQ_OPENING, "期初余额", AccountSubType.EQUITY_OPENING, "scales", 9010),
            acc(EQ_ADJUST, "余额调整", AccountSubType.EQUITY_ADJUST, "sliders", 9020),
        ) + defaultSubcategoryAccounts(ledgerId, hlc)
    }

    fun defaultSubcategoryAccounts(
        ledgerId: String = DEFAULT_LEDGER_ID,
        hlc: String = HlcClock.now(),
    ): List<AccountEntity> {
        val prefix = if (ledgerId == DEFAULT_LEDGER_ID) "" else "$ledgerId:"
        fun sub(
            id: String,
            parentId: String,
            name: String,
            subType: AccountSubType,
            iconKey: String,
            sort: Int,
        ) = AccountEntity(
            id = "$prefix$id",
            ledgerId = ledgerId,
            parentId = "$prefix$parentId",
            name = name,
            accountType = subType.defaultType.name,
            subType = subType.name,
            iconKey = iconKey,
            sortOrder = sort,
            updatedHlc = hlc,
        )
        val E = AccountSubType.EXPENSE_CATEGORY
        val I = AccountSubType.INCOME_CATEGORY
        return listOf(
            // 餐饮
            sub(CAT_EXP_FOOD_MEAL, CAT_EXP_FOOD, "三餐正餐", E, "bowl_food", 10101),
            sub(CAT_EXP_FOOD_DELIVERY, CAT_EXP_FOOD, "外卖", E, "moped", 10102),
            sub(CAT_EXP_FOOD_DRINK, CAT_EXP_FOOD, "咖啡茶饮", E, "coffee", 10103),
            sub(CAT_EXP_FOOD_SNACK, CAT_EXP_FOOD, "零食水果", E, "cookie", 10104),
            sub(CAT_EXP_FOOD_GROCERY, CAT_EXP_FOOD, "买菜食材", E, "carrot", 10105),
            sub(CAT_EXP_FOOD_PARTY, CAT_EXP_FOOD, "聚餐请客", E, "beer_stein", 10106),
            // 交通
            sub(CAT_EXP_TRANS_TRANSIT, CAT_EXP_TRANSPORT, "公交地铁", E, "bus", 10201),
            sub(CAT_EXP_TRANS_TAXI, CAT_EXP_TRANSPORT, "打车网约", E, "taxi", 10202),
            sub(CAT_EXP_TRANS_CAR, CAT_EXP_TRANSPORT, "加油停车", E, "gas_pump", 10203),
            sub(CAT_EXP_TRANS_BIKE, CAT_EXP_TRANSPORT, "骑行单车", E, "bicycle", 10204),
            sub(CAT_EXP_TRANS_RAIL, CAT_EXP_TRANSPORT, "高铁火车", E, "train_simple", 10205),
            // 购物
            sub(CAT_EXP_SHOP_CLOTHES, CAT_EXP_SHOPPING, "服饰鞋包", E, "tshirt", 10301),
            sub(CAT_EXP_SHOP_DIGITAL, CAT_EXP_SHOPPING, "数码家电", E, "headphones", 10302),
            sub(CAT_EXP_SHOP_BEAUTY, CAT_EXP_SHOPPING, "美妆护肤", E, "sparkle", 10303),
            sub(CAT_EXP_SHOP_HOME, CAT_EXP_SHOPPING, "家居百货", E, "armchair", 10304),
            // 日用
            sub(CAT_EXP_DAILY_CLEAN, CAT_EXP_DAILY, "洗护清洁", E, "broom", 10401),
            sub(CAT_EXP_DAILY_MARKET, CAT_EXP_DAILY, "超市便利", E, "storefront", 10402),
            sub(CAT_EXP_DAILY_PET, CAT_EXP_DAILY, "宠物", E, "paw_print", 10403),
            sub(CAT_EXP_DAILY_HAIR, CAT_EXP_DAILY, "理发个护", E, "scissors", 10404),
            // 居住
            sub(CAT_EXP_HOUSING_RENT, CAT_EXP_HOUSING, "房租房贷", E, "key", 10501),
            sub(CAT_EXP_HOUSING_UTILITY, CAT_EXP_HOUSING, "水电燃气", E, "lightning", 10502),
            sub(CAT_EXP_HOUSING_PROPERTY, CAT_EXP_HOUSING, "物业维修", E, "wrench", 10503),
            // 娱乐
            sub(CAT_EXP_ENT_GAME, CAT_EXP_ENTERTAINMENT, "游戏", E, "game_controller", 10601),
            sub(CAT_EXP_ENT_MOVIE, CAT_EXP_ENTERTAINMENT, "电影演出", E, "popcorn", 10602),
            sub(CAT_EXP_ENT_SPORT, CAT_EXP_ENTERTAINMENT, "运动健身", E, "barbell", 10603),
            sub(CAT_EXP_ENT_LEISURE, CAT_EXP_ENTERTAINMENT, "休闲聚会", E, "confetti", 10604),
            // 通讯
            sub(CAT_EXP_TELECOM_PHONE, CAT_EXP_TELECOM, "话费流量", E, "phone", 10701),
            sub(CAT_EXP_TELECOM_NET, CAT_EXP_TELECOM, "宽带网络", E, "wifi_high", 10702),
            // 医疗
            sub(CAT_EXP_MED_CLINIC, CAT_EXP_MEDICAL, "看病挂号", E, "stethoscope", 10801),
            sub(CAT_EXP_MED_DRUG, CAT_EXP_MEDICAL, "买药保健", E, "pill", 10802),
            sub(CAT_EXP_MED_CHECK, CAT_EXP_MEDICAL, "体检保险", E, "heartbeat", 10803),
            // 人情
            sub(CAT_EXP_SOCIAL_REDPACKET, CAT_EXP_SOCIAL, "发红包", E, "envelope_open", 10901),
            sub(CAT_EXP_SOCIAL_GIFT, CAT_EXP_SOCIAL, "随礼送礼", E, "hand_heart", 10902),
            // 学习
            sub(CAT_EXP_EDU_BOOK, CAT_EXP_EDUCATION, "书籍资料", E, "books", 11001),
            sub(CAT_EXP_EDU_COURSE, CAT_EXP_EDUCATION, "课程考试", E, "graduation_cap", 11002),
            // 订阅
            sub(CAT_EXP_SUB_MEDIA, CAT_EXP_SUBSCRIPTION, "影音会员", E, "play_circle", 11101),
            sub(CAT_EXP_SUB_CLOUD, CAT_EXP_SUBSCRIPTION, "软件云盘", E, "cloud", 11102),
            // 旅行
            sub(CAT_EXP_TRAVEL_FLIGHT, CAT_EXP_TRAVEL, "机票车票", E, "ticket", 11201),
            sub(CAT_EXP_TRAVEL_HOTEL, CAT_EXP_TRAVEL, "酒店住宿", E, "bed", 11202),
            sub(CAT_EXP_TRAVEL_SIGHT, CAT_EXP_TRAVEL, "景区游玩", E, "compass", 11203),
            // 收入二级
            sub(CAT_INC_SALARY_BASE, CAT_INC_SALARY, "基本工资", I, "wallet", 20101),
            sub(CAT_INC_SALARY_ALLOWANCE, CAT_INC_SALARY, "补贴津贴", I, "coins", 20102),
            sub(CAT_INC_BONUS_PERF, CAT_INC_BONUS, "绩效奖金", I, "medal", 20201),
            sub(CAT_INC_BONUS_YEAR, CAT_INC_BONUS, "年终奖", I, "crown", 20202),
            sub(CAT_INC_INVEST_DIV, CAT_INC_INVEST, "利息分红", I, "piggy_bank", 20301),
            sub(CAT_INC_INVEST_FUND, CAT_INC_INVEST, "基金股票", I, "trend_up", 20302),
            sub(CAT_INC_SIDE_PARTTIME, CAT_INC_SIDE, "兼职外包", I, "code", 20401),
            sub(CAT_INC_SIDE_IDLE, CAT_INC_SIDE, "闲置二手", I, "tag", 20402),
            sub(CAT_INC_GIFT_REDPACKET, CAT_INC_GIFT, "收红包", I, "envelope_open", 20501),
            sub(CAT_INC_GIFT_TAX, CAT_INC_GIFT, "退税返现", I, "receipt", 20502),
        )
    }

    fun presetSubcategoryRules(ledgerId: String = DEFAULT_LEDGER_ID): List<ParserCategoryRule> {
        val prefix = if (ledgerId == DEFAULT_LEDGER_ID) "" else "$ledgerId:"
        return buildList {
            fun add(catId: String, vararg kws: String) {
                val fullId = "$prefix$catId"
                for (kw in kws) add(ParserCategoryRule(kw, fullId, hitCount = 0))
            }
            // 餐饮
            add(CAT_EXP_FOOD_MEAL, "早餐", "早饭", "午餐", "午饭", "晚餐", "晚饭", "夜宵", "宵夜", "食堂", "麦当劳", "肯德基")
            add(CAT_EXP_FOOD_DELIVERY, "外卖", "美团外卖", "饿了么", "点外卖")
            add(CAT_EXP_FOOD_DRINK, "咖啡", "瑞幸", "星巴克", "库迪", "拿铁", "美式", "奶茶", "喜茶", "奈雪", "霸王茶姬", "蜜雪", "茶百道", "古茗", "果茶", "柠檬茶")
            add(CAT_EXP_FOOD_SNACK, "零食", "水果", "面包", "蛋糕", "甜品", "雪糕", "冰淇淋", "薯片", "坚果")
            add(CAT_EXP_FOOD_GROCERY, "买菜", "菜市场", "生鲜", "盒马", "叮咚买菜", "朴朴", "蔬菜")
            add(CAT_EXP_FOOD_PARTY, "聚餐", "火锅", "烧烤", "烤肉", "小龙虾")
            // 交通
            add(CAT_EXP_TRANS_TRANSIT, "地铁", "公交", "轻轨", "乘车码")
            add(CAT_EXP_TRANS_TAXI, "打车", "滴滴", "网约车", "出租车", "高德打车", "顺风车")
            add(CAT_EXP_TRANS_CAR, "加油", "油费", "充电桩", "停车费", "停车", "过路费", "洗车", "保养")
            add(CAT_EXP_TRANS_BIKE, "单车", "共享单车", "哈啰", "青桔")
            add(CAT_EXP_TRANS_RAIL, "高铁", "动车", "火车票", "火车")
            // 购物
            add(CAT_EXP_SHOP_CLOTHES, "衣服", "裤子", "裙子", "鞋子", "球鞋", "外套", "买衣服", "包包")
            add(CAT_EXP_SHOP_DIGITAL, "耳机", "键盘", "鼠标", "数码", "手机壳", "充电头", "家电")
            add(CAT_EXP_SHOP_BEAUTY, "化妆品", "口红", "护肤", "面膜", "洗面奶", "防晒霜", "香水")
            add(CAT_EXP_SHOP_HOME, "家具", "床品", "厨具", "快递")
            // 日用
            add(CAT_EXP_DAILY_CLEAN, "洗衣液", "洗发水", "沐浴露", "牙膏", "纸巾", "抽纸", "垃圾袋")
            add(CAT_EXP_DAILY_MARKET, "超市", "便利店", "711", "全家", "罗森")
            add(CAT_EXP_DAILY_PET, "猫粮", "狗粮", "猫砂", "宠物")
            add(CAT_EXP_DAILY_HAIR, "理发", "剪头发", "洗牙")
            // 居住
            add(CAT_EXP_HOUSING_RENT, "房租", "租金", "交租", "房贷")
            add(CAT_EXP_HOUSING_UTILITY, "电费", "水费", "燃气费", "水电费", "煤气费", "暖气")
            add(CAT_EXP_HOUSING_PROPERTY, "物业费", "物业", "维修", "保洁", "家政")
            // 娱乐
            add(CAT_EXP_ENT_GAME, "游戏", "steam", "switch", "充游戏", "游戏充值", "点卡", "皮肤")
            add(CAT_EXP_ENT_MOVIE, "电影", "电影票", "影院", "演唱会", "音乐节", "话剧", "演出")
            add(CAT_EXP_ENT_SPORT, "健身", "健身房", "游泳", "羽毛球", "球馆")
            add(CAT_EXP_ENT_LEISURE, "ktv", "剧本杀", "密室", "酒吧", "桌游", "按摩", "足浴")
            // 通讯
            add(CAT_EXP_TELECOM_PHONE, "话费", "充话费", "流量", "手机费")
            add(CAT_EXP_TELECOM_NET, "宽带", "宽带费", "网费")
            // 医疗
            add(CAT_EXP_MED_CLINIC, "看病", "挂号", "医院", "诊所", "牙科", "补牙")
            add(CAT_EXP_MED_DRUG, "买药", "药店", "感冒药", "布洛芬", "保健品", "维生素")
            add(CAT_EXP_MED_CHECK, "体检", "医保", "医疗险")
            // 人情
            add(CAT_EXP_SOCIAL_REDPACKET, "发红包", "压岁钱")
            add(CAT_EXP_SOCIAL_GIFT, "随礼", "份子钱", "送礼", "给爸妈", "孝敬")
            // 学习
            add(CAT_EXP_EDU_BOOK, "买书", "图书", "书籍", "文具")
            add(CAT_EXP_EDU_COURSE, "网课", "培训", "考试", "报名费", "学费")
            // 订阅
            add(CAT_EXP_SUB_MEDIA, "网易云", "qq音乐", "腾讯视频", "爱奇艺", "优酷", "大会员", "b站大会员", "spotify", "netflix")
            add(CAT_EXP_SUB_CLOUD, "icloud", "chatgpt", "claude", "百度网盘", "云盘", "服务器", "域名", "wps")
            // 旅行
            add(CAT_EXP_TRAVEL_FLIGHT, "机票", "飞机", "签证")
            add(CAT_EXP_TRAVEL_HOTEL, "酒店", "民宿", "宾馆", "住宿")
            add(CAT_EXP_TRAVEL_SIGHT, "景区", "门票", "跟团")
            // 收入
            add(CAT_INC_BONUS_YEAR, "年终奖")
            add(CAT_INC_BONUS_PERF, "绩效", "提成")
            add(CAT_INC_SALARY_ALLOWANCE, "餐补", "房补", "津贴", "补贴")
            add(CAT_INC_INVEST_DIV, "利息", "分红", "股息", "余额宝收益")
            add(CAT_INC_INVEST_FUND, "基金", "股票")
            add(CAT_INC_SIDE_PARTTIME, "外包", "兼职", "稿费", "接单")
            add(CAT_INC_SIDE_IDLE, "闲鱼", "卖二手", "回血")
            add(CAT_INC_GIFT_REDPACKET, "收红包", "收到红包")
            add(CAT_INC_GIFT_TAX, "退税", "返现")
        }
    }
}
