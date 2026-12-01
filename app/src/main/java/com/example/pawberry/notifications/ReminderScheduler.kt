package com.example.pawberry.notifications

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.pawberry.MainActivity
import com.example.pawberry.R
import com.example.pawberry.data.db.ReminderEntity
import com.example.pawberry.data.db.ReminderWithPet
import com.example.pawberry.data.model.RecurrenceCalculator
import com.example.pawberry.data.model.RepeatFrequency
import org.json.JSONArray
import org.json.JSONObject

class ReminderScheduler(private val context: Context) {
    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun sync(reminders: List<ReminderWithPet>) {
        ensureChannel()
        val nextIds = reminders.map { it.reminder.reminderId }.toSet()
        snapshotIds().forEach { id ->
            alarmManager.cancel(alarmIntent(id, KIND_MAIN, "", "", ""))
            alarmManager.cancel(alarmIntent(id, KIND_EARLY, "", "", ""))
            if (id !in nextIds) {
                alarmManager.cancel(alarmIntent(id, KIND_SNOOZE, "", "", ""))
            }
        }
        val snapshot = JSONArray()
        reminders.forEach { item ->
            if (!item.reminder.isCompleted && item.reminder.notificationsEnabled) {
                schedule(item)
            }
            snapshot.put(toJson(item))
        }
        prefs.edit().putString(KEY_SNAPSHOT, snapshot.toString()).apply()
    }

    fun restoreFromSnapshot() {
        val raw = prefs.getString(KEY_SNAPSHOT, null) ?: return
        try {
            val array = JSONArray(raw)
            val items = buildList {
                for (index in 0 until array.length()) {
                    add(fromJson(array.getJSONObject(index)))
                }
            }
            sync(items)
        } catch (_: Exception) {
            prefs.edit().remove(KEY_SNAPSHOT).apply()
        }
    }

    fun cancel(reminderId: String) {
        alarmManager.cancel(alarmIntent(reminderId, KIND_MAIN, "", "", ""))
        alarmManager.cancel(alarmIntent(reminderId, KIND_EARLY, "", "", ""))
        alarmManager.cancel(alarmIntent(reminderId, KIND_SNOOZE, "", "", ""))
    }

    fun snooze(reminderId: String, title: String, petName: String, description: String) {
        val triggerAt = System.currentTimeMillis() + SNOOZE_MILLIS
        val pending = alarmIntent(reminderId, KIND_SNOOZE, title, petName, description)
        scheduleClock(triggerAt, pending)
    }

    private fun snapshotIds(): List<String> {
        val raw = prefs.getString(KEY_SNAPSHOT, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    add(array.getJSONObject(index).optString("id"))
                }
            }.filter { it.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun schedule(item: ReminderWithPet) {
        val reminder = item.reminder
        val now = System.currentTimeMillis()
        var triggerAt = RecurrenceCalculator.nextTriggerMillis(
            dueDate = reminder.dueDate,
            dueTime = reminder.dueTime,
            rule = reminder.recurrence,
            timeZoneId = reminder.timeZoneId,
            nowMillis = now,
        ) ?: return
        if (triggerAt <= now + 5_000) {
            triggerAt = RecurrenceCalculator.nextTriggerMillis(
                dueDate = reminder.dueDate,
                dueTime = reminder.dueTime,
                rule = reminder.recurrence,
                timeZoneId = reminder.timeZoneId,
                nowMillis = triggerAt,
            ) ?: return
        }
        scheduleClock(
            triggerAt,
            alarmIntent(reminder.reminderId, KIND_MAIN, reminder.title, item.petName, reminder.description),
        )
        val earlyAt = RecurrenceCalculator.earlyTriggerMillis(
            triggerAt,
            reminder.earlyOffsetMinutes,
            reminder.timeZoneId,
        )
        if (earlyAt != null && earlyAt > System.currentTimeMillis() + 5_000) {
            scheduleClock(
                earlyAt,
                alarmIntent(reminder.reminderId, KIND_EARLY, reminder.title, item.petName, reminder.description),
            )
        }
    }

    private fun scheduleClock(triggerAt: Long, pending: PendingIntent) {
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
        try {
            if (canExact && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
                return
            }
        } catch (_: SecurityException) {
            // Exact alarms are not allowed. Fall through to the inexact alarm.
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
        } else {
            alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAt, pending)
        }
    }

    private fun alarmIntent(
        reminderId: String,
        kind: String,
        title: String,
        petName: String,
        description: String,
    ): PendingIntent {
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            action = ACTION_REMINDER
            data = android.net.Uri.parse("pawberry://reminder/$reminderId/$kind")
            putExtra(EXTRA_ID, reminderId)
            putExtra(EXTRA_KIND, kind)
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_PET, petName)
            putExtra(EXTRA_DESCRIPTION, description)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode("$kind:$reminderId"),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Reminders for pet care tasks"
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "pawberry_reminders"
        const val CHANNEL_NAME = "Pet Care Reminders"
        const val ACTION_REMINDER = "com.example.pawberry.REMINDER_ALARM"
        const val ACTION_SNOOZE = "com.example.pawberry.REMINDER_SNOOZE"
        const val EXTRA_ID = "reminder_id"
        const val EXTRA_KIND = "reminder_kind"
        const val EXTRA_TITLE = "reminder_title"
        const val EXTRA_PET = "reminder_pet"
        const val EXTRA_DESCRIPTION = "reminder_description"
        const val EXTRA_OPEN_REMINDER = "open_reminder_id"
        const val KIND_MAIN = "main"
        const val KIND_EARLY = "early"
        const val KIND_SNOOZE = "snooze"
        private const val PREFS = "pawberry_reminder_alarms"
        private const val KEY_SNAPSHOT = "snapshot"
        private const val SNOOZE_MILLIS = 10 * 60 * 1000L

        fun requestCode(id: String): Int = id.hashCode() and 0x7fffffff

        fun notificationMessage(petName: String, title: String, early: Boolean): String {
            val name = petName.trim().ifBlank { "your pet" }
            val task = title.trim().ifBlank { "care" }
            return if (early) {
                "Coming up: it's time to give $name their $task."
            } else {
                "It's time to give $name their $task!"
            }
        }

        private fun toJson(item: ReminderWithPet): JSONObject = JSONObject().apply {
            put("id", item.reminder.reminderId)
            put("petId", item.reminder.petId)
            put("title", item.reminder.title)
            put("description", item.reminder.description)
            put("category", item.reminder.category)
            put("dueDate", item.reminder.dueDate)
            put("dueTime", item.reminder.dueTime)
            put("petName", item.petName)
            put("completed", item.reminder.isCompleted)
            put("timeZoneId", item.reminder.timeZoneId)
            put("notificationsEnabled", item.reminder.notificationsEnabled)
            put("earlyOffsetMinutes", item.reminder.earlyOffsetMinutes)
            put("frequency", item.reminder.recurrence.frequency.apiValue)
            put("interval", item.reminder.recurrence.interval)
            put("unit", item.reminder.recurrence.unit.apiValue)
            put("weekDays", JSONArray(item.reminder.recurrence.weekDays))
            put("monthDay", item.reminder.recurrence.monthDay)
            put("anchorMonth", item.reminder.recurrence.anchorMonth)
            put("anchorDay", item.reminder.recurrence.anchorDay)
            put("endsOnDate", item.reminder.recurrence.endsOnDate)
            put("endDate", item.reminder.recurrence.endDate)
        }

        private fun fromJson(json: JSONObject): ReminderWithPet {
            val weekDays = json.optJSONArray("weekDays")
            val days = buildList {
                if (weekDays != null) {
                    for (index in 0 until weekDays.length()) add(weekDays.getInt(index))
                }
            }
            val reminder = ReminderEntity(
                reminderId = json.getString("id"),
                petId = json.optString("petId"),
                title = json.optString("title"),
                description = json.optString("description"),
                category = json.optString("category"),
                dueDate = json.optString("dueDate"),
                dueTime = json.optString("dueTime"),
                timeZoneId = json.optString("timeZoneId"),
                notificationsEnabled = json.optBoolean("notificationsEnabled", true),
                earlyOffsetMinutes = json.optInt("earlyOffsetMinutes"),
                isCompleted = json.optBoolean("completed"),
                recurrence = com.example.pawberry.data.model.RecurrenceRule(
                    frequency = RepeatFrequency.fromApi(json.optString("frequency")),
                    interval = json.optInt("interval", 1),
                    unit = com.example.pawberry.data.model.RecurrenceUnit.fromApi(json.optString("unit")),
                    weekDays = days,
                    monthDay = json.optInt("monthDay").takeIf { json.has("monthDay") && !json.isNull("monthDay") && it > 0 },
                    anchorMonth = json.optInt("anchorMonth").takeIf { json.has("anchorMonth") && !json.isNull("anchorMonth") && it > 0 },
                    anchorDay = json.optInt("anchorDay").takeIf { json.has("anchorDay") && !json.isNull("anchorDay") && it > 0 },
                    endsOnDate = json.optBoolean("endsOnDate"),
                    endDate = json.optString("endDate"),
                ),
            )
            return ReminderWithPet(reminder, json.optString("petName"))
        }
    }
}

class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> {
                ReminderScheduler(context.applicationContext).restoreFromSnapshot()
                return
            }
            ReminderScheduler.ACTION_SNOOZE -> {
                val scheduler = ReminderScheduler(context.applicationContext)
                val reminderId = intent.getStringExtra(ReminderScheduler.EXTRA_ID).orEmpty()
                scheduler.snooze(
                    reminderId = reminderId,
                    title = intent.getStringExtra(ReminderScheduler.EXTRA_TITLE).orEmpty(),
                    petName = intent.getStringExtra(ReminderScheduler.EXTRA_PET).orEmpty(),
                    description = intent.getStringExtra(ReminderScheduler.EXTRA_DESCRIPTION).orEmpty(),
                )
                NotificationManagerCompat.from(context).cancel(ReminderScheduler.requestCode(reminderId))
                return
            }
            ReminderScheduler.ACTION_REMINDER -> showReminder(context, intent)
        }
    }

    private fun showReminder(context: Context, intent: Intent) {
        val title = intent.getStringExtra(ReminderScheduler.EXTRA_TITLE).orEmpty()
        val petName = intent.getStringExtra(ReminderScheduler.EXTRA_PET).orEmpty()
        val description = intent.getStringExtra(ReminderScheduler.EXTRA_DESCRIPTION).orEmpty()
        val reminderId = intent.getStringExtra(ReminderScheduler.EXTRA_ID).orEmpty()
        val kind = intent.getStringExtra(ReminderScheduler.EXTRA_KIND).orEmpty()
        val early = kind == ReminderScheduler.KIND_EARLY
        val message = ReminderScheduler.notificationMessage(petName, title, early)

        val open = PendingIntent.getActivity(
            context,
            ReminderScheduler.requestCode("open-$reminderId"),
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(ReminderScheduler.EXTRA_OPEN_REMINDER, reminderId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val snooze = PendingIntent.getBroadcast(
            context,
            ReminderScheduler.requestCode("snooze-action-$reminderId"),
            Intent(context, ReminderAlarmReceiver::class.java).apply {
                action = ReminderScheduler.ACTION_SNOOZE
                data = android.net.Uri.parse("pawberry://reminder/$reminderId/snooze-action")
                putExtra(ReminderScheduler.EXTRA_ID, reminderId)
                putExtra(ReminderScheduler.EXTRA_TITLE, title)
                putExtra(ReminderScheduler.EXTRA_PET, petName)
                putExtra(ReminderScheduler.EXTRA_DESCRIPTION, description)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_reminders)
            .setContentTitle("PawBerry Reminder 🐾")
            .setContentText(message)
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    if (description.isBlank()) message else "$message\n$description",
                ),
            )
            .setAutoCancel(true)
            .setContentIntent(open)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .addAction(0, "Snooze for 10 minutes", snooze)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(
                ReminderScheduler.requestCode(reminderId),
                notification,
            )
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS was denied. The reminder stays scheduled.
        }
        if (kind != ReminderScheduler.KIND_SNOOZE) {
            ReminderScheduler(context.applicationContext).restoreFromSnapshot()
        }
    }
}
