package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = SparkCoral,
    onPrimary = Color.White,
    primaryContainer = SparkCoralContainer,
    onPrimaryContainer = SparkOnCoralContainer,
    secondary = SparkSage,
    onSecondary = Color.White,
    secondaryContainer = SparkSageContainer,
    onSecondaryContainer = SparkOnSageContainer,
    tertiary = SparkIndigo,
    onTertiary = Color.White,
    tertiaryContainer = SparkIndigoContainer,
    onTertiaryContainer = SparkOnIndigoContainer,
    background = SparkCream,
    onBackground = SparkInk,
    surface = SparkSurface,
    onSurface = SparkInk,
    surfaceVariant = SparkSurfaceWarm,
    onSurfaceVariant = SparkInkMuted,
    outline = SparkOutline,
    error = SparkError,
    errorContainer = SparkErrorContainer,
    onError = Color.White,
    onErrorContainer = SparkError
)

private val DarkColorScheme = darkColorScheme(
    primary = SparkCoralLight,
    onPrimary = Color(0xFF3E0F03),
    primaryContainer = SparkCoralDarkContainer,
    onPrimaryContainer = Color(0xFFFFDAD0),
    secondary = SparkSageLight,
    onSecondary = Color(0xFF062919),
    secondaryContainer = SparkSageDarkContainer,
    onSecondaryContainer = Color(0xFFC5F4DC),
    tertiary = SparkIndigoLight,
    onTertiary = Color(0xFF0C1A4D),
    tertiaryContainer = SparkIndigoDarkContainer,
    onTertiaryContainer = Color(0xFFDCE3FF),
    background = SparkDarkBg,
    onBackground = SparkDarkInk,
    surface = SparkDarkSurface,
    onSurface = SparkDarkInk,
    surfaceVariant = SparkDarkSurfaceHigh,
    onSurfaceVariant = SparkDarkInkMuted,
    outline = SparkDarkOutline,
    error = Color(0xFFFF8A80),
    errorContainer = Color(0xFF5D1414),
    onError = Color(0xFF420606),
    onErrorContainer = Color(0xFFFFDAD6)
)

val DailySparkShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun DailySparkTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = DailySparkShapes,
        content = content
    )
}
