package com.example.fitapp.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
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
import com.example.fitapp.generator.AiCoreEngine
import com.example.fitapp.generator.AiCoreStatus
import com.example.fitapp.generator.AiConnectionMode
import com.example.fitapp.generator.AiWorkoutService
import com.example.fitapp.generator.ExerciseCountMode
import com.example.fitapp.generator.WorkoutGenerator
import com.example.fitapp.model.Exercise
import com.example.fitapp.model.MuscleGroup
import com.example.fitapp.model.Workout
import com.example.fitapp.ui.components.ExerciseDetailSheet
import com.example.fitapp.ui.components.FitChip
import com.example.fitapp.ui.components.FitSegmentedControl
import com.example.fitapp.ui.components.ScreenHeader
import com.example.fitapp.ui.theme.*
import com.example.fitapp.viewmodel.FitAppViewModel
import com.example.fitapp.widget.WidgetLaunch
import kotlinx.coroutines.launch

enum class GeneratorMode(val title: String) {
    VARIATIONS("Rule Builder"),
    AI_COACH("AI Coach")
}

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
    val coroutineScope = rememberCoroutineScope()
    var currentMode by remember { mutableStateOf(GeneratorMode.VARIATIONS) }

    // AI Connection Mode from ViewModel if available, or local state
    val vmAiMode by viewModel?.aiConnectionMode?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(AiConnectionMode.CLOUD_GEMINI) }
    val vmApiKey by viewModel?.userApiKey?.collectAsStateWithLifecycle() ?: remember { mutableStateOf("") }
    var selectedAiMode by remember(vmAiMode) { mutableStateOf(vmAiMode) }
    var showMissingKeyPrompt by remember { mutableStateOf(false) }

    // On-device AI Core (Gemini Nano) status — read-only check, no download flow
    var aiCoreStatus by remember { mutableStateOf<AiCoreStatus?>(null) }

    LaunchedEffect(selectedAiMode) {
        if (selectedAiMode == AiConnectionMode.ON_DEVICE_AI_CORE) {
            aiCoreStatus = AiCoreEngine.checkStatus()
            if (aiCoreStatus == AiCoreStatus.AVAILABLE) AiCoreEngine.warmup()
        }
    }

    // Mode 1: Rule Builder State
    val selectedMuscles = remember { mutableStateListOf<String>("Chest") }
    var selectedPresetName by remember { mutableStateOf<String?>(null) }
    val selectedEquipment = remember { mutableStateListOf<String>() }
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
            currentMode = GeneratorMode.VARIATIONS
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

    // Mode 2: AI Coach State
    var aiGoalInput by remember { mutableStateOf("") }
    var isAiGenerating by remember { mutableStateOf(false) }
    var aiWorkoutResult by remember { mutableStateOf<Workout?>(null) }
    var aiErrorMessage by remember { mutableStateOf<String?>(null) }
    var showEngineSheet by remember { mutableStateOf(false) }

    // Intercept Back gesture so it navigates back inside the screen rather than exiting app
    BackHandler(enabled = aiWorkoutResult != null) {
        aiWorkoutResult = null
    }
    BackHandler(enabled = hasGeneratedVariations) {
        hasGeneratedVariations = false
        generatedVariations = emptyList()
    }

    val promptSuggestions = remember {
        listOf(
            "Chest & Triceps Hypertrophy with Dumbbells",
            "Full Body 30-Min High Intensity Conditioning",
            "Pull Day: Back, Biceps & Grip Strength",
            "Legs & Glutes Crusher at Home",
            "Core & Abs Six-Pack Circuit"
        )
    }

    val keyEquipment = remember {
        listOf("Barbell", "Dumbbell", "Kettlebell", "Band", "Bodyweight")
    }
    val otherEquipmentOptions = remember {
        ExerciseCatalog.allExercises
            .flatMap { it.equipmentList }
            .distinct()
            .filter { it !in keyEquipment && !it.contains("assisted", ignoreCase = true) }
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
                subtitle = "Build multi-variation splits or AI-customized routines"
            )

            // Mode Selector Pill Switcher
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.Center
            ) {
                FitSegmentedControl(
                    options = GeneratorMode.entries,
                    selected = currentMode,
                    onSelect = { currentMode = it },
                    label = { it.title }
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Main Mode Content
            if (currentMode == GeneratorMode.VARIATIONS) {
                // ==================== MODE 1: RULE BUILDER ====================
                // Summary first, detail on demand: the main screen shows the current
                // "recipe" as three tappable rows (muscles, equipment, size). Each row
                // opens a bottom sheet with its options. Generate is always one tap away
                // and the list scrolls to the results when they arrive.
                var openSheet by remember { mutableStateOf<RuleSheet?>(null) }
                val listState = rememberLazyListState()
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
                val generateVariations = {
                    val counts = selectedMuscles.associateWith { perMuscleExerciseCount }
                    generatedVariations = WorkoutGenerator.generateVariations(
                        muscles = selectedMuscles.toSet(),
                        equipment = selectedEquipment.toSet(),
                        exerciseCount = totalExerciseCount,
                        countMode = exerciseCountMode,
                        perMuscleCounts = counts,
                        variationCount = variationCount
                    )
                    hasGeneratedVariations = true
                }
                // Bring the new results into view (item 2 is the results header).
                LaunchedEffect(generatedVariations) {
                    if (generatedVariations.isNotEmpty()) listState.animateScrollToItem(2)
                }

                val musclesSummary = when {
                    selectedMuscles.isEmpty() -> "None selected"
                    selectedMuscles.size <= 2 -> selectedMuscles.joinToString(", ")
                    else -> "${selectedMuscles.take(2).joinToString(", ")} +${selectedMuscles.size - 2}"
                }
                val equipmentSummary = when {
                    selectedEquipment.isEmpty() -> "Any equipment"
                    selectedEquipment.size <= 2 -> selectedEquipment.joinToString(", ")
                    else -> "${selectedEquipment.take(2).joinToString(", ")} +${selectedEquipment.size - 2}"
                }
                val sizeSummary = if (exerciseCountMode == ExerciseCountMode.TOTAL) {
                    "$totalExerciseCount exercises, $variationCount ${if (variationCount == 1) "option" else "options"}"
                } else {
                    "$perMuscleExerciseCount per muscle, $variationCount ${if (variationCount == 1) "option" else "options"}"
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(colors.primaryAccent.copy(alpha = 0.10f), Color.Transparent), endY = 700f))
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        // Recipe: presets for a fast start, then three summary rows.
                        // Step 1: pick a focus from big, friendly tiles.
                        item {
                            Text(
                                text = "What are we training?",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary
                            )
                            Text(
                                text = "Pick a focus, or choose your own muscles below.",
                                fontSize = 14.sp,
                                color = colors.textSecondary,
                                modifier = Modifier.padding(top = 2.dp, bottom = 14.dp)
                            )
                            FlowRow(
                                maxItemsInEachRow = 2,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                WorkoutGenerator.PRESET_ROUTINES.keys.toList().forEachIndexed { index, presetName ->
                                    val presetMuscles = WorkoutGenerator.PRESET_ROUTINES[presetName] ?: emptyList()
                                    PresetTile(
                                        name = presetName,
                                        detail = presetMuscles.take(3).joinToString(", "),
                                        index = index,
                                        selected = selectedPresetName == presetName,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            selectedMuscles.clear()
                                            if (selectedPresetName == presetName) {
                                                // Tapping the active preset again undoes it.
                                                selectedPresetName = null
                                                selectedMuscles.add("Chest")
                                            } else {
                                                selectedPresetName = presetName
                                                selectedMuscles.addAll(presetMuscles)
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        // Step 2: fine-tune. Each row shows the current choice and opens a sheet.
                        item {
                            Text(
                                text = "Make it yours",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(colors.surface)
                                    .border(1.dp, colors.border, RoundedCornerShape(16.dp))
                            ) {
                                SummaryRow(Icons.Default.FitnessCenter, "Muscles", musclesSummary) { openSheet = RuleSheet.MUSCLES }
                                HorizontalDivider(color = colors.border, modifier = Modifier.padding(start = 68.dp))
                                SummaryRow(Icons.Default.Handyman, "Equipment", equipmentSummary) { openSheet = RuleSheet.EQUIPMENT }
                                HorizontalDivider(color = colors.border, modifier = Modifier.padding(start = 68.dp))
                                SummaryRow(Icons.Default.Tune, "Size", sizeSummary) { openSheet = RuleSheet.SIZE }
                            }
                        }

                        // Results
                        if (hasGeneratedVariations) {
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Your options",
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.textPrimary
                                    )

                                    // Only makes sense with more than one visible group to shuffle between.
                                    if (generatedVariations.size > 1) {
                                        TextButton(
                                            onClick = {
                                                // Redistributes the exercises already shown across the
                                                // visible variations, rather than pulling a fresh
                                                // random selection from the catalog.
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
                                            Text("Shuffle", color = colors.primaryAccent, fontSize = 14.sp)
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

                    // Pinned action: always reachable, one clear next step.
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.background)
                            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 12.dp)
                    ) {
                        Button(
                            onClick = generateVariations,
                            enabled = selectedMuscles.isNotEmpty(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("generate_variations_btn"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primaryAccent,
                                contentColor = colors.onPrimaryAccent
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = if (selectedMuscles.isEmpty()) "Pick at least one muscle" else if (hasGeneratedVariations) "Generate again" else "Generate $variationCount ${if (variationCount == 1) "option" else "options"}",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }

                when (openSheet) {
                    RuleSheet.MUSCLES -> RuleSheetHost(title = "Muscles", onDismiss = { openSheet = null }) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FitChip(
                                label = "Reset to Chest",
                                selected = false,
                                onClick = {
                                    selectedMuscles.clear()
                                    selectedMuscles.add("Chest")
                                    selectedPresetName = null
                                }
                            )
                            FitChip(
                                label = "Clear all",
                                selected = false,
                                onClick = {
                                    selectedMuscles.clear()
                                    selectedPresetName = null
                                }
                            )
                        }
                        listOf(
                            "Upper body" to upperBodyMuscleGroups,
                            "Lower body" to lowerBodyMuscleGroups
                        ).forEach { (groupTitle, groups) ->
                            Text(
                                text = groupTitle,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Normal,
                                color = colors.textSecondary,
                                modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                groups.forEach { group ->
                                    val isSelected = selectedMuscles.contains(group.displayName)
                                    FitChip(
                                        label = group.displayName,
                                        selected = isSelected,
                                        onClick = {
                                            if (isSelected) {
                                                selectedMuscles.remove(group.displayName)
                                            } else {
                                                selectedMuscles.add(group.displayName)
                                            }
                                            selectedPresetName = null
                                        }
                                    )
                                }
                            }
                        }
                    }
                    RuleSheet.EQUIPMENT -> RuleSheetHost(title = "Equipment", onDismiss = { openSheet = null }) {
                        Text(
                            text = "Leave empty to allow any equipment.",
                            fontSize = 14.sp,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(bottom = 12.dp)
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            (keyEquipment + otherEquipmentOptions).forEach { eq ->
                                val isSelected = selectedEquipment.contains(eq)
                                FitChip(
                                    label = eq,
                                    selected = isSelected,
                                    onClick = { if (isSelected) selectedEquipment.remove(eq) else selectedEquipment.add(eq) }
                                )
                            }
                        }
                    }
                    RuleSheet.SIZE -> RuleSheetHost(title = "Size", onDismiss = { openSheet = null }) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ExerciseCountMode.entries.forEach { mode ->
                                FitChip(
                                    label = mode.title,
                                    selected = mode == exerciseCountMode,
                                    onClick = { exerciseCountMode = mode }
                                )
                            }
                        }
                        if (exerciseCountMode == ExerciseCountMode.TOTAL) {
                            CountStepper(
                                label = "Exercises in routine",
                                value = totalExerciseCount,
                                range = 3..12,
                                onChange = { totalExerciseCount = it }
                            )
                        } else {
                            CountStepper(
                                label = "Exercises per muscle",
                                value = perMuscleExerciseCount,
                                range = 1..5,
                                onChange = { perMuscleExerciseCount = it }
                            )
                        }
                        HorizontalDivider(color = colors.border)
                        CountStepper(
                            label = "Options to compare",
                            value = variationCount,
                            range = 1..6,
                            onChange = { variationCount = it },
                            tagPrefix = "variation_count"
                        )
                    }
                    null -> Unit
                }
            } else {
                // ==================== MODE 2: AI WORKOUT COACH ====================
                // Engine choice lives in a sheet: most visits never change it.
                if (showEngineSheet) {
                    ModalBottomSheet(
                        onDismissRequest = { showEngineSheet = false },
                        containerColor = colors.surface
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = colors.surfaceElevated),
                            shape = RoundedCornerShape(16.dp),
                            border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(colors.border))
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "AI CONNECTION ENGINE",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.textSecondary,
                                        letterSpacing = 1.sp
                                    )

                                    // Badge showing active
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(
                                                if (selectedAiMode == AiConnectionMode.ON_DEVICE_AI_CORE)
                                                    colors.success.copy(alpha = 0.15f)
                                                else
                                                    colors.primaryAccent.copy(alpha = 0.15f)
                                            )
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = if (selectedAiMode == AiConnectionMode.ON_DEVICE_AI_CORE) "⚡ LOCAL HARDWARE" else "☁️ CLOUD GEMINI",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (selectedAiMode == AiConnectionMode.ON_DEVICE_AI_CORE) colors.success else colors.primaryAccent
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                // Mode selection buttons
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    // Option 1: Cloud Gemini
                                    val isCloudSelected = selectedAiMode == AiConnectionMode.CLOUD_GEMINI
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (isCloudSelected) colors.surface else colors.surfaceElevated)
                                            .border(
                                                width = if (isCloudSelected) 2.dp else 1.dp,
                                                color = if (isCloudSelected) colors.primaryAccent else colors.border,
                                                shape = RoundedCornerShape(12.dp)
                                            )
                                            .clickable {
                                                selectedAiMode = AiConnectionMode.CLOUD_GEMINI
                                                viewModel?.setAiConnectionMode(AiConnectionMode.CLOUD_GEMINI)
                                            }
                                            .padding(12.dp)
                                    ) {
                                        Column {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    Icons.Default.Cloud,
                                                    contentDescription = null,
                                                    tint = if (isCloudSelected) colors.primaryAccent else colors.textMuted,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "Google API Key",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (isCloudSelected) colors.textPrimary else colors.textSecondary
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = "Gemini cloud intelligence",
                                                fontSize = 12.sp,
                                                color = colors.textMuted,
                                                lineHeight = 14.sp
                                            )
                                        }
                                    }

                                    // Option 2: On-Device AI Core
                                    val isLocalSelected = selectedAiMode == AiConnectionMode.ON_DEVICE_AI_CORE
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (isLocalSelected) colors.surface else colors.surfaceElevated)
                                            .border(
                                                width = if (isLocalSelected) 2.dp else 1.dp,
                                                color = if (isLocalSelected) colors.success else colors.border,
                                                shape = RoundedCornerShape(12.dp)
                                            )
                                            .clickable {
                                                selectedAiMode = AiConnectionMode.ON_DEVICE_AI_CORE
                                                viewModel?.setAiConnectionMode(AiConnectionMode.ON_DEVICE_AI_CORE)
                                            }
                                            .padding(12.dp)
                                    ) {
                                        Column {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    Icons.Default.Memory,
                                                    contentDescription = null,
                                                    tint = if (isLocalSelected) colors.success else colors.textMuted,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "Phone AI Core",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (isLocalSelected) colors.textPrimary else colors.textSecondary
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = "Direct hardware, 100% offline & private",
                                                fontSize = 12.sp,
                                                color = colors.textMuted,
                                                lineHeight = 14.sp
                                            )
                                        }
                                    }
                                }

                                // Google API Key status for Cloud Gemini mode
                                if (selectedAiMode == AiConnectionMode.CLOUD_GEMINI) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (vmApiKey.isNotBlank()) colors.success.copy(alpha = 0.12f) else colors.surface)
                                            .border(1.dp, if (vmApiKey.isNotBlank()) colors.success.copy(alpha = 0.3f) else colors.border, RoundedCornerShape(12.dp))
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            modifier = Modifier.weight(1f),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = if (vmApiKey.isNotBlank()) Icons.Default.CheckCircle else Icons.Default.Info,
                                                contentDescription = null,
                                                tint = if (vmApiKey.isNotBlank()) colors.success else colors.textMuted,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = if (vmApiKey.isNotBlank()) "Google API Key active (configured in Settings)" else "Google API Key not set",
                                                fontSize = 12.sp,
                                                fontWeight = if (vmApiKey.isNotBlank()) FontWeight.SemiBold else FontWeight.Normal,
                                                color = if (vmApiKey.isNotBlank()) colors.success else colors.textSecondary
                                            )
                                        }
                                        if (vmApiKey.isBlank()) {
                                            TextButton(
                                                onClick = onOpenSettings,
                                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text("Settings →", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.primaryAccent)
                                            }
                                        }
                                    }
                                }

                                // AI Core (Gemini Nano) status for On-Device mode — read-only,
                                // no download flow: the model is assumed to already be on-device.
                                if (selectedAiMode == AiConnectionMode.ON_DEVICE_AI_CORE) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    val statusIsAvailable = aiCoreStatus == AiCoreStatus.AVAILABLE
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (statusIsAvailable) colors.success.copy(alpha = 0.12f) else colors.surface)
                                            .border(1.dp, if (statusIsAvailable) colors.success.copy(alpha = 0.3f) else colors.border, RoundedCornerShape(12.dp))
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = if (statusIsAvailable) Icons.Default.CheckCircle else Icons.Default.Info,
                                            contentDescription = null,
                                            tint = if (statusIsAvailable) colors.success else colors.textMuted,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = when (aiCoreStatus) {
                                                AiCoreStatus.AVAILABLE -> "Gemini Nano ready on this device"
                                                null -> "Checking AI Core status…"
                                                else -> "Gemini Nano not detected — check it's set up on this device"
                                            },
                                            fontSize = 12.sp,
                                            fontWeight = if (statusIsAvailable) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (statusIsAvailable) colors.success else colors.textSecondary
                                        )
                                    }
                                }
                            }
                        }
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 100.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Natural Language Goal Input
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "DESCRIBE YOUR WORKOUT GOAL",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textSecondary,
                                letterSpacing = 1.sp
                            )
                            val isLocalMode = selectedAiMode == AiConnectionMode.ON_DEVICE_AI_CORE
                            val needsKey = !isLocalMode && vmApiKey.isBlank() && !AiWorkoutService.hasBuiltInKey
                            val chipColor = when {
                                needsKey -> MaterialTheme.colorScheme.error
                                isLocalMode -> colors.success
                                else -> colors.primaryAccent
                            }
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(chipColor.copy(alpha = 0.15f))
                                    .clickable { showEngineSheet = true }
                                    .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
                                    .testTag("ai_engine_chip"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (isLocalMode) Icons.Default.Memory else Icons.Default.Cloud,
                                    contentDescription = null,
                                    tint = chipColor,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = when {
                                        needsKey -> "Cloud · add key"
                                        isLocalMode -> "On-device"
                                        else -> "Cloud"
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = chipColor
                                )
                                Icon(Icons.Default.ArrowDropDown, contentDescription = "Change AI engine", tint = chipColor, modifier = Modifier.size(18.dp))
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = aiGoalInput,
                            onValueChange = { aiGoalInput = it },
                            placeholder = {
                                Text(
                                    "e.g. Build a 30-minute chest and triceps hypertrophy workout with dumbbells",
                                    color = colors.textMuted,
                                    fontSize = 14.sp
                                )
                            },
                            minLines = 3,
                            maxLines = 5,
                            shape = RoundedCornerShape(16.dp),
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
                                .testTag("ai_workout_goal_input")
                        )
                    }

                    // Generate AI Workout CTA Button
                    item {
                        Button(
                            onClick = {
                                if (selectedAiMode == AiConnectionMode.CLOUD_GEMINI && vmApiKey.isBlank() && !AiWorkoutService.hasBuiltInKey) {
                                    aiErrorMessage = "Set the key in the settings first"
                                    showMissingKeyPrompt = true
                                    return@Button
                                }
                                val goal = aiGoalInput.ifBlank { "Full body strength and hypertrophy workout" }
                                isAiGenerating = true
                                aiErrorMessage = null
                                coroutineScope.launch {
                                    val result = AiWorkoutService.generateWorkout(
                                        goal = goal,
                                        mode = selectedAiMode,
                                        userApiKey = vmApiKey.takeIf { it.isNotBlank() }
                                    )
                                    isAiGenerating = false
                                    if (result.isSuccess) {
                                        aiWorkoutResult = result.getOrNull()
                                    } else {
                                        aiErrorMessage = result.exceptionOrNull()?.message ?: "Failed to generate workout"
                                    }
                                }
                            },
                            enabled = !isAiGenerating,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("generate_ai_coach_btn"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (selectedAiMode == AiConnectionMode.ON_DEVICE_AI_CORE) colors.success else colors.primaryAccent,
                                contentColor = if (selectedAiMode == AiConnectionMode.ON_DEVICE_AI_CORE) colors.background else colors.onPrimaryAccent,
                                // The button is disabled while generating; keep the same colours so
                                // the spinner and label stay visible instead of going dark-on-dark.
                                disabledContainerColor = if (selectedAiMode == AiConnectionMode.ON_DEVICE_AI_CORE) colors.success else colors.primaryAccent,
                                disabledContentColor = if (selectedAiMode == AiConnectionMode.ON_DEVICE_AI_CORE) colors.background else colors.onPrimaryAccent
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            if (isAiGenerating) {
                                CircularProgressIndicator(
                                    color = if (selectedAiMode == AiConnectionMode.ON_DEVICE_AI_CORE) colors.background else colors.onPrimaryAccent,
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    if (selectedAiMode == AiConnectionMode.ON_DEVICE_AI_CORE) "AI Core processing on device..." else "Coach is designing your routine...",
                                    fontWeight = FontWeight.SemiBold
                                )
                            } else {
                                Icon(
                                    if (selectedAiMode == AiConnectionMode.ON_DEVICE_AI_CORE) Icons.Default.Memory else Icons.Default.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    if (selectedAiMode == AiConnectionMode.ON_DEVICE_AI_CORE) "Generate with On-Device AI Core" else "Generate with Gemini Coach",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    // Prompt Suggestions Chips
                    item {
                        Text(
                            text = "SUGGESTIONS",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textSecondary,
                            letterSpacing = 1.sp
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(promptSuggestions) { prompt ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(colors.surface)
                                        .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                                        .clickable { aiGoalInput = prompt }
                                        .padding(horizontal = 12.dp, vertical = 7.dp)
                                ) {
                                    Text(prompt, fontSize = 12.sp, color = colors.textSecondary)
                                }
                            }
                        }
                    }

                    // Error Notice if any
                    if (aiErrorMessage != null) {
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f)),
                                shape = RoundedCornerShape(12.dp),
                                border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.error.copy(alpha = 0.5f)))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Warning,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = aiErrorMessage!!,
                                            color = MaterialTheme.colorScheme.error,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Normal
                                        )
                                    }
                                    if (aiErrorMessage == "Set the key in the settings first") {
                                        TextButton(
                                            onClick = onOpenSettings,
                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text("Settings", color = colors.primaryAccent, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Result Card
                    if (aiWorkoutResult != null) {
                        item {
                            Text(
                                text = "COACH'S DESIGNED ROUTINE",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.primaryAccent,
                                letterSpacing = 1.sp
                            )
                        }

                        item {
                            GeneratedWorkoutCard(
                                workout = aiWorkoutResult!!,
                                onSave = { onSaveWorkout(aiWorkoutResult!!) }
                            )
                        }
                    }
                }
            }
        }

        if (showMissingKeyPrompt) {
            AlertDialog(
                onDismissRequest = { showMissingKeyPrompt = false },
                icon = {
                    Icon(
                        imageVector = Icons.Default.Key,
                        contentDescription = null,
                        tint = colors.primaryAccent,
                        modifier = Modifier.size(28.dp)
                    )
                },
                title = {
                    Text(
                        text = "API Key Required",
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary,
                        fontSize = 18.sp
                    )
                },
                text = {
                    Text(
                        text = "Set the key in the settings first to generate routines using Cloud Gemini Coach.",
                        color = colors.textSecondary,
                        fontSize = 14.sp,
                        lineHeight = 18.sp
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showMissingKeyPrompt = false
                            onOpenSettings()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primaryAccent,
                            contentColor = colors.onPrimaryAccent
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Open Settings", fontWeight = FontWeight.SemiBold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showMissingKeyPrompt = false }) {
                        Text("Cancel", color = colors.textMuted)
                    }
                },
                containerColor = colors.surfaceElevated,
                shape = RoundedCornerShape(16.dp)
            )
        }
    }
}

private enum class RuleSheet { MUSCLES, EQUIPMENT, SIZE }

private val presetTints = listOf(
    Color(0xFF5B8DEF), Color(0xFFEF7B5B), Color(0xFF4CB8A0),
    Color(0xFFB07CEF), Color(0xFFE0A93B), Color(0xFFE56B8F)
)
private val presetIcons = listOf(
    Icons.Default.FitnessCenter, Icons.Default.AccessibilityNew, Icons.AutoMirrored.Filled.DirectionsRun,
    Icons.Default.Bolt, Icons.Default.Whatshot, Icons.Default.SelfImprovement
)

/** Big tappable focus tile: tinted background, icon badge, name, muscles it covers. */
@Composable
private fun PresetTile(
    name: String,
    detail: String,
    index: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FitTheme.colors
    val tint = presetTints[index % presetTints.size]
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(tint.copy(alpha = if (selected) 0.22f else 0.10f))
            .border(if (selected) 2.dp else 1.dp, if (selected) tint else tint.copy(alpha = 0.25f), shape)
            .clickable(onClick = onClick)
            .padding(14.dp)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(tint.copy(alpha = 0.25f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(presetIcons[index % presetIcons.size], contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary, maxLines = 1)
            Text(detail, fontSize = 12.sp, color = colors.textSecondary, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        if (selected) {
            Icon(
                Icons.Default.CheckCircle,
                contentDescription = "Selected",
                tint = tint,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(20.dp)
            )
        }
    }
}

/** One recipe line: icon badge, label, current value, chevron. Opens its sheet. */
@Composable
private fun SummaryRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String, onClick: () -> Unit) {
    val colors = FitTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(colors.primaryAccent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = colors.primaryAccent, modifier = Modifier.size(20.dp))
        }
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(label, fontSize = 12.sp, color = colors.textSecondary)
            Text(
                value,
                fontSize = 14.sp,
                fontWeight = FontWeight.Normal,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = colors.textMuted)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RuleSheetHost(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = FitTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surface
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(androidx.compose.foundation.rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp)
        ) {
            Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
            Spacer(modifier = Modifier.height(12.dp))
            content()
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primaryAccent,
                    contentColor = colors.onPrimaryAccent
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Done", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun CountStepper(
    label: String,
    value: Int,
    range: IntRange,
    onChange: (Int) -> Unit,
    tagPrefix: String? = null
) {
    val colors = FitTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, fontSize = 14.sp, color = colors.textPrimary)
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = { if (value > range.first) onChange(value - 1) },
                enabled = value > range.first,
                modifier = Modifier
                    .size(40.dp)
                    .then(if (tagPrefix != null) Modifier.testTag("${tagPrefix}_decrease_btn") else Modifier)
            ) {
                Icon(Icons.Default.Remove, contentDescription = "Decrease $label", tint = colors.textPrimary)
            }
            Text(
                text = "$value",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.primaryAccent,
                modifier = Modifier
                    .widthIn(min = 28.dp)
                    .then(if (tagPrefix != null) Modifier.testTag("${tagPrefix}_display") else Modifier),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            IconButton(
                onClick = { if (value < range.last) onChange(value + 1) },
                enabled = value < range.last,
                modifier = Modifier
                    .size(40.dp)
                    .then(if (tagPrefix != null) Modifier.testTag("${tagPrefix}_increase_btn") else Modifier)
            ) {
                Icon(Icons.Default.Add, contentDescription = "Increase $label", tint = colors.textPrimary)
            }
        }
    }
}

/**
 * Suggested workout. Every exercise row opens the full exercise sheet
 * (description, steps, cues) so the user can review before saving.
 */
@Composable
fun GeneratedWorkoutCard(
    workout: Workout,
    onSave: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FitTheme.colors
    var isSaved by remember { mutableStateOf(false) }
    var previewExercise by remember { mutableStateOf<Exercise?>(null) }

    // The service appends a marker to the note: 🧠 / 🌐 when a model really
    // built the workout, ⚡ + reason when the library planner stood in for it.
    // The marker may carry the exact model in parentheses: "... Gemini Nano (nano-v4-full) (AI Core)".
    fun markerDetail(marker: String): String? =
        workout.note.substringAfter(marker).trim()
            .takeIf { it.startsWith("(") }
            ?.drop(1)?.substringBefore(")")?.trim()
            ?.takeIf { it.isNotEmpty() && it != "AI Core" }

    val aiLabel: String? = when {
        workout.note.contains("Powered by on-device Gemini Nano") ->
            "Made by Gemini Nano" + (markerDetail("Powered by on-device Gemini Nano")?.let { " ($it)" } ?: "") + " on your device"
        workout.note.contains("Powered by Google Gemini") ->
            "Made with Gemini" + (markerDetail("Powered by Google Gemini")?.let { " ($it)" } ?: "")
        workout.note.contains("⚡") -> "AI not used: " + workout.note.substringAfter("⚡").trim()
        else -> null
    }
    val isLocalAi = aiLabel != null && !aiLabel.startsWith("Made with Gemini")
    val isCloudAi = aiLabel?.startsWith("Made with Gemini") == true

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        shape = RoundedCornerShape(16.dp),
        border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(colors.border))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = workout.name,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "${workout.exercises.size} exercises, ${workout.totalSets} sets, about ${workout.estimatedMinutes} min",
                fontSize = 14.sp,
                color = colors.textSecondary
            )
            if (isLocalAi || isCloudAi) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (isLocalAi) Icons.Default.Memory else Icons.Default.Cloud,
                        contentDescription = null,
                        tint = colors.textMuted,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = aiLabel ?: "",
                        fontSize = 12.sp,
                        color = colors.textMuted
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Tap an exercise to preview it",
                fontSize = 12.sp,
                color = colors.textMuted
            )
            Spacer(modifier = Modifier.height(4.dp))

            workout.exercises.forEachIndexed { idx, ex ->
                if (idx > 0) HorizontalDivider(color = colors.border.copy(alpha = 0.6f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            previewExercise = ExerciseCatalog.getById(ex.exerciseId)
                        }
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = ex.exerciseName,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Normal,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "${ex.muscle}, ${ex.equipment}",
                            fontSize = 12.sp,
                            color = colors.textSecondary
                        )
                    }
                    Text(
                        text = "${ex.sets} x ${ex.reps}",
                        fontSize = 14.sp,
                        color = colors.textSecondary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Preview ${ex.exerciseName}",
                        tint = colors.textMuted,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = {
                    onSave()
                    isSaved = true
                },
                enabled = !isSaved,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primaryAccent,
                    contentColor = colors.onPrimaryAccent,
                    disabledContainerColor = colors.surfaceElevated,
                    disabledContentColor = colors.textSecondary
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("save_generated_workout_btn")
            ) {
                Icon(
                    imageVector = if (isSaved) Icons.Default.Check else Icons.Default.BookmarkBorder,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isSaved) "Saved to My Workouts" else "Save routine",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
            }
        }
    }

    previewExercise?.let { exercise ->
        ExerciseDetailSheet(
            exercise = exercise,
            onDismiss = { previewExercise = null }
        )
    }
}
