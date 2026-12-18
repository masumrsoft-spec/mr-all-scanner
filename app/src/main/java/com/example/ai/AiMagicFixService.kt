package com.example.ai

import android.util.Log
import com.example.data.local.ScanFilterType
import com.example.imaging.ImageProcessor
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "AiMagicFixService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

data class AiMagicFixPlan(
    val explanation: String,
    val applyImageEnhancement: Boolean,
    val quarterTurnDegrees: Int,
    val fineDeskewDegrees: Float,
    val filterMode: ScanFilterType?,
    val removeShadows: Boolean,
    val brightnessDelta: Float,
    val contrastMultiplier: Float,
    val sharpenInk: Float,
    val applyTextFix: Boolean,
    val fixedText: String
)

class AiMagicFixService {

    private val magicFixSchema = Schema.obj(
        properties = mapOf(
            "explanation" to Schema.string(
                description = "Brief 1-2 sentence summary of fixes applied, in the same language as the user's request (Bengali or English)."
            ),
            "applyImageEnhancement" to Schema.boolean(
                description = "True if image geometry, rotation, shadows, brightness, contrast, filter, or sharpness should be updated."
            ),
            "quarterTurnDegrees" to Schema.integer(
                description = "Clockwise coarse rotation in degrees if page is sideways or upside down: 0, 90, 180, or 270."
            ),
            "fineDeskewDegrees" to Schema.double(
                description = "Clockwise fine angle correction in degrees from -15.0 to 15.0 to level tilted text lines horizontally."
            ),
            "filterMode" to Schema.enumeration(
                values = listOf("KEEP", "MAGIC_COLOR", "BW_DOCUMENT", "GRAYSCALE", "ORIGINAL"),
                description = "Recommended color filter mode. Use KEEP if current look should be preserved."
            ),
            "removeShadows" to Schema.boolean(
                description = "True to normalize uneven lighting and remove shadows, creases, or gray/yellow stains."
            ),
            "brightnessDelta" to Schema.double(
                description = "Brightness adjustment from -0.25 to 0.25 (0.0 for no change)."
            ),
            "contrastMultiplier" to Schema.double(
                description = "Contrast multiplier from 0.85 to 1.75 (1.0 for no change)."
            ),
            "sharpenInk" to Schema.double(
                description = "Ink sharpening intensity from 0.0 to 1.0 to crisp up blurry or faded text."
            ),
            "applyTextFix" to Schema.boolean(
                description = "True if the user wants extracted document text corrected, spell-checked, cleaned, or formatted."
            ),
            "fixedText" to Schema.string(
                description = "Cleaned, spell-checked, and cleanly formatted document text in Bengali (বাংলা Unicode) and/or English matching the image."
            )
        ),
        optionalProperties = listOf("fixedText")
    )

    private val sharedSystemInstruction = content {
        text(
            "You are the AI Magic Fix engine inside MR All Scanner. " +
                "Users give instructions in Bengali (বাংলা) or English to fix scanned documents, receipts, letters, ID cards, or notes.\n" +
                "Inspect the scanned page image carefully along with any existing OCR text and return a JSON plan:\n" +
                "- If the page looks tilted/crooked (বাঁকা), estimate accurate fineDeskewDegrees (-15.0 to 15.0 clockwise) or quarterTurnDegrees (0, 90, 180, 270) to make text lines horizontal.\n" +
                "- If shadows, stains, uneven lighting, or dull background are present or requested, set removeShadows = true and choose MAGIC_COLOR or BW_DOCUMENT with suitable contrast/brightness.\n" +
                "- If ink is faded, blurry, or readability enhancement is requested, set sharpenInk between 0.45 and 0.90.\n" +
                "- If the user asks to fix spelling, grammar, punctuation, formatting, or extract clean text (or chooses Fix Spelling & Format), set applyTextFix = true and produce accurate, neatly formatted text in fixedText (preserving original Bengali Unicode and/or English).\n" +
                "- Always write explanation in the same language as the user's prompt (Bengali if prompted in Bengali, English if prompted in English)."
        )
    }

    private fun createConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = magicFixSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = createConfig(ThinkingLevel.LOW),
            systemInstruction = sharedSystemInstruction
        )
    }

    private val fallbackModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = createConfig(ThinkingLevel.MINIMAL),
            systemInstruction = sharedSystemInstruction
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary AI Magic Fix model timed out; failing over to flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary AI Magic Fix model hit transient error; failing over to flash-lite", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun analyzeDocumentFix(
        imagePath: String,
        existingOcrText: String,
        userInstruction: String
    ): Result<AiMagicFixPlan> = withContext(Dispatchers.IO) {
        val cleanInstruction = userInstruction.trim()
        if (cleanInstruction.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Please enter an instruction or pick a preset."))
        }

        val bitmap = ImageProcessor.decodeSampledBitmap(imagePath, 1600)
            ?: return@withContext Result.failure(IllegalStateException("Unable to load scanned page image."))

        try {
            val jsonString = runWithFallback { model ->
                val prompt = content {
                    image(bitmap)
                    val ocrContext = existingOcrText.trim().let {
                        if (it.isEmpty()) "None extracted yet." else it.take(6000)
                    }
                    text(
                        "User Instruction: \"$cleanInstruction\"\n" +
                            "Existing Extracted OCR Text:\n$ocrContext\n\n" +
                            "Analyze the scanned page image and the user's request, then return the JSON fix plan."
                    )
                }
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                    }
                }
                buffer.toString().trim()
            }

            if (jsonString.isBlank()) {
                return@withContext Result.failure(IllegalStateException("AI returned an empty response."))
            }

            val obj = JSONObject(jsonString)
            val explanation = obj.optString("explanation", "Document adjustments prepared.")
                .ifBlank { "Document adjustments prepared." }
            val applyImage = obj.optBoolean("applyImageEnhancement", false)
            val rawQuarter = obj.optInt("quarterTurnDegrees", 0)
            val quarterTurn = when (((rawQuarter % 360) + 360) % 360) {
                in 45..134 -> 90
                in 135..224 -> 180
                in 225..314 -> 270
                else -> 0
            }
            val deskew = obj.optDouble("fineDeskewDegrees", 0.0).toFloat().coerceIn(-15f, 15f)
            val filterModeStr = obj.optString("filterMode", "KEEP")
            val filterMode = when (filterModeStr.uppercase()) {
                "MAGIC_COLOR" -> ScanFilterType.MAGIC_COLOR
                "BW_DOCUMENT" -> ScanFilterType.BW_DOCUMENT
                "GRAYSCALE" -> ScanFilterType.GRAYSCALE
                "ORIGINAL" -> ScanFilterType.ORIGINAL
                else -> null
            }
            val removeShadows = obj.optBoolean("removeShadows", false)
            val brightnessDelta = obj.optDouble("brightnessDelta", 0.0).toFloat().coerceIn(-0.25f, 0.25f)
            val contrastMultiplier = obj.optDouble("contrastMultiplier", 1.0).toFloat().coerceIn(0.85f, 1.75f)
            val sharpenInk = obj.optDouble("sharpenInk", 0.0).toFloat().coerceIn(0f, 1f)
            val applyTextFix = obj.optBoolean("applyTextFix", false)
            val fixedText = obj.optString("fixedText", "").trim()

            Result.success(
                AiMagicFixPlan(
                    explanation = explanation,
                    applyImageEnhancement = applyImage,
                    quarterTurnDegrees = quarterTurn,
                    fineDeskewDegrees = deskew,
                    filterMode = filterMode,
                    removeShadows = removeShadows,
                    brightnessDelta = brightnessDelta,
                    contrastMultiplier = contrastMultiplier,
                    sharpenInk = sharpenInk,
                    applyTextFix = applyTextFix && fixedText.isNotEmpty(),
                    fixedText = fixedText
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI Magic Fix timed out after fallback attempt", e)
            Result.failure(Exception("AI request timed out. Check your internet connection and try again.", e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI Magic Fix failed", e)
            Result.failure(Exception(e.localizedMessage ?: "AI Magic Fix failed.", e))
        } finally {
            bitmap.recycle()
        }
    }
}
