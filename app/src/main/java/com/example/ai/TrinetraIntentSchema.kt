package com.example.ai

import org.json.JSONObject

enum class TrinetraModule {
    HOME,
    VISION_OBJECTS,
    VISION_OBSTACLES,
    VISION_SURROUNDINGS,
    VISION_OCR,
    HEALTHCARE,
    NAVIGATION,
    BUS_BOOKING,
    EMERGENCY_SOS,
    SETTINGS
}

enum class TrinetraIntentType {
    OBJECT_DETECTION,
    OBSTACLE_DETECTION,
    SURROUNDINGS_DESCRIPTION,
    OCR_READ_TEXT,
    HEALTHCARE_MEDICINE_SCAN,
    HEALTHCARE_PRESCRIPTION_READ,
    HEALTHCARE_ADD_REMINDER,
    HEALTHCARE_LIST_REMINDERS,
    HEALTHCARE_FIND_HOSPITAL,
    NAVIGATION_WHERE_AM_I,
    NAVIGATION_ROUTE,
    NAVIGATION_STOP,
    BUS_SEARCH,
    BUS_BOOK,
    BUS_MY_BOOKINGS,
    BUS_DRIVER_MODE,
    EMERGENCY_SOS,
    FOLLOW_UP_QUESTION,
    REPEAT_LAST,
    STOP_OPERATION,
    GO_HOME,
    CLARIFY
}

data class ParsedVoiceIntent(
    val intent: TrinetraIntentType,
    val targetModule: TrinetraModule,
    val confidence: Double,
    val requiredPermissions: List<String>,
    val requiresCamera: Boolean,
    val requiresConfirmation: Boolean,
    val destination: String? = null,
    val medicineName: String? = null,
    val reminderTime: String? = null,
    val query: String? = null,
    val spokenPrompt: String
)

object IntentSchemaValidator {
    private val ALLOWED_PERMISSIONS = setOf("CAMERA", "RECORD_AUDIO", "LOCATION", "NOTIFICATIONS")

    fun parseAndValidate(rawJson: String): Result<ParsedVoiceIntent> {
        return try {
            val json = JSONObject(rawJson)
            val intentStr = json.optString("intent", "").trim().uppercase()
            val intent = TrinetraIntentType.entries.firstOrNull { it.name == intentStr }
                ?: return Result.failure(IllegalArgumentException("Unsupported intent: $intentStr"))

            val moduleStr = json.optString("target_module", "").trim().uppercase()
            val targetModule = TrinetraModule.entries.firstOrNull { it.name == moduleStr }
                ?: defaultModuleFor(intent)

            val confidence = json.optDouble("confidence", 0.0).coerceIn(0.0, 1.0)
            val permArr = json.optJSONArray("required_permissions")
            val permissions = buildList {
                if (permArr != null) {
                    for (i in 0 until permArr.length()) {
                        val p = permArr.optString(i).trim().uppercase()
                        if (p in ALLOWED_PERMISSIONS) add(p)
                    }
                }
            }

            val requiresCamera = json.optBoolean("requires_camera", defaultRequiresCamera(intent))
            val requiresConfirmation = json.optBoolean(
                "requires_confirmation",
                defaultRequiresConfirmation(intent)
            )

            val params = json.optJSONObject("parameters")
            val destination = params?.optString("destination")?.trim()?.takeIf { it.isNotBlank() && it != "null" }
            val medicineName = params?.optString("medicine_name")?.trim()?.takeIf { it.isNotBlank() && it != "null" }
            val reminderTime = params?.optString("reminder_time")?.trim()?.takeIf { it.isNotBlank() && it != "null" }
            val query = params?.optString("query")?.trim()?.takeIf { it.isNotBlank() && it != "null" }
            val spokenPrompt = json.optString("spoken_prompt", "").trim()
                .ifBlank { defaultSpokenPrompt(intent, destination) }

            // Low-confidence safety gate: never execute uncertain intents automatically
            if (confidence < 0.45 && intent != TrinetraIntentType.CLARIFY && intent != TrinetraIntentType.STOP_OPERATION) {
                return Result.success(
                    ParsedVoiceIntent(
                        intent = TrinetraIntentType.CLARIFY,
                        targetModule = TrinetraModule.HOME,
                        confidence = confidence,
                        requiredPermissions = emptyList(),
                        requiresCamera = false,
                        requiresConfirmation = false,
                        spokenPrompt = "I am not completely sure what you need. Could you repeat that? You can ask me to detect objects, read text, describe your surroundings, check medicines, navigate, find a bus, or trigger emergency SOS."
                    )
                )
            }

            Result.success(
                ParsedVoiceIntent(
                    intent = intent,
                    targetModule = targetModule,
                    confidence = confidence,
                    requiredPermissions = permissions,
                    requiresCamera = requiresCamera,
                    requiresConfirmation = requiresConfirmation,
                    destination = destination,
                    medicineName = medicineName,
                    reminderTime = reminderTime,
                    query = query,
                    spokenPrompt = spokenPrompt
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun defaultModuleFor(intent: TrinetraIntentType): TrinetraModule = when (intent) {
        TrinetraIntentType.OBJECT_DETECTION -> TrinetraModule.VISION_OBJECTS
        TrinetraIntentType.OBSTACLE_DETECTION -> TrinetraModule.VISION_OBSTACLES
        TrinetraIntentType.SURROUNDINGS_DESCRIPTION -> TrinetraModule.VISION_SURROUNDINGS
        TrinetraIntentType.OCR_READ_TEXT -> TrinetraModule.VISION_OCR
        TrinetraIntentType.HEALTHCARE_MEDICINE_SCAN,
        TrinetraIntentType.HEALTHCARE_PRESCRIPTION_READ -> TrinetraModule.VISION_OCR
        TrinetraIntentType.HEALTHCARE_ADD_REMINDER,
        TrinetraIntentType.HEALTHCARE_LIST_REMINDERS -> TrinetraModule.HEALTHCARE
        TrinetraIntentType.HEALTHCARE_FIND_HOSPITAL,
        TrinetraIntentType.NAVIGATION_WHERE_AM_I,
        TrinetraIntentType.NAVIGATION_ROUTE,
        TrinetraIntentType.NAVIGATION_STOP -> TrinetraModule.NAVIGATION
        TrinetraIntentType.BUS_SEARCH,
        TrinetraIntentType.BUS_BOOK,
        TrinetraIntentType.BUS_MY_BOOKINGS,
        TrinetraIntentType.BUS_DRIVER_MODE -> TrinetraModule.BUS_BOOKING
        TrinetraIntentType.EMERGENCY_SOS -> TrinetraModule.EMERGENCY_SOS
        TrinetraIntentType.FOLLOW_UP_QUESTION,
        TrinetraIntentType.REPEAT_LAST,
        TrinetraIntentType.STOP_OPERATION,
        TrinetraIntentType.GO_HOME,
        TrinetraIntentType.CLARIFY -> TrinetraModule.HOME
    }

    private fun defaultRequiresCamera(intent: TrinetraIntentType): Boolean = intent in setOf(
        TrinetraIntentType.OBJECT_DETECTION,
        TrinetraIntentType.OBSTACLE_DETECTION,
        TrinetraIntentType.SURROUNDINGS_DESCRIPTION,
        TrinetraIntentType.OCR_READ_TEXT,
        TrinetraIntentType.HEALTHCARE_MEDICINE_SCAN,
        TrinetraIntentType.HEALTHCARE_PRESCRIPTION_READ
    )

    private fun defaultRequiresConfirmation(intent: TrinetraIntentType): Boolean = intent in setOf(
        TrinetraIntentType.OBJECT_DETECTION,
        TrinetraIntentType.OCR_READ_TEXT,
        TrinetraIntentType.HEALTHCARE_MEDICINE_SCAN,
        TrinetraIntentType.HEALTHCARE_PRESCRIPTION_READ,
        TrinetraIntentType.BUS_BOOK,
        TrinetraIntentType.EMERGENCY_SOS
    )

    private fun defaultSpokenPrompt(intent: TrinetraIntentType, destination: String?): String =
        when (intent) {
            TrinetraIntentType.OBJECT_DETECTION ->
                "You want me to identify objects around you. Shall I start the live camera scan?"
            TrinetraIntentType.OBSTACLE_DETECTION ->
                "Starting obstacle awareness with the camera."
            TrinetraIntentType.SURROUNDINGS_DESCRIPTION ->
                "Opening camera to describe your surroundings."
            TrinetraIntentType.OCR_READ_TEXT ->
                "You want me to read text in front of you. Shall I start the live camera scan?"
            TrinetraIntentType.HEALTHCARE_MEDICINE_SCAN ->
                "You want me to identify a medicine label. Shall I start the camera scan?"
            TrinetraIntentType.HEALTHCARE_PRESCRIPTION_READ ->
                "You want me to read your prescription. Shall I start the camera scan?"
            TrinetraIntentType.EMERGENCY_SOS ->
                "Emergency SOS requested. Shall I log your GPS location and prepare emergency help?"
            TrinetraIntentType.BUS_SEARCH ->
                if (!destination.isNullOrBlank()) "Searching buses to $destination." else "Opening bus search."
            TrinetraIntentType.STOP_OPERATION ->
                "Stopping the active operation."
            else -> "Got it. Processing your request."
        }
}
