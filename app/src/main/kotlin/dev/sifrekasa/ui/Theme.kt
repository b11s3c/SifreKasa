package dev.sifrekasa.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

@Immutable
data class SifreKasaExtendedColors(
    val gold: Color,
    val onGold: Color,
    val goldContainer: Color,
    val onGoldContainer: Color,
    val success: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val cardBorder: Color,
    val heroTop: Color,
    val heroBottom: Color,
)

private val LightExtendedColors = SifreKasaExtendedColors(
    gold = Color(0xFFB37D16),
    onGold = Color(0xFFFFFFFF),
    goldContainer = Color(0xFFFAF0D7),
    onGoldContainer = Color(0xFF422C00),
    success = Color(0xFF15803D),
    successContainer = Color(0xFFDCFCE7),
    onSuccessContainer = Color(0xFF14532D),
    warning = Color(0xFFB45309),
    warningContainer = Color(0xFFFEF3C7),
    onWarningContainer = Color(0xFF78350F),
    cardBorder = Color(0xFFE2E8F0),
    heroTop = Color(0xFFE3ECF8),
    heroBottom = Color(0xFFF3F5F9),
)

private val DarkExtendedColors = SifreKasaExtendedColors(
    gold = Color(0xFFE5B552),
    onGold = Color(0xFF2B1E00),
    goldContainer = Color(0xFF33260C),
    onGoldContainer = Color(0xFFFCE4AE),
    success = Color(0xFF4ADE80),
    successContainer = Color(0xFF0F2E1D),
    onSuccessContainer = Color(0xFFBBF7D0),
    warning = Color(0xFFFBBF24),
    warningContainer = Color(0xFF362409),
    onWarningContainer = Color(0xFFFDE68A),
    cardBorder = Color(0xFF22334F),
    heroTop = Color(0xFF152540),
    heroBottom = Color(0xFF0B1220),
)

val LocalSifreKasaColors = staticCompositionLocalOf { LightExtendedColors }

object SifreKasaTokens {
    val colors: SifreKasaExtendedColors
        @Composable get() = LocalSifreKasaColors.current
}

private val SifreKasaLightColorScheme = lightColorScheme(
    primary = Color(0xFF1B365D),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD8E6FA),
    onPrimaryContainer = Color(0xFF0B1F3B),
    secondary = Color(0xFF435B78),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE4ECF5),
    onSecondaryContainer = Color(0xFF142840),
    tertiary = Color(0xFFB37D16),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFAF0D7),
    onTertiaryContainer = Color(0xFF3E2900),
    background = Color(0xFFF3F5F9),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFF3F5F9),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE7EDF5),
    onSurfaceVariant = Color(0xFF475569),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFAFBFD),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFEDF1F7),
    surfaceContainerHighest = Color(0xFFE2E8F0),
    outline = Color(0xFFCBD5E1),
    outlineVariant = Color(0xFFE2E8F0),
    error = Color(0xFFC81E1E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D),
)

private val SifreKasaDarkColorScheme = darkColorScheme(
    primary = Color(0xFF7EB4FF),
    onPrimary = Color(0xFF081F3D),
    primaryContainer = Color(0xFF1A355B),
    onPrimaryContainer = Color(0xFFD8E8FF),
    secondary = Color(0xFF9DB5D1),
    onSecondary = Color(0xFF12263D),
    secondaryContainer = Color(0xFF1C2E47),
    onSecondaryContainer = Color(0xFFD7E5F5),
    tertiary = Color(0xFFE5B552),
    onTertiary = Color(0xFF2B1E00),
    tertiaryContainer = Color(0xFF33260C),
    onTertiaryContainer = Color(0xFFFCE4AE),
    background = Color(0xFF0B1220),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF0B1220),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF182438),
    onSurfaceVariant = Color(0xFF94A3B8),
    surfaceContainerLowest = Color(0xFF080E1A),
    surfaceContainerLow = Color(0xFF10192B),
    surfaceContainer = Color(0xFF142034),
    surfaceContainerHigh = Color(0xFF1B2A42),
    surfaceContainerHighest = Color(0xFF233552),
    outline = Color(0xFF334766),
    outlineVariant = Color(0xFF1F2F49),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF4C161C),
    onErrorContainer = Color(0xFFFECACA),
)

private val SifreKasaTypography = Typography(
    displaySmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.3).sp,
    ),
    headlineSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.15).sp,
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp,
    ),
    titleSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.35.sp,
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.1.sp,
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.15.sp,
    ),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 12.5.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.2.sp,
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.3.sp,
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.35.sp,
    ),
)

private val SifreKasaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun SifreKasaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) SifreKasaDarkColorScheme else SifreKasaLightColorScheme
    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(LocalSifreKasaColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = SifreKasaTypography,
            shapes = SifreKasaShapes,
            content = content,
        )
    }
}
