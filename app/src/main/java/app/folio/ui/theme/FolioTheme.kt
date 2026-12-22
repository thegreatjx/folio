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
    val inkPrimary: Color,
    val inkSecondary: Color,
    val inkTertiary: Color,
    val accent: Color,
    val accentSoft: Color,
    val onAccent: Color,
    val onAccentSoft: Color,
    val income: Color,
    val incomeSoft: Color,
    val danger: Color,
    val dangerSoft: Color,
    val warning: Color,
    val warningSoft: Color,
    val transfer: Color,
    val transferSoft: Color,
    val isDark: Boolean,
) {
    fun categoryColor(iconKey: String): Color {
        val (light, dark) = when (iconKey) {
            "fork_knife" -> 0xFFEA580C to 0xFFFB923C
            "train", "airplane" -> 0xFF2563EB to 0xFF60A5FA
            "shopping_bag", "gift" -> 0xFFDB2777 to 0xFFF472B6
            "house" -> 0xFF7C3AED to 0xFFA78BFA
            "film_strip", "repeat" -> 0xFF9333EA to 0xFFC084FC
            "first_aid" -> 0xFFE11D48 to 0xFFFB7185
            "book_open" -> 0xFF0891B2 to 0xFF22D3EE
            "device_mobile" -> 0xFF4F46E5 to 0xFF818CF8
            "basket" -> 0xFFD97706 to 0xFFFBBF24
            "briefcase", "trophy", "chart_line_up", "laptop", "envelope", "plus_circle" -> 0xFF059669 to 0xFF34D399
            else -> 0xFF64748B to 0xFF94A3B8
        }
        return Color(if (isDark) dark else light)
    }
}

val LightFolioColors = FolioColors(
    canvas = Color(0xFFF5F5F7),
    surface = Color(0xFFFFFFFF),
    surfaceSubtle = Color(0xFFECEEF2),
    surfaceElevated = Color(0xFFFFFFFF),
    hairline = Color(0x0F000000),
    inkPrimary = Color(0xFF1C1C1E),
    inkSecondary = Color(0xFF6E6E73),
    inkTertiary = Color(0xFF98989F),
    accent = Color(0xFF007AFF),
    accentSoft = Color(0x1F007AFF),
    onAccent = Color(0xFFFFFFFF),
    onAccentSoft = Color(0xFF0055B8),
    income = Color(0xFF10B981),
    incomeSoft = Color(0x1F10B981),
    danger = Color(0xFFE11D48),
    dangerSoft = Color(0x1CE11D48),
    warning = Color(0xFFD97706),
    warningSoft = Color(0x1FD97706),
    transfer = Color(0xFF6366F1),
    transferSoft = Color(0x1F6366F1),
    isDark = false,
)

val DarkFolioColors = FolioColors(
    canvas = Color(0xFF090A0F),
    surface = Color(0xFF14161D),
    surfaceSubtle = Color(0xFF1E212B),
    surfaceElevated = Color(0xFF1C1F28),
    hairline = Color(0x17FFFFFF),
    inkPrimary = Color(0xFFF5F5F7),
    inkSecondary = Color(0xFF9CA3AF),
    inkTertiary = Color(0xFF6B7280),
    accent = Color(0xFF3B82F6),
    accentSoft = Color(0x2E3B82F6),
    onAccent = Color(0xFFFFFFFF),
    onAccentSoft = Color(0xFF93C5FD),
    income = Color(0xFF22C55E),
    incomeSoft = Color(0x2622C55E),
    danger = Color(0xFFF43F5E),
    dangerSoft = Color(0x26F43F5E),
    warning = Color(0xFFF59E0B),
    warningSoft = Color(0x26F59E0B),
    transfer = Color(0xFF818CF8),
    transferSoft = Color(0x26818CF8),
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
