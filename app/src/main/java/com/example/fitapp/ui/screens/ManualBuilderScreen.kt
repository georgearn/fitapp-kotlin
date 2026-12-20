package com.example.fitapp.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.fitapp.data.ExerciseCatalog
import com.example.fitapp.generator.WorkoutIntent
import com.example.fitapp.generator.WorkoutPlanner
import com.example.fitapp.model.Exercise
import com.example.fitapp.model.Workout
import com.example.fitapp.model.WorkoutExercise
import com.example.fitapp.ui.components.ExerciseDetailSheet
import com.example.fitapp.ui.components.ExerciseSearchField
import com.example.fitapp.ui.components.equipmentOptionsFromCatalog
import com.example.fitapp.ui.components.FitChip
import com.example.fitapp.ui.theme.*
import kotlinx.coroutines.launch
import java.util.UUID

// Sets / reps / rest are fixed by design; the builder only chooses WHICH exercises.
private const val DEFAULT_SETS = 3
private const val DEFAULT_REPS = "10-12"
private const val DEFAULT_REST_SEC = 60
private const val SUGGEST_COUNT = 5
private const val WIDE_LAYOUT_MIN_DP = 840

private val MUSCLE_FILTERS = listOf(
    "Chest", "Upper Back", "Lower Back", "Traps", "Shoulders", "Neck", "Biceps", "Triceps",
    "Forearms", "Core", "Obliques", "Legs", "Adductors", "Glutes", "Calves"
)

private fun Exercise.toWorkoutExercise() = WorkoutExercise(
    exerciseId = id,
    exerciseName = name,
    muscle = muscle,
    equipment = equipment,
    sets = DEFAULT_SETS,
    reps = DEFAULT_REPS,
    restSec = DEFAULT_REST_SEC,
    imageAsset = imageAsset
)

private fun estimateMinutes(exercises: List<Exercise>): Int =
    Workout(name = "", exercises = exercises.map { it.toWorkoutExercise() }).estimatedMinutes

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ManualBuilderScreen(
    initialWorkout: Workout? = null,
    onDismiss: () -> Unit,
    onSaveWorkout: (Workout) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FitTheme.colors
    val isEditing = initialWorkout != null
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var searchQuery by remember { mutableStateOf("") }
    val selectedMuscles = remember { mutableStateListOf<String>() }
    val selectedEquipment = remember { mutableStateListOf<String>() }

    var routineName by remember { mutableStateOf(initialWorkout?.name ?: "") }
    var routineNote by remember { mutableStateOf(initialWorkout?.note ?: "") }
    var previewExercise by remember { mutableStateOf<Exercise?>(null) }
    var showReview by remember { mutableStateOf(false) }
    var showEquipmentSheet by remember { mutableStateOf(false) }

    val addedExercises = remember {
        mutableStateListOf<Exercise>().apply {
            if (initialWorkout != null) {
                addAll(
                    initialWorkout.exercises.map { we ->
                        ExerciseCatalog.getById(we.exerciseId) ?: Exercise(
                            id = we.exerciseId,
                            name = we.exerciseName,
                            muscle = we.muscle,
                            equipment = we.equipment,
                            imageAsset = we.imageAsset
                        )
                    }
                )
            }
        }
    }

    val equipmentOptions = remember { equipmentOptionsFromCatalog() }

    // Search, muscles and equipment all narrow the same list.
    val filteredExercises by remember {
        derivedStateOf {
            val base = if (searchQuery.isBlank()) ExerciseCatalog.allExercises else ExerciseCatalog.search(searchQuery)
            base.filter { ex ->
                (selectedMuscles.isEmpty() || selectedMuscles.any { it.equals(ex.muscle, ignoreCase = true) }) &&
                    (selectedEquipment.isEmpty() ||
                        ex.equipmentList.any { e -> selectedEquipment.any { it.equals(e, ignoreCase = true) } })
            }
        }
    }
    val hasActiveFilters = searchQuery.isNotBlank() || selectedMuscles.isNotEmpty() || selectedEquipment.isNotEmpty()

    fun clearFilters() {
        searchQuery = ""
        selectedMuscles.clear()
        selectedEquipment.clear()
    }

    fun toggleExercise(exercise: Exercise) {
        val index = addedExercises.indexOfFirst { it.id == exercise.id }
        if (index >= 0) addedExercises.removeAt(index) else addedExercises.add(exercise)
    }

    // Same library planner the AI modes use: picks a balanced set for the
    // selected muscles / equipment, skipping anything already in the routine.
    fun suggest() {
        val intent = WorkoutIntent(
            muscles = selectedMuscles.toList().ifEmpty { WorkoutPlanner.FULL_BODY_MUSCLES },
            equipment = selectedEquipment.toSet(),
            fullBody = selectedMuscles.isEmpty(),
            totalExercises = SUGGEST_COUNT,
            recognized = true
        )
        val pool = ExerciseCatalog.allExercises.filter { c -> addedExercises.none { it.id == c.id } }
        val picks = WorkoutPlanner.enforce(WorkoutPlanner.plan(intent, pool, SUGGEST_COUNT, 1), emptyList())
        if (picks.isEmpty()) {
            scope.launch { snackbarHostState.showSnackbar("No more matching exercises") }
        } else {
            addedExercises.addAll(picks)
        }
    }

    fun save() {
        if (addedExercises.isEmpty()) return
        // Keep the original prescription for exercises that were already in the routine.
        val existing = initialWorkout?.exercises?.associateBy { it.exerciseId }.orEmpty()
        val workoutExercises = addedExercises.map { existing[it.id] ?: it.toWorkoutExercise() }
        val muscles = addedExercises.map { it.muscle }.distinct()
        val fallbackName = initialWorkout?.name?.takeIf { it.isNotBlank() }
            ?: "${muscles.take(2).joinToString(" & ")} Routine"
        onSaveWorkout(
            Workout(
                id = if (initialWorkout != null && !initialWorkout.isPreset) initialWorkout.id else UUID.randomUUID().toString(),
                name = routineName.ifBlank { fallbackName },
                targetMuscles = muscles,
                exercises = workoutExercises,
                isFavorite = initialWorkout?.isFavorite ?: false,
                isPreset = false,
                note = routineNote.ifBlank { "Compilation of ${workoutExercises.size} exercises" }
            )
        )
        onDismiss()
    }

    val isWide = LocalConfiguration.current.screenWidthDp >= WIDE_LAYOUT_MIN_DP

    Scaffold(
        containerColor = colors.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss, modifier = Modifier.testTag("manual_builder_back_btn")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
                }
                TextField(
                    value = routineName,
                    onValueChange = { routineName = it },
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = if (isEditing) "Routine name" else "Untitled routine",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textMuted
                        )
                    },
                    textStyle = MaterialTheme.typography.titleMedium.copy(color = colors.textPrimary),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = colors.primaryAccent,
                        unfocusedIndicatorColor = Color.Transparent,
                        cursorColor = colors.primaryAccent
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("manual_builder_title_input")
                )
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = { save() },
                    enabled = addedExercises.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primaryAccent,
                        contentColor = colors.onPrimaryAccent
                    ),
                    modifier = Modifier.testTag("save_workout_final_btn")
                ) {
                    Text(if (isEditing) "Save changes" else "Save")
                }
                Spacer(modifier = Modifier.width(8.dp))
            }
        },
        bottomBar = {
            if (!isWide) {
                WorkoutTray(
                    exercises = addedExercises,
                    onClick = { showReview = true }
                )
            }
        },
        modifier = modifier.testTag("manual_builder_screen")
    ) { innerPadding ->
        Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            LibraryPane(
                searchQuery = searchQuery,
                onSearchChange = { searchQuery = it },
                selectedMuscles = selectedMuscles,
                equipmentCount = selectedEquipment.size,
                hasActiveFilters = hasActiveFilters,
                exercises = filteredExercises,
                addedIds = addedExercises.map { it.id }.toSet(),
                onToggle = { toggleExercise(it) },
                onPreview = { previewExercise = it },
                onOpenEquipment = { showEquipmentSheet = true },
                onClearFilters = { clearFilters() },
                onSuggest = { suggest() },
                modifier = Modifier.weight(1f)
            )
            if (isWide) {
                VerticalDivider(color = colors.border)
                Column(modifier = Modifier.width(380.dp).fillMaxHeight().padding(16.dp)) {
                    WorkoutReview(
                        exercises = addedExercises,
                        note = routineNote,
                        onNoteChange = { routineNote = it },
                        onSave = { save() },
                        saveTag = "save_workout_pane_btn",
                        snackbarHostState = snackbarHostState,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    if (showReview && !isWide) {
        val reviewSnackbar = remember { SnackbarHostState() }
        // The sheet is anchored to the bottom and grows with its content, so capping the
        // content keeps its top edge below the status bar (edge-to-edge draws under it).
        val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val maxSheetContent = LocalConfiguration.current.screenHeightDp.dp - topInset - bottomInset - 72.dp
        ModalBottomSheet(
            onDismissRequest = { showReview = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = colors.surface
        ) {
            Column(
                modifier = Modifier
                    .heightIn(max = maxSheetContent)
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 16.dp)
            ) {
                WorkoutReview(
                    exercises = addedExercises,
                    note = routineNote,
                    onNoteChange = { routineNote = it },
                    onSave = {
                        showReview = false
                        save()
                    },
                    saveTag = "save_workout_sheet_btn",
                    snackbarHostState = reviewSnackbar
                )
            }
        }
    }

    if (showEquipmentSheet) {
        ModalBottomSheet(
            onDismissRequest = { showEquipmentSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = colors.surface
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, bottom = 24.dp)
            ) {
                Text(
                    text = "Equipment",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    text = "Leave empty to allow any equipment.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    equipmentOptions.forEach { option ->
                        val selected = selectedEquipment.contains(option)
                        FitChip(
                            label = option,
                            selected = selected,
                            onClick = { if (selected) selectedEquipment.remove(option) else selectedEquipment.add(option) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
                Button(
                    onClick = { showEquipmentSheet = false },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primaryAccent,
                        contentColor = colors.onPrimaryAccent
                    )
                ) {
                    Text("Done", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    previewExercise?.let { exercise ->
        ExerciseDetailSheet(
            exercise = exercise,
            onDismiss = { previewExercise = null },
            onAddToWorkout = { selected ->
                if (addedExercises.none { it.id == selected.id }) addedExercises.add(selected)
                previewExercise = null
            }
        )
    }
}

/** Search, muscle chips, equipment / suggest actions and the result list. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun LibraryPane(
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    selectedMuscles: MutableList<String>,
    equipmentCount: Int,
    hasActiveFilters: Boolean,
    exercises: List<Exercise>,
    addedIds: Set<String>,
    onToggle: (Exercise) -> Unit,
    onPreview: (Exercise) -> Unit,
    onOpenEquipment: () -> Unit,
    onClearFilters: () -> Unit,
    onSuggest: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FitTheme.colors

    Column(modifier = modifier) {
        ExerciseSearchField(
            value = searchQuery,
            onValueChange = onSearchChange,
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .testTag("manual_builder_search_input")
        )

        // One scrolling row instead of two wrapped blocks of chips.
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                FitChip(
                    label = "All",
                    selected = selectedMuscles.isEmpty(),
                    onClick = { selectedMuscles.clear() }
                )
            }
            items(MUSCLE_FILTERS) { muscle ->
                val selected = selectedMuscles.contains(muscle)
                FitChip(
                    label = muscle,
                    selected = selected,
                    onClick = { if (selected) selectedMuscles.remove(muscle) else selectedMuscles.add(muscle) }
                )
            }
        }

        FlowRow(
            modifier = Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            FitChip(
                label = if (equipmentCount == 0) "Equipment: any" else "Equipment · $equipmentCount",
                selected = equipmentCount > 0,
                onClick = onOpenEquipment,
                leadingIcon = Icons.Default.FitnessCenter
            )
            FitChip(
                label = "Suggest $SUGGEST_COUNT",
                selected = false,
                onClick = onSuggest,
                leadingIcon = Icons.Default.AutoAwesome,
                modifier = Modifier.testTag("manual_builder_suggest_btn")
            )
            if (hasActiveFilters) {
                TextButton(onClick = onClearFilters, modifier = Modifier.testTag("manual_builder_reset_btn")) {
                    Text("Clear filters", color = colors.primaryAccent)
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Text(
                    text = "${exercises.size} exercises",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.textSecondary,
                    modifier = Modifier.semantics { heading() }
                )
            }
            if (exercises.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("No exercises match", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                        TextButton(onClick = onClearFilters) { Text("Clear filters", color = colors.primaryAccent) }
                    }
                }
            }
            items(exercises, key = { it.id }) { exercise ->
                LibraryRow(
                    exercise = exercise,
                    isAdded = exercise.id in addedIds,
                    onToggle = { onToggle(exercise) },
                    onPreview = { onPreview(exercise) }
                )
            }
        }
    }
}

@Composable
private fun LibraryRow(
    exercise: Exercise,
    isAdded: Boolean,
    onToggle: () -> Unit,
    onPreview: () -> Unit
) {
    val colors = FitTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(if (isAdded) colors.primaryAccent.copy(alpha = 0.10f) else colors.surface)
            .clickable(onClick = onPreview)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ExerciseThumb(exercise, size = 56)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = exercise.name,
                style = MaterialTheme.typography.titleSmall,
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${exercise.muscle} · ${exercise.equipment}",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        // 48dp target; tapping again removes, so an exercise can't be added twice.
        IconButton(
            onClick = onToggle,
            modifier = Modifier.size(48.dp).testTag("add_exercise_to_builder_${exercise.id}")
        ) {
            if (isAdded) {
                Icon(
                    Icons.Default.CheckCircle,
                    contentDescription = "Remove ${exercise.name} from workout",
                    tint = colors.primaryAccent
                )
            } else {
                Icon(
                    Icons.Default.AddCircleOutline,
                    contentDescription = "Add ${exercise.name} to workout",
                    tint = colors.textSecondary
                )
            }
        }
    }
}

/** Always-visible summary of the routine; tapping opens the full review. */
@Composable
private fun WorkoutTray(exercises: List<Exercise>, onClick: () -> Unit) {
    val colors = FitTheme.colors
    Surface(
        color = colors.surfaceElevated,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        tonalElevation = 3.dp,
        modifier = Modifier.fillMaxWidth().clickable(enabled = exercises.isNotEmpty(), onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp)
                .defaultMinSize(minHeight = 40.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                if (exercises.isEmpty()) {
                    Text("Your workout is empty", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                    Text("Tap + on an exercise to add it", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                } else {
                    Text(
                        text = "${exercises.size} ${if (exercises.size == 1) "exercise" else "exercises"} · ~${estimateMinutes(exercises)} min",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.textPrimary
                    )
                    Text(
                        text = exercises.map { it.muscle }.distinct().joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (exercises.isNotEmpty()) {
                Text("Review", style = MaterialTheme.typography.labelLarge, color = colors.primaryAccent)
                Icon(Icons.Default.KeyboardArrowUp, contentDescription = null, tint = colors.primaryAccent)
            }
        }
    }
}

/** The routine itself: reorder, remove with undo, optional note. Used in the sheet and the wide pane. */
@Composable
private fun WorkoutReview(
    exercises: MutableList<Exercise>,
    note: String,
    onNoteChange: (String) -> Unit,
    onSave: () -> Unit,
    saveTag: String,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier
) {
    val colors = FitTheme.colors
    val scope = rememberCoroutineScope()

    fun removeWithUndo(index: Int) {
        val removed = exercises.removeAt(index)
        scope.launch {
            val result = snackbarHostState.showSnackbar(
                message = "Removed ${removed.name}",
                actionLabel = "Undo",
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed && exercises.none { it.id == removed.id }) {
                exercises.add(index.coerceAtMost(exercises.size), removed)
            }
        }
    }

    fun clearAllWithUndo() {
        val removed = exercises.toList()
        exercises.clear()
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = "Cleared ${removed.size} ${if (removed.size == 1) "exercise" else "exercises"}",
                actionLabel = "Undo",
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed && exercises.isEmpty()) exercises.addAll(removed)
        }
    }

    fun move(from: Int, to: Int) {
        if (to !in exercises.indices) return
        exercises.add(to, exercises.removeAt(from))
    }

    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Your workout",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    text = if (exercises.isEmpty()) "Nothing added yet"
                    else "${exercises.size} ${if (exercises.size == 1) "exercise" else "exercises"} · ~${estimateMinutes(exercises)} min",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            if (exercises.isNotEmpty()) {
                TextButton(
                    onClick = { clearAllWithUndo() },
                    modifier = Modifier.testTag("manual_builder_clear_all_btn")
                ) {
                    Text("Clear all", color = MaterialTheme.colorScheme.error)
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            exercises.forEachIndexed { index, exercise ->
                key(exercise.id) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.medium)
                            .background(colors.surfaceElevated)
                            .padding(start = 10.dp, top = 6.dp, bottom = 6.dp, end = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ExerciseThumb(exercise, size = 44)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = exercise.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.textPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${exercise.muscle} · ${exercise.equipment}",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { move(index, index - 1) }, enabled = index > 0) {
                            Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Move ${exercise.name} up", tint = colors.textSecondary)
                        }
                        IconButton(onClick = { move(index, index + 1) }, enabled = index < exercises.lastIndex) {
                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Move ${exercise.name} down", tint = colors.textSecondary)
                        }
                        IconButton(onClick = { removeWithUndo(index) }) {
                            Icon(Icons.Default.Close, contentDescription = "Remove ${exercise.name}", tint = colors.textSecondary)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
            value = note,
            onValueChange = onNoteChange,
            label = { Text("Note (optional)") },
            maxLines = 2,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = colors.primaryAccent,
                unfocusedBorderColor = colors.border,
                focusedTextColor = colors.textPrimary,
                unfocusedTextColor = colors.textPrimary
            ),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(12.dp))
        Button(
            onClick = onSave,
            enabled = exercises.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag(saveTag),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.primaryAccent,
                contentColor = colors.onPrimaryAccent
            )
        ) {
            Text("Save workout", fontWeight = FontWeight.SemiBold)
        }
        SnackbarHost(snackbarHostState)
    }
}

@Composable
private fun ExerciseThumb(exercise: Exercise, size: Int) {
    val colors = FitTheme.colors
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(MaterialTheme.shapes.small)
            .background(colors.background),
        contentAlignment = Alignment.Center
    ) {
        if (exercise.displayAssetPath.isNotBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(exercise.displayAssetPath)
                    .crossfade(true)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(Icons.Default.FitnessCenter, contentDescription = null, tint = colors.primaryAccent)
        }
    }
}
