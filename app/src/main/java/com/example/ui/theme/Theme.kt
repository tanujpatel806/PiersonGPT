package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val PiersonDarkScheme = darkColorScheme(
    primary = ChampagneGold,
    onPrimary = ObsidianVoid,
    primaryContainer = ChampagneGoldDeep,
    onPrimaryContainer = ChampagneGold,
    secondary = CobaltElectric,
    onSecondary = ObsidianVoid,
    secondaryContainer = CobaltContainer,
    onSecondaryContainer = PlatinumInk,
    tertiary = EmeraldVerified,
    onTertiary = ObsidianVoid,
    tertiaryContainer = EmeraldContainer,
    onTertiaryContainer = EmeraldVerified,
    background = ObsidianVoid,
    onBackground = PlatinumInk,
    surface = ObsidianSurface,
    onSurface = PlatinumInk,
    surfaceVariant = ObsidianCard,
    onSurfaceVariant = SilverSecondary,
    surfaceContainerLowest = ObsidianVoid,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianCard,
    surfaceContainerHigh = ObsidianElevated,
    surfaceContainerHighest = ObsidianBorder,
    outline = ObsidianBorder,
    outlineVariant = SlateMuted,
    error = RoseError,
    onError = ObsidianVoid,
    errorContainer = RoseErrorContainer,
    onErrorContainer = RoseError
)

private val PiersonLightScheme = lightColorScheme(
    primary = GoldDarkAccent,
    onPrimary = StudioPaper,
    primaryContainer = GoldLightContainer,
    onPrimaryContainer = GoldDarkAccent,
    secondary = CobaltLightPrimary,
    onSecondary = StudioPaper,
    secondaryContainer = CobaltLightContainer,
    onSecondaryContainer = CobaltLightPrimary,
    tertiary = EmeraldVerified,
    onTertiary = ObsidianVoid,
    background = StudioAlabaster,
    onBackground = InkDark,
    surface = StudioPaper,
    onSurface = InkDark,
    surfaceVariant = StudioCardLight,
    onSurfaceVariant = InkMutedLight,
    outline = StudioBorderLight,
    outlineVariant = SlateMuted,
    error = RoseError,
    onError = StudioPaper
)

@Composable
fun PiersonGPTTheme(
    darkTheme: Boolean = true,
    useSystemTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val isDark = if (useSystemTheme) isSystemInDarkTheme() else darkTheme
    val colorScheme = if (isDark) PiersonDarkScheme else PiersonLightScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = PiersonTypography,
        content = content
    )
}
