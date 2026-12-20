package com.example.fitapp.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.fitapp.data.ExerciseCatalog
import com.example.fitapp.model.Exercise
import com.example.fitapp.ui.components.AnatomicalBodyMap
import com.example.fitapp.ui.components.BodyOrientation
import com.example.fitapp.ui.components.ExerciseCard
import com.example.fitapp.ui.components.ExerciseDetailSheet
import com.example.fitapp.ui.components.ExerciseSearchField
import com.example.fitapp.ui.components.equipmentOptionsFromCatalog
import androidx.compose.ui.unit.Dp
import com.example.fitapp.ui.components.FitButton
import com.example.fitapp.ui.components.FitChip
import com.example.fitapp.ui.components.FitSegmentedControl
import com.example.fitapp.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BodyScreen(
    onAddToWorkout: ((Exercise) -> Unit)? = null,
    onToggleTheme: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = FitTheme.colors

    var searchQuery by remember { mutableStateOf("") }
    var selectedMuscle by remember { mutableStateOf<String?>(null) }
    var isViewingExerciseList by remember { mutableStateOf(false) }

    var orientation by remember { mutableStateOf(BodyOrientation.FRONT) }
    val isFront = orientation == BodyOrientation.FRONT

    var selectedEquipmentFilter by remember { mutableStateOf("All") }
    var detailedExercise by remember { mutableStateOf<Exercise?>(null) }

    // Intercept Back gesture so back navigates logically without exiting the app
    BackHandler(enabled = detailedExercise != null) {
        detailedExercise = null
    }
    BackHandler(enabled = isViewingExerciseList) {
        isViewingExerciseList = false
    }
    BackHandler(enabled = !isViewingExerciseList && searchQuery.isNotBlank()) {
        searchQuery = ""
    }
    BackHandler(enabled = !isViewingExerciseList && searchQuery.isBlank() && selectedMuscle != null) {
        selectedMuscle = null
    }

    val equipmentOptions = remember { listOf("All") + equipmentOptionsFromCatalog() }

    val exercises = remember(searchQuery, selectedMuscle, selectedEquipmentFilter) {
        var list = if (searchQuery.isNotBlank()) {
            ExerciseCatalog.search(searchQuery)
        } else if (!selectedMuscle.isNullOrBlank()) {
            ExerciseCatalog.getByMuscle(selectedMuscle!!)
        } else {
            ExerciseCatalog.allExercises
        }

        if (selectedEquipmentFilter != "All") {
            list = list.filter { ex ->
                ex.equipment.contains(selectedEquipmentFilter, ignoreCase = true) ||
                ex.equipmentList.any { it.contains(selectedEquipmentFilter, ignoreCase = true) }
            }
        }

        list.sortedBy { it.name.lowercase() }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .testTag("body_screen")
    ) {
        AnimatedContent(
            targetState = isViewingExerciseList,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
            label = "body_page"
        ) { viewingList ->
        if (!viewingList) {
            // ==========================================
            // MAIN BODY MAP PAGE
            // ==========================================
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = LocalBottomBarInset.current)
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Typing never leaves this page: matches replace the map right here.
                ExerciseSearchField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.testTag("exercise_search_input")
                )

                Spacer(modifier = Modifier.height(12.dp))

                if (searchQuery.isNotBlank()) {
                    ExerciseResults(
                        exercises = exercises,
                        equipmentOptions = equipmentOptions,
                        selectedEquipment = selectedEquipmentFilter,
                        onSelectEquipment = { selectedEquipmentFilter = it },
                        onOpen = { detailedExercise = it },
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        horizontalPadding = 0.dp
                    )
                } else {

                // Shared with Generate and Settings so every switcher looks the same.
                FitSegmentedControl(
                    options = listOf(BodyOrientation.FRONT, BodyOrientation.BACK),
                    selected = orientation,
                    onSelect = { orientation = it },
                    label = { if (it == BodyOrientation.FRONT) "Front" else "Back" }
                )

                Spacer(modifier = Modifier.height(4.dp))

                // Interactive Body Map that fits the available screen height
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    AnatomicalBodyMap(
                        isFront = isFront,
                        selectedMuscle = selectedMuscle,
                        onMuscleTapped = { muscle ->
                            if (muscle == null) {
                                selectedMuscle = null
                            } else if (selectedMuscle == muscle) {
                                isViewingExerciseList = true
                            } else {
                                selectedMuscle = muscle
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Interactive Selected Muscle card or helper hint
                AnimatedContent(
                    targetState = selectedMuscle,
                    transitionSpec = {
                        (fadeIn(tween(200)) + slideInVertically(tween(240)) { it / 2 }) togetherWith fadeOut(tween(120))
                    },
                    label = "muscle_card"
                ) { muscle ->
                if (muscle != null) {
                    val muscleExercises = remember(muscle) { ExerciseCatalog.getByMuscle(muscle) }
                    OutlinedCard(
                        onClick = { isViewingExerciseList = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                            .shadow(8.dp, RoundedCornerShape(16.dp)),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.outlinedCardColors(containerColor = colors.surfaceElevated),
                        border = BorderStroke(1.dp, colors.primaryAccent.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(colors.primaryAccent)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = muscle,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.textPrimary
                                    )
                                    Text(
                                        text = "${muscleExercises.size} exercises",
                                        fontSize = 12.sp,
                                        color = colors.textSecondary
                                    )
                                }
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                // Same language as the selected chips and Front/Back switch:
                                // translucent accent pill, accent label. A solid accent slab
                                // looked foreign on this dark card.
                                Row(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(colors.primaryAccent.copy(alpha = if (colors.isDark) 0.22f else 0.14f))
                                        .border(1.dp, colors.primaryAccent.copy(alpha = 0.35f), CircleShape)
                                        .clickable { isViewingExerciseList = true }
                                        .padding(horizontal = 14.dp, vertical = 8.dp)
                                        .testTag("view_muscle_exercises_btn"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Browse", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = colors.primaryAccent)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(
                                        Icons.AutoMirrored.Filled.ArrowForward,
                                        contentDescription = null,
                                        tint = colors.primaryAccent,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                } else {
                    // Bottom Hint Text right above floating tab bar
                    Text(
                        text = "Tap a muscle to see its exercises",
                        fontSize = 14.sp,
                        color = colors.textMuted,
                        fontWeight = FontWeight.Normal,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }
                }
                }
            }
        } else {
            // ==========================================
            // EXERCISE LIST VIEW (When a muscle is tapped or search active)
            // ==========================================
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 10.dp)
            ) {
                // Top Navigation & Search Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val backSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                    WithoutRippleOnGlass {
                        IconButton(
                            onClick = {
                                isViewingExerciseList = false
                                searchQuery = ""
                            },
                            interactionSource = backSource,
                            modifier = Modifier
                                .size(40.dp)
                                .glassSurface(
                                    fallback = colors.surfaceElevated,
                                    borderColor = colors.border,
                                    interactionSource = backSource
                                )
                                .testTag("back_to_body_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back to Body Map",
                                tint = colors.textPrimary
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (searchQuery.isNotBlank()) "Search: \"$searchQuery\"" else "${selectedMuscle ?: "All"} Exercises",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "${exercises.size} exercises",
                            fontSize = 12.sp,
                            color = colors.textSecondary
                        )
                    }
                }

                ExerciseSearchField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )

                ExerciseResults(
                    exercises = exercises,
                    equipmentOptions = equipmentOptions,
                    selectedEquipment = selectedEquipmentFilter,
                    onSelectEquipment = { selectedEquipmentFilter = it },
                    onOpen = { detailedExercise = it },
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
            }
        }
        }

        // Exercise Detail Bottom Sheet
        if (detailedExercise != null) {
            ExerciseDetailSheet(
                exercise = detailedExercise!!,
                onDismiss = { detailedExercise = null },
                onAddToWorkout = null
            )
        }
    }
}

/** Equipment chips plus the match list; used for inline search results and the muscle list. */
@Composable
private fun ExerciseResults(
    exercises: List<Exercise>,
    equipmentOptions: List<String>,
    selectedEquipment: String,
    onSelectEquipment: (String) -> Unit,
    onOpen: (Exercise) -> Unit,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 16.dp
) {
    val colors = FitTheme.colors
    Column(modifier = modifier) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(equipmentOptions) { eq ->
                FitChip(label = eq, selected = selectedEquipment == eq, onClick = { onSelectEquipment(eq) })
            }
        }

        if (exercises.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 80.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(text = "No exercises found", fontSize = 18.sp, color = colors.textSecondary)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(text = "Try another search or equipment filter", fontSize = 14.sp, color = colors.textMuted)
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = horizontalPadding, end = horizontalPadding, top = 4.dp, bottom = 90.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(exercises, key = { it.id }) { exercise ->
                    ExerciseCard(exercise = exercise, onClick = { onOpen(exercise) }, onAddToWorkout = null)
                }
            }
        }
    }
}
