package com.example.fitapp.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.Dp
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.fitapp.ui.theme.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.fitapp.ui.theme.FitTheme
import com.example.fitapp.ui.theme.glassSurface
import com.example.fitapp.ui.theme.isGlassActive

// One selected-state language for every switcher and chip in the app: a tinted
// accent pill with an accent label and a check mark (the Body tab's Front/Back look).
@Composable
private fun selectedTint(): Color {
    val colors = FitTheme.colors
    return colors.primaryAccent.copy(alpha = if (colors.isDark) 0.28f else 0.15f)
}

/**
 * Pill-shaped switcher for 2-4 mutually exclusive views (Front / Back, Rule Builder / AI Coach,
 * Dark / OLED / Light). [fillWidth] stretches the options to share the full width.
 * With no [icon] the selected option shows a check mark.
 */
@Composable
fun <T> FitSegmentedControl(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    icon: ((T) -> ImageVector?)? = null,
    fillWidth: Boolean = false
) {
    val colors = FitTheme.colors
    val tint = selectedTint()
    Row(
        modifier = modifier
            .glassSurface(fallback = colors.surfaceElevated, borderColor = colors.border, interactive = false)
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            val itemModifier = if (fillWidth) Modifier.weight(1f) else Modifier
            val leading = icon?.invoke(option) ?: if (isSelected) Icons.Default.Check else null
            Row(
                modifier = itemModifier
                    .clip(CircleShape)
                    .background(if (isSelected) tint else Color.Transparent)
                    .selectable(
                        selected = isSelected,
                        role = Role.Tab,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onSelect(option) }
                    )
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (leading != null) {
                    Icon(
                        imageVector = leading,
                        contentDescription = null,
                        tint = if (isSelected) colors.primaryAccent else colors.textSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = label(option),
                    fontSize = 14.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isSelected) colors.primaryAccent else colors.textSecondary
                )
            }
        }
    }
}

/**
 * Primary / secondary action button. Glass (accent-tinted when [accent]) next to the glass tab bar,
 * the flat accent or tonal fill inside sheets and dialogs where glass cannot sample the page.
 */
@Composable
fun FitButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Boolean = true,
    enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit
) {
    val colors = FitTheme.colors
    if (isGlassActive()) {
        val source = remember { MutableInteractionSource() }
        WithoutRippleOnGlass {
            Button(
                onClick = onClick,
                enabled = enabled,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.Transparent,
                    contentColor = colors.textPrimary,
                    disabledContainerColor = Color.Transparent,
                    disabledContentColor = colors.textMuted
                ),
                elevation = null,
                contentPadding = contentPadding,
                interactionSource = source,
                modifier = modifier.glassSurface(
                    fallback = Color.Transparent,
                    borderColor = Color.Transparent,
                    tint = if (accent) colors.primaryAccent.copy(alpha = 0.55f) else null,
                    interactionSource = source
                ),
                content = content
            )
        }
    } else if (accent) {
        // Frosted accent: translucent tint + sheen + rim instead of a solid slab.
        Button(
            onClick = onClick,
            enabled = enabled,
            colors = ButtonDefaults.buttonColors(
                containerColor = Color.Transparent,
                contentColor = colors.textPrimary,
                disabledContainerColor = Color.Transparent,
                disabledContentColor = colors.textMuted
            ),
            elevation = null,
            contentPadding = contentPadding,
            modifier = modifier.frosted(
                shape = CircleShape,
                tint = colors.primaryAccent,
                tintAlpha = if (enabled) 0.9f else 0.3f
            ),
            content = content
        )
    } else {
        FilledTonalButton(
            onClick = onClick,
            enabled = enabled,
            contentPadding = contentPadding,
            modifier = modifier,
            content = content
        )
    }
}

/**
 * Filter / selection chip. Same language as [FitSegmentedControl]: tinted accent pill with a
 * check when selected, plain outlined pill otherwise. Use it for filters, quick actions and toggles.
 * 36dp tall (Material's FilterChip forces 48dp, which inflated every row).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FitChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    trailingIcon: ImageVector? = null
) {
    val colors = FitTheme.colors
    val contentColor = if (selected) colors.primaryAccent else colors.textSecondary
    val leading = if (selected) Icons.Default.Check else leadingIcon
    val glass = isGlassActive()
    val source = remember { MutableInteractionSource() }
    // Surface pads itself out to the 48dp touch target, which made the chip a tall circle.
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
    WithoutRippleOnGlass {
    Surface(
        selected = selected,
        onClick = onClick,
        interactionSource = source,
        shape = CircleShape,
        color = Color.Transparent,
        border = null,
        modifier = modifier
            .height(30.dp)
            .then(
                if (glass) Modifier.glassSurface(
                    fallback = Color.Transparent,
                    borderColor = Color.Transparent,
                    tint = if (selected) colors.primaryAccent.copy(alpha = 0.35f) else null,
                    interactionSource = source
                ) else Modifier.frosted(
                    shape = CircleShape,
                    tint = if (selected) colors.primaryAccent else colors.surfaceElevated,
                    tintAlpha = if (selected) 0.4f else 0.9f
                )
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leading != null) {
                Icon(leading, contentDescription = null, tint = contentColor, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(5.dp))
            }
            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = contentColor
            )
            if (trailingIcon != null) {
                Spacer(modifier = Modifier.width(4.dp))
                Icon(trailingIcon, contentDescription = null, tint = contentColor, modifier = Modifier.size(14.dp))
            }
        }
    }
    }
    }
}
