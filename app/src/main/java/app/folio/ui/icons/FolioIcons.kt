package app.folio.ui.icons

import androidx.compose.ui.graphics.vector.ImageVector
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Airplane
import com.adamglin.phosphoricons.regular.ArrowUUpLeft
import com.adamglin.phosphoricons.regular.ArrowsDownUp
import com.adamglin.phosphoricons.regular.ArrowsLeftRight
import com.adamglin.phosphoricons.regular.Backspace
import com.adamglin.phosphoricons.regular.Bank
import com.adamglin.phosphoricons.regular.Basket
import com.adamglin.phosphoricons.regular.BookOpen
import com.adamglin.phosphoricons.regular.Briefcase
import com.adamglin.phosphoricons.regular.CalendarBlank
import com.adamglin.phosphoricons.regular.CaretDown
import com.adamglin.phosphoricons.regular.CaretLeft
import com.adamglin.phosphoricons.regular.CaretRight
import com.adamglin.phosphoricons.regular.CaretUp
import com.adamglin.phosphoricons.regular.ChartBar
import com.adamglin.phosphoricons.regular.ChartLineUp
import com.adamglin.phosphoricons.regular.ChatCircle
import com.adamglin.phosphoricons.regular.Check
import com.adamglin.phosphoricons.regular.CheckCircle
import com.adamglin.phosphoricons.regular.CreditCard
import com.adamglin.phosphoricons.regular.DeviceMobile
import com.adamglin.phosphoricons.regular.DotsThree
import com.adamglin.phosphoricons.regular.DownloadSimple
import com.adamglin.phosphoricons.regular.Envelope
import com.adamglin.phosphoricons.regular.Export
import com.adamglin.phosphoricons.regular.Eye
import com.adamglin.phosphoricons.regular.EyeSlash
import com.adamglin.phosphoricons.regular.FilmStrip
import com.adamglin.phosphoricons.regular.FirstAid
import com.adamglin.phosphoricons.regular.ForkKnife
import com.adamglin.phosphoricons.regular.GearSix
import com.adamglin.phosphoricons.regular.Gift
import com.adamglin.phosphoricons.regular.HandCoins
import com.adamglin.phosphoricons.regular.House
import com.adamglin.phosphoricons.regular.Keyboard
import com.adamglin.phosphoricons.regular.Laptop
import com.adamglin.phosphoricons.regular.ListBullets
import com.adamglin.phosphoricons.regular.LockKey
import com.adamglin.phosphoricons.regular.MagnifyingGlass
import com.adamglin.phosphoricons.regular.Microphone
import com.adamglin.phosphoricons.regular.Money
import com.adamglin.phosphoricons.regular.PencilSimple
import com.adamglin.phosphoricons.regular.Percent
import com.adamglin.phosphoricons.regular.PiggyBank
import com.adamglin.phosphoricons.regular.Plus
import com.adamglin.phosphoricons.regular.PlusCircle
import com.adamglin.phosphoricons.regular.Receipt
import com.adamglin.phosphoricons.regular.Repeat
import com.adamglin.phosphoricons.regular.Scales
import com.adamglin.phosphoricons.regular.ShoppingBag
import com.adamglin.phosphoricons.regular.Sliders
import com.adamglin.phosphoricons.regular.Sparkle
import com.adamglin.phosphoricons.regular.SquaresFour
import com.adamglin.phosphoricons.regular.Train
import com.adamglin.phosphoricons.regular.Trash
import com.adamglin.phosphoricons.regular.TrendUp
import com.adamglin.phosphoricons.regular.Trophy
import com.adamglin.phosphoricons.regular.User
import com.adamglin.phosphoricons.regular.Users
import com.adamglin.phosphoricons.regular.Wallet
import com.adamglin.phosphoricons.regular.X

object FolioIcons {
    val Ledger: ImageVector = PhosphorIcons.Regular.ListBullets
    val Assets: ImageVector = PhosphorIcons.Regular.Wallet
    val Analytics: ImageVector = PhosphorIcons.Regular.ChartBar
    val Profile: ImageVector = PhosphorIcons.Regular.User
    val Calendar: ImageVector = PhosphorIcons.Regular.CalendarBlank
    val Plus: ImageVector = PhosphorIcons.Regular.Plus
    val Close: ImageVector = PhosphorIcons.Regular.X
    val Check: ImageVector = PhosphorIcons.Regular.Check
    val Backspace: ImageVector = PhosphorIcons.Regular.Backspace
    val Search: ImageVector = PhosphorIcons.Regular.MagnifyingGlass
    val Eye: ImageVector = PhosphorIcons.Regular.Eye
    val EyeOff: ImageVector = PhosphorIcons.Regular.EyeSlash
    val Settings: ImageVector = PhosphorIcons.Regular.GearSix
    val ChevronLeft: ImageVector = PhosphorIcons.Regular.CaretLeft
    val ChevronRight: ImageVector = PhosphorIcons.Regular.CaretRight
    val ChevronDown: ImageVector = PhosphorIcons.Regular.CaretDown
    val ChevronUp: ImageVector = PhosphorIcons.Regular.CaretUp
    val Delete: ImageVector = PhosphorIcons.Regular.Trash
    val Edit: ImageVector = PhosphorIcons.Regular.PencilSimple
    val Lock: ImageVector = PhosphorIcons.Regular.LockKey
    val Export: ImageVector = PhosphorIcons.Regular.Export
    val Import: ImageVector = PhosphorIcons.Regular.DownloadSimple
    val Refund: ImageVector = PhosphorIcons.Regular.ArrowUUpLeft
    val Transfer: ImageVector = PhosphorIcons.Regular.ArrowsLeftRight
    val Swap: ImageVector = PhosphorIcons.Regular.ArrowsDownUp
    val Sliders: ImageVector = PhosphorIcons.Regular.Sliders
    val CheckCircle: ImageVector = PhosphorIcons.Regular.CheckCircle
    val Microphone: ImageVector = PhosphorIcons.Regular.Microphone
    val Keyboard: ImageVector = PhosphorIcons.Regular.Keyboard
    val Sparkle: ImageVector = PhosphorIcons.Regular.Sparkle
    val Grid: ImageVector = PhosphorIcons.Regular.SquaresFour
    val CreditCard: ImageVector = PhosphorIcons.Regular.CreditCard
    val Bank: ImageVector = PhosphorIcons.Regular.Bank

    fun forKey(key: String): ImageVector = when (key) {
        "bank" -> PhosphorIcons.Regular.Bank
        "chat_circle" -> PhosphorIcons.Regular.ChatCircle
        "wallet" -> PhosphorIcons.Regular.Wallet
        "money" -> PhosphorIcons.Regular.Money
        "credit_card" -> PhosphorIcons.Regular.CreditCard
        "sparkle" -> PhosphorIcons.Regular.Sparkle
        "piggy_bank" -> PhosphorIcons.Regular.PiggyBank
        "trend_up" -> PhosphorIcons.Regular.TrendUp
        "receipt" -> PhosphorIcons.Regular.Receipt
        "hand_coins" -> PhosphorIcons.Regular.HandCoins
        "arrows_left_right" -> PhosphorIcons.Regular.ArrowsLeftRight
        "fork_knife" -> PhosphorIcons.Regular.ForkKnife
        "basket" -> PhosphorIcons.Regular.Basket
        "train" -> PhosphorIcons.Regular.Train
        "shopping_bag" -> PhosphorIcons.Regular.ShoppingBag
        "house" -> PhosphorIcons.Regular.House
        "film_strip" -> PhosphorIcons.Regular.FilmStrip
        "device_mobile" -> PhosphorIcons.Regular.DeviceMobile
        "first_aid" -> PhosphorIcons.Regular.FirstAid
        "gift" -> PhosphorIcons.Regular.Gift
        "book_open" -> PhosphorIcons.Regular.BookOpen
        "repeat" -> PhosphorIcons.Regular.Repeat
        "airplane" -> PhosphorIcons.Regular.Airplane
        "percent" -> PhosphorIcons.Regular.Percent
        "dots_three" -> PhosphorIcons.Regular.DotsThree
        "briefcase" -> PhosphorIcons.Regular.Briefcase
        "trophy" -> PhosphorIcons.Regular.Trophy
        "chart_line_up" -> PhosphorIcons.Regular.ChartLineUp
        "laptop" -> PhosphorIcons.Regular.Laptop
        "envelope" -> PhosphorIcons.Regular.Envelope
        "plus_circle" -> PhosphorIcons.Regular.PlusCircle
        "scales" -> PhosphorIcons.Regular.Scales
        "sliders" -> PhosphorIcons.Regular.Sliders
        "arrow_u_up_left" -> PhosphorIcons.Regular.ArrowUUpLeft
        "check_circle" -> PhosphorIcons.Regular.CheckCircle
        "users" -> PhosphorIcons.Regular.Users
        else -> PhosphorIcons.Regular.Wallet
    }
}
