package com.example.ui.theme

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Container-driven Material 3 width breakpoints measured via `BoxWithConstraints`
 * so multi-window, foldable, and tablet surfaces adapt smoothly without hardcoded screen sizes.
 */
enum class SylhexWidthClass {
    COMPACT,
    MEDIUM,
    EXPANDED;

    companion object {
        fun fromWidth(maxWidth: Dp): SylhexWidthClass = when {
            maxWidth >= 840.dp -> EXPANDED
            maxWidth >= 600.dp -> MEDIUM
            else -> COMPACT
        }
    }
}
