package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "TrinetraAiService"
private const val MODEL_PRIMARY = "gemini-4-hydrogen"
private const val MODEL_FALLBACK = "gemini-3.5-flash-lite"
private const val TIMEOUT_PRIMARY_MS = 25_000L
private const val TIMEOUT_FALLBACK_MS = 35_000L

private val RETRYABLE_HTTP_CODES = Regex("\\b(?:429|503|504)\\b")
private val FATAL_HTTP_CODES = Regex("\\b(?:400|401|403)\\b")
private val RETRYABLE_SERVER_KEYWORDS = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class DocumentAnalysisResult(
    val title: String,
    val spokenReading: String,
    val summary: String,
    val uncertainTerms: List<String>
)

class TrinetraAiService {

    private val intentOutputSchema = Schema.obj(
        properties = mapOf(
            "intent" to Schema.enumeration(
                values = TrinetraIntentType.entries.map { it.name },
                description = "Semantic intent enum"
            ),
            "target_module" to Schema.enumeration(
                values = TrinetraModule.entries.map { it.name },
                description = "Target UI module"
            ),
            "confidence" to Schema.double(description = "Confidence between 0.0 and 1.0"),
            "required_permissions" to Schema.array(
                items = Schema.enumeration(listOf("CAMERA", "RECORD_AUDIO", "LOCATION", "NOTIFICATIONS")),
                description = "Permissions needed"
            ),
            "requires_camera" to Schema.boolean(description = "Whether camera activation is needed"),
            "requires_confirmation" to Schema.boolean(description = "Whether spoken confirmation is needed first"),
            "parameters" to Schema.obj(
                properties = mapOf(
                    "destination" to Schema.string(nullable = true),
                    "medicine_name" to Schema.string(nullable = true),
                    "reminder_time" to Schema.string(nullable = true),
                    "query" to Schema.string(nullable = true)
                ),
                optionalProperties = listOf("destination", "medicine_name", "reminder_time", "query")
            ),
            "spoken_prompt" to Schema.string(description = "Concise spoken prompt for TTS")
        )
    )

    private val ocrOutputSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Document or medicine title"),
            "spoken_reading" to Schema.string(description = "Text formatted for speech synthesis"),
            "summary" to Schema.string(description = "Brief summary"),
            "uncertain_terms" to Schema.array(
                items = Schema.string(),
                description = "Blurry or unclear terms needing verification"
            )
        )
    )

    private val routerPrompt = content {
        text(
            "You route spoken requests for Trinetra, an assistive Android app for visually impaired people. " +
                "Map natural phrasing to one predefined intent enum. " +
                "Set requires_confirmation=true for OBJECT_DETECTION, OCR_READ_TEXT, HEALTHCARE_MEDICINE_SCAN, " +
                "HEALTHCARE_PRESCRIPTION_READ, BUS_BOOK, and EMERGENCY_SOS. " +
                "For OBJECT_DETECTION ask: 'You want me to identify objects around you. Shall I start the live camera scan?' " +
                "For OCR_READ_TEXT ask: 'You want me to read text in front of you. Shall I start the live camera scan?' " +
                "For OBSTACLE_DETECTION and SURROUNDINGS_DESCRIPTION set requires_camera=true and requires_confirmation=false. " +
                "For follow-up questions about the current scene, object positions, or last scanned text use FOLLOW_UP_QUESTION. " +
                "For 'stop' or 'cancel' use STOP_OPERATION. If ambiguous, use CLARIFY with low confidence."
        )
    }

    private fun buildIntentModel(name: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = name,
            systemInstruction = routerPrompt,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = intentOutputSchema
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            }
        )

    private fun buildVisionModel(name: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = name,
            systemInstruction = content {
                text(
                    "You describe camera scenes and answer follow-up questions for a visually impaired listener. " +
                        "Speak plainly without markdown symbols. Report only what is visible; never fabricate objects, " +
                        "exact distances, or medical advice."
                )
            },
            generationConfig = generationConfig {
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            }
        )

    private fun buildDocumentModel(name: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = name,
            systemInstruction = content {
                text(
                    "You read printed documents, signboards, medicine packaging, and prescriptions for a visually impaired listener. " +
                        "Combine visual inspection with any supplied ML Kit OCR text. List any unclear words in uncertain_terms. " +
                        "Never diagnose illness, invent dosages, or advise altering prescribed medication."
                )
            },
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = ocrOutputSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            }
        )

    private val primaryRouter by lazy { buildIntentModel(MODEL_PRIMARY, ThinkingLevel.LOW) }
    private val fallbackRouter by lazy { buildIntentModel(MODEL_FALLBACK, ThinkingLevel.MINIMAL) }

    private val primaryVision by lazy { buildVisionModel(MODEL_PRIMARY, ThinkingLevel.LOW) }
    private val fallbackVision by lazy { buildVisionModel(MODEL_FALLBACK, ThinkingLevel.MINIMAL) }

    private val primaryDocument by lazy { buildDocumentModel(MODEL_PRIMARY, ThinkingLevel.LOW) }
    private val fallbackDocument by lazy { buildDocumentModel(MODEL_FALLBACK, ThinkingLevel.MINIMAL) }

    private fun shouldFailover(error: Exception): Boolean {
        if (error is RequestTimeoutException || error is QuotaExceededException) return true
        if (error is ServerException) {
            val lower = error.message.orEmpty().lowercase()
            if ("app check" in lower || FATAL_HTTP_CODES.containsMatchIn(lower)) return false
            return RETRYABLE_HTTP_CODES.containsMatchIn(lower) ||
                RETRYABLE_SERVER_KEYWORDS.any { it in lower }
        }
        return false
    }

    private suspend fun <T> executeWithFailover(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        call: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(TIMEOUT_PRIMARY_MS) { call(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary Gemini call timed out; failing over to flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!shouldFailover(e)) throw e
            Log.w(TAG, "Primary Gemini call hit transient error; failing over", e)
        }
        return withTimeout(TIMEOUT_FALLBACK_MS) { call(fallback) }
    }

    suspend fun classifyIntent(
        utterance: String,
        activeModule: TrinetraModule,
        contextSummary: String,
        recentHistory: List<Pair<String, String>>
    ): Result<ParsedVoiceIntent> {
        return try {
            val turns = recentHistory.takeLast(6).joinToString("\n") { "${it.first}: ${it.second}" }
            val input = buildString {
                appendLine("Current module: ${activeModule.name}")
                appendLine("Active context: ${contextSummary.ifBlank { "none" }}")
                if (turns.isNotBlank()) {
                    appendLine("Recent turns:")
                    appendLine(turns)
                }
                appendLine("User utterance: $utterance")
            }

            val rawJson = executeWithFailover(primaryRouter, fallbackRouter) { model ->
                val sb = StringBuilder()
                model.generateContentStream(input).collect { chunk ->
                    sb.append(chunk.text.orEmpty())
                }
                sb.toString()
            }

            if (rawJson.isBlank()) {
                Result.failure(IllegalStateException("Gemini returned an empty intent payload."))
            } else {
                IntentSchemaValidator.parseAndValidate(rawJson)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Intent classification timed out", e)
            Result.failure(IllegalStateException("Voice request timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Intent classification error", e)
            Result.failure(e)
        }
    }

    suspend fun describeSurroundings(
        bitmap: Bitmap,
        focusPrompt: String = "Describe what is visible in front of the camera: people, furniture, objects, doors, and signs. Be concise and factual."
    ): Result<String> {
        return try {
            val resized = resizeForPayload(bitmap, 1024)
            val request = content {
                image(resized)
                text(focusPrompt)
            }
            val answer = executeWithFailover(primaryVision, fallbackVision) { model ->
                val sb = StringBuilder()
                model.generateContentStream(request).collect { chunk ->
                    val piece = chunk.text
                    if (!piece.isNullOrEmpty()) sb.append(piece)
                }
                sb.toString().trim()
            }
            if (answer.isBlank()) Result.failure(IllegalStateException("No scene description returned."))
            else Result.success(answer)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Surroundings request timed out", e)
            Result.failure(IllegalStateException("Scene analysis timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Surroundings analysis error", e)
            Result.failure(e)
        }
    }

    suspend fun answerVisualFollowUp(
        bitmap: Bitmap?,
        lastSceneSummary: String,
        detectedObjectsSummary: String,
        question: String,
        history: List<Content> = emptyList()
    ): Result<String> {
        return try {
            val request = content("user") {
                if (bitmap != null) image(resizeForPayload(bitmap, 1024))
                text(
                    "Last scene description: ${lastSceneSummary.ifBlank { "none" }}\n" +
                        "Latest detected objects and positions: ${detectedObjectsSummary.ifBlank { "none" }}\n" +
                        "Question: $question\n" +
                        "Answer briefly and truthfully for audio speech."
                )
            }
            val answer = executeWithFailover(primaryVision, fallbackVision) { model ->
                val session = model.startChat(history = history)
                val sb = StringBuilder()
                session.sendMessageStream(request).collect { chunk ->
                    val piece = chunk.text
                    if (!piece.isNullOrEmpty()) sb.append(piece)
                }
                sb.toString().trim()
            }
            if (answer.isBlank()) Result.failure(IllegalStateException("Empty visual answer."))
            else Result.success(answer)
        } catch (e: TimeoutCancellationException) {
            Result.failure(IllegalStateException("Follow-up timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Visual follow-up error", e)
            Result.failure(e)
        }
    }

    suspend fun analyzeDocumentOrPrescription(
        bitmap: Bitmap?,
        onDeviceOcrText: String,
        mode: String
    ): Result<DocumentAnalysisResult> {
        return try {
            val request = content {
                if (bitmap != null) image(resizeForPayload(bitmap, 1280))
                text(
                    "Document mode: $mode\n" +
                        "ML Kit on-device OCR text:\n${onDeviceOcrText.ifBlank { "(none detected)" }}\n" +
                        "Return structured JSON with title, spoken_reading, summary, and uncertain_terms."
                )
            }
            val rawJson = executeWithFailover(primaryDocument, fallbackDocument) { model ->
                val sb = StringBuilder()
                model.generateContentStream(request).collect { chunk ->
                    sb.append(chunk.text.orEmpty())
                }
                sb.toString()
            }
            if (rawJson.isBlank()) {
                return Result.failure(IllegalStateException("Empty document analysis payload."))
            }
            val obj = JSONObject(rawJson)
            val title = obj.optString("title", "Scanned Document").trim()
            val reading = obj.optString("spoken_reading", onDeviceOcrText).trim()
            val summary = obj.optString("summary", "").trim()
            val uncertainArr = obj.optJSONArray("uncertain_terms")
            val uncertain = buildList {
                if (uncertainArr != null) {
                    for (i in 0 until uncertainArr.length()) {
                        val entry = uncertainArr.optString(i).trim()
                        if (entry.isNotBlank()) add(entry)
                    }
                }
            }
            Result.success(DocumentAnalysisResult(title, reading, summary, uncertain))
        } catch (e: TimeoutCancellationException) {
            Result.failure(IllegalStateException("Document analysis timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Document analysis error", e)
            Result.failure(e)
        }
    }

    suspend fun answerTextFollowUp(
        extractedText: String,
        question: String
    ): Result<String> {
        return try {
            val input = "Extracted text:\n$extractedText\n\nUser follow-up: $question\nAnswer clearly for speech synthesis."
            val answer = executeWithFailover(primaryVision, fallbackVision) { model ->
                val sb = StringBuilder()
                model.generateContentStream(input).collect { chunk ->
                    val piece = chunk.text
                    if (!piece.isNullOrEmpty()) sb.append(piece)
                }
                sb.toString().trim()
            }
            if (answer.isBlank()) Result.failure(IllegalStateException("No answer returned."))
            else Result.success(answer)
        } catch (e: TimeoutCancellationException) {
            Result.failure(IllegalStateException("Request timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Text follow-up error", e)
            Result.failure(e)
        }
    }

    private fun resizeForPayload(bitmap: Bitmap, maxEdge: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxEdge && h <= maxEdge) return bitmap
        val scale = maxEdge.toFloat() / maxOf(w, h).toFloat()
        return Bitmap.createScaledBitmap(
            bitmap,
            (w * scale).toInt().coerceAtLeast(1),
            (h * scale).toInt().coerceAtLeast(1),
            true
        )
    }
}
