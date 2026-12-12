package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sos
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.TrinetraModule
import com.example.auth.signOutUser
import com.example.ui.theme.EmergencyCrimson
import com.example.ui.theme.SkyBlue400
import com.example.ui.theme.Teal400
import com.example.ui.theme.TrinetraTheme
import com.example.viewmodel.DataLoadState
import com.example.viewmodel.TrinetraUiState
import com.example.viewmodel.TrinetraViewModel
import com.example.vision.VisionScanMode
import com.example.voice.VoiceEngineState
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.SharedFlow

enum class HardwareVoiceEvent {
    TRIGGER_LISTEN,
    STOP_ALL
}

@Composable
fun TrinetraAppRoot(
    hardwareEvents: SharedFlow<HardwareVoiceEvent>
) {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    var guestSessionActive by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    if (currentUser == null && !guestSessionActive) {
        TrinetraTheme(darkTheme = true) {
            GoogleAuthGateScreen(
                onAuthSuccess = { currentUser = Firebase.auth.currentUser },
                onContinueAsGuest = { guestSessionActive = true }
            )
        }
    } else {
        val uid = currentUser?.uid ?: "guest_local_user"
        key(uid) {
            AuthenticatedTrinetraShell(
                currentUserId = uid,
                hardwareEvents = hardwareEvents,
                onSignedOut = {
                    currentUser = null
                    guestSessionActive = false
                }
            )
        }
    }
}

@Composable
private fun AuthenticatedTrinetraShell(
    currentUserId: String,
    hardwareEvents: SharedFlow<HardwareVoiceEvent>,
    onSignedOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: TrinetraViewModel = viewModel(
        key = currentUserId,
        factory = TrinetraViewModel.factory(context, currentUserId)
    )

    val profileState by viewModel.userProfileState.collectAsStateWithLifecycle()
    val darkTheme = (profileState as? DataLoadState.Success)?.data?.highContrastDark ?: true

    TrinetraTheme(darkTheme = darkTheme) {
        TrinetraMainWorkspace(
            viewModel = viewModel,
            hardwareEvents = hardwareEvents,
            onSignOutClick = {
                viewModel.voiceController.stopAll()
                signOutUser(credentialManager, scope, onSignedOut)
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TrinetraMainWorkspace(
    viewModel: TrinetraViewModel,
    hardwareEvents: SharedFlow<HardwareVoiceEvent>,
    onSignOutClick: () -> Unit
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val voiceState by viewModel.voiceController.engineState.collectAsStateWithLifecycle()
    val partialTranscript by viewModel.voiceController.partialTranscript.collectAsStateWithLifecycle()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var showTextInputBar by remember { mutableStateOf(false) }
    var typedCommand by remember { mutableStateOf("") }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        viewModel.onPermissionResult("CAMERA", granted)
    }

    val locationPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasLocationPermission = granted
        viewModel.onPermissionResult("LOCATION", granted)
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted) {
            viewModel.voiceController.startListening(
                onResult = { spoken ->
                    viewModel.processUserUtterance(spoken, hasCameraPermission, hasLocationPermission)
                },
                onError = { err -> viewModel.voiceController.speak(err) }
            )
        } else {
            showTextInputBar = true
            viewModel.voiceController.speak("Microphone permission denied. You can type commands using the keyboard bar.")
        }
    }

    fun triggerVoiceListen() {
        if (voiceState == VoiceEngineState.LISTENING) {
            viewModel.voiceController.stopListening()
            return
        }
        if (hasMicPermission) {
            viewModel.voiceController.startListening(
                onResult = { spoken ->
                    viewModel.processUserUtterance(spoken, hasCameraPermission, hasLocationPermission)
                },
                onError = { err -> viewModel.voiceController.speak(err) }
            )
        } else {
            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // Request notification permission politely on Android 13+ for medicine reminders & announce welcome once
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        viewModel.announceDashboardWelcome()
    }

    // Handle ViewModel-initiated permission requests seamlessly when voice commands open camera/location
    LaunchedEffect(uiState.pendingPermissionRequest) {
        when (uiState.pendingPermissionRequest) {
            "CAMERA" -> cameraPermLauncher.launch(Manifest.permission.CAMERA)
            "LOCATION" -> locationPermLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    // Physical Volume Up / Volume Down button shortcuts
    LaunchedEffect(hardwareEvents) {
        hardwareEvents.collect { event ->
            when (event) {
                HardwareVoiceEvent.TRIGGER_LISTEN -> triggerVoiceListen()
                HardwareVoiceEvent.STOP_ALL -> viewModel.stopActiveOperation()
            }
        }
    }

    // BackHandler for all secondary/sub-screen modules
    BackHandler(enabled = uiState.activeModule != TrinetraModule.HOME) {
        viewModel.openModule(TrinetraModule.HOME)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = moduleTitle(uiState.activeModule),
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = when {
                                uiState.isAiBusy -> "Gemini AI Processing…"
                                voiceState == VoiceEngineState.LISTENING -> "Listening…"
                                voiceState == VoiceEngineState.SPEAKING -> "Speaking…"
                                else -> "Voice-First Assistive AI"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                navigationIcon = {
                    if (uiState.activeModule != TrinetraModule.HOME) {
                        IconButton(
                            onClick = { viewModel.openModule(TrinetraModule.HOME) },
                            modifier = Modifier.size(48.dp).testTag("nav_back_home_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back to Home Dashboard"
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = { viewModel.openModule(TrinetraModule.EMERGENCY_SOS) },
                        modifier = Modifier.size(48.dp).testTag("top_bar_sos_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Sos,
                            contentDescription = "Emergency SOS",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                    IconButton(
                        onClick = { viewModel.openModule(TrinetraModule.SETTINGS) },
                        modifier = Modifier.size(48.dp).testTag("top_bar_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Settings and Accessibility"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        },
        bottomBar = {
            GlobalVoiceAssistantDock(
                uiState = uiState,
                voiceState = voiceState,
                partialTranscript = partialTranscript,
                showTextInputBar = showTextInputBar,
                typedCommand = typedCommand,
                onTypedCommandChange = { typedCommand = it },
                onToggleKeyboardBar = { showTextInputBar = !showTextInputBar },
                onSendTypedCommand = {
                    if (typedCommand.isNotBlank()) {
                        val cmd = typedCommand
                        typedCommand = ""
                        viewModel.processUserUtterance(cmd, hasCameraPermission, hasLocationPermission)
                    }
                },
                onVoiceOrbClick = { triggerVoiceListen() },
                onStopClick = { viewModel.stopActiveOperation() },
                onConfirmYes = { viewModel.confirmPendingAction(hasCameraPermission, hasLocationPermission) },
                onConfirmNo = { viewModel.declinePendingAction() }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxSize()
            ) {
                if (uiState.errorBanner != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = uiState.errorBanner!!,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { viewModel.dismissError() },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Dismiss error",
                                    tint = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }

                when (uiState.activeModule) {
                    TrinetraModule.HOME -> HomeDashboardGrid(
                        uiState = uiState,
                        onSelectVision = { mode, module ->
                            viewModel.startVisionMode(mode, module, hasCameraPermission)
                        },
                        onSelectModule = { module ->
                            viewModel.openModule(module)
                        }
                    )

                    TrinetraModule.VISION_OBJECTS,
                    TrinetraModule.VISION_OBSTACLES,
                    TrinetraModule.VISION_SURROUNDINGS,
                    TrinetraModule.VISION_OCR -> VisionCameraStudioScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                        hasCameraPermission = hasCameraPermission
                    )

                    TrinetraModule.HEALTHCARE -> HealthcareScreen(
                        viewModel = viewModel,
                        hasCameraPermission = hasCameraPermission,
                        hasLocationPermission = hasLocationPermission
                    )

                    TrinetraModule.NAVIGATION -> NavigationScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                        hasLocationPermission = hasLocationPermission
                    )

                    TrinetraModule.BUS_BOOKING -> BusBookingScreen(
                        uiState = uiState,
                        viewModel = viewModel
                    )

                    TrinetraModule.EMERGENCY_SOS -> EmergencySosScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                        hasLocationPermission = hasLocationPermission
                    )

                    TrinetraModule.SETTINGS -> SettingsScreen(
                        viewModel = viewModel,
                        onSignOutClick = onSignOutClick
                    )
                }
            }
        }
    }
}

private data class HomeTileItem(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color,
    val testTag: String,
    val onClick: () -> Unit
)

@Composable
private fun HomeDashboardGrid(
    uiState: TrinetraUiState,
    onSelectVision: (VisionScanMode, TrinetraModule) -> Unit,
    onSelectModule: (TrinetraModule) -> Unit
) {
    val tiles = listOf(
        HomeTileItem(
            title = "Object Detection",
            subtitle = "\"What is in front of me?\"",
            icon = Icons.Default.CenterFocusStrong,
            accent = Teal400,
            testTag = "tile_objects",
            onClick = { onSelectVision(VisionScanMode.OBJECTS, TrinetraModule.VISION_OBJECTS) }
        ),
        HomeTileItem(
            title = "Read Text & OCR",
            subtitle = "\"Read this document\"",
            icon = Icons.Default.DocumentScanner,
            accent = SkyBlue400,
            testTag = "tile_ocr",
            onClick = { onSelectVision(VisionScanMode.OCR_DOCUMENT, TrinetraModule.VISION_OCR) }
        ),
        HomeTileItem(
            title = "Surroundings",
            subtitle = "\"Describe my surroundings\"",
            icon = Icons.Default.Explore,
            accent = Teal400,
            testTag = "tile_surroundings",
            onClick = { onSelectVision(VisionScanMode.SURROUNDINGS, TrinetraModule.VISION_SURROUNDINGS) }
        ),
        HomeTileItem(
            title = "Obstacle Guard",
            subtitle = "\"Is anything blocking me?\"",
            icon = Icons.Default.Warning,
            accent = SkyBlue400,
            testTag = "tile_obstacles",
            onClick = { onSelectVision(VisionScanMode.OBSTACLES, TrinetraModule.VISION_OBSTACLES) }
        ),
        HomeTileItem(
            title = "Healthcare",
            subtitle = "Medicines & Reminders",
            icon = Icons.Default.HealthAndSafety,
            accent = Teal400,
            testTag = "tile_healthcare",
            onClick = { onSelectModule(TrinetraModule.HEALTHCARE) }
        ),
        HomeTileItem(
            title = "GPS Navigation",
            subtitle = "\"Where am I? / Hospital\"",
            icon = Icons.Default.Navigation,
            accent = SkyBlue400,
            testTag = "tile_navigation",
            onClick = { onSelectModule(TrinetraModule.NAVIGATION) }
        ),
        HomeTileItem(
            title = "Bus Booking",
            subtitle = "Passenger & Driver Mode",
            icon = Icons.Default.DirectionsBus,
            accent = Teal400,
            testTag = "tile_bus",
            onClick = { onSelectModule(TrinetraModule.BUS_BOOKING) }
        ),
        HomeTileItem(
            title = "Emergency SOS",
            subtitle = "GPS Alert & Dial 112",
            icon = Icons.Default.Sos,
            accent = EmergencyCrimson,
            testTag = "tile_sos",
            onClick = { onSelectModule(TrinetraModule.EMERGENCY_SOS) }
        )
    )

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Active assistant spoken transcript card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "TRINETRA ASSISTANT",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = uiState.assistantMessage,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 156.dp),
            contentPadding = PaddingValues(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(tiles) { tile ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(124.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .border(1.dp, tile.accent.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
                        .clickable(onClick = tile.onClick)
                        .testTag(tile.testTag)
                        .semantics { contentDescription = "${tile.title}. ${tile.subtitle}" },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(14.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Icon(
                            imageVector = tile.icon,
                            contentDescription = null,
                            tint = tile.accent,
                            modifier = Modifier.size(32.dp)
                        )
                        Column {
                            Text(
                                text = tile.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = tile.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GlobalVoiceAssistantDock(
    uiState: TrinetraUiState,
    voiceState: VoiceEngineState,
    partialTranscript: String,
    showTextInputBar: Boolean,
    typedCommand: String,
    onTypedCommandChange: (String) -> Unit,
    onToggleKeyboardBar: () -> Unit,
    onSendTypedCommand: () -> Unit,
    onVoiceOrbClick: () -> Unit,
    onStopClick: () -> Unit,
    onConfirmYes: () -> Unit,
    onConfirmNo: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "voice_pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(650),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 8.dp,
        shadowElevation = 12.dp,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Pending Confirmation Banner (Yes / No)
            AnimatedVisibility(visible = uiState.pendingConfirmation != null) {
                uiState.pendingConfirmation?.let { pending ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = pending.promptText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onConfirmNo,
                                    modifier = Modifier.weight(1f).height(50.dp).testTag("confirm_no_button")
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("No")
                                }
                                Button(
                                    onClick = onConfirmYes,
                                    modifier = Modifier.weight(1f).height(50.dp).testTag("confirm_yes_button")
                                ) {
                                    Icon(Icons.Default.Check, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Yes, Proceed")
                                }
                            }
                        }
                    }
                }
            }

            // Live partial transcript when listening
            if (voiceState == VoiceEngineState.LISTENING && partialTranscript.isNotBlank()) {
                Text(
                    text = "\"$partialTranscript\"",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Optional keyboard command bar (accessible fallback for noisy/quiet environments or emulator)
            AnimatedVisibility(visible = showTextInputBar) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = typedCommand,
                        onValueChange = onTypedCommandChange,
                        placeholder = { Text("Type a voice command (e.g., Find a bus to Mangalore)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { onSendTypedCommand() }),
                        modifier = Modifier.weight(1f).testTag("voice_fallback_text_input")
                    )
                    IconButton(
                        onClick = onSendTypedCommand,
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .testTag("voice_fallback_send_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send command",
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            }

            // Central Voice Assistant Controls Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Keyboard toggle
                IconButton(
                    onClick = onToggleKeyboardBar,
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .testTag("toggle_keyboard_command_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Keyboard,
                        contentDescription = "Toggle text command input",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Giant Pulsing Voice Assistant Orb
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .scale(if (voiceState == VoiceEngineState.LISTENING) pulseScale else 1f)
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                uiState.isAiBusy -> MaterialTheme.colorScheme.secondary
                                voiceState == VoiceEngineState.LISTENING -> EmergencyCrimson
                                else -> MaterialTheme.colorScheme.primary
                            }
                        )
                        .clickable(onClick = onVoiceOrbClick)
                        .testTag("global_voice_orb_button")
                        .semantics {
                            contentDescription = when {
                                uiState.isAiBusy -> "Trinetra is processing your request"
                                voiceState == VoiceEngineState.LISTENING -> "Listening. Tap to stop listening."
                                else -> "Tap to speak to Trinetra voice assistant"
                            }
                        }
                ) {
                    when {
                        uiState.isAiBusy -> CircularProgressIndicator(
                            modifier = Modifier.size(34.dp),
                            color = MaterialTheme.colorScheme.onSecondary,
                            strokeWidth = 3.dp
                        )
                        voiceState == VoiceEngineState.LISTENING -> Icon(
                            imageVector = Icons.Default.GraphicEq,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(38.dp)
                        )
                        else -> Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(38.dp)
                        )
                    }
                }

                // Instant Stop button
                IconButton(
                    onClick = onStopClick,
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.errorContainer)
                        .testTag("global_stop_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Stop,
                        contentDescription = "Stop speaking and release camera",
                        tint = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }
    }
}

private fun moduleTitle(module: TrinetraModule): String = when (module) {
    TrinetraModule.HOME -> "Trinetra"
    TrinetraModule.VISION_OBJECTS -> "Object Detection"
    TrinetraModule.VISION_OBSTACLES -> "Obstacle Awareness"
    TrinetraModule.VISION_SURROUNDINGS -> "Surroundings"
    TrinetraModule.VISION_OCR -> "Text & Prescription OCR"
    TrinetraModule.HEALTHCARE -> "Healthcare"
    TrinetraModule.NAVIGATION -> "GPS Navigation"
    TrinetraModule.BUS_BOOKING -> "Bus Booking"
    TrinetraModule.EMERGENCY_SOS -> "Emergency SOS"
    TrinetraModule.SETTINGS -> "Settings"
}
