package com.example.fitapp.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.GridCells
import androidx.glance.appwidget.lazy.LazyVerticalGrid
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.example.fitapp.generator.WorkoutGenerator

/** One tap on a preset opens Generate with that preset applied and variations generated. */
class QuickGenerateWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val presets = WorkoutGenerator.PRESET_ROUTINES.keys.toList()
        provideContent { Content(context, presets) }
    }

    @Composable
    private fun Content(context: Context, presets: List<String>) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(WidgetStyle.background)
                .cornerRadius(20.dp)
                .padding(12.dp)
        ) {
            Text(
                text = "QUICK GENERATE",
                style = TextStyle(
                    color = WidgetStyle.accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                ),
                modifier = GlanceModifier.padding(start = 4.dp, bottom = 8.dp)
            )
            LazyVerticalGrid(
                gridCells = GridCells.Fixed(2),
                modifier = GlanceModifier.fillMaxSize()
            ) {
                items(presets, itemId = { it.hashCode().toLong() }) { preset ->
                    Column(modifier = GlanceModifier.padding(3.dp)) {
                        Box(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .height(40.dp)
                                .background(WidgetStyle.surface)
                                .cornerRadius(12.dp)
                                .clickable(actionStartActivity(WidgetLaunch.presetIntent(context, preset))),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = preset,
                                maxLines = 1,
                                style = TextStyle(
                                    color = WidgetStyle.textPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

class QuickGenerateWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QuickGenerateWidget()
}
