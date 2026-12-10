package edu.itu.softsensors.highthree.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import edu.itu.softsensors.highthree.data.ThemePref

/** The one accent colour (fitness-app orange); everything else is neutral greys / black. */
val Accent = Color(0xFFFF5A1F)
val Ok = Color(0xFF2EAD5B)
val Warn = Color(0xFFE0A100)

private val LightColors = lightColorScheme(
    primary = Accent, onPrimary = Color.White,
    secondary = Color(0xFF1A1A1A), onSecondary = Color.White,
    background = Color(0xFFF3F3F3), onBackground = Color(0xFF111111),
    surface = Color.White, onSurface = Color(0xFF111111),
    surfaceVariant = Color(0xFFE9E9E9), onSurfaceVariant = Color(0xFF5E5E5E),
    surfaceContainer = Color.White,
    outline = Color(0xFFCFCFCF),
    error = Color(0xFFC62828),
)

private val DarkColors = darkColorScheme(
    primary = Accent, onPrimary = Color.Black,
    secondary = Color(0xFFEDEDED), onSecondary = Color.Black,
    background = Color.Black, onBackground = Color(0xFFF2F2F2),
    surface = Color(0xFF151515), onSurface = Color(0xFFF2F2F2),
    surfaceVariant = Color(0xFF242424), onSurfaceVariant = Color(0xFFA8A8A8),
    surfaceContainer = Color(0xFF151515),
    outline = Color(0xFF3A3A3A),
    error = Color(0xFFFF6B6B),
)

private val Type = Typography(
    headlineMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 26.sp, letterSpacing = (-0.5).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 20.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    bodyLarge = TextStyle(fontSize = 16.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 0.8.sp),
)

@Composable
fun HighThreeTheme(pref: ThemePref, content: @Composable () -> Unit) {
    val dark = when (pref) {
        ThemePref.SYSTEM -> isSystemInDarkTheme()
        ThemePref.LIGHT -> false
        ThemePref.DARK -> true
    }
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, typography = Type, content = content)
}
