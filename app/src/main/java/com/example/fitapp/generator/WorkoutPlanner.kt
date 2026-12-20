package com.example.fitapp.generator

import com.example.fitapp.model.Exercise

/** What the user asked for, resolved to real catalog values. */
data class WorkoutIntent(
    val muscles: List<String>,
    val equipment: Set<String>,
    val fullBody: Boolean,
    val totalExercises: Int,
    /** False when the goal text named no muscle and no equipment at all. */
    val recognized: Boolean
)

/** One muscle's share of the workout: [quota] picks out of [pool]. */
data class PlanSlot(val muscle: String, val quota: Int, val pool: List<Exercise>) {
    /** Subset of [pool] shown to the model; every entry already satisfies the filters. */
    var candidates: List<Exercise> = emptyList()
}

class WorkoutPlan(
    val intent: WorkoutIntent,
    val slots: List<PlanSlot>,
    /** True when no exercise matched the requested equipment, so it was dropped. */
    val equipmentRelaxed: Boolean
) {
    val candidateExercises: List<Exercise> get() = slots.flatMap { it.candidates }
}

/**
 * Library-first planning. Code decides WHICH exercises are eligible (muscle +
 * equipment, strictly from the catalog) and HOW MANY come from each muscle.
 * A model may only choose among the eligible candidates; [enforce] throws away
 * anything off-plan and tops up any shortfall, so a weak or sloppy model can
 * never put a non-chest move into a chest workout or drop the kettlebell.
 */
object WorkoutPlanner {

    // Ordered compound-first so a short workout still hits the big movers.
    val FULL_BODY_MUSCLES = listOf(
        "Legs", "Chest", "Upper Back", "Shoulders", "Glutes", "Core", "Triceps", "Biceps"
    )

    private val HOME_EQUIPMENT = setOf("Bodyweight", "Dumbbell", "Band", "Kettlebell")

    private class MuscleRule(val pattern: Regex, val muscles: List<String>, val fullBody: Boolean = false)
    private class EquipmentRule(val pattern: Regex, val equipment: Set<String>)

    private fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    // Order matters: matched text is removed so "lower back" is not also read as "back".
    private val MUSCLE_RULES = listOf(
        MuscleRule(rx("full[- ]?body|total[- ]?body|whole[- ]?body|head[- ]to[- ]toe"), FULL_BODY_MUSCLES, fullBody = true),
        MuscleRule(rx("upper[- ]?body"), listOf("Chest", "Upper Back", "Shoulders", "Biceps", "Triceps")),
        MuscleRule(rx("lower[- ]?body"), listOf("Legs", "Glutes", "Calves")),
        MuscleRule(rx("lower[- ]?back|erectors?"), listOf("Lower Back")),
        MuscleRule(rx("back[- ]squat"), listOf("Legs")),
        MuscleRule(rx("\\bpush\\b"), listOf("Chest", "Shoulders", "Triceps")),
        MuscleRule(rx("\\bpull\\b"), listOf("Upper Back", "Biceps", "Forearms")),
        MuscleRule(rx("chest|\\bpec(?:s|toral)?\\b|bench"), listOf("Chest")),
        MuscleRule(rx("\\bback\\b|\\blats?\\b|\\brows?\\b|rhomboid"), listOf("Upper Back", "Traps")),
        MuscleRule(rx("shoulders?\\b|\\bdelts?\\b|deltoid"), listOf("Shoulders")),
        MuscleRule(rx("biceps?\\b|\\bcurls?\\b"), listOf("Biceps")),
        MuscleRule(rx("triceps?\\b|\\bdips?\\b"), listOf("Triceps")),
        MuscleRule(rx("\\barms?\\b"), listOf("Biceps", "Triceps")),
        MuscleRule(rx("forearms?|\\bgrip\\b"), listOf("Forearms")),
        MuscleRule(rx("\\blegs?\\b|quads?\\b|quadriceps|hamstrings?|squats?|lunges?"), listOf("Legs")),
        MuscleRule(rx("glutes?\\b|\\bbutt\\b|booty|hip[- ]thrust"), listOf("Glutes")),
        MuscleRule(rx("\\bcalf\\b|\\bcalves\\b"), listOf("Calves")),
        MuscleRule(rx("\\bcore\\b|\\babs\\b|abdominals?|six[- ]?pack|\\bplank"), listOf("Core", "Obliques")),
        MuscleRule(rx("obliques?"), listOf("Obliques")),
        MuscleRule(rx("\\btraps?\\b|trapezius"), listOf("Traps")),
        MuscleRule(rx("\\bneck\\b"), listOf("Neck"))
    )

    private val EQUIPMENT_RULES = listOf(
        EquipmentRule(rx("kettle[- ]?bells?|\\bkbs?\\b"), setOf("Kettlebell")),
        EquipmentRule(rx("dumb[- ]?bells?|\\bdbs?\\b"), setOf("Dumbbell")),
        EquipmentRule(rx("barbells?"), setOf("Barbell")),
        EquipmentRule(rx("bodyweight|body[- ]weight|calisthenics?|no[- ]equipment|without equipment|no gear"), setOf("Bodyweight")),
        EquipmentRule(rx("\\bcables?\\b"), setOf("Cable")),
        EquipmentRule(rx("\\bmachines?\\b"), setOf("Machine")),
        EquipmentRule(rx("\\bbands?\\b|resistance bands?"), setOf("Band")),
        EquipmentRule(rx("swiss ball|stability ball|exercise ball|medicine ball|\\bball\\b"), setOf("Ball")),
        EquipmentRule(rx("foam roll"), setOf("Roller")),
        EquipmentRule(rx("\\bropes?\\b"), setOf("Rope"))
    )

    fun parseIntent(goal: String, maxTotal: Int): WorkoutIntent {
        var rest = goal
        val muscles = linkedSetOf<String>()
        var fullBody = false
        for (rule in MUSCLE_RULES) {
            if (rule.pattern.containsMatchIn(rest)) {
                muscles.addAll(rule.muscles)
                if (rule.fullBody) fullBody = true
                rest = rule.pattern.replace(rest, " ")
            }
        }

        val equipment = linkedSetOf<String>()
        for (rule in EQUIPMENT_RULES) {
            if (rule.pattern.containsMatchIn(goal)) equipment.addAll(rule.equipment)
        }
        if (equipment.isEmpty() && rx("\\bat home\\b|home workout").containsMatchIn(goal)) {
            equipment.addAll(HOME_EQUIPMENT)
        }

        val recognized = muscles.isNotEmpty() || equipment.isNotEmpty()
        // Equipment-only ("kettlebell workout") or nothing named: train the whole body.
        if (muscles.isEmpty()) {
            muscles.addAll(FULL_BODY_MUSCLES)
            fullBody = true
        }

        val explicit = rx("(\\d{1,2})\\s*(?:exercises|moves|movements)").find(goal)?.groupValues?.get(1)?.toIntOrNull()
        val minutes = rx("(\\d{2,3})\\s*-?\\s*min").find(goal)?.groupValues?.get(1)?.toIntOrNull()
        val total = when {
            explicit != null -> explicit
            minutes != null -> minutes / 6
            fullBody -> 8
            muscles.size == 1 -> 5
            muscles.size <= 3 -> 6
            else -> muscles.size.coerceIn(6, 8)
        }.coerceIn(3, maxTotal)

        return WorkoutIntent(muscles.toList(), equipment, fullBody, total, recognized)
    }

    private fun matchesEquipment(ex: Exercise, equipment: Set<String>): Boolean =
        equipment.isEmpty() || ex.equipmentList.any { e -> equipment.any { it.equals(e, ignoreCase = true) } }

    fun plan(
        intent: WorkoutIntent,
        all: List<Exercise>,
        maxTotal: Int,
        candidatesPerSlot: Int
    ): WorkoutPlan {
        fun build(equipment: Set<String>): List<Pair<String, List<Exercise>>> =
            intent.muscles.mapNotNull { m ->
                val pool = all.filter { it.muscle.equals(m, ignoreCase = true) && matchesEquipment(it, equipment) }
                if (pool.isEmpty()) null else m to pool
            }

        var relaxed = false
        var usable = build(intent.equipment)
        if (usable.isEmpty() && intent.equipment.isNotEmpty()) {
            usable = build(emptySet())
            relaxed = true
        }

        val total = minOf(intent.totalExercises, maxTotal, usable.sumOf { it.second.size })
        val quotas = IntArray(usable.size)
        var assigned = 0
        while (assigned < total) {
            var progressed = false
            for (i in usable.indices) {
                if (assigned >= total) break
                if (quotas[i] < usable[i].second.size) {
                    quotas[i]++
                    assigned++
                    progressed = true
                }
            }
            if (!progressed) break
        }

        val slots = usable.mapIndexedNotNull { i, (muscle, pool) ->
            if (quotas[i] == 0) null
            else PlanSlot(muscle, quotas[i], pool).also {
                it.candidates = pool.shuffled().take(maxOf(candidatesPerSlot, quotas[i]))
            }
        }
        return WorkoutPlan(intent, slots, relaxed)
    }

    /**
     * Keeps only model picks that fit the plan (right muscle, within quota, no
     * repeats), then fills every unmet quota from the slot's own pool.
     */
    fun enforce(plan: WorkoutPlan, modelPicks: List<Exercise>): List<Exercise> {
        val bySlot = plan.slots.associateBy { it.muscle.lowercase() }
        val chosen = mutableListOf<Exercise>()
        val counts = mutableMapOf<String, Int>()

        for (ex in modelPicks) {
            val slot = bySlot[ex.muscle.lowercase()] ?: continue
            if (chosen.any { it.id == ex.id }) continue
            if (slot.pool.none { it.id == ex.id }) continue
            val have = counts[slot.muscle] ?: 0
            if (have >= slot.quota) continue
            chosen.add(ex)
            counts[slot.muscle] = have + 1
        }

        for (slot in plan.slots) {
            var have = counts[slot.muscle] ?: 0
            for (ex in slot.pool.shuffled()) {
                if (have >= slot.quota) break
                if (chosen.none { it.id == ex.id }) {
                    chosen.add(ex)
                    have++
                }
            }
        }
        return chosen
    }

    /** Sets / reps / rest by exercise type; a model's own values win when given. */
    fun defaultPrescription(ex: Exercise, goal: String): Triple<Int, String, Int> {
        val g = goal.lowercase()
        val sets = if (g.contains("hiit") || g.contains("circuit")) 4 else 3
        val reps = when {
            ex.muscle == "Core" -> "30-45s"
            ex.equipment == "Bodyweight" -> "12-15"
            else -> "8-12"
        }
        val rest = if (g.contains("quick") || g.contains("hiit")) 45 else 60
        return Triple(sets, reps, rest)
    }
}
