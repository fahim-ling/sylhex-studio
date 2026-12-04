package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val SylhexDarkColorScheme = darkColorScheme(
    primary = AccentBlue,
    onPrimary = DeepNavyBackground,
    primaryContainer = SurfaceCard,
    onPrimaryContainer = AccentBlue,
    secondary = AccentTeal,
    onSecondary = DeepNavyBackground,
    secondaryContainer = SurfaceBorder,
    onSecondaryContainer = AccentTeal,
    tertiary = AccentAmber,
    onTertiary = DeepNavyBackground,
    background = DeepNavyBackground,
    onBackground = TextPrimaryDark,
    surface = SurfaceNavy,
    onSurface = TextPrimaryDark,
    surfaceVariant = SurfaceCard,
    onSurfaceVariant = TextSecondaryDark,
    outline = SurfaceBorder,
    error = AccentRose,
    onError = Color.White
)

private val SylhexLightColorScheme = lightColorScheme(
    primary = AccentBlueDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0F2FE),
    onPrimaryContainer = Color(0xFF0369A1),
    secondary = Color(0xFF0D9488),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCCFBF1),
    onSecondaryContainer = Color(0xFF115E59),
    tertiary = Color(0xFFD97706),
    onTertiary = Color.White,
    background = LightBackground,
    onBackground = TextPrimaryLight,
    surface = LightSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = LightSurfaceCard,
    onSurfaceVariant = TextSecondaryLight,
    outline = LightSurfaceBorder,
    error = AccentRose,
    onError = Color.White
)

@Composable
fun SylhexFocusTheme(
    darkTheme: Boolean = true, // Default to deep navy theme as specified by user
    dynamicColor: Boolean = false, // Keep cohesive navy aesthetic consistent
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> SylhexDarkColorScheme
        else -> SylhexLightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
