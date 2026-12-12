package com.example.ui

import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ai.TrinetraModule
import com.example.ui.theme.EmergencyCrimson
import com.example.ui.theme.SkyBlue400
import com.example.ui.theme.Teal400
import com.example.viewmodel.TrinetraUiState
import com.example.viewmodel.TrinetraViewModel
import com.example.vision.DetectedItem
import com.example.vision.VisionScanMode
import java.util.concurrent.Executors

private const val CAM_TAG = "VisionCameraStudio"

@Composable
fun VisionCameraStudioScreen(
    uiState: TrinetraUiState,
    viewModel: TrinetraViewModel,
    hasCameraPermission: Boolean
) {
    // Zero-permission Android Photo Picker (Play Policy compliant)
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.processGalleryImageForVision(uri)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Vision mode switcher chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                Triple(VisionScanMode.OBJECTS, TrinetraModule.VISION_OBJECTS, "Objects"),
                Triple(VisionScanMode.OBSTACLES, TrinetraModule.VISION_OBSTACLES, "Obstacles"),
                Triple(VisionScanMode.SURROUNDINGS, TrinetraModule.VISION_SURROUNDINGS, "Surroundings"),
                Triple(VisionScanMode.OCR_DOCUMENT, TrinetraModule.VISION_OCR, "Read Text"),
                Triple(VisionScanMode.OCR_MEDICINE, TrinetraModule.VISION_OCR, "Medicine"),
                Triple(VisionScanMode.OCR_PRESCRIPTION, TrinetraModule.VISION_OCR, "Prescription")
            ).forEach { (mode, targetModule, label) ->
                FilterChip(
                    selected = uiState.visionMode == mode,
                    onClick = { viewModel.startVisionMode(mode, targetModule, hasCameraPermission) },
                    label = { Text(label, style = MaterialTheme.typography.labelLarge) },
                    modifier = Modifier.height(48.dp)
                )
            }
        }

        // Camera preview viewport with ML Kit bounding boxes
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(310.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(
                    width = 2.dp,
                    color = if (uiState.obstacleAlert != null && uiState.visionMode == VisionScanMode.OBSTACLES)
                        EmergencyCrimson else Teal400.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(22.dp)
                )
        ) {
            if (uiState.cameraActive && hasCameraPermission) {
                LiveCameraPreviewHost(
                    viewModel = viewModel,
                    currentMode = uiState.visionMode
                )

                // Bounding box overlay for ML Kit Object Detection
                if (uiState.detectedItems.isNotEmpty() &&
                    (uiState.visionMode == VisionScanMode.OBJECTS || uiState.visionMode == VisionScanMode.OBSTACLES)
                ) {
                    DetectionBoxOverlay(
                        items = uiState.detectedItems,
                        highlightObstacle = uiState.visionMode == VisionScanMode.OBSTACLES
                    )
                }

                // Top status pill
                Surface(
                    color = MaterialTheme.colorScheme.background.copy(alpha = 0.82f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp)
                ) {
                    Text(
                        text = uiState.visionStatusText,
                        style = MaterialTheme.typography.labelMedium,
                        color = Teal400,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }

                // Obstacle alert banner
                if (uiState.obstacleAlert != null && uiState.visionMode == VisionScanMode.OBSTACLES) {
                    Surface(
                        color = EmergencyCrimson.copy(alpha = 0.94f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Default.Warning, contentDescription = "Obstacle Warning", tint = Color.White)
                            Text(
                                text = uiState.obstacleAlert.message,
                                style = MaterialTheme.typography.titleSmall,
                                color = Color.White
                            )
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.CameraAlt,
                        contentDescription = null,
                        tint = SkyBlue400,
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = if (!hasCameraPermission) {
                            "Camera permission required for live scanning"
                        } else {
                            "Camera paused. Tap Start Live Scan or speak a vision command."
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = {
                            viewModel.startVisionMode(uiState.visionMode, uiState.activeModule, hasCameraPermission)
                        },
                        modifier = Modifier
                            .height(54.dp)
                            .testTag("start_live_camera_button")
                    ) {
                        Icon(Icons.Default.Visibility, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Start Live Camera", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        // Primary action controls for current vision mode
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (uiState.visionMode) {
                VisionScanMode.SURROUNDINGS, VisionScanMode.OBJECTS, VisionScanMode.OBSTACLES -> {
                    Button(
                        onClick = { viewModel.analyzeCurrentSurroundings() },
                        enabled = !uiState.isAiBusy,
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp)
                            .testTag("describe_scene_now_button")
                            .semantics { contentDescription = "Describe surroundings with Gemini AI now" }
                    ) {
                        Icon(Icons.Default.Visibility, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Describe Scene", style = MaterialTheme.typography.labelLarge)
                    }
                }

                VisionScanMode.OCR_DOCUMENT, VisionScanMode.OCR_MEDICINE, VisionScanMode.OCR_PRESCRIPTION -> {
                    Button(
                        onClick = { viewModel.captureAndReadDocument() },
                        enabled = !uiState.isAiBusy,
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp)
                            .testTag("capture_read_text_button")
                            .semantics { contentDescription = "Capture and read text aloud" }
                    ) {
                        Icon(
                            imageVector = if (uiState.visionMode == VisionScanMode.OCR_DOCUMENT)
                                Icons.Default.DocumentScanner else Icons.Default.Medication,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Capture & Read", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            OutlinedButton(
                onClick = {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                modifier = Modifier
                    .height(56.dp)
                    .testTag("gallery_upload_button")
                    .semantics { contentDescription = "Pick photo from gallery to analyze" }
            ) {
                Icon(Icons.Default.PhotoLibrary, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Gallery", style = MaterialTheme.typography.labelLarge)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = {
                    val last = viewModel.voiceController.lastSpokenText.value
                    if (last.isNotBlank()) viewModel.voiceController.speak(last)
                },
                modifier = Modifier.weight(1f).height(52.dp).testTag("vision_repeat_button")
            ) {
                Icon(Icons.Default.Replay, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Repeat Aloud", style = MaterialTheme.typography.labelLarge)
            }

            if (uiState.cameraActive) {
                Button(
                    onClick = { viewModel.stopActiveOperation() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    ),
                    modifier = Modifier.weight(1f).height(52.dp).testTag("stop_camera_button")
                ) {
                    Icon(Icons.Default.StopCircle, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Stop Camera", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        // Live ML Kit Detections summary card
        if (uiState.detectedItems.isNotEmpty() &&
            (uiState.visionMode == VisionScanMode.OBJECTS || uiState.visionMode == VisionScanMode.OBSTACLES)
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "On-Device ML Kit Detections",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    uiState.detectedItems.take(5).forEach { item ->
                        Text(
                            text = "• ${item.label} — ${item.zone.spokenLabel} (${(item.confidence * 100).toInt()}%)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = "Tip: Ask \"Where is the ${uiState.detectedItems.first().label}?\" or tap Describe Scene for full room details.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Scene description result card
        if (uiState.lastSceneDescription.isNotBlank()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Gemini Surroundings Description",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        text = uiState.lastSceneDescription,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // OCR & Prescription result card
        if (uiState.liveOcrPreview.isNotBlank() || uiState.lastDocumentAnalysis != null) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val analysis = uiState.lastDocumentAnalysis
                    Text(
                        text = analysis?.title ?: "Live On-Device OCR Text",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = uiState.liveOcrPreview,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!analysis?.summary.isNullOrBlank()) {
                        Text(
                            text = "Summary: ${analysis?.summary}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    if (!analysis?.uncertainTerms.isNullOrEmpty()) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Uncertain OCR terms (please verify with a doctor or pharmacist): ${analysis?.uncertainTerms?.joinToString(", ")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun LiveCameraPreviewHost(
    viewModel: TrinetraViewModel,
    currentMode: VisionScanMode
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestMode by rememberUpdatedState(currentMode)
    val analyzerExecutor = remember { Executors.newSingleThreadExecutor() }
    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    DisposableEffect(lifecycleOwner) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val listener = Runnable {
            try {
                val cameraProvider = cameraProviderFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val imageAnalysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { analysis ->
                        analysis.setAnalyzer(
                            analyzerExecutor,
                            viewModel.visionEngine.createLiveAnalyzer(
                                modeProvider = { latestMode },
                                onObjectsDetected = { items, alert ->
                                    viewModel.onLiveObjectsDetected(items, alert)
                                },
                                onLiveOcrText = { text ->
                                    viewModel.onLiveOcrTextDetected(text)
                                },
                                onLatestBitmap = { bmp ->
                                    viewModel.onCameraFrameBitmap(bmp)
                                }
                            )
                        )
                    }
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    imageAnalysis
                )
            } catch (e: Exception) {
                Log.e(CAM_TAG, "Failed to bind CameraX use cases", e)
            }
        }
        cameraProviderFuture.addListener(listener, ContextCompat.getMainExecutor(context))

        onDispose {
            try {
                if (cameraProviderFuture.isDone) {
                    cameraProviderFuture.get().unbindAll()
                }
            } catch (_: Exception) {
            }
            analyzerExecutor.shutdown()
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
private fun DetectionBoxOverlay(
    items: List<DetectedItem>,
    highlightObstacle: Boolean
) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        items.forEach { item ->
            val left = item.normalizedBox.left * size.width
            val top = item.normalizedBox.top * size.height
            val width = (item.normalizedBox.right - item.normalizedBox.left) * size.width
            val height = (item.normalizedBox.bottom - item.normalizedBox.top) * size.height
            val strokeColor = if (highlightObstacle && item.relativeArea >= 0.16f) {
                EmergencyCrimson
            } else {
                Teal400
            }
            drawRect(
                color = strokeColor,
                topLeft = Offset(left, top),
                size = Size(width.coerceAtLeast(2f), height.coerceAtLeast(2f)),
                style = Stroke(width = 5f)
            )
        }
    }
}
