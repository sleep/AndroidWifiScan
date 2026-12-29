package dev.wifiscan.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import dev.wifiscan.app.R

private val Day = lightColorScheme(
    background = Color(0xFFE9F0F3),
    surface = Color(0xFFE9F0F3),
    surfaceContainer = Color(0xFFDCE6EB),
    surfaceContainerHigh = Color(0xFFF6FAFB),
    surfaceContainerHighest = Color(0xFFD0DDE3),
    onBackground = Color(0xFF172640),
    onSurface = Color(0xFF172640),
    onSurfaceVariant = Color(0xFF46566B),
    primary = Color(0xFF0F5B78),
    onPrimary = Color.White,
    secondary = Color(0xFF172640),
    secondaryContainer = Color(0xFF9CCADC),
    onSecondaryContainer = Color(0xFF172640),
    tertiary = Color(0xFF955A00),
    error = Color(0xFFA8321C),
    outline = Color(0xFF6A7B8C),
    outlineVariant = Color(0xFFBCCAD2),
)

private val Night = darkColorScheme(
    background = Color(0xFF101C30),
    surface = Color(0xFF101C30),
    surfaceContainer = Color(0xFF18273F),
    surfaceContainerHigh = Color(0xFF20314C),
    surfaceContainerHighest = Color(0xFF2A3C58),
    onBackground = Color(0xFFE7EFF4),
    onSurface = Color(0xFFE7EFF4),
    onSurfaceVariant = Color(0xFFA9B9C9),
    primary = Color(0xFF84C8E2),
    onPrimary = Color(0xFF0B2434),
    secondary = Color(0xFFE7EFF4),
    secondaryContainer = Color(0xFF1F5570),
    onSecondaryContainer = Color(0xFFE7EFF4),
    tertiary = Color(0xFFF3B649),
    error = Color(0xFFFF9C84),
    outline = Color(0xFF7D8FA3),
    outlineVariant = Color(0xFF33455F),
)

private val Barlow = FontFamily(
    Font(R.font.barlow_semi_condensed_medium, FontWeight.Medium),
    Font(R.font.barlow_semi_condensed_semibold, FontWeight.SemiBold),
)

private fun style(size: TextUnit, line: TextUnit, weight: FontWeight = FontWeight.Medium) =
    TextStyle(fontFamily = Barlow, fontSize = size, lineHeight = line, fontWeight = weight)

private val Type = Typography(
    displayLarge = style(104.sp, 96.sp, FontWeight.SemiBold),
    displayMedium = style(56.sp, 56.sp, FontWeight.SemiBold),
    headlineMedium = style(30.sp, 34.sp, FontWeight.SemiBold),
    headlineSmall = style(24.sp, 28.sp, FontWeight.SemiBold),
    titleLarge = style(22.sp, 26.sp, FontWeight.SemiBold),
    titleMedium = style(18.sp, 23.sp, FontWeight.SemiBold),
    bodyLarge = style(17.sp, 23.sp),
    bodyMedium = style(15.sp, 20.sp),
    bodySmall = style(14.sp, 18.sp),
    labelLarge = style(17.sp, 22.sp, FontWeight.SemiBold),
    labelMedium = style(14.sp, 18.sp),
    labelSmall = style(13.sp, 16.sp),
)

@Composable
fun WifiScanTheme(content: @Composable () -> Unit) {
    MaterialTheme(if (isSystemInDarkTheme()) Night else Day, typography = Type, content = content)
}
