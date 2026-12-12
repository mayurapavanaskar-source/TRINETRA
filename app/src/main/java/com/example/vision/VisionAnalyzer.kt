package com.example.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.RectF
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.ObjectDetector
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val VISION_TAG = "VisionAnalyzer"

enum class VisionScanMode {
    OBJECTS,
    OBSTACLES,
    SURROUNDINGS,
    OCR_DOCUMENT,
    OCR_MEDICINE,
    OCR_PRESCRIPTION
}

enum class HorizontalZone(val spokenLabel: String) {
    LEFT("on the left side of the camera view"),
    CENTER("ahead in the center"),
    RIGHT("on the right side of the camera view")
}

data class DetectedItem(
    val label: String,
    val confidence: Float,
    val zone: HorizontalZone,
    val relativeArea: Float,
    val normalizedBox: RectF
)

data class ObstacleAlert(
    val message: String,
    val zone: HorizontalZone,
    val prominence: Float
)

suspend fun <T> Task<T>.awaitMlKit(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { result ->
        if (cont.isActive) cont.resume(result)
    }
    addOnFailureListener { e ->
        if (cont.isActive) cont.resumeWithException(e)
    }
    addOnCanceledListener {
        cont.cancel()
    }
}

class TrinetraVisionEngine(context: Context) {

    private val appContext = context.applicationContext

    private fun ensureMlKitAccelerationStore() {
        try {
            val dir = java.io.File(appContext.filesDir, "com.google.mlkit.acceleration")
            if (!dir.exists()) dir.mkdirs()
            val protoFile = java.io.File(dir, "com.google.perception.acceleration_analytics_storage_v2.")
            if (!protoFile.exists()) protoFile.createNewFile()
        } catch (e: Exception) {
            Log.w(VISION_TAG, "Unable to initialize ML Kit acceleration store: ${e.message}")
        }
    }

    private val objectDetectorDelegate = lazy {
        ensureMlKitAccelerationStore()
        val options = ObjectDetectorOptions.Builder()
            .setDetectorMode(ObjectDetectorOptions.STREAM_MODE)
            .enableMultipleObjects()
            .enableClassification()
            .build()
        ObjectDetection.getClient(options)
    }
    private val objectDetector: ObjectDetector by objectDetectorDelegate

    private val textRecognizerDelegate = lazy {
        ensureMlKitAccelerationStore()
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }
    private val textRecognizer: TextRecognizer by textRecognizerDelegate

    suspend fun recognizeTextFromBitmap(bitmap: Bitmap): Result<String> {
        return try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val result = textRecognizer.process(image).awaitMlKit()
            Result.success(result.text.trim())
        } catch (e: Exception) {
            Log.e(VISION_TAG, "ML Kit text recognition failed", e)
            Result.failure(e)
        }
    }

    fun loadBitmapFromUri(context: Context, uri: Uri, maxDim: Int = 1280): Bitmap? {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val raw = BitmapFactory.decodeStream(stream) ?: return null
                scaleBitmap(raw, maxDim)
            }
        } catch (e: Exception) {
            Log.e(VISION_TAG, "Failed to decode gallery URI", e)
            null
        }
    }

    fun createLiveAnalyzer(
        modeProvider: () -> VisionScanMode,
        onObjectsDetected: (List<DetectedItem>, ObstacleAlert?) -> Unit,
        onLiveOcrText: (String) -> Unit,
        onLatestBitmap: (Bitmap) -> Unit
    ): ImageAnalysis.Analyzer {
        val busy = AtomicBoolean(false)
        var lastProcessedMs = 0L

        return object : ImageAnalysis.Analyzer {
            @OptIn(ExperimentalGetImage::class)
            override fun analyze(imageProxy: ImageProxy) {
                val now = System.currentTimeMillis()
                val mode = modeProvider()
                val intervalMs = when (mode) {
                    VisionScanMode.OBSTACLES -> 650L
                    VisionScanMode.OBJECTS -> 850L
                    VisionScanMode.OCR_DOCUMENT,
                    VisionScanMode.OCR_MEDICINE,
                    VisionScanMode.OCR_PRESCRIPTION -> 1100L
                    VisionScanMode.SURROUNDINGS -> 1200L
                }

                if (now - lastProcessedMs < intervalMs || !busy.compareAndSet(false, true)) {
                    imageProxy.close()
                    return
                }
                lastProcessedMs = now

                val mediaImage = imageProxy.image
                if (mediaImage == null) {
                    busy.set(false)
                    imageProxy.close()
                    return
                }

                val rotation = imageProxy.imageInfo.rotationDegrees
                val frameWidth = if (rotation == 90 || rotation == 270) imageProxy.height else imageProxy.width
                val frameHeight = if (rotation == 90 || rotation == 270) imageProxy.width else imageProxy.height

                // Capture a scaled bitmap for Gemini multimodal scene / follow-up requests
                try {
                    val rawBmp = imageProxy.toBitmap()
                    val rotated = rotateBitmap(rawBmp, rotation)
                    onLatestBitmap(scaleBitmap(rotated, 960))
                } catch (e: Exception) {
                    Log.w(VISION_TAG, "Frame bitmap copy skipped: ${e.message}")
                }

                val inputImage = InputImage.fromMediaImage(mediaImage, rotation)

                when (mode) {
                    VisionScanMode.OBJECTS, VisionScanMode.OBSTACLES -> {
                        objectDetector.process(inputImage)
                            .addOnSuccessListener { detectedList ->
                                val frameArea = (frameWidth * frameHeight).coerceAtLeast(1).toFloat()
                                val mapped = detectedList.map { obj ->
                                    val box = obj.boundingBox
                                    val centerXRatio = box.exactCenterX() / frameWidth.coerceAtLeast(1).toFloat()
                                    val zone = when {
                                        centerXRatio < 0.35f -> HorizontalZone.LEFT
                                        centerXRatio > 0.65f -> HorizontalZone.RIGHT
                                        else -> HorizontalZone.CENTER
                                    }
                                    val areaRatio = ((box.width().coerceAtLeast(0) * box.height().coerceAtLeast(0)) / frameArea)
                                        .coerceIn(0f, 1f)
                                    val topLabel = obj.labels.maxByOrNull { it.confidence }
                                    val labelName = topLabel?.text?.takeIf { it.isNotBlank() } ?: "Object"
                                    val conf = topLabel?.confidence ?: 0.5f

                                    val norm = RectF(
                                        (box.left.toFloat() / frameWidth.coerceAtLeast(1)).coerceIn(0f, 1f),
                                        (box.top.toFloat() / frameHeight.coerceAtLeast(1)).coerceIn(0f, 1f),
                                        (box.right.toFloat() / frameWidth.coerceAtLeast(1)).coerceIn(0f, 1f),
                                        (box.bottom.toFloat() / frameHeight.coerceAtLeast(1)).coerceIn(0f, 1f)
                                    )
                                    DetectedItem(labelName, conf, zone, areaRatio, norm)
                                }.sortedByDescending { it.relativeArea }

                                val prominentObstacle = mapped.firstOrNull {
                                    it.relativeArea >= 0.16f && it.zone == HorizontalZone.CENTER
                                } ?: mapped.firstOrNull { it.relativeArea >= 0.24f }

                                val alert = prominentObstacle?.let { item ->
                                    val dirPhrase = when (item.zone) {
                                        HorizontalZone.CENTER -> "ahead in the center"
                                        HorizontalZone.LEFT -> "on your left"
                                        HorizontalZone.RIGHT -> "on your right"
                                    }
                                    ObstacleAlert(
                                        message = "Warning. An object appears $dirPhrase. Please slow down.",
                                        zone = item.zone,
                                        prominence = item.relativeArea
                                    )
                                }
                                onObjectsDetected(mapped, alert)
                            }
                            .addOnFailureListener { e ->
                                Log.e(VISION_TAG, "ML Kit object detection failed", e)
                            }
                            .addOnCompleteListener {
                                busy.set(false)
                                imageProxy.close()
                            }
                    }

                    VisionScanMode.OCR_DOCUMENT,
                    VisionScanMode.OCR_MEDICINE,
                    VisionScanMode.OCR_PRESCRIPTION -> {
                        textRecognizer.process(inputImage)
                            .addOnSuccessListener { visionText ->
                                val cleanText = visionText.text.trim()
                                if (cleanText.isNotBlank()) {
                                    onLiveOcrText(cleanText)
                                }
                            }
                            .addOnFailureListener { e ->
                                Log.e(VISION_TAG, "ML Kit live OCR failed", e)
                            }
                            .addOnCompleteListener {
                                busy.set(false)
                                imageProxy.close()
                            }
                    }

                    VisionScanMode.SURROUNDINGS -> {
                        busy.set(false)
                        imageProxy.close()
                    }
                }
            }
        }
    }

    private fun rotateBitmap(bitmap: Bitmap, degrees: Int): Bitmap {
        if (degrees == 0) return bitmap
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun scaleBitmap(bitmap: Bitmap, maxDim: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxDim && h <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / maxOf(w, h).toFloat()
        return Bitmap.createScaledBitmap(
            bitmap,
            (w * ratio).toInt().coerceAtLeast(1),
            (h * ratio).toInt().coerceAtLeast(1),
            true
        )
    }

    fun close() {
        try {
            if (objectDetectorDelegate.isInitialized()) {
                objectDetector.close()
            }
            if (textRecognizerDelegate.isInitialized()) {
                textRecognizer.close()
            }
        } catch (_: Exception) {
        }
    }
}
