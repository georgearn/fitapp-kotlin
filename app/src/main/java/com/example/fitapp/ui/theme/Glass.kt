package com.example.fitapp.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * Height the floating tab bar covers at the bottom. Pages run under the bar, so a fixed
 * (non-scrolling) page pads by this much; scrolling lists use their own contentPadding.
 */
val LocalBottomBarInset = compositionLocalOf { 0.dp }

/**
 * Flat frosted surface for in-page controls. Real backdrop blur is reserved for the tab bar
 * (see FloatingPillTabBar), so these only fill with [fallback] and draw a hairline edge.
 * [borderColor], [tint] and the press parameters are kept so callers don't change.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun Modifier.glassSurface(
    fallback: Color,
    borderColor: Color,
    shape: CornerBasedShape = CircleShape,
    tint: Color? = null,
    interactive: Boolean = false,
    interactionSource: InteractionSource? = null
): Modifier = frosted(shape, fallback, tintAlpha = 0.9f)

/**
 * Minimal stand-in for glass inside page content and sheets: a flat translucent [tint] fill
 * and a faint hairline edge. No gradients, no backdrop sampling, so nothing to artifact.
 */
@Composable
fun Modifier.frosted(
    shape: Shape,
    tint: Color,
    tintAlpha: Float = 0.30f
): Modifier {
    val dark = FitTheme.colors.isDark
    return this
        .clip(shape)
        .background(tint.copy(alpha = tint.alpha * tintAlpha))
        .border(1.dp, Color.White.copy(alpha = if (dark) 0.10f else 0.45f), shape)
}

/** Kept for call sites written when pages could host real glass; the ripple now always shows. */
@Composable
fun WithoutRippleOnGlass(content: @Composable () -> Unit) = content()

/** Always false: only the tab bar draws a real backdrop blur. */
@Composable
fun isGlassActive(): Boolean = false
