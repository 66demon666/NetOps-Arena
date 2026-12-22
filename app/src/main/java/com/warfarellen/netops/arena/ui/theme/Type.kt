package com.warfarellen.netops.arena.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.warfarellen.netops.arena.R

val SpaceGroteskFontFamily = FontFamily(
    Font(R.font.space_grotesk, FontWeight.Normal),
    Font(R.font.space_grotesk, FontWeight.Medium),
    Font(R.font.space_grotesk, FontWeight.SemiBold),
    Font(R.font.space_grotesk, FontWeight.Bold)
)

val PlusJakartaSansFontFamily = FontFamily(
    Font(R.font.plus_jakarta_sans, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans, FontWeight.Bold)
)

val JetBrainsMonoFontFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Medium),
    Font(R.font.jetbrains_mono, FontWeight.Bold)
)

private fun grotesk(weight: FontWeight, size: Int, line: Int, tracking: Double = 0.0) = TextStyle(
    fontFamily = SpaceGroteskFontFamily, fontWeight = weight,
    fontSize = size.sp, lineHeight = line.sp, letterSpacing = tracking.sp
)

private fun sans(weight: FontWeight, size: Int, line: Int, tracking: Double = 0.0) = TextStyle(
    fontFamily = PlusJakartaSansFontFamily, fontWeight = weight,
    fontSize = size.sp, lineHeight = line.sp, letterSpacing = tracking.sp
)

private fun mono(weight: FontWeight, size: Int, line: Int) = TextStyle(
    fontFamily = JetBrainsMonoFontFamily, fontWeight = weight,
    fontSize = size.sp, lineHeight = line.sp
)

/**
 * Phone-first type scale: headings are compact so long Russian titles fit a 360–412dp column,
 * body copy is 15sp for comfortable reading on a vertical screen.
 */
val NetOpsTypography = Typography(
    displayLarge = grotesk(FontWeight.Bold, 40, 46, -0.8),
    displayMedium = grotesk(FontWeight.Bold, 34, 40, -0.6),
    displaySmall = grotesk(FontWeight.Bold, 30, 36, -0.5),
    headlineLarge = grotesk(FontWeight.Bold, 28, 34, -0.4),
    headlineMedium = grotesk(FontWeight.Bold, 24, 30, -0.3),
    headlineSmall = grotesk(FontWeight.SemiBold, 21, 27, -0.2),
    titleLarge = grotesk(FontWeight.SemiBold, 19, 25),
    titleMedium = sans(FontWeight.SemiBold, 16, 22),
    titleSmall = sans(FontWeight.SemiBold, 14, 20),
    bodyLarge = sans(FontWeight.Normal, 16, 24),
    bodyMedium = sans(FontWeight.Normal, 14, 21),
    bodySmall = sans(FontWeight.Normal, 12, 17),
    labelLarge = sans(FontWeight.SemiBold, 14, 20, 0.1),
    labelMedium = mono(FontWeight.Medium, 12, 16),
    labelSmall = mono(FontWeight.Medium, 11, 14)
)
