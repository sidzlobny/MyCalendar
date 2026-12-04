package ru.mycalendar.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.mycalendar.app.R
import ru.mycalendar.app.ui.theme.Ui
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle

@Composable
fun MonthScreen(vm: CalendarViewModel) {
    val c = Ui.c
    val month = vm.month
    val today = LocalDate.now()
    val start = gridStart(month)
    var drag by remember { mutableFloatStateOf(0f) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 120.dp)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 16.dp, top = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ScreenTitle(
                month.month.getDisplayName(TextStyle.FULL_STANDALONE, RU).capitalizeRu(),
                subtitle = month.year.toString(),
                modifier = Modifier.weight(1f),
            )
            CircleIconButton(R.drawable.ic_chevron_left, onClick = vm::prevMonth, dark = false, size = 48.dp, contentDescription = "Предыдущий месяц")
            Spacer(Modifier.width(8.dp))
            CircleIconButton(R.drawable.ic_chevron_right, onClick = vm::nextMonth, dark = false, size = 48.dp, contentDescription = "Следующий месяц")
            Spacer(Modifier.width(8.dp))
            CircleIconButton(R.drawable.ic_calendar, onClick = vm::goToday, dark = true, size = 48.dp, contentDescription = "Сегодня")
        }

        Column(
            Modifier
                .padding(16.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(c.card)
                .pointerInput(month) {
                    detectHorizontalDragGestures(
                        onDragStart = { drag = 0f },
                        onDragEnd = { if (drag > 120f) vm.prevMonth() else if (drag < -120f) vm.nextMonth() },
                        onHorizontalDrag = { _, d -> drag += d },
                    )
                }
                .padding(horizontal = 8.dp, vertical = 12.dp),
        ) {
            Row(Modifier.padding(bottom = 6.dp)) {
                WEEKDAYS.forEach {
                    Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 13.sp, color = c.muted)
                }
            }
            for (week in 0 until 6) {
                Row {
                    for (d in 0 until 7) {
                        val date = start.plusDays((week * 7 + d).toLong())
                        val events = vm.eventsByDay[date].orEmpty()
                        val inMonth = YearMonth.from(date) == month
                        val selected = date == vm.selectedDate
                        Column(
                            Modifier
                                .weight(1f)
                                .height(56.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { vm.openDay(date) }
                                .padding(top = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) c.ink else Color.Transparent)
                                    .then(if (date == today && !selected) Modifier.border(1.5.dp, c.ink, CircleShape) else Modifier),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    date.dayOfMonth.toString(),
                                    fontSize = 15.sp,
                                    fontWeight = if (selected || date == today) FontWeight.SemiBold else FontWeight.Normal,
                                    color = when {
                                        selected -> c.onInk
                                        !inMonth -> c.muted.copy(alpha = 0.5f)
                                        else -> c.text
                                    },
                                )
                            }
                            Row(
                                Modifier.padding(top = 3.dp),
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                if (events.any { it.isBirthday }) ColorDot(c.salmon, 5.dp)
                                events.filter { !it.isBirthday }.distinctBy { it.calendarId }.take(3).forEach {
                                    ColorDot(Color(it.color), 5.dp)
                                }
                            }
                        }
                    }
                }
            }
        }

        val monthEvents = vm.eventsByDay.filterKeys { YearMonth.from(it) == month }.values.flatten().distinctBy { it.eventId to it.begin }
        val birthdaysCount = monthEvents.count { it.isBirthday }
        SectionCard(Modifier.padding(horizontal = 16.dp)) {
            Text(
                "В этом месяце: ${plural(monthEvents.size - birthdaysCount, "событие", "события", "событий")}" +
                    if (birthdaysCount > 0) ", ${plural(birthdaysCount, "день рождения", "дня рождения", "дней рождения")}" else "",
                color = c.text, fontSize = 15.sp,
            )
            Text("Нажмите на день, чтобы открыть расписание. Листайте месяцы свайпом.", color = c.muted, fontSize = 13.sp)
        }
    }
}
