package com.example.fitapp.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.example.fitapp.data.ExerciseCatalog
import com.example.fitapp.model.AssetResolver
import com.example.fitapp.model.Exercise
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.random.Random

/**
 * Shows one exercise per calendar day (same pick for everyone on the same date).
 * Tapping it opens the app on that exercise's detail sheet.
 * The widget re-renders on the updatePeriodMillis cadence, so it rolls over
 * to the new day's exercise within a few hours of midnight.
 */
class ExerciseOfDayWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        ExerciseCatalog.initialize(context.applicationContext)
        val exercise = pickForToday()
        val thumbnail = exercise?.let { withContext(Dispatchers.IO) { loadThumbnail(context, it) } }
        provideContent { Content(context, exercise, thumbnail) }
    }

    private fun pickForToday(): Exercise? {
        // Only exercises with their own bundled animation, so the widget never
        // shows a generic fallback image. Sorted so the pick is stable per day.
        val withImage = ExerciseCatalog.allExercises
            .filter { it.isPrimary && it.imageAsset.substringAfterLast("/") in AssetResolver.BUNDLED_ASSETS }
            .sortedBy { it.id }
        val pool = withImage.ifEmpty { ExerciseCatalog.allExercises.sortedBy { it.id } }
        if (pool.isEmpty()) return null
        return pool[Random(LocalDate.now().toEpochDay()).nextInt(pool.size)]
    }

    private fun loadThumbnail(context: Context, exercise: Exercise): Bitmap? {
        val filename = exercise.displayAssetPath.substringAfterLast("/")
        if (filename.isBlank()) return null
        return try {
            val source = ImageDecoder.createSource(context.assets, "exercises/$filename")
            // Animated AVIF: ImageDecoder returns the first keyframe, which is what we want.
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                // Software bitmap so it can be parceled into RemoteViews; keep it small
                // to stay well under the widget bitmap memory limit.
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val longest = maxOf(info.size.width, info.size.height)
                if (longest > THUMB_PX) {
                    val scale = THUMB_PX.toFloat() / longest
                    decoder.setTargetSize(
                        (info.size.width * scale).toInt().coerceAtLeast(1),
                        (info.size.height * scale).toInt().coerceAtLeast(1)
                    )
                }
            }
        } catch (e: Exception) {
            null
        }
    }

    @Composable
    private fun Content(context: Context, exercise: Exercise?, thumbnail: Bitmap?) {
        val base = GlanceModifier
            .fillMaxSize()
            .background(WidgetStyle.background)
            .cornerRadius(20.dp)
            .padding(12.dp)

        if (exercise == null) {
            Column(modifier = base, verticalAlignment = Alignment.CenterVertically) {
                Text("No exercises available", style = TextStyle(color = WidgetStyle.textSecondary, fontSize = 13.sp))
            }
            return
        }

        Row(
            modifier = base.clickable(actionStartActivity(WidgetLaunch.exerciseIntent(context, exercise.id))),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (thumbnail != null) {
                Image(
                    provider = ImageProvider(thumbnail),
                    contentDescription = exercise.name,
                    contentScale = ContentScale.Crop,
                    modifier = GlanceModifier
                        .size(84.dp)
                        .cornerRadius(14.dp)
                        .background(WidgetStyle.surface)
                )
                Spacer(modifier = GlanceModifier.width(12.dp))
            }
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = "EXERCISE OF THE DAY",
                    style = TextStyle(color = WidgetStyle.accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                )
                Spacer(modifier = GlanceModifier.height(4.dp))
                Text(
                    text = exercise.name,
                    maxLines = 2,
                    style = TextStyle(color = WidgetStyle.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                )
                Spacer(modifier = GlanceModifier.height(2.dp))
                Text(
                    text = "${exercise.muscle} · ${exercise.equipment}",
                    maxLines = 1,
                    style = TextStyle(color = WidgetStyle.textSecondary, fontSize = 12.sp)
                )
                exercise.cues.firstOrNull()?.let { cue ->
                    Spacer(modifier = GlanceModifier.height(4.dp))
                    Text(
                        text = cue,
                        maxLines = 2,
                        style = TextStyle(color = WidgetStyle.textSecondary, fontSize = 11.sp)
                    )
                }
            }
        }
    }

    private companion object {
        const val THUMB_PX = 320
    }
}

class ExerciseOfDayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ExerciseOfDayWidget()
}
