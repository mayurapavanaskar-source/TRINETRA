package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import coil.compose.AsyncImage
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.auth.attemptAutoSignIn
import com.example.auth.onGoogleSignInClicked
import com.example.auth.signInAnonymouslyOrGuest
import com.example.ui.theme.DeepNavy800
import com.example.ui.theme.DeepNavy950
import com.example.ui.theme.SkyBlue400
import com.example.ui.theme.Teal400
import com.example.viewmodel.OnboardingStep
import com.example.viewmodel.TrinetraViewModel
import com.example.voice.VoiceEngineState

@Composable
fun GoogleAuthGateScreen(
    onAuthSuccess: () -> Unit,
    onContinueAsGuest: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var isCheckingAutoSignIn by remember { mutableStateOf(true) }
    var isSigningIn by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = {
                isCheckingAutoSignIn = false
                onAuthSuccess()
            },
            onUnauthenticated = {
                isCheckingAutoSignIn = false
            },
            scope = scope
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(
                    Brush.verticalGradient(
                        listOf(DeepNavy950, DeepNavy800, DeepNavy950)
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                AsyncImage(
                    model = R.drawable.img_trinetra_hero_1797030824756,
                    contentDescription = "Trinetra assistive vision radar emblem",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .border(1.dp, Teal400.copy(alpha = 0.4f), RoundedCornerShape(24.dp)),
                    contentScale = ContentScale.Crop
                )

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "TRINETRA",
                        style = MaterialTheme.typography.displaySmall,
                        color = Teal400,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(
                        text = "Voice-First AI Assistive Companion",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Navigate surroundings, identify objects, read prescriptions and signs, manage medicine reminders, book buses, and reach emergency help through natural speech.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.VerifiedUser,
                                contentDescription = null,
                                tint = SkyBlue400,
                                modifier = Modifier.size(28.dp)
                            )
                            Text(
                                text = "Secure Cloud Sign-In",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = "Sign in with Google to protect your healthcare records, emergency contacts, and bookings. Right after sign-in, Trinetra will guide you through voice profile setup.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (errorMessage != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = errorMessage!!,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        Button(
                            onClick = {
                                errorMessage = null
                                isSigningIn = true
                                onGoogleSignInClicked(
                                    context = context,
                                    credentialManager = credentialManager,
                                    onAuthSuccess = {
                                        isSigningIn = false
                                        onAuthSuccess()
                                    },
                                    onAuthError = { msg ->
                                        isSigningIn = false
                                        errorMessage = msg
                                    },
                                    scope = scope,
                                    onAuthCancelled = {
                                        isSigningIn = false
                                    }
                                )
                            },
                            enabled = !isSigningIn && !isCheckingAutoSignIn,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(64.dp)
                                .testTag("google_sign_in_button")
                                .semantics {
                                    contentDescription = "Sign in with Google to start Trinetra"
                                },
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            if (isSigningIn || isCheckingAutoSignIn) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(26.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 3.dp
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = if (isCheckingAutoSignIn) "Checking session…" else "Signing in…",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.RecordVoiceOver,
                                    contentDescription = null,
                                    modifier = Modifier.size(26.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = "Sign in with Google",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                errorMessage = null
                                isSigningIn = true
                                signInAnonymouslyOrGuest(
                                    scope = scope,
                                    onFirebaseAuthSuccess = {
                                        isSigningIn = false
                                        onAuthSuccess()
                                    },
                                    onFallbackLocalGuest = {
                                        isSigningIn = false
                                        onContinueAsGuest()
                                    }
                                )
                            },
                            enabled = !isSigningIn && !isCheckingAutoSignIn,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .testTag("guest_sign_in_button"),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Person,
                                contentDescription = null,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Continue as Guest",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun VoiceGuidedRegistrationScreen(
    viewModel: TrinetraViewModel
) {
    val context = LocalContext.current
    val onboarding by viewModel.onboardingState.collectAsStateWithLifecycle()
    val voiceState by viewModel.voiceController.engineState.collectAsStateWithLifecycle()
    val partial by viewModel.voiceController.partialTranscript.collectAsStateWithLifecycle()

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.voiceController.startListening(
                onResult = { viewModel.handleOnboardingVoiceInput(it) },
                onError = { viewModel.voiceController.speak(it) }
            )
        } else {
            viewModel.voiceController.speak("Microphone permission denied. You can complete registration using the large fields on screen.")
        }
    }

    LaunchedEffect(Unit) {
        viewModel.speakOnboardingWelcome()
    }

    val stepProgress = when (onboarding.step) {
        OnboardingStep.STEP_NAME -> 0.15f
        OnboardingStep.CONFIRM_NAME -> 0.30f
        OnboardingStep.STEP_PHONE -> 0.50f
        OnboardingStep.CONFIRM_PHONE -> 0.65f
        OnboardingStep.STEP_PASSWORD -> 0.80f
        OnboardingStep.FINAL_CONFIRM -> 0.95f
        OnboardingStep.SAVING -> 1.0f
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Column(
                modifier = Modifier.widthIn(max = 580.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "Voice-Guided Account Setup",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.semantics { heading() }
                )

                LinearProgressIndicator(
                    progress = { stepProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(8.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )

                // Spoken prompt card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (voiceState == VoiceEngineState.LISTENING) Icons.Default.GraphicEq else Icons.Default.RecordVoiceOver,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = when (voiceState) {
                                    VoiceEngineState.LISTENING -> "Listening to your answer…"
                                    VoiceEngineState.SPEAKING -> "Trinetra is speaking…"
                                    VoiceEngineState.PROCESSING -> "Processing…"
                                    VoiceEngineState.IDLE -> "Trinetra Assistant"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        Text(
                            text = onboarding.statusMessage,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (partial.isNotBlank() && voiceState == VoiceEngineState.LISTENING) {
                            Text(
                                text = "Heard: \"$partial\"",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                // Giant accessible voice answer button for speech steps
                if (onboarding.step != OnboardingStep.STEP_PASSWORD && onboarding.step != OnboardingStep.SAVING) {
                    Button(
                        onClick = {
                            val hasMic = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasMic) {
                                viewModel.voiceController.startListening(
                                    onResult = { viewModel.handleOnboardingVoiceInput(it) },
                                    onError = { viewModel.voiceController.speak(it) }
                                )
                            } else {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(76.dp)
                            .testTag("onboarding_voice_button"),
                        shape = RoundedCornerShape(20.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (voiceState == VoiceEngineState.LISTENING)
                                MaterialTheme.colorScheme.secondary
                            else MaterialTheme.colorScheme.primary
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = "Speak answer",
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = if (voiceState == VoiceEngineState.LISTENING) "Listening… Speak Now" else "Tap to Speak Answer",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }

                if (onboarding.errorMessage != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = onboarding.errorMessage!!,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }

                // Step-specific accessible fallback controls
                when (onboarding.step) {
                    OnboardingStep.STEP_NAME -> {
                        OutlinedTextField(
                            value = onboarding.candidateName,
                            onValueChange = { viewModel.updateOnboardingManualFields(name = it) },
                            label = { Text("Your Full Name") },
                            leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("onboarding_name_input")
                        )
                        Button(
                            onClick = { viewModel.confirmOnboardingNameManually() },
                            modifier = Modifier.fillMaxWidth().height(56.dp).testTag("onboarding_name_next")
                        ) {
                            Text("Continue with Name", style = MaterialTheme.typography.labelLarge)
                        }
                    }

                    OnboardingStep.CONFIRM_NAME -> {
                        Text(
                            text = "Recognized Name: ${onboarding.candidateName}",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.handleOnboardingVoiceInput("No") },
                                modifier = Modifier.weight(1f).height(60.dp).testTag("onboarding_name_no")
                            ) {
                                Text("No, Repeat", style = MaterialTheme.typography.labelLarge)
                            }
                            Button(
                                onClick = { viewModel.handleOnboardingVoiceInput("Yes") },
                                modifier = Modifier.weight(1f).height(60.dp).testTag("onboarding_name_yes")
                            ) {
                                Text("Yes, Correct", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }

                    OnboardingStep.STEP_PHONE -> {
                        OutlinedTextField(
                            value = onboarding.candidatePhone,
                            onValueChange = { viewModel.updateOnboardingManualFields(phone = it) },
                            label = { Text("Mobile Number") },
                            leadingIcon = { Icon(Icons.Default.Phone, contentDescription = null) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("onboarding_phone_input")
                        )
                        Button(
                            onClick = { viewModel.confirmOnboardingPhoneManually() },
                            modifier = Modifier.fillMaxWidth().height(56.dp).testTag("onboarding_phone_next")
                        ) {
                            Text("Continue with Mobile Number", style = MaterialTheme.typography.labelLarge)
                        }
                    }

                    OnboardingStep.CONFIRM_PHONE -> {
                        Text(
                            text = "Recognized Number: ${TrinetraViewModel.spellDigits(onboarding.candidatePhone)}",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.handleOnboardingVoiceInput("No") },
                                modifier = Modifier.weight(1f).height(60.dp).testTag("onboarding_phone_no")
                            ) {
                                Text("No, Repeat", style = MaterialTheme.typography.labelLarge)
                            }
                            Button(
                                onClick = { viewModel.handleOnboardingVoiceInput("Yes") },
                                modifier = Modifier.weight(1f).height(60.dp).testTag("onboarding_phone_yes")
                            ) {
                                Text("Yes, Correct", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }

                    OnboardingStep.STEP_PASSWORD -> {
                        OutlinedTextField(
                            value = onboarding.passwordInput,
                            onValueChange = { viewModel.updateOnboardingManualFields(password = it) },
                            label = { Text("Create Password") },
                            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("onboarding_password_input")
                        )
                        OutlinedTextField(
                            value = onboarding.confirmPasswordInput,
                            onValueChange = { viewModel.updateOnboardingManualFields(confirmPassword = it) },
                            label = { Text("Confirm Password") },
                            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("onboarding_confirm_password_input")
                        )
                        Text(
                            text = "Security notice: Your password is stored only as a salted cryptographic hash and is never spoken aloud or logged.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = { viewModel.submitOnboardingPasswords() },
                            modifier = Modifier.fillMaxWidth().height(60.dp).testTag("onboarding_password_submit")
                        ) {
                            Text("Verify & Continue", style = MaterialTheme.typography.titleMedium)
                        }
                    }

                    OnboardingStep.FINAL_CONFIRM -> {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("Name: ${onboarding.candidateName}", style = MaterialTheme.typography.titleMedium)
                                Text("Mobile: ${onboarding.candidatePhone}", style = MaterialTheme.typography.titleMedium)
                                Text("Password: Verified (hidden for privacy)", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.handleOnboardingVoiceInput("No") },
                                modifier = Modifier.weight(1f).height(64.dp).testTag("onboarding_final_no")
                            ) {
                                Text("No, Edit", style = MaterialTheme.typography.labelLarge)
                            }
                            Button(
                                onClick = { viewModel.completeVoiceRegistration() },
                                modifier = Modifier.weight(1f).height(64.dp).testTag("onboarding_final_yes")
                            ) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Yes, Create", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }

                    OnboardingStep.SAVING -> {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(modifier = Modifier.size(48.dp))
                                Spacer(modifier = Modifier.height(12.dp))
                                Text("Creating your Trinetra profile…", style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}
