package app.folio.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.data.prefs.ThemeMode

object FolioSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val screenHorizontal = 20.dp
    val sectionGap = 20.dp
    val dockBottomClearance = 116.dp
}

object FolioRadii {
    val sheet = 28.dp
    val dock = 28.dp
    val dockInner = 22.dp
    val hero = 24.dp
    val heroInner = 12.dp
    val card = 20.dp
    val cardInner = 12.dp
    val control = 14.dp
    val chip = 12.dp
    val badge = 12.dp
    val tag = 8.dp
}

@Immutable
data class FolioColors(
    val canvas: Color,
    val surface: Color,
    val surfaceSubtle: Color,
    val surfaceElevated: Color,
    val hairline: Color,
    val rimLight: Color,
    val headerGradientStart: Color,
    val headerGradientMid: Color,
    val headerGradientEnd: Color,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val inkTertiary: Color,
    val maskInk: Color,
    val accent: Color,
    val accentSoft: Color,
    val onAccent: Color,
    val onAccentSoft: Color,
    val softButtonBg: Color,
    val softButtonText: Color,
    val softSecondaryBg: Color,
    val income: Color,
    val incomeSoft: Color,
    val danger: Color,
    val dangerSoft: Color,
    val warning: Color,
    val warningSoft: Color,
    val transfer: Color,
    val transferSoft: Color,
    val immersionPillBg: Color,
    val immersionPillFg: Color,
    val isDark: Boolean,
) {
    fun categoryColor(iconKey: String): Color {
        val (light, dark) = when (iconKey) {
            "fork_knife" -> 0xFFD36C1B to 0xFFFF934A
            "train" -> 0xFF3666D5 to 0xFF4E85F5
            "shopping_bag" -> 0xFFD05990 to 0xFFF396BD
            "basket" -> 0xFF248677 to 0xFF6EC7B7
            "house" -> 0xFF905D50 to 0xFFB08277
            "film_strip" -> 0xFF9A56D4 to 0xFFC996FC
            "device_mobile" -> 0xFF3F90CC to 0xFF67C0FA
            "first_aid" -> 0xFFD55759 to 0xFFEE7C7B
            "gift" -> 0xFFB02B52 to 0xFFD25D77
            "book_open" -> 0xFF44969F to 0xFF4A9CA2
            "repeat" -> 0xFF614BCB to 0xFF8E7BF5
            "airplane" -> 0xFF007797 to 0xFF1BB1DE
            "percent" -> 0xFFA88448 to 0xFFE4BA74
            "briefcase", "trophy", "chart_line_up", "laptop", "envelope", "plus_circle", "arrow_u_up_left" -> 0xFF0D9862 to 0xFF3CCF95
            else -> 0xFF64748B to 0xFF94A3B8
        }
        return Color(if (isDark) dark else light)
    }
}

val LightFolioColors = FolioColors(
    canvas = Color(0xFFF7F8FC),
    surface = Color(0xFFFFFFFF),
    surfaceSubtle = Color(0xFFEEF2F8),
    surfaceElevated = Color(0xFFFFFFFF),
    hairline = Color(0x0E14273D),
    rimLight = Color(0x0F14273D),
    headerGradientStart = Color(0xFF0063C8),
    headerGradientMid = Color(0xFF0A68C8),
    headerGradientEnd = Color(0xFF2D7ECF),
    inkPrimary = Color(0xFF14273D),
    inkSecondary = Color(0xFF64768C),
    inkTertiary = Color(0xFF94A3B8),
    maskInk = Color(0xFF94A3B8),
    accent = Color(0xFF2563EB),
    accentSoft = Color(0xFFEEF4FF),
    onAccent = Color(0xFFFFFFFF),
    onAccentSoft = Color(0xFF2563EB),
    softButtonBg = Color(0xFFEEF4FF),
    softButtonText = Color(0xFF2563EB),
    softSecondaryBg = Color(0xFFF2F5FA),
    income = Color(0xFF0E7C42),
    incomeSoft = Color(0xFFE6F7ED),
    danger = Color(0xFFC4352B),
    dangerSoft = Color(0xFFFDEDEB),
    warning = Color(0xFFA84E05),
    warningSoft = Color(0xFFFFF4E5),
    transfer = Color(0xFF5B6AF0),
    transferSoft = Color(0xFFEEF0FE),
    immersionPillBg = Color(0xFFFFFFFF),
    immersionPillFg = Color(0xFF0A4DA2),
    isDark = false,
)

val DarkFolioColors = FolioColors(
    canvas = Color(0xFF060E1C),
    surface = Color(0xFF101D32),
    surfaceSubtle = Color(0xFF152338),
    surfaceElevated = Color(0xFF1C2D4A),
    hairline = Color(0x14FFFFFF),
    rimLight = Color(0x1FFFFFFF),
    headerGradientStart = Color(0xFF08254D),
    headerGradientMid = Color(0xFF0A1D3D),
    headerGradientEnd = Color(0xFF071429),
    inkPrimary = Color(0xFFF2F6FC),
    inkSecondary = Color(0xFF8FA3BF),
    inkTertiary = Color(0xFF637794),
    maskInk = Color(0xFF6B82A3),
    accent = Color(0xFF3B82F6),
    accentSoft = Color(0xFF172B4D),
    onAccent = Color(0xFFFFFFFF),
    onAccentSoft = Color(0xFF7BB0FF),
    softButtonBg = Color(0xFF172B4D),
    softButtonText = Color(0xFF7BB0FF),
    softSecondaryBg = Color(0xFF15243D),
    income = Color(0xFF34D399),
    incomeSoft = Color(0x2634D399),
    danger = Color(0xFFF87171),
    dangerSoft = Color(0x26F87171),
    warning = Color(0xFFFBBF24),
    warningSoft = Color(0x26FBBF24),
    transfer = Color(0xFF818CF8),
    transferSoft = Color(0x2E818CF8),
    immersionPillBg = Color(0xFF1D3557),
    immersionPillFg = Color(0xFFF2F6FC),
    isDark = true,
)

val LocalFolioColors = staticCompositionLocalOf { LightFolioColors }
val LocalPrivacyMode = staticCompositionLocalOf { false }
val FolioTabularFeatures = "tnum"

private fun ts(
    size: TextUnit,
    line: TextUnit,
    weight: FontWeight = FontWeight.Normal,
    spacing: TextUnit = TextUnit.Unspecified,
    tabular: Boolean = false,
) = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = weight,
    fontSize = size,
    lineHeight = line,
    letterSpacing = spacing,
    fontFeatureSettings = if (tabular) FolioTabularFeatures else null,
)

private val FolioTypography = Typography(
    displaySmall = ts(40.sp, 44.sp, FontWeight.Bold, (-1.0).sp, tabular = true),
    headlineMedium = ts(26.sp, 32.sp, FontWeight.Bold, (-0.5).sp, tabular = true),
    headlineSmall = ts(22.sp, 28.sp, FontWeight.SemiBold, (-0.3).sp),
    titleMedium = ts(17.sp, 22.sp, FontWeight.SemiBold, (-0.2).sp),
    titleSmall = ts(15.sp, 20.sp, FontWeight.SemiBold, (-0.2).sp),
    bodyLarge = ts(15.sp, 20.sp, FontWeight.Medium),
    bodyMedium = ts(14.sp, 20.sp, FontWeight.Normal),
    labelMedium = ts(12.5.sp, 17.sp, FontWeight.Medium),
    labelSmall = ts(11.sp, 15.sp, FontWeight.Medium),
)

@Composable
fun resolveIsDarkTheme(themeMode: ThemeMode): Boolean = when (themeMode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun FolioTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    privacyMode: Boolean = false,
    content: @Composable () -> Unit,
) {
    val dark = resolveIsDarkTheme(themeMode)
    val p = if (dark) DarkFolioColors else LightFolioColors
    val m3Scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = p.accent,
        onPrimary = p.onAccent,
        primaryContainer = p.accentSoft,
        onPrimaryContainer = p.onAccentSoft,
        secondary = p.transfer,
        secondaryContainer = p.transferSoft,
        background = p.canvas,
        onBackground = p.inkPrimary,
        surface = p.surface,
        onSurface = p.inkPrimary,
        surfaceVariant = p.surfaceSubtle,
        onSurfaceVariant = p.inkSecondary,
        outline = p.hairline,
        outlineVariant = p.hairline,
        error = p.danger,
    )
    CompositionLocalProvider(
        LocalFolioColors provides p,
        LocalPrivacyMode provides privacyMode,
    ) {
        MaterialTheme(colorScheme = m3Scheme, typography = FolioTypography, content = content)
    }
}
