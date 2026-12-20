package com.example.fitapp.generator

import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.ModelPreference
import com.google.mlkit.genai.prompt.ModelReleaseStage
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import com.google.mlkit.genai.prompt.generationConfig
import com.google.mlkit.genai.prompt.modelConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Status states from ML Kit's GenAI Prompt API:
 * UNAVAILABLE — not a supported device, or status not fetched yet
 * DOWNLOADABLE — supported, model not on-device yet
 * DOWNLOADING  — feature download in progress
 * AVAILABLE    — ready to call generate()
 */
enum class AiCoreStatus {
    UNAVAILABLE,
    DOWNLOADABLE,
    DOWNLOADING,
    AVAILABLE
}

/** Raised when generate() is called but Gemini Nano isn't AVAILABLE. */
class AiCoreUnavailableError(message: String) : RuntimeException(message)

/**
 * Direct on-device tap into ML Kit's GenAI Prompt API (Gemini Nano / AI Core).
 * Needs a device whose AI Core supports Gemini Nano (Pixel and other supported
 * OEMs) with a locked bootloader, and the model already set up on-device.
 *
 * Talks to com.google.mlkit:genai-prompt directly from Kotlin — no
 * platform-channel layer, called straight from the app. No download flow
 * here: the model
 * is expected to already be present on the device.
 */
object AiCoreEngine {

    // Newest Nano first: the PREVIEW stage serves the latest model (e.g. Gemini
    // Nano 4 via the AICore Developer Preview). Per the Prompt API docs there is
    // no list of configs, so each is probed with checkStatus() and the STABLE
    // default is the fallback when preview isn't available on the device.
    private val previewModel by lazy {
        Generation.getClient(
            generationConfig {
                modelConfig = modelConfig {
                    releaseStage = ModelReleaseStage.PREVIEW
                    preference = ModelPreference.FULL
                }
            }
        )
    }
    private val stableModel by lazy { Generation.getClient() }

    private suspend fun activeModel(): GenerativeModel {
        try {
            if (previewModel.checkStatus() == FeatureStatus.AVAILABLE) return previewModel
        } catch (e: Exception) {
            // Preview config unsupported on this device: use stable.
        }
        return stableModel
    }

    suspend fun checkStatus(): AiCoreStatus = withContext(Dispatchers.IO) {
        try {
            when (activeModel().checkStatus()) {
                FeatureStatus.UNAVAILABLE -> AiCoreStatus.UNAVAILABLE
                FeatureStatus.DOWNLOADABLE -> AiCoreStatus.DOWNLOADABLE
                FeatureStatus.DOWNLOADING -> AiCoreStatus.DOWNLOADING
                FeatureStatus.AVAILABLE -> AiCoreStatus.AVAILABLE
                else -> AiCoreStatus.UNAVAILABLE
            }
        } catch (e: Exception) {
            // Non-Pixel / unsupported device, or ML Kit not reachable.
            AiCoreStatus.UNAVAILABLE
        }
    }

    /**
     * Runs one non-streaming generateContent() call against Gemini Nano.
     * Throws [AiCoreUnavailableError] if the model isn't AVAILABLE, or
     * a plain exception for any other AI Core-side failure.
     */
    // Docs: input + output tokens must fit getTokenLimit() (typically ~4K); the 4K
    // output limit arrived in beta3. On beta2 this app saw the device reject anything
    // above 256 ("maxOutputTokens must be between 1 and 256"), so a larger request is
    // retried once at LEGACY_OUTPUT_CAP before giving up on a model.
    private const val MAX_OUTPUT_TOKENS_CAP = 1024
    private const val LEGACY_OUTPUT_CAP = 256
    private const val TOKEN_MARGIN = 32

    /** Variant that served the last successful generate(), e.g. "nano-v4-full"; null before the first. */
    @Volatile
    var lastServedModel: String? = null
        private set

    /** Loads Gemini Nano into memory so the first real request skips the cold start. */
    suspend fun warmup() = withContext(Dispatchers.IO) {
        try {
            activeModel().warmup()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // Best effort: generate() still works cold.
        }
    }

    suspend fun generate(
        prompt: String,
        temperature: Float = 0.3f,
        topK: Int = 16,
        maxOutputTokens: Int = MAX_OUTPUT_TOKENS_CAP
    ): String = withContext(Dispatchers.IO) {
        // Preview (Nano 4) first; if it fails mid-inference (e.g. COMPUTE_ERROR from
        // a half-installed model), retry on the stable model before giving up.
        val ready = listOf(previewModel, stableModel).filter {
            try {
                it.checkStatus() == FeatureStatus.AVAILABLE
            } catch (e: Exception) {
                false
            }
        }
        if (ready.isEmpty()) {
            throw AiCoreUnavailableError("Gemini Nano status is ${activeModel().checkStatus()}, not AVAILABLE.")
        }

        var lastError: Exception? = null
        fun request(outputTokens: Int) = generateContentRequest(TextPart(prompt)) {
            this.temperature = temperature
            this.topK = topK
            this.maxOutputTokens = outputTokens
        }

        for (model in ready) {
            try {
                // Input and output share the device's token window: size the output to
                // what is left, and fail with a clear reason if the prompt alone is too big.
                val limit = model.getTokenLimit()
                val promptTokens = model.countTokens(request(1)).totalTokens
                val budget = limit - promptTokens - TOKEN_MARGIN
                if (budget < 1) {
                    throw IllegalStateException("Prompt too long for on-device model ($promptTokens of $limit tokens)")
                }
                val wanted = minOf(maxOutputTokens.coerceIn(1, MAX_OUTPUT_TOKENS_CAP), budget)

                val response = try {
                    model.generateContent(request(wanted))
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (wanted <= LEGACY_OUTPUT_CAP) throw e
                    model.generateContent(request(LEGACY_OUTPUT_CAP))
                }
                // Never leave this empty: if the name can't be read, say which config
                // served the call, and log why (adb logcat -s AiCoreEngine).
                val reported = try {
                    model.getBaseModelName()?.takeIf { it.isNotBlank() }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    android.util.Log.w("AiCoreEngine", "getBaseModelName() failed", e)
                    null
                }
                lastServedModel = reported ?: if (model === previewModel) "preview config" else "stable config"
                android.util.Log.i("AiCoreEngine", "served by $lastServedModel (name=$reported, tokenLimit=$limit, prompt=$promptTokens, out=$wanted)")
                return@withContext response.candidates.firstOrNull()?.text ?: ""
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: IllegalStateException("AI Core returned no result")
    }
}
