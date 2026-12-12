package com.example.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.ai.DocumentAnalysisResult
import com.example.ai.ParsedVoiceIntent
import com.example.ai.TrinetraAiService
import com.example.ai.TrinetraIntentType
import com.example.ai.TrinetraModule
import com.example.auth.hashPasscode
import com.example.data.BusBooking
import com.example.data.BusRoute
import com.example.data.DriverProfile
import com.example.data.EmergencyContact
import com.example.data.HealthcareRecord
import com.example.data.MedicineReminder
import com.example.data.SosEvent
import com.example.data.TrinetraRepository
import com.example.data.UserProfile
import com.example.healthcare.MedicineReminderScheduler
import com.example.navigation.LocationAndPlacesService
import com.example.navigation.LocationSnapshot
import com.example.navigation.NearbyPlace
import com.example.vision.DetectedItem
import com.example.vision.ObstacleAlert
import com.example.vision.TrinetraVisionEngine
import com.example.vision.VisionScanMode
import com.example.voice.VoiceController
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val VM_TAG = "TrinetraViewModel"

sealed interface DataLoadState<out T> {
    data object Loading : DataLoadState<Nothing>
    data class Success<T>(val data: T) : DataLoadState<T>
    data class Error(val message: String) : DataLoadState<Nothing>
}

enum class OnboardingStep {
    STEP_NAME,
    CONFIRM_NAME,
    STEP_PHONE,
    CONFIRM_PHONE,
    STEP_PASSWORD,
    FINAL_CONFIRM,
    SAVING
}

data class OnboardingUiState(
    val step: OnboardingStep = OnboardingStep.STEP_NAME,
    val candidateName: String = "",
    val candidatePhone: String = "",
    val passwordInput: String = "",
    val confirmPasswordInput: String = "",
    val statusMessage: String = "Welcome to Trinetra. Let's create your account. What is your name?",
    val errorMessage: String? = null
)

data class ConversationEntry(
    val isUser: Boolean,
    val text: String,
    val timestampMs: Long = System.currentTimeMillis()
)

sealed interface PendingConfirmation {
    val promptText: String

    data class StartVision(
        val mode: VisionScanMode,
        val targetModule: TrinetraModule,
        override val promptText: String
    ) : PendingConfirmation

    data class ConfirmSos(
        override val promptText: String
    ) : PendingConfirmation

    data class ConfirmBusBooking(
        val route: BusRoute,
        val seatCount: Long,
        override val promptText: String
    ) : PendingConfirmation
}

data class TrinetraUiState(
    val activeModule: TrinetraModule = TrinetraModule.HOME,
    val assistantMessage: String = "Welcome to Trinetra. What would you like to do?",
    val isAiBusy: Boolean = false,
    val errorBanner: String? = null,
    val pendingConfirmation: PendingConfirmation? = null,
    val conversation: List<ConversationEntry> = emptyList(),
    // Vision state
    val cameraActive: Boolean = false,
    val visionMode: VisionScanMode = VisionScanMode.OBJECTS,
    val detectedItems: List<DetectedItem> = emptyList(),
    val obstacleAlert: ObstacleAlert? = null,
    val lastSceneDescription: String = "",
    val liveOcrPreview: String = "",
    val lastDocumentAnalysis: DocumentAnalysisResult? = null,
    val visionStatusText: String = "Camera ready",
    val pendingPermissionRequest: String? = null, // "CAMERA" | "LOCATION" | "RECORD_AUDIO" | "NOTIFICATIONS"
    // Navigation state
    val currentLocation: LocationSnapshot? = null,
    val nearbyPlaces: List<NearbyPlace> = emptyList(),
    val navigationActiveDestination: String? = null,
    val isLocationLoading: Boolean = false,
    // Bus state
    val busSearchQuery: String = "",
    val busDriverPortalSelected: Boolean = false,
    // SOS state
    val sosStatusMessage: String? = null
)

class TrinetraViewModel(
    private val appContext: Context,
    private val currentUserId: String,
    private val repository: TrinetraRepository,
    val voiceController: VoiceController,
    val visionEngine: TrinetraVisionEngine,
    private val aiService: TrinetraAiService,
    val locationService: LocationAndPlacesService
) : ViewModel() {

    private fun <T> Flow<T>.toSafeStateFlow(
        initial: DataLoadState<T> = DataLoadState.Loading
    ): StateFlow<DataLoadState<T>> = this
        .map<T, DataLoadState<T>> { DataLoadState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            emit(DataLoadState.Error(root.message ?: "Unable to sync cloud data."))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), initial)

    val userProfileState: StateFlow<DataLoadState<UserProfile?>> =
        repository.observeUserProfile().toSafeStateFlow()

    val emergencyContactsState: StateFlow<DataLoadState<List<EmergencyContact>>> =
        repository.observeEmergencyContacts().toSafeStateFlow()

    val medicineRemindersState: StateFlow<DataLoadState<List<MedicineReminder>>> =
        repository.observeMedicineReminders().toSafeStateFlow()

    val healthcareRecordsState: StateFlow<DataLoadState<List<HealthcareRecord>>> =
        repository.observeHealthcareRecords().toSafeStateFlow()

    val sosEventsState: StateFlow<DataLoadState<List<SosEvent>>> =
        repository.observeSosEvents().toSafeStateFlow()

    val driverProfileState: StateFlow<DataLoadState<DriverProfile?>> =
        repository.observeMyDriverProfile().toSafeStateFlow()

    val activeBusRoutesState: StateFlow<DataLoadState<List<BusRoute>>> =
        repository.observeActiveBusRoutes().toSafeStateFlow()

    val driverBusRoutesState: StateFlow<DataLoadState<List<BusRoute>>> =
        repository.observeDriverRoutes().toSafeStateFlow()

    val passengerBookingsState: StateFlow<DataLoadState<List<BusBooking>>> =
        repository.observePassengerBookings().toSafeStateFlow()

    val driverBookingsState: StateFlow<DataLoadState<List<BusBooking>>> =
        repository.observeDriverBookings().toSafeStateFlow()

    private val _uiState = MutableStateFlow(TrinetraUiState())
    val uiState: StateFlow<TrinetraUiState> = _uiState.asStateFlow()

    private val _onboardingState = MutableStateFlow(OnboardingUiState())
    val onboardingState: StateFlow<OnboardingUiState> = _onboardingState.asStateFlow()

    private var latestCameraBitmap: Bitmap? = null
    private var activeAiJob: Job? = null
    private var lastAnnouncedObjectKey: String = ""
    private var lastObjectAnnouncementMs: Long = 0L
    private var lastObstacleAnnouncementMs: Long = 0L
    private var hasTriggeredAutoSurroundings: Boolean = false
    private var pendingAfterCameraPermission: (() -> Unit)? = null
    private var pendingAfterLocationPermission: (() -> Unit)? = null

    init {
        viewModelScope.launch {
            userProfileState.collect { state ->
                if (state is DataLoadState.Success && state.data != null) {
                    voiceController.setSpeechRate(state.data.speechRate.toFloat())
                }
            }
        }
    }

    // ==================== VOICE-GUIDED REGISTRATION ====================

    fun speakOnboardingWelcome() {
        val prompt = _onboardingState.value.statusMessage
        voiceController.speak(prompt)
    }

    fun handleOnboardingVoiceInput(spokenText: String) {
        val clean = spokenText.trim()
        if (clean.isEmpty()) return
        val state = _onboardingState.value

        when (state.step) {
            OnboardingStep.STEP_NAME -> {
                val msg = "I heard $clean. Is that correct? Say Yes or No."
                _onboardingState.update {
                    it.copy(
                        step = OnboardingStep.CONFIRM_NAME,
                        candidateName = clean,
                        statusMessage = msg,
                        errorMessage = null
                    )
                }
                voiceController.speak(msg)
            }

            OnboardingStep.CONFIRM_NAME -> {
                when {
                    isAffirmative(clean) -> {
                        val msg = "Thank you, ${state.candidateName}. Please tell me your mobile number."
                        _onboardingState.update {
                            it.copy(
                                step = OnboardingStep.STEP_PHONE,
                                statusMessage = msg,
                                errorMessage = null
                            )
                        }
                        voiceController.speak(msg)
                    }

                    isNegative(clean) -> {
                        val msg = "Okay, let's try again. What is your name?"
                        _onboardingState.update {
                            it.copy(
                                step = OnboardingStep.STEP_NAME,
                                candidateName = "",
                                statusMessage = msg,
                                errorMessage = null
                            )
                        }
                        voiceController.speak(msg)
                    }

                    else -> {
                        val msg = "Please say Yes to confirm ${state.candidateName}, or No to say your name again."
                        _onboardingState.update { it.copy(statusMessage = msg) }
                        voiceController.speak(msg)
                    }
                }
            }

            OnboardingStep.STEP_PHONE -> {
                val digits = extractPhoneDigits(clean)
                if (digits.length < 7 || digits.length > 15) {
                    val msg = "I heard ${digits.ifBlank { "no digits" }}. Please tell me a valid mobile number with 10 digits."
                    _onboardingState.update { it.copy(statusMessage = msg, errorMessage = msg) }
                    voiceController.speak(msg)
                } else {
                    val spelled = spellDigits(digits)
                    val msg = "I heard $spelled. Is this your correct mobile number? Say Yes or No."
                    _onboardingState.update {
                        it.copy(
                            step = OnboardingStep.CONFIRM_PHONE,
                            candidatePhone = digits,
                            statusMessage = msg,
                            errorMessage = null
                        )
                    }
                    voiceController.speak(msg)
                }
            }

            OnboardingStep.CONFIRM_PHONE -> {
                when {
                    isAffirmative(clean) -> {
                        val msg = "Mobile number confirmed. Please create your password using the secure fields below. Your password will never be spoken aloud."
                        _onboardingState.update {
                            it.copy(
                                step = OnboardingStep.STEP_PASSWORD,
                                statusMessage = msg,
                                errorMessage = null
                            )
                        }
                        voiceController.speak(msg)
                    }

                    isNegative(clean) -> {
                        val msg = "Okay. Please tell me your mobile number again."
                        _onboardingState.update {
                            it.copy(
                                step = OnboardingStep.STEP_PHONE,
                                candidatePhone = "",
                                statusMessage = msg,
                                errorMessage = null
                            )
                        }
                        voiceController.speak(msg)
                    }

                    else -> {
                        val msg = "Please say Yes to confirm your mobile number, or No to repeat it."
                        voiceController.speak(msg)
                    }
                }
            }

            OnboardingStep.STEP_PASSWORD -> {
                // Never speak back or log password
                val msg = "For your privacy, please enter and confirm your password in the masked fields on screen."
                voiceController.speak(msg)
            }

            OnboardingStep.FINAL_CONFIRM -> {
                when {
                    isAffirmative(clean) -> completeVoiceRegistration()
                    isNegative(clean) -> {
                        val msg = "Okay. Let's review your name. What is your name?"
                        _onboardingState.update {
                            it.copy(step = OnboardingStep.STEP_NAME, statusMessage = msg)
                        }
                        voiceController.speak(msg)
                    }
                    else -> {
                        voiceController.speak("Please say Yes to create your account, or No to edit your details.")
                    }
                }
            }

            OnboardingStep.SAVING -> Unit
        }
    }

    fun updateOnboardingManualFields(
        name: String? = null,
        phone: String? = null,
        password: String? = null,
        confirmPassword: String? = null
    ) {
        _onboardingState.update { current ->
            current.copy(
                candidateName = name ?: current.candidateName,
                candidatePhone = phone ?: current.candidatePhone,
                passwordInput = password ?: current.passwordInput,
                confirmPasswordInput = confirmPassword ?: current.confirmPasswordInput,
                errorMessage = null
            )
        }
    }

    fun confirmOnboardingNameManually() {
        val name = _onboardingState.value.candidateName.trim()
        if (name.length < 2) {
            val err = "Please enter or speak your name first."
            _onboardingState.update { it.copy(errorMessage = err) }
            voiceController.speak(err)
            return
        }
        val msg = "Thank you, $name. Please tell me your mobile number."
        _onboardingState.update {
            it.copy(step = OnboardingStep.STEP_PHONE, candidateName = name, statusMessage = msg, errorMessage = null)
        }
        voiceController.speak(msg)
    }

    fun confirmOnboardingPhoneManually() {
        val digits = extractPhoneDigits(_onboardingState.value.candidatePhone)
        if (digits.length < 7) {
            val err = "Please enter or speak a valid mobile number."
            _onboardingState.update { it.copy(errorMessage = err) }
            voiceController.speak(err)
            return
        }
        val msg = "Mobile number confirmed. Please create your password. Your password will never be spoken aloud."
        _onboardingState.update {
            it.copy(step = OnboardingStep.STEP_PASSWORD, candidatePhone = digits, statusMessage = msg, errorMessage = null)
        }
        voiceController.speak(msg)
    }

    fun submitOnboardingPasswords() {
        val state = _onboardingState.value
        if (state.passwordInput.length < 4) {
            val err = "Password must be at least 4 characters."
            _onboardingState.update { it.copy(errorMessage = err) }
            voiceController.speak(err)
            return
        }
        if (state.passwordInput != state.confirmPasswordInput) {
            val err = "Passwords do not match. Please enter both passwords again."
            _onboardingState.update { it.copy(errorMessage = err) }
            voiceController.speak(err)
            return
        }
        val msg = "Your name and mobile number have been confirmed. Your password has been entered. Shall I create your account?"
        _onboardingState.update {
            it.copy(step = OnboardingStep.FINAL_CONFIRM, statusMessage = msg, errorMessage = null)
        }
        voiceController.speak(msg)
    }

    fun completeVoiceRegistration() {
        val state = _onboardingState.value
        val name = state.candidateName.trim()
        val phone = extractPhoneDigits(state.candidatePhone)
        val rawPass = state.passwordInput
        if (name.isBlank() || phone.length < 7 || rawPass.length < 4) {
            _onboardingState.update { it.copy(errorMessage = "Please complete name, phone number, and password.") }
            return
        }
        _onboardingState.update { it.copy(step = OnboardingStep.SAVING, errorMessage = null) }
        viewModelScope.launch {
            val hashed = hashPasscode(currentUserId, rawPass)
            val result = repository.saveUserProfile(
                fullName = name,
                phoneNumber = phone,
                passcodeHash = hashed,
                onboardingCompleted = true
            )
            if (result.isSuccess) {
                // Clear plaintext password from memory immediately
                _onboardingState.update { it.copy(passwordInput = "", confirmPasswordInput = "") }
                val welcome = "Account created for $name. Welcome to Trinetra. What would you like to do?"
                announceAssistant(welcome)
            } else {
                val err = result.exceptionOrNull()?.localizedMessage ?: "Could not save your profile."
                _onboardingState.update {
                    it.copy(step = OnboardingStep.FINAL_CONFIRM, errorMessage = err)
                }
                voiceController.speak("Sorry, I could not create your account. $err")
            }
        }
    }

    // ==================== GLOBAL AI VOICE ASSISTANT ====================

    fun announceDashboardWelcome() {
        val msg = "Welcome to Trinetra. What would you like to do?"
        _uiState.update { it.copy(assistantMessage = msg) }
        voiceController.speak(msg)
    }

    fun processUserUtterance(rawText: String, hasCameraPermission: Boolean, hasLocationPermission: Boolean) {
        val utterance = rawText.trim()
        if (utterance.isEmpty()) return

        appendConversation(isUser = true, text = utterance)
        _uiState.update { it.copy(errorBanner = null) }

        // 1. Handle active confirmation gate directly without extra latency
        val pending = _uiState.value.pendingConfirmation
        if (pending != null) {
            if (isAffirmative(utterance)) {
                confirmPendingAction(hasCameraPermission, hasLocationPermission)
                return
            } else if (isNegative(utterance)) {
                declinePendingAction()
                return
            }
        }

        // 2. Immediate stop shortcut for safety and instant camera release
        if (utterance.lowercase() in setOf("stop", "cancel", "stop camera", "close camera", "quiet", "be quiet")) {
            stopActiveOperation()
            return
        }

        // 2b. Fast-path when already in Read Text & OCR with live camera active:
        // read immediately without extra confirmation or router latency.
        val current = _uiState.value
        if (current.activeModule == TrinetraModule.VISION_OCR && current.cameraActive) {
            val lower = utterance.lowercase()
            val isDirectReadCommand = listOf(
                "read", "extract", "scan", "capture", "what does it say", "what is written", "tell me the text"
            ).any { it in lower }
            if (isDirectReadCommand && !lower.startsWith("why") && !lower.startsWith("how")) {
                captureAndReadDocument()
                return
            }
        }

        // 3. Route natural language via Firebase AI Logic Gemini semantic classifier
        activeAiJob?.cancel()
        voiceController.setProcessing()
        _uiState.update { it.copy(isAiBusy = true) }

        activeAiJob = viewModelScope.launch {
            val currentState = _uiState.value
            val contextSummary = buildString {
                if (currentState.cameraActive) append("Camera active in ${currentState.visionMode.name}. ")
                if (currentState.detectedItems.isNotEmpty()) {
                    append("Detected objects: ")
                    append(currentState.detectedItems.take(5).joinToString { "${it.label} (${it.zone.spokenLabel})" })
                    append(". ")
                }
                if (currentState.lastSceneDescription.isNotBlank()) {
                    append("Last scene: ${currentState.lastSceneDescription.take(200)}. ")
                }
                if (currentState.liveOcrPreview.isNotBlank()) {
                    append("Last read text: ${currentState.liveOcrPreview.take(200)}. ")
                }
            }
            val historyPairs = currentState.conversation.takeLast(6).map {
                (if (it.isUser) "User" else "Trinetra") to it.text
            }

            val result = aiService.classifyIntent(
                utterance = utterance,
                activeModule = currentState.activeModule,
                contextSummary = contextSummary,
                recentHistory = historyPairs
            )

            _uiState.update { it.copy(isAiBusy = false) }
            voiceController.setIdle()

            result.onSuccess { parsed ->
                executeParsedIntent(parsed, utterance, hasCameraPermission, hasLocationPermission)
            }.onFailure { err ->
                val fallbackIntent = fallbackClassifyLocally(utterance)
                if (fallbackIntent != null) {
                    executeParsedIntent(fallbackIntent, utterance, hasCameraPermission, hasLocationPermission)
                } else {
                    val msg = err.localizedMessage ?: "I could not process that voice command right now."
                    _uiState.update { it.copy(errorBanner = msg) }
                    announceAssistant(msg)
                }
            }
        }
    }

    private fun fallbackClassifyLocally(utterance: String): ParsedVoiceIntent? {
        val lower = utterance.lowercase()
        val intent = when {
            "extract" in lower || "read text" in lower || "ocr" in lower || "scan text" in lower ->
                TrinetraIntentType.OCR_READ_TEXT
            "medicine" in lower -> TrinetraIntentType.HEALTHCARE_MEDICINE_SCAN
            "prescription" in lower -> TrinetraIntentType.HEALTHCARE_PRESCRIPTION_READ
            "surroundings" in lower || "describe" in lower || "around me" in lower ->
                TrinetraIntentType.SURROUNDINGS_DESCRIPTION
            "obstacle" in lower -> TrinetraIntentType.OBSTACLE_DETECTION
            "object" in lower || "identify" in lower -> TrinetraIntentType.OBJECT_DETECTION
            "hospital" in lower -> TrinetraIntentType.HEALTHCARE_FIND_HOSPITAL
            "where am i" in lower -> TrinetraIntentType.NAVIGATION_WHERE_AM_I
            "sos" in lower || "emergency" in lower -> TrinetraIntentType.EMERGENCY_SOS
            "home" in lower -> TrinetraIntentType.GO_HOME
            else -> return null
        }
        return ParsedVoiceIntent(
            intent = intent,
            targetModule = com.example.ai.IntentSchemaValidator.defaultModuleFor(intent),
            confidence = 0.7,
            requiredPermissions = emptyList(),
            requiresCamera = intent in setOf(
                TrinetraIntentType.OCR_READ_TEXT,
                TrinetraIntentType.HEALTHCARE_MEDICINE_SCAN,
                TrinetraIntentType.HEALTHCARE_PRESCRIPTION_READ,
                TrinetraIntentType.SURROUNDINGS_DESCRIPTION,
                TrinetraIntentType.OBSTACLE_DETECTION,
                TrinetraIntentType.OBJECT_DETECTION
            ),
            requiresConfirmation = false,
            spokenPrompt = ""
        )
    }

    private fun executeParsedIntent(
        parsed: ParsedVoiceIntent,
        originalUtterance: String,
        hasCameraPermission: Boolean,
        hasLocationPermission: Boolean
    ) {
        when (parsed.intent) {
            TrinetraIntentType.OBJECT_DETECTION -> {
                val prompt = parsed.spokenPrompt.ifBlank {
                    "You want me to identify objects around you. Shall I start the live camera scan?"
                }
                if (parsed.requiresConfirmation) {
                    requestConfirmation(
                        PendingConfirmation.StartVision(
                            mode = VisionScanMode.OBJECTS,
                            targetModule = TrinetraModule.VISION_OBJECTS,
                            promptText = prompt
                        )
                    )
                } else {
                    startVisionMode(VisionScanMode.OBJECTS, TrinetraModule.VISION_OBJECTS, hasCameraPermission)
                }
            }

            TrinetraIntentType.OBSTACLE_DETECTION -> {
                startVisionMode(VisionScanMode.OBSTACLES, TrinetraModule.VISION_OBSTACLES, hasCameraPermission)
            }

            TrinetraIntentType.SURROUNDINGS_DESCRIPTION -> {
                hasTriggeredAutoSurroundings = false
                startVisionMode(VisionScanMode.SURROUNDINGS, TrinetraModule.VISION_SURROUNDINGS, hasCameraPermission)
            }

            TrinetraIntentType.OCR_READ_TEXT -> {
                val stateNow = _uiState.value
                if (stateNow.cameraActive && stateNow.activeModule == TrinetraModule.VISION_OCR) {
                    captureAndReadDocument()
                } else {
                    val prompt = parsed.spokenPrompt.ifBlank {
                        "You want me to read text in front of you. Shall I start the live camera scan?"
                    }
                    if (parsed.requiresConfirmation && !stateNow.cameraActive) {
                        requestConfirmation(
                            PendingConfirmation.StartVision(
                                mode = VisionScanMode.OCR_DOCUMENT,
                                targetModule = TrinetraModule.VISION_OCR,
                                promptText = prompt
                            )
                        )
                    } else {
                        startVisionMode(VisionScanMode.OCR_DOCUMENT, TrinetraModule.VISION_OCR, hasCameraPermission)
                    }
                }
            }

            TrinetraIntentType.HEALTHCARE_MEDICINE_SCAN -> {
                val stateNow = _uiState.value
                if (stateNow.cameraActive && stateNow.activeModule == TrinetraModule.VISION_OCR) {
                    _uiState.update { it.copy(visionMode = VisionScanMode.OCR_MEDICINE) }
                    captureAndReadDocument()
                } else {
                    requestConfirmation(
                        PendingConfirmation.StartVision(
                            mode = VisionScanMode.OCR_MEDICINE,
                            targetModule = TrinetraModule.VISION_OCR,
                            promptText = "You want me to scan a medicine label. Shall I open the camera?"
                        )
                    )
                }
            }

            TrinetraIntentType.HEALTHCARE_PRESCRIPTION_READ -> {
                val stateNow = _uiState.value
                if (stateNow.cameraActive && stateNow.activeModule == TrinetraModule.VISION_OCR) {
                    _uiState.update { it.copy(visionMode = VisionScanMode.OCR_PRESCRIPTION) }
                    captureAndReadDocument()
                } else {
                    requestConfirmation(
                        PendingConfirmation.StartVision(
                            mode = VisionScanMode.OCR_PRESCRIPTION,
                            targetModule = TrinetraModule.VISION_OCR,
                            promptText = "You want me to read your prescription. Shall I open the camera?"
                        )
                    )
                }
            }

            TrinetraIntentType.HEALTHCARE_ADD_REMINDER -> {
                openModule(TrinetraModule.HEALTHCARE)
                val med = parsed.medicineName?.takeIf { it.isNotBlank() }
                val time = parsed.reminderTime?.takeIf { it.isNotBlank() } ?: "08:00"
                if (med != null) {
                    addMedicineReminder(med, "Voice reminder", time, "DAILY")
                } else {
                    announceAssistant("Opening medicine reminders. Tell me the medicine name and time, or add it on screen.")
                }
            }

            TrinetraIntentType.HEALTHCARE_LIST_REMINDERS -> {
                openModule(TrinetraModule.HEALTHCARE)
                val list = (medicineRemindersState.value as? DataLoadState.Success)?.data.orEmpty()
                if (list.isEmpty()) {
                    announceAssistant("You have no medicine reminders saved yet. Say, remind me to take Vitamin D at 8 AM.")
                } else {
                    val summary = list.joinToString(". ") {
                        "${it.medicineName} at ${it.scheduleTime}, ${if (it.active) "active" else "paused"}"
                    }
                    announceAssistant("Your medicine reminders are: $summary.")
                }
            }

            TrinetraIntentType.HEALTHCARE_FIND_HOSPITAL -> {
                openModule(TrinetraModule.NAVIGATION)
                val category = if (originalUtterance.lowercase().contains("pharmacy") ||
                    originalUtterance.lowercase().contains("chemist")
                ) "pharmacy" else "hospital"
                findNearbyPlaces(category, hasLocationPermission)
            }

            TrinetraIntentType.NAVIGATION_WHERE_AM_I -> {
                openModule(TrinetraModule.NAVIGATION)
                fetchCurrentLocation(hasLocationPermission, speakResult = true)
            }

            TrinetraIntentType.NAVIGATION_ROUTE -> {
                openModule(TrinetraModule.NAVIGATION)
                val dest = parsed.destination ?: parsed.query
                if (!dest.isNullOrBlank()) {
                    startNavigationToDestination(dest)
                } else {
                    announceAssistant("Where would you like to navigate? You can say take me to the nearest hospital or bus stand.")
                }
            }

            TrinetraIntentType.NAVIGATION_STOP -> {
                _uiState.update { it.copy(navigationActiveDestination = null) }
                announceAssistant("Navigation stopped.")
            }

            TrinetraIntentType.BUS_SEARCH -> {
                openModule(TrinetraModule.BUS_BOOKING)
                val dest = parsed.destination.orEmpty()
                searchBuses(dest)
            }

            TrinetraIntentType.BUS_BOOK -> {
                openModule(TrinetraModule.BUS_BOOKING)
                val routes = filteredBusRoutes(_uiState.value.busSearchQuery.ifBlank { parsed.destination.orEmpty() })
                val first = routes.firstOrNull()
                if (first != null) {
                    val demoTag = if (first.demoRoute) "This is a demo route. " else ""
                    requestConfirmation(
                        PendingConfirmation.ConfirmBusBooking(
                            route = first,
                            seatCount = 1L,
                            promptText = "${demoTag}Shall I confirm booking 1 seat on ${first.operatorName} bus ${first.busNumber} from ${first.origin} to ${first.destination} departing at ${first.departureTime} for ${first.fareInr} rupees?"
                        )
                    )
                } else {
                    announceAssistant("No matching bus route is selected yet. Search for a destination such as Mangalore first.")
                }
            }

            TrinetraIntentType.BUS_MY_BOOKINGS -> {
                openModule(TrinetraModule.BUS_BOOKING)
                _uiState.update { it.copy(busDriverPortalSelected = false) }
                val bookings = (passengerBookingsState.value as? DataLoadState.Success)?.data.orEmpty()
                if (bookings.isEmpty()) {
                    announceAssistant("You do not have any bus bookings yet.")
                } else {
                    val summary = bookings.take(4).joinToString(". ") {
                        "Bus ${it.busNumber} from ${it.origin} to ${it.destination} at ${it.departureTime}, status ${it.status}"
                    }
                    announceAssistant("Your bookings: $summary.")
                }
            }

            TrinetraIntentType.BUS_DRIVER_MODE -> {
                openModule(TrinetraModule.BUS_BOOKING)
                _uiState.update { it.copy(busDriverPortalSelected = true) }
                announceAssistant("Opened the Driver Portal. You can register your bus profile, publish routes, and view passenger bookings.")
            }

            TrinetraIntentType.EMERGENCY_SOS -> {
                openModule(TrinetraModule.EMERGENCY_SOS)
                val autoConfirm = (userProfileState.value as? DataLoadState.Success)?.data?.autoConfirmSos == true
                if (autoConfirm) {
                    dispatchEmergencySos(hasLocationPermission)
                } else {
                    requestConfirmation(
                        PendingConfirmation.ConfirmSos(
                            promptText = "Emergency SOS requested. Shall I retrieve your GPS coordinates, log an emergency dispatch, and prepare to dial 112?"
                        )
                    )
                }
            }

            TrinetraIntentType.FOLLOW_UP_QUESTION -> {
                handleFollowUpQuestion(parsed.query ?: originalUtterance)
            }

            TrinetraIntentType.REPEAT_LAST -> {
                val last = voiceController.lastSpokenText.value.ifBlank { _uiState.value.assistantMessage }
                voiceController.speak(last)
            }

            TrinetraIntentType.STOP_OPERATION -> stopActiveOperation()

            TrinetraIntentType.GO_HOME -> {
                stopCameraOnly()
                _uiState.update { it.copy(activeModule = TrinetraModule.HOME, pendingConfirmation = null) }
                announceAssistant("Returned to home dashboard. What would you like to do?")
            }

            TrinetraIntentType.CLARIFY -> {
                announceAssistant(parsed.spokenPrompt)
            }
        }
    }

    private fun requestConfirmation(confirmation: PendingConfirmation) {
        _uiState.update { it.copy(pendingConfirmation = confirmation) }
        announceAssistant(confirmation.promptText)
    }

    fun confirmPendingAction(hasCameraPermission: Boolean, hasLocationPermission: Boolean) {
        val pending = _uiState.value.pendingConfirmation ?: return
        _uiState.update { it.copy(pendingConfirmation = null) }
        when (pending) {
            is PendingConfirmation.StartVision -> {
                val stateNow = _uiState.value
                if (stateNow.cameraActive && stateNow.activeModule == pending.targetModule &&
                    pending.targetModule == TrinetraModule.VISION_OCR
                ) {
                    _uiState.update { it.copy(visionMode = pending.mode) }
                    captureAndReadDocument()
                } else {
                    startVisionMode(pending.mode, pending.targetModule, hasCameraPermission)
                }
            }
            is PendingConfirmation.ConfirmSos -> {
                dispatchEmergencySos(hasLocationPermission)
            }
            is PendingConfirmation.ConfirmBusBooking -> {
                confirmBusBookingWrite(pending.route, pending.seatCount)
            }
        }
    }

    fun declinePendingAction() {
        _uiState.update { it.copy(pendingConfirmation = null) }
        announceAssistant("Cancelled. What else would you like to do?")
    }

    fun stopActiveOperation() {
        activeAiJob?.cancel()
        voiceController.stopAll()
        stopCameraOnly()
        _uiState.update {
            it.copy(
                isAiBusy = false,
                pendingConfirmation = null,
                navigationActiveDestination = null,
                visionStatusText = "Stopped"
            )
        }
        announceAssistant("Stopped. Camera and active tasks released.")
    }

    fun openModule(module: TrinetraModule) {
        if (module !in setOf(
                TrinetraModule.VISION_OBJECTS,
                TrinetraModule.VISION_OBSTACLES,
                TrinetraModule.VISION_SURROUNDINGS,
                TrinetraModule.VISION_OCR
            )
        ) {
            stopCameraOnly()
        }
        _uiState.update { it.copy(activeModule = module, errorBanner = null) }
    }

    private fun stopCameraOnly() {
        _uiState.update {
            it.copy(
                cameraActive = false,
                detectedItems = emptyList(),
                obstacleAlert = null
            )
        }
        lastAnnouncedObjectKey = ""
        hasTriggeredAutoSurroundings = false
    }

    // ==================== VISION, OBJECTS, OBSTACLES, SURROUNDINGS, OCR ====================

    fun startVisionMode(
        mode: VisionScanMode,
        targetModule: TrinetraModule,
        hasCameraPermission: Boolean
    ) {
        if (!hasCameraPermission) {
            pendingAfterCameraPermission = {
                startVisionMode(mode, targetModule, hasCameraPermission = true)
            }
            _uiState.update {
                it.copy(
                    activeModule = targetModule,
                    visionMode = mode,
                    pendingPermissionRequest = "CAMERA"
                )
            }
            announceAssistant("I need camera permission to start live scanning.")
            return
        }

        lastAnnouncedObjectKey = ""
        lastObjectAnnouncementMs = 0L
        lastObstacleAnnouncementMs = 0L
        hasTriggeredAutoSurroundings = false

        val startSpeech = when (mode) {
            VisionScanMode.OBJECTS -> "Starting object detection."
            VisionScanMode.OBSTACLES -> "Starting obstacle awareness. Move slowly and point the camera ahead."
            VisionScanMode.SURROUNDINGS -> "Opening camera to describe your surroundings."
            VisionScanMode.OCR_DOCUMENT -> "Starting text scanner. Hold the document steady in front of the camera."
            VisionScanMode.OCR_MEDICINE -> "Starting medicine label scanner. Hold the packaging steady."
            VisionScanMode.OCR_PRESCRIPTION -> "Starting prescription reader. Hold the prescription page clearly in view."
        }

        _uiState.update {
            it.copy(
                activeModule = targetModule,
                visionMode = mode,
                cameraActive = true,
                detectedItems = emptyList(),
                obstacleAlert = null,
                visionStatusText = "Live camera active — ${mode.name.replace('_', ' ')}",
                errorBanner = null
            )
        }
        announceAssistant(startSpeech)
    }

    fun onPermissionResult(permissionType: String, granted: Boolean) {
        _uiState.update { it.copy(pendingPermissionRequest = null) }
        if (permissionType == "CAMERA") {
            val action = pendingAfterCameraPermission
            pendingAfterCameraPermission = null
            if (granted) {
                action?.invoke()
            } else {
                announceAssistant("Camera permission was denied. You can still upload a photo from your gallery or enable camera access in Android settings.")
            }
        } else if (permissionType == "LOCATION") {
            val action = pendingAfterLocationPermission
            pendingAfterLocationPermission = null
            if (granted) {
                action?.invoke()
            } else {
                announceAssistant("Location permission was denied. GPS features require location access.")
            }
        }
    }

    fun onCameraFrameBitmap(bitmap: Bitmap) {
        latestCameraBitmap = bitmap
        val state = _uiState.value
        if (state.cameraActive &&
            state.visionMode == VisionScanMode.SURROUNDINGS &&
            !hasTriggeredAutoSurroundings &&
            !state.isAiBusy
        ) {
            hasTriggeredAutoSurroundings = true
            analyzeCurrentSurroundings()
        }
    }

    fun onLiveObjectsDetected(items: List<DetectedItem>, obstacle: ObstacleAlert?) {
        val state = _uiState.value
        if (!state.cameraActive) return

        _uiState.update {
            it.copy(
                detectedItems = items,
                obstacleAlert = obstacle
            )
        }

        val now = System.currentTimeMillis()
        if (state.visionMode == VisionScanMode.OBSTACLES) {
            if (obstacle != null && now - lastObstacleAnnouncementMs > 4500L) {
                lastObstacleAnnouncementMs = now
                announceAssistant(obstacle.message)
            }
        } else if (state.visionMode == VisionScanMode.OBJECTS && items.isNotEmpty()) {
            val distinctLabels = items.map { it.label }.distinct().take(4)
            val signature = distinctLabels.joinToString("|")
            if (signature != lastAnnouncedObjectKey && now - lastObjectAnnouncementMs > 4500L) {
                lastAnnouncedObjectKey = signature
                lastObjectAnnouncementMs = now
                val spoken = if (distinctLabels.size == 1) {
                    val first = items.first()
                    "I can see a ${first.label} ${first.zone.spokenLabel}."
                } else {
                    "I can see ${distinctLabels.joinToString(", ")}."
                }
                announceAssistant(spoken)
            }
        }
    }

    fun onLiveOcrTextDetected(text: String) {
        if (!_uiState.value.cameraActive) return
        _uiState.update { it.copy(liveOcrPreview = text) }
    }

    fun analyzeCurrentSurroundings() {
        val bitmap = latestCameraBitmap
        if (bitmap == null) {
            announceAssistant("Waiting for camera frame. Please hold the phone steady and try again.")
            return
        }
        activeAiJob?.cancel()
        voiceController.setProcessing()
        _uiState.update { it.copy(isAiBusy = true, visionStatusText = "Analyzing scene with Gemini…") }

        activeAiJob = viewModelScope.launch {
            val result = aiService.describeSurroundings(bitmap)
            _uiState.update { it.copy(isAiBusy = false) }
            voiceController.setIdle()

            result.onSuccess { description ->
                _uiState.update {
                    it.copy(
                        lastSceneDescription = description,
                        visionStatusText = "Scene described"
                    )
                }
                announceAssistant(description)
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Failed to describe surroundings."
                _uiState.update { it.copy(errorBanner = msg, visionStatusText = "Analysis failed") }
                announceAssistant(msg)
            }
        }
    }

    fun captureAndReadDocument(saveToHealthcareIfMedical: Boolean = true) {
        val bitmap = latestCameraBitmap
        val liveText = _uiState.value.liveOcrPreview
        if (bitmap == null && liveText.isBlank()) {
            announceAssistant("No image or text is visible yet. Hold the document steady in front of the camera or pick an image from gallery.")
            return
        }
        runDocumentOcrPipeline(bitmap, liveText, _uiState.value.visionMode, saveToHealthcareIfMedical)
    }

    fun processGalleryImageForVision(uri: Uri) {
        val bmp = visionEngine.loadBitmapFromUri(appContext, uri)
        if (bmp == null) {
            announceAssistant("Could not load that image. Please choose another photo.")
            return
        }
        latestCameraBitmap = bmp
        val mode = _uiState.value.visionMode
        if (mode == VisionScanMode.SURROUNDINGS || mode == VisionScanMode.OBJECTS) {
            analyzeCurrentSurroundings()
        } else {
            activeAiJob?.cancel()
            activeAiJob = viewModelScope.launch {
                _uiState.update { it.copy(isAiBusy = true, visionStatusText = "Running on-device ML Kit OCR…") }
                val ocrText = visionEngine.recognizeTextFromBitmap(bmp).getOrDefault("")
                _uiState.update { it.copy(liveOcrPreview = ocrText) }
                runDocumentOcrPipeline(bmp, ocrText, mode, saveToHealthcareIfMedical = true)
            }
        }
    }

    private fun runDocumentOcrPipeline(
        bitmap: Bitmap?,
        initialOcrText: String,
        mode: VisionScanMode,
        saveToHealthcareIfMedical: Boolean
    ) {
        activeAiJob?.cancel()
        voiceController.setProcessing()
        _uiState.update { it.copy(isAiBusy = true, visionStatusText = "Reading text with ML Kit & Gemini…") }

        val docModeTag = when (mode) {
            VisionScanMode.OCR_MEDICINE -> "MEDICINE_LABEL"
            VisionScanMode.OCR_PRESCRIPTION -> "PRESCRIPTION"
            else -> "DOCUMENT"
        }

        activeAiJob = viewModelScope.launch {
            val mlKitText = if (initialOcrText.isBlank() && bitmap != null) {
                visionEngine.recognizeTextFromBitmap(bitmap).getOrDefault("")
            } else initialOcrText

            val result = aiService.analyzeDocumentOrPrescription(bitmap, mlKitText, docModeTag)
            _uiState.update { it.copy(isAiBusy = false) }
            voiceController.setIdle()

            result.onSuccess { analysis ->
                _uiState.update {
                    it.copy(
                        liveOcrPreview = analysis.spokenReading.ifBlank { mlKitText },
                        lastDocumentAnalysis = analysis,
                        visionStatusText = "Read: ${analysis.title}"
                    )
                }
                val uncertaintyWarning = if (analysis.uncertainTerms.isNotEmpty()) {
                    " Note: some words were unclear and should be verified: ${analysis.uncertainTerms.joinToString(", ")}."
                } else ""
                announceAssistant("${analysis.spokenReading}$uncertaintyWarning")

                if (saveToHealthcareIfMedical && (docModeTag == "PRESCRIPTION" || docModeTag == "MEDICINE_LABEL")) {
                    repository.saveHealthcareRecord(
                        recordType = docModeTag,
                        title = analysis.title,
                        extractedText = analysis.spokenReading.ifBlank { mlKitText },
                        summary = analysis.summary,
                        uncertainTerms = analysis.uncertainTerms
                    )
                }
            }.onFailure { err ->
                // Transparent fallback to verified on-device ML Kit OCR text if cloud Gemini fails
                if (mlKitText.isNotBlank()) {
                    _uiState.update { it.copy(liveOcrPreview = mlKitText, visionStatusText = "On-device ML Kit OCR") }
                    announceAssistant("On-device text recognition read: $mlKitText")
                } else {
                    val msg = err.localizedMessage ?: "Text reading failed."
                    _uiState.update { it.copy(errorBanner = msg, visionStatusText = "OCR failed") }
                    announceAssistant(msg)
                }
            }
        }
    }

    private fun handleFollowUpQuestion(question: String) {
        val state = _uiState.value
        val lower = question.lowercase()

        // Fast spatial answer if asking "where is the <detected object>?"
        val matchedObject = state.detectedItems.firstOrNull { item ->
            lower.contains(item.label.lowercase())
        }
        if (matchedObject != null && (lower.contains("where") || lower.contains("side") || lower.contains("position"))) {
            announceAssistant("The ${matchedObject.label} appears ${matchedObject.zone.spokenLabel}.")
            return
        }

        activeAiJob?.cancel()
        voiceController.setProcessing()
        _uiState.update { it.copy(isAiBusy = true) }

        activeAiJob = viewModelScope.launch {
            val result = if (state.liveOcrPreview.isNotBlank() &&
                (state.activeModule == TrinetraModule.VISION_OCR ||
                    lower.contains("paragraph") ||
                    lower.contains("text") ||
                    lower.contains("document") ||
                    lower.contains("prescription") ||
                    lower.contains("medicine") ||
                    lower.contains("summarize"))
            ) {
                aiService.answerTextFollowUp(state.liveOcrPreview, question)
            } else {
                val objSummary = state.detectedItems.joinToString("; ") {
                    "${it.label} (${it.zone.spokenLabel})"
                }
                aiService.answerVisualFollowUp(
                    bitmap = latestCameraBitmap,
                    lastSceneSummary = state.lastSceneDescription,
                    detectedObjectsSummary = objSummary,
                    question = question
                )
            }
            _uiState.update { it.copy(isAiBusy = false) }
            voiceController.setIdle()

            result.onSuccess { answer ->
                announceAssistant(answer)
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "I could not answer that follow-up right now."
                _uiState.update { it.copy(errorBanner = msg) }
                announceAssistant(msg)
            }
        }
    }

    // ==================== HEALTHCARE REMINDERS ====================

    fun addMedicineReminder(
        medicineName: String,
        dosageNote: String,
        scheduleTime: String,
        frequency: String = "DAILY"
    ) {
        viewModelScope.launch {
            val res = repository.addMedicineReminder(medicineName, dosageNote, scheduleTime, frequency)
            res.onSuccess { reminderId ->
                MedicineReminderScheduler.scheduleReminder(
                    context = appContext,
                    reminderId = reminderId,
                    medicineName = medicineName,
                    dosageNote = dosageNote,
                    scheduleTime = scheduleTime
                )
                announceAssistant("Medicine reminder saved for $medicineName at $scheduleTime.")
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Could not save reminder."
                _uiState.update { it.copy(errorBanner = msg) }
                announceAssistant(msg)
            }
        }
    }

    fun toggleMedicineReminder(reminder: MedicineReminder) {
        viewModelScope.launch {
            val nextActive = !reminder.active
            val res = repository.toggleMedicineReminder(reminder.id, nextActive)
            res.onSuccess {
                if (nextActive) {
                    MedicineReminderScheduler.scheduleReminder(
                        appContext, reminder.id, reminder.medicineName, reminder.dosageNote, reminder.scheduleTime
                    )
                    announceAssistant("${reminder.medicineName} reminder enabled for ${reminder.scheduleTime}.")
                } else {
                    MedicineReminderScheduler.cancelReminder(appContext, reminder.id)
                    announceAssistant("${reminder.medicineName} reminder paused.")
                }
            }.onFailure { err ->
                _uiState.update { it.copy(errorBanner = err.localizedMessage ?: "Update failed.") }
            }
        }
    }

    fun deleteMedicineReminder(reminder: MedicineReminder) {
        viewModelScope.launch {
            val res = repository.deleteMedicineReminder(reminder.id)
            res.onSuccess {
                MedicineReminderScheduler.cancelReminder(appContext, reminder.id)
                announceAssistant("Deleted reminder for ${reminder.medicineName}.")
            }.onFailure { err ->
                _uiState.update { it.copy(errorBanner = err.localizedMessage ?: "Delete failed.") }
            }
        }
    }

    // ==================== GPS NAVIGATION & NEARBY PLACES ====================

    fun fetchCurrentLocation(hasLocationPermission: Boolean, speakResult: Boolean = true) {
        if (!hasLocationPermission) {
            pendingAfterLocationPermission = { fetchCurrentLocation(true, speakResult) }
            _uiState.update { it.copy(pendingPermissionRequest = "LOCATION") }
            announceAssistant("Location permission is needed to find where you are.")
            return
        }
        _uiState.update { it.copy(isLocationLoading = true, errorBanner = null) }
        viewModelScope.launch {
            val res = locationService.getCurrentLocation()
            _uiState.update { it.copy(isLocationLoading = false) }
            res.onSuccess { snap ->
                _uiState.update { it.copy(currentLocation = snap) }
                if (speakResult) {
                    announceAssistant("You are currently near ${snap.addressText}.")
                }
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Could not retrieve GPS location."
                _uiState.update { it.copy(errorBanner = msg) }
                if (speakResult) announceAssistant(msg)
            }
        }
    }

    fun findNearbyPlaces(category: String, hasLocationPermission: Boolean) {
        if (!hasLocationPermission) {
            pendingAfterLocationPermission = { findNearbyPlaces(category, true) }
            _uiState.update { it.copy(pendingPermissionRequest = "LOCATION") }
            announceAssistant("Location permission is needed to search for nearby places.")
            return
        }
        _uiState.update { it.copy(isLocationLoading = true, errorBanner = null) }
        viewModelScope.launch {
            val locRes = locationService.getCurrentLocation()
            val loc = locRes.getOrElse { err ->
                _uiState.update { it.copy(isLocationLoading = false, errorBanner = err.localizedMessage) }
                announceAssistant(err.localizedMessage ?: "Unable to read GPS location.")
                return@launch
            }
            _uiState.update { it.copy(currentLocation = loc) }

            val placesRes = locationService.searchNearbyPlaces(loc.latitude, loc.longitude, category)
            _uiState.update { it.copy(isLocationLoading = false) }
            placesRes.onSuccess { places ->
                _uiState.update { it.copy(nearbyPlaces = places) }
                if (places.isEmpty()) {
                    announceAssistant("No nearby ${category.replace('_', ' ')} found within 5 kilometers on OpenStreetMap. You can still launch direct map search.")
                } else {
                    val top = places.take(3).joinToString(". ") {
                        "${it.name}, about ${LocationAndPlacesService.formatDistance(it.distanceMeters)} away"
                    }
                    announceAssistant("Nearby ${category.replace('_', ' ')} locations: $top. Tap Navigate or say navigate to the place name. Please note that route safety for pedestrians is not guaranteed.")
                }
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Could not fetch nearby places."
                _uiState.update { it.copy(errorBanner = msg) }
                announceAssistant(msg)
            }
        }
    }

    fun startNavigationToDestination(destination: String) {
        _uiState.update { it.copy(navigationActiveDestination = destination) }
        val launched = locationService.launchTurnByTurnNavigation(appContext, destination)
        if (launched) {
            announceAssistant("Opening turn-by-turn navigation to $destination. Please remain cautious, as automated routes cannot guarantee obstacle-free pedestrian paths.")
        } else {
            announceAssistant("No compatible maps application was found on this device to navigate to $destination.")
        }
    }

    fun startNavigationToPlace(place: NearbyPlace) {
        _uiState.update { it.copy(navigationActiveDestination = place.name) }
        val launched = locationService.launchNavigationToCoords(appContext, place.latitude, place.longitude, place.name)
        if (launched) {
            announceAssistant("Launching navigation to ${place.name}. Please stay alert to nearby surroundings.")
        } else {
            announceAssistant("Could not launch maps for ${place.name}.")
        }
    }

    // ==================== EMERGENCY SOS ====================

    fun addEmergencyContact(name: String, phone: String, relationship: String) {
        viewModelScope.launch {
            val res = repository.addEmergencyContact(name, phone, relationship)
            res.onSuccess {
                announceAssistant("Added $name to your emergency contacts.")
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Could not add contact."
                _uiState.update { it.copy(errorBanner = msg) }
                announceAssistant(msg)
            }
        }
    }

    fun deleteEmergencyContact(contact: EmergencyContact) {
        viewModelScope.launch {
            repository.deleteEmergencyContact(contact.id)
                .onSuccess { announceAssistant("Removed ${contact.name} from emergency contacts.") }
                .onFailure { err -> _uiState.update { it.copy(errorBanner = err.localizedMessage) } }
        }
    }

    fun requestEmergencySosConfirmation() {
        requestConfirmation(
            PendingConfirmation.ConfirmSos(
                promptText = "Emergency SOS requested. Shall I record your GPS coordinates to cloud dispatch and prepare emergency contacts and 112?"
            )
        )
    }

    fun dispatchEmergencySos(hasLocationPermission: Boolean) {
        if (!hasLocationPermission) {
            pendingAfterLocationPermission = { dispatchEmergencySos(true) }
            _uiState.update { it.copy(pendingPermissionRequest = "LOCATION") }
            announceAssistant("Location permission is needed to attach your GPS coordinates. You can also tap Dial 112 immediately.")
            return
        }
        viewModelScope.launch {
            val loc = locationService.getCurrentLocation().getOrNull()
            val lat = loc?.latitude ?: 0.0
            val lon = loc?.longitude ?: 0.0
            val addr = loc?.addressText ?: "GPS unavailable at dispatch time"
            val contacts = (emergencyContactsState.value as? DataLoadState.Success)?.data.orEmpty()

            val res = repository.logSosEvent(
                latitude = lat,
                longitude = lon,
                addressSummary = addr,
                status = "DISPATCHED",
                contactsNotifiedCount = contacts.size.toLong(),
                notes = "Logged by Trinetra Emergency SOS. Manual SMS/112 dialer ready."
            )
            res.onSuccess { eventId ->
                val statusMsg = "Emergency SOS logged to backend (ID ${eventId.take(6)}). Location: $addr. Tap Dial 112 to call emergency services, or tap Send SMS Alert to message your ${contacts.size} emergency contacts."
                _uiState.update { it.copy(sosStatusMessage = statusMsg, currentLocation = loc) }
                announceAssistant(statusMsg)
            }.onFailure { err ->
                val msg = "Backend SOS log failed: ${err.localizedMessage}. Please tap Dial 112 directly."
                _uiState.update { it.copy(sosStatusMessage = msg, errorBanner = msg) }
                announceAssistant(msg)
            }
        }
    }

    fun dialEmergency112() {
        val opened = locationService.openEmergencyDialer112(appContext)
        if (opened) {
            announceAssistant("Opening phone dialer for 112 emergency services.")
        } else {
            announceAssistant("Could not open the phone dialer on this device.")
        }
    }

    fun launchSosSmsComposer() {
        val contacts = (emergencyContactsState.value as? DataLoadState.Success)?.data.orEmpty()
        if (contacts.isEmpty()) {
            announceAssistant("Please add at least one emergency contact first.")
            return
        }
        val loc = _uiState.value.currentLocation
        val locationText = if (loc != null) {
            "${loc.addressText} (https://maps.google.com/?q=${loc.latitude},${loc.longitude})"
        } else "Location unavailable"
        val userName = (userProfileState.value as? DataLoadState.Success)?.data?.fullName.orEmpty().ifBlank { "A Trinetra user" }
        val message = "EMERGENCY SOS from $userName via Trinetra. Need urgent assistance. Current location: $locationText"
        val opened = locationService.openSmsComposerForSos(appContext, contacts.map { it.phone }, message)
        if (opened) {
            announceAssistant("SMS composer opened with your GPS location for ${contacts.size} emergency contacts. Tap Send to deliver.")
        } else {
            announceAssistant("No SMS app available to send messages on this device.")
        }
    }

    // ==================== BUS BOOKING (PASSENGER & DRIVER) ====================

    fun setBusDriverPortal(driverMode: Boolean) {
        _uiState.update { it.copy(busDriverPortalSelected = driverMode) }
    }

    fun updateBusSearchQuery(query: String) {
        _uiState.update { it.copy(busSearchQuery = query) }
    }

    fun filteredBusRoutes(query: String): List<BusRoute> {
        val all = (activeBusRoutesState.value as? DataLoadState.Success)?.data.orEmpty()
        val q = query.trim().lowercase()
        if (q.isBlank()) return all
        return all.filter {
            it.destination.lowercase().contains(q) ||
                it.origin.lowercase().contains(q) ||
                it.operatorName.lowercase().contains(q) ||
                it.busNumber.lowercase().contains(q)
        }
    }

    fun searchBuses(destination: String) {
        _uiState.update { it.copy(busSearchQuery = destination, busDriverPortalSelected = false) }
        val matches = filteredBusRoutes(destination)
        if (matches.isEmpty()) {
            val hint = if (destination.isBlank()) {
                "No buses are published yet. Drivers can publish routes in Driver Mode, or you can load clearly marked demo routes."
            } else {
                "No buses to $destination found right now. You can load clearly marked demo routes or publish one in Driver Mode."
            }
            announceAssistant(hint)
        } else {
            val summary = matches.take(3).joinToString(". ") {
                val demoLabel = if (it.demoRoute) "Demo route: " else ""
                "${demoLabel}${it.operatorName} ${it.busNumber} from ${it.origin} to ${it.destination} at ${it.departureTime}, fare ${it.fareInr} rupees"
            }
            announceAssistant("Found ${matches.size} buses. $summary. Say book this bus to reserve a seat.")
        }
    }

    fun requestBusBookingConfirmation(route: BusRoute, seatCount: Long = 1L) {
        val demoNote = if (route.demoRoute) "Note: this is clearly marked demo route data. " else ""
        requestConfirmation(
            PendingConfirmation.ConfirmBusBooking(
                route = route,
                seatCount = seatCount,
                promptText = "${demoNote}Shall I confirm $seatCount seat on ${route.operatorName} bus ${route.busNumber} to ${route.destination} at ${route.departureTime}?"
            )
        )
    }

    private fun confirmBusBookingWrite(route: BusRoute, seatCount: Long) {
        viewModelScope.launch {
            val passengerName = (userProfileState.value as? DataLoadState.Success)?.data?.fullName
                ?.takeIf { it.isNotBlank() } ?: "Trinetra Passenger"
            val res = repository.createBusBooking(route, passengerName, seatCount)
            res.onSuccess { bookingId ->
                val demoTag = if (route.demoRoute) " (Demo Booking)" else ""
                announceAssistant("Booking confirmed by backend$demoTag. Booking reference ${bookingId.take(6)} for bus ${route.busNumber} to ${route.destination} departing at ${route.departureTime}.")
            }.onFailure { err ->
                val msg = "Booking was not confirmed: ${err.localizedMessage}"
                _uiState.update { it.copy(errorBanner = msg) }
                announceAssistant(msg)
            }
        }
    }

    fun cancelBusBooking(booking: BusBooking) {
        viewModelScope.launch {
            repository.cancelBusBooking(booking.id)
                .onSuccess { announceAssistant("Cancelled booking for bus ${booking.busNumber}.") }
                .onFailure { err -> _uiState.update { it.copy(errorBanner = err.localizedMessage) } }
        }
    }

    fun registerAsDriver(driverName: String, operatorName: String, licenseNumber: String, phone: String) {
        viewModelScope.launch {
            val res = repository.registerDriverProfile(driverName, operatorName, licenseNumber, phone)
            res.onSuccess {
                announceAssistant("Driver profile saved for $operatorName. You can now publish bus routes and schedules.")
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Driver registration failed."
                _uiState.update { it.copy(errorBanner = msg) }
                announceAssistant(msg)
            }
        }
    }

    fun publishDriverBusRoute(
        operatorName: String,
        busNumber: String,
        origin: String,
        destination: String,
        departureTime: String,
        fareInr: Long,
        seatsAvailable: Long
    ) {
        viewModelScope.launch {
            val res = repository.publishBusRoute(
                operatorName = operatorName,
                busNumber = busNumber,
                origin = origin,
                destination = destination,
                departureTime = departureTime,
                fareInr = fareInr,
                seatsAvailable = seatsAvailable,
                demoRoute = false
            )
            res.onSuccess {
                announceAssistant("Published route $origin to $destination on bus $busNumber departing at $departureTime.")
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Could not publish bus route. Make sure your driver profile is registered first."
                _uiState.update { it.copy(errorBanner = msg) }
                announceAssistant(msg)
            }
        }
    }

    fun seedDemoBusRoutes() {
        viewModelScope.launch {
            val profile = (userProfileState.value as? DataLoadState.Success)?.data
            val driverName = profile?.fullName?.ifBlank { "Demo Transit Driver" } ?: "Demo Transit Driver"
            val phone = profile?.phoneNumber?.ifBlank { "9876543210" } ?: "9876543210"

            // Ensure driver profile exists per zero-trust firestore.rules before publishing demo routes
            val reg = repository.registerDriverProfile(
                driverName = driverName,
                operatorName = "Coastal Express (DEMO)",
                licenseNumber = "KA19-DEMO-2026",
                contactPhone = phone
            )
            if (reg.isFailure) {
                val err = reg.exceptionOrNull()?.localizedMessage ?: "Could not initialize demo driver profile."
                _uiState.update { it.copy(errorBanner = err) }
                announceAssistant(err)
                return@launch
            }

            val r1 = repository.publishBusRoute(
                operatorName = "Coastal Express (DEMO)",
                busNumber = "KA-19-TR-101",
                origin = "Bengaluru",
                destination = "Mangalore",
                departureTime = "09:30 AM",
                fareInr = 650L,
                seatsAvailable = 24L,
                demoRoute = true
            )
            val r2 = repository.publishBusRoute(
                operatorName = "Karavali Accessible Bus (DEMO)",
                busNumber = "KA-20-TR-204",
                origin = "Udupi",
                destination = "Mangalore",
                departureTime = "02:15 PM",
                fareInr = 180L,
                seatsAvailable = 18L,
                demoRoute = true
            )
            if (r1.isSuccess || r2.isSuccess) {
                announceAssistant("Demo bus routes to Mangalore have been saved to the backend and clearly labeled as Demo.")
            } else {
                val msg = r1.exceptionOrNull()?.localizedMessage ?: "Could not load demo routes."
                _uiState.update { it.copy(errorBanner = msg) }
                announceAssistant(msg)
            }
        }
    }

    // ==================== SETTINGS ====================

    fun updatePreferences(
        speechRate: Double,
        voiceGuidanceEnabled: Boolean,
        autoConfirmSos: Boolean,
        highContrastDark: Boolean
    ) {
        voiceController.setSpeechRate(speechRate.toFloat())
        viewModelScope.launch {
            repository.updateUserPreferences(
                speechRate = speechRate,
                voiceGuidanceEnabled = voiceGuidanceEnabled,
                autoConfirmSos = autoConfirmSos,
                highContrastDark = highContrastDark
            ).onFailure { err ->
                _uiState.update { it.copy(errorBanner = err.localizedMessage) }
            }
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorBanner = null) }
    }

    // ==================== HELPERS ====================

    private fun announceAssistant(message: String) {
        _uiState.update { it.copy(assistantMessage = message) }
        appendConversation(isUser = false, text = message)
        val guidanceOn = (userProfileState.value as? DataLoadState.Success)?.data?.voiceGuidanceEnabled ?: true
        if (guidanceOn) {
            voiceController.speak(message)
        }
    }

    private fun appendConversation(isUser: Boolean, text: String) {
        _uiState.update { current ->
            val updated = (current.conversation + ConversationEntry(isUser, text)).takeLast(30)
            current.copy(conversation = updated)
        }
    }

    override fun onCleared() {
        super.onCleared()
        activeAiJob?.cancel()
        voiceController.shutdown()
        visionEngine.close()
    }

    companion object {
        fun isAffirmative(text: String): Boolean {
            val lower = text.trim().lowercase().replace(Regex("[^a-z\\s]"), " ").replace(Regex("\\s+"), " ").trim()
            return lower in setOf(
                "yes", "yeah", "yep", "sure", "okay", "ok", "confirm", "start",
                "proceed", "go ahead", "do it", "yes please", "correct", "right"
            ) || lower.startsWith("yes ")
        }

        fun isNegative(text: String): Boolean {
            val lower = text.trim().lowercase().replace(Regex("[^a-z\\s]"), " ").replace(Regex("\\s+"), " ").trim()
            return lower in setOf(
                "no", "nope", "cancel", "stop", "dont", "do not", "wrong", "incorrect", "never mind"
            ) || lower.startsWith("no ")
        }

        fun extractPhoneDigits(spoken: String): String {
            val wordMap = mapOf(
                "zero" to "0", "oh" to "0", "one" to "1", "two" to "2",
                "three" to "3", "four" to "4", "five" to "5", "six" to "6",
                "seven" to "7", "eight" to "8", "nine" to "9"
            )
            var normalized = spoken.lowercase()
            wordMap.forEach { (word, digit) ->
                normalized = normalized.replace(Regex("\\b$word\\b"), digit)
            }
            return normalized.filter { it.isDigit() }
        }

        fun spellDigits(digits: String): String = digits.toCharArray().joinToString(" ")

        fun factory(context: Context, userId: String): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val appCtx = context.applicationContext
                    return TrinetraViewModel(
                        appContext = appCtx,
                        currentUserId = userId,
                        repository = TrinetraRepository(appCtx),
                        voiceController = VoiceController(appCtx),
                        visionEngine = TrinetraVisionEngine(appCtx),
                        aiService = TrinetraAiService(),
                        locationService = LocationAndPlacesService(appCtx)
                    ) as T
                }
            }
    }
}
