package ru.mycalendar.app.ui

import android.provider.CalendarContract.Attendees
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.mycalendar.app.R
import ru.mycalendar.app.data.CalEvent
import ru.mycalendar.app.data.GCalendar
import ru.mycalendar.app.data.GuestInfo
import ru.mycalendar.app.ui.theme.Ui
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId

private const val WORK_START = 9 * 60
private const val WORK_END = 19 * 60
private const val MIN_GAP = 60

private sealed interface TimelineItem {
    data class AllDay(val event: CalEvent) : TimelineItem
    data class Timed(val event: CalEvent) : TimelineItem
    data class Gap(val startMin: Int, val endMin: Int) : TimelineItem
}

/** Название дня для заголовка: Сегодня / Завтра / Вчера / день недели. */
fun dayTitle(date: LocalDate): String {
    val today = LocalDate.now()
    return when (date) {
        today -> "Сегодня"
        today.plusDays(1) -> "Завтра"
        today.minusDays(1) -> "Вчера"
        else -> date.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, RU).capitalizeRu()
    }
}

@Composable
fun DayScreen(vm: CalendarViewModel, onOpenEvent: (CalEvent) -> Unit) {
    val c = Ui.c
    val zone = remember { ZoneId.systemDefault() }
    val date = vm.selectedDate
    val events = vm.eventsByDay[date].orEmpty()
    val timeline = remember(events, date) { buildTimeline(events, date, zone) }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 16.dp, top = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val sub = date.format(dayMonthFormat) + if (date.year != LocalDate.now().year) " ${date.year}" else ""
            ScreenTitle(dayTitle(date), subtitle = sub, modifier = Modifier.weight(1f))
            PillButton(
                text = monthShort(YearMonth.from(date)),
                onClick = { vm.switchTab(Tab.MONTH) },
                icon = R.drawable.ic_calendar,
            )
            Spacer(Modifier.width(10.dp))
            CircleIconButton(R.drawable.ic_calendar_plus, onClick = { vm.newMeeting() }, contentDescription = "Новая встреча")
        }

        DayStrip(date = date, eventsByDay = vm.eventsByDay, onSelect = vm::select)

        if (vm.calendars.isEmpty() && !vm.loading) {
            Box(Modifier.padding(16.dp)) { ConnectGoogleCard() }
        } else if (timeline.isEmpty()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 28.dp),
            ) {
                Text("Событий нет", color = c.text, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                Text("Нажмите на кнопку с календарём, чтобы добавить встречу.", color = c.muted, fontSize = 14.sp)
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(timeline) { item ->
                    when (item) {
                        is TimelineItem.AllDay -> TimelineRow(top = "Весь", bottom = "день") {
                            EventCard(item.event, vm.calendarById(item.event.calendarId), null, false, zone) { onOpenEvent(item.event) }
                        }
                        is TimelineItem.Timed -> {
                            val e = item.event
                            val (top, bottom) = timeColumn(e, date, zone)
                            TimelineRow(top = top, bottom = bottom) {
                                EventCard(e, vm.calendarById(e.calendarId), vm.guests[e.eventId], vm.isPast(e), zone) { onOpenEvent(e) }
                            }
                        }
                        is TimelineItem.Gap -> TimelineRow(top = minLabel(item.startMin), bottom = minLabel(item.endMin), muted = true) {
                            GapCard(item.endMin - item.startMin) {
                                vm.newMeeting(date, LocalTime.of(item.startMin / 60, item.startMin % 60), minOf(60, item.endMin - item.startMin))
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun minLabel(m: Int): String = "${m / 60}:${(m % 60).toString().padStart(2, '0')}"

private fun minutesOnDay(e: CalEvent, date: LocalDate, zone: ZoneId): Pair<Int, Int> {
    val dayStart = date.atStartOfDay(zone).toInstant().toEpochMilli()
    val s = ((e.begin - dayStart) / 60_000L).toInt().coerceIn(0, 1440)
    val en = ((e.end - dayStart) / 60_000L).toInt().coerceIn(0, 1440)
    return s to en
}

private fun timeColumn(e: CalEvent, date: LocalDate, zone: ZoneId): Pair<String, String> {
    val s = Instant.ofEpochMilli(e.begin).atZone(zone)
    val en = Instant.ofEpochMilli(e.end).atZone(zone)
    val top = if (s.toLocalDate() == date) s.format(timeFormat) else "до"
    val bottom = if (en.toLocalDate() == date || s.toLocalDate() != date) en.format(timeFormat) else "дальше"
    return top to bottom
}

private fun buildTimeline(events: List<CalEvent>, date: LocalDate, zone: ZoneId): List<TimelineItem> {
    val items = mutableListOf<TimelineItem>()
    events.filter { it.allDay }.forEach { items += TimelineItem.AllDay(it) }
    val timed = events.filter { !it.allDay }.sortedBy { it.begin }
    val today = LocalDate.now(zone)
    val showGaps = !date.isBefore(today)
    var cursor = WORK_START
    if (date == today) {
        val now = LocalTime.now(zone)
        val nowMin = now.hour * 60 + now.minute
        cursor = maxOf(WORK_START, (nowMin + 29) / 30 * 30)
    }
    for (e in timed) {
        val (s, en) = minutesOnDay(e, date, zone)
        val gapEnd = minOf(s, WORK_END)
        if (showGaps && gapEnd - cursor >= MIN_GAP) items += TimelineItem.Gap(cursor, gapEnd)
        items += TimelineItem.Timed(e)
        cursor = maxOf(cursor, en)
    }
    if (showGaps && WORK_END - cursor >= MIN_GAP) items += TimelineItem.Gap(cursor, WORK_END)
    return items
}

@Composable
private fun DayStrip(date: LocalDate, eventsByDay: Map<LocalDate, List<CalEvent>>, onSelect: (LocalDate) -> Unit) {
    val ym = YearMonth.from(date)
    val days = remember(ym) { (1..ym.lengthOfMonth()).map { ym.atDay(it) } }
    val target = (date.dayOfMonth - 3).coerceAtLeast(0)
    val state = rememberLazyListState(initialFirstVisibleItemIndex = target)
    LaunchedEffect(date) { state.animateScrollToItem(target) }
    val today = LocalDate.now()

    LazyRow(
        state = state,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(top = 14.dp),
    ) {
        items(days) { d ->
            DayPill(d, d == date, d == today, eventsByDay[d]?.size ?: 0) { onSelect(d) }
        }
    }
}

@Composable
private fun DayPill(date: LocalDate, selected: Boolean, isToday: Boolean, count: Int, onClick: () -> Unit) {
    val c = Ui.c
    val shape = RoundedCornerShape(30.dp)
    Column(
        Modifier
            .width(62.dp)
            .height(92.dp)
            .clip(shape)
            .background(if (selected) c.ink else c.card)
            .then(if (isToday && !selected) Modifier.border(1.5.dp, c.ink, shape) else Modifier)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(weekdayShort(date), fontSize = 13.sp, color = if (selected) c.inkSoft else c.muted)
        Text(
            date.dayOfMonth.toString(),
            fontSize = 22.sp,
            fontWeight = FontWeight.Medium,
            color = if (selected) c.onInk else c.text,
        )
        Text(
            if (count == 0) "свободно" else plural(count, "событие", "события", "событий"),
            fontSize = 10.5.sp,
            maxLines = 1,
            color = if (selected) c.accentText else c.muted,
        )
    }
}

@Composable
private fun TimelineRow(top: String, bottom: String, muted: Boolean = false, content: @Composable () -> Unit) {
    val c = Ui.c
    Row(Modifier.fillMaxWidth()) {
        Column(
            Modifier
                .width(58.dp)
                .padding(top = 14.dp)
        ) {
            Text(top, fontSize = 18.sp, fontWeight = FontWeight.Medium, color = if (muted) c.muted else c.text, maxLines = 1)
            Text(bottom, fontSize = 13.sp, color = c.muted, maxLines = 1)
        }
        Box(Modifier.weight(1f)) { content() }
    }
}

@Composable
fun EventCard(
    e: CalEvent,
    calendar: GCalendar?,
    guest: GuestInfo?,
    past: Boolean,
    zone: ZoneId,
    onClick: () -> Unit,
) {
    val c = Ui.c
    val subtitle = when {
        e.isBirthday -> e.birthYear?.let { year ->
            val age = e.dayRange(zone).first.year - year
            "Исполняется ${plural(age, "год", "года", "лет")}"
        } ?: "День рождения"
        else -> listOfNotNull(if (e.allDay) null else e.timeLabel(zone), e.location).joinToString(" · ")
            .ifEmpty { calendar?.name.orEmpty() }
    }
    val icon = when {
        e.isBirthday -> R.drawable.ic_cake
        e.isOnline -> R.drawable.ic_video
        guest != null -> R.drawable.ic_users
        e.recurring -> R.drawable.ic_repeat
        else -> R.drawable.ic_user
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(c.card)
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(c.iconBg),
                contentAlignment = Alignment.Center,
            ) { AppIcon(icon, tint = c.text, size = 21.dp) }
            Column(
                Modifier
                    .weight(1f)
                    .padding(start = 12.dp)
            ) {
                Text(
                    if (e.isBirthday) e.cleanTitle else e.title,
                    fontSize = 16.sp, fontWeight = FontWeight.Medium, color = c.text,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotEmpty()) {
                    Text(subtitle, fontSize = 13.5.sp, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            calendar?.let { ColorDot(androidx.compose.ui.graphics.Color(it.color), 9.dp) }
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically) {
            EventStatusChip(e, guest, past)
            Spacer(Modifier.weight(1f))
            if (guest != null) {
                InitialsAvatar(guest.firstName)
                Spacer(Modifier.width(6.dp))
                Text(
                    guest.firstName.substringBefore(' ') + if (guest.count > 1) " +${guest.count - 1}" else "",
                    fontSize = 14.sp, color = c.muted, maxLines = 1,
                )
            } else if (calendar != null) {
                Text(calendar.name, fontSize = 14.sp, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
fun EventStatusChip(e: CalEvent, guest: GuestInfo?, past: Boolean) {
    val c = Ui.c
    when {
        e.isBirthday -> StatusChip("День рождения", ChipStyle.SALMON)
        e.selfStatus == Attendees.ATTENDEE_STATUS_DECLINED -> StatusChip("Отклонено", ChipStyle.SALMON)
        past -> StatusChip("Завершено", ChipStyle.DARK)
        guest != null && e.selfStatus == Attendees.ATTENDEE_STATUS_ACCEPTED -> StatusChip("Подтверждено", ChipStyle.LIGHT, c.green)
        guest != null && e.selfStatus == Attendees.ATTENDEE_STATUS_TENTATIVE -> StatusChip("Возможно", ChipStyle.LIGHT, c.grayDot)
        guest != null && e.selfStatus == Attendees.ATTENDEE_STATUS_INVITED -> StatusChip("Ждёт ответа", ChipStyle.LIGHT, c.salmon)
        e.allDay -> StatusChip("Весь день", ChipStyle.LIGHT, c.grayDot)
        else -> StatusChip("Запланировано", ChipStyle.LIGHT, c.grayDot)
    }
}

@Composable
private fun GapCard(minutes: Int, onClick: () -> Unit) {
    val c = Ui.c
    Row(
        Modifier
            .fillMaxWidth()
            .height(60.dp)
            .dashedBorder(c.dashed)
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(R.drawable.ic_plus, tint = c.muted, size = 18.dp)
        Spacer(Modifier.width(10.dp))
        Text("Свободно ${durationText(minutes)}, добавить встречу", fontSize = 15.sp, color = c.muted, maxLines = 1,
            overflow = TextOverflow.Ellipsis)
    }
}
