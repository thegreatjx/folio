package app.folio.core.ledger

enum class SemanticCategoryTag(val preferredNames: Array<String>) {
    SNACK_DRINK(arrayOf("零食", "饮品", "奶茶", "咖啡", "餐饮", "美食")),
    FOOD(arrayOf("餐饮", "美食", "三餐", "吃饭")),
    TRANSPORT(arrayOf("交通", "出行", "通勤")),
    SHOPPING(arrayOf("购物", "服饰", "数码", "网购")),
    DAILY_CARE(arrayOf("个护", "美妆", "护肤", "日用", "生活")),
    DAILY(arrayOf("日用", "生活", "超市")),
    HOUSING(arrayOf("水电", "居住", "房租", "生活缴费")),
    ENTERTAINMENT(arrayOf("娱乐", "休闲", "运动")),
    TELECOM(arrayOf("通讯", "话费", "网络")),
    MEDICAL(arrayOf("医疗", "健康", "看病")),
    SOCIAL(arrayOf("人情", "社交", "礼金")),
    EDUCATION(arrayOf("学习", "教育", "书籍")),
    SUBSCRIPTION(arrayOf("订阅", "会员", "软件")),
    TRAVEL(arrayOf("旅行", "旅游", "出游")),
    FEE(arrayOf("手续费", "利息")),
    INC_SALARY(arrayOf("工资", "薪资")),
    INC_BONUS(arrayOf("奖金", "补贴")),
    INC_INVEST(arrayOf("理财收益", "理财", "收益")),
    INC_SIDE(arrayOf("副业", "兼职")),
    INC_GIFT(arrayOf("红包礼金", "红包", "礼金")),
}

data class ParserCategoryRule(
    val keyword: String,
    val categoryId: String,
    val hitCount: Int = 1,
)

data class CategoryMatchResult(
    val category: ParserCategoryHint?,
    val confidence: Float,
)

object CategoryMatcher {

    private val tags = SemanticCategoryTag.entries.toTypedArray()

    private val counterExampleTable = FastKeywordTable(buildList {
        fun add(tag: SemanticCategoryTag, vararg ws: String) {
            val ord = tag.ordinal
            for (w in ws) add(w to ord)
        }
        add(
            SemanticCategoryTag.MEDICAL,
            "吃药", "喝药", "喝中药", "中药", "西药", "感冒药", "退烧药", "止痛药", "布洛芬", "阿莫西林", "连花清瘟", "创可贴",
            "消炎药", "看病", "挂号", "体检", "买药", "药店", "药房", "牙科", "洗牙",
            "补牙", "诊所", "打针", "输液", "保健品", "医院",
        )
        add(
            SemanticCategoryTag.SOCIAL,
            "吃席", "随礼", "份子钱", "份子", "礼金", "发红包", "给爸妈", "孝敬", "送礼", "请客",
        )
        add(
            SemanticCategoryTag.DAILY_CARE,
            "面膜", "洗面奶", "洗发水", "沐浴露", "护发素", "护手霜", "防晒霜",
            "面霜", "眼霜", "爽肤水", "乳液", "卸妆", "牙膏", "牙刷", "纸巾", "抽纸", "洗衣液",
        )
        add(SemanticCategoryTag.TELECOM, "充话费", "话费", "流量", "手机费", "宽带费", "电话费")
        add(SemanticCategoryTag.HOUSING, "充水费", "充电费", "水电费", "水费", "电费", "燃气费", "煤气费", "物业费")
        add(SemanticCategoryTag.ENTERTAINMENT, "充游戏", "充值游戏", "游戏充值")
    })

    private val expenseDictTable = FastKeywordTable(buildList {
        fun add(tag: SemanticCategoryTag, vararg ws: String) {
            val ord = tag.ordinal
            for (w in ws) add(w to ord)
        }
        add(
            SemanticCategoryTag.SNACK_DRINK,
            "冰淇淋", "冰激凌", "雪糕", "甜筒", "圣代", "冰棍", "奶茶", "咖啡", "瑞幸",
            "星巴克", "库迪", "霸王茶姬", "喜茶", "奈雪", "蜜雪", "茶百道", "古茗", "茶颜",
            "一点点", "杨枝甘露", "果茶", "柠檬茶", "可乐", "饮料", "果汁", "酸奶", "牛奶",
            "零食", "薯片", "辣条", "坚果", "面包", "蛋糕", "甜品", "布丁", "泡芙", "水果",
        )
        add(
            SemanticCategoryTag.FOOD,
            "早餐", "早饭", "午餐", "午饭", "晚餐", "晚饭", "夜宵", "宵夜", "吃饭", "干饭",
            "聚餐", "火锅", "烧烤", "烤肉", "麻辣烫", "冒菜", "米线", "拉面", "面条", "牛肉面",
            "炸酱面", "热干面", "拌面", "汤面", "炒面", "盖饭", "快餐", "外卖", "麦当劳", "肯德基",
            "汉堡", "披萨", "日料", "寿司", "炒菜", "食堂", "买菜", "菜市场", "生鲜", "盒马",
            "叮咚", "朴朴", "餐费", "饭钱", "喝茶", "酒水", "小龙虾", "包子", "饺子", "馄饨",
            "米粉", "螺蛳粉", "砂锅", "便当", "轻食", "沙拉",
        )
        add(
            SemanticCategoryTag.TRANSPORT,
            "坐车", "打车", "滴滴", "网约车", "出租车", "的士", "快车", "专车", "顺风车",
            "高德打车", "曹操", "t3", "地铁", "公交", "轻轨", "单车", "共享单车", "哈啰",
            "青桔", "美团单车", "高铁", "动车", "火车", "加油", "油费", "充电桩", "停车",
            "过路费", "高速", "洗车", "保养", "车费", "通勤", "轮渡",
        )
        add(
            SemanticCategoryTag.SHOPPING,
            "淘宝", "天猫", "京东", "拼多多", "抖音商城", "网购", "买衣服", "衣服", "裤子",
            "球鞋", "外套", "裙子", "包包", "护肤", "化妆品", "口红", "耳机", "手机", "电脑",
            "键盘", "鼠标", "数码", "电器", "家电", "家具", "首饰", "手表", "眼镜", "快递",
            "百货", "商场", "逛街", "礼物",
        )
        add(
            SemanticCategoryTag.DAILY,
            "超市", "便利店", "711", "全家", "罗森", "美宜佳", "垃圾袋", "日用品",
            "生活用品", "理发", "剪头发", "洗护", "清洁", "电池",
        )
        add(
            SemanticCategoryTag.HOUSING,
            "房租", "租金", "房贷", "物业", "水电", "燃气", "煤气", "暖气", "取暖费",
            "宽带", "维修", "装修", "保洁", "家政",
        )
        add(
            SemanticCategoryTag.ENTERTAINMENT,
            "电影", "电影票", "影院", "游戏", "steam", "switch", "剧本杀", "密室", "ktv",
            "唱歌", "酒吧", "网吧", "演唱会", "音乐节", "演出", "门票", "游乐园", "台球",
            "保龄球", "健身", "羽毛球", "游泳", "桌游", "按摩", "足浴", "洗脚",
        )
        add(SemanticCategoryTag.TELECOM, "联通", "移动", "电信")
        add(SemanticCategoryTag.MEDICAL, "医疗")
        add(SemanticCategoryTag.SOCIAL, "人情", "过节")
        add(
            SemanticCategoryTag.EDUCATION,
            "买书", "书本", "图书", "课程", "网课", "培训", "报名费", "考试", "文具", "笔记本", "学费", "资料",
        )
        add(
            SemanticCategoryTag.SUBSCRIPTION,
            "会员", "vip", "月卡", "季卡", "年卡", "icloud", "chatgpt", "claude", "spotify",
            "netflix", "youtube", "b站大会员", "大会员", "网易云", "qq音乐", "腾讯视频",
            "爱奇艺", "优酷", "wps", "云盘", "百度网盘", "服务器", "域名", "订阅", "梯子", "机场",
        )
        add(
            SemanticCategoryTag.TRAVEL,
            "机票", "飞机", "酒店", "民宿", "宾馆", "住宿", "旅游", "旅行", "景区", "签证", "出游", "跟团",
        )
        add(SemanticCategoryTag.FEE, "手续费", "提现费", "年费", "利息", "违约金")
    })

    private val incomeDictTable = FastKeywordTable(buildList {
        fun add(tag: SemanticCategoryTag, vararg ws: String) {
            val ord = tag.ordinal
            for (w in ws) add(w to ord)
        }
        add(SemanticCategoryTag.INC_SALARY, "工资", "发薪", "薪水", "薪资", "月薪", "底薪", "发工资", "发钱")
        add(SemanticCategoryTag.INC_BONUS, "奖金", "年终奖", "绩效", "提成", "津贴", "补贴", "餐补", "房补")
        add(SemanticCategoryTag.INC_INVEST, "利息", "理财", "基金", "股票", "分红", "收益", "股息", "国债", "余额宝收益")
        add(SemanticCategoryTag.INC_SIDE, "副业", "外包", "兼职", "稿费", "接单", "闲鱼", "卖二手", "回血")
        add(SemanticCategoryTag.INC_GIFT, "收红包", "收到红包", "红包", "压岁钱", "礼金", "转账收款")
    })

    private val foodRoots = charArrayOf(
        '面', '饭', '粉', '粥', '饼', '茶', '肉', '鱼', '锅', '串', '饺', '糕', '菜', '汤', '啤', '烤', '煎', '炒', '炖', '拌',
    )

    fun match(
        textLower: String,
        isIncome: Boolean,
        categories: List<ParserCategoryHint>,
        userRules: List<ParserCategoryRule> = emptyList(),
    ): CategoryMatchResult {
        var firstPool: ParserCategoryHint? = null
        var otherPool: ParserCategoryHint? = null
        for (i in categories.indices) {
            val c = categories[i]
            if (c.isIncome != isIncome) continue
            if (firstPool == null) firstPool = c
            if (otherPool == null && c.name.indexOf("其他") >= 0) otherPool = c
        }
        if (firstPool == null) return CategoryMatchResult(null, 0.3f)

        // L1: User self-learning rules (highest priority)
        matchL1UserRule(textLower, isIncome, categories, userRules)?.let {
            return CategoryMatchResult(it, 0.99f)
        }

        // L2a: Counter-example interception (expense/refund only)
        if (!isIncome) {
            val ceOrd = counterExampleTable.matchValue(textLower)
            if (ceOrd >= 0) {
                resolveL4Semantic(tags[ceOrd], false, categories)?.let {
                    return CategoryMatchResult(it, 0.96f)
                }
            }
        }

        // Direct ledger category name match
        for (i in categories.indices) {
            val c = categories[i]
            if (c.isIncome == isIncome && textLower.indexOf(c.name.lowercase()) >= 0) {
                return CategoryMatchResult(c, 0.96f)
            }
        }

        // L2b: Exact dictionary match -> L4 semantic resolution
        val dictOrd = if (isIncome) incomeDictTable.matchValue(textLower) else expenseDictTable.matchValue(textLower)
        if (dictOrd >= 0) {
            resolveL4Semantic(tags[dictOrd], isIncome, categories)?.let {
                return CategoryMatchResult(it, 0.92f)
            }
        }

        // L3: Chinese verb-object generalization + food root match (expense/refund only)
        if (!isIncome) {
            matchL3Generalization(textLower)?.let { tag ->
                resolveL4Semantic(tag, false, categories)?.let {
                    return CategoryMatchResult(it, 0.86f)
                }
            }
        }

        return CategoryMatchResult(otherPool ?: firstPool, 0.45f)
    }

    private fun matchL1UserRule(
        textLower: String,
        isIncome: Boolean,
        categories: List<ParserCategoryHint>,
        userRules: List<ParserCategoryRule>,
    ): ParserCategoryHint? {
        if (userRules.isEmpty()) return null
        var bestRule: ParserCategoryRule? = null
        var bestCat: ParserCategoryHint? = null
        for (i in userRules.indices) {
            val r = userRules[i]
            val kw = r.keyword.trim().lowercase()
            if (kw.isEmpty() || textLower.indexOf(kw) < 0) continue
            val cat = categories.firstOrNull { it.id == r.categoryId && it.isIncome == isIncome } ?: continue
            val prev = bestRule
            if (prev == null || kw.length > prev.keyword.length || (kw.length == prev.keyword.length && r.hitCount > prev.hitCount)) {
                bestRule = r
                bestCat = cat
            }
        }
        return bestCat
    }

    private fun matchL3Generalization(textLower: String): SemanticCategoryTag? {
        val len = textLower.length
        for (i in 0 until len) {
            val ch = textLower[i]
            val hasNext = i + 1 < len && textLower[i + 1] > ' '
            when (ch) {
                '吃' -> if (hasNext) return SemanticCategoryTag.FOOD
                '喝' -> if (hasNext) return SemanticCategoryTag.SNACK_DRINK
                '坐', '搭', '乘' -> if (hasNext) return SemanticCategoryTag.TRANSPORT
                '点' -> if (textLower.indexOf("外卖", i) >= 0 || textLower.indexOf("餐", i) >= 0 || textLower.indexOf("饭", i) >= 0) {
                    return SemanticCategoryTag.FOOD
                }
                '充' -> when {
                    textLower.indexOf("话费", i) >= 0 || textLower.indexOf("流量", i) >= 0 -> return SemanticCategoryTag.TELECOM
                    textLower.indexOf("电", i) >= 0 || textLower.indexOf("水", i) >= 0 || textLower.indexOf("燃气", i) >= 0 -> return SemanticCategoryTag.HOUSING
                }
            }
        }
        for (i in 0 until len) {
            val ch = textLower[i]
            for (r in foodRoots) if (ch == r) return SemanticCategoryTag.FOOD
        }
        return null
    }

    private fun resolveL4Semantic(
        tag: SemanticCategoryTag,
        isIncome: Boolean,
        categories: List<ParserCategoryHint>,
    ): ParserCategoryHint? {
        for (pref in tag.preferredNames) {
            for (i in categories.indices) {
                val c = categories[i]
                if (c.isIncome == isIncome && (c.name.indexOf(pref) >= 0 || pref.indexOf(c.name) >= 0)) {
                    return c
                }
            }
        }
        return null
    }
}
