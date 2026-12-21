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
    headlineLarge = textStyle(32, 40, 0.0, FontWeight.Bold),
    headlineMedium = textStyle(28, 36, 0.0, FontWeight.Bold),
    headlineSmall = textStyle(24, 32, 0.0, FontWeight.SemiBold),
    titleLarge = textStyle(24, 32, 0.0, FontWeight.Bold),
    titleMedium = textStyle(18, 26, 0.0, FontWeight.SemiBold),
    titleSmall = textStyle(16, 24, 0.0, FontWeight.SemiBold),
    bodyLarge = textStyle(16, 24, 0.15),
    bodyMedium = textStyle(16, 24, 0.15),
    bodySmall = textStyle(14, 20, 0.1),
    labelLarge = textStyle(16, 22, 0.1, FontWeight.SemiBold),
    labelMedium = textStyle(14, 20, 0.1, FontWeight.SemiBold),
    labelSmall = textStyle(13, 18, 0.1, FontWeight.SemiBold),
)
