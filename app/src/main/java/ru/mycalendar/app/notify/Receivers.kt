package ru.mycalendar.app.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import ru.mycalendar.app.data.CalendarRepository
import ru.mycalendar.app.data.ownEmails
import kotlin.concurrent.thread

/** Будильник приложения, а также перезагрузка телефона, обновление приложения и смена часового пояса. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val app = context.applicationContext
        thread {
            try {
                Notifier.run(app)
            } catch (_: Exception) {
            } finally {
                pending.finish()
            }
        }
    }
}

/** Кнопки в уведомлении: "Закрыть" и "Отклонить встречу". */
class NotificationActionReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_DISMISS = "ru.mycalendar.app.DISMISS"
        const val ACTION_DECLINE = "ru.mycalendar.app.DECLINE"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val notifId = intent.getIntExtra(EXTRA_NOTIF_ID, 0)
        NotificationManagerCompat.from(context).cancel(notifId)

        if (intent.action == ACTION_DECLINE) {
            val eventId = intent.getLongExtra(EXTRA_EVENT_ID, -1L)
            if (eventId < 0) return
            val pending = goAsync()
            val app = context.applicationContext
            thread {
                try {
                    val repo = CalendarRepository(app)
                    val calendars = repo.loadCalendars()
                    if (repo.declineEvent(eventId, calendars.ownEmails())) {
                        repo.requestSync(calendars.map { it.account }.toSet())
                    }
                } catch (_: Exception) {
                } finally {
                    pending.finish()
                }
            }
        }
    }
}
