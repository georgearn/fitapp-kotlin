package com.example.fitapp.widget

import androidx.compose.ui.graphics.Color
import androidx.glance.unit.ColorProvider

// Fixed dark palette matching the app's default dark theme (see res/values/colors.xml).
internal object WidgetStyle {
    val background = ColorProvider(Color(0xFF0D1117))
    val surface = ColorProvider(Color(0xFF161B22))
    val accent = ColorProvider(Color(0xFF00E5FF))
    val textPrimary = ColorProvider(Color(0xFFF0F6FC))
    val textSecondary = ColorProvider(Color(0xFF8B949E))
}
