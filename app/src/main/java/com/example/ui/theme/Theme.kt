package com.example.ui.theme

import android.os.Build
import androidx.annotation.DrawableRes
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
import com.example.R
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

@DrawableRes
fun LumaThemeMode.artworkDrawableRes(): Int? = when (this) {
    LumaThemeMode.NEBULA -> R.drawable.img_theme_nebula
    LumaThemeMode.GALAXY -> R.drawable.img_theme_galaxy
    LumaThemeMode.PLANET_SURFACE -> R.drawable.img_theme_planet_surface
    LumaThemeMode.DEEP_SPACE_STATION -> R.drawable.img_theme_deep_space_station
    LumaThemeMode.AURORA_SKY -> R.drawable.img_theme_aurora_sky
    else -> null
}

fun LumaThemeMode.previewAccentColor(): Color = when (this) {
    LumaThemeMode.DEEP_SPACE -> DeepSpacePrimary
    LumaThemeMode.NEBULA -> NebulaPrimary
    LumaThemeMode.GALAXY -> GalaxyPrimary
    LumaThemeMode.PLANET_SURFACE -> PlanetSurfacePrimary
    LumaThemeMode.DEEP_SPACE_STATION -> StationPrimary
    LumaThemeMode.AURORA_SKY -> AuroraPrimary
    LumaThemeMode.LUNAR_LIGHT -> LunarPrimary
    LumaThemeMode.AMOLED_BLACK -> DeepSpacePrimary
    LumaThemeMode.DYNAMIC -> DeepSpaceSecondary
}

fun LumaThemeMode.previewSecondaryColor(): Color = when (this) {
    LumaThemeMode.DEEP_SPACE -> DeepSpaceSecondary
    LumaThemeMode.NEBULA -> NebulaSecondary
    LumaThemeMode.GALAXY -> GalaxySecondary
    LumaThemeMode.PLANET_SURFACE -> PlanetSurfaceSecondary
    LumaThemeMode.DEEP_SPACE_STATION -> StationSecondary
    LumaThemeMode.AURORA_SKY -> AuroraSecondary
    LumaThemeMode.LUNAR_LIGHT -> LunarSecondary
    LumaThemeMode.AMOLED_BLACK -> DeepSpaceSecondary
    LumaThemeMode.DYNAMIC -> NebulaPrimary
}

fun LumaThemeMode.previewBackgroundColor(): Color = when (this) {
    LumaThemeMode.DEEP_SPACE -> DeepSpaceBg
    LumaThemeMode.NEBULA -> NebulaBg
    LumaThemeMode.GALAXY -> GalaxyBg
    LumaThemeMode.PLANET_SURFACE -> PlanetSurfaceBg
    LumaThemeMode.DEEP_SPACE_STATION -> StationBg
    LumaThemeMode.AURORA_SKY -> AuroraBg
    LumaThemeMode.LUNAR_LIGHT -> LunarBg
    LumaThemeMode.AMOLED_BLACK -> AmoledBg
    LumaThemeMode.DYNAMIC -> DeepSpaceSurface
}

data class ChromeToolbarColors(
    val toolbarBg: Color,
    val omniboxBg: Color,
    val omniboxFocusedBg: Color,
    val inactiveChipBg: Color,
    val activeChipBg: Color,
    val closeBadgeBg: Color,
    val topHairline: Color,
    val iconTint: Color,
    val subtleIconTint: Color,
    val textTint: Color
)

fun resolveChromeToolbarColors(
    themeMode: LumaThemeMode,
    isPrivateMode: Boolean,
    colorScheme: ColorScheme
): ChromeToolbarColors {
    val isLightTheme = !isPrivateMode && (
        themeMode == LumaThemeMode.LUNAR_LIGHT ||
            (themeMode == LumaThemeMode.DYNAMIC &&
                colorScheme.background.red > 0.6f &&
                colorScheme.background.green > 0.6f &&
                colorScheme.background.blue > 0.6f)
        )
    if (isLightTheme) {
        return ChromeToolbarColors(
            toolbarBg = Color(0xFFF6F7F9),
            omniboxBg = Color(0xFFE7EAEE),
            omniboxFocusedBg = Color(0xFFE1E5EB),
            inactiveChipBg = Color(0xFFE4E7EC),
            activeChipBg = Color(0xFFFFFFFF),
            closeBadgeBg = Color(0xFFDDE1E7),
            topHairline = Color(0x14000000),
            iconTint = Color(0xFF1F2329),
            subtleIconTint = Color(0xFF5A616E),
            textTint = Color(0xFF1F2329)
        )
    }

    // Dark themes always use a calm flat neutral toolbar close to the page bottom (never a bright purple card).
    val neutralToolbarBg = when {
        isPrivateMode -> Color(0xFF161518)
        themeMode == LumaThemeMode.AMOLED_BLACK -> Color(0xFF0A0A0C)
        themeMode == LumaThemeMode.NEBULA -> Color(0xFF121215)
        themeMode == LumaThemeMode.GALAXY -> Color(0xFF111215)
        themeMode == LumaThemeMode.PLANET_SURFACE -> Color(0xFF121315)
        themeMode == LumaThemeMode.DEEP_SPACE_STATION -> Color(0xFF0F1214)
        themeMode == LumaThemeMode.AURORA_SKY -> Color(0xFF0F1313)
        themeMode == LumaThemeMode.DYNAMIC -> Color(0xFF121214)
        else -> Color(0xFF101216)
    }
    val neutralOmniboxBg = when {
        isPrivateMode -> Color(0xFF26242A)
        themeMode == LumaThemeMode.AMOLED_BLACK -> Color(0xFF1C1C20)
        else -> Color(0xFF232428)
    }
    val neutralOmniboxFocusedBg = when {
        isPrivateMode -> Color(0xFF2E2C33)
        themeMode == LumaThemeMode.AMOLED_BLACK -> Color(0xFF232328)
        else -> Color(0xFF2A2C31)
    }
    return ChromeToolbarColors(
        toolbarBg = neutralToolbarBg,
        omniboxBg = neutralOmniboxBg,
        omniboxFocusedBg = neutralOmniboxFocusedBg,
        inactiveChipBg = Color(0xFF242529),
        activeChipBg = Color(0xFF1B1C20),
        closeBadgeBg = Color(0xFF34363C),
        topHairline = Color(0x18FFFFFF),
        iconTint = Color(0xFFE6E8EC),
        subtleIconTint = Color(0xFFA0A5AE),
        textTint = Color(0xFFECEEF2)
    )
}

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
    onPrimary = Color(0xFF210A3E),
    primaryContainer = Color(0xFF331F59),
    onPrimaryContainer = NebulaOnSurface,
    secondary = NebulaSecondary,
    onSecondary = Color(0xFF330C22),
    secondaryContainer = Color(0xFF261A46),
    onSecondaryContainer = NebulaOnSurface,
    tertiary = NebulaTertiary,
    background = NebulaBg,
    onBackground = NebulaOnSurface,
    surface = NebulaSurface,
    onSurface = NebulaOnSurface,
    surfaceVariant = NebulaSurfaceHigh,
    onSurfaceVariant = NebulaOnSurfaceVar,
    outline = NebulaOutline
)

private val GalaxyColorScheme = darkColorScheme(
    primary = GalaxyPrimary,
    onPrimary = Color(0xFF2B1C04),
    primaryContainer = Color(0xFF2A2630),
    onPrimaryContainer = GalaxyOnSurface,
    secondary = GalaxySecondary,
    onSecondary = Color(0xFF091D3D),
    secondaryContainer = Color(0xFF182644),
    onSecondaryContainer = GalaxyOnSurface,
    tertiary = GalaxyTertiary,
    background = GalaxyBg,
    onBackground = GalaxyOnSurface,
    surface = GalaxySurface,
    onSurface = GalaxyOnSurface,
    surfaceVariant = GalaxySurfaceHigh,
    onSurfaceVariant = GalaxyOnSurfaceVar,
    outline = GalaxyOutline
)

private val PlanetSurfaceColorScheme = darkColorScheme(
    primary = PlanetSurfacePrimary,
    onPrimary = Color(0xFF291807),
    primaryContainer = Color(0xFF332920),
    onPrimaryContainer = PlanetSurfaceOnSurface,
    secondary = PlanetSurfaceSecondary,
    onSecondary = Color(0xFF0C1E2B),
    secondaryContainer = Color(0xFF1D2736),
    onSecondaryContainer = PlanetSurfaceOnSurface,
    tertiary = PlanetSurfaceTertiary,
    background = PlanetSurfaceBg,
    onBackground = PlanetSurfaceOnSurface,
    surface = PlanetSurfaceSurface,
    onSurface = PlanetSurfaceOnSurface,
    surfaceVariant = PlanetSurfaceSurfaceHigh,
    onSurfaceVariant = PlanetSurfaceOnSurfaceVar,
    outline = PlanetSurfaceOutline
)

private val StationColorScheme = darkColorScheme(
    primary = StationPrimary,
    onPrimary = Color(0xFF04222B),
    primaryContainer = Color(0xFF123442),
    onPrimaryContainer = StationOnSurface,
    secondary = StationSecondary,
    onSecondary = Color(0xFF081D38),
    secondaryContainer = Color(0xFF14273D),
    onSecondaryContainer = StationOnSurface,
    tertiary = StationTertiary,
    background = StationBg,
    onBackground = StationOnSurface,
    surface = StationSurface,
    onSurface = StationOnSurface,
    surfaceVariant = StationSurfaceHigh,
    onSurfaceVariant = StationOnSurfaceVar,
    outline = StationOutline
)

private val AuroraColorScheme = darkColorScheme(
    primary = AuroraPrimary,
    onPrimary = Color(0xFF04261B),
    primaryContainer = Color(0xFF12382E),
    onPrimaryContainer = AuroraOnSurface,
    secondary = AuroraSecondary,
    onSecondary = Color(0xFF1E0F3D),
    secondaryContainer = Color(0xFF1E223A),
    onSecondaryContainer = AuroraOnSurface,
    tertiary = AuroraTertiary,
    background = AuroraBg,
    onBackground = AuroraOnSurface,
    surface = AuroraSurface,
    onSurface = AuroraOnSurface,
    surfaceVariant = AuroraSurfaceHigh,
    onSurfaceVariant = AuroraOnSurfaceVar,
    outline = AuroraOutline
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
        themeMode == LumaThemeMode.GALAXY -> GalaxyColorScheme
        themeMode == LumaThemeMode.PLANET_SURFACE -> PlanetSurfaceColorScheme
        themeMode == LumaThemeMode.DEEP_SPACE_STATION -> StationColorScheme
        themeMode == LumaThemeMode.AURORA_SKY -> AuroraColorScheme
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
