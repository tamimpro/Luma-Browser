package com.example.ui.theme

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.core.LumaThemeMode
import com.example.ui.components.LumaMotion
import com.example.ui.components.rememberReducedMotion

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
private fun animateScheme(target: ColorScheme, reducedMotion: Boolean): ColorScheme {
    if (reducedMotion) return target
    val spec = LumaMotion.spec<Color>(reducedMotion = false, durationMillis = 240)
    val primary by animateColorAsState(target.primary, spec, label = "schemePrimary")
    val onPrimary by animateColorAsState(target.onPrimary, spec, label = "schemeOnPrimary")
    val primaryContainer by animateColorAsState(target.primaryContainer, spec, label = "schemePrimaryContainer")
    val onPrimaryContainer by animateColorAsState(target.onPrimaryContainer, spec, label = "schemeOnPrimaryContainer")
    val secondary by animateColorAsState(target.secondary, spec, label = "schemeSecondary")
    val onSecondary by animateColorAsState(target.onSecondary, spec, label = "schemeOnSecondary")
    val secondaryContainer by animateColorAsState(target.secondaryContainer, spec, label = "schemeSecondaryContainer")
    val onSecondaryContainer by animateColorAsState(target.onSecondaryContainer, spec, label = "schemeOnSecondaryContainer")
    val tertiary by animateColorAsState(target.tertiary, spec, label = "schemeTertiary")
    val background by animateColorAsState(target.background, spec, label = "schemeBackground")
    val onBackground by animateColorAsState(target.onBackground, spec, label = "schemeOnBackground")
    val surface by animateColorAsState(target.surface, spec, label = "schemeSurface")
    val onSurface by animateColorAsState(target.onSurface, spec, label = "schemeOnSurface")
    val surfaceVariant by animateColorAsState(target.surfaceVariant, spec, label = "schemeSurfaceVariant")
    val onSurfaceVariant by animateColorAsState(target.onSurfaceVariant, spec, label = "schemeOnSurfaceVariant")
    val outline by animateColorAsState(target.outline, spec, label = "schemeOutline")
    return target.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        onSecondary = onSecondary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = tertiary,
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = onSurfaceVariant,
        outline = outline
    )
}

@Composable
fun LumaBrowserTheme(
    themeMode: LumaThemeMode,
    isPrivateMode: Boolean,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val reducedMotion = rememberReducedMotion()

    val targetScheme = when {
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
        colorScheme = animateScheme(targetScheme, reducedMotion),
        typography = LumaTypography,
        shapes = LumaShapes,
        content = content
    )
}
