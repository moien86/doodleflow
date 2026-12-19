package com.doodleflow.core.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

internal val DoodleFlowShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(DfRadii.sm),
    medium = RoundedCornerShape(DfRadii.md),
    large = RoundedCornerShape(DfRadii.lg),
    extraLarge = RoundedCornerShape(DfRadii.xl),
)
