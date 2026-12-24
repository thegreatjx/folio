package app.folio.ui.icons

import androidx.compose.ui.graphics.vector.ImageVector
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.*

object FolioIcons {
    private val R = PhosphorIcons.Regular

    val Ledger: ImageVector = R.ListBullets
    val Assets: ImageVector = R.Wallet
    val Analytics: ImageVector = R.ChartBar
    val Profile: ImageVector = R.User
    val Calendar: ImageVector = R.CalendarBlank
    val Plus: ImageVector = R.Plus
    val Close: ImageVector = R.X
    val Backspace: ImageVector = R.Backspace
    val Search: ImageVector = R.MagnifyingGlass
    val Eye: ImageVector = R.Eye
    val EyeOff: ImageVector = R.EyeSlash
    val ChevronLeft: ImageVector = R.CaretLeft
    val ChevronRight: ImageVector = R.CaretRight
    val ChevronDown: ImageVector = R.CaretDown
    val ChevronUp: ImageVector = R.CaretUp
    val Delete: ImageVector = R.Trash
    val Lock: ImageVector = R.LockKey
    val Export: ImageVector = R.Export
    val Import: ImageVector = R.DownloadSimple
    val Refund: ImageVector = R.ArrowUUpLeft
    val Transfer: ImageVector = R.ArrowsLeftRight
    val Swap: ImageVector = R.ArrowsDownUp
    val Sliders: ImageVector = R.Sliders
    val Microphone: ImageVector = R.Microphone
    val Keyboard: ImageVector = R.Keyboard
    val Sparkle: ImageVector = R.Sparkle
    val Grid: ImageVector = R.SquaresFour
    val CreditCard: ImageVector = R.CreditCard
    val Repeat: ImageVector = R.Repeat
    val CheckCircle: ImageVector = R.CheckCircle
    val Receipt: ImageVector = R.Receipt
    val Cloud: ImageVector = R.Cloud
    val CloudUp: ImageVector = R.CloudArrowUp
    val CloudDown: ImageVector = R.CloudArrowDown
    val ShieldCheck: ImageVector = R.ShieldCheck
    val Copy: ImageVector = R.Copy
    val Warning: ImageVector = R.Warning
    val Tag: ImageVector = R.Tag
    val Clock: ImageVector = R.Clock
    val Percent: ImageVector = R.Percent
    val Scales: ImageVector = R.Scales
    val Edit: ImageVector = R.PencilSimple

    private val keyMap: Map<String, ImageVector> = mapOf(
        "bank" to R.Bank, "chat_circle" to R.ChatCircle, "wallet" to R.Wallet, "money" to R.Money,
        "credit_card" to R.CreditCard, "sparkle" to R.Sparkle, "piggy_bank" to R.PiggyBank,
        "trend_up" to R.TrendUp, "receipt" to R.Receipt, "hand_coins" to R.HandCoins,
        "arrows_left_right" to R.ArrowsLeftRight, "fork_knife" to R.ForkKnife, "basket" to R.Basket,
        "train" to R.Train, "shopping_bag" to R.ShoppingBag, "house" to R.House, "film_strip" to R.FilmStrip,
        "device_mobile" to R.DeviceMobile, "first_aid" to R.FirstAid, "gift" to R.Gift,
        "book_open" to R.BookOpen, "repeat" to R.Repeat, "airplane" to R.Airplane, "percent" to R.Percent,
        "dots_three" to R.DotsThree, "briefcase" to R.Briefcase, "trophy" to R.Trophy,
        "chart_line_up" to R.ChartLineUp, "laptop" to R.Laptop, "envelope" to R.Envelope,
        "plus_circle" to R.PlusCircle, "scales" to R.Scales, "sliders" to R.Sliders,
        "arrow_u_up_left" to R.ArrowUUpLeft, "check_circle" to R.CheckCircle, "users" to R.Users,
    )

    fun forKey(key: String): ImageVector = keyMap[key] ?: R.Wallet
}
