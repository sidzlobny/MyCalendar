package ru.mycalendar.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import ru.mycalendar.app.notify.EXTRA_EPOCH_DAY
import ru.mycalendar.app.notify.Notifier
import ru.mycalendar.app.widget.EXTRA_NEW_EVENT
import ru.mycalendar.app.ui.CalendarViewModel
import ru.mycalendar.app.ui.MainScreen
import ru.mycalendar.app.ui.PillButton
import ru.mycalendar.app.ui.theme.AppTheme
import ru.mycalendar.app.ui.theme.Ui
import java.time.LocalDate

class MainActivity : ComponentActivity() {

    /** День, который нужно открыть (например, по нажатию на уведомление). */
    private val pendingDate: MutableState<LocalDate?> = mutableStateOf(null)

    /** Открыть форму новой встречи (кнопка «+» на виджете). */
    private val pendingNew: MutableState<Boolean> = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Notifier.ensureChannel(this)
        readDate(intent)
        setContent {
            AppTheme {
                AppRoot(pendingDate, pendingNew)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readDate(intent)
    }

    private fun readDate(intent: Intent?) {
        val day = intent?.getLongExtra(EXTRA_EPOCH_DAY, Long.MIN_VALUE) ?: Long.MIN_VALUE
        if (day != Long.MIN_VALUE) pendingDate.value = LocalDate.ofEpochDay(day)
        if (intent?.getBooleanExtra(EXTRA_NEW_EVENT, false) == true) pendingNew.value = true
    }
}

private val CALENDAR_PERMISSIONS = arrayOf(
    Manifest.permission.READ_CALENDAR,
    Manifest.permission.WRITE_CALENDAR,
)

private val ALL_PERMISSIONS: Array<String> =
    if (Build.VERSION.SDK_INT >= 33) CALENDAR_PERMISSIONS + Manifest.permission.POST_NOTIFICATIONS
    else CALENDAR_PERMISSIONS

@Composable
private fun AppRoot(
    pendingDate: MutableState<LocalDate?>,
    pendingNew: MutableState<Boolean>,
    vm: CalendarViewModel = viewModel(),
) {
    val context = LocalContext.current
    fun hasPermissions() = CALENDAR_PERMISSIONS.all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    var granted by remember { mutableStateOf(hasPermissions()) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted = hasPermissions() }

    // если пользователь выдал доступ в настройках телефона и вернулся - перепроверяем
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val now = hasPermissions()
                if (now && granted) vm.reload()
                granted = now
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(granted) {
        if (granted) vm.start()
    }

    val date by pendingDate
    LaunchedEffect(date) {
        date?.let {
            vm.openDay(it)
            pendingDate.value = null
        }
    }

    val wantNew by pendingNew
    LaunchedEffect(wantNew, granted, vm.calendars) {
        // ждём, пока загрузятся календари, затем открываем форму
        if (wantNew && granted && vm.calendars.isNotEmpty()) {
            vm.switchTab(ru.mycalendar.app.ui.Tab.DAY)
            vm.newMeeting(LocalDate.now())
            pendingNew.value = false
        }
    }

    if (granted) {
        MainScreen(vm)
    } else {
        PermissionScreen(
            onRequest = { launcher.launch(ALL_PERMISSIONS) },
            onOpenSettings = {
                context.startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null),
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            },
        )
    }
}

@Composable
private fun PermissionScreen(onRequest: () -> Unit, onOpenSettings: () -> Unit) {
    val c = Ui.c
    Column(
        Modifier
            .fillMaxSize()
            .background(c.bg)
            .padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Доступ к календарю", fontSize = 26.sp, fontWeight = FontWeight.Medium, color = c.text)
        Text(
            "Приложению нужен доступ к календарям телефона, чтобы показывать события из ваших " +
                "Google Календарей и добавлять в них встречи, и к уведомлениям, чтобы напоминать о них.",
            textAlign = TextAlign.Center,
            color = c.muted,
            fontSize = 15.sp,
        )
        PillButton("Разрешить доступ", onClick = onRequest, dark = true)
        PillButton("Открыть настройки приложения", onClick = onOpenSettings)
    }
}
