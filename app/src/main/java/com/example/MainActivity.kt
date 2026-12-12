package com.example

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.auth.configureAppCheck
import com.example.ui.HardwareVoiceEvent
import com.example.ui.TrinetraAppRoot
import kotlinx.coroutines.flow.MutableSharedFlow

class MainActivity : ComponentActivity() {

    private val hardwareVoiceEvents = MutableSharedFlow<HardwareVoiceEvent>(extraBufferCapacity = 4)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1 (REQUIRED): Configure App Check with launch intent BEFORE setContent, ViewModels, or Firebase ops
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            TrinetraAppRoot(hardwareEvents = hardwareVoiceEvents)
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> {
                if (event?.repeatCount == 0) {
                    hardwareVoiceEvents.tryEmit(HardwareVoiceEvent.TRIGGER_LISTEN)
                }
                true
            }

            KeyEvent.KEYCODE_VOLUME_DOWN -> {
                if (event?.repeatCount == 0) {
                    hardwareVoiceEvents.tryEmit(HardwareVoiceEvent.STOP_ALL)
                }
                true
            }

            else -> super.onKeyDown(keyCode, event)
        }
    }
}
