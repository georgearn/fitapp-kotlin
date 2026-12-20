package com.example.fitapp.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.fitapp.data.ExerciseCatalog
import com.example.fitapp.model.Exercise
import com.example.fitapp.model.Workout
import com.example.fitapp.model.WorkoutExercise
import com.example.fitapp.ui.components.ExerciseDetailSheet
import com.example.fitapp.ui.components.FitButton
import com.example.fitapp.ui.components.FitChip
import com.example.fitapp.ui.components.FitDropdownMenu
import com.example.fitapp.ui.components.FitMenuItem
import com.example.fitapp.ui.components.ScreenHeader
import com.example.fitapp.ui.theme.*
import kotlinx.coroutines.launch
import java.util.UUID

private enum class RoutineFilter(val label: String) {
    ALL("All"),
    FAVORITES("Favorites")
}

// Search only earns its space once the list is long enough to need it.
private const val SEARCH_MIN_ROUTINES = 6
private const val CARD_MIN_WIDTH_DP = 340
// Keeps the snackbar clear of the floating tab bar.
private const val SNACKBAR_BOTTOM_PADDING_DP = 96

/** AI workouts append source markers ("• 🧠 Powered by …") to the note; they don't belong in the UI. */
private fun cleanNote(note: String): String = note.substringBefore(" • ").trim()

private fun Workout.muscleList(): List<String> =
    targetMuscles.ifEmpty { exercises.map { it.muscle }.distinct() }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutsScreen(
    workouts: List<Workout>,
    onDeleteWorkout: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onCreateWorkout: (Workout) -> Unit,
    onToggleTheme: () -> Unit = {},
    onRestoreWorkout: (Workout) -> Unit = onCreateWorkout,
    onGenerate: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = FitTheme.colors
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showManualBuilder by remember { mutableStateOf(false) }
    var editingWorkout by remember { mutableStateOf<Workout?>(null) }
    var viewingWorkout by remember { mutableStateOf<Workout?>(null) }
    var selectedExerciseDetail by remember { mutableStateOf<Exercise?>(null) }
    var filter by remember { mutableStateOf(RoutineFilter.ALL) }
    var query by remember { mutableStateOf("") }

    val visibleWorkouts = remember(workouts, filter, query) {
        workouts
            .filter { w ->
                (filter == RoutineFilter.ALL || w.isFavorite) &&
                    (query.isBlank() ||
                        w.name.contains(query, ignoreCase = true) ||
                        w.muscleList().any { it.contains(query, ignoreCase = true) })
            }
            .sortedByDescending { it.isFavorite }
    }

    // Delete is immediate and reversible: no confirmation dialog, Undo for a few seconds.
    fun deleteWithUndo(workout: Workout) {
        onDeleteWorkout(workout.id)
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = "Deleted ${workout.name}",
                actionLabel = "Undo",
                duration = SnackbarDuration.Long
            )
            if (result == SnackbarResult.ActionPerformed) onRestoreWorkout(workout)
        }
    }

    fun duplicate(workout: Workout) {
        onCreateWorkout(
            workout.copy(
                id = UUID.randomUUID().toString(),
                name = "${workout.name} (Copy)",
                isPreset = false,
                isFavorite = false,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    // Intercept Back gesture so the app doesn't exit when viewing detail views
    BackHandler(enabled = selectedExerciseDetail != null) {
        selectedExerciseDetail = null
    }
    BackHandler(enabled = viewingWorkout != null) {
        viewingWorkout = null
    }
    BackHandler(enabled = showManualBuilder || editingWorkout != null) {
        showManualBuilder = false
        editingWorkout = null
    }

    // If viewing the full-page Manual Builder (Create or Edit)
    if (showManualBuilder || editingWorkout != null) {
        ManualBuilderScreen(
            modifier = Modifier.padding(bottom = LocalBottomBarInset.current),
            initialWorkout = editingWorkout,
            onDismiss = {
                showManualBuilder = false
                editingWorkout = null
            },
            onSaveWorkout = { savedWorkout ->
                onCreateWorkout(savedWorkout)
                showManualBuilder = false
                editingWorkout = null
                if (viewingWorkout?.id == savedWorkout.id) {
                    viewingWorkout = savedWorkout
                }
            }
        )
        return
    }

    // If viewing the Workout Compilation (exercises with descriptions)
    viewingWorkout?.let { current ->
        WorkoutCompilationView(
            modifier = Modifier.padding(bottom = LocalBottomBarInset.current),
            workout = current,
            onBack = { viewingWorkout = null },
            onEdit = { editingWorkout = current },
            onDuplicate = {
                duplicate(current)
                viewingWorkout = null
            },
            onDelete = {
                viewingWorkout = null
                deleteWithUndo(current)
            },
            onToggleFavorite = {
                onToggleFavorite(current.id)
                viewingWorkout = current.copy(isFavorite = !current.isFavorite)
            },
            onExerciseClick = { exercise -> selectedExerciseDetail = exercise }
        )

        selectedExerciseDetail?.let { detail ->
            ExerciseDetailSheet(
                exercise = detail,
                onDismiss = { selectedExerciseDetail = null },
                onAddToWorkout = {},
                onSelectModification = { replacement ->
                    val updatedExercises = current.exercises.map { we ->
                        if (we.exerciseId == detail.id) {
                            we.copy(
                                exerciseId = replacement.id,
                                exerciseName = replacement.name,
                                muscle = replacement.muscle,
                                equipment = replacement.equipment,
                                imageAsset = replacement.imageAsset
                            )
                        } else we
                    }
                    val updatedWorkout = current.copy(exercises = updatedExercises)
                    viewingWorkout = updatedWorkout
                    onCreateWorkout(updatedWorkout)
                }
            )
        }
        return
    }

    // Default Workouts List - set contentWindowInsets to 0 so header isn't pushed down by double status bar insets
    Scaffold(
        containerColor = colors.background,
        contentWindowInsets = WindowInsets(0.dp),
        snackbarHost = {
            SnackbarHost(snackbarHostState, modifier = Modifier.padding(bottom = SNACKBAR_BOTTOM_PADDING_DP.dp))
        },
        modifier = modifier.testTag("workouts_screen")
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Shared with the other tabs so the headers always match.
            ScreenHeader(
                title = "My Workouts",
                subtitle = if (workouts.size == 1) "1 saved routine" else "${workouts.size} saved routines",
                trailing = {
                    FitButton(
                        onClick = { showManualBuilder = true },
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("create_custom_workout_btn")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("New Routine", style = MaterialTheme.typography.labelLarge)
                    }
                }
            )

            if (workouts.isEmpty()) {
                EmptyRoutines(
                    onBuild = { showManualBuilder = true },
                    onGenerate = onGenerate
                )
            } else {
                if (workouts.size > SEARCH_MIN_ROUTINES) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Search routines", color = colors.textMuted) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = colors.textSecondary) },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { query = "" }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Clear search", tint = colors.textSecondary)
                                }
                            }
                        },
                        singleLine = true,
                        shape = MaterialTheme.shapes.extraLarge,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = colors.surface,
                            unfocusedContainerColor = colors.surface,
                            focusedBorderColor = colors.primaryAccent,
                            unfocusedBorderColor = colors.border,
                            focusedTextColor = colors.textPrimary,
                            unfocusedTextColor = colors.textPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .testTag("workouts_search_input")
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                Row(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RoutineFilter.entries.forEach { option ->
                        FitChip(
                            label = option.label,
                            selected = filter == option,
                            onClick = { filter = option }
                        )
                    }
                }

                if (visibleWorkouts.isEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(top = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("No routines match", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                        TextButton(onClick = {
                            filter = RoutineFilter.ALL
                            query = ""
                        }) {
                            Text("Show all", color = colors.primaryAccent)
                        }
                    }
                } else {
                    // One column on phones, more on wide screens.
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(CARD_MIN_WIDTH_DP.dp),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 100.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(visibleWorkouts, key = { it.id }) { workout ->
                            SwipeToDeleteBox(
                                onDelete = { deleteWithUndo(workout) },
                                modifier = Modifier.animateItem()
                            ) {
                                RoutineCard(
                                    workout = workout,
                                    onClick = { viewingWorkout = workout },
                                    onToggleFavorite = { onToggleFavorite(workout.id) },
                                    onEdit = { editingWorkout = workout },
                                    onDuplicate = { duplicate(workout) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyRoutines(onBuild: () -> Unit, onGenerate: () -> Unit) {
    val colors = FitTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp)
            .padding(bottom = 100.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            Icons.AutoMirrored.Filled.FormatListBulleted,
            contentDescription = null,
            tint = colors.textMuted,
            modifier = Modifier.size(48.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text("No routines yet", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Build one by hand, or let the AI coach put one together.",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary
        )
        Spacer(modifier = Modifier.height(20.dp))
        FitButton(
            onClick = onBuild,
            modifier = Modifier.fillMaxWidth().testTag("empty_build_manually_btn")
        ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Build manually")
        }
        Spacer(modifier = Modifier.height(8.dp))
        FitButton(
            onClick = onGenerate,
            accent = false,
            modifier = Modifier.fillMaxWidth().testTag("empty_generate_btn")
        ) {
            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Generate with AI")
        }
    }
}

/** Swipe left to delete; the actual removal (with Undo) is the caller's job. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeToDeleteBox(
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val state = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                onDelete()
                true
            } else false
        }
    )
    SwipeToDismissBox(
        state = state,
        modifier = modifier,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(MaterialTheme.shapes.large)
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = "Delete routine",
                    tint = MaterialTheme.colorScheme.onErrorContainer
                )
            }
        },
        content = { content() }
    )
}

/**
 * One routine: thumbnail mosaic, name, muscles, size. The whole card opens it;
 * favourite and the overflow menu are the only extra actions.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RoutineCard(
    workout: Workout,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FitTheme.colors
    val muscles = workout.muscleList()
    val muscleLine = muscles.take(3).joinToString(" · ") +
        if (muscles.size > 3) " +${muscles.size - 3}" else ""

    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .testTag("workout_card_${workout.id}"),
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, colors.border)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ThumbMosaic(workout.exercises, modifier = Modifier.size(88.dp))
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = workout.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (muscleLine.isNotBlank()) {
                    Text(
                        text = muscleLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "${workout.exercises.size} exercises · ~${workout.estimatedMinutes} min",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.primaryAccent
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                FavoriteToggle(workout, onToggleFavorite)
                OverflowMenu(workout.name, onEdit = onEdit, onDuplicate = onDuplicate)
            }
        }
    }
}

@Composable
private fun FavoriteToggle(workout: Workout, onToggle: () -> Unit) {
    val colors = FitTheme.colors
    IconToggleButton(checked = workout.isFavorite, onCheckedChange = { onToggle() }) {
        Icon(
            imageVector = if (workout.isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
            contentDescription = if (workout.isFavorite) "Remove ${workout.name} from favorites"
            else "Add ${workout.name} to favorites",
            tint = if (workout.isFavorite) colors.primaryAccent else colors.textSecondary
        )
    }
}

@Composable
private fun OverflowMenu(
    routineName: String,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    // Null hides Delete: the list deletes by swipe, so the menu doesn't offer a second way.
    onDelete: (() -> Unit)? = null
) {
    val colors = FitTheme.colors
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = "More options for $routineName", tint = colors.textSecondary)
        }
        FitDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            FitMenuItem(
                text = "Edit",
                icon = Icons.Default.Edit,
                onClick = {
                    open = false
                    onEdit()
                }
            )
            FitMenuItem(
                text = "Duplicate",
                icon = Icons.Default.ContentCopy,
                onClick = {
                    open = false
                    onDuplicate()
                }
            )
            if (onDelete != null) {
                FitMenuItem(
                    text = "Delete",
                    icon = Icons.Default.Delete,
                    destructive = true,
                    onClick = {
                        open = false
                        onDelete()
                    }
                )
            }
        }
    }
}

/** First four exercise images as a tile: one big, two side by side, or a 2×2 grid. */
@Composable
private fun ThumbMosaic(exercises: List<WorkoutExercise>, modifier: Modifier = Modifier) {
    val colors = FitTheme.colors
    val shown = exercises.take(4)
    Box(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .background(colors.surfaceElevated)
    ) {
        when (shown.size) {
            0 -> Icon(
                Icons.Default.FitnessCenter,
                contentDescription = null,
                tint = colors.primaryAccent,
                modifier = Modifier.align(Alignment.Center)
            )
            1 -> ExerciseImage(shown[0], Modifier.fillMaxSize())
            2 -> Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                shown.forEach { ExerciseImage(it, Modifier.weight(1f).fillMaxHeight()) }
            }
            else -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    ExerciseImage(shown[0], Modifier.weight(1f).fillMaxHeight())
                    ExerciseImage(shown[1], Modifier.weight(1f).fillMaxHeight())
                }
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    ExerciseImage(shown[2], Modifier.weight(1f).fillMaxHeight())
                    if (shown.size > 3) {
                        ExerciseImage(shown[3], Modifier.weight(1f).fillMaxHeight())
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun ExerciseImage(exercise: WorkoutExercise, modifier: Modifier = Modifier) {
    val colors = FitTheme.colors
    Box(modifier = modifier.background(colors.surfaceElevated), contentAlignment = Alignment.Center) {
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

/**
 * Full page routine view: a plain reference list of exercises with how-to
 * steps. Rows are collapsed by default; one expands at a time.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WorkoutCompilationView(
    workout: Workout,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onToggleFavorite: () -> Unit,
    onExerciseClick: (Exercise) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FitTheme.colors
    var expandedIndex by rememberSaveable { mutableStateOf(-1) }
    val note = remember(workout.note) { cleanNote(workout.note) }
    val muscles = workout.muscleList()

    Scaffold(
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = workout.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Workouts")
                    }
                },
                actions = {
                    FavoriteToggle(workout, onToggleFavorite)
                    OverflowMenu(workout.name, onEdit = onEdit, onDuplicate = onDuplicate, onDelete = onDelete)
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.background,
                    titleContentColor = colors.textPrimary,
                    navigationIconContentColor = colors.textPrimary,
                    actionIconContentColor = colors.textSecondary
                )
            )
        },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "${workout.exercises.size} exercises · ${workout.totalSets} sets · ~${workout.estimatedMinutes} min",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.primaryAccent
                    )
                    if (note.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(note, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                    }
                    if (muscles.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            muscles.forEach { muscle ->
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = colors.primaryAccent.copy(alpha = 0.15f)
                                ) {
                                    Text(
                                        text = muscle,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.primaryAccent,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Exercises",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
                        modifier = Modifier.semantics { heading() }
                    )
                }
            }

            // Index is part of the key so the same exercise twice can never crash the list.
            itemsIndexed(workout.exercises, key = { index, we -> "${we.exerciseId}#$index" }) { index, workoutEx ->
                val exerciseData = remember(workoutEx.exerciseId) {
                    ExerciseCatalog.getById(workoutEx.exerciseId)
                }
                ExerciseRow(
                    workoutEx = workoutEx,
                    exercise = exerciseData,
                    expanded = expandedIndex == index,
                    onToggle = { expandedIndex = if (expandedIndex == index) -1 else index },
                    onOpenDetail = { exerciseData?.let(onExerciseClick) }
                )
            }

            item { Spacer(modifier = Modifier.height(40.dp)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExerciseRow(
    workoutEx: WorkoutExercise,
    exercise: Exercise?,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpenDetail: () -> Unit
) {
    val colors = FitTheme.colors
    val hasSteps = exercise != null && exercise.instructions.isNotEmpty()
    val hasVariants = exercise != null && exercise.variantIds.isNotEmpty()

    Card(
        // Collapsed rows expand in place; with no steps to show, the tap opens the detail sheet instead.
        onClick = if (hasSteps) onToggle else onOpenDetail,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, colors.border)
    ) {
        Column {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ExerciseImage(
                    workoutEx,
                    Modifier
                        .size(60.dp)
                        .clip(MaterialTheme.shapes.small)
                        .clickable(onClick = onOpenDetail)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = workoutEx.exerciseName,
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "${workoutEx.muscle} · ${workoutEx.equipment}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                    Text(
                        text = "${workoutEx.sets} sets × ${workoutEx.reps} reps",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.primaryAccent
                    )
                }
                if (hasVariants) {
                    IconButton(onClick = onOpenDetail) {
                        Icon(
                            Icons.Default.SwapHoriz,
                            contentDescription = "Swap ${workoutEx.exerciseName} for a variation",
                            tint = colors.primaryAccent
                        )
                    }
                }
                if (hasSteps) {
                    Icon(
                        imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = if (expanded) "Hide steps" else "Show steps",
                        tint = colors.textSecondary
                    )
                }
            }

            AnimatedVisibility(visible = expanded && hasSteps) {
                Column(modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
                    HorizontalDivider(color = colors.border)
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "What to do",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.textSecondary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    exercise?.instructions?.forEachIndexed { index, step ->
                        Row(modifier = Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.Top) {
                            Text(
                                text = "${index + 1}. ",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.primaryAccent
                            )
                            Text(step, style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
                        }
                    }
                    exercise?.cues?.firstOrNull()?.let { cue ->
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.small)
                                .background(colors.surfaceElevated)
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Lightbulb,
                                contentDescription = null,
                                tint = colors.primaryAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(cue, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                        }
                    }
                }
            }
        }
    }
}
