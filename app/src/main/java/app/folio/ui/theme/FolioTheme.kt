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
    val warning: Color,
    val warningSoft: Color,
    val danger: Color,
    val isDark: Boolean,
) {
    fun categoryColor(iconKey: String): Color {
        val (light, dark) = when (iconKey) {
            "fork_knife" -> 0xFFFF8F6B to 0xFFFFA489
            "train", "airplane" -> 0xFF3D9BFF to 0xFF78B8FF
            "shopping_bag", "gift" -> 0xFFF36FA3 to 0xFFFF92BA
            "house" -> 0xFF8C7BFF to 0xFFA99CFF
            "film_strip", "repeat" -> 0xFFB65CF0 to 0xFFCB84FF
            "first_aid" -> 0xFFF0566A to 0xFFFF7A8A
            "book_open" -> 0xFF2BBBD1 to 0xFF5CD6E8
            "device_mobile" -> 0xFF5E8BFF to 0xFF8CAAFF
            "basket" -> 0xFFF2B33D to 0xFFFFCB66
            "briefcase", "trophy", "chart_line_up", "laptop", "envelope", "plus_circle" -> 0xFF16B98A to 0xFF4AD9AE
            else -> 0xFF8696AB to 0xFFA5B4C6
        }
        return Color(if (isDark) dark else light)
    }
}

val LightFolioColors = FolioColors(
    canvas = Color(0xFFF5F9FD), surface = Color(0xFFFFFFFF), surfaceSubtle = Color(0xFFEBF2FA),
    surfaceElevated = Color(0xFFFFFFFF), border = Color(0xFFE3ECF6), borderStrong = Color(0xFFC5D3E3),
    inkPrimary = Color(0xFF142233), inkSecondary = Color(0xFF5B6B7F), inkTertiary = Color(0xFF93A2B5),
    accent = Color(0xFF2F8CFF), accentSoft = Color(0xFFDCEBFF), onAccent = Color(0xFFFFFFFF),
    onAccentSoft = Color(0xFF0A3A78), secondary = Color(0xFF27B5D6), secondarySoft = Color(0xFFD8F4FA),
    heroStart = Color(0xFF4BA3FF), heroMid = Color(0xFF2F8CFF), heroEnd = Color(0xFF3BC4E0),
    expense = Color(0xFFF0566A), expenseSoft = Color(0xFFFDECEF), income = Color(0xFF16B98A),
    incomeSoft = Color(0xFFE5F8F2), transfer = Color(0xFF7A8CFF), warning = Color(0xFFE69D2E),
    warningSoft = Color(0xFFFFF5E5), danger = Color(0xFFE5484D), isDark = false,
)

val DarkFolioColors = FolioColors(
    canvas = Color(0xFF0D141C), surface = Color(0xFF151F2A), surfaceSubtle = Color(0xFF1D2A38),
    surfaceElevated = Color(0xFF223244), border = Color(0xFF243445), borderStrong = Color(0xFF3A4C60),
    inkPrimary = Color(0xFFE8EFF7), inkSecondary = Color(0xFF9DB0C5), inkTertiary = Color(0xFF6B7F95),
    accent = Color(0xFF6DB3FF), accentSoft = Color(0xFF17365E), onAccent = Color(0xFF06284F),
    onAccentSoft = Color(0xFFD4E6FF), secondary = Color(0xFF5CD0E8), secondarySoft = Color(0xFF12404B),
    heroStart = Color(0xFF1F4F8F), heroMid = Color(0xFF1B6FA8), heroEnd = Color(0xFF178A9E),
    expense = Color(0xFFFF7A8A), expenseSoft = Color(0xFF331C23), income = Color(0xFF4AD9AE),
    incomeSoft = Color(0xFF13332C), transfer = Color(0xFF9AA8FF), warning = Color(0xFFFFCB66),
    warningSoft = Color(0xFF332916), danger = Color(0xFFFF8A8F), isDark = true,
)

val LocalFolioColors = staticCompositionLocalOf { LightFolioColors }
val LocalPrivacyMode = staticCompositionLocalOf { false }
val FolioTabularFeatures = "tnum"

private fun ts(
    size: TextUnit, line: TextUnit, weight: FontWeight = FontWeight.Normal,
    spacing: TextUnit = TextUnit.Unspecified, tabular: Boolean = false,
) = TextStyle(
    fontFamily = FontFamily.SansSerif, fontWeight = weight, fontSize = size, lineHeight = line,
    letterSpacing = spacing, fontFeatureSettings = if (tabular) FolioTabularFeatures else null,
)

private val FolioTypography = Typography(
    displaySmall = ts(40.sp, 48.sp, FontWeight.SemiBold, (-0.5).sp, tabular = true),
    headlineMedium = ts(24.sp, 32.sp, FontWeight.SemiBold, (-0.3).sp, tabular = true),
    headlineSmall = ts(22.sp, 28.sp, FontWeight.SemiBold, (-0.2).sp),
    titleMedium = ts(17.sp, 24.sp, FontWeight.Medium),
    titleSmall = ts(15.sp, 22.sp, FontWeight.Medium),
    bodyLarge = ts(15.sp, 22.sp),
    bodyMedium = ts(13.5.sp, 20.sp),
    labelMedium = ts(13.sp, 18.sp, FontWeight.Medium),
    labelSmall = ts(11.sp, 16.sp),
)

@Composable
fun FolioTheme(themeMode: ThemeMode = ThemeMode.SYSTEM, privacyMode: Boolean = false, content: @Composable () -> Unit) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val p = if (dark) DarkFolioColors else LightFolioColors
    val m3Scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = p.accent, onPrimary = p.onAccent, primaryContainer = p.accentSoft, onPrimaryContainer = p.onAccentSoft,
        secondary = p.secondary, secondaryContainer = p.secondarySoft, background = p.canvas, onBackground = p.inkPrimary,
        surface = p.surface, onSurface = p.inkPrimary, surfaceVariant = p.surfaceSubtle, onSurfaceVariant = p.inkSecondary,
        outline = p.borderStrong, outlineVariant = p.border, error = p.danger,
    )
    CompositionLocalProvider(LocalFolioColors provides p, LocalPrivacyMode provides privacyMode) {
        MaterialTheme(colorScheme = m3Scheme, typography = FolioTypography, content = content)
    }
}
