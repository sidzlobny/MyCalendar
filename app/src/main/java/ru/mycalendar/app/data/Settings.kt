package ru.mycalendar.app.data

import android.content.Context

/** Настройки уведомлений. */
data class NotifySettings(
    val enabled: Boolean = true,
    /** Если у события в Google есть своё напоминание - использовать его. */
    val useEventReminders: Boolean = true,
    /** За сколько минут напоминать по умолчанию. */
    val defaultLeadMin: Int = 15,
    /** Во сколько напоминать о событиях на весь день и днях рождения (минуты от полуночи). */
    val allDayTimeMin: Int = 9 * 60,
    /** За сколько дней предупреждать о дне рождения (0 - только в сам день). */
    val birthdayDaysBefore: Int = 0,
    /** Календари, по которым уведомления не нужны. */
    val mutedCalendarIds: Set<Long> = emptySet(),
)

object SettingsStore {
    private const val FILE = "notify_settings"

    fun load(context: Context): NotifySettings {
        val p = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        return NotifySettings(
            enabled = p.getBoolean("enabled", true),
            useEventReminders = p.getBoolean("use_event_reminders", true),
            defaultLeadMin = p.getInt("default_lead", 15),
            allDayTimeMin = p.getInt("all_day_time", 9 * 60),
            birthdayDaysBefore = p.getInt("birthday_days_before", 0),
            mutedCalendarIds = p.getStringSet("muted", emptySet()).orEmpty()
                .mapNotNull { it.toLongOrNull() }.toSet(),
        )
    }

    fun save(context: Context, s: NotifySettings) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", s.enabled)
            .putBoolean("use_event_reminders", s.useEventReminders)
            .putInt("default_lead", s.defaultLeadMin)
            .putInt("all_day_time", s.allDayTimeMin)
            .putInt("birthday_days_before", s.birthdayDaysBefore)
            .putStringSet("muted", s.mutedCalendarIds.map { it.toString() }.toSet())
            .apply()
    }
}
