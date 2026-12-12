<div align="center">

# Trinetra 2.0

**Voice-First AI Assistive Companion for Visually Impaired Individuals**

[![Platform](https://img.shields.io/badge/Platform-Android%20(API%2024%2B)-3DDC84?style=flat-square&logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Language-Kotlin-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose%20%2B%20Material%203-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Firebase](https://img.shields.io/badge/Backend-Firebase%20%2B%20Gemini%20AI-FFCA28?style=flat-square&logo=firebase&logoColor=black)](https://firebase.google.com)

</div>

---

## Overview

**Trinetra** is an accessibility-first Android application designed to help visually impaired users navigate their surroundings, read printed documents and medicine labels, manage medication schedules, book buses, and trigger emergency SOS alerts through natural spoken commands and high-contrast, screen-reader-friendly interfaces.

### Hardware Voice Shortcuts
- **Volume Up**: Start listening for a voice command
- **Volume Down**: Stop current speech or active operation immediately

---

## Key Features

| Module | Capabilities |
| :--- | :--- |
| **Live Vision & Camera Studio** | Real-time object detection, obstacle awareness, surroundings description, and OCR text reading using CameraX, ML Kit, and Gemini AI. |
| **Healthcare & Medicine** | Scan medicine labels and prescriptions, read uncertain terms clearly, schedule daily/twice-daily/weekly medicine reminders with notifications, and locate nearby hospitals. |
| **GPS Navigation** | Spoken "Where am I?" location updates, route guidance, and nearby place discovery using Google Play Services Location. |
| **Bus Booking & Driver Mode** | Search bus routes, book seats, view passenger bookings, and switch to Driver Mode. |
| **Emergency SOS** | Voice-confirmed or immediate SOS dispatch with GPS coordinates, emergency contacts management, and quick `112` dialer integration. |
| **Authentication & Accessibility** | Google Sign-In (Credential Manager + Firebase Auth) with Guest fallback, adjustable TTS speech rate, spoken voice guidance toggle, and high-contrast dark/light themes. |

---

## Tech Stack

- **UI & Architecture**: Kotlin, Jetpack Compose, Material 3, StateFlow, ViewModel
- **AI & Vision**: Firebase AI Logic (`gemini-4-hydrogen` / `gemini-3.5-flash-lite`), CameraX, ML Kit Object Detection & Text Recognition
- **Backend & Security**: Firebase Authentication (Google Sign-In via Credential Manager & Anonymous Auth), Cloud Firestore, Firebase App Check (reCAPTCHA & Debug providers)
- **Location & Background Work**: Play Services Location, Android Alarm/Notification scheduling (`MedicineReminderReceiver`)

---

## Project Structure

```text
app/src/main/java/com/example/
├── MainActivity.kt                  # Entry point, App Check init, Volume key shortcuts
├── ai/
│   ├── TrinetraAiService.kt         # Gemini AI integration for intent & document analysis
│   └── TrinetraIntentSchema.kt      # Voice intent & module routing schema
├── auth/
│   ├── AppCheckConfig.kt            # Firebase App Check setup (Debug / reCAPTCHA)
│   └── GoogleAuthHelper.kt          # Credential Manager Google Sign-In, Guest auth, SHA-256 passcode hash
├── data/
│   ├── TrinetraModels.kt            # Firestore data models
│   ├── TrinetraRepository.kt        # Cloud Firestore data access
│   └── FirestoreErrorHandler.kt     # Firestore exception mapping
├── healthcare/
│   ├── MedicineReminderReceiver.kt  # BroadcastReceiver for scheduled medicine alerts
│   └── MedicineReminderScheduler.kt # Reminder alarm scheduling
├── navigation/
│   └── LocationAndPlacesService.kt  # GPS location & nearby places lookup
├── ui/
│   ├── TrinetraAppShell.kt          # Root navigation shell & voice bar
│   ├── AuthAndOnboardingScreens.kt  # Google Sign-In / Guest gate & voice onboarding
│   ├── VisionCameraStudioScreen.kt  # CameraX live vision & OCR UI
│   ├── HealthcareNavigationScreens.kt # Medicine, reminders, and navigation UI
│   ├── BusAndSosScreens.kt          # Bus booking, SOS, and Settings screens
│   └── theme/                       # High-contrast Material 3 color & typography system
├── viewmodel/
│   └── TrinetraViewModel.kt         # Central state management & voice orchestration
├── vision/
│   └── VisionAnalyzer.kt            # Camera frame analysis
└── voice/
    └── VoiceController.kt           # Speech-to-Text & Text-to-Speech controller
```

---

## Getting Started

### Prerequisites
- **Android Studio** (or Android SDK Platform 36.1 + JDK 21 / Android Studio JBR)
- An Android device (API 24+) with **USB Debugging** enabled, or an Android Emulator
- A Firebase project configured with Authentication (Google Sign-In), Cloud Firestore, and Firebase App Check

### Local Setup

1. **Clone the repository** and open `e:\5th SEM\Hackathon\Trinetra2.0` (or your project folder) in Android Studio.
2. **Firebase Configuration**:
   - Place your `google-services.json` inside `app/google-services.json`.
   - Ensure your local `debug.keystore` exists at the project root (`debug.keystore` with alias `androiddebugkey`, store/key password `android`).
   - Register your `debug.keystore` **SHA-1** fingerprint in **Firebase Console → Project Settings → Your Apps → Add fingerprint** so Google Sign-In succeeds on local builds.
3. **App Check**:
   - Firebase AI Logic uses Firebase App Check (no `GEMINI_API_KEY` is required in `.env`).
   - When `FIREBASE_APPCHECK_DEBUG_TOKEN` is not passed in the launch intent, `AppCheckConfig` automatically uses `RecaptchaAppCheckProviderFactory` with `recaptcha_site_key` from `app/src/main/res/values/firebase_applet_config.xml`.

### Build & Run via CLI (Windows PowerShell)

```powershell
# 1. Build the debug APK
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
.\gradlew assembleDebug   # Or invoke gradle-wrapper.jar via Android Studio's JBR

# 2. Verify your USB-connected device
adb devices -l

# 3. Install and launch on your phone
adb install -r app\build\outputs\apk\debug\app-debug.apk
adb shell am start -n com.aistudio.trinetra.vkpmxz/com.example.MainActivity
```

---

## Security Notes

- **Passcode Hashing**: User passcodes are hashed client-side using salted **SHA-256** (`MessageDigest.getInstance("SHA-256")`) in `GoogleAuthHelper.kt` and are never logged or spoken aloud.
- **Firestore Rules**: Access to user profiles, emergency contacts, healthcare records, medicine reminders, and SOS events is restricted by `firestore.rules` to authenticated owners (`request.auth != null && request.auth.uid == uid`).
