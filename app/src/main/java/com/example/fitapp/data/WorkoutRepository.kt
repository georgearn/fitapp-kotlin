package com.example.fitapp.data

import android.content.Context
import android.content.SharedPreferences
import com.example.fitapp.model.Workout
import com.example.fitapp.model.WorkoutExercise
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class WorkoutRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("fitapp_workouts_prefs", Context.MODE_PRIVATE)

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }

    private val _workouts = MutableStateFlow<List<Workout>>(emptyList())
    val workouts: StateFlow<List<Workout>> = _workouts.asStateFlow()

    init {
        loadWorkouts()
    }

    private fun loadWorkouts() {
        val storedJson = prefs.getString("saved_workouts_list", null)
        if (storedJson.isNullOrBlank()) {
            _workouts.value = emptyList()
        } else {
            try {
                val list = json.decodeFromString<List<Workout>>(storedJson)
                // Filter out any preset workouts as requested by user
                val nonPresets = list.filterNot { it.isPreset }
                _workouts.value = nonPresets
                if (nonPresets.size != list.size) {
                    saveToDisk(nonPresets)
                }
            } catch (e: Exception) {
                _workouts.value = emptyList()
            }
        }
    }

    private fun saveToDisk(list: List<Workout>) {
        try {
            val str = json.encodeToString(list)
            prefs.edit().putString("saved_workouts_list", str).apply()
        } catch (e: Exception) {
            // Persisting failed: the in-memory list stays current for this session.
        }
    }

    fun saveWorkout(workout: Workout) {
        val current = _workouts.value.toMutableList()
        val index = current.indexOfFirst { it.id == workout.id }
        if (index >= 0) {
            current[index] = workout
        } else {
            current.add(0, workout)
        }
        _workouts.value = current
        saveToDisk(current)
    }

    fun deleteWorkout(workoutId: String) {
        val updated = _workouts.value.filterNot { it.id == workoutId }
        _workouts.value = updated
        saveToDisk(updated)
    }

    fun toggleFavorite(workoutId: String) {
        val updated = _workouts.value.map {
            if (it.id == workoutId) it.copy(isFavorite = !it.isFavorite) else it
        }
        _workouts.value = updated
        saveToDisk(updated)
    }

    fun addExerciseToWorkout(workoutId: String, exercise: WorkoutExercise) {
        val current = _workouts.value.toMutableList()
        val index = current.indexOfFirst { it.id == workoutId }
        if (index >= 0) {
            val target = current[index]
            val updatedExercises = target.exercises + exercise
            val updatedMuscles = (target.targetMuscles + exercise.muscle).distinct()
            current[index] = target.copy(exercises = updatedExercises, targetMuscles = updatedMuscles)
            _workouts.value = current
            saveToDisk(current)
        }
    }
}
