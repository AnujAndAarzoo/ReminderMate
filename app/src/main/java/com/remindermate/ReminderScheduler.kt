package com.remindermate

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.remindermate.data.Reminder

object ReminderScheduler {
    fun notificationTime(reminder: Reminder): Long =
        if (reminder.snoozedUntil > 0L) reminder.snoozedUntil
        else reminder.dueAt - reminder.notificationLeadMinutes.coerceAtLeast(0) * 60_000L

    private fun deliveryKey(reminder: Reminder) =
        "${reminder.dueAt}:${reminder.snoozedUntil}:${reminder.notificationLeadMinutes}"

    fun wasDelivered(context: Context, reminder: Reminder): Boolean =
        context.getSharedPreferences("reminder_delivery", Context.MODE_PRIVATE)
            .getString(reminder.id.toString(), null) == deliveryKey(reminder)

    fun markDelivered(context: Context, reminder: Reminder) {
        context.getSharedPreferences("reminder_delivery", Context.MODE_PRIVATE)
            .edit().putString(reminder.id.toString(), deliveryKey(reminder)).commit()
    }

    fun clearAlert(context: Context, id: Long) {
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager).cancel(id.toInt())
    }

    fun afterCompletion(reminder: Reminder, now: Long = System.currentTimeMillis()): Reminder {
        val field = when (reminder.repeat) {
            "Daily" -> java.util.Calendar.DAY_OF_YEAR
            "Weekly" -> java.util.Calendar.WEEK_OF_YEAR
            "Monthly" -> java.util.Calendar.MONTH
            else -> return reminder.copy(completed = true, snoozedUntil = 0L)
        }
        val calendar = java.util.Calendar.getInstance().apply { timeInMillis = reminder.dueAt }
        do { calendar.add(field, 1) } while (calendar.timeInMillis <= now)
        return reminder.copy(dueAt = calendar.timeInMillis, completed = false, snoozedUntil = 0L)
    }

    fun schedule(context: Context, reminder: Reminder) {
        cancel(context, reminder.id)
        if (reminder.completed || wasDelivered(context, reminder)) return
        val triggerAt = notificationTime(reminder).coerceAtLeast(System.currentTimeMillis() + 1000L)

        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra("reminder_id", reminder.id)
            putExtra("scheduled_at", notificationTime(reminder))
        }
        val pending = PendingIntent.getBroadcast(
            context, reminder.id.toInt(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarm.canScheduleExactAlarms()) {
            alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
        } else {
            alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
        }
    }

    fun cancel(context: Context, reminderId: Long) {
        val intent = Intent(context, ReminderReceiver::class.java)
        val pending = PendingIntent.getBroadcast(
            context, reminderId.toInt(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending)
    }
}

