package ru.schedule.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/**
 * Напоминания: о зачётах / диф. зачётах / экзаменах и начале сессии — за N дней (по умолчанию 7),
 * о сроке сдачи домашнего задания — за 1 день. Приходят в 9:00 утра.
 * Проверка запускается вместе с обновлением виджетов, при открытии приложения и после перезагрузки.
 */
object Notifier {
    private const val CHANNEL = "deadlines"
    private const val HOUR = 9

    private class Item(val id: String, val at: LocalDateTime, val until: LocalDate, val title: String, val detail: String)

    private fun items(c: Context): List<Item> {
        val app = Prefs.app(c)
        if (!app.notify) return emptyList()
        val today = LocalDate.now()
        val out = ArrayList<Item>()
        for (l in Store.lessons(c)) {
            if (!l.tag.loud || l.date.isBefore(today)) continue
            val place = if (l.room.isNotBlank()) ", ${l.room}" else ""
            out.add(
                Item(
                    "ev|${l.key}|${l.date}|${app.notifyDays}",
                    l.date.minusDays(app.notifyDays.toLong()).atTime(HOUR, 0),
                    l.date,
                    "${l.tag.label}: ${l.subject}",
                    "${l.date.format(DMY)} в ${l.start}$place",
                ),
            )
        }
        for (p in Store.sessions(c)) {
            if (p.start.isBefore(today)) continue
            out.add(
                Item(
                    "ss|${p.start}|${app.notifyDays}",
                    p.start.minusDays(app.notifyDays.toLong()).atTime(HOUR, 0),
                    p.start,
                    "🎓 ${p.title.ifBlank { "Сессия" }}",
                    "начало ${p.start.format(DMY)}",
                ),
            )
        }
        if (app.hwRemind > 0) {
            for (e in Store.hwEntries(c)) {
                if (e.meta.done || e.due.isBefore(today)) continue
                out.add(
                    Item(
                        "hw|${e.lesson.key}|${e.due}|${app.hwRemind}",
                        e.due.minusDays(app.hwRemind.toLong()).atTime(HOUR, 0),
                        e.due,
                        "📝 ДЗ: ${e.lesson.subject}",
                        "сдать ${e.due.format(DMY)}" + if (e.text.isNotBlank()) " · ${e.text.take(80)}" else "",
                    ),
                )
            }
        }
        return out
    }

    private fun shown(c: Context): MutableSet<String> =
        HashSet(c.getSharedPreferences("notified", Context.MODE_PRIVATE).getStringSet("ids", emptySet()) ?: emptySet())

    private fun saveShown(c: Context, s: Set<String>) {
        c.getSharedPreferences("notified", Context.MODE_PRIVATE).edit().putStringSet("ids", s).apply()
    }

    private fun ensureChannel(c: Context) {
        val ch = NotificationChannel(CHANNEL, "Сроки и зачёты", NotificationManager.IMPORTANCE_DEFAULT)
        c.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
    }

    /** Показывает все напоминания, время которых уже наступило и которые ещё не показывались. */
    fun run(c: Context) {
        try {
            ensureChannel(c)
            val nm = NotificationManagerCompat.from(c)
            if (!nm.areNotificationsEnabled()) return
            val now = LocalDateTime.now()
            val done = shown(c)
            var changed = false
            for (item in items(c)) {
                if (item.id in done || item.at.isAfter(now)) continue
                post(c, nm, item)
                done.add(item.id)
                changed = true
            }
            if (changed) saveShown(c, done)
        } catch (e: Exception) {
            // уведомления не должны ронять приложение
        }
    }

    private fun post(c: Context, nm: NotificationManagerCompat, item: Item) {
        val days = ChronoUnit.DAYS.between(LocalDate.now(), item.until)
        val whenText = when (days) {
            0L -> "сегодня"
            1L -> "завтра"
            else -> "через $days дн."
        }
        val pi = PendingIntent.getActivity(
            c, 0,
            Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = "$whenText · ${item.detail}"
        val n = NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(item.title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        try {
            nm.notify(item.id.hashCode(), n)
        } catch (e: SecurityException) {
        }
    }

    /** Ближайшее будущее напоминание — чтобы разбудить приложение именно к этому времени. */
    fun nextTrigger(c: Context): LocalDateTime? {
        val done = shown(c)
        val now = LocalDateTime.now()
        return items(c).filter { it.id !in done && it.at.isAfter(now) }.minOfOrNull { it.at }
    }
}
