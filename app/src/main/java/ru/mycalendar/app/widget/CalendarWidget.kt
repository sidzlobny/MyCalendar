package ru.mycalendar.app.widget

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CalendarContract.Attendees
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.mycalendar.app.MainActivity
import ru.mycalendar.app.R
import ru.mycalendar.app.data.CalendarRepository
import ru.mycalendar.app.data.ownEmails
import ru.mycalendar.app.notify.EXTRA_EPOCH_DAY
import ru.mycalendar.app.ui.dayMonthFormat
import ru.mycalendar.app.ui.dayRange
import ru.mycalendar.app.ui.dayTitle
import ru.mycalendar.app.ui.plural
import ru.mycalendar.app.ui.timeFormat
import ru.mycalendar.app.ui.weekdayShort
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

const val EXTRA_NEW_EVENT = "new_event"

/* ---------- палитра виджета (день / ночь), как в приложении ---------- */
private val TEXT = ColorProvider(day = Color(0xFF141414), night = Color(0xFFF2EFE9))
private val MUTED = ColorProvider(day = Color(0xFF8F8B84), night = Color(0xFF9A968F))
private val ON_INK = ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFF141414))
private val INK_SOFT = ColorProvider(day = Color(0xFF9C9A95), night = Color(0xFF6E6B66))
private val ACCENT = ColorProvider(day = Color(0xFFF2E38A), night = Color(0xFF8A6D00))
private val ON_SALMON = ColorProvider(day = Color(0xFF2A140C), night = Color(0xFF2A140C))

/* ---------- данные ---------- */
private data class WDay(val date: LocalDate, val count: Int)

private data class WEvent(
    val key: String,
    val title: String,
    val top: String,
    val bottom: String,
    val subtitle: String,
    val chip: String?,
    val salmon: Boolean,
    val icon: Int,
    val epochDay: Long,
)

private data class WData(
    val hasPermission: Boolean,
    val hasCalendars: Boolean,
    val today: LocalDate,
    val days: List<WDay>,
    val events: List<WEvent>,
)

private fun loadData(context: Context): WData {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
        return WData(false, false, today, emptyList(), emptyList())
    }
    val repo = CalendarRepository(context)
    val calendars = repo.loadCalendars()
    if (calendars.isEmpty()) return WData(true, false, today, emptyList(), emptyList())

    val hidden = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        .getStringSet("hidden", emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()
    val visible = calendars.filter { it.id !in hidden }.map { it.id }.toSet()
    val birthdayIds = calendars.filter { it.isBirthdays }.map { it.id }.toSet()
    val calendarNames = calendars.associate { it.id to it.name }

    val now = System.currentTimeMillis()
    val from = today.atStartOfDay(zone).toInstant().toEpochMilli() - 86_400_000L
    val to = today.plusDays(8).atStartOfDay(zone).toInstant().toEpochMilli()
    val events = repo.loadEvents(from, to, visible, birthdayIds)
    val guests = repo.loadGuests(events.filter { !it.allDay }.map { it.eventId }, calendars.ownEmails())

    val days = (0 until 5).map { i ->
        val d = today.plusDays(i.toLong())
        WDay(d, events.count { e -> val (s, en) = e.dayRange(zone); !d.isBefore(s) && !d.isAfter(en) })
    }

    val upcoming = events
        .filter { e -> if (e.allDay) e.dayRange(zone).second >= today else e.end > now }
        .filter { it.selfStatus != Attendees.ATTENDEE_STATUS_DECLINED }
        .sortedWith(compareBy({ it.dayRange(zone).first }, { !it.allDay }, { it.begin }))
        .take(12)
        .map { e ->
            val startDay = e.dayRange(zone).first.let { if (it.isBefore(today)) today else it }
            val dayWord = when (startDay) {
                today -> "сегодня"
                today.plusDays(1) -> "завтра"
                else -> weekdayShort(startDay).lowercase()
            }
            val begin = Instant.ofEpochMilli(e.begin).atZone(zone)
            val end = Instant.ofEpochMilli(e.end).atZone(zone)
            val top = when {
                e.allDay -> if (e.isBirthday) "ДР" else "Весь"
                begin.toLocalDate().isBefore(today) -> "до"
                else -> begin.format(timeFormat)
            }
            val bottom = when {
                startDay != today -> dayWord
                e.allDay -> "день"
                else -> end.format(timeFormat)
            }
            val guest = guests[e.eventId]
            val subtitle = when {
                e.isBirthday -> "День рождения" + if (startDay != today) " · " + startDay.format(dayMonthFormat) else ""
                else -> listOfNotNull(e.location, calendarNames[e.calendarId]).firstOrNull().orEmpty()
            }
            val chip = when {
                e.isBirthday -> if (startDay == today) "Сегодня" else null
                guest != null && e.selfStatus == Attendees.ATTENDEE_STATUS_INVITED -> "Ждёт ответа"
                guest != null -> plural(guest.count, "гость", "гостя", "гостей")
                else -> null
            }
            WEvent(
                key = "${e.eventId}_${e.begin}",
                title = e.cleanTitle,
                top = top,
                bottom = bottom,
                subtitle = subtitle,
                chip = chip,
                salmon = e.isBirthday,
                icon = when {
                    e.isBirthday -> R.drawable.ic_cake
                    e.isOnline -> R.drawable.ic_video
                    guest != null -> R.drawable.ic_users
                    else -> R.drawable.ic_user
                },
                epochDay = startDay.toEpochDay(),
            )
        }
    return WData(true, true, today, days, upcoming)
}

/* ---------- виджет ---------- */
class CalendarWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = withContext(Dispatchers.IO) {
            try {
                loadData(context)
            } catch (_: Exception) {
                WData(true, true, LocalDate.now(), emptyList(), emptyList())
            }
        }
        provideContent { WidgetContent(data) }
    }

    companion object {
        /** Обновить все виджеты на рабочем столе. */
        suspend fun refresh(context: Context) {
            try {
                CalendarWidget().updateAll(context)
            } catch (_: Exception) {
            }
        }

        /** Попросить лаунчер добавить виджет на рабочий стол. */
        fun requestPin(context: Context): Boolean {
            val manager = AppWidgetManager.getInstance(context)
            val provider = ComponentName(context, CalendarWidgetReceiver::class.java)
            return try {
                manager.isRequestPinAppWidgetSupported && manager.requestPinAppWidget(provider, null, null)
            } catch (_: Exception) {
                false
            }
        }
    }
}

class CalendarWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CalendarWidget()
}

/* ---------- разметка ---------- */
private fun openDayIntent(context: Context, epochDay: Long): Intent =
    Intent(context, MainActivity::class.java)
        .setData(Uri.parse("mycalendar://day/$epochDay"))
        .putExtra(EXTRA_EPOCH_DAY, epochDay)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

private fun newEventIntent(context: Context): Intent =
    Intent(context, MainActivity::class.java)
        .setData(Uri.parse("mycalendar://new"))
        .putExtra(EXTRA_NEW_EVENT, true)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

@Composable
private fun WidgetContent(data: WData) {
    val context = LocalContext.current
    val size = LocalSize.current
    val compact = size.height < 190.dp
    val wide = size.width >= 290.dp

    Column(
        GlanceModifier
            .fillMaxSize()
            .background(ImageProvider(R.drawable.widget_bg))
            .padding(14.dp)
    ) {
        Header(data.today, context)

        when {
            !data.hasPermission -> Message(
                "Нет доступа к календарю",
                "Откройте приложение и разрешите доступ.",
                openDayIntent(context, data.today.toEpochDay()),
            )
            !data.hasCalendars -> Message(
                "Подключите Google Календарь",
                "Откройте приложение и войдите в Google.",
                openDayIntent(context, data.today.toEpochDay()),
            )
            else -> {
                if (!compact && data.days.isNotEmpty()) {
                    Spacer(GlanceModifier.height(10.dp))
                    DayStrip(data.days, data.today, context)
                }
                Spacer(GlanceModifier.height(10.dp))
                if (data.events.isEmpty()) {
                    Message("Свободная неделя", "Ближайших событий нет. Нажмите «+», чтобы добавить.", newEventIntent(context))
                } else if (compact) {
                    EventRow(data.events.first(), wide, context)
                } else {
                    LazyColumn(GlanceModifier.fillMaxSize()) {
                        items(data.events) { e ->
                            Column(GlanceModifier.fillMaxWidth().padding(bottom = 6.dp)) {
                                EventRow(e, wide, context)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(today: LocalDate, context: Context) {
    Row(
        GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            GlanceModifier
                .defaultWeight()
                .clickable(actionStartActivity(openDayIntent(context, today.toEpochDay())))
        ) {
            Text(
                dayTitle(today),
                style = TextStyle(color = TEXT, fontSize = 22.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
            Text(
                today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", ru.mycalendar.app.ui.RU)),
                style = TextStyle(color = MUTED, fontSize = 12.sp),
                maxLines = 1,
            )
        }
        Box(
            GlanceModifier
                .size(40.dp)
                .background(ImageProvider(R.drawable.widget_circle_dark))
                .clickable(actionStartActivity(newEventIntent(context))),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_plus),
                contentDescription = "Новая встреча",
                colorFilter = ColorFilter.tint(ON_INK),
                modifier = GlanceModifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun DayStrip(days: List<WDay>, today: LocalDate, context: Context) {
    Row(GlanceModifier.fillMaxWidth()) {
        days.forEachIndexed { i, d ->
            val selected = d.date == today
            Column(
                GlanceModifier
                    .defaultWeight()
                    .height(64.dp)
                    .background(ImageProvider(if (selected) R.drawable.widget_pill_selected else R.drawable.widget_pill))
                    .padding(vertical = 6.dp)
                    .clickable(actionStartActivity(openDayIntent(context, d.date.toEpochDay()))),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(weekdayShort(d.date), style = TextStyle(color = if (selected) INK_SOFT else MUTED, fontSize = 11.sp))
                Text(
                    d.date.dayOfMonth.toString(),
                    style = TextStyle(color = if (selected) ON_INK else TEXT, fontSize = 17.sp, fontWeight = FontWeight.Medium),
                )
                Text(
                    if (d.count == 0) "-" else d.count.toString(),
                    style = TextStyle(color = if (selected) ACCENT else MUTED, fontSize = 10.sp),
                )
            }
            if (i < days.lastIndex) Spacer(GlanceModifier.width(6.dp))
        }
    }
}

@Composable
private fun EventRow(e: WEvent, wide: Boolean, context: Context) {
    Row(
        GlanceModifier
            .fillMaxWidth()
            .clickable(actionStartActivity(openDayIntent(context, e.epochDay))),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(GlanceModifier.width(46.dp)) {
            Text(e.top, style = TextStyle(color = TEXT, fontSize = 14.sp, fontWeight = FontWeight.Medium), maxLines = 1)
            Text(e.bottom, style = TextStyle(color = MUTED, fontSize = 11.sp), maxLines = 1)
        }
        Row(
            GlanceModifier
                .defaultWeight()
                .background(ImageProvider(R.drawable.widget_card))
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                GlanceModifier
                    .size(30.dp)
                    .background(ImageProvider(R.drawable.widget_icon_bg)),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(e.icon),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(TEXT),
                    modifier = GlanceModifier.size(16.dp),
                )
            }
            Column(GlanceModifier.defaultWeight().padding(start = 9.dp)) {
                Text(e.title, style = TextStyle(color = TEXT, fontSize = 14.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                if (e.subtitle.isNotEmpty()) {
                    Text(e.subtitle, style = TextStyle(color = MUTED, fontSize = 11.5.sp), maxLines = 1)
                }
            }
            if (wide && e.chip != null) {
                Box(
                    GlanceModifier
                        .background(ImageProvider(if (e.salmon) R.drawable.widget_chip_salmon else R.drawable.widget_chip))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(e.chip, style = TextStyle(color = if (e.salmon) ON_SALMON else TEXT, fontSize = 10.5.sp), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun Message(title: String, text: String, intent: Intent) {
    Column(
        GlanceModifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .background(ImageProvider(R.drawable.widget_card))
            .padding(14.dp)
            .clickable(actionStartActivity(intent))
    ) {
        Text(title, style = TextStyle(color = TEXT, fontSize = 15.sp, fontWeight = FontWeight.Medium))
        Text(text, style = TextStyle(color = MUTED, fontSize = 12.sp))
    }
}
