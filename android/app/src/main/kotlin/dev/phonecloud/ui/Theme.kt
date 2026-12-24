package dev.phonecloud.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Brand accents (same in both themes)
val CobaltPrimary = Color(0xFF214AE8)
val CobaltBright = Color(0xFF5D7FFF)
val MintAccent = Color(0xFF70EFBC)
val AmberWarn = Color(0xFFFFC857)
val RoseError = Color(0xFFFF6B7A)

// Surface/text roles resolve from the active (light or dark) scheme
val NavyBg: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.background
val NavySurface: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surface
val NavySurfaceHigh: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surfaceVariant
val TextPrimary: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onBackground
val TextSecondary: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onSurfaceVariant
val OutlineSubtle: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.outline

val ConsoleBg: Color @Composable @ReadOnlyComposable get() =
    if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFF0A1120) else Color(0xFFE8ECF6)

private val PhoneCloudLightScheme = lightColorScheme(
    primary = CobaltPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE3FF),
    onPrimaryContainer = Color(0xFF0A1A5C),
    secondary = Color(0xFF0F8A5F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCDF5E3),
    onSecondaryContainer = Color(0xFF053A27),
    tertiary = Color(0xFFB7791F),
    background = Color(0xFFF4F6FB),
    onBackground = Color(0xFF0E1628),
    surface = Color.White,
    onSurface = Color(0xFF0E1628),
    surfaceVariant = Color(0xFFE8ECF6),
    onSurfaceVariant = Color(0xFF4A5876),
    outline = Color(0xFFCBD3E4),
    error = Color(0xFFC62839),
    onError = Color.White
)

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
    background = Color(0xFF101A30),
    onBackground = Color(0xFFF3F6FF),
    surface = Color(0xFF16223D),
    onSurface = Color(0xFFF3F6FF),
    surfaceVariant = Color(0xFF1E2E52),
    onSurfaceVariant = Color(0xFF9FB0D1),
    outline = Color(0xFF2A3B63),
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
fun PhoneCloudTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) PhoneCloudColorScheme else PhoneCloudLightScheme,
        typography = PhoneCloudTypography,
        content = content
    )
}
