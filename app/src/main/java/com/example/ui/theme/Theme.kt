package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.core.LumaThemeMode

object LumaSpace {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
}

val LumaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

private val DeepSpaceColorScheme = darkColorScheme(
    primary = DeepSpacePrimary,
    onPrimary = Color(0xFF09122E),
    primaryContainer = Color(0xFF1D284B),
    onPrimaryContainer = DeepSpaceOnSurface,
    secondary = DeepSpaceSecondary,
    onSecondary = Color(0xFF0D1733),
    secondaryContainer = Color(0xFF19223B),
    onSecondaryContainer = DeepSpaceOnSurface,
    tertiary = DeepSpaceTertiary,
    background = DeepSpaceBg,
    onBackground = DeepSpaceOnSurface,
    surface = DeepSpaceSurface,
    onSurface = DeepSpaceOnSurface,
    surfaceVariant = DeepSpaceSurfaceHigh,
    onSurfaceVariant = DeepSpaceOnSurfaceVar,
    outline = DeepSpaceOutline
)

private val NebulaColorScheme = darkColorScheme(
    primary = NebulaPrimary,
    onPrimary = Color(0xFF200C40),
    primaryContainer = Color(0xFF2F2052),
    onPrimaryContainer = DeepSpaceOnSurface,
    secondary = NebulaSecondary,
    onSecondary = Color(0xFF111638),
    secondaryContainer = Color(0xFF201B40),
    onSecondaryContainer = DeepSpaceOnSurface,
    tertiary = NebulaTertiary,
    background = NebulaBg,
    onBackground = DeepSpaceOnSurface,
    surface = NebulaSurface,
    onSurface = DeepSpaceOnSurface,
    surfaceVariant = NebulaSurfaceHigh,
    onSurfaceVariant = Color(0xFFA79DC9),
    outline = Color(0xFF332859)
)

private val LunarLightColorScheme = lightColorScheme(
    primary = LunarPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDDE3FA),
    onPrimaryContainer = LunarOnSurface,
    secondary = LunarSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE6EBF7),
    onSecondaryContainer = LunarOnSurface,
    background = LunarBg,
    onBackground = LunarOnSurface,
    surface = LunarSurface,
    onSurface = LunarOnSurface,
    surfaceVariant = LunarSurfaceHigh,
    onSurfaceVariant = LunarOnSurfaceVar,
    outline = Color(0xFFD2DAE9)
)

private val AmoledColorScheme = DeepSpaceColorScheme.copy(
    background = AmoledBg,
    surface = AmoledSurface,
    surfaceVariant = AmoledSurfaceHigh,
    outline = Color(0xFF1E263D)
)

private val PrivateColorScheme = darkColorScheme(
    primary = PrivatePrimary,
    onPrimary = Color(0xFF26083B),
    primaryContainer = Color(0xFF3B1B54),
    onPrimaryContainer = PrivateOnSurface,
    secondary = PrivateSecondary,
    onSecondary = Color(0xFF1E1038),
    secondaryContainer = Color(0xFF2A1845),
    onSecondaryContainer = PrivateOnSurface,
    background = PrivateBg,
    onBackground = PrivateOnSurface,
    surface = PrivateSurface,
    onSurface = PrivateOnSurface,
    surfaceVariant = PrivateSurfaceHigh,
    onSurfaceVariant = PrivateOnSurfaceVar,
    outline = Color(0xFF452861)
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
        shapes = LumaShapes,
        content = content
    )
}
