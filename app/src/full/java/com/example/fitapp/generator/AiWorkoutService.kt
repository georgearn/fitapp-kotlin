package com.example.fitapp.generator

import com.example.fitapp.BuildConfig
import com.example.fitapp.data.ExerciseCatalog
import com.example.fitapp.model.Exercise
import com.example.fitapp.model.Workout
import com.example.fitapp.model.WorkoutExercise
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.UUID
import java.util.concurrent.TimeUnit

enum class AiConnectionMode {
    CLOUD_GEMINI,
    ON_DEVICE_AI_CORE
}

/**
 * Both AI paths share one contract: [WorkoutPlanner] filters the exercise
 * library by muscle and equipment and fixes how many exercises each muscle
 * gets; the model only chooses among those candidates and writes the title;
 * [WorkoutPlanner.enforce] then discards anything off-plan and fills gaps.
 */
object AiWorkoutService {

    // Ids from the Gemini API models page (checked 2026-12-09). Tried in order; a
    // model that just worked is promoted to the front (see callGemini).
    // gemini-4-hydrogen is Google's default general-purpose model and is on the free tier.
    // Deliberately absent: gemini-2.5-flash / 2.5-pro (deprecated, silently rerouted),
    // gemini-3.1-flash-lite-preview and gemini-3-pro-preview (shut down).
    private val CANDIDATE_MODELS = listOf(
        "gemini-4-hydrogen",
        "gemini-3.8-flash",
        "gemini-3.6-flash",
        "gemini-3.5-flash-lite"
    )
    // "low" is valid on every model above. Gemini 4 Hydrogen defaults to "high", which
    // is wasted latency for picking ids from a short list. ("minimal" is rejected by
    // Gemini 4 and 3.8 Flash.)
    private const val THINKING_LEVEL = "low"
    // The key travels in a header, not the URL, so it never lands in proxy or crash logs.
    private const val API_URL = "https://generativelanguage.googleapis.com/v1beta/models/%s:generateContent"

    @Volatile
    private var lastGoodModel: String? = null

    val hasBuiltInKey: Boolean get() = BuildConfig.GEMINI_API_KEY.isNotBlank()

    /** The key was refused (401/403 or "API key not valid"): no other model will accept it either. */
    private class GeminiKeyRejected : RuntimeException("Gemini rejected the API key")

    // Nano shares one token window (~4K) between prompt and answer; AiCoreEngine
    // budgets the output and rejects an oversized prompt. A full-body prompt at these
    // sizes is roughly 1K tokens (about 10 per "id name" line).
    private const val NANO_MAX_EXERCISES = 10
    private const val NANO_CANDIDATES_PER_MUSCLE = 10
    private const val CLOUD_MAX_EXERCISES = 12
    private const val CLOUD_CANDIDATES_PER_MUSCLE = 12

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        // Two calls per workout, each walking the model list: bound the worst case.
        .callTimeout(40, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    private class ModelPick(val exercise: Exercise, val sets: Int?, val reps: String?, val restSec: Int?)
    private class ModelReply(val name: String?, val note: String?, val picks: List<ModelPick>)

    suspend fun generateWorkout(
        goal: String,
        mode: AiConnectionMode = AiConnectionMode.CLOUD_GEMINI,
        userApiKey: String? = null
    ): Result<Workout> = withContext(Dispatchers.IO) {
        when (mode) {
            AiConnectionMode.ON_DEVICE_AI_CORE -> generateAiCoreWorkout(goal)
            AiConnectionMode.CLOUD_GEMINI -> generateAiWorkout(goal, userApiKey)
        }
    }

    /**
     * On-device path: Gemini Nano via ML Kit's GenAI Prompt API (AI Core).
     * Falls back to the library planner alone when AI Core isn't available
     * or the on-device call fails.
     */
    suspend fun generateAiCoreWorkout(goal: String): Result<Workout> = withContext(Dispatchers.IO) {
        val status = AiCoreEngine.checkStatus()

        if (status != AiCoreStatus.AVAILABLE) {
            val reason = when (status) {
                AiCoreStatus.DOWNLOADING -> "Gemini Nano is still finishing setup on this device"
                else -> "Gemini Nano / AI Core isn't available on this device right now"
            }
            return@withContext Result.success(offlineWithReason(goal, reason))
        }

        try {
            // Step 1: Nano reads the goal and names real catalog muscles / equipment.
            // Keyword parsing is only the backup if its answer is empty or invalid.
            val keywordIntent = WorkoutPlanner.parseIntent(goal, NANO_MAX_EXERCISES)
            val intent = interpretGoal(goal, keywordIntent, NANO_MAX_EXERCISES) {
                AiCoreEngine.generate(it, temperature = 0.2f, maxOutputTokens = 128)
            } ?: keywordIntent

            val plan = WorkoutPlanner.plan(
                intent, ExerciseCatalog.allExercises, NANO_MAX_EXERCISES, NANO_CANDIDATES_PER_MUSCLE
            )
            if (plan.slots.isEmpty()) throw IllegalStateException("No library exercises match this goal")

            val responseText = AiCoreEngine.generate(buildPrompt(goal, plan, compact = true))
            if (responseText.isBlank()) throw IllegalStateException("Empty response from AI Core")

            val reply = parseReply(responseText, plan.candidateExercises)
            val workout = assemble(goal, plan, reply)
            val variant = AiCoreEngine.lastServedModel?.let { " ($it)" }.orEmpty()
            Result.success(workout.copy(note = "${workout.note} • 🧠 Powered by on-device Gemini Nano$variant (AI Core)"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.success(offlineWithReason(goal, "On-device generation failed (${e.message ?: "unknown error"})"))
        }
    }

    suspend fun generateAiWorkout(goal: String, userApiKey: String? = null): Result<Workout> = withContext(Dispatchers.IO) {
        val apiKey = userApiKey?.takeIf { it.isNotBlank() } ?: BuildConfig.GEMINI_API_KEY

        if (apiKey.isBlank()) {
            return@withContext Result.success(offlineWithReason(goal, "No Gemini API key set"))
        }

        try {
            // Step 1: Gemini reads the goal and names real catalog muscles / equipment.
            // Keyword parsing is only the backup if the call fails or answers nonsense.
            val keywordIntent = WorkoutPlanner.parseIntent(goal, CLOUD_MAX_EXERCISES)
            val intent = interpretGoal(goal, keywordIntent, CLOUD_MAX_EXERCISES) { prompt ->
                callGemini(prompt, apiKey) { it }?.first.orEmpty()
            } ?: keywordIntent

            // Step 2: code fetches matching exercises; Step 3: Gemini picks among them.
            val plan = WorkoutPlanner.plan(
                intent, ExerciseCatalog.allExercises, CLOUD_MAX_EXERCISES, CLOUD_CANDIDATES_PER_MUSCLE
            )
            if (plan.slots.isEmpty()) throw IllegalStateException("No library exercises match this goal")

            val picked = callGemini(buildPrompt(goal, plan, compact = false), apiKey) { text ->
                assemble(goal, plan, parseReply(text, plan.candidateExercises))
            }

            if (picked != null) {
                val (successfulWorkout, successfulModel) = picked
                Result.success(successfulWorkout.copy(note = "${successfulWorkout.note} • 🌐 Powered by Google Gemini ($successfulModel)"))
            } else {
                Result.success(offlineWithReason(goal, "Gemini unreachable or gave an unusable answer"))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: GeminiKeyRejected) {
            Result.success(offlineWithReason(goal, "Gemini rejected your API key — check it in Settings"))
        } catch (e: Exception) {
            Result.success(offlineWithReason(goal, "Gemini request failed"))
        }
    }

    // The ⚡ marker is what GenerateScreen reads to show "AI not used: <reason>".
    private fun offlineWithReason(goal: String, reason: String): Workout {
        val fallback = generateOfflineAiWorkout(goal)
        return fallback.copy(note = "${fallback.note} • ⚡ $reason — used offline engine instead")
    }

    /** Library planner with no model involved: used offline and as the error fallback. */
    fun generateOfflineAiWorkout(goal: String): Workout {
        val intent = WorkoutPlanner.parseIntent(goal, CLOUD_MAX_EXERCISES)
        val plan = WorkoutPlanner.plan(intent, ExerciseCatalog.allExercises, CLOUD_MAX_EXERCISES, 1)
        return assemble(goal, plan, reply = null)
    }

    /**
     * Tries each Gemini model in order until [parse] accepts the reply text.
     * Returns the parsed value and the model that produced it, or null.
     */
    private suspend fun <T> callGemini(prompt: String, apiKey: String, parse: (String) -> T): Pair<T, String>? {
        val requestBodyJson = buildJsonObject {
            putJsonArray("contents") {
                addJsonObject {
                    putJsonArray("parts") {
                        addJsonObject { put("text", prompt) }
                    }
                }
            }
            // No temperature/topP/topK: Gemini 4 ignores in-range values and 400s on
            // out-of-range ones, and thinkingLevel is the control it offers instead.
            putJsonObject("generationConfig") {
                put("responseMimeType", "application/json")
                putJsonObject("thinkingConfig") {
                    put("thinkingLevel", THINKING_LEVEL)
                }
            }
        }.toString()

        val order = lastGoodModel?.let { good -> listOf(good) + CANDIDATE_MODELS.filter { it != good } }
            ?: CANDIDATE_MODELS

        for (model in order) {
            currentCoroutineContext().ensureActive()
            try {
                val request = Request.Builder()
                    .url(String.format(API_URL, model))
                    .header("x-goog-api-key", apiKey)
                    .post(requestBodyJson.toRequestBody("application/json".toMediaType()))
                    .build()

                val (code, respString) = httpClient.newCall(request).execute().use {
                    it.code to it.body?.string().orEmpty()
                }
                if (code == 401 || code == 403 || (code == 400 && respString.contains("API_KEY_INVALID"))) {
                    throw GeminiKeyRejected()
                }
                // 404 (retired model), 429, 5xx, or a 400 for a model that dislikes a
                // config field: try the next candidate model.
                if (code !in 200..299 || respString.isBlank()) continue

                val text = json.parseToJsonElement(respString).jsonObject["candidates"]
                    ?.jsonArray?.firstOrNull()?.jsonObject?.get("content")?.jsonObject
                    ?.get("parts")?.jsonArray?.firstOrNull()?.jsonObject
                    ?.get("text")?.jsonPrimitive?.content ?: ""
                if (text.isBlank()) continue

                val parsed = parse(text)
                lastGoodModel = model
                return parsed to model
            } catch (e: CancellationException) {
                throw e
            } catch (e: GeminiKeyRejected) {
                throw e
            } catch (e: Exception) {
                continue
            }
        }
        return null
    }

    /**
     * Step 1 for both engines: the model maps the goal onto real catalog muscle /
     * equipment names. Anything not in the catalog is dropped; null when nothing
     * valid remains, so the caller keeps the keyword-parsed [base].
     */
    private suspend fun interpretGoal(
        goal: String,
        base: WorkoutIntent,
        maxTotal: Int,
        ask: suspend (String) -> String
    ): WorkoutIntent? {
        return try {
            val all = ExerciseCatalog.allExercises
            val muscles = all.map { it.muscle }.distinct().sorted()
            val equipment = all.flatMap { it.equipmentList }.distinct().sorted()
            val prompt = """
                A user wants a workout. Goal: $goal
                MUSCLES: ${muscles.joinToString(", ")}
                EQUIPMENT: ${equipment.joinToString(", ")}
                Pick the muscles the goal trains. Full body = all major groups (Legs, Chest, Upper Back, Shoulders, Glutes, Core, Triceps, Biceps). Push = Chest, Shoulders, Triceps. Pull = Upper Back, Biceps, Forearms.
                Pick equipment ONLY if the goal names or clearly implies it; otherwise leave it empty.
                Add "count" (3-$maxTotal) only if the goal states how many exercises or how long.
                Use only values from the lists. Reply JSON only: {"muscles":["..."],"equipment":["..."],"count":6}
            """.trimIndent()
            val text = ask(prompt)
            val start = text.indexOf('{')
            val end = text.lastIndexOf('}')
            if (start == -1 || end <= start) return null
            val obj = json.parseToJsonElement(text.substring(start, end + 1)).jsonObject

            fun JsonElement?.picked(valid: List<String>): List<String> =
                (this as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim() }
                    ?.mapNotNull { v -> valid.firstOrNull { it.equals(v, ignoreCase = true) } }
                    ?.distinct().orEmpty()

            val pickedMuscles = obj["muscles"].picked(muscles)
            val pickedEquipment = obj["equipment"].picked(equipment)
            if (pickedMuscles.isEmpty() && pickedEquipment.isEmpty()) return null

            // Equipment only ("kettlebell workout"): train the whole body with it.
            val fullBody = pickedMuscles.isEmpty() || pickedMuscles.size >= 6
            val finalMuscles = when {
                pickedMuscles.isEmpty() -> WorkoutPlanner.FULL_BODY_MUSCLES
                // Compound-first order so a short full-body workout keeps the big movers.
                fullBody -> pickedMuscles.sortedBy {
                    WorkoutPlanner.FULL_BODY_MUSCLES.indexOf(it).let { i -> if (i == -1) Int.MAX_VALUE else i }
                }
                else -> pickedMuscles
            }
            val statedCount = obj["count"]?.jsonPrimitive?.intOrNull?.takeIf { it in 3..maxTotal }
            val total = statedCount ?: when {
                // The keyword pass may have read an explicit "N exercises" / "N min".
                base.recognized && base.muscles == finalMuscles -> base.totalExercises
                fullBody -> 8
                finalMuscles.size == 1 -> 5
                finalMuscles.size <= 3 -> 6
                else -> finalMuscles.size.coerceIn(6, 8)
            }.coerceIn(3, maxTotal)

            WorkoutIntent(finalMuscles, pickedEquipment.toSet(), fullBody, total, recognized = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: GeminiKeyRejected) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    // Candidates are grouped by muscle with the exact pick count stated, so the
    // model has nothing to decide except WHICH of the eligible moves to use.
    private fun buildPrompt(goal: String, plan: WorkoutPlan, compact: Boolean): String {
        val groups = plan.slots.joinToString("\n\n") { slot ->
            val lines = slot.candidates.joinToString("\n") { ex ->
                if (compact) "${ex.id} ${ex.name}" else "${ex.id} | ${ex.name} | ${ex.equipment} | ${ex.level}"
            }
            "${slot.muscle} — pick exactly ${slot.quota}:\n$lines"
        }
        val total = plan.slots.sumOf { it.quota }
        return if (compact) {
            """
            You are a fitness coach. Build ONE workout of exactly $total exercises.
            Use ONLY the ids listed below, picking exactly the stated number from each muscle group. Do not invent ids.
            Order compound movements before isolation movements.
            Reply JSON only: {"name":"short title","note":"short sentence","exercises":[{"id":"<id>"}]}

            GOAL: $goal

            $groups
            """.trimIndent()
        } else {
            """
            You are an elite fitness coach building ONE workout of exactly $total exercises.
            Every listed exercise already matches the user's requested muscles and equipment.
            Use ONLY the listed ids, picking exactly the stated number from each muscle group. Never invent ids or add other exercises.
            Prefer variety (different movement patterns), and order multi-joint compound movements before isolation movements.
            Reply STRICT JSON, no prose, this exact shape:
            {"name":"short workout title","note":"one short motivating sentence","exercises":[{"id":"<id>","sets":3,"reps":"8-12","rest_sec":60}]}
            reps may be a range like "8-12" or a time like "30s".

            USER GOAL: $goal

            $groups
            """.trimIndent()
        }
    }

    private fun parseReply(text: String, candidates: List<Exercise>): ModelReply {
        var cleanText = text.trim()
        if (cleanText.startsWith("```")) {
            cleanText = cleanText.removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        }

        val parsed = try {
            json.parseToJsonElement(cleanText).jsonObject
        } catch (e: Exception) {
            repairTruncatedJson(cleanText) ?: throw e
        }

        val byId = candidates.associateBy { it.id }
        val picks = (parsed["exercises"] as? JsonArray).orEmpty().mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val ex = byId[obj["id"]?.jsonPrimitive?.contentOrNull] ?: return@mapNotNull null
            ModelPick(
                exercise = ex,
                sets = obj["sets"]?.jsonPrimitive?.intOrNull,
                reps = obj["reps"]?.jsonPrimitive?.contentOrNull,
                restSec = obj["rest_sec"]?.jsonPrimitive?.intOrNull
            )
        }
        return ModelReply(
            name = parsed["name"]?.jsonPrimitive?.contentOrNull,
            note = parsed["note"]?.jsonPrimitive?.contentOrNull,
            picks = picks
        )
    }

    private fun assemble(goal: String, plan: WorkoutPlan, reply: ModelReply?): Workout {
        val chosen = WorkoutPlanner.enforce(plan, reply?.picks?.map { it.exercise }.orEmpty())
        if (chosen.isEmpty()) throw IllegalStateException("No library exercises match this goal")

        val workoutExercises = chosen.map { ex ->
            val pick = reply?.picks?.firstOrNull { it.exercise.id == ex.id }
            val (defSets, defReps, defRest) = WorkoutPlanner.defaultPrescription(ex, goal)
            WorkoutExercise(
                exerciseId = ex.id,
                exerciseName = ex.name,
                muscle = ex.muscle,
                equipment = ex.equipment,
                sets = pick?.sets?.coerceIn(1, 8) ?: defSets,
                reps = pick?.reps?.takeIf { it.isNotBlank() } ?: defReps,
                restSec = pick?.restSec?.coerceIn(15, 300) ?: defRest,
                imageAsset = ex.imageAsset
            )
        }

        val intent = plan.intent
        val equipmentLabel = intent.equipment.joinToString(" / ")
        val title = reply?.name?.takeIf { it.isNotBlank() }
            ?: when {
                intent.fullBody -> "Full Body${if (equipmentLabel.isNotEmpty()) " $equipmentLabel" else ""} Workout"
                else -> "${plan.slots.take(2).joinToString(" & ") { it.muscle }}${if (equipmentLabel.isNotEmpty()) " ($equipmentLabel)" else ""} Workout"
            }
        val base = reply?.note?.takeIf { it.isNotBlank() }
            ?: "Tailored for: \"$goal\". Built from your exercise library."
        val relaxedNote = if (plan.equipmentRelaxed) {
            " No $equipmentLabel exercises exist for these muscles, so equipment was left open."
        } else ""

        return Workout(
            id = UUID.randomUUID().toString(),
            name = title,
            note = base + relaxedNote,
            exercises = workoutExercises,
            targetMuscles = workoutExercises.map { it.muscle }.distinct()
        )
    }

    private fun repairTruncatedJson(text: String): JsonObject? {
        val lastBrace = text.lastIndexOf('}')
        if (lastBrace == -1) return null
        var candidate = text.substring(0, lastBrace + 1)
        val openBrackets = candidate.count { it == '[' } - candidate.count { it == ']' }
        val openBraces = candidate.count { it == '{' } - candidate.count { it == '}' }
        repeat(openBrackets.coerceAtLeast(0)) { candidate += "]" }
        repeat(openBraces.coerceAtLeast(0)) { candidate += "}" }
        return try {
            json.parseToJsonElement(candidate).jsonObject
        } catch (e: Exception) {
            null
        }
    }
}
