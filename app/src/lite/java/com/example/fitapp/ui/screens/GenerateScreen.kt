package com.example.fitapp.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.fitapp.data.ExerciseCatalog
import com.example.fitapp.generator.ExerciseCountMode
import com.example.fitapp.generator.WorkoutGenerator
import com.example.fitapp.model.MuscleGroup
import com.example.fitapp.model.Workout
import com.example.fitapp.ui.components.FitChip
import com.example.fitapp.ui.components.FitSegmentedControl
import com.example.fitapp.ui.components.ScreenHeader
import com.example.fitapp.ui.theme.*
import com.example.fitapp.viewmodel.FitAppViewModel
import com.example.fitapp.widget.WidgetLaunch

// "lite" edition: rule-based Variations generator only, no AI Coach mode.
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GenerateScreen(
    onSaveWorkout: (Workout) -> Unit,
    viewModel: FitAppViewModel? = null,
    onToggleTheme: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = FitTheme.colors

    // Rule Builder State
    val selectedMuscles = remember { mutableStateListOf<String>("Chest") }
    var selectedPresetName by remember { mutableStateOf<String?>(null) }
    val selectedEquipment = remember { mutableStateListOf<String>() }
    var showOtherEquipment by remember { mutableStateOf(false) }
    var exerciseCountMode by remember { mutableStateOf(ExerciseCountMode.PER_MUSCLE) }
    var totalExerciseCount by remember { mutableIntStateOf(5) }
    var perMuscleExerciseCount by remember { mutableIntStateOf(2) }
    val perMuscleCounts = remember {
        mutableStateMapOf<String, Int>().apply {
            put("Chest", 2)
        }
    }
    var variationCount by remember { mutableIntStateOf(3) }
    var generatedVariations by remember { mutableStateOf<List<Workout>>(emptyList()) }
    var hasGeneratedVariations by remember { mutableStateOf(false) }

    // Quick Generate widget: apply the tapped preset and generate straight away.
    val widgetPreset by WidgetLaunch.pendingPreset.collectAsStateWithLifecycle()
    LaunchedEffect(widgetPreset) {
        val presetName = widgetPreset ?: return@LaunchedEffect
        WorkoutGenerator.PRESET_ROUTINES[presetName]?.let { presetMuscles ->
            selectedPresetName = presetName
            selectedMuscles.clear()
            selectedMuscles.addAll(presetMuscles)
            presetMuscles.forEach { m ->
                if (!perMuscleCounts.containsKey(m)) perMuscleCounts[m] = perMuscleExerciseCount
            }
            generatedVariations = WorkoutGenerator.generateVariations(
                muscles = selectedMuscles.toSet(),
                equipment = selectedEquipment.toSet(),
                exerciseCount = if (exerciseCountMode == ExerciseCountMode.TOTAL) totalExerciseCount else 2,
                countMode = exerciseCountMode,
                perMuscleCounts = perMuscleCounts.toMap(),
                variationCount = variationCount
            )
            hasGeneratedVariations = true
        }
        WidgetLaunch.consumePreset()
    }

    // Intercept Back gesture so it navigates back inside the screen rather than exiting app
    BackHandler(enabled = hasGeneratedVariations) {
        hasGeneratedVariations = false
        generatedVariations = emptyList()
    }

    val keyEquipment = remember {
        listOf("Barbell", "Dumbbell", "Kettlebell", "Band", "Bodyweight")
    }
    val otherEquipmentOptions = remember {
        ExerciseCatalog.allExercises
            .flatMap { it.equipmentList }
            .distinct()
            .filter { it !in keyEquipment }
            .sorted()
    }

    // Use WindowInsets(0.dp) so "Workout Generator" header doesn't get pushed down by double status bar insets
    Scaffold(
        containerColor = colors.background,
        contentWindowInsets = WindowInsets(0.dp),
        modifier = modifier.testTag("generate_screen")
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(bottom = LocalBottomBarInset.current)
        ) {
            // Shared with the other tabs so the headers always match.
            ScreenHeader(
                title = "Workout Generator",
                subtitle = "Build multi-variation workout splits"
            )

            run {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 100.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Presets Row
                    item {
                        Text(
                            text = "QUICK ROUTINE PRESETS",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textSecondary,
                            letterSpacing = 1.sp
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(WorkoutGenerator.PRESET_ROUTINES.keys.toList()) { presetName ->
                                val presetMuscles = WorkoutGenerator.PRESET_ROUTINES[presetName] ?: emptyList()
                                val isSelected = selectedPresetName == presetName
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (isSelected) colors.primaryAccent.copy(alpha = 0.2f) else colors.surface)
                                        .border(1.dp, if (isSelected) colors.primaryAccent else colors.border, RoundedCornerShape(12.dp))
                                        .clickable {
                                            if (selectedPresetName == presetName) {
                                                selectedPresetName = null
                                            } else {
                                                selectedPresetName = presetName
                                                selectedMuscles.clear()
                                                selectedMuscles.addAll(presetMuscles)
                                                presetMuscles.forEach { m ->
                                                    if (!perMuscleCounts.containsKey(m)) perMuscleCounts[m] = perMuscleExerciseCount
                                                }
                                            }
                                        }
                                        .padding(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = presetName,
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (isSelected) colors.primaryAccent else colors.textSecondary
                                    )
                                }
                            }
                        }
                    }

                    // Target Muscles Selection
                    item {
                        Text(
                            text = "TARGET MUSCLES (${selectedMuscles.size} selected)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textSecondary,
                            letterSpacing = 1.sp
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        val upperBodyMuscleGroups = remember {
                            listOf(
                                MuscleGroup.CHEST, MuscleGroup.UPPER_BACK, MuscleGroup.LOWER_BACK, MuscleGroup.TRAPS,
                                MuscleGroup.SHOULDERS, MuscleGroup.NECK, MuscleGroup.BICEPS, MuscleGroup.TRICEPS,
                                MuscleGroup.FOREARMS, MuscleGroup.CORE, MuscleGroup.OBLIQUES
                            )
                        }
                        val lowerBodyMuscleGroups = remember {
                            listOf(MuscleGroup.LEGS, MuscleGroup.ADDUCTORS, MuscleGroup.GLUTES, MuscleGroup.CALVES)
                        }

                        @Composable
                        fun muscleChip(group: MuscleGroup) {
                            val isSelected = selectedMuscles.contains(group.displayName)
                            FitChip(
                                label = group.displayName,
                                selected = isSelected,
                                onClick = {
                                    if (isSelected) {
                                        if (selectedMuscles.size > 1) {
                                            selectedMuscles.remove(group.displayName)
                                        }
                                    } else {
                                        selectedMuscles.add(group.displayName)
                                        if (!perMuscleCounts.containsKey(group.displayName)) {
                                            perMuscleCounts[group.displayName] = perMuscleExerciseCount
                                        }
                                    }
                                    selectedPresetName = null
                                }
                            )
                        }

                        Text(
                            text = "UPPER BODY",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textMuted,
                            letterSpacing = 1.sp
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            upperBodyMuscleGroups.forEach { group -> muscleChip(group) }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = "LOWER BODY",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textMuted,
                            letterSpacing = 1.sp
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            lowerBodyMuscleGroups.forEach { group -> muscleChip(group) }
                        }
                    }

                    // Equipment Selection
                    item {
                        Text(
                            text = "AVAILABLE EQUIPMENT (${if (selectedEquipment.isEmpty()) "Any Equipment" else "${selectedEquipment.size} selected"})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textSecondary,
                            letterSpacing = 1.sp
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        val anyOtherSelected = otherEquipmentOptions.any { selectedEquipment.contains(it) }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            keyEquipment.forEach { eq ->
                                val isSelected = selectedEquipment.contains(eq)
                                FitChip(
                                    label = eq,
                                    selected = isSelected,
                                    onClick = {
                                        if (isSelected) selectedEquipment.remove(eq) else selectedEquipment.add(eq)
                                    }
                                )
                            }

                            FitChip(
                                label = if (anyOtherSelected) "Other (${otherEquipmentOptions.count { selectedEquipment.contains(it) }})" else "Other",
                                selected = anyOtherSelected,
                                onClick = { showOtherEquipment = !showOtherEquipment },
                                trailingIcon = if (showOtherEquipment) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown
                            )
                        }

                        if (showOtherEquipment) {
                            Spacer(modifier = Modifier.height(8.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                otherEquipmentOptions.forEach { eq ->
                                    val isSelected = selectedEquipment.contains(eq)
                                    FitChip(
                                        label = eq,
                                        selected = isSelected,
                                        onClick = {
                                            if (isSelected) selectedEquipment.remove(eq) else selectedEquipment.add(eq)
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // Exercise Count Setting (Toggle between Total vs. Per Muscle Group)
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.surface)
                                .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                                .padding(14.dp)
                        ) {
                            Text(
                                text = "AMOUNT OF EXERCISES",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textSecondary,
                                letterSpacing = 1.sp
                            )
                            Spacer(modifier = Modifier.height(10.dp))

                            // Mode Segmented Switcher: Total vs Per Muscle
                            FitSegmentedControl(
                                options = ExerciseCountMode.entries,
                                selected = exerciseCountMode,
                                onSelect = { exerciseCountMode = it },
                                label = { it.title },
                                fillWidth = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            // Stepper & Quick chips depending on mode
                            if (exerciseCountMode == ExerciseCountMode.TOTAL) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Total Exercises in Routine",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.textPrimary
                                        )
                                        Text(
                                            text = "Balanced across your selected muscle groups",
                                            fontSize = 12.sp,
                                            color = colors.textSecondary
                                        )
                                    }

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = { if (totalExerciseCount > 3) totalExerciseCount-- },
                                            enabled = totalExerciseCount > 3,
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(Icons.Default.Remove, contentDescription = "Decrease", tint = colors.textPrimary)
                                        }

                                        Text(
                                            text = "$totalExerciseCount",
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.primaryAccent,
                                            modifier = Modifier.padding(horizontal = 8.dp)
                                        )

                                        IconButton(
                                            onClick = { if (totalExerciseCount < 12) totalExerciseCount++ },
                                            enabled = totalExerciseCount < 12,
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(Icons.Default.Add, contentDescription = "Increase", tint = colors.textPrimary)
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                // Quick chips
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(3, 4, 5, 6, 8, 10).forEach { count ->
                                        val isSel = count == totalExerciseCount
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (isSel) colors.primaryAccent.copy(alpha = 0.2f) else colors.surfaceElevated)
                                                .border(1.dp, if (isSel) colors.primaryAccent else colors.border, RoundedCornerShape(8.dp))
                                                .clickable { totalExerciseCount = count }
                                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                        ) {
                                            Text(
                                                text = "$count",
                                                fontSize = 12.sp,
                                                fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                                                color = if (isSel) colors.primaryAccent else colors.textSecondary
                                            )
                                        }
                                    }
                                }
                            } else {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    // Header with summary
                                    val totalSelectedExercises = selectedMuscles.sumOf { perMuscleCounts[it] ?: perMuscleExerciseCount }
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Text(
                                            text = "Exercises Per Muscle Group",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.textPrimary
                                        )
                                        Text(
                                            text = if (selectedMuscles.isNotEmpty()) {
                                                "$totalSelectedExercises total exercises across ${selectedMuscles.size} selected group${if (selectedMuscles.size == 1) "" else "s"}"
                                            } else {
                                                "Select muscle groups above to set exercise counts"
                                            },
                                            fontSize = 12.sp,
                                            color = colors.primaryAccent,
                                            fontWeight = FontWeight.Normal
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(10.dp))

                                    // List each individual selected muscle group with its own precise exercise count control
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(colors.surfaceElevated)
                                            .padding(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (selectedMuscles.isEmpty()) {
                                            Text(
                                                text = "Select one or more muscle groups above to customize exercise counts.",
                                                fontSize = 12.sp,
                                                color = colors.textSecondary,
                                                modifier = Modifier.padding(8.dp)
                                            )
                                        } else {
                                            selectedMuscles.forEach { muscle ->
                                                val count = perMuscleCounts[muscle] ?: perMuscleExerciseCount
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .background(colors.surface)
                                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Box(
                                                            modifier = Modifier
                                                                .size(8.dp)
                                                                .clip(CircleShape)
                                                                .background(colors.primaryAccent)
                                                        )
                                                        Spacer(modifier = Modifier.width(8.dp))
                                                        Text(
                                                            text = muscle,
                                                            fontSize = 14.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = colors.textPrimary
                                                        )
                                                    }

                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        IconButton(
                                                            onClick = {
                                                                if (count > 1) {
                                                                    perMuscleCounts[muscle] = count - 1
                                                                }
                                                            },
                                                            enabled = count > 1,
                                                            modifier = Modifier.size(28.dp)
                                                        ) {
                                                            Icon(Icons.Default.Remove, contentDescription = "Decrease $muscle", tint = colors.textPrimary, modifier = Modifier.size(16.dp))
                                                        }

                                                        Text(
                                                            text = "$count",
                                                            fontSize = 14.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = colors.primaryAccent,
                                                            modifier = Modifier.padding(horizontal = 8.dp)
                                                        )

                                                        IconButton(
                                                            onClick = {
                                                                if (count < 5) {
                                                                    perMuscleCounts[muscle] = count + 1
                                                                }
                                                            },
                                                            enabled = count < 5,
                                                            modifier = Modifier.size(28.dp)
                                                        ) {
                                                            Icon(Icons.Default.Add, contentDescription = "Increase $muscle", tint = colors.textPrimary, modifier = Modifier.size(16.dp))
                                                        }

                                                        Text(
                                                            text = if (count == 1) "exercise" else "exercises",
                                                            fontSize = 12.sp,
                                                            color = colors.textSecondary,
                                                            modifier = Modifier.padding(start = 2.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Number of Variations Setting
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.surface)
                                .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                                .padding(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "NUMBER OF VARIATIONS",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.textSecondary,
                                        letterSpacing = 1.sp
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Generate $variationCount distinct routine ${if (variationCount == 1) "option" else "options"}",
                                        fontSize = 14.sp,
                                        color = colors.textPrimary,
                                        fontWeight = FontWeight.Normal
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(colors.surfaceElevated)
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                ) {
                                    IconButton(
                                        onClick = { if (variationCount > 1) variationCount-- },
                                        enabled = variationCount > 1,
                                        modifier = Modifier
                                            .size(32.dp)
                                            .testTag("variation_count_decrease_btn")
                                    ) {
                                        Icon(
                                            Icons.Default.Remove,
                                            contentDescription = "Decrease Variations",
                                            tint = if (variationCount > 1) colors.textPrimary else colors.textSecondary.copy(alpha = 0.4f),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }

                                    Text(
                                        text = "$variationCount",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.primaryAccent,
                                        modifier = Modifier
                                            .padding(horizontal = 10.dp)
                                            .testTag("variation_count_display")
                                    )

                                    IconButton(
                                        onClick = { if (variationCount < 6) variationCount++ },
                                        enabled = variationCount < 6,
                                        modifier = Modifier
                                            .size(32.dp)
                                            .testTag("variation_count_increase_btn")
                                    ) {
                                        Icon(
                                            Icons.Default.Add,
                                            contentDescription = "Increase Variations",
                                            tint = if (variationCount < 6) colors.textPrimary else colors.textSecondary.copy(alpha = 0.4f),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Generate Variations CTA
                    item {
                        val currentTotal = if (exerciseCountMode == ExerciseCountMode.TOTAL) {
                            totalExerciseCount
                        } else {
                            selectedMuscles.sumOf { perMuscleCounts[it] ?: perMuscleExerciseCount }
                        }
                        val buttonText = "Generate $variationCount ${if (variationCount == 1) "Variation" else "Variations"} ($currentTotal exercises)"

                        Button(
                            onClick = {
                                generatedVariations = WorkoutGenerator.generateVariations(
                                    muscles = selectedMuscles.toSet(),
                                    equipment = selectedEquipment.toSet(),
                                    exerciseCount = if (exerciseCountMode == ExerciseCountMode.TOTAL) totalExerciseCount else 2,
                                    countMode = exerciseCountMode,
                                    perMuscleCounts = perMuscleCounts.toMap(),
                                    variationCount = variationCount
                                )
                                hasGeneratedVariations = true
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("generate_variations_btn"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primaryAccent,
                                contentColor = colors.onPrimaryAccent
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(buttonText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    // Results Section
                    if (hasGeneratedVariations) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "GENERATED VARIATIONS",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.textSecondary,
                                    letterSpacing = 1.sp
                                )

                                // Only makes sense with more than one visible group to shuffle between.
                                if (generatedVariations.size > 1) {
                                    TextButton(
                                        onClick = {
                                            // Redistributes the exercises already shown across the
                                            // visible variations, rather than pulling a fresh
                                            // random selection from the catalog — same exercises,
                                            // reshuffled between the groups.
                                            val pooledExercises = generatedVariations.flatMap { it.exercises }.shuffled()
                                            var cursor = 0
                                            generatedVariations = generatedVariations.map { workout ->
                                                val count = workout.exercises.size
                                                val slice = pooledExercises.subList(
                                                    cursor.coerceAtMost(pooledExercises.size),
                                                    (cursor + count).coerceAtMost(pooledExercises.size)
                                                )
                                                cursor += count
                                                workout.copy(
                                                    exercises = slice,
                                                    targetMuscles = slice.map { it.muscle }.distinct()
                                                )
                                            }
                                        }
                                    ) {
                                        Icon(Icons.Default.Shuffle, contentDescription = null, tint = colors.primaryAccent, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Shuffle", color = colors.primaryAccent, fontSize = 12.sp)
                                    }
                                }
                            }
                        }

                        items(generatedVariations) { workout ->
                            GeneratedWorkoutCard(
                                workout = workout,
                                onSave = { onSaveWorkout(workout) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GeneratedWorkoutCard(
    workout: Workout,
    onSave: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FitTheme.colors
    var isSaved by remember { mutableStateOf(false) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp)),
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        shape = RoundedCornerShape(16.dp),
        border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(colors.border))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = workout.name,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary
                    )
                    if (workout.note.isNotBlank()) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = workout.note,
                            fontSize = 12.sp,
                            color = colors.textSecondary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Metrics
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "${workout.exercises.size} exercises",
                    fontSize = 12.sp,
                    color = colors.primaryAccent,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${workout.totalSets} total sets",
                    fontSize = 12.sp,
                    color = colors.textSecondary
                )
                Text(
                    text = "~${workout.estimatedMinutes} min",
                    fontSize = 12.sp,
                    color = colors.textSecondary
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Exercise list items
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                workout.exercises.forEachIndexed { idx, ex ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surfaceElevated)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${idx + 1}.",
                                fontSize = 12.sp,
                                color = colors.primaryAccent,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = ex.exerciseName,
                                fontSize = 14.sp,
                                color = colors.textPrimary,
                                fontWeight = FontWeight.Normal
                            )
                        }

                        Text(
                            text = "${ex.sets} × ${ex.reps}",
                            fontSize = 12.sp,
                            color = colors.textSecondary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Single primary Action Button: Save Routine (Removed legacy "Start Now" button)
            Button(
                onClick = {
                    onSave()
                    isSaved = true
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isSaved) ElectricEmerald else colors.primaryAccent,
                    contentColor = if (isSaved) Color.Black else colors.onPrimaryAccent
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("save_generated_workout_btn")
            ) {
                Icon(
                    imageVector = if (isSaved) Icons.Default.Check else Icons.Default.BookmarkBorder,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isSaved) "Saved to My Workouts" else "Save Routine",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
            }
        }
    }
}

