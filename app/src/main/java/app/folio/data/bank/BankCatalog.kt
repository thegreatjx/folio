package app.folio.data.bank

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

enum class InstitutionGroup(val label: String) { BANK("银行"), WALLET("电子钱包"), OTHER("现金与其他") }

@Immutable
data class BankPreset(
    val code: String,
    val shortName: String,
    val fullName: String,
    val monogram: String,
    val pinyin: String,
    val brandColorHex: String,
    val group: InstitutionGroup = InstitutionGroup.BANK,
    val isPopular: Boolean = false,
) {
    val brandColor: Color = parseHexColor(brandColorHex) ?: Color(0xFF2F8CFF)

    val cardGradient: Pair<Color, Color>
        get() = GRADIENTS[code.uppercase()]
            ?: (lerp(brandColor, Color(0xFF18202B), 0.42f) to lerp(brandColor, Color(0xFF0B0F15), 0.74f))

    companion object {
        private val GRADIENTS = mapOf(
            "ICBC" to (Color(0xFF6E1A24) to Color(0xFF2B0A10)),
            "CMB" to (Color(0xFF7A202D) to Color(0xFF2D0E16)),
            "BOC" to (Color(0xFF5A1624) to Color(0xFF210810)),
            "CITIC" to (Color(0xFF661A28) to Color(0xFF260A12)),
            "CCB" to (Color(0xFF143D73) to Color(0xFF0A1D3D)),
            "BOCOM" to (Color(0xFF112F61) to Color(0xFF081633)),
            "ABC" to (Color(0xFF0D564A) to Color(0xFF062924)),
            "PSBC" to (Color(0xFF0F4D2D) to Color(0xFF072617)),
            "PAB" to (Color(0xFF7D3B1C) to Color(0xFF36180B)),
            "CEB" to (Color(0xFF452063) to Color(0xFF1E0E2E)),
            "CMBC" to (Color(0xFF115248) to Color(0xFF072924)),
            "SPDB" to (Color(0xFF163A6E) to Color(0xFF0A1D38)),
            "CIB" to (Color(0xFF143C70) to Color(0xFF091C38)),
            "BOS" to (Color(0xFF1B3F75) to Color(0xFF0C1F3B)),
            "CGB" to (Color(0xFF69222C) to Color(0xFF2B0E14)),
            "HXB" to (Color(0xFF6C1F2A) to Color(0xFF2C0D12)),
            "BOB" to (Color(0xFF6B242D) to Color(0xFF2B0F14)),
            "CZB" to (Color(0xFF5E242E) to Color(0xFF260F14)),
            "HFB" to (Color(0xFF5C4924) to Color(0xFF261E0F)),
            "HSBC" to (Color(0xFF3E1920) to Color(0xFF190A0E)),
            "WECHAT" to (Color(0xFF125E3B) to Color(0xFF082E1D)),
            "LINGQIANTONG" to (Color(0xFF125E3B) to Color(0xFF082E1D)),
            "ALIPAY" to (Color(0xFF12458A) to Color(0xFF092145)),
            "HUABEI" to (Color(0xFF12458A) to Color(0xFF092145)),
            "YUEBAO" to (Color(0xFF7C3B1A) to Color(0xFF381A0B)),
            "BAITIAO" to (Color(0xFF591D26) to Color(0xFF240C10)),
            "UNIONPAY" to (Color(0xFF591D26) to Color(0xFF240C10)),
        )
    }
}

fun parseHexColor(hex: String?): Color? {
    if (hex.isNullOrBlank()) return null
    val cleaned = hex.trim().removePrefix("#")
    val value = cleaned.toLongOrNull(16) ?: return null
    return when (cleaned.length) {
        6 -> Color((0xFF000000L or value).toInt())
        8 -> Color(value.toInt())
        else -> null
    }
}

object BankCatalog {
    val all: List<BankPreset> = listOf(
        BankPreset("ICBC", "工商银行", "中国工商银行", "工", "gsyh icbc gongshang", "#C7000B", InstitutionGroup.BANK, true),
        BankPreset("CCB", "建设银行", "中国建设银行", "建", "jsyh ccb jianshe", "#0066B3", InstitutionGroup.BANK, true),
        BankPreset("ABC", "农业银行", "中国农业银行", "农", "nyyh abc nongye", "#009A82", InstitutionGroup.BANK, true),
        BankPreset("BOC", "中国银行", "中国银行", "中", "zgyh boc zhongguo", "#A6192E", InstitutionGroup.BANK, true),
        BankPreset("CMB", "招商银行", "招商银行", "招", "zsyh cmb zhaoshang zhaohang", "#C8161D", InstitutionGroup.BANK, true),
        BankPreset("BOCOM", "交通银行", "交通银行", "交", "jtyh bocom jiaotong", "#00479D", InstitutionGroup.BANK, true),
        BankPreset("PSBC", "邮储银行", "中国邮政储蓄银行", "邮", "ycyh psbc youchu youzheng", "#0B7D3C", InstitutionGroup.BANK, true),
        BankPreset("PAB", "平安银行", "平安银行", "平", "payh pab pingan", "#E85C1C", InstitutionGroup.BANK, true),
        BankPreset("CITIC", "中信银行", "中信银行", "信", "zxyh citic zhongxin", "#D6001C", InstitutionGroup.BANK, true),
        BankPreset("BOB", "北京银行", "北京银行", "京", "bjyh bob beijing", "#C8232C"),
        BankPreset("BOS", "上海银行", "上海银行", "沪", "shyh bos shanghai", "#1C56A5"),
        BankPreset("CIB", "兴业银行", "兴业银行", "兴", "xyyh cib xingye", "#004EA2"),
        BankPreset("CEB", "光大银行", "中国光大银行", "光", "gdyh ceb guangda", "#6C2C91"),
        BankPreset("CMBC", "民生银行", "中国民生银行", "民", "msyh cmbc minsheng", "#0A7E5B"),
        BankPreset("SPDB", "浦发银行", "上海浦东发展银行", "浦", "pfyh spdb pufa", "#00479D"),
        BankPreset("CGB", "广发银行", "广发银行", "广", "gfyh cgb guangfa", "#C91E28"),
        BankPreset("HXB", "华夏银行", "华夏银行", "华", "hxyh hxb huaxia", "#C91F2C"),
        BankPreset("NBCB", "宁波银行", "宁波银行", "宁", "nbyh nbcb ningbo", "#D97B1E"),
        BankPreset("JSB", "江苏银行", "江苏银行", "苏", "jsyh jsb jiangsu", "#0069B4"),
        BankPreset("HZB", "杭州银行", "杭州银行", "杭", "hzyh hzb hangzhou", "#0085C7"),
        BankPreset("NJB", "南京银行", "南京银行", "南", "njyh njb nanjing", "#C82026"),
        BankPreset("CDB", "成都银行", "成都银行", "蓉", "cdyh cdb chengdu", "#B5252A"),
        BankPreset("GZCB", "广州银行", "广州银行", "穗", "gzyh gzcb guangzhou", "#B81D24"),
        BankPreset("CZB", "浙商银行", "浙商银行", "浙", "zsyh czb zheshang", "#B8282D"),
        BankPreset("HFB", "恒丰银行", "恒丰银行", "恒", "hfyh hfb hengfeng", "#A67C2E"),
        BankPreset("BHB", "渤海银行", "渤海银行", "渤", "bhyh bhb bohai", "#005596"),
        BankPreset("WEBANK", "微众银行", "微众银行", "微", "wzyh webank weizhong", "#2673E8"),
        BankPreset("MYBANK", "网商银行", "网商银行", "网", "wsyh mybank wangshang", "#00A3A1"),
        BankPreset("HSBC", "汇丰银行", "汇丰银行", "汇", "hfyh hsbc huifeng", "#DB0011"),
        BankPreset("WECHAT", "微信零钱", "微信支付", "微", "wx wechat weixin", "#07C160", InstitutionGroup.WALLET, true),
        BankPreset("ALIPAY", "支付宝", "支付宝余额", "支", "zfb alipay zhifubao", "#1677FF", InstitutionGroup.WALLET, true),
        BankPreset("YUEBAO", "余额宝", "支付宝余额宝", "余", "yeb yuebao", "#E06A2B", InstitutionGroup.WALLET, true),
        BankPreset("LINGQIANTONG", "零钱通", "微信零钱通", "通", "lqt lingqiantong", "#0AA85B", InstitutionGroup.WALLET, true),
        BankPreset("HUABEI", "花呗", "蚂蚁花呗", "花", "hb huabei", "#1890FF", InstitutionGroup.WALLET, true),
        BankPreset("BAITIAO", "京东白条", "京东白条", "白", "bt baitiao jingdong", "#D92626", InstitutionGroup.WALLET, false),
        BankPreset("UNIONPAY", "云闪付", "银联云闪付", "闪", "ysf unionpay yunshanfu", "#D9242B", InstitutionGroup.WALLET, false),
        BankPreset("CASH", "现金", "现金钱包", "现", "xj cash xianjin", "#2B9E78", InstitutionGroup.OTHER, true),
        BankPreset("CUSTOM", "自定义账户", "自定义账户", "账", "zdy custom zidingyi", "#2F8CFF", InstitutionGroup.OTHER, true),
    )

    private val byCode: Map<String, BankPreset> = all.associateBy { it.code.uppercase() }
    val popularBanks: List<BankPreset> = all.filter { it.group == InstitutionGroup.BANK && it.isPopular }
    val moreBanks: List<BankPreset> = all.filter { it.group == InstitutionGroup.BANK && !it.isPopular }
    val wallets: List<BankPreset> = all.filter { it.group == InstitutionGroup.WALLET }
    val others: List<BankPreset> = all.filter { it.group == InstitutionGroup.OTHER }

    fun findByCode(code: String?): BankPreset? = if (code.isNullOrBlank()) null else byCode[code.uppercase()]

    fun matchByName(name: String): BankPreset? {
        val lower = name.lowercase()
        return all.firstOrNull { preset ->
            lower.contains(preset.shortName.lowercase()) ||
                (preset.shortName.endsWith("银行") && lower.contains(preset.shortName.removeSuffix("银行").lowercase()))
        }
    }

    fun search(query: String, group: InstitutionGroup? = null): List<BankPreset> {
        val q = query.trim().lowercase()
        val pool = if (group == null) all else all.filter { it.group == group }
        if (q.isEmpty()) return pool
        return pool.filter {
            it.shortName.lowercase().contains(q) || it.fullName.lowercase().contains(q) ||
                it.pinyin.contains(q) || it.code.lowercase().contains(q)
        }
    }
}
