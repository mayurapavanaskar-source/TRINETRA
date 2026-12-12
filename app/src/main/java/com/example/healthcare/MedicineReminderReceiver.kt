package com.example.healthcare

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import java.util.Locale

const val MEDICINE_CHANNEL_ID = "trinetra_medicine_reminders"
const val EXTRA_MEDICINE_NAME = "extra_medicine_name"
const val EXTRA_DOSAGE_NOTE = "extra_dosage_note"
const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
const val EXTRA_REMINDER_ID = "extra_reminder_id"
const val EXTRA_SCHEDULE_TIME = "extra_schedule_time"
private const val RECEIVER_TAG = "MedicineReceiver"

class MedicineReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val medicineName = intent.getStringExtra(EXTRA_MEDICINE_NAME) ?: "Medicine"
        val dosageNote = intent.getStringExtra(EXTRA_DOSAGE_NOTE).orEmpty()
        val notifId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, 1001)
        val reminderId = intent.getStringExtra(EXTRA_REMINDER_ID).orEmpty()
        val scheduleTime = intent.getStringExtra(EXTRA_SCHEDULE_TIME).orEmpty()

        ensureMedicineNotificationChannel(context)

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notifId,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val spokenText = if (dosageNote.isNotBlank()) {
            "You have a medicine to take. Please take $medicineName. $dosageNote."
        } else {
            "You have a medicine to take. Please take $medicineName."
        }

        val notification = NotificationCompat.Builder(context, MEDICINE_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Trinetra Medicine Reminder")
            .setContentText(spokenText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(spokenText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .build()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(notifId, notification)

        // Reschedule for next day so daily reminders continue firing at the exact time
        if (reminderId.isNotBlank() && scheduleTime.isNotBlank()) {
            MedicineReminderScheduler.scheduleReminder(
                context = context.applicationContext,
                reminderId = reminderId,
                medicineName = medicineName,
                dosageNote = dosageNote,
                scheduleTime = scheduleTime
            )
        }

        speakReminderAloud(context.applicationContext, spokenText, goAsync())
    }

    private fun speakReminderAloud(
        appContext: Context,
        spokenText: String,
        pendingResult: PendingResult
    ) {
        val mainHandler = Handler(Looper.getMainLooper())
        var ttsRef: TextToSpeech? = null
        var finished = false

        fun finishOnce() {
            if (finished) return
            finished = true
            mainHandler.removeCallbacksAndMessages(null)
            try {
                ttsRef?.stop()
                ttsRef?.shutdown()
            } catch (_: Exception) {
            }
            pendingResult.finish()
        }

        // Safety timeout so BroadcastReceiver never hangs beyond 12 seconds
        mainHandler.postDelayed({ finishOnce() }, 12_000L)

        ttsRef = TextToSpeech(appContext) { status ->
            if (status != TextToSpeech.SUCCESS) {
                Log.w(RECEIVER_TAG, "TTS init failed with status=$status")
                finishOnce()
                return@TextToSpeech
            }
            val tts = ttsRef ?: run {
                finishOnce()
                return@TextToSpeech
            }
            tts.language = Locale.getDefault()
            tts.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) {
                    mainHandler.post { finishOnce() }
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    mainHandler.post { finishOnce() }
                }
                override fun onError(utteranceId: String?, errorCode: Int) {
                    mainHandler.post { finishOnce() }
                }
            })
            val utteranceId = "med_reminder_${System.currentTimeMillis()}"
            tts.speak(spokenText, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        }
    }
}

fun ensureMedicineNotificationChannel(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val channel = NotificationChannel(
            MEDICINE_CHANNEL_ID,
            "Medicine Reminders",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Scheduled voice-friendly alerts for your Trinetra medicine reminders."
        }
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(channel)
    }
}
