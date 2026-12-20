package com.example.fitapp.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import com.example.fitapp.data.BodyMapping
import com.example.fitapp.ui.theme.FitTheme

enum class BodyOrientation {
    FRONT, BACK
}

/** Fill + stroke recipe resolved for one [PStyle] under one theme. */
private data class DrawSpec(
    val fillColor: Color?,
    val fillAlpha: Float,
    val strokeColor: Color,
    val strokeWidth: Float,
    val strokeAlpha: Float
)

private val ACCENT = Color(0xFF28E5FF)

private fun specFor(style: PStyle, isDark: Boolean): DrawSpec = when (style) {
    PStyle.SHADE_A -> if (isDark)
        DrawSpec(Color(0xFF16303A), 1f, Color(0xFF39C6D9), 0.8f, 0.55f)
    else
        DrawSpec(Color(0xFFD2E3E6), 1f, Color(0xFF0E93A3), 0.8f, 0.55f)

    PStyle.SHADE_B -> if (isDark)
        DrawSpec(Color(0xFF0E1C22), 1f, Color(0xFF39C6D9), 1f, 0.5f)
    else
        DrawSpec(Color(0xFFE6EEF0), 1f, Color(0xFF0E93A3), 1f, 0.5f)

    PStyle.OUTLINE -> if (isDark)
        DrawSpec(Color(0xFF0E1C22), 1f, Color(0xFF39C6D9), 2.4f, 0.9f)
    else
        DrawSpec(Color(0xFFE6EEF0), 1f, Color(0xFF0E93A3), 2.4f, 0.9f)

    PStyle.GLOW -> DrawSpec(null, 0f, ACCENT, 10f, 0.25f)

    PStyle.HILITE -> if (isDark)
        DrawSpec(ACCENT, 0.9f, Color(0xFFBFF8FF), 1.2f, 1f)
    else
        DrawSpec(ACCENT, 0.9f, Color(0xFF0A4D57), 1.2f, 1f)
}

/**
 * AnatomicalBodyMap:
 * Renders the anatomical muscle body diagram entirely in Compose — the SVG path
 * geometry (extracted once into [BodyPathData]) is drawn straight to a Canvas via
 * PathParser instead of loading SVG assets. Same pixel-accurate hit testing against
 * the precomputed hit-grid, same neon cyan highlight, no SVG files shipped in the APK.
 */
@Composable
fun AnatomicalBodyMap(
    isFront: Boolean,
    selectedMuscle: String?,
    // null means the tap missed every muscle region (including a tap
    // entirely outside the rendered body silhouette) — callers can use that
    // to clear the current selection.
    onMuscleTapped: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val colors = FitTheme.colors
    val isDark = colors.isDark

    LaunchedEffect(Unit) {
        BodyMapping.initialize(context)
    }

    val highlightSlug = remember(selectedMuscle) {
        selectedMuscle
            ?.let { BodyMapping.mapToAppMuscleGroup(it) }
            ?.lowercase()
            ?.replace(' ', '_')
    }

    val basePaths = remember(isFront) {
        BodyPathCache.resolve(if (isFront) BodyPathData.frontBase else BodyPathData.backBase)
    }
    val highlightPaths = remember(isFront, highlightSlug) {
        val map = if (isFront) BodyPathData.frontHighlights else BodyPathData.backHighlights
        val raw = highlightSlug?.let { map[it] }
        if (raw != null) BodyPathCache.resolve(raw) else emptyList()
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("anatomical_body_container"),
        contentAlignment = Alignment.Center
    ) {
        val containerWidthPx = constraints.maxWidth.toFloat()
        val containerHeightPx = constraints.maxHeight.toFloat()

        // 724 x 1448 aspect ratio (0.5) from the original SVG viewBox
        val svgAspect = 724f / 1448f
        val containerAspect = if (containerHeightPx > 0) containerWidthPx / containerHeightPx else svgAspect

        val (renderedW, renderedH, offsetX, offsetY) = if (containerAspect > svgAspect) {
            // Height constrained
            val h = containerHeightPx
            val w = h * svgAspect
            val ox = (containerWidthPx - w) / 2f
            listOf(w, h, ox, 0f)
        } else {
            // Width constrained
            val w = containerWidthPx
            val h = if (svgAspect > 0) w / svgAspect else containerHeightPx
            val oy = (containerHeightPx - h) / 2f
            listOf(w, h, 0f, oy)
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(isFront, selectedMuscle) {
                    detectTapGestures { tapOffset ->
                        val localX = tapOffset.x - offsetX
                        val localY = tapOffset.y - offsetY

                        if (renderedW > 0 && renderedH > 0 &&
                            localX in 0f..renderedW && localY in 0f..renderedH
                        ) {
                            val xInView = (localX / renderedW) * 724f
                            val svgX = xInView + (if (isFront) 0f else 724f)
                            val svgY = (localY / renderedH) * 1448f
                            val hit = BodyMapping.hitTest(isFront, svgX, svgY)
                            onMuscleTapped(hit)
                        } else {
                            // Tapped in the empty margin outside the body silhouette entirely.
                            onMuscleTapped(null)
                        }
                    }
                }
                .testTag("anatomical_body_touch_overlay")
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("anatomical_body_canvas")
            ) {
                if (renderedW <= 0f || renderedH <= 0f) return@Canvas
                val scaleX = renderedW / 724f
                val scaleY = renderedH / 1448f

                withTransform({
                    translate(offsetX, offsetY)
                    scale(scaleX, scaleY, pivot = Offset.Zero)
                    // back.svg's own source viewBox is "724 0 724 1448" — its path
                    // data is authored in x∈[724,1448], not [0,724] like front.svg.
                    // Shift it back into the local 0..724 space we draw in.
                    if (!isFront) translate(-724f, 0f)
                }) {
                    for ((path, style) in basePaths) {
                        val spec = specFor(style, isDark)
                        if (spec.fillColor != null) {
                            drawPath(path, color = spec.fillColor, alpha = spec.fillAlpha, style = Fill)
                        }
                        drawPath(
                            path,
                            color = spec.strokeColor,
                            alpha = spec.strokeAlpha,
                            style = Stroke(width = spec.strokeWidth)
                        )
                    }
                    for ((path, style) in highlightPaths) {
                        val spec = specFor(style, isDark)
                        if (spec.fillColor != null) {
                            drawPath(path, color = spec.fillColor, alpha = spec.fillAlpha, style = Fill)
                        }
                        drawPath(
                            path,
                            color = spec.strokeColor,
                            alpha = spec.strokeAlpha,
                            style = Stroke(width = spec.strokeWidth)
                        )
                    }
                }
            }
        }
    }
}
