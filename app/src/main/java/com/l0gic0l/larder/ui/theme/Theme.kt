package com.l0gic0l.larder.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.l0gic0l.larder.data.ThemeMode

// Fallback "larder" palette: bottle green, terracotta, cream. Used when dynamic colour is off.
private val Light = lightColorScheme(
    primary = Color(0xFF2F5D46), onPrimary = Color.White,
    primaryContainer = Color(0xFFB4F0CF), onPrimaryContainer = Color(0xFF002113),
    secondary = Color(0xFF9A4A1C), onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFDBCA), onSecondaryContainer = Color(0xFF341000),
    tertiary = Color(0xFF7A5900), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDEA0), onTertiaryContainer = Color(0xFF261900),
    background = Color(0xFFFBF8F1), onBackground = Color(0xFF1C1B17),
    surface = Color(0xFFFBF8F1), onSurface = Color(0xFF1C1B17),
    surfaceVariant = Color(0xFFE6E2D6), onSurfaceVariant = Color(0xFF48463E),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF6F2EA),
    surfaceContainer = Color(0xFFF0ECE3), surfaceContainerHigh = Color(0xFFEAE6DD),
    surfaceContainerHighest = Color(0xFFE5E1D8),
    outline = Color(0xFF79766D), outlineVariant = Color(0xFFCAC6BB),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF98D4B3), onPrimary = Color(0xFF003824),
    primaryContainer = Color(0xFF14462F), onPrimaryContainer = Color(0xFFB4F0CF),
    secondary = Color(0xFFFFB690), onSecondary = Color(0xFF552100),
    secondaryContainer = Color(0xFF7A3306), onSecondaryContainer = Color(0xFFFFDBCA),
    tertiary = Color(0xFFF5BF48), onTertiary = Color(0xFF402D00),
    tertiaryContainer = Color(0xFF5C4300), onTertiaryContainer = Color(0xFFFFDEA0),
    background = Color(0xFF14140F), onBackground = Color(0xFFE6E2D9),
    surface = Color(0xFF14140F), onSurface = Color(0xFFE6E2D9),
    surfaceVariant = Color(0xFF48463E), onSurfaceVariant = Color(0xFFCAC6BB),
    surfaceContainerLowest = Color(0xFF0F0E0A), surfaceContainerLow = Color(0xFF1C1C17),
    surfaceContainer = Color(0xFF20201B), surfaceContainerHigh = Color(0xFF2B2A25),
    surfaceContainerHighest = Color(0xFF36352F),
    outline = Color(0xFF939087), outlineVariant = Color(0xFF48463E),
)

/** Semantic freshness colours that sit alongside the Material scheme. */
@Immutable
data class Freshness(val expired: Color, val onExpired: Color, val soon: Color, val onSoon: Color, val fresh: Color, val onFresh: Color)

val LocalFreshness = staticCompositionLocalOf {
    Freshness(Color.Red, Color.White, Color.Yellow, Color.Black, Color.Green, Color.Black)
}

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

private fun typography(): Typography {
    val base = Typography()
    return base.copy(
        displaySmall = base.displaySmall.copy(fontWeight = FontWeight.SemiBold),
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
        headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

val Mono = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 16.sp)

@Composable
fun LarderTheme(mode: ThemeMode = ThemeMode.SYSTEM, dynamic: Boolean = true, content: @Composable () -> Unit) {
    val dark = when (mode) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.DARK -> true; ThemeMode.LIGHT -> false }
    val ctx = LocalContext.current
    val scheme: ColorScheme = when {
        dynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> Dark
        else -> Light
    }
    val fresh = if (dark) Freshness(
        expired = Color(0xFF93000A), onExpired = Color(0xFFFFDAD6),
        soon = Color(0xFF5C4300), onSoon = Color(0xFFFFDEA0),
        fresh = Color(0xFF14462F), onFresh = Color(0xFFB4F0CF),
    ) else Freshness(
        expired = Color(0xFFFFDAD6), onExpired = Color(0xFF93000A),
        soon = Color(0xFFFFDEA0), onSoon = Color(0xFF5C4300),
        fresh = Color(0xFFD3F5E2), onFresh = Color(0xFF14462F),
    )
    androidx.compose.runtime.CompositionLocalProvider(LocalFreshness provides fresh) {
        MaterialTheme(colorScheme = scheme, typography = typography(), shapes = shapes, content = content)
    }
}
