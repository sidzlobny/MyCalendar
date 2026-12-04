@file:OptIn(ExperimentalLayoutApi::class)

package ru.mycalendar.app.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.mycalendar.app.R
import ru.mycalendar.app.data.GOOGLE_ACCOUNT_TYPE
import ru.mycalendar.app.ui.theme.Ui

/**
 * Вход в Google идёт через системный экран Android "Добавить аккаунт".
 * Пароль вводится в окне Google и не попадает в приложение.
 * После входа Google сам синхронизирует календари аккаунта, и они появляются в приложении.
 */
fun openAddGoogleAccount(context: Context) {
    val google = Intent(Settings.ACTION_ADD_ACCOUNT)
        .putExtra(Settings.EXTRA_ACCOUNT_TYPES, arrayOf(GOOGLE_ACCOUNT_TYPE))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(google)
    } catch (_: Exception) {
        try {
            context.startActivity(Intent(Settings.ACTION_ADD_ACCOUNT).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
    }
}

/** Системные настройки синхронизации аккаунтов (включить "Календарь"). */
fun openSyncSettings(context: Context) {
    try {
        context.startActivity(Intent(Settings.ACTION_SYNC_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
    }
}

/** Карточка "Аккаунты Google": кто подключён и кнопка входа. */
@Composable
fun GoogleAccountsCard(vm: CalendarViewModel) {
    val c = Ui.c
    val context = LocalContext.current
    val accounts = vm.calendars.groupBy { it.account }

    SectionCard(title = "Аккаунты Google") {
        if (accounts.isEmpty()) {
            Text(
                "Ни один аккаунт Google ещё не подключён.",
                color = c.muted, fontSize = 14.sp,
            )
        }
        accounts.forEach { (account, cals) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                InitialsAvatar(account.substringBefore('@'), size = 34.dp)
                Column(
                    Modifier
                        .weight(1f)
                        .padding(start = 12.dp)
                ) {
                    Text(account, color = c.text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        plural(cals.size, "календарь", "календаря", "календарей"),
                        color = c.muted, fontSize = 12.5.sp,
                    )
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("Добавить аккаунт Google", icon = R.drawable.ic_plus, dark = true, onClick = { openAddGoogleAccount(context) })
            PillButton("Синхронизация", icon = R.drawable.ic_refresh, onClick = { openSyncSettings(context) })
        }
        Text(
            "Вход через официальное окно Google, пароль не попадает в приложение. " +
                "После входа календари появятся здесь сами в течение минуты. " +
                "Если календарей нет, в «Синхронизации» включите у аккаунта пункт «Календарь».",
            color = c.muted, fontSize = 12.5.sp,
        )
    }
}

/** Большой призыв подключить Google, когда календарей ещё нет. */
@Composable
fun ConnectGoogleCard() {
    val c = Ui.c
    val context = LocalContext.current
    SectionCard {
        Box(
            Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(c.iconBg),
            contentAlignment = Alignment.Center,
        ) { AppIcon(R.drawable.ic_calendar, size = 26.dp) }
        Text("Подключите Google Календарь", fontSize = 20.sp, fontWeight = FontWeight.Medium, color = c.text)
        Text(
            "Войдите в свой аккаунт Google, и все его календари появятся в приложении. " +
                "Можно подключить несколько аккаунтов, например личный и рабочий.",
            fontSize = 14.sp, color = c.muted,
        )
        PillButton("Войти в Google", icon = R.drawable.ic_plus, dark = true, onClick = { openAddGoogleAccount(context) })
    }
}
