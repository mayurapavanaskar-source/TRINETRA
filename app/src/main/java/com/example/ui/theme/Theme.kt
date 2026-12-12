package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val TrinetraDarkColorScheme = darkColorScheme(
    primary = Teal400,
    onPrimary = DeepNavy950,
    primaryContainer = Teal950,
    onPrimaryContainer = Teal200,
    secondary = SkyBlue400,
    onSecondary = DeepNavy950,
    secondaryContainer = DeepNavy700,
    onSecondaryContainer = SkyBlue100,
    tertiary = SkyBlue200,
    onTertiary = DeepNavy950,
    background = DeepNavy950,
    onBackground = PureWhite,
    surface = DeepNavy900,
    onSurface = PureWhite,
    surfaceVariant = DeepNavy800,
    onSurfaceVariant = SlateMutedDark,
    outline = SlateBorderDark,
    error = EmergencyCrimsonDark,
    onError = PureWhite,
    errorContainer = EmergencyTintDark,
    onErrorContainer = EmergencyTintLight
)

private val TrinetraLightColorScheme = lightColorScheme(
    primary = DeepNavy900,
    onPrimary = PureWhite,
    primaryContainer = SkyBlue100,
    onPrimaryContainer = DeepNavy950,
    secondary = Teal600,
    onSecondary = PureWhite,
    secondaryContainer = Teal200,
    onSecondaryContainer = DeepNavy950,
    tertiary = SkyBlue600,
    onTertiary = PureWhite,
    background = SoftIce,
    onBackground = DeepNavy950,
    surface = PureWhite,
    onSurface = DeepNavy950,
    surfaceVariant = SkyBlue50,
    onSurfaceVariant = SlateMutedLight,
    outline = SlateBorderLight,
    error = EmergencyCrimson,
    onError = PureWhite,
    errorContainer = EmergencyTintLight,
    onErrorContainer = EmergencyTintDark
)

val TrinetraShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun TrinetraTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) TrinetraDarkColorScheme else TrinetraLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = TrinetraTypography,
        shapes = TrinetraShapes,
        content = content
    )
}
