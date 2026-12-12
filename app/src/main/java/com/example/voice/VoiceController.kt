package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

private const val VOICE_TAG = "VoiceController"

enum class VoiceEngineState {
    IDLE,
    LISTENING,
    PROCESSING,
    SPEAKING
}

/**
 * Coordinates Android TextToSpeech and SpeechRecognizer so TTS never collides
 * with an active microphone session and only one recognition session runs at a time.
 */
class VoiceController(context: Context) {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingSpeech: Pair<String, (() -> Unit)?>? = null
    private var onSpeechCompleteCallback: (() -> Unit)? = null

    private var speechRecognizer: SpeechRecognizer? = null
    private var currentRecognitionCallback: ((String) -> Unit)? = null
    private var currentErrorCallback: ((String) -> Unit)? = null

    private val _engineState = MutableStateFlow(VoiceEngineState.IDLE)
    val engineState: StateFlow<VoiceEngineState> = _engineState.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _lastSpokenText = MutableStateFlow("")
    val lastSpokenText: StateFlow<String> = _lastSpokenText.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    private var speechRate: Float = 1.0f

    init {
        tts = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.getDefault()
                tts?.setSpeechRate(speechRate)
                ttsReady = true
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        mainHandler.post {
                            _engineState.value = VoiceEngineState.SPEAKING
                        }
                    }

                    override fun onDone(utteranceId: String?) {
                        mainHandler.post {
                            if (_engineState.value == VoiceEngineState.SPEAKING) {
                                _engineState.value = VoiceEngineState.IDLE
                            }
                            val callback = onSpeechCompleteCallback
                            onSpeechCompleteCallback = null
                            callback?.invoke()
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        mainHandler.post {
                            _engineState.value = VoiceEngineState.IDLE
                            onSpeechCompleteCallback = null
                        }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        mainHandler.post {
                            _engineState.value = VoiceEngineState.IDLE
                            onSpeechCompleteCallback = null
                        }
                    }
                })
                pendingSpeech?.let { (text, onDone) ->
                    pendingSpeech = null
                    speak(text, onDone)
                }
            } else {
                Log.e(VOICE_TAG, "TTS initialization failed with status $status")
            }
        }
    }

    fun setSpeechRate(rate: Float) {
        speechRate = rate.coerceIn(0.6f, 1.8f)
        tts?.setSpeechRate(speechRate)
    }

    fun setProcessing() {
        mainHandler.post {
            stopListeningInternal()
            _engineState.value = VoiceEngineState.PROCESSING
        }
    }

    fun setIdle() {
        mainHandler.post {
            _engineState.value = VoiceEngineState.IDLE
            _audioLevel.value = 0f
        }
    }

    fun speak(
        text: String,
        onDone: (() -> Unit)? = null
    ) {
        val clean = text.trim()
        if (clean.isEmpty()) {
            onDone?.invoke()
            return
        }
        mainHandler.post {
            // Stop any active mic session before speaking so TTS cannot feed back into STT
            stopListeningInternal()
            _lastSpokenText.value = clean
            if (!ttsReady) {
                pendingSpeech = clean to onDone
                return@post
            }
            onSpeechCompleteCallback = onDone
            _engineState.value = VoiceEngineState.SPEAKING
            val utteranceId = UUID.randomUUID().toString()
            val params = Bundle().apply {
                putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
            }
            tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
        }
    }

    fun stopSpeaking() {
        mainHandler.post {
            onSpeechCompleteCallback = null
            tts?.stop()
            if (_engineState.value == VoiceEngineState.SPEAKING) {
                _engineState.value = VoiceEngineState.IDLE
            }
        }
    }

    fun isSpeechRecognitionAvailable(): Boolean {
        return SpeechRecognizer.isRecognitionAvailable(appContext)
    }

    fun startListening(
        onResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        mainHandler.post {
            if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
                onError("Voice recognition service is unavailable on this device. You can type your command below.")
                return@post
            }
            // Stop TTS and any prior mic session before opening a fresh session
            onSpeechCompleteCallback = null
            tts?.stop()
            stopListeningInternal()

            currentRecognitionCallback = onResult
            currentErrorCallback = onError
            _partialTranscript.value = ""

            val recognizer = SpeechRecognizer.createSpeechRecognizer(appContext)
            speechRecognizer = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _engineState.value = VoiceEngineState.LISTENING
                }

                override fun onBeginningOfSpeech() {
                    _engineState.value = VoiceEngineState.LISTENING
                }

                override fun onRmsChanged(rmsdB: Float) {
                    val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                    _audioLevel.value = normalized
                }

                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    _audioLevel.value = 0f
                }

                override fun onError(error: Int) {
                    _audioLevel.value = 0f
                    _engineState.value = VoiceEngineState.IDLE
                    val msg = mapRecognizerError(error)
                    val errCb = currentErrorCallback
                    cleanupRecognizer()
                    if (error != SpeechRecognizer.ERROR_CLIENT) {
                        errCb?.invoke(msg)
                    }
                }

                override fun onResults(results: Bundle?) {
                    _audioLevel.value = 0f
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull()?.trim().orEmpty()
                    val resCb = currentRecognitionCallback
                    val errCb = currentErrorCallback
                    cleanupRecognizer()
                    if (best.isNotEmpty()) {
                        _partialTranscript.value = best
                        resCb?.invoke(best)
                    } else {
                        _engineState.value = VoiceEngineState.IDLE
                        errCb?.invoke("I did not catch that. Please try speaking again.")
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                    if (!partial.isNullOrEmpty()) {
                        _partialTranscript.value = partial
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            _engineState.value = VoiceEngineState.LISTENING
            recognizer.startListening(intent)
        }
    }

    fun stopListening() {
        mainHandler.post {
            stopListeningInternal()
            if (_engineState.value == VoiceEngineState.LISTENING) {
                _engineState.value = VoiceEngineState.IDLE
            }
        }
    }

    fun stopAll() {
        mainHandler.post {
            onSpeechCompleteCallback = null
            tts?.stop()
            stopListeningInternal()
            _engineState.value = VoiceEngineState.IDLE
            _audioLevel.value = 0f
        }
    }

    private fun stopListeningInternal() {
        _audioLevel.value = 0f
        currentRecognitionCallback = null
        currentErrorCallback = null
        cleanupRecognizer()
    }

    private fun cleanupRecognizer() {
        try {
            speechRecognizer?.stopListening()
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (e: Exception) {
            Log.w(VOICE_TAG, "Recognizer cleanup warning: ${e.message}")
        } finally {
            speechRecognizer = null
        }
    }

    private fun mapRecognizerError(errorCode: Int): String = when (errorCode) {
        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error. Check microphone access."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "Network issue during voice recognition. Please try again."
        SpeechRecognizer.ERROR_NO_MATCH -> "I did not hear a clear command. Please try again."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Microphone is busy. Please wait a moment."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected. Tap the microphone to try again."
        else -> "Could not recognize speech. Please try again."
    }

    fun shutdown() {
        mainHandler.post {
            stopAll()
            tts?.shutdown()
            tts = null
        }
    }
}
