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
import androidx.compose.ui.unit.sp
import app.folio.data.prefs.ThemeMode

@Immutable
data class FolioColors(
    val canvas: Color,
    val surface: Color,
    val surfaceSubtle: Color,
    val surfaceElevated: Color,
    val border: Color,
    val borderStrong: Color,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val inkTertiary: Color,
    val accent: Color,
    val accentSoft: Color,
    val onAccent: Color,
    val onAccentSoft: Color,
    val secondary: Color,
    val secondarySoft: Color,
    val heroStart: Color,
    val heroMid: Color,
    val heroEnd: Color,
    val expense: Color,
    val expenseSoft: Color,
    val income: Color,
    val incomeSoft: Color,
    val transfer: Color,
    val transferSoft: Color,
    val warning: Color,
    val warningSoft: Color,
    val danger: Color,
    val dangerSoft: Color,
    val isDark: Boolean,
) {
    fun categoryColor(iconKey: String): Color = if (isDark) {
        when (iconKey) {
            "fork_knife" -> Color(0xFFFFA489)
            "train", "airplane" -> Color(0xFF78B8FF)
            "shopping_bag" -> Color(0xFFFF92BA)
            "house" -> Color(0xFFA99CFF)
            "film_strip", "repeat" -> Color(0xFFCB84FF)
            "first_aid" -> Color(0xFFFF7A8A)
            "book_open" -> Color(0xFF5CD6E8)
            "device_mobile" -> Color(0xFF8CAAFF)
            "basket" -> Color(0xFFFFCB66)
            "gift" -> Color(0xFFFF92BA)
            "briefcase", "trophy", "chart_line_up", "laptop", "envelope", "plus_circle" -> Color(0xFF4AD9AE)
            else -> Color(0xFFA5B4C6)
        }
    } else {
        when (iconKey) {
            "fork_knife" -> Color(0xFFFF8F6B)
            "train", "airplane" -> Color(0xFF3D9BFF)
            "shopping_bag" -> Color(0xFFF36FA3)
            "house" -> Color(0xFF8C7BFF)
            "film_strip", "repeat" -> Color(0xFFB65CF0)
            "first_aid" -> Color(0xFFF0566A)
            "book_open" -> Color(0xFF2BBBD1)
            "device_mobile" -> Color(0xFF5E8BFF)
            "basket" -> Color(0xFFF2B33D)
            "gift" -> Color(0xFFF36FA3)
            "briefcase", "trophy", "chart_line_up", "laptop", "envelope", "plus_circle" -> Color(0xFF16B98A)
            else -> Color(0xFF8696AB)
        }
    }

    fun categorySoftBg(iconKey: String): Color =
        categoryColor(iconKey).copy(alpha = if (isDark) 0.22f else 0.14f)
}

val LightFolioColors = FolioColors(
    canvas = Color(0xFFF5F9FD),
    surface = Color(0xFFFFFFFF),
    surfaceSubtle = Color(0xFFEBF2FA),
    surfaceElevated = Color(0xFFFFFFFF),
    border = Color(0xFFE3ECF6),
    borderStrong = Color(0xFFC5D3E3),
    inkPrimary = Color(0xFF142233),
    inkSecondary = Color(0xFF5B6B7F),
    inkTertiary = Color(0xFF93A2B5),
    accent = Color(0xFF2F8CFF),
    accentSoft = Color(0xFFDCEBFF),
    onAccent = Color(0xFFFFFFFF),
    onAccentSoft = Color(0xFF0A3A78),
    secondary = Color(0xFF27B5D6),
    secondarySoft = Color(0xFFD8F4FA),
    heroStart = Color(0xFF4BA3FF),
    heroMid = Color(0xFF2F8CFF),
    heroEnd = Color(0xFF3BC4E0),
    expense = Color(0xFFF0566A),
    expenseSoft = Color(0xFFFDECEF),
    income = Color(0xFF16B98A),
    incomeSoft = Color(0xFFE5F8F2),
    transfer = Color(0xFF7A8CFF),
    transferSoft = Color(0xFFEDF0FF),
    warning = Color(0xFFE69D2E),
    warningSoft = Color(0xFFFFF5E5),
    danger = Color(0xFFE5484D),
    dangerSoft = Color(0xFFFCEAEB),
    isDark = false,
)

val DarkFolioColors = FolioColors(
    canvas = Color(0xFF0D141C),
    surface = Color(0xFF151F2A),
    surfaceSubtle = Color(0xFF1D2A38),
    surfaceElevated = Color(0xFF223244),
    border = Color(0xFF243445),
    borderStrong = Color(0xFF3A4C60),
    inkPrimary = Color(0xFFE8EFF7),
    inkSecondary = Color(0xFF9DB0C5),
    inkTertiary = Color(0xFF6B7F95),
    accent = Color(0xFF6DB3FF),
    accentSoft = Color(0xFF17365E),
    onAccent = Color(0xFF06284F),
    onAccentSoft = Color(0xFFD4E6FF),
    secondary = Color(0xFF5CD0E8),
    secondarySoft = Color(0xFF12404B),
    heroStart = Color(0xFF1F4F8F),
    heroMid = Color(0xFF1B6FA8),
    heroEnd = Color(0xFF178A9E),
    expense = Color(0xFFFF7A8A),
    expenseSoft = Color(0xFF331C23),
    income = Color(0xFF4AD9AE),
    incomeSoft = Color(0xFF13332C),
    transfer = Color(0xFF9AA8FF),
    transferSoft = Color(0xFF1E2440),
    warning = Color(0xFFFFCB66),
    warningSoft = Color(0xFF332916),
    danger = Color(0xFFFF8A8F),
    dangerSoft = Color(0xFF361C20),
    isDark = true,
)

val LocalFolioColors = staticCompositionLocalOf { LightFolioColors }
val LocalPrivacyMode = staticCompositionLocalOf { false }

val FolioTabularFeatures = "tnum"

private val FolioTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 40.sp,
        lineHeight = 48.sp,
        letterSpacing = (-0.5).sp,
        fontFeatureSettings = FolioTabularFeatures,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.3).sp,
        fontFeatureSettings = FolioTabularFeatures,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 17.sp,
        lineHeight = 24.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 20.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 16.sp,
    ),
)

@Composable
fun FolioTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    privacyMode: Boolean = false,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val palette = if (dark) DarkFolioColors else LightFolioColors
    val m3Scheme = if (dark) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            primaryContainer = palette.accentSoft,
            onPrimaryContainer = palette.onAccentSoft,
            secondary = palette.secondary,
            secondaryContainer = palette.secondarySoft,
            background = palette.canvas,
            onBackground = palette.inkPrimary,
            surface = palette.surface,
            onSurface = palette.inkPrimary,
            surfaceVariant = palette.surfaceSubtle,
            onSurfaceVariant = palette.inkSecondary,
            outline = palette.borderStrong,
            outlineVariant = palette.border,
            error = palette.danger,
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            primaryContainer = palette.accentSoft,
            onPrimaryContainer = palette.onAccentSoft,
            secondary = palette.secondary,
            secondaryContainer = palette.secondarySoft,
            background = palette.canvas,
            onBackground = palette.inkPrimary,
            surface = palette.surface,
            onSurface = palette.inkPrimary,
            surfaceVariant = palette.surfaceSubtle,
            onSurfaceVariant = palette.inkSecondary,
            outline = palette.borderStrong,
            outlineVariant = palette.border,
            error = palette.danger,
        )
    }

    CompositionLocalProvider(
        LocalFolioColors provides palette,
        LocalPrivacyMode provides privacyMode,
    ) {
        MaterialTheme(
            colorScheme = m3Scheme,
            typography = FolioTypography,
            content = content,
        )
    }
}
