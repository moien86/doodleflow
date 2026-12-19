package com.doodleflow.core.designsystem.theme

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The only spacing scale composables may use; arbitrary `dp` literals are a review defect. */
object DfSpacing {
    val none = 0.dp
    val xxs = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    val xxxl = 48.dp
}

/** Corner radii. Card/list/grid surfaces use [md]; sheets and dialogs use [xl]. */
object DfRadii {
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 28.dp
    fun pill() = 500.dp
}

/** Sizes that carry an accessibility or platform meaning and therefore must not vary per screen. */
object DfSizing {
    /** WCAG / Material minimum touch target. */
    val minTouchTarget = 48.dp

    /** Largest body text scales still fit a two-line label at this height. */
    val buttonHeight = 52.dp
    val textFieldHeight = 56.dp
    val topBarHeight = 64.dp
    val iconButton = 48.dp
    val smallIcon = 20.dp
    val listThumbnail = 44.dp
    val gridAspectRatio = 1f

    /** Gap between an inline icon and its label, or between adjacent metadata pills. */
    val iconGap = 8.dp

    /** Below this width the two-column layouts collapse to one column. */
    val compactWidthLimit = 420.dp

    /** Above this width content is centered in a readable measure instead of stretching. */
    val contentMaxWidth = 904.dp
}

/** Elevation steps, kept coarse so surfaces read as a hierarchy rather than a gradient. */
object DfElevation {
    val flat = 0.dp
    val raised = 1.dp
    val card = 2.dp
    val floating = 6.dp
    val sheet = 16.dp
}
