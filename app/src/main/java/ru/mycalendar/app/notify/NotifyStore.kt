package ru.mycalendar.app.notify

import android.content.Context

/** Отложенное напоминание: какое событие и когда напомнить снова. */
data class Snooze(val eventId: Long, val begin: Long, val fireAt: Long) {
    fun encode() = "$eventId|$begin|$fireAt"

    companion object {
        fun decode(s: String): Snooze? {
            val p = s.split('|')
            if (p.size != 3) return null
            return Snooze(p[0].toLongOrNull() ?: return null, p[1].toLongOrNull() ?: return null, p[2].toLongOrNull() ?: return null)
        }
    }
}

/** Хранит уже показанные напоминания (чтобы не повторять) и отложенные. */
class NotifyStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("notify_state", Context.MODE_PRIVATE)

    // записи вида "время#ключ"
    private fun fired(): Set<String> = prefs.getStringSet("fired", emptySet()).orEmpty()

    fun isFired(key: String): Boolean = fired().any { it.substringAfter('#') == key }

    fun markFired(key: String, at: Long) {
        prefs.edit().putStringSet("fired", fired() + "$at#$key").apply()
    }

    fun snoozes(): List<Snooze> =
        prefs.getStringSet("snoozes", emptySet()).orEmpty().mapNotNull { Snooze.decode(it) }

    fun addSnooze(s: Snooze) {
        // у одного события может быть только одно отложенное напоминание
        val rest = snoozes().filterNot { it.eventId == s.eventId && it.begin == s.begin }
        prefs.edit().putStringSet("snoozes", (rest + s).map { it.encode() }.toSet()).apply()
    }

    fun removeSnooze(s: Snooze) {
        prefs.edit().putStringSet("snoozes", snoozes().filterNot { it == s }.map { it.encode() }.toSet()).apply()
    }

    /** Забываем записи старше трёх дней. */
    fun prune(now: Long) {
        val limit = now - 3L * 24 * 60 * 60_000
        val kept = fired().filter { (it.substringBefore('#').toLongOrNull() ?: 0L) > limit }.toSet()
        prefs.edit().putStringSet("fired", kept).apply()
    }
}
