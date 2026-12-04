@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package ru.mycalendar.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ru.mycalendar.app.R
import ru.mycalendar.app.data.GCalendar
import ru.mycalendar.app.data.NewEvent
import ru.mycalendar.app.ui.theme.Ui
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

private enum class Picker { START_DATE, START_TIME, END_DATE, END_TIME, BIRTH_DATE }

private val REMINDERS: List<Pair<Int?, String>> = listOf(
    null to "Без",
    0 to "В начале",
    10 to "10 мин",
    15 to "15 мин",
    30 to "30 мин",
    60 to "1 ч",
    1440 to "1 день",
)

private val EMAIL_SPLIT = Regex("[,;\\s]+")

@Composable
fun EventEditorDialog(vm: CalendarViewModel, request: EditorRequest) {
    val c = Ui.c
    val zone = remember { ZoneId.systemDefault() }
    val calendars = vm.writableCalendars

    var mode by remember { mutableStateOf(request.mode) }
    var error by remember { mutableStateOf<String?>(null) }
    var picker by remember { mutableStateOf<Picker?>(null) }
    var calendarId by remember { mutableStateOf(vm.defaultCalendarId()) }

    // встреча
    val initialStart = remember {
        val now = LocalDateTime.now()
        when {
            request.startTime != null -> request.date.atTime(request.startTime)
            request.date == now.toLocalDate() -> now.truncatedTo(ChronoUnit.HOURS).plusHours(1)
            else -> request.date.atTime(10, 0)
        }
    }
    var title by remember { mutableStateOf("") }
    var allDay by remember { mutableStateOf(false) }
    var start by remember { mutableStateOf(initialStart) }
    var end by remember { mutableStateOf(initialStart.plusMinutes(request.durationMin.toLong())) }
    var location by remember { mutableStateOf("") }
    var guests by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    val defaultReminder = vm.settings.defaultLeadMin.takeIf { m -> REMINDERS.any { it.first == m } } ?: 10
    var reminder by remember { mutableStateOf<Int?>(defaultReminder) }
    var railStart by remember { mutableStateOf(initialStart.toLocalDate()) }
    var busy by remember { mutableStateOf(emptyMap<LocalDate, List<IntRange>>()) }

    // день рождения
    var personName by remember { mutableStateOf("") }
    var birthDate by remember { mutableStateOf(LocalDate.now()) }
    var withYear by remember { mutableStateOf(false) }

    LaunchedEffect(railStart) { busy = vm.busyFor(railStart, RAIL_DAYS) }

    val durationMin = Duration.between(start, end).toMinutes().toInt().coerceAtLeast(15)

    fun setStart(newStart: LocalDateTime) {
        val d = Duration.between(start, end)
        start = newStart
        end = newStart.plus(d)
        val day = newStart.toLocalDate()
        if (day.isBefore(railStart) || day.isAfter(railStart.plusDays((RAIL_DAYS - 1).toLong()))) railStart = day
    }

    fun save() {
        val calId = calendarId ?: run { error = "Выберите календарь"; return }
        if (mode == EditorMode.BIRTHDAY) {
            val name = personName.trim()
            if (name.isEmpty()) { error = "Укажите имя"; return }
            vm.createBirthday(calId, name, birthDate, withYear)
            return
        }
        val tokens = guests.split(EMAIL_SPLIT).map { it.trim() }.filter { it.isNotEmpty() }
        if (tokens.any { !it.contains('@') }) { error = "Проверьте адреса гостей: нужен email"; return }
        val event = if (allDay) {
            val sd = start.toLocalDate()
            val ed = end.toLocalDate()
            if (ed.isBefore(sd)) { error = "Дата окончания раньше даты начала"; return }
            NewEvent(
                calendarId = calId, title = title.trim().ifEmpty { "Встреча" }, description = description.trim(),
                location = location.trim(),
                start = sd.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
                end = ed.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
                allDay = true, timeZone = "UTC", guests = tokens, reminderMinutes = reminder,
            )
        } else {
            if (!end.isAfter(start)) { error = "Окончание должно быть позже начала"; return }
            NewEvent(
                calendarId = calId, title = title.trim().ifEmpty { "Встреча" }, description = description.trim(),
                location = location.trim(),
                start = start.atZone(zone).toInstant().toEpochMilli(),
                end = end.atZone(zone).toInstant().toEpochMilli(),
                allDay = false, timeZone = zone.id, guests = tokens, reminderMinutes = reminder,
            )
        }
        error = null
        vm.createEvent(event, start.toLocalDate())
    }

    Dialog(
        onDismissRequest = { vm.editor = null },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = c.bg) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircleIconButton(R.drawable.ic_close, onClick = { vm.editor = null }, dark = false, size = 48.dp, contentDescription = "Закрыть")
                    Text(
                        if (mode == EditorMode.MEETING) "Новая встреча" else "День рождения",
                        modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                        fontSize = 20.sp, fontWeight = FontWeight.Medium, color = c.text,
                    )
                    PillButton("Сохранить", onClick = { save() }, dark = true)
                }

                Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ModeToggle(mode) { mode = it; error = null }

                    if (mode == EditorMode.MEETING) {
                        SectionCard {
                            PlainField(title, { title = it }, "Название встречи", fontSize = 20.sp)
                        }
                        SectionCard(title = "Календарь Google") {
                            CalendarChips(calendars, calendarId) { calendarId = it }
                        }
                        SectionCard(title = "Когда") {
                            SwitchRow("Весь день", allDay, { allDay = it })
                            if (!allDay) {
                                SlotPicker(
                                    railStart = railStart,
                                    onRailShift = { railStart = railStart.plusDays(it.toLong()) },
                                    busy = busy,
                                    selectedDate = start.toLocalDate(),
                                    startMin = start.hour * 60 + start.minute,
                                    durationMin = durationMin,
                                    onDuration = { d -> end = start.plusMinutes(d.toLong()) },
                                    onPlace = { day, min -> setStart(day.atStartOfDay().plusMinutes(min.toLong())) },
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PickerField("Начало", start.toLocalDate().format(shortDateFormat), Modifier.weight(1.6f)) { picker = Picker.START_DATE }
                                if (!allDay) PickerField("Время", start.format(timeFormat), Modifier.weight(1f)) { picker = Picker.START_TIME }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PickerField("Окончание", end.toLocalDate().format(shortDateFormat), Modifier.weight(1.6f)) { picker = Picker.END_DATE }
                                if (!allDay) PickerField("Время", end.format(timeFormat), Modifier.weight(1f)) { picker = Picker.END_TIME }
                            }
                        }
                        SectionCard(title = "Детали") {
                            BoxedField(location, { location = it }, "Место или ссылка на звонок")
                            BoxedField(guests, { guests = it }, "Гости: email через запятую", keyboard = KeyboardType.Email)
                            BoxedField(description, { description = it }, "Описание", singleLine = false)
                        }
                        SectionCard(title = "Напоминание") {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                REMINDERS.forEach { (m, label) ->
                                    SlotChip(label, selected = reminder == m, onClick = { reminder = m })
                                }
                            }
                            Text(
                                "Сохраняется в Google. Уведомление с кнопками «Отложить» и «Закрыть» пришлёт это приложение.",
                                fontSize = 12.5.sp, color = c.muted,
                            )
                        }
                    } else {
                        SectionCard {
                            PlainField(personName, { personName = it }, "Имя", fontSize = 20.sp)
                        }
                        SectionCard(title = "Дата") {
                            PickerField(
                                "День рождения",
                                if (withYear) birthDate.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", RU))
                                else birthDate.format(dayMonthFormat),
                                Modifier.fillMaxWidth(),
                            ) { picker = Picker.BIRTH_DATE }
                            SwitchRow("Знаю год рождения", withYear, { withYear = it }, subtitle = "Покажем, сколько исполняется")
                        }
                        SectionCard(title = "Календарь Google") {
                            CalendarChips(calendars, calendarId) { calendarId = it }
                        }
                        Text(
                            "В выбранный календарь добавится ежегодное событие «🎂 Имя» на весь день. " +
                                "Когда напоминать, настраивается в разделе «Настройки».",
                            fontSize = 13.sp, color = c.muted, modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                    error?.let { Text(it, color = c.salmon, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 4.dp)) }
                }
            }
        }
    }

    when (picker) {
        Picker.START_DATE -> DatePickerModal(start.toLocalDate(), { picker = null }) { d -> setStart(d.atTime(start.toLocalTime())) }
        Picker.END_DATE -> DatePickerModal(end.toLocalDate(), { picker = null }) { d -> end = d.atTime(end.toLocalTime()) }
        Picker.START_TIME -> TimePickerModal(start.toLocalTime(), { picker = null }) { t -> setStart(start.toLocalDate().atTime(t)) }
        Picker.END_TIME -> TimePickerModal(end.toLocalTime(), { picker = null }) { t -> end = end.toLocalDate().atTime(t) }
        Picker.BIRTH_DATE -> DatePickerModal(birthDate, { picker = null }) { d -> birthDate = d }
        null -> Unit
    }
}

@Composable
private fun ModeToggle(mode: EditorMode, onChange: (EditorMode) -> Unit) {
    val c = Ui.c
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(c.card)
            .padding(4.dp)
    ) {
        listOf(EditorMode.MEETING to "Встреча", EditorMode.BIRTHDAY to "День рождения").forEach { (m, label) ->
            val sel = m == mode
            Box(
                Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(if (sel) c.ink else Color.Transparent)
                    .clickable { onChange(m) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = if (sel) c.onInk else c.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun CalendarChips(calendars: List<GCalendar>, selectedId: Long?, onSelect: (Long) -> Unit) {
    val c = Ui.c
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        calendars.forEach { cal ->
            val sel = cal.id == selectedId
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (sel) c.ink else c.chip)
                    .clickable { onSelect(cal.id) }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ColorDot(Color(cal.color), 9.dp)
                Spacer(Modifier.width(8.dp))
                Text(cal.name, color = if (sel) c.onInk else c.text, fontSize = 14.sp, maxLines = 1)
            }
        }
    }
    val selected = calendars.firstOrNull { it.id == selectedId }
    if (selected != null) Text(selected.account, fontSize = 12.5.sp, color = c.muted)
}

@Composable
private fun PlainField(value: String, onChange: (String) -> Unit, placeholder: String, fontSize: TextUnit = 16.sp) {
    val c = Ui.c
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = TextStyle(color = c.text, fontSize = fontSize, fontWeight = FontWeight.Medium),
        cursorBrush = SolidColor(c.ink),
        modifier = Modifier.fillMaxWidth(),
        decorationBox = { inner ->
            Box {
                if (value.isEmpty()) Text(placeholder, color = c.muted, fontSize = fontSize, fontWeight = FontWeight.Medium)
                inner()
            }
        },
    )
}

@Composable
private fun BoxedField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    singleLine: Boolean = true,
    keyboard: KeyboardType = KeyboardType.Text,
) {
    val c = Ui.c
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 3,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        textStyle = TextStyle(color = c.text, fontSize = 15.sp),
        cursorBrush = SolidColor(c.ink),
        modifier = Modifier.fillMaxWidth(),
        decorationBox = { inner ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(c.chip)
                    .padding(horizontal = 14.dp, vertical = 13.dp)
            ) {
                if (value.isEmpty()) Text(placeholder, color = c.muted, fontSize = 15.sp)
                inner()
            }
        },
    )
}

@Composable
private fun PickerField(label: String, value: String, modifier: Modifier, onClick: () -> Unit) {
    val c = Ui.c
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(c.chip)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp)
    ) {
        Text(label, fontSize = 12.sp, color = c.muted)
        Text(value, fontSize = 15.sp, color = c.text, maxLines = 1)
    }
}

@Composable
private fun DatePickerModal(initial: LocalDate, onDismiss: () -> Unit, onPick: (LocalDate) -> Unit) {
    val c = Ui.c
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let {
                    onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())
                }
                onDismiss()
            }) { Text("Готово", color = c.text, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена", color = c.text) } },
    ) {
        DatePicker(state = state)
    }
}

@Composable
private fun TimePickerModal(initial: LocalTime, onDismiss: () -> Unit, onPick: (LocalTime) -> Unit) {
    val c = Ui.c
    val state = rememberTimePickerState(initialHour = initial.hour, initialMinute = initial.minute, is24Hour = true)
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(28.dp), color = c.card) {
            Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "Выберите время",
                    fontSize = 15.sp, color = c.muted,
                    modifier = Modifier
                        .align(Alignment.Start)
                        .padding(bottom = 16.dp),
                )
                TimePicker(state = state)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Отмена", color = c.text) }
                    TextButton(onClick = {
                        onPick(LocalTime.of(state.hour, state.minute))
                        onDismiss()
                    }) { Text("Готово", color = c.text, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }
}
