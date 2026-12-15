package ru.schedule.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private val EVENT_DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, d MMMM", RU)

@Composable
fun SessionScreen(
    lessons: List<Lesson>,
    sessions: List<SessionPeriod>,
    onSessions: (List<SessionPeriod>) -> Unit,
    onAddEvent: () -> Unit,
    onEdit: (Lesson) -> Unit,
) {
    val ctx = LocalContext.current
    val today = LocalDate.now()
    var sTitle by remember { mutableStateOf("Зимняя сессия") }
    var sFrom by remember { mutableStateOf("") }
    var sTo by remember { mutableStateOf("") }

    val events = remember(lessons) { lessons.filter { it.tag.loud }.sortedBy { it.startDt } }
    val upcoming = events.filter { !it.date.isBefore(today) }
    val past = events.filter { it.date.isBefore(today) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Сессия", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        val nextEvent = upcoming.firstOrNull()
        if (nextEvent != null) {
            val days = ChronoUnit.DAYS.between(today, nextEvent.date)
            Text(
                "Ближайшее: ${nextEvent.subject} — " + when (days) {
                    0L -> "сегодня"
                    1L -> "завтра"
                    else -> "через $days дн."
                },
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        Spacer(Modifier.height(16.dp))
        Text("Период сессии", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            "Можно указать неделю, несколько недель или один день. Эти дни подсвечиваются в расписании и виджетах.",
            style = MaterialTheme.typography.bodySmall,
        )
        sessions.forEach { p ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "🎓 ${p.title.ifBlank { "Сессия" }}: ${p.start.format(DMY)} – ${p.end.format(DMY)}",
                    Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                )
                TextButton(onClick = { onSessions(sessions - p) }) { Text("✕") }
            }
        }
        OutlinedTextField(sTitle, { sTitle = it }, label = { Text("Название") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(sFrom, { sFrom = it }, label = { Text("С (08.01.2027)") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(sTo, { sTo = it }, label = { Text("По (можно тот же день)") }, singleLine = true, modifier = Modifier.weight(1f))
        }
        OutlinedButton(
            onClick = {
                val a = parseDate(sFrom)
                val b = parseDate(sTo)
                if (a == null || b == null || b.isBefore(a)) {
                    toast(ctx, "Даты в формате 08.01.2027, конец не раньше начала")
                } else {
                    onSessions((sessions + SessionPeriod(a, b, sTitle.trim())).sortedBy { it.start })
                    sFrom = ""
                    sTo = ""
                }
            },
            modifier = Modifier.padding(top = 8.dp),
        ) { Text("＋ Добавить период") }

        Spacer(Modifier.height(20.dp))
        Text("Экзамены и зачёты", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            "Выберите предмет из расписания (или впишите свой), дату, время и место. " +
                "Зачёты и диф. зачёты из файла показываются здесь автоматически.",
            style = MaterialTheme.typography.bodySmall,
        )
        Button(onClick = onAddEvent, modifier = Modifier.padding(vertical = 8.dp)) { Text("＋ Добавить экзамен / зачёт") }

        if (events.isEmpty()) Text("Пока ничего не добавлено.", style = MaterialTheme.typography.bodyMedium)
        upcoming.forEach { EventCard(it, false, today) { onEdit(it) } }
        if (past.isNotEmpty()) {
            Text("Прошедшие", Modifier.padding(top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.labelLarge)
            past.forEach { EventCard(it, true, today) { onEdit(it) } }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun EventCard(l: Lesson, past: Boolean, today: LocalDate, onClick: () -> Unit) {
    val tag = l.tag
    val color = Color(tag.color)
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).then(if (past) Modifier.alpha(0.55f) else Modifier),
        colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.14f)),
        border = androidx.compose.foundation.BorderStroke(2.dp, color),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    tag.label, color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(color.copy(alpha = 0.18f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
                Spacer(Modifier.padding(start = 8.dp))
                val days = ChronoUnit.DAYS.between(today, l.date)
                Text(
                    l.date.format(EVENT_DAY) + if (!past) when (days) {
                        0L -> " · сегодня"
                        1L -> " · завтра"
                        else -> " · через $days дн."
                    } else "",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            Text(l.subject, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text("🕘 ${l.start}–${l.end}" + if (l.room.isNotBlank()) "   📍 ${l.room}" else "", style = MaterialTheme.typography.bodyMedium)
            if (l.teacher.isNotBlank()) Text("👤 ${l.teacher}", style = MaterialTheme.typography.bodySmall)
        }
    }
}
