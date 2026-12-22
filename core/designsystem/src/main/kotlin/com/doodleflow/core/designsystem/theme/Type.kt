package com.doodleflow.core.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.doodleflow.core.designsystem.R

private val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

private fun style(size: Int, lineHeight: Int, weight: FontWeight, tracking: Float = 0f) = TextStyle(
    fontFamily = Inter,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    letterSpacing = tracking.sp,
)

internal val DoodleFlowTypography = Typography(
    displayLarge = style(48, 54, FontWeight.Bold, -1.8f),
    displayMedium = style(40, 46, FontWeight.Bold, -1.4f),
    displaySmall = style(32, 38, FontWeight.Bold, -1f),
    headlineLarge = style(30, 36, FontWeight.Bold, -0.8f),
    headlineMedium = style(26, 32, FontWeight.Bold, -0.6f),
    headlineSmall = style(22, 28, FontWeight.Bold, -0.4f),
    titleLarge = style(19, 26, FontWeight.SemiBold, -0.3f),
    titleMedium = style(17, 24, FontWeight.SemiBold, -0.2f),
    titleSmall = style(15, 20, FontWeight.SemiBold, -0.1f),
    bodyLarge = style(16, 24, FontWeight.Normal),
    bodyMedium = style(14, 21, FontWeight.Normal),
    bodySmall = style(12, 17, FontWeight.Normal),
    labelLarge = style(15, 20, FontWeight.SemiBold),
    labelMedium = style(13, 18, FontWeight.Medium),
    labelSmall = style(11, 15, FontWeight.Medium),
)
