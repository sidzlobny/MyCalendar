package ru.mycalendar.app.ui

import ru.mycalendar.app.data.CalEvent
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

val RU: Locale = Locale("ru")

val WEEKDAYS = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")
private val MONTHS_SHORT = listOf("Янв", "Фев", "Мар", "Апр", "Май", "Июн", "Июл", "Авг", "Сен", "Окт", "Ноя", "Дек")

val dayHeaderFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, d MMMM", RU)
val dayMonthFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM", RU)
val shortDateFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("EE, d MMM yyyy", RU)
val dayTimeFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM, H:mm", RU)
val timeFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("H:mm")

fun String.capitalizeRu(): String = replaceFirstChar { it.titlecase(RU) }

fun weekdayShort(d: LocalDate): String = WEEKDAYS[d.dayOfWeek.value - 1]

/** Первый день сетки месяца (понедельник). */
fun gridStart(month: YearMonth): LocalDate {
    val first = month.atDay(1)
    return first.minusDays((first.dayOfWeek.value - 1).toLong())
}

fun monthTitle(m: YearMonth): String =
    m.month.getDisplayName(TextStyle.FULL_STANDALONE, RU).capitalizeRu() + " " + m.year

fun monthShort(m: YearMonth): String = MONTHS_SHORT[m.monthValue - 1] + " " + m.year

fun plural(n: Int, one: String, few: String, many: String): String {
    val n100 = n % 100
    val n10 = n % 10
    val word = when {
        n100 in 11..14 -> many
        n10 == 1 -> one
        n10 in 2..4 -> few
        else -> many
    }
    return "$n $word"
}

/** "15 мин", "1 ч", "1 ч 30 мин", "2 дн." */
fun durationText(minutes: Int): String = when {
    minutes < 60 -> "$minutes мин"
    minutes % 1440 == 0 -> "${minutes / 1440} дн."
    minutes % 60 == 0 -> "${minutes / 60} ч"
    else -> "${minutes / 60} ч ${minutes % 60} мин"
}

/** Дни (включительно), на которые приходится событие. */
fun CalEvent.dayRange(zone: ZoneId): Pair<LocalDate, LocalDate> =
    if (allDay) {
        // события "на весь день" хранятся в UTC, конец - начало следующего дня
        val s = Instant.ofEpochMilli(begin).atZone(ZoneOffset.UTC).toLocalDate()
        val e = Instant.ofEpochMilli(end).atZone(ZoneOffset.UTC).toLocalDate().minusDays(1)
        s to maxOf(s, e)
    } else {
        val s = Instant.ofEpochMilli(begin).atZone(zone).toLocalDate()
        val e = Instant.ofEpochMilli(maxOf(begin, end - 1)).atZone(zone).toLocalDate()
        s to e
    }

fun CalEvent.timeLabel(zone: ZoneId): String {
    if (allDay) return "Весь день"
    val s = Instant.ofEpochMilli(begin).atZone(zone)
    val e = Instant.ofEpochMilli(end).atZone(zone)
    return if (s.toLocalDate() == e.toLocalDate()) {
        "${s.format(timeFormat)} - ${e.format(timeFormat)}"
    } else {
        "${s.format(dayTimeFormat)} - ${e.format(dayTimeFormat)}"
    }
}

fun CalEvent.fullTimeLabel(zone: ZoneId): String {
    val (s, e) = dayRange(zone)
    if (allDay) {
        return if (s == e) "${s.format(dayHeaderFormat).capitalizeRu()}, весь день"
        else "${s.format(dayHeaderFormat).capitalizeRu()} - ${e.format(dayHeaderFormat)}, весь день"
    }
    val bs = Instant.ofEpochMilli(begin).atZone(zone)
    val be = Instant.ofEpochMilli(end).atZone(zone)
    return if (bs.toLocalDate() == be.toLocalDate()) {
        "${bs.format(dayHeaderFormat).capitalizeRu()}, ${bs.format(timeFormat)} - ${be.format(timeFormat)}"
    } else {
        "${bs.format(dayTimeFormat)} - ${be.format(dayTimeFormat)}"
    }
}
