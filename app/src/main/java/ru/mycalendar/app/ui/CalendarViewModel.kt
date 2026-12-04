package ru.mycalendar.app.ui

import android.app.Application
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import android.provider.CalendarContract.Attendees
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.mycalendar.app.data.CalEvent
import ru.mycalendar.app.data.CalendarRepository
import ru.mycalendar.app.data.GCalendar
import ru.mycalendar.app.data.GuestInfo
import ru.mycalendar.app.data.NewEvent
import ru.mycalendar.app.data.NotifySettings
import ru.mycalendar.app.data.SettingsStore
import ru.mycalendar.app.data.ownEmails
import ru.mycalendar.app.notify.Notifier
import ru.mycalendar.app.widget.CalendarWidget
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId

enum class Tab { DAY, MONTH, BIRTHDAYS, SETTINGS }

enum class EditorMode { MEETING, BIRTHDAY }

/** Запрос на открытие формы: какой режим и с каким временем. */
data class EditorRequest(
    val mode: EditorMode,
    val date: LocalDate,
    val startTime: LocalTime? = null,
    val durationMin: Int = 60,
)

class CalendarViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = CalendarRepository(app)
    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val zone: ZoneId get() = ZoneId.systemDefault()

    var tab by mutableStateOf(Tab.DAY)
    var calendars by mutableStateOf(emptyList<GCalendar>())
        private set
    var hiddenIds by mutableStateOf(readHidden())
        private set
    var month by mutableStateOf(YearMonth.now())
        private set
    var selectedDate by mutableStateOf(LocalDate.now())
        private set
    var eventsByDay by mutableStateOf(emptyMap<LocalDate, List<CalEvent>>())
        private set
    var guests by mutableStateOf(emptyMap<Long, GuestInfo>())
        private set
    var birthdays by mutableStateOf(emptyList<CalEvent>())
        private set
    var loading by mutableStateOf(false)
        private set
    var settings by mutableStateOf(SettingsStore.load(app))
        private set
    var editor by mutableStateOf<EditorRequest?>(null)
    var message by mutableStateOf<String?>(null)

    val writableCalendars: List<GCalendar> get() = calendars.filter { it.writable }
    fun calendarById(id: Long): GCalendar? = calendars.firstOrNull { it.id == id }

    private var observer: ContentObserver? = null
    private var reloadJob: Job? = null

    /** Вызывается после выдачи разрешений. Подписывается на изменения от синхронизации Google. */
    fun start() {
        if (observer == null) {
            val o = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) = scheduleReload()
            }
            val resolver = getApplication<Application>().contentResolver
            resolver.registerContentObserver(CalendarContract.Events.CONTENT_URI, true, o)
            resolver.registerContentObserver(CalendarContract.Calendars.CONTENT_URI, true, o)
            observer = o
        }
        reload()
    }

    private fun scheduleReload() {
        reloadJob?.cancel()
        reloadJob = viewModelScope.launch {
            delay(400)
            doReload()
        }
    }

    fun reload() {
        reloadJob?.cancel()
        reloadJob = viewModelScope.launch { doReload() }
    }

    private suspend fun doReload() {
        loading = true
        try {
            val cals = withContext(Dispatchers.IO) { repo.loadCalendars() }
            calendars = cals
            val birthdayIds = cals.filter { it.isBirthdays }.map { it.id }.toSet()
            val first = gridStart(month)
            val from = first.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val to = first.plusDays(43).atStartOfDay(zone).toInstant().toEpochMilli()
            val visibleIds = cals.map { it.id }.filter { it !in hiddenIds }.toSet()
            val events = withContext(Dispatchers.IO) { repo.loadEvents(from, to, visibleIds, birthdayIds) }
            eventsByDay = groupByDay(events, first, first.plusDays(41))
            guests = withContext(Dispatchers.IO) {
                repo.loadGuests(events.filter { !it.allDay }.map { it.eventId }, cals.ownEmails())
            }

            // дни рождения на год вперёд - из всех календарей, даже скрытых в расписании
            val now = System.currentTimeMillis()
            val today = LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()
            birthdays = withContext(Dispatchers.IO) {
                repo.loadEvents(today - 86_400_000L, now + 367L * 86_400_000L, cals.map { it.id }.toSet(), birthdayIds)
                    .filter { it.isBirthday && it.dayRange(zone).first >= LocalDate.now(zone) }
                    .distinctBy { it.eventId }
                    .sortedBy { it.begin }
            }
            Notifier.reschedule(getApplication())
            CalendarWidget.refresh(getApplication())
        } catch (e: SecurityException) {
            message = "Нет доступа к календарю. Разрешите доступ в настройках приложения."
        } finally {
            loading = false
        }
    }

    private fun groupByDay(events: List<CalEvent>, from: LocalDate, to: LocalDate): Map<LocalDate, List<CalEvent>> {
        val map = HashMap<LocalDate, MutableList<CalEvent>>()
        for (e in events) {
            val (s, en) = e.dayRange(zone)
            var d = if (s.isBefore(from)) from else s
            val last = if (en.isAfter(to)) to else en
            while (!d.isAfter(last)) {
                map.getOrPut(d) { mutableListOf() } += e
                d = d.plusDays(1)
            }
        }
        return map.mapValues { (_, list) -> list.sortedWith(compareBy({ !it.allDay }, { it.begin })) }
    }

    /** Занятое время по дням (в минутах от полуночи) для слот-пикера. */
    suspend fun busyFor(startDate: LocalDate, days: Int): Map<LocalDate, List<IntRange>> =
        withContext(Dispatchers.IO) {
            val cals = calendars
            val visible = cals.filter { it.id !in hiddenIds && !it.isBirthdays }.map { it.id }.toSet()
            val from = startDate.atStartOfDay(zone).toInstant().toEpochMilli()
            val to = startDate.plusDays(days.toLong()).atStartOfDay(zone).toInstant().toEpochMilli()
            val events = try {
                repo.loadEvents(from, to, visible, emptySet())
            } catch (_: SecurityException) {
                emptyList()
            }
            val result = HashMap<LocalDate, MutableList<IntRange>>()
            for (e in events) {
                if (e.allDay || e.free || e.selfStatus == Attendees.ATTENDEE_STATUS_DECLINED) continue
                for (i in 0 until days) {
                    val day = startDate.plusDays(i.toLong())
                    val dayStart = day.atStartOfDay(zone).toInstant().toEpochMilli()
                    val dayEnd = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                    val s = maxOf(e.begin, dayStart)
                    val en = minOf(e.end, dayEnd)
                    if (en > s) {
                        val sm = ((s - dayStart) / 60_000L).toInt()
                        val em = ((en - dayStart) / 60_000L).toInt()
                        result.getOrPut(day) { mutableListOf() } += sm until em
                    }
                }
            }
            result
        }

    fun prevMonth() { month = month.minusMonths(1); reload() }
    fun nextMonth() { month = month.plusMonths(1); reload() }

    fun goToday() {
        selectedDate = LocalDate.now()
        month = YearMonth.now()
        reload()
    }

    fun select(date: LocalDate) {
        selectedDate = date
        val ym = YearMonth.from(date)
        if (ym != month) {
            month = ym
            reload()
        }
    }

    fun openDay(date: LocalDate) {
        select(date)
        tab = Tab.DAY
    }

    fun switchTab(t: Tab) {
        if (t == Tab.DAY) select(selectedDate)
        tab = t
    }

    fun setCalendarVisible(id: Long, visible: Boolean) {
        hiddenIds = if (visible) hiddenIds - id else hiddenIds + id
        prefs.edit().putStringSet("hidden", hiddenIds.map { it.toString() }.toSet()).apply()
        reload()
    }

    fun updateSettings(transform: (NotifySettings) -> NotifySettings) {
        val s = transform(settings)
        settings = s
        SettingsStore.save(getApplication(), s)
        Notifier.reschedule(getApplication())
    }

    fun syncNow() {
        repo.requestSync(calendars.map { it.account }.toSet())
        message = "Синхронизация с Google запущена"
        reload()
    }

    /** Календарь по умолчанию в форме: последний выбранный, иначе основной. */
    fun defaultCalendarId(): Long? {
        val w = writableCalendars
        val last = prefs.getLong("last_calendar", -1L)
        return w.firstOrNull { it.id == last }?.id
            ?: w.firstOrNull { it.isPrimary }?.id
            ?: w.firstOrNull()?.id
    }

    fun newMeeting(date: LocalDate = selectedDate, start: LocalTime? = null, durationMin: Int = 60) {
        if (writableCalendars.isEmpty()) {
            message = "Нет календарей Google, в которые можно записывать"
            return
        }
        editor = EditorRequest(EditorMode.MEETING, date, start, durationMin)
    }

    fun newBirthday() {
        if (writableCalendars.isEmpty()) {
            message = "Нет календарей Google, в которые можно записывать"
            return
        }
        editor = EditorRequest(EditorMode.BIRTHDAY, LocalDate.now())
    }

    fun createEvent(e: NewEvent, openDate: LocalDate) {
        viewModelScope.launch {
            val cal = calendarById(e.calendarId)
            try {
                withContext(Dispatchers.IO) { repo.insertEvent(e) }
                afterWrite(e.calendarId, cal)
                message = "Встреча добавлена в «${cal?.name ?: "календарь"}» и отправляется в Google"
                editor = null
                openDay(openDate)
                doReload()
            } catch (ex: Exception) {
                message = "Не удалось создать встречу: ${ex.message}"
            }
        }
    }

    fun createBirthday(calendarId: Long, name: String, date: LocalDate, withYear: Boolean) {
        viewModelScope.launch {
            val cal = calendarById(calendarId)
            try {
                withContext(Dispatchers.IO) { repo.insertBirthday(calendarId, name, date, withYear) }
                afterWrite(calendarId, cal)
                message = "День рождения добавлен в «${cal?.name ?: "календарь"}»"
                editor = null
                tab = Tab.BIRTHDAYS
                doReload()
            } catch (ex: Exception) {
                message = "Не удалось добавить день рождения: ${ex.message}"
            }
        }
    }

    private fun afterWrite(calendarId: Long, cal: GCalendar?) {
        prefs.edit().putLong("last_calendar", calendarId).apply()
        cal?.let { repo.requestSync(setOf(it.account)) }
    }

    fun deleteEvent(e: CalEvent) {
        viewModelScope.launch {
            val cal = calendarById(e.calendarId)
            try {
                withContext(Dispatchers.IO) { repo.deleteEvent(e.eventId) }
                cal?.let { repo.requestSync(setOf(it.account)) }
                message = "Событие удалено"
                doReload()
            } catch (ex: Exception) {
                message = "Не удалось удалить: ${ex.message}"
            }
        }
    }

    fun declineEvent(e: CalEvent) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    repo.declineEvent(e.eventId, calendars.ownEmails())
                } catch (_: Exception) {
                    false
                }
            }
            if (ok) {
                repo.requestSync(calendars.map { it.account }.toSet())
                message = "Вы отклонили встречу, организатор получит ответ"
                doReload()
            } else {
                message = "Не удалось отклонить: вы не в списке гостей"
            }
        }
    }

    /** Можно ли отклонить: вы гость (не организатор) и ещё не отказались. */
    fun canDecline(e: CalEvent): Boolean {
        val own = calendars.ownEmails()
        return !e.allDay && guests.containsKey(e.eventId) &&
            (e.organizer?.lowercase() ?: "") !in own &&
            e.selfStatus != Attendees.ATTENDEE_STATUS_DECLINED &&
            calendarById(e.calendarId)?.writable == true
    }

    fun isPast(e: CalEvent): Boolean = e.end < Instant.now().toEpochMilli()

    private fun readHidden(): Set<Long> =
        prefs.getStringSet("hidden", emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()

    override fun onCleared() {
        observer?.let { getApplication<Application>().contentResolver.unregisterContentObserver(it) }
        observer = null
    }
}
