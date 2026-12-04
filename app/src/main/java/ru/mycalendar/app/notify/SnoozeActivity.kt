@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package ru.mycalendar.app.notify

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import ru.mycalendar.app.ui.SlotChip
import ru.mycalendar.app.ui.theme.AppTheme
import ru.mycalendar.app.ui.theme.Ui
import ru.mycalendar.app.ui.timeFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** Окно "Напомнить снова": открывается кнопкой "Отложить" в уведомлении. */
class SnoozeActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val eventId = intent.getLongExtra(EXTRA_EVENT_ID, -1L)
        val begin = intent.getLongExtra(EXTRA_BEGIN, 0L)
        val notifId = intent.getIntExtra(EXTRA_NOTIF_ID, 0)
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        if (eventId < 0) {
            finish()
            return
        }
        setContent {
            AppTheme {
                SnoozeSheet(
                    title = title,
                    eventBegin = begin,
                    onPick = { at ->
                        NotifyStore(this).addSnooze(Snooze(eventId, begin, at))
                        NotificationManagerCompat.from(this).cancel(notifId)
                        Notifier.reschedule(this)
                        val time = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
                        val dayWord = if (time.toLocalDate() == LocalDate.now()) "сегодня" else "завтра"
                        Toast.makeText(this, "Напомню $dayWord в ${time.format(timeFormat)}", Toast.LENGTH_SHORT).show()
                        finish()
                    },
                    onCancel = { finish() },
                )
            }
        }
    }
}

@Composable
private fun SnoozeSheet(title: String, eventBegin: Long, onPick: (Long) -> Unit, onCancel: () -> Unit) {
    val c = Ui.c
    val now = System.currentTimeMillis()
    val zone = ZoneId.systemDefault()
    var customTime by remember { mutableStateOf(false) }

    val options = buildList {
        listOf(5, 10, 15, 30, 60, 120).forEach { m ->
            add((if (m < 60) "$m мин" else "${m / 60} ч") to now + m * 60_000L)
        }
        val beforeStart = eventBegin - 5 * 60_000L
        if (beforeStart > now + 60_000L) add("За 5 мин до начала" to beforeStart)
        if (eventBegin > now + 60_000L) add("К началу" to eventBegin)
        val tomorrow9 = LocalDate.now(zone).plusDays(1).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        add("Завтра в 9:00" to tomorrow9)
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onCancel() },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(12.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(c.bg)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Напомнить снова", fontSize = 22.sp, fontWeight = FontWeight.Medium, color = c.text)
            if (title.isNotBlank()) Text(title, fontSize = 15.sp, color = c.muted, maxLines = 2)

            if (!customTime) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    options.forEach { (label, at) ->
                        SlotChip(label, selected = false, onClick = { onPick(at) })
                    }
                    SlotChip("Выбрать время", selected = true, onClick = { customTime = true })
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onCancel) { Text("Отмена", color = c.text) }
                }
            } else {
                val start = LocalTime.now().plusMinutes(30)
                val state = rememberTimePickerState(start.hour, start.minute, is24Hour = true)
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TimePicker(state = state) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { customTime = false }) { Text("Назад", color = c.text) }
                    TextButton(onClick = {
                        var at = LocalDateTime.of(LocalDate.now(zone), LocalTime.of(state.hour, state.minute))
                        if (!at.atZone(zone).toInstant().isAfter(Instant.now())) at = at.plusDays(1)
                        onPick(at.atZone(zone).toInstant().toEpochMilli())
                    }) { Text("Готово", color = c.text, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }
}
