package com.warfarellen.netops.arena.ui.theme

import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val NetOpsDarkColorScheme = darkColorScheme(
    primary = CyanPrimary,
    onPrimary = CyanOnPrimary,
    primaryContainer = CyanContainerDark,
    onPrimaryContainer = CyanOnContainerDark,
    secondary = EmeraldSecondary,
    onSecondary = EmeraldOnSecondary,
    secondaryContainer = Color(0xFF16323F),
    onSecondaryContainer = CyanOnContainerDark,
    tertiary = AmberTertiary,
    onTertiary = AmberOnTertiary,
    tertiaryContainer = AmberContainerDark,
    onTertiaryContainer = AmberOnContainerDark,
    error = CrimsonError,
    onError = Color.White,
    errorContainer = CrimsonContainerDark,
    onErrorContainer = CrimsonOnContainerDark,
    background = NocBackgroundDark,
    onBackground = TextPrimaryDark,
    surface = NocSurfaceDark,
    onSurface = TextPrimaryDark,
    surfaceContainerLowest = NocSurfaceLowestDark,
    surfaceContainerLow = NocSurfaceLowDark,
    surfaceContainer = NocSurfaceDark,
    surfaceContainerHigh = NocSurfaceHighDark,
    surfaceContainerHighest = NocSurfaceHighestDark,
    surfaceVariant = NocSurfaceVariantDark,
    onSurfaceVariant = TextSecondaryDark,
    outline = NocOutlineDark,
    outlineVariant = NocOutlineVariantDark
)

private val NetOpsLightColorScheme = lightColorScheme(
    primary = CyanPrimaryLight,
    onPrimary = Color.White,
    primaryContainer = CyanContainerLight,
    onPrimaryContainer = CyanOnContainerLight,
    secondary = EmeraldSecondaryLight,
    onSecondary = Color.White,
    secondaryContainer = CyanContainerLight,
    onSecondaryContainer = CyanOnContainerLight,
    tertiary = AmberTertiaryLight,
    onTertiary = Color.White,
    tertiaryContainer = AmberContainerLight,
    onTertiaryContainer = AmberOnContainerLight,
    error = CrimsonErrorLight,
    onError = Color.White,
    errorContainer = CrimsonContainerLight,
    onErrorContainer = CrimsonOnContainerLight,
    background = NocBackgroundLight,
    onBackground = TextPrimaryLight,
    surface = NocSurfaceLight,
    onSurface = TextPrimaryLight,
    surfaceContainerLowest = NocSurfaceLowestLight,
    surfaceContainerLow = NocSurfaceLowLight,
    surfaceContainer = NocSurfaceLight,
    surfaceContainerHigh = NocSurfaceHighLight,
    surfaceContainerHighest = NocSurfaceHighestLight,
    surfaceVariant = NocSurfaceVariantLight,
    onSurfaceVariant = TextSecondaryLight,
    outline = NocOutlineLight,
    outlineVariant = NocOutlineVariantLight
)

val NetOpsShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun NetOpsArenaTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> NetOpsDarkColorScheme
        else -> NetOpsLightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = NetOpsTypography,
        shapes = NetOpsShapes
    ) {
        // Text outside any Surface would otherwise be black, which is unreadable in the dark theme.
        CompositionLocalProvider(LocalContentColor provides colorScheme.onBackground, content = content)
    }
}
