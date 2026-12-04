@file:OptIn(ExperimentalLayoutApi::class)

package ru.mycalendar.app.ui

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import ru.mycalendar.app.R
import ru.mycalendar.app.data.GCalendar
import ru.mycalendar.app.notify.Notifier
import ru.mycalendar.app.ui.theme.Ui
import ru.mycalendar.app.widget.CalendarWidget

private val LEAD_OPTIONS = listOf(5, 10, 15, 30, 60, 120, 1440)
private val ALL_DAY_TIMES = listOf(7 * 60, 8 * 60, 9 * 60, 10 * 60, 12 * 60, 18 * 60, 20 * 60)
private val BIRTHDAY_DAYS = listOf(0 to "В тот же день", 1 to "За день", 3 to "За 3 дня", 7 to "За неделю")

@Composable
fun SettingsScreen(vm: CalendarViewModel) {
    val c = Ui.c
    val context = LocalContext.current
    val s = vm.settings

    // перепроверяем системные разрешения, когда пользователь возвращается из настроек телефона
    var resumeTick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, ev -> if (ev == Lifecycle.Event.ON_RESUME) resumeTick++ }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    val notificationsAllowed = remember(resumeTick) {
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    val exactAllowed = remember(resumeTick) { Notifier.canScheduleExact(context) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { resumeTick++ }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenTitle("Настройки", subtitle = "Аккаунты Google и напоминания", modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))

        GoogleAccountsCard(vm)

        SectionCard(title = "Виджет на рабочий стол") {
            Text(
                "Расписание на сегодня и ближайшие дни в стиле приложения. Размер виджета можно менять: " +
                    "маленький показывает ближайшее событие, большой - полосу дней и список встреч.",
                color = c.muted, fontSize = 14.sp,
            )
            PillButton("Добавить на рабочий стол", icon = R.drawable.ic_plus, dark = true, onClick = {
                if (!CalendarWidget.requestPin(context)) {
                    vm.message = "Добавьте вручную: удерживайте палец на рабочем столе > Виджеты > Мой календарь"
                }
            })
            Text(
                "Если ничего не появилось: на Xiaomi откройте «Батарея» ниже > Другие разрешения и включите " +
                    "«Ярлыки на рабочем столе», либо удерживайте палец на пустом месте рабочего стола, " +
                    "выберите «Виджеты» и найдите «Мой календарь».",
                color = c.muted, fontSize = 12.5.sp,
            )
        }

        if (!notificationsAllowed || !exactAllowed) {
            SectionCard(title = "Нужно разрешение") {
                if (!notificationsAllowed) {
                    Text("Телефон не разрешает приложению показывать уведомления.", color = c.muted, fontSize = 14.sp)
                    PillButton("Разрешить уведомления", dark = true, onClick = {
                        if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    })
                }
                if (!exactAllowed && Build.VERSION.SDK_INT >= 31) {
                    Text("Без точных будильников напоминания могут приходить с опозданием.", color = c.muted, fontSize = 14.sp)
                    PillButton("Разрешить точное время", dark = true, onClick = {
                        openSafely(context, Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")))
                    })
                }
            }
        }

        SectionCard {
            SwitchRow(
                "Напоминать о событиях",
                checked = s.enabled,
                onChange = { v -> vm.updateSettings { it.copy(enabled = v) } },
                subtitle = "В уведомлении: «Отложить» на новое время, «Закрыть», а для приглашений ещё «Отклонить встречу»",
            )
        }

        if (s.enabled) {
            SectionCard(title = "Напоминать за") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LEAD_OPTIONS.forEach { m ->
                        SlotChip(durationText(m), selected = s.defaultLeadMin == m, onClick = { vm.updateSettings { it.copy(defaultLeadMin = m) } })
                    }
                }
                SwitchRow(
                    "Учитывать напоминания из Google",
                    checked = s.useEventReminders,
                    onChange = { v -> vm.updateSettings { it.copy(useEventReminders = v) } },
                    subtitle = "Если у встречи в Google задано своё время напоминания, использовать его",
                )
            }

            SectionCard(title = "Весь день и дни рождения") {
                Text("Во сколько напоминать", color = c.muted, fontSize = 13.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ALL_DAY_TIMES.forEach { t ->
                        SlotChip("${t / 60}:00", selected = s.allDayTimeMin == t, onClick = { vm.updateSettings { it.copy(allDayTimeMin = t) } })
                    }
                }
                Text("О днях рождения", color = c.muted, fontSize = 13.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BIRTHDAY_DAYS.forEach { (d, label) ->
                        SlotChip(label, selected = s.birthdayDaysBefore == d, onClick = { vm.updateSettings { it.copy(birthdayDaysBefore = d) } })
                    }
                }
                if (s.birthdayDaysBefore > 0) {
                    Text("Напомним заранее и ещё раз в сам день.", color = c.muted, fontSize = 13.sp)
                }
            }

            SectionCard(title = "Уведомлять по календарям") {
                vm.calendars.forEach { cal ->
                    CalendarCheckRow(cal, checked = cal.id !in s.mutedCalendarIds) { on ->
                        vm.updateSettings { st ->
                            st.copy(mutedCalendarIds = if (on) st.mutedCalendarIds - cal.id else st.mutedCalendarIds + cal.id)
                        }
                    }
                }
            }
        }

        SectionCard(title = "Показывать в расписании") {
            if (vm.calendars.isEmpty()) {
                Text(
                    "Календари Google не найдены. Добавьте Google-аккаунт в настройках телефона и включите синхронизацию календаря.",
                    color = c.muted, fontSize = 14.sp,
                )
            }
            vm.calendars.forEach { cal ->
                CalendarCheckRow(cal, checked = cal.id !in vm.hiddenIds) { on -> vm.setCalendarVisible(cal.id, on) }
            }
            PillButton("Синхронизировать с Google", icon = R.drawable.ic_refresh, onClick = vm::syncNow)
        }

        SectionCard(title = "Чтобы напоминания не терялись на Xiaomi") {
            Text(
                "MIUI и HyperOS усыпляют фоновые приложения. Разрешите автозапуск и в разделе «Контроль активности» " +
                    "выберите «Нет ограничений».",
                color = c.muted, fontSize = 14.sp,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("Автозапуск", onClick = { openXiaomiAutostart(context) })
                PillButton("Батарея", onClick = { openAppDetails(context) })
                PillButton("Проверить", onClick = { Notifier.showTest(context) })
            }
            Text(
                "Если уведомления дублируются, отключите их в приложении Google Календарь на телефоне.",
                color = c.muted, fontSize = 13.sp,
            )
        }
    }
}

@Composable
private fun CalendarCheckRow(cal: GCalendar, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = Ui.c
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onChange,
            colors = CheckboxDefaults.colors(checkedColor = Color(cal.color), uncheckedColor = c.muted),
        )
        Column(Modifier.weight(1f)) {
            Text(cal.name, color = c.text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                cal.account + if (!cal.writable) " · только чтение" else "",
                color = c.muted, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(4.dp))
    }
}

private fun openSafely(context: Context, intent: Intent): Boolean = try {
    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (_: Exception) {
    false
}

private fun openAppDetails(context: Context) {
    openSafely(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
}

private fun openXiaomiAutostart(context: Context) {
    val miui = Intent().setComponent(
        ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")
    )
    if (!openSafely(context, miui)) openAppDetails(context)
}
