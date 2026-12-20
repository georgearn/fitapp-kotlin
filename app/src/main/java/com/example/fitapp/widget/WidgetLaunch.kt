package com.example.fitapp.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.fitapp.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Bridge between home screen widget taps and the Compose UI.
 *
 * Widgets launch MainActivity with an extra; MainActivity hands the intent to
 * [handle], and the relevant screen collects the pending request, acts on it,
 * then consumes it so it only fires once.
 */
object WidgetLaunch {

    private const val EXTRA_PRESET = "com.example.fitapp.widget.PRESET"
    private const val EXTRA_EXERCISE_ID = "com.example.fitapp.widget.EXERCISE_ID"

    private val _pendingPreset = MutableStateFlow<String?>(null)
    val pendingPreset: StateFlow<String?> = _pendingPreset.asStateFlow()

    private val _pendingExerciseId = MutableStateFlow<String?>(null)
    val pendingExerciseId: StateFlow<String?> = _pendingExerciseId.asStateFlow()

    fun presetIntent(context: Context, presetName: String): Intent =
        baseIntent(context)
            // Unique data URI so each preset gets its own PendingIntent
            // (extras alone don't make PendingIntents distinct).
            .setData(Uri.parse("fitapp://widget/preset/${Uri.encode(presetName)}"))
            .putExtra(EXTRA_PRESET, presetName)

    fun exerciseIntent(context: Context, exerciseId: String): Intent =
        baseIntent(context)
            .setData(Uri.parse("fitapp://widget/exercise/${Uri.encode(exerciseId)}"))
            .putExtra(EXTRA_EXERCISE_ID, exerciseId)

    fun handle(intent: Intent?) {
        intent ?: return
        intent.getStringExtra(EXTRA_PRESET)?.let { _pendingPreset.value = it }
        intent.getStringExtra(EXTRA_EXERCISE_ID)?.let { _pendingExerciseId.value = it }
    }

    fun consumePreset() {
        _pendingPreset.value = null
    }

    fun consumeExercise() {
        _pendingExerciseId.value = null
    }

    private fun baseIntent(context: Context): Intent =
        Intent(context, MainActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        )
}
