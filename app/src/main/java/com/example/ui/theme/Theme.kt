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
import com.example.core.LumaThemeMode

private val DeepSpaceColorScheme = darkColorScheme(
    primary = DeepSpacePrimary,
    onPrimary = Color(0xFF091233),
    primaryContainer = Color(0xFF212D5C),
    onPrimaryContainer = DeepSpaceOnSurface,
    secondary = DeepSpaceSecondary,
    onSecondary = Color(0xFF042421),
    secondaryContainer = Color(0xFF133A3A),
    onSecondaryContainer = Color(0xFFC8FFF6),
    tertiary = DeepSpaceTertiary,
    background = DeepSpaceBg,
    onBackground = DeepSpaceOnSurface,
    surface = DeepSpaceSurface,
    onSurface = DeepSpaceOnSurface,
    surfaceVariant = DeepSpaceSurfaceHigh,
    onSurfaceVariant = DeepSpaceOnSurfaceVar,
    outline = Color(0xFF2E3A64)
)

private val NebulaColorScheme = darkColorScheme(
    primary = NebulaPrimary,
    onPrimary = Color(0xFF230A3B),
    primaryContainer = Color(0xFF392161),
    onPrimaryContainer = DeepSpaceOnSurface,
    secondary = NebulaSecondary,
    onSecondary = Color(0xFF07232A),
    secondaryContainer = Color(0xFF143C4A),
    onSecondaryContainer = Color(0xFFD5FAFF),
    tertiary = NebulaTertiary,
    background = NebulaBg,
    onBackground = DeepSpaceOnSurface,
    surface = NebulaSurface,
    onSurface = DeepSpaceOnSurface,
    surfaceVariant = NebulaSurfaceHigh,
    onSurfaceVariant = Color(0xFFB5A9D6),
    outline = Color(0xFF423269)
)

private val LunarLightColorScheme = lightColorScheme(
    primary = LunarPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDDE3FF),
    onPrimaryContainer = LunarOnSurface,
    secondary = LunarSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCBF5EE),
    onSecondaryContainer = Color(0xFF052925),
    background = LunarBg,
    onBackground = LunarOnSurface,
    surface = LunarSurface,
    onSurface = LunarOnSurface,
    surfaceVariant = LunarSurfaceHigh,
    onSurfaceVariant = LunarOnSurfaceVar,
    outline = Color(0xFFC7D0E8)
)

private val AmoledColorScheme = DeepSpaceColorScheme.copy(
    background = AmoledBg,
    surface = AmoledSurface,
    surfaceVariant = AmoledSurfaceHigh
)

private val PrivateColorScheme = darkColorScheme(
    primary = PrivatePrimary,
    onPrimary = Color(0xFF2C0638),
    primaryContainer = Color(0xFF4B1D5E),
    onPrimaryContainer = PrivateOnSurface,
    secondary = PrivateSecondary,
    onSecondary = Color(0xFF1F0C42),
    secondaryContainer = Color(0xFF341E5E),
    onSecondaryContainer = PrivateOnSurface,
    background = PrivateBg,
    onBackground = PrivateOnSurface,
    surface = PrivateSurface,
    onSurface = PrivateOnSurface,
    surfaceVariant = PrivateSurfaceHigh,
    onSurfaceVariant = PrivateOnSurfaceVar,
    outline = Color(0xFF532C70)
)

@Composable
fun LumaBrowserTheme(
    themeMode: LumaThemeMode,
    isPrivateMode: Boolean,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()

    val colorScheme = when {
        isPrivateMode -> PrivateColorScheme
        themeMode == LumaThemeMode.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (systemDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        themeMode == LumaThemeMode.LUNAR_LIGHT -> LunarLightColorScheme
        themeMode == LumaThemeMode.NEBULA -> NebulaColorScheme
        themeMode == LumaThemeMode.AMOLED_BLACK -> AmoledColorScheme
        else -> DeepSpaceColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = LumaTypography,
        content = content
    )
}
