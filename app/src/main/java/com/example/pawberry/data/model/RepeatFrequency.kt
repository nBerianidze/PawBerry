package com.example.pawberry.data.model

enum class RecurrenceUnit(val label: String, val apiValue: String) {
    DAY("Days", "day"),
    WEEK("Weeks", "week"),
    MONTH("Months", "month");

    companion object {
        fun fromApi(value: String?): RecurrenceUnit =
            entries.firstOrNull { it.apiValue.equals(value, ignoreCase = true) } ?: DAY
    }
}

enum class EarlyNotification(val label: String, val minutes: Int) {
    NONE("None", 0),
    ONE_HOUR("1 hour before", 60),
    ONE_DAY("1 day before", 24 * 60),
    TWO_DAYS("2 days before", 2 * 24 * 60);

    companion object {
        fun fromMinutes(minutes: Int): EarlyNotification =
            entries.firstOrNull { it.minutes == minutes } ?: NONE
    }
}

enum class RepeatFrequency(val label: String, val apiValue: String) {
    NONE("Never", "none"),
    DAILY("Every day", "daily"),
    WEEKLY("Every week", "weekly"),
    BIWEEKLY("Every 2 weeks", "biweekly"),
    MONTHLY("Every month", "monthly"),
    YEARLY("Every year", "yearly"),
    CUSTOM("Custom", "custom");

    companion object {
        fun fromApi(value: String?): RepeatFrequency {
            if (value.isNullOrBlank()) return NONE
            entries.firstOrNull { it.apiValue.equals(value, ignoreCase = true) }?.let { return it }
            return when (value.trim().lowercase()) {
                "none", "never", "does not repeat" -> NONE
                "daily" -> DAILY
                "weekly" -> WEEKLY
                "every 2 weeks" -> BIWEEKLY
                "monthly" -> MONTHLY
                "yearly" -> YEARLY
                "custom" -> CUSTOM
                else -> NONE
            }
        }
    }
}

data class RecurrenceRule(
    val frequency: RepeatFrequency = RepeatFrequency.NONE,
    val interval: Int = 1,
    val unit: RecurrenceUnit = RecurrenceUnit.DAY,
    val weekDays: List<Int> = emptyList(),
    val monthDay: Int? = null,
    val endsOnDate: Boolean = false,
    val endDate: String = "",
    val anchorMonth: Int? = null,
    val anchorDay: Int? = null,
) {
    fun describe(): String = scheduleLine(dueDate = "", dueTime = "")

    fun scheduleLine(dueDate: String, dueTime: String): String {
        val timeLabel = if (dueTime.isBlank()) "" else com.example.pawberry.util.formatTimeForDisplay(dueTime)
        val base = when (frequency) {
            RepeatFrequency.NONE -> "Does not repeat"
            RepeatFrequency.DAILY -> if (timeLabel.isBlank()) "Every day" else "Every day at $timeLabel"
            RepeatFrequency.WEEKLY -> {
                val day = RecurrenceCalculator.weekdayName(dueDate)
                if (day == null) "Every week" else "Every week on $day"
            }
            RepeatFrequency.BIWEEKLY -> "Every 2 weeks"
            RepeatFrequency.MONTHLY -> "Every month"
            RepeatFrequency.YEARLY -> "Every year"
            RepeatFrequency.CUSTOM -> customDescription()
        }
        return if (endsOnDate && endDate.isNotBlank()) "$base until $endDate" else base
    }

    private fun customDescription(): String {
        val count = interval.coerceAtLeast(1)
        val unitLabel = when (unit) {
            RecurrenceUnit.DAY -> if (count == 1) "day" else "days"
            RecurrenceUnit.WEEK -> if (count == 1) "week" else "weeks"
            RecurrenceUnit.MONTH -> if (count == 1) "month" else "months"
        }
        val days = if (unit == RecurrenceUnit.WEEK && weekDays.isNotEmpty()) {
            " on " + weekDays.sorted().joinToString { WEEKDAY_LABELS.getOrElse(it) { it.toString() } }
        } else {
            ""
        }
        return "Every $count $unitLabel$days"
    }

    companion object {
        val WEEKDAY_LABELS = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
        val WEEKDAY_FULL = listOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")
        val formChoices = listOf(
            RepeatFrequency.NONE,
            RepeatFrequency.DAILY,
            RepeatFrequency.WEEKLY,
            RepeatFrequency.MONTHLY,
            RepeatFrequency.YEARLY,
        )
    }
}
