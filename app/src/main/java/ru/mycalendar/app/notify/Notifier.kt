package ru.mycalendar.app.notify

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.CalendarContract.Attendees
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import ru.mycalendar.app.MainActivity
import ru.mycalendar.app.R
import ru.mycalendar.app.data.CalEvent
import ru.mycalendar.app.data.CalendarRepository
import ru.mycalendar.app.data.NotifySettings
import ru.mycalendar.app.data.SettingsStore
import ru.mycalendar.app.data.ownEmails
import ru.mycalendar.app.ui.dayRange
import ru.mycalendar.app.ui.durationText
import ru.mycalendar.app.ui.timeLabel
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.Executors
import kotlinx.coroutines.runBlocking
import ru.mycalendar.app.widget.CalendarWidget
import kotlin.math.abs

private const val MIN = 60_000L
private const val DAY = 24 * 60 * MIN

const val EXTRA_EVENT_ID = "event_id"
const val EXTRA_BEGIN = "begin"
const val EXTRA_NOTIF_ID = "notif_id"
const val EXTRA_TITLE = "title"
const val EXTRA_EPOCH_DAY = "epoch_day"

/**
 * Свои уведомления о событиях.
 * Раз в 30 минут (и точно ко времени ближайшего напоминания) приложение просыпается по будильнику,
 * смотрит предстоящие события и показывает те, о которых пора напомнить.
 */
object Notifier {

    const val CHANNEL_ID = "events"
    private const val ACTION_ALARM = "ru.mycalendar.app.ALARM"
    private val executor = Executors.newSingleThreadExecutor()

    /** Пересчитать расписание в фоне. Безопасно вызывать часто. */
    fun reschedule(context: Context) {
        val app = context.applicationContext
        executor.execute {
            try {
                run(app)
            } catch (_: Exception) {
            }
        }
    }

    @Synchronized
    fun run(context: Context) {
        val settings = SettingsStore.load(context)
        if (!hasCalendarPermission(context)) {
            alarmManager(context).cancel(alarmIntent(context))
            return
        }
        if (!settings.enabled) {
            // уведомления выключены, но будильник нужен виджету: обновлять его раз в 30 минут
            schedule(context, System.currentTimeMillis() + 30 * MIN)
            refreshWidget(context)
            return
        }
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val repo = CalendarRepository(context)
        val store = NotifyStore(context)

        val allCalendars = repo.loadCalendars()
        val calendars = allCalendars.filter { it.id !in settings.mutedCalendarIds }
        val birthdayIds = allCalendars.filter { it.isBirthdays }.map { it.id }.toSet()
        val events = repo.loadEvents(now - 2 * DAY, now + 9 * DAY, calendars.map { it.id }.toSet(), birthdayIds)
        val reminders = if (settings.useEventReminders) {
            repo.loadReminders(events.filter { !it.allDay }.map { it.eventId })
        } else emptyMap()

        val triggers = mutableListOf<Trigger>()
        for (e in events) {
            if (e.selfStatus == Attendees.ATTENDEE_STATUS_DECLINED) continue
            for (t in triggerTimes(e, settings, reminders[e.eventId], zone)) {
                triggers += Trigger("${e.eventId}_${e.begin}_$t", t, e, snooze = null)
            }
        }
        for (s in store.snoozes()) {
            val e = events.firstOrNull { it.eventId == s.eventId && it.begin == s.begin }
            if (e != null) {
                triggers += Trigger("snz_${s.eventId}_${s.begin}_${s.fireAt}", s.fireAt, e, snooze = s)
            } else if (s.fireAt < now - DAY) {
                store.removeSnooze(s)
            }
        }

        val calendarById = allCalendars.associateBy { it.id }
        val ownEmails = allCalendars.ownEmails()
        var next = Long.MAX_VALUE
        for (t in triggers) {
            if (store.isFired(t.key)) continue
            if (t.fireAt <= now) {
                val e = t.event
                val expiry = if (e.allDay) e.dayRange(zone).second.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                else e.end
                // не показываем старые напоминания о прошедших событиях (например, после перезагрузки)
                if (t.snooze != null || now < maxOf(expiry, t.fireAt + 10 * MIN)) {
                    val canDecline = e.selfStatus != Attendees.ATTENDEE_STATUS_DECLINED &&
                        (e.organizer?.lowercase() ?: "") !in ownEmails &&
                        repo.loadGuests(listOf(e.eventId), ownEmails).isNotEmpty() &&
                        calendarById[e.calendarId]?.writable == true
                    show(context, e, now, zone, calendarById[e.calendarId]?.name, canDecline)
                }
                store.markFired(t.key, t.fireAt)
                t.snooze?.let { store.removeSnooze(it) }
            } else {
                next = minOf(next, t.fireAt)
            }
        }
        store.prune(now)
        schedule(context, minOf(next, now + 30 * MIN))
        refreshWidget(context)
    }

    private data class Trigger(val key: String, val fireAt: Long, val event: CalEvent, val snooze: Snooze?)

    private fun triggerTimes(e: CalEvent, s: NotifySettings, eventReminders: List<Int>?, zone: ZoneId): List<Long> {
        if (e.allDay) {
            val day = e.dayRange(zone).first
            fun at(d: java.time.LocalDate) =
                d.atStartOfDay(zone).plusMinutes(s.allDayTimeMin.toLong()).toInstant().toEpochMilli()
            return if (e.isBirthday && s.birthdayDaysBefore > 0) {
                listOf(at(day.minusDays(s.birthdayDaysBefore.toLong())), at(day))
            } else {
                listOf(at(day))
            }
        }
        val leads = eventReminders?.takeIf { it.isNotEmpty() } ?: listOf(s.defaultLeadMin)
        return leads.distinct().map { e.begin - it * MIN }
    }

    private fun refreshWidget(context: Context) {
        try {
            runBlocking { CalendarWidget.refresh(context) }
        } catch (_: Exception) {
        }
    }

    fun notificationId(eventId: Long, begin: Long): Int = abs((eventId * 31 + begin / 1000).hashCode())

    private fun show(context: Context, e: CalEvent, now: Long, zone: ZoneId, calendarName: String?, canDecline: Boolean) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        ensureChannel(context)

        val id = notificationId(e.eventId, e.begin)
        val title = if (e.isBirthday) "День рождения: ${e.cleanTitle}" else e.title
        val text = when {
            e.isBirthday -> {
                val day = e.dayRange(zone).first
                val today = java.time.LocalDate.now(zone)
                when (day) {
                    today -> "Сегодня"
                    today.plusDays(1) -> "Завтра"
                    else -> "Через ${java.time.temporal.ChronoUnit.DAYS.between(today, day)} дн."
                }
            }
            e.allDay -> "Сегодня, весь день"
            e.begin > now -> "Через ${durationText(((e.begin - now + MIN - 1) / MIN).toInt())} · ${e.timeLabel(zone)}"
            else -> "Идёт сейчас · ${e.timeLabel(zone)}"
        } + listOfNotNull(e.location, calendarName).joinToString(prefix = " · ", separator = " · ")
            .takeIf { e.location != null || calendarName != null }.orEmpty()

        val epochDay = Instant.ofEpochMilli(e.begin).atZone(if (e.allDay) java.time.ZoneOffset.UTC else zone)
            .toLocalDate().toEpochDay()
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = PendingIntent.getActivity(
            context, id,
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_EPOCH_DAY, epochDay)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            flags,
        )
        val snooze = PendingIntent.getActivity(
            context, id + 1,
            Intent(context, SnoozeActivity::class.java)
                .putExtra(EXTRA_EVENT_ID, e.eventId)
                .putExtra(EXTRA_BEGIN, e.begin)
                .putExtra(EXTRA_NOTIF_ID, id)
                .putExtra(EXTRA_TITLE, title)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
            flags,
        )
        val dismiss = actionIntent(context, NotificationActionReceiver.ACTION_DISMISS, id + 2, e, id)

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_bell)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setColor(e.color)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(0, "Отложить", snooze)
            .addAction(0, "Закрыть", dismiss)
        if (canDecline) {
            builder.addAction(0, "Отклонить встречу", actionIntent(context, NotificationActionReceiver.ACTION_DECLINE, id + 3, e, id))
        }
        try {
            NotificationManagerCompat.from(context).notify(id, builder.build())
        } catch (_: SecurityException) {
        }
    }

    /** Пробное уведомление: проверить, что телефон их показывает. */
    fun showTest(context: Context) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        ensureChannel(context)
        val n = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_bell)
            .setContentTitle("Проверка уведомлений")
            .setContentText("Так будут выглядеть напоминания о встречах")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(1, n)
        } catch (_: SecurityException) {
        }
    }

    private fun actionIntent(context: Context, action: String, requestCode: Int, e: CalEvent, notifId: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context, requestCode,
            Intent(context, NotificationActionReceiver::class.java)
                .setAction(action)
                .putExtra(EXTRA_EVENT_ID, e.eventId)
                .putExtra(EXTRA_BEGIN, e.begin)
                .putExtra(EXTRA_NOTIF_ID, notifId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Напоминания о событиях", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Напоминания о встречах и днях рождения"
                    enableVibration(true)
                }
            )
        }
    }

    private fun alarmManager(context: Context) = context.getSystemService(AlarmManager::class.java)

    private fun alarmIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context, 0,
            Intent(context, AlarmReceiver::class.java).setAction(ACTION_ALARM),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    fun canScheduleExact(context: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || alarmManager(context).canScheduleExactAlarms()

    private fun schedule(context: Context, at: Long) {
        val am = alarmManager(context)
        val pi = alarmIntent(context)
        try {
            if (canScheduleExact(context)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    private fun hasCalendarPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
}
