package ru.mycalendar.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import ru.mycalendar.app.ui.theme.Ui
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

@Composable
fun BirthdaysScreen(vm: CalendarViewModel, onOpenEvent: (CalEvent) -> Unit) {
    val c = Ui.c
    val zone = remember { ZoneId.systemDefault() }
    val today = LocalDate.now(zone)
    val grouped = remember(vm.birthdays) {
        vm.birthdays.groupBy { YearMonth.from(it.dayRange(zone).first) }.toSortedMap()
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 16.dp, top = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ScreenTitle(
                "Дни рождения",
                subtitle = if (vm.birthdays.isEmpty()) "на год вперёд" else plural(vm.birthdays.size, "человек", "человека", "человек") + " за год",
                modifier = Modifier.weight(1f),
            )
            CircleIconButton(R.drawable.ic_plus, onClick = vm::newBirthday, contentDescription = "Добавить день рождения")
        }

        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (vm.birthdays.isEmpty()) {
                item {
                    SectionCard {
                        Text("Пока пусто", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = c.text)
                        Text(
                            "Здесь появятся дни рождения из календаря Google «Дни рождения» (он берёт даты из ваших " +
                                "контактов Google) и те, что вы добавите сами кнопкой «+».",
                            fontSize = 14.sp, color = c.muted,
                        )
                    }
                }
            }
            grouped.forEach { (ym, list) ->
                item {
                    Text(
                        monthTitle(ym),
                        fontSize = 14.sp, color = c.muted, fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(start = 4.dp, top = 8.dp),
                    )
                }
                items(list) { e -> BirthdayCard(e, today, zone) { onOpenEvent(e) } }
            }
        }
    }
}

@Composable
private fun BirthdayCard(e: CalEvent, today: LocalDate, zone: ZoneId, onClick: () -> Unit) {
    val c = Ui.c
    val day = e.dayRange(zone).first
    val days = ChronoUnit.DAYS.between(today, day).toInt()
    val whenText = when (days) {
        0 -> "сегодня"
        1 -> "завтра"
        else -> "через " + plural(days, "день", "дня", "дней")
    }
    val age = e.birthYear?.let { day.year - it }

    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(c.card)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(if (days == 0) c.salmon else c.iconBg),
            contentAlignment = Alignment.Center,
        ) { AppIcon(R.drawable.ic_cake, tint = if (days == 0) c.onSalmon else c.text, size = 21.dp) }
        Column(
            Modifier
                .weight(1f)
                .padding(start = 12.dp)
        ) {
            Text(e.cleanTitle, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${day.format(dayMonthFormat)} · $whenText", fontSize = 13.5.sp, color = c.muted, maxLines = 1)
        }
        when {
            days == 0 -> StatusChip("Сегодня", ChipStyle.SALMON)
            age != null && age > 0 -> StatusChip(plural(age, "год", "года", "лет"), ChipStyle.LIGHT)
            days == 1 -> StatusChip("Завтра", ChipStyle.DARK)
        }
    }
}
