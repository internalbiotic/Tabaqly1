package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = MinimalBlackPrimary,
    onPrimary = MinimalOnBlack,
    primaryContainer = MinimalBlackPrimary,
    onPrimaryContainer = MinimalOnBlack,
    secondary = MinimalCharcoal,
    onSecondary = MinimalOnBlack,
    secondaryContainer = MinimalSoftGrayContainer,
    onSecondaryContainer = MinimalOnSoftGray,
    tertiary = TabaqlyBlueAccent,
    onTertiary = TabaqlyBlueOnSolid,
    tertiaryContainer = TabaqlyBlueSoftContainer,
    onTertiaryContainer = TabaqlyBlueOnSoft,
    background = MinimalWhiteBackground,
    onBackground = MinimalBlackPrimary,
    surface = MinimalCardSurface,
    onSurface = MinimalBlackPrimary,
    surfaceVariant = MinimalSubtleSurface,
    onSurfaceVariant = MinimalMutedInk,
    surfaceTint = MinimalWhiteBackground,
    surfaceBright = MinimalWhiteBackground,
    surfaceDim = MinimalWhiteBackground,
    surfaceContainerLowest = MinimalWhiteBackground,
    surfaceContainerLow = MinimalWhiteBackground,
    surfaceContainer = MinimalWhiteBackground,
    surfaceContainerHigh = MinimalWhiteBackground,
    surfaceContainerHighest = MinimalWhiteBackground,
    outline = MinimalHairlineBorder,
    outlineVariant = MinimalSubtleDivider,
    error = MinimalError,
    onError = MinimalOnBlack,
    errorContainer = MinimalErrorContainer,
    onErrorContainer = MinimalOnErrorContainer
)

private val TabaqlyShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun TabaqlyTheme(
    isArabic: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = LightColorScheme,
        typography = tabaqlyTypography(isArabic = isArabic),
        shapes = TabaqlyShapes,
        content = content
    )
}
