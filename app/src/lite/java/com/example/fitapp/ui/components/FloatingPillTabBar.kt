package com.example.fitapp.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.fitapp.ui.theme.*

import androidx.compose.material.icons.filled.Settings

// How far the bar swells while pressed. 1.03 = 3 %; raise for a bigger jump, 1f for none.
private const val PRESS_SCALE = 1.03f

enum class AppTab(val title: String, val icon: ImageVector, val tag: String) {
    BODY("Body", Icons.Default.AccessibilityNew, "tab_body"),
    WORKOUTS("Workouts", Icons.Default.FitnessCenter, "tab_workouts"),
    GENERATE("Generate", Icons.Default.AutoAwesome, "tab_generate")
}

@Composable
fun FloatingPillTabBar(
    selectedTab: AppTab,
    onTabSelected: (AppTab) -> Unit,
    onToggleTheme: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    showLabels: Boolean = true,
    hazeState: HazeState,
    modifier: Modifier = Modifier
) {
    val colors = FitTheme.colors
    // Frosted blur: heavy blur plus a surface-colored tint so page content behind the bar is
    // softened, not shown through. The press "jump" is done by hand below (PRESS_SCALE).
    val navBlur = remember(colors.surfaceElevated) {
        HazeBlurStyle {
            blurRadius(28.dp)
            noiseFactor(0.04f)
            backgroundColor(colors.surfaceElevated)
            colorEffects(listOf(HazeColorEffect.tint(colors.surfaceElevated.copy(alpha = 0.6f))))
        }
    }
    val navEdge = Color.White.copy(alpha = if (colors.isDark) 0.10f else 0.45f)

    val pillSource = remember { MutableInteractionSource() }
    val settingsSource = remember { MutableInteractionSource() }
    val pillScale by animateFloatAsState(
        targetValue = if (pillSource.collectIsPressedAsState().value) PRESS_SCALE else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
        label = "pill_press"
    )
    val settingsScale by animateFloatAsState(
        targetValue = if (settingsSource.collectIsPressedAsState().value) PRESS_SCALE else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
        label = "settings_press"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        // Container blends the pill and the settings button into one glass surface when close.
        Row(
            modifier = Modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Main Navigation Pill
            Row(
                modifier = Modifier
                    .graphicsLayer { scaleX = pillScale; scaleY = pillScale }
                    .clip(CircleShape)
                    .hazeBlur(input = HazeInput.Sources(hazeState), style = navBlur)
                    .border(1.dp, navEdge, CircleShape)
                    .padding(horizontal = 6.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppTab.entries.forEach { tab ->
                    val isSelected = tab == selectedTab

                    val bgColor by animateColorAsState(
                        targetValue = if (isSelected) colors.primaryAccent else Color.Transparent,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "tab_bg"
                    )
                    val contentColor by animateColorAsState(
                        targetValue = if (isSelected) colors.onPrimaryAccent else colors.textSecondary,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "tab_content"
                    )

                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(bgColor)
                            .animateContentSize()
                            .clickable(
                                interactionSource = pillSource,
                                indication = null
                            ) { onTabSelected(tab) }
                            .padding(horizontal = 14.dp, vertical = 11.dp)
                            .testTag(tab.tag),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.title,
                            tint = contentColor,
                            modifier = Modifier.size(20.dp)
                        )
                        if (showLabels || isSelected) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = tab.title,
                                fontSize = 14.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                color = contentColor
                            )
                        }
                    }
                }
            }

            // Settings & Customization Button
            IconButton(
                onClick = onOpenSettings,
                interactionSource = settingsSource,
                modifier = Modifier
                    .size(52.dp)
                    .graphicsLayer { scaleX = settingsScale; scaleY = settingsScale }
                    .clip(CircleShape)
                    .hazeBlur(input = HazeInput.Sources(hazeState), style = navBlur)
                    .border(1.dp, navEdge, CircleShape)
                    .testTag("settings_btn")
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Open Settings",
                    tint = colors.primaryAccent,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}
