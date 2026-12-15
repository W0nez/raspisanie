package ru.schedule.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.ZoneId

object Refresh {
    suspend fun all(c: Context) {
        NowWidget().updateAll(c)
        TodayWidget().updateAll(c)
        TomorrowWidget().updateAll(c)
    }

    private fun pending(c: Context): PendingIntent =
        PendingIntent.getBroadcast(
            c, 0, Intent(c, UpdateReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /** Будит виджеты в начало/конец ближайшей пары и в полночь (смена «сегодня/завтра»). */
    fun scheduleNext(c: Context) {
        val now = LocalDateTime.now()
        val limit = now.plusSeconds(5)
        val app = Prefs.app(c)
        val roll = if (app.rollover) now.toLocalDate().atTime(app.rolloverHour, 0) else null
        val points = (Store.lessons(c).flatMap { listOf(it.startDt, it.endDt) } + listOfNotNull(roll, Notifier.nextTrigger(c)))
            .filter { it.isAfter(limit) }
        val midnight = now.toLocalDate().plusDays(1).atStartOfDay()
        val next = (points + midnight).min()
        val at = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(c))
    }
}

class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                Notifier.run(context)
                Refresh.all(context)
            } finally {
                Refresh.scheduleNext(context)
                result.finish()
            }
        }
    }
}
