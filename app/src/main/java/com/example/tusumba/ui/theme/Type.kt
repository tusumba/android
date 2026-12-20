package com.example.tusumba.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private fun textStyle(size: Int, line: Int, spacing: Double, weight: FontWeight = FontWeight.Normal) =
    TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = weight,
        fontSize = size.sp,
        lineHeight = line.sp,
        letterSpacing = spacing.sp,
    )

val Typography = Typography(
    displayLarge = textStyle(57, 64, -0.25),
    displayMedium = textStyle(45, 52, 0.0),
    displaySmall = textStyle(36, 44, 0.0),
    headlineLarge = textStyle(32, 40, 0.0),
    headlineMedium = textStyle(28, 36, 0.0),
    headlineSmall = textStyle(24, 32, 0.0),
    titleLarge = textStyle(22, 28, 0.0),
    titleMedium = textStyle(16, 24, 0.15, FontWeight.Medium),
    titleSmall = textStyle(14, 20, 0.1, FontWeight.Medium),
    bodyLarge = textStyle(16, 24, 0.5),
    bodyMedium = textStyle(14, 20, 0.25),
    bodySmall = textStyle(12, 16, 0.4),
    labelLarge = textStyle(14, 20, 0.1, FontWeight.Medium),
    labelMedium = textStyle(12, 16, 0.5, FontWeight.Medium),
    labelSmall = textStyle(11, 16, 0.5, FontWeight.Medium),
)
