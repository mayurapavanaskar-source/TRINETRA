package com.example.healthcare

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import java.util.Calendar

private const val SCHED_TAG = "MedicineScheduler"

object MedicineReminderScheduler {

    fun scheduleReminder(
        context: Context,
        reminderId: String,
        medicineName: String,
        dosageNote: String,
        scheduleTime: String
    ) {
        try {
            ensureMedicineNotificationChannel(context)
            val (hour, minute) = parseHourMinute(scheduleTime)
            val triggerCal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= System.currentTimeMillis()) {
                    add(Calendar.DAY_OF_YEAR, 1)
                }
            }

            val reqCode = reminderId.hashCode() and 0x7FFFFFFF
            val intent = Intent(context, MedicineReminderReceiver::class.java).apply {
                putExtra(EXTRA_MEDICINE_NAME, medicineName)
                putExtra(EXTRA_DOSAGE_NOTE, dosageNote)
                putExtra(EXTRA_NOTIFICATION_ID, reqCode)
                putExtra(EXTRA_REMINDER_ID, reminderId)
                putExtra(EXTRA_SCHEDULE_TIME, scheduleTime)
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val showIntent = PendingIntent.getActivity(
                context,
                reqCode,
                Intent(context, com.example.MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            alarmManager.setAlarmClock(
                AlarmManager.AlarmClockInfo(triggerCal.timeInMillis, showIntent),
                pendingIntent
            )
            Log.d(SCHED_TAG, "Scheduled exact reminder for $medicineName at $hour:${"%02d".format(minute)}")
        } catch (e: Exception) {
            Log.e(SCHED_TAG, "Failed to schedule medicine alarm", e)
        }
    }

    fun cancelReminder(context: Context, reminderId: String) {
        try {
            val reqCode = reminderId.hashCode() and 0x7FFFFFFF
            val intent = Intent(context, MedicineReminderReceiver::class.java)
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pendingIntent != null) {
                val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                alarmManager.cancel(pendingIntent)
                pendingIntent.cancel()
            }
        } catch (e: Exception) {
            Log.w(SCHED_TAG, "Cancel reminder warning: ${e.message}")
        }
    }

    fun parseHourMinute(raw: String): Pair<Int, Int> {
        val cleaned = raw.trim().lowercase()
        val match = Regex("(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?").find(cleaned)
        if (match != null) {
            var hour = match.groupValues[1].toIntOrNull() ?: 8
            val minute = match.groupValues[2].toIntOrNull()?.coerceIn(0, 59) ?: 0
            val amPm = match.groupValues[3]
            if (amPm == "pm" && hour in 1..11) hour += 12
            if (amPm == "am" && hour == 12) hour = 0
            return hour.coerceIn(0, 23) to minute
        }
        return 8 to 0
    }
}
