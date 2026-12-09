package com.example.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

object ThemeTokens {

    // Core Apple HIG / OLED Palette
    val OledBlack = Color(0xFF000000)
    val ElevatedSurface = Color(0xFF1C1C1E)
    val ElevatedSurfaceSecondary = Color(0xFF2C2C2E)
    val CrimsonAccent = Color(0xFFFA2D48)
    val CrimsonFill = Color(0xFFD91E3A)
    val CrimsonText = Color(0xFFFF5A70)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFF8E8E93)
    val HairlineDivider = Color(0x14FFFFFF) // rgba(255, 255, 255, 0.08)
    val BackdropScrim = Color(0x80000000) // Color.Black.copy(alpha = 0.50f)
    val GlassTintDark = Color(0x88141416)
    val GlassSurfaceDark = Color(0x991C1C1E)
    val GlassBorderHighlight = Color(0x2EFFFFFF)

    // Blur Radii
    val FullBleedCoverBlurRadius = 75.dp
    val GlassBubbleBlurRadius = 24.dp

    // Corner Radii
    val ThumbCornerRadius = 6.dp
    val MiniPlayerCornerRadius = 18.dp
    val ExpandedCoverCornerRadius = 18.dp
    val SheetCornerRadius = 24.dp
    val NavPillCornerRadius = 32.dp
    val ControlCornerRadius = 14.dp

    // Safe-Area & Layout Spacing
    val ScreenHorizontalPadding = 16.dp
    val ThumbSize = 48.dp
    val DockedLyricsCoverSize = 44.dp
    val ExpandedCoverMaxSize = 310.dp
    val DividerIndent = 76.dp
    val DividerThickness = 0.5.dp
    val TrackRowEndPaddingForRail = 28.dp
    val MiniPlayerHeight = 64.dp
    val MiniPlayerHorizontalMargin = 16.dp
    val NavBarHeight = 62.dp
    val NavBarHorizontalMargin = 20.dp
    val BottomDockGap = 10.dp
    val MiniPlayerSwipeThreshold = 72.dp

    // 120Hz / 144Hz Interruptible Spring Physics
    const val DefaultSpringDamping = 0.78f
    const val DefaultSpringStiffness = Spring.StiffnessMediumLow
    const val MorphSheetSpringDamping = 0.86f
    const val MorphSheetSpringStiffness = 175f

    fun <T> fluidSpring(
        dampingRatio: Float = DefaultSpringDamping,
        stiffness: Float = DefaultSpringStiffness,
    ): SpringSpec<T> = spring(
        dampingRatio = dampingRatio,
        stiffness = stiffness,
    )

    fun <T> morphSheetSpring(): SpringSpec<T> = spring(
        dampingRatio = MorphSheetSpringDamping,
        stiffness = MorphSheetSpringStiffness,
    )

    fun fluidIntOffsetSpring(
        dampingRatio: Float = 0.82f,
        stiffness: Float = Spring.StiffnessMediumLow,
    ): SpringSpec<IntOffset> = spring(
        dampingRatio = dampingRatio,
        stiffness = stiffness,
    )

    fun <T> snappySpring(): SpringSpec<T> = spring(
        dampingRatio = 0.85f,
        stiffness = Spring.StiffnessMedium,
    )
}
