package ru.schedule.app

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

data class WRow(
    val time: String, val title: String, val sub: String, val hw: String, val current: Boolean,
    val tagLabel: String = "", val tagColor: Int = 0, val loud: Boolean = false,
)
data class WContent(val header: String, val hint: String?, val rows: List<WRow>, val empty: String?)

const val MODE_NOW = 0
const val MODE_TODAY = 1
const val MODE_TOMORROW = 2

private val DAY_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, d MMM", RU)

private fun fmtMin(m: Long): String = if (m >= 60) "${m / 60} ч ${m % 60} мин" else "$m мин"

fun buildContent(c: Context, mode: Int, look: WidgetLook): WContent {
    val app = Prefs.app(c)
    val ptag = app.showPracticeTag
    val all = Store.lessons(c).filter { it.visible(app.subgroup) && !it.isStudy }
    if (all.isEmpty()) {
        return WContent("Расписание", null, emptyList(), "Загрузите файл .xlsx в приложении")
    }
    val sessions = Store.sessions(c)
    val now = LocalDateTime.now()
    val today = now.toLocalDate()

    fun day(d: LocalDate) = all.filter { it.date == d }

    fun row(l: Lesson, cur: Boolean): WRow {
        val sb = listOfNotNull(
            l.room.ifBlank { null },
            l.note.ifBlank { null },
            l.kind.ifBlank { null },
            if (look.teacher) l.teacher.ifBlank { null } else null,
        ).joinToString(" · ")
        val n = Store.attachmentCount(c, l)
        val hwDone = Store.hwMeta(c, l).done
        val hwText = if (look.homework && !hwDone) (Store.homework(c, l) + if (n > 0) " 📎$n" else "").trim() else ""
        val t = l.tag
        val label = if (t == Tag.NORMAL || (t == Tag.PRACTICE && !ptag)) "" else t.label
        val prefix = if (l.num > 0) "${l.num}. " else ""
        return WRow(
            "$prefix${l.start}–${l.end}", l.subject, sb, hwText, cur,
            label, t.color, t.loud || (t == Tag.PRACTICE && ptag),
        )
    }

    fun list(d: LocalDate, label: String): WContent {
        val inSession = sessions.any { !d.isBefore(it.start) && !d.isAfter(it.end) }
        val title = label + " · " + d.format(DAY_FMT) + (if (inSession) " · сессия" else "")
        val ls = day(d)
        if (ls.isEmpty()) return WContent(title, null, emptyList(), "Пар нет")
        return WContent(title, null, ls.map { row(it, d == today && now >= it.startDt && now < it.endDt) }, null)
    }

    val todays = day(today)
    val cur = todays.firstOrNull { now >= it.startDt && now < it.endDt }
    val next = todays.firstOrNull { it.startDt > now }
    // Вечером (по умолчанию с 20:00), когда на сегодня всё закончилось, показываем завтрашний день
    val rolled = app.rollover && now.hour >= app.rolloverHour && cur == null && next == null

    if (mode == MODE_TOMORROW) return list(today.plusDays(1), "Завтра")
    if (mode == MODE_TODAY) return if (rolled) list(today.plusDays(1), "Завтра") else list(today, "Сегодня")

    // MODE_NOW
    if (cur != null) {
        val rest = todays.filter { it.startDt >= cur.endDt }.take(3)
        return WContent("Сейчас идёт", "до ${cur.end}", listOf(row(cur, true)) + rest.map { row(it, false) }, null)
    }
    if (next != null) {
        val mins = Duration.between(now, next.startDt).toMinutes()
        val list = todays.filter { it.startDt >= next.startDt }.take(4)
        return WContent(
            "Дальше", "начало в ${next.start} · через ${fmtMin(mins)}",
            list.mapIndexed { i, l -> row(l, i == 0) }, null,
        )
    }
    if (rolled) return list(today.plusDays(1), "Завтра")
    if (todays.isEmpty()) return WContent("Сегодня", null, emptyList(), "Пар нет")
    val hint = if (app.rollover) "Расписание на завтра — после %02d:00".format(app.rolloverHour) else null
    return WContent("На сегодня всё", hint, emptyList(), "Пары закончились")
}

@Composable
fun WidgetBody(look: WidgetLook, c: WContent, lazy: Boolean) {
    val bg = Color(look.bg).copy(alpha = look.alpha / 100f)
    val text = ColorProvider(Color(look.text))
    val acc = ColorProvider(Color(look.accent))
    val s = look.scale
    val ctx = LocalContext.current

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ColorProvider(bg))
            .cornerRadius(look.radius.dp)
            .padding(12.dp)
            .clickable(actionStartActivity(Intent(ctx, MainActivity::class.java))),
    ) {
        Text(
            text = c.header,
            style = TextStyle(color = acc, fontSize = (14 * s).sp, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
        if (c.hint != null) {
            Text(text = c.hint, style = TextStyle(color = text, fontSize = (11 * s).sp), maxLines = 1)
        }
        Spacer(GlanceModifier.height(6.dp))
        if (c.empty != null) {
            Text(text = c.empty, style = TextStyle(color = text, fontSize = (13 * s).sp))
        } else if (lazy) {
            LazyColumn {
                items(c.rows) { r -> WidgetRow(look, r) }
            }
        } else {
            c.rows.forEach { r -> WidgetRow(look, r) }
        }
    }
}

@Composable
private fun WidgetRow(look: WidgetLook, r: WRow) {
    val s = look.scale
    val base = ColorProvider(Color(look.text))
    val acc = ColorProvider(Color(look.accent))
    val tagC = ColorProvider(Color(r.tagColor))
    val hasTag = r.tagLabel.isNotEmpty()
    val main = when {
        r.current -> acc
        r.loud && hasTag -> tagC
        else -> base
    }
    Column(modifier = GlanceModifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Row(verticalAlignment = Alignment.Vertical.CenterVertically, modifier = GlanceModifier.fillMaxWidth()) {
            Text(
                text = r.time,
                style = TextStyle(color = main, fontSize = (11 * s).sp),
                modifier = GlanceModifier.width((88 * s).dp),
                maxLines = 1,
            )
            Text(
                text = r.title,
                style = TextStyle(color = main, fontSize = (13 * s).sp, fontWeight = FontWeight.Bold),
                modifier = GlanceModifier.defaultWeight(),
                maxLines = 1,
            )
        }
        if (hasTag || r.sub.isNotBlank()) {
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                if (hasTag) {
                    Text(
                        text = r.tagLabel + if (r.sub.isNotBlank()) "  " else "",
                        style = TextStyle(color = tagC, fontSize = (10 * s).sp, fontWeight = FontWeight.Bold),
                        maxLines = 1,
                    )
                }
                if (r.sub.isNotBlank()) {
                    Text(
                        text = r.sub,
                        style = TextStyle(color = base, fontSize = (11 * s).sp),
                        modifier = GlanceModifier.defaultWeight(),
                        maxLines = 1,
                    )
                }
            }
        }
        if (r.hw.isNotBlank()) {
            Text(text = "ДЗ: ${r.hw}", style = TextStyle(color = acc, fontSize = (11 * s).sp), maxLines = 2)
        }
    }
}

abstract class BaseWidget(private val mode: Int, private val lazy: Boolean) : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val wid = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val look = Prefs.widget(context, wid)
        val content = buildContent(context, mode, look)
        provideContent { WidgetBody(look, content, lazy) }
    }
}

class NowWidget : BaseWidget(MODE_NOW, false)
class TodayWidget : BaseWidget(MODE_TODAY, true)
class TomorrowWidget : BaseWidget(MODE_TOMORROW, true)

abstract class BaseReceiver : GlanceAppWidgetReceiver() {
    override fun onUpdate(context: Context, appWidgetManager: android.appwidget.AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        Refresh.scheduleNext(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        appWidgetIds.forEach { Prefs.deleteWidget(context, it) }
    }
}

class NowReceiver : BaseReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NowWidget()
}

class TodayReceiver : BaseReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayWidget()
}

class TomorrowReceiver : BaseReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TomorrowWidget()
}
