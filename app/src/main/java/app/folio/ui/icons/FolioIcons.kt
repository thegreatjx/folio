package app.folio.ui.icons

import androidx.compose.ui.graphics.vector.ImageVector
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.Duotone
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.*
import com.adamglin.phosphoricons.duotone.*
import com.adamglin.phosphoricons.fill.*
import com.adamglin.phosphoricons.bold.*

object FolioIcons {
    private val R = PhosphorIcons.Regular
    private val D = PhosphorIcons.Duotone
    private val F = PhosphorIcons.Fill
    private val B = PhosphorIcons.Bold

    val Ledger: ImageVector = R.ListBullets
    val LedgerFill: ImageVector = F.ListBullets
    val Assets: ImageVector = R.Wallet
    val AssetsFill: ImageVector = F.Wallet
    val Analytics: ImageVector = R.ChartBar
    val AnalyticsFill: ImageVector = F.ChartBar
    val Profile: ImageVector = R.User
    val ProfileFill: ImageVector = F.User
    val Calendar: ImageVector = R.CalendarBlank
    val Plus: ImageVector = B.Plus
    val Close: ImageVector = B.X
    val Backspace: ImageVector = R.Backspace
    val Search: ImageVector = R.MagnifyingGlass
    val Eye: ImageVector = R.Eye
    val EyeOff: ImageVector = R.EyeSlash
    val ChevronLeft: ImageVector = B.CaretLeft
    val ChevronRight: ImageVector = B.CaretRight
    val ChevronDown: ImageVector = B.CaretDown
    val ChevronUp: ImageVector = B.CaretUp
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
        "credit_card" to R.CreditCard, "sparkle" to R.Sparkle, "piggy_bank" to R.PiggyBank, "trend_up" to R.TrendUp,
        "receipt" to R.Receipt, "hand_coins" to R.HandCoins, "arrows_left_right" to R.ArrowsLeftRight, "fork_knife" to R.ForkKnife,
        "basket" to R.Basket, "train" to R.Train, "shopping_bag" to R.ShoppingBag, "house" to R.House,
        "film_strip" to R.FilmStrip, "device_mobile" to R.DeviceMobile, "first_aid" to R.FirstAid, "gift" to R.Gift,
        "book_open" to R.BookOpen, "repeat" to R.Repeat, "airplane" to R.Airplane, "percent" to R.Percent,
        "dots_three" to R.DotsThree, "briefcase" to R.Briefcase, "trophy" to R.Trophy, "chart_line_up" to R.ChartLineUp,
        "laptop" to R.Laptop, "envelope" to R.Envelope, "plus_circle" to R.PlusCircle, "scales" to R.Scales,
        "sliders" to R.Sliders, "arrow_u_up_left" to R.ArrowUUpLeft, "check_circle" to R.CheckCircle, "users" to R.Users,
        "bowl_food" to R.BowlFood, "moped" to R.Moped, "coffee" to R.Coffee, "cookie" to R.Cookie,
        "carrot" to R.Carrot, "beer_stein" to R.BeerStein, "bus" to R.Bus, "taxi" to R.Taxi,
        "gas_pump" to R.GasPump, "bicycle" to R.Bicycle, "train_simple" to R.TrainSimple, "tshirt" to R.TShirt,
        "headphones" to R.Headphones, "armchair" to R.Armchair, "broom" to R.Broom, "storefront" to R.Storefront,
        "paw_print" to R.PawPrint, "scissors" to R.Scissors, "key" to R.Key, "lightning" to R.Lightning,
        "wrench" to R.Wrench, "game_controller" to R.GameController, "popcorn" to R.Popcorn, "barbell" to R.Barbell,
        "confetti" to R.Confetti, "phone" to R.Phone, "wifi_high" to R.WifiHigh, "stethoscope" to R.Stethoscope,
        "pill" to R.Pill, "heartbeat" to R.Heartbeat, "envelope_open" to R.EnvelopeOpen, "hand_heart" to R.HandHeart,
        "books" to R.Books, "graduation_cap" to R.GraduationCap, "play_circle" to R.PlayCircle, "cloud" to R.Cloud,
        "ticket" to R.Ticket, "bed" to R.Bed, "compass" to R.Compass, "coins" to R.Coins,
        "medal" to R.Medal, "crown" to R.Crown, "code" to R.Code, "tag" to R.Tag,
    )

    private val duotoneKeyMap: Map<String, ImageVector> = mapOf(
        "bank" to D.Bank, "chat_circle" to D.ChatCircle, "wallet" to D.Wallet, "money" to D.Money,
        "credit_card" to D.CreditCard, "sparkle" to D.Sparkle, "piggy_bank" to D.PiggyBank, "trend_up" to D.TrendUp,
        "receipt" to D.Receipt, "hand_coins" to D.HandCoins, "arrows_left_right" to D.ArrowsLeftRight, "fork_knife" to D.ForkKnife,
        "basket" to D.Basket, "train" to D.Train, "shopping_bag" to D.ShoppingBag, "house" to D.House,
        "film_strip" to D.FilmStrip, "device_mobile" to D.DeviceMobile, "first_aid" to D.FirstAid, "gift" to D.Gift,
        "book_open" to D.BookOpen, "repeat" to D.Repeat, "airplane" to D.Airplane, "percent" to D.Percent,
        "dots_three" to D.DotsThree, "briefcase" to D.Briefcase, "trophy" to D.Trophy, "chart_line_up" to D.ChartLineUp,
        "laptop" to D.Laptop, "envelope" to D.Envelope, "plus_circle" to D.PlusCircle, "scales" to D.Scales,
        "sliders" to D.Sliders, "arrow_u_up_left" to D.ArrowUUpLeft, "check_circle" to D.CheckCircle, "users" to D.Users,
        "bowl_food" to D.BowlFood, "moped" to D.Moped, "coffee" to D.Coffee, "cookie" to D.Cookie,
        "carrot" to D.Carrot, "beer_stein" to D.BeerStein, "bus" to D.Bus, "taxi" to D.Taxi,
        "gas_pump" to D.GasPump, "bicycle" to D.Bicycle, "train_simple" to D.TrainSimple, "tshirt" to D.TShirt,
        "headphones" to D.Headphones, "armchair" to D.Armchair, "broom" to D.Broom, "storefront" to D.Storefront,
        "paw_print" to D.PawPrint, "scissors" to D.Scissors, "key" to D.Key, "lightning" to D.Lightning,
        "wrench" to D.Wrench, "game_controller" to D.GameController, "popcorn" to D.Popcorn, "barbell" to D.Barbell,
        "confetti" to D.Confetti, "phone" to D.Phone, "wifi_high" to D.WifiHigh, "stethoscope" to D.Stethoscope,
        "pill" to D.Pill, "heartbeat" to D.Heartbeat, "envelope_open" to D.EnvelopeOpen, "hand_heart" to D.HandHeart,
        "books" to D.Books, "graduation_cap" to D.GraduationCap, "play_circle" to D.PlayCircle, "cloud" to D.Cloud,
        "ticket" to D.Ticket, "bed" to D.Bed, "compass" to D.Compass, "coins" to D.Coins,
        "medal" to D.Medal, "crown" to D.Crown, "code" to D.Code, "tag" to D.Tag,
    )

    private val fillKeyMap: Map<String, ImageVector> = mapOf(
        "bank" to F.Bank, "chat_circle" to F.ChatCircle, "wallet" to F.Wallet, "money" to F.Money,
        "credit_card" to F.CreditCard, "sparkle" to F.Sparkle, "piggy_bank" to F.PiggyBank, "trend_up" to F.TrendUp,
        "receipt" to F.Receipt, "hand_coins" to F.HandCoins, "arrows_left_right" to F.ArrowsLeftRight, "fork_knife" to F.ForkKnife,
        "basket" to F.Basket, "train" to F.Train, "shopping_bag" to F.ShoppingBag, "house" to F.House,
        "film_strip" to F.FilmStrip, "device_mobile" to F.DeviceMobile, "first_aid" to F.FirstAid, "gift" to F.Gift,
        "book_open" to F.BookOpen, "repeat" to F.Repeat, "airplane" to F.Airplane, "percent" to F.Percent,
        "dots_three" to F.DotsThree, "briefcase" to F.Briefcase, "trophy" to F.Trophy, "chart_line_up" to F.ChartLineUp,
        "laptop" to F.Laptop, "envelope" to F.Envelope, "plus_circle" to F.PlusCircle, "scales" to F.Scales,
        "sliders" to F.Sliders, "arrow_u_up_left" to F.ArrowUUpLeft, "check_circle" to F.CheckCircle, "users" to F.Users,
        "bowl_food" to F.BowlFood, "moped" to F.Moped, "coffee" to F.Coffee, "cookie" to F.Cookie,
        "carrot" to F.Carrot, "beer_stein" to F.BeerStein, "bus" to F.Bus, "taxi" to F.Taxi,
        "gas_pump" to F.GasPump, "bicycle" to F.Bicycle, "train_simple" to F.TrainSimple, "tshirt" to F.TShirt,
        "headphones" to F.Headphones, "armchair" to F.Armchair, "broom" to F.Broom, "storefront" to F.Storefront,
        "paw_print" to F.PawPrint, "scissors" to F.Scissors, "key" to F.Key, "lightning" to F.Lightning,
        "wrench" to F.Wrench, "game_controller" to F.GameController, "popcorn" to F.Popcorn, "barbell" to F.Barbell,
        "confetti" to F.Confetti, "phone" to F.Phone, "wifi_high" to F.WifiHigh, "stethoscope" to F.Stethoscope,
        "pill" to F.Pill, "heartbeat" to F.Heartbeat, "envelope_open" to F.EnvelopeOpen, "hand_heart" to F.HandHeart,
        "books" to F.Books, "graduation_cap" to F.GraduationCap, "play_circle" to F.PlayCircle, "cloud" to F.Cloud,
        "ticket" to F.Ticket, "bed" to F.Bed, "compass" to F.Compass, "coins" to F.Coins,
        "medal" to F.Medal, "crown" to F.Crown, "code" to F.Code, "tag" to F.Tag,
    )

    fun forKey(key: String): ImageVector = keyMap[key] ?: R.Wallet

    fun forKeyDuotone(key: String): ImageVector = duotoneKeyMap[key] ?: D.Wallet

    fun forKeyFill(key: String): ImageVector = fillKeyMap[key] ?: F.Wallet
}
