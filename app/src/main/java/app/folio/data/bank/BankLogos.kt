package app.folio.data.bank

import androidx.annotation.DrawableRes
import app.folio.R

object BankLogos {

    @DrawableRes
    fun drawableRes(code: String?): Int? = when (code?.uppercase()) {
        "ICBC" -> R.drawable.ic_bank_icbc
        "CCB" -> R.drawable.ic_bank_ccb
        "ABC" -> R.drawable.ic_bank_abc
        "BOC" -> R.drawable.ic_bank_boc
        "CMB" -> R.drawable.ic_bank_cmb
        "BOCOM" -> R.drawable.ic_bank_bocom
        "PSBC" -> R.drawable.ic_bank_psbc
        "PAB" -> R.drawable.ic_bank_pab
        "CITIC" -> R.drawable.ic_bank_citic
        "BOB" -> R.drawable.ic_bank_bob
        "BOS" -> R.drawable.ic_bank_bos
        "CIB" -> R.drawable.ic_bank_cib
        "CEB" -> R.drawable.ic_bank_ceb
        "CMBC" -> R.drawable.ic_bank_cmbc
        "SPDB" -> R.drawable.ic_bank_spdb
        "CGB" -> R.drawable.ic_bank_cgb
        "HXB" -> R.drawable.ic_bank_hxb
        "CZB" -> R.drawable.ic_bank_czb
        "HSBC" -> R.drawable.ic_bank_hsbc
        "ALIPAY" -> R.drawable.ic_bank_alipay
        "WECHAT" -> R.drawable.ic_bank_wechat
        "UNIONPAY" -> R.drawable.ic_bank_unionpay
        "YUEBAO" -> R.drawable.ic_bank_yuebao
        "LINGQIANTONG" -> R.drawable.ic_bank_lingqiantong
        "HUABEI" -> R.drawable.ic_bank_huabei
        "BAITIAO" -> R.drawable.ic_bank_baitiao
        else -> null
    }
}
