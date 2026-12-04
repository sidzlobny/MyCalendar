@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package ru.mycalendar.app.ui

import android.content.ActivityNotFoundException
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.mycalendar.app.R
import ru.mycalendar.app.data.CalEvent
import ru.mycalendar.app.ui.theme.Ui
import java.time.ZoneId

@Composable
fun MainScreen(vm: CalendarViewModel) {
    val c = Ui.c
    val snackbar = remember { SnackbarHostState() }
    var opened by remember { mutableStateOf<CalEvent?>(null) }

    LaunchedEffect(vm.message) {
        vm.message?.let {
            snackbar.showSnackbar(it)
            vm.message = null
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(c.bg)
    ) {
        when (vm.tab) {
            Tab.DAY -> DayScreen(vm) { opened = it }
            Tab.MONTH -> MonthScreen(vm)
            Tab.BIRTHDAYS -> BirthdaysScreen(vm) { opened = it }
            Tab.SETTINGS -> SettingsScreen(vm)
        }
        if (vm.loading) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = c.ink,
                trackColor = Color.Transparent,
            )
        }
        SnackbarHost(
            snackbar,
            Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 16.dp, end = 16.dp, bottom = 100.dp),
        ) { data ->
            Snackbar(snackbarData = data, containerColor = c.ink, contentColor = c.onInk, shape = RoundedCornerShape(18.dp))
        }
        BottomNav(
            current = vm.tab,
            onSelect = vm::switchTab,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        )
    }

    vm.editor?.let { req -> EventEditorDialog(vm, req) }

    opened?.let { e ->
        EventSheet(vm, e, onDismiss = { opened = null })
    }
}

private data class NavItem(val tab: Tab, @DrawableRes val icon: Int, val label: String)

private val NAV = listOf(
    NavItem(Tab.DAY, R.drawable.ic_calendar, "День"),
    NavItem(Tab.MONTH, R.drawable.ic_grid, "Месяц"),
    NavItem(Tab.BIRTHDAYS, R.drawable.ic_cake, "Дни рождения"),
    NavItem(Tab.SETTINGS, R.drawable.ic_bell, "Настройки"),
)

/** Плавающая нижняя навигация: активный пункт - чёрная пилюля с подписью. */
@Composable
private fun BottomNav(current: Tab, onSelect: (Tab) -> Unit, modifier: Modifier = Modifier) {
    val c = Ui.c
    val shape = RoundedCornerShape(36.dp)
    Row(
        modifier
            .fillMaxWidth()
            .height(70.dp)
            .shadow(12.dp, shape, ambientColor = Color.Black.copy(alpha = 0.15f), spotColor = Color.Black.copy(alpha = 0.15f))
            .clip(shape)
            .background(c.card)
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        NAV.forEach { item ->
            val sel = item.tab == current
            Row(
                Modifier
                    .animateContentSize()
                    .height(52.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(if (sel) c.ink else Color.Transparent)
                    .clickable { onSelect(item.tab) }
                    .padding(horizontal = if (sel) 16.dp else 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppIcon(item.icon, tint = if (sel) c.onInk else c.text, size = 23.dp)
                if (sel) {
                    Spacer(Modifier.width(8.dp))
                    Text(item.label, color = c.onInk, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                }
            }
        }
    }
}

/** Карточка события снизу: подробности и действия. */
@Composable
private fun EventSheet(vm: CalendarViewModel, e: CalEvent, onDismiss: () -> Unit) {
    val c = Ui.c
    val context = LocalContext.current
    val zone = remember { ZoneId.systemDefault() }
    val cal = vm.calendarById(e.calendarId)
    val guest = vm.guests[e.eventId]
    var confirmDelete by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = c.bg) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                if (e.isBirthday) e.cleanTitle else e.title,
                fontSize = 24.sp, fontWeight = FontWeight.Medium, color = c.text,
            )
            EventStatusChip(e, guest, vm.isPast(e))

            SectionCard {
                InfoRow(R.drawable.ic_clock, e.fullTimeLabel(zone))
                cal?.let {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(22.dp), contentAlignment = Alignment.Center) { ColorDot(Color(it.color), 11.dp) }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(it.name, fontSize = 15.sp, color = c.text)
                            Text(it.account, fontSize = 12.5.sp, color = c.muted)
                        }
                    }
                }
                e.location?.let { InfoRow(if (e.isOnline) R.drawable.ic_video else R.drawable.ic_pin, it) }
                guest?.let {
                    InfoRow(R.drawable.ic_users, plural(it.count, "гость", "гостя", "гостей") + ": " + it.firstName + if (it.count > 1) " и другие" else "")
                }
                if (e.recurring) InfoRow(R.drawable.ic_repeat, "Повторяющееся событие")
                if (e.isBirthday) {
                    e.birthYear?.let { y ->
                        InfoRow(R.drawable.ic_cake, "Исполняется ${plural(e.dayRange(zone).first.year - y, "год", "года", "лет")}")
                    }
                }
            }
            if (!e.isBirthday) {
                e.description?.let {
                    SectionCard {
                        Text(it.take(600), fontSize = 14.sp, color = c.muted)
                    }
                }
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("Открыть в календаре", icon = R.drawable.ic_open, onClick = {
                    if (!openInCalendarApp(context, e)) vm.message = "Не найдено приложение календаря"
                })
                if (vm.canDecline(e)) {
                    PillButton("Отклонить", icon = R.drawable.ic_close, onClick = {
                        vm.declineEvent(e)
                        onDismiss()
                    })
                }
                if (cal?.writable == true) {
                    PillButton(
                        if (confirmDelete) (if (e.recurring) "Удалить всю серию?" else "Точно удалить?") else "Удалить",
                        icon = R.drawable.ic_trash,
                        dark = confirmDelete,
                        onClick = {
                            if (confirmDelete) {
                                vm.deleteEvent(e)
                                onDismiss()
                            } else {
                                confirmDelete = true
                            }
                        },
                    )
                }
            }
            if (cal?.writable != true) {
                Text("Этот календарь только для чтения.", fontSize = 13.sp, color = c.muted)
            }
        }
    }
}

@Composable
private fun InfoRow(@DrawableRes icon: Int, text: String) {
    val c = Ui.c
    Row(verticalAlignment = Alignment.CenterVertically) {
        AppIcon(icon, tint = c.muted, size = 20.dp, modifier = Modifier.width(22.dp))
        Spacer(Modifier.width(12.dp))
        Text(text, fontSize = 15.sp, color = c.text)
    }
}

/** Открывает событие в системном приложении календаря (там его можно отредактировать). */
private fun openInCalendarApp(context: Context, e: CalEvent): Boolean {
    val intent = Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.eventId))
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.begin)
        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.end)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}
