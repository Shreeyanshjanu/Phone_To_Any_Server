package dev.phonecloud.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val NavyBg = Color(0xFF101A30)
val NavySurface = Color(0xFF16223D)
val NavySurfaceHigh = Color(0xFF1E2E52)
val CobaltPrimary = Color(0xFF214AE8)
val CobaltBright = Color(0xFF5D7FFF)
val MintAccent = Color(0xFF70EFBC)
val AmberWarn = Color(0xFFFFC857)
val RoseError = Color(0xFFFF6B7A)
val TextPrimary = Color(0xFFF3F6FF)
val TextSecondary = Color(0xFF9FB0D1)
val OutlineSubtle = Color(0xFF2A3B63)

private val PhoneCloudColorScheme = darkColorScheme(
    primary = CobaltBright,
    onPrimary = Color(0xFF06102A),
    primaryContainer = CobaltPrimary,
    onPrimaryContainer = Color.White,
    secondary = MintAccent,
    onSecondary = Color(0xFF07231A),
    secondaryContainer = Color(0xFF163D34),
    onSecondaryContainer = MintAccent,
    tertiary = AmberWarn,
    background = NavyBg,
    onBackground = TextPrimary,
    surface = NavySurface,
    onSurface = TextPrimary,
    surfaceVariant = NavySurfaceHigh,
    onSurfaceVariant = TextSecondary,
    outline = OutlineSubtle,
    error = RoseError,
    onError = Color(0xFF2B060B)
)

private val PhoneCloudTypography = Typography(
    headlineSmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        letterSpacing = 0.2.sp
    )
)

val MonoStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 12.5.sp,
    lineHeight = 18.sp
)

@Composable
fun PhoneCloudTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PhoneCloudColorScheme,
        typography = PhoneCloudTypography,
        content = content
    )
}
