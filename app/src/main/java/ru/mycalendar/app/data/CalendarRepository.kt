package ru.mycalendar.app.data

import android.accounts.Account
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.os.Bundle
import android.provider.CalendarContract
import android.provider.CalendarContract.Attendees
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import android.provider.CalendarContract.Reminders
import java.time.LocalDate
import java.time.ZoneOffset

const val GOOGLE_ACCOUNT_TYPE = "com.google"
const val BIRTHDAY_PREFIX = "🎂 "
private const val OPAQUE = 0xFF000000.toInt()
private const val BIRTHDAY_YEAR_MARK = "Год рождения: "

/** Один календарь Google (основной, рабочий, общий, дни рождения и т.д.). */
data class GCalendar(
    val id: Long,
    val name: String,
    val account: String,
    val ownerAccount: String,
    val color: Int,
    val writable: Boolean,
    val isBirthdays: Boolean,
) {
    /** У основного календаря Google имя совпадает с адресом аккаунта. */
    val isPrimary: Boolean get() = name.equals(account, ignoreCase = true)
}

/** Одно вхождение события (повторяющиеся события раскрываются в отдельные вхождения). */
data class CalEvent(
    val eventId: Long,
    val calendarId: Long,
    val title: String,
    val begin: Long,
    val end: Long,
    val allDay: Boolean,
    val color: Int,
    val location: String?,
    val description: String?,
    val recurring: Boolean,
    val selfStatus: Int,
    val organizer: String?,
    val free: Boolean,
    val isBirthday: Boolean,
) {
    /** Имя без значка торта. */
    val cleanTitle: String get() = title.removePrefix(BIRTHDAY_PREFIX).trim()

    /** Год рождения, если день рождения добавлен из этого приложения с годом. */
    val birthYear: Int?
        get() = description?.lineSequence()
            ?.firstOrNull { it.startsWith(BIRTHDAY_YEAR_MARK) }
            ?.removePrefix(BIRTHDAY_YEAR_MARK)?.trim()?.toIntOrNull()

    val isOnline: Boolean
        get() {
            val text = "${location.orEmpty()} ${description.orEmpty()}".lowercase()
            return listOf("meet.google", "zoom.us", "telemost", "teams.microsoft", "teams.live", "jazz.sber", "http")
                .any { it in text }
        }
}

/** Гости события (без самого пользователя). */
data class GuestInfo(val count: Int, val firstName: String)

/** Данные новой встречи из формы. */
data class NewEvent(
    val calendarId: Long,
    val title: String,
    val description: String,
    val location: String,
    val start: Long,
    val end: Long,
    val allDay: Boolean,
    val timeZone: String,
    val guests: List<String>,
    val reminderMinutes: Int?,
)

/**
 * Работает с системным хранилищем календарей Android.
 * Google-аккаунт на телефоне сам синхронизирует его с Google Календарём:
 * всё, что мы сюда записываем, уходит в Google, а изменения из Google приходят сюда.
 */
class CalendarRepository(context: Context) {

    private val resolver: ContentResolver = context.applicationContext.contentResolver

    fun loadCalendars(): List<GCalendar> {
        val projection = arrayOf(
            Calendars._ID,
            Calendars.CALENDAR_DISPLAY_NAME,
            Calendars.ACCOUNT_NAME,
            Calendars.OWNER_ACCOUNT,
            Calendars.CALENDAR_COLOR,
            Calendars.CALENDAR_ACCESS_LEVEL,
            Calendars.SYNC_EVENTS,
        )
        val result = mutableListOf<GCalendar>()
        resolver.query(
            Calendars.CONTENT_URI, projection,
            "${Calendars.ACCOUNT_TYPE} = ?", arrayOf(GOOGLE_ACCOUNT_TYPE), null,
        )?.use { c ->
            while (c.moveToNext()) {
                val name = c.getString(1)?.takeIf { it.isNotBlank() } ?: "Без названия"
                val owner = c.getString(3) ?: ""
                val synced = c.getInt(6) == 1
                val birthdays = owner.contains("#contacts@group.v.calendar.google.com") ||
                    name.contains("birthday", ignoreCase = true) ||
                    name.contains("рождени", ignoreCase = true)
                result += GCalendar(
                    id = c.getLong(0),
                    name = name,
                    account = c.getString(2) ?: "",
                    ownerAccount = owner,
                    color = c.getInt(4) or OPAQUE,
                    writable = synced && !birthdays && c.getInt(5) >= Calendars.CAL_ACCESS_CONTRIBUTOR,
                    isBirthdays = birthdays,
                )
            }
        }
        return result.sortedWith(compareBy({ it.account }, { !it.isPrimary }, { it.isBirthdays }, { it.name.lowercase() }))
    }

    fun loadEvents(from: Long, to: Long, calendarIds: Set<Long>, birthdayCalendarIds: Set<Long>): List<CalEvent> {
        if (calendarIds.isEmpty()) return emptyList()
        val uri = Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, from)
            ContentUris.appendId(it, to)
        }.build()
        val projection = arrayOf(
            Instances.EVENT_ID,             // 0
            Instances.CALENDAR_ID,          // 1
            Instances.TITLE,                // 2
            Instances.BEGIN,                // 3
            Instances.END,                  // 4
            Instances.ALL_DAY,              // 5
            Instances.DISPLAY_COLOR,        // 6
            Instances.EVENT_LOCATION,       // 7
            Instances.DESCRIPTION,          // 8
            Instances.RRULE,                // 9
            Instances.RDATE,                // 10
            Instances.SELF_ATTENDEE_STATUS, // 11
            Instances.ORGANIZER,            // 12
            Instances.AVAILABILITY,         // 13
        )
        // id календарей - числа из системной базы, их безопасно подставить в запрос напрямую
        val ids = calendarIds.joinToString(",")
        val selection = "${Instances.CALENDAR_ID} IN ($ids) AND " +
            "(${Instances.STATUS} IS NULL OR ${Instances.STATUS} != ${Events.STATUS_CANCELED})"
        val result = mutableListOf<CalEvent>()
        resolver.query(uri, projection, selection, null, "${Instances.BEGIN} ASC")?.use { c ->
            while (c.moveToNext()) {
                val calendarId = c.getLong(1)
                val title = c.getString(2)?.takeIf { it.isNotBlank() } ?: "(без названия)"
                val allDay = c.getInt(5) == 1
                val recurring = !c.getString(9).isNullOrEmpty() || !c.getString(10).isNullOrEmpty()
                result += CalEvent(
                    eventId = c.getLong(0),
                    calendarId = calendarId,
                    title = title,
                    begin = c.getLong(3),
                    end = c.getLong(4),
                    allDay = allDay,
                    color = c.getInt(6) or OPAQUE,
                    location = c.getString(7)?.takeIf { it.isNotBlank() },
                    description = c.getString(8)?.takeIf { it.isNotBlank() },
                    recurring = recurring,
                    selfStatus = if (c.isNull(11)) Attendees.ATTENDEE_STATUS_NONE else c.getInt(11),
                    organizer = c.getString(12),
                    free = !c.isNull(13) && c.getInt(13) == Events.AVAILABILITY_FREE,
                    isBirthday = allDay && (calendarId in birthdayCalendarIds || title.startsWith(BIRTHDAY_PREFIX)),
                )
            }
        }
        return result
    }

    /** Гости событий: количество и имя первого гостя (себя не считаем). */
    fun loadGuests(eventIds: Collection<Long>, ownEmails: Set<String>): Map<Long, GuestInfo> {
        if (eventIds.isEmpty()) return emptyMap()
        val own = ownEmails.map { it.lowercase() }.toSet()
        val counts = HashMap<Long, Int>()
        val firstNames = HashMap<Long, String>()
        eventIds.distinct().chunked(400).forEach { chunk ->
            resolver.query(
                Attendees.CONTENT_URI,
                arrayOf(Attendees.EVENT_ID, Attendees.ATTENDEE_NAME, Attendees.ATTENDEE_EMAIL),
                "${Attendees.EVENT_ID} IN (${chunk.joinToString(",")})", null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val email = c.getString(2)?.lowercase().orEmpty()
                    if (email in own || email.endsWith("calendar.google.com")) continue
                    val id = c.getLong(0)
                    counts[id] = (counts[id] ?: 0) + 1
                    if (id !in firstNames) {
                        val name = c.getString(1)?.takeIf { it.isNotBlank() } ?: email.substringBefore('@')
                        firstNames[id] = name
                    }
                }
            }
        }
        return counts.mapValues { (id, n) -> GuestInfo(n, firstNames[id].orEmpty()) }
    }

    /** Напоминания, заданные у событий в Google (в минутах до начала). */
    fun loadReminders(eventIds: Collection<Long>): Map<Long, List<Int>> {
        if (eventIds.isEmpty()) return emptyMap()
        val result = HashMap<Long, MutableList<Int>>()
        eventIds.distinct().chunked(400).forEach { chunk ->
            resolver.query(
                Reminders.CONTENT_URI,
                arrayOf(Reminders.EVENT_ID, Reminders.MINUTES, Reminders.METHOD),
                "${Reminders.EVENT_ID} IN (${chunk.joinToString(",")})", null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val method = c.getInt(2)
                    if (method != Reminders.METHOD_ALERT && method != Reminders.METHOD_DEFAULT) continue
                    val minutes = c.getInt(1)
                    if (minutes >= 0) result.getOrPut(c.getLong(0)) { mutableListOf() } += minutes
                }
            }
        }
        return result
    }

    /** Создаёт событие в выбранном календаре Google. Возвращает id события. */
    fun insertEvent(e: NewEvent): Long {
        val values = ContentValues().apply {
            put(Events.CALENDAR_ID, e.calendarId)
            put(Events.TITLE, e.title)
            put(Events.DESCRIPTION, e.description)
            put(Events.EVENT_LOCATION, e.location)
            put(Events.DTSTART, e.start)
            put(Events.DTEND, e.end)
            put(Events.ALL_DAY, if (e.allDay) 1 else 0)
            put(Events.EVENT_TIMEZONE, e.timeZone)
            if (e.guests.isNotEmpty()) put(Events.HAS_ATTENDEE_DATA, 1)
        }
        val eventId = insertOrThrow(Events.CONTENT_URI, values)

        e.guests.forEach { email ->
            resolver.insert(Attendees.CONTENT_URI, ContentValues().apply {
                put(Attendees.EVENT_ID, eventId)
                put(Attendees.ATTENDEE_EMAIL, email)
                put(Attendees.ATTENDEE_RELATIONSHIP, Attendees.RELATIONSHIP_ATTENDEE)
                put(Attendees.ATTENDEE_TYPE, Attendees.TYPE_REQUIRED)
                put(Attendees.ATTENDEE_STATUS, Attendees.ATTENDEE_STATUS_INVITED)
            })
        }
        e.reminderMinutes?.let { addReminder(eventId, it) }
        return eventId
    }

    /**
     * День рождения: ежегодное событие на весь день в выбранном календаре Google.
     * Если год известен, он записывается в описание, чтобы показывать возраст.
     */
    fun insertBirthday(calendarId: Long, name: String, date: LocalDate, withYear: Boolean): Long {
        val start = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val values = ContentValues().apply {
            put(Events.CALENDAR_ID, calendarId)
            put(Events.TITLE, BIRTHDAY_PREFIX + name)
            if (withYear) put(Events.DESCRIPTION, BIRTHDAY_YEAR_MARK + date.year)
            put(Events.DTSTART, start)
            put(Events.DURATION, "P1D")
            put(Events.RRULE, "FREQ=YEARLY")
            put(Events.ALL_DAY, 1)
            put(Events.EVENT_TIMEZONE, "UTC")
            put(Events.AVAILABILITY, Events.AVAILABILITY_FREE)
        }
        return insertOrThrow(Events.CONTENT_URI, values)
    }

    private fun addReminder(eventId: Long, minutes: Int) {
        resolver.insert(Reminders.CONTENT_URI, ContentValues().apply {
            put(Reminders.EVENT_ID, eventId)
            put(Reminders.MINUTES, minutes)
            put(Reminders.METHOD, Reminders.METHOD_ALERT)
        })
    }

    private fun insertOrThrow(uri: android.net.Uri, values: ContentValues): Long {
        val result = resolver.insert(uri, values) ?: throw IllegalStateException("система не приняла событие")
        return ContentUris.parseId(result)
    }

    /** Удаляет событие (для повторяющегося - всю серию). */
    fun deleteEvent(eventId: Long) {
        resolver.delete(ContentUris.withAppendedId(Events.CONTENT_URI, eventId), null, null)
    }

    /** Отклоняет приглашение: ставит себе статус "не пойду". Ответ уйдёт организатору через Google. */
    fun declineEvent(eventId: Long, ownEmails: Set<String>): Boolean {
        if (ownEmails.isEmpty()) return false
        val values = ContentValues().apply {
            put(Attendees.ATTENDEE_STATUS, Attendees.ATTENDEE_STATUS_DECLINED)
        }
        val placeholders = ownEmails.joinToString(",") { "?" }
        val updated = resolver.update(
            Attendees.CONTENT_URI, values,
            "${Attendees.EVENT_ID} = ? AND LOWER(${Attendees.ATTENDEE_EMAIL}) IN ($placeholders)",
            arrayOf(eventId.toString()) + ownEmails.map { it.lowercase() },
        )
        return updated > 0
    }

    /** Просит Google-аккаунты синхронизироваться прямо сейчас, не дожидаясь расписания. */
    fun requestSync(accounts: Collection<String>) {
        accounts.filter { it.isNotBlank() }.forEach { name ->
            try {
                val extras = Bundle().apply {
                    putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true)
                    putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true)
                }
                ContentResolver.requestSync(Account(name, GOOGLE_ACCOUNT_TYPE), CalendarContract.AUTHORITY, extras)
            } catch (_: Exception) {
                // если система не дала запустить синхронизацию, Google всё равно отправит данные сам
            }
        }
    }
}

/** Свои адреса: аккаунты и владельцы календарей. */
fun List<GCalendar>.ownEmails(): Set<String> =
    flatMap { listOf(it.account, it.ownerAccount) }
        .filter { it.contains('@') && !it.endsWith("calendar.google.com") }
        .map { it.lowercase() }
        .toSet()
