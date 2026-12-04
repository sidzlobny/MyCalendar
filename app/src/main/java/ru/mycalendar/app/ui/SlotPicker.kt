package ru.mycalendar.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.mycalendar.app.R
import ru.mycalendar.app.ui.theme.Ui
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.TimeZone

/*
 * Слот-пикер в духе kokonutui Slot Picker:
 * полоса дней со шкалой времени, занятые блоки, выбор длительности,
 * нажатие на свободное время ставит встречу, блок можно перетаскивать -
 * он перепрыгивает через занятое время.
 */

private const val RAIL_FROM = 8 * 60
private const val RAIL_TO = 20 * 60
private const val RAIL_SPAN = RAIL_TO - RAIL_FROM
private const val STEP = 15
const val RAIL_DAYS = 5
private val RAIL_HEIGHT = 288.dp
private val HEADER_HEIGHT = 52.dp
private val DURATIONS = listOf(30 to "30 мин", 60 to "1 ч", 90 to "1,5 ч", 120 to "2 ч")
private val rangeFormat = DateTimeFormatter.ofPattern("d MMM", RU)

@Composable
fun SlotPicker(
    railStart: LocalDate,
    onRailShift: (Int) -> Unit,
    busy: Map<LocalDate, List<IntRange>>,
    selectedDate: LocalDate,
    startMin: Int,
    durationMin: Int,
    onDuration: (Int) -> Unit,
    onPlace: (LocalDate, Int) -> Unit,
) {
    val c = Ui.c
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DURATIONS.forEach { (d, label) ->
                SlotChip(label, selected = durationMin == d, onClick = { onDuration(d) })
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            SmallRound(R.drawable.ic_chevron_left) { onRailShift(-RAIL_DAYS) }
            val end = railStart.plusDays((RAIL_DAYS - 1).toLong())
            Text(
                "${railStart.format(rangeFormat)} - ${end.format(rangeFormat)}",
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = c.text,
            )
            SmallRound(R.drawable.ic_chevron_right) { onRailShift(RAIL_DAYS) }
        }

        Row {
            // шкала часов
            Column(Modifier.width(26.dp)) {
                Box(Modifier.height(HEADER_HEIGHT))
                Box(Modifier.height(RAIL_HEIGHT)) {
                    for (h in 8..20 step 2) {
                        Text(
                            "$h",
                            fontSize = 10.sp,
                            color = c.muted,
                            modifier = Modifier.offset(y = (yOf(h * 60) - 6.dp).coerceAtLeast(0.dp)),
                        )
                    }
                }
            }
            for (i in 0 until RAIL_DAYS) {
                val day = railStart.plusDays(i.toLong())
                val dayBusy = busy[day].orEmpty()
                Column(
                    Modifier
                        .weight(1f)
                        .padding(horizontal = 2.dp)
                ) {
                    DayHeader(day, selected = day == selectedDate, freeMin = freeMinutes(dayBusy))
                    DayRail(day, dayBusy, day == selectedDate, startMin, durationMin, onPlace)
                }
            }
        }

        val tz = TimeZone.getDefault().getDisplayName(false, TimeZone.LONG, RU)
        Text(
            "Нажмите на свободное время, затем перетащите чёрный блок. Часовой пояс: $tz",
            fontSize = 12.sp,
            color = c.muted,
        )
    }
}

@Composable
private fun SmallRound(res: Int, onClick: () -> Unit) {
    val c = Ui.c
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(c.chip)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { AppIcon(res, tint = c.text, size = 18.dp) }
}

@Composable
private fun DayHeader(day: LocalDate, selected: Boolean, freeMin: Int) {
    val c = Ui.c
    Column(
        Modifier
            .fillMaxWidth()
            .height(HEADER_HEIGHT),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(weekdayShort(day), fontSize = 11.sp, color = c.muted)
        Box(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(if (selected) c.ink else androidx.compose.ui.graphics.Color.Transparent)
                .padding(horizontal = 7.dp, vertical = 1.dp)
        ) {
            Text(
                day.dayOfMonth.toString(),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) c.onInk else c.text,
            )
        }
        Text(freeLabel(freeMin), fontSize = 10.sp, color = c.muted, maxLines = 1)
    }
}

@Composable
private fun DayRail(
    day: LocalDate,
    busy: List<IntRange>,
    selected: Boolean,
    startMin: Int,
    durationMin: Int,
    onPlace: (LocalDate, Int) -> Unit,
) {
    val c = Ui.c
    val latestStart by rememberUpdatedState(startMin)
    val latestDuration by rememberUpdatedState(durationMin)
    val latestBusy by rememberUpdatedState(busy)
    val latestOnPlace by rememberUpdatedState(onPlace)

    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(RAIL_HEIGHT)
            .clip(RoundedCornerShape(12.dp))
            .background(c.iconBg)
            .pointerInput(day) {
                detectTapGestures { offset ->
                    val m = RAIL_FROM + (offset.y / size.height * RAIL_SPAN).toInt() - latestDuration / 2
                    latestOnPlace(day, resolveStart(m, latestDuration, latestBusy))
                }
            }
    ) {
        val railPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        for (h in 10..18 step 2) {
            Box(
                Modifier
                    .offset(y = yOf(h * 60))
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(c.card.copy(alpha = 0.8f))
            )
        }

        busy.forEach { r ->
            val s = maxOf(r.first, RAIL_FROM)
            val e = minOf(r.last + 1, RAIL_TO)
            if (e > s) {
                Box(
                    Modifier
                        .offset(y = yOf(s))
                        .padding(horizontal = 3.dp)
                        .fillMaxWidth()
                        .height(hOf(e - s))
                        .clip(RoundedCornerShape(6.dp))
                        .background(c.busy)
                )
            }
        }

        if (selected) {
            val s = maxOf(startMin, RAIL_FROM)
            val e = minOf(startMin + durationMin, RAIL_TO)
            if (e > s) {
                var base by remember { mutableIntStateOf(0) }
                var acc by remember { mutableFloatStateOf(0f) }
                val dragState = rememberDraggableState { delta ->
                    acc += delta
                    val m = base + (acc / railPx * RAIL_SPAN).toInt()
                    latestOnPlace(day, resolveStart(m, latestDuration, latestBusy))
                }
                Box(
                    Modifier
                        .offset(y = yOf(s))
                        .padding(horizontal = 2.dp)
                        .fillMaxWidth()
                        .height(hOf(e - s))
                        .clip(RoundedCornerShape(8.dp))
                        .background(c.ink)
                        .draggable(
                            state = dragState,
                            orientation = Orientation.Vertical,
                            onDragStarted = {
                                base = latestStart
                                acc = 0f
                            },
                        ),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    if (hOf(e - s) >= 20.dp) {
                        Text(
                            "${startMin / 60}:${(startMin % 60).toString().padStart(2, '0')}",
                            fontSize = 10.sp,
                            color = c.onInk,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun yOf(min: Int): Dp = RAIL_HEIGHT * ((min - RAIL_FROM).toFloat() / RAIL_SPAN)
private fun hOf(minutes: Int): Dp = RAIL_HEIGHT * (minutes.toFloat() / RAIL_SPAN)

/** Ставит встречу на ближайшее свободное место с шагом 15 минут. */
private fun resolveStart(candidate: Int, duration: Int, busy: List<IntRange>): Int {
    val maxStart = maxOf(RAIL_FROM, RAIL_TO - duration)
    val snapped = (Math.floorDiv(candidate + STEP / 2, STEP) * STEP).coerceIn(RAIL_FROM, maxStart)
    fun isFree(s: Int) = busy.none { r -> s < r.last + 1 && r.first < s + duration }
    if (isFree(snapped)) return snapped
    var k = 1
    while (true) {
        val down = snapped + k * STEP
        val up = snapped - k * STEP
        val downOk = down <= maxStart
        val upOk = up >= RAIL_FROM
        if (!downOk && !upOk) return snapped
        if (downOk && isFree(down)) return down
        if (upOk && isFree(up)) return up
        k++
    }
}

private fun freeMinutes(busy: List<IntRange>): Int {
    val taken = BooleanArray(RAIL_SPAN)
    busy.forEach { r ->
        for (m in maxOf(r.first, RAIL_FROM) until minOf(r.last + 1, RAIL_TO)) taken[m - RAIL_FROM] = true
    }
    return taken.count { !it }
}

private fun freeLabel(min: Int): String {
    if (min < 30) return "занято"
    val h = min / 60
    val half = min % 60 >= 30
    return when {
        h == 0 -> "½ ч"
        half -> "${h}½ ч"
        else -> "$h ч"
    }
}
