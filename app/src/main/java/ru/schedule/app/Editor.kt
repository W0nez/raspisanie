package ru.schedule.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

data class EditorState(val lesson: Lesson, val isNew: Boolean)

val DMY: DateTimeFormatter = DateTimeFormatter.ofPattern("d.M.yyyy")
private val TIME_RE = Regex("^\\s*(\\d{1,2})[:.](\\d{2})\\s*$")

fun parseTime(s: String): LocalTime? {
    val m = TIME_RE.find(s) ?: return null
    val h = m.groupValues[1].toInt()
    val mi = m.groupValues[2].toInt()
    return if (h in 0..23 && mi in 0..59) LocalTime.of(h, mi) else null
}

fun parseDate(s: String): LocalDate? = try {
    LocalDate.parse(s.trim(), DMY)
} catch (e: Exception) {
    null
}

val STD_TIMES: Map<Int, Pair<LocalTime, LocalTime>> = mapOf(
    1 to (LocalTime.of(8, 30) to LocalTime.of(10, 0)),
    2 to (LocalTime.of(10, 15) to LocalTime.of(11, 45)),
    3 to (LocalTime.of(12, 0) to LocalTime.of(13, 30)),
    4 to (LocalTime.of(14, 15) to LocalTime.of(15, 45)),
    5 to (LocalTime.of(16, 0) to LocalTime.of(17, 30)),
    6 to (LocalTime.of(17, 40) to LocalTime.of(19, 5)),
    7 to (LocalTime.of(19, 15) to LocalTime.of(20, 40)),
)

/** Время пар: типичное по загруженным данным, а для недостающих (например, 7-й) — стандартное. */
fun computeDefaults(lessons: List<Lesson>): Map<Int, Pair<LocalTime, LocalTime>> {
    val fromData = lessons.filter { it.num > 0 }.groupBy { it.num }.mapNotNull { (n, list) ->
        val best = list.groupingBy { it.start to it.end }.eachCount().maxByOrNull { it.value }?.key
        if (best != null) n to best else null
    }.toMap()
    return STD_TIMES + fromData
}

fun newLessonFor(defaults: Map<Int, Pair<LocalTime, LocalTime>>, d: LocalDate, dayList: List<Lesson>): Lesson {
    val n = ((dayList.filter { it.num > 0 }.maxOfOrNull { it.num } ?: 0) + 1).coerceAtMost(7)
    val t = defaults[n] ?: (LocalTime.of(8, 30) to LocalTime.of(10, 0))
    return Lesson(d, n, t.first, t.second, "", "практика", "", "", "")
}

/** Экзамен / зачёт вне сетки пар (номер пары 0). */
fun newEvent(d: LocalDate): Lesson =
    Lesson(d, 0, LocalTime.of(9, 0), LocalTime.of(11, 0), "", "экзамен", "", "", "", mark = "EXAM")

@Composable
fun LessonEditor(
    st: EditorState,
    defaults: Map<Int, Pair<LocalTime, LocalTime>>,
    canRevert: Boolean,
    onSave: (Lesson) -> Unit,
    onDelete: () -> Unit,
    onRevert: () -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val l = st.lesson
    var subject by remember { mutableStateOf(l.subject) }
    var kind by remember { mutableStateOf(l.kind) }
    var teacher by remember { mutableStateOf(l.teacher) }
    var room by remember { mutableStateOf(l.room) }
    var num by remember { mutableStateOf(l.num.toString()) }
    var start by remember { mutableStateOf(l.start.toString()) }
    var end by remember { mutableStateOf(l.end.toString()) }
    var date by remember { mutableStateOf(l.date.format(DMY)) }
    var mark by remember { mutableStateOf(l.mark) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }

    fun save() {
        val d = parseDate(date)
        val s = parseTime(start)
        val e = parseTime(end)
        val n = num.trim().toIntOrNull()
        val msg: String? = when {
            subject.isBlank() -> "Укажите предмет"
            d == null -> "Дата в формате 08.12.2026"
            n == null || n !in 0..12 -> "Номер пары — от 0 до 12"
            s == null || e == null -> "Время в формате 08:30"
            !s.isBefore(e) -> "Начало должно быть раньше конца"
            else -> null
        }
        if (msg != null) {
            error = msg
        } else {
            onSave(
                l.copy(
                    date = d!!, num = n!!, start = s!!, end = e!!,
                    subject = subject.trim(), kind = kind.trim(), teacher = teacher.trim(), room = room.trim(),
                    mark = mark,
                    id = if (st.isNew) Store.newId() else l.key,
                ),
            )
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (st.isNew) "Новая пара" else "Изменить пару") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("📚 Выбрать предмет и преподавателя")
                }
                OutlinedTextField(
                    subject, { subject = it }, label = { Text("Предмет") },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                OutlinedTextField(teacher, { teacher = it }, label = { Text("Преподаватель") }, modifier = Modifier.fillMaxWidth())
                val suggestions = remember(subject) { if (subject.isBlank()) emptyList() else Store.teachersFor(ctx, subject) }
                if (teacher.isBlank() && suggestions.isNotEmpty()) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        suggestions.forEach { t -> AssistChip(onClick = { teacher = t }, label = { Text(t) }) }
                    }
                }
                OutlinedTextField(date, { date = it }, label = { Text("Дата (08.12.2026)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Номер пары («—» — вне сетки, например экзамен)", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (i in 0..7) {
                        FilterChip(
                            selected = num == i.toString(),
                            onClick = {
                                num = i.toString()
                                defaults[i]?.let { start = it.first.toString(); end = it.second.toString() }
                            },
                            label = { Text(if (i == 0) "—" else "$i") },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(start, { start = it }, label = { Text("Начало") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(end, { end = it }, label = { Text("Конец") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(kind, { kind = it }, label = { Text("Вид занятия (практика, экзамен…)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(room, { room = it }, label = { Text("Аудитория / место") }, modifier = Modifier.fillMaxWidth())
                Text("Выделение", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "Авто" to "", "Обычная" to "NORMAL", "Практика" to "PRACTICE",
                        "Зачёт" to "CREDIT", "Диф. зачёт" to "DIFF", "Экзамен" to "EXAM",
                    ).forEach { (label, value) ->
                        FilterChip(selected = mark == value, onClick = { mark = value }, label = { Text(label) })
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp)) }
                if (!st.isNew) {
                    Row {
                        TextButton(onClick = { if (confirmDelete) onDelete() else confirmDelete = true }) {
                            Text(if (confirmDelete) "Точно удалить?" else "🗑 Удалить", color = MaterialTheme.colorScheme.error)
                        }
                        if (canRevert) TextButton(onClick = onRevert) { Text("↩ Как в файле") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { save() }) { Text("Сохранить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )

    if (picking) {
        DirectoryDialog(
            entries = remember { Store.directory(ctx) },
            onPick = { e ->
                subject = e.subject
                if (e.teacher.isNotBlank()) teacher = e.teacher
                picking = false
            },
            onDismiss = { picking = false },
        )
    }
}

/** Сводка «предмет — преподаватели». С onPick работает как выбор, без него — просто справка. */
@Composable
fun DirectoryDialog(entries: List<DirEntry>, onPick: ((DirEntry) -> Unit)?, onDismiss: () -> Unit) {
    var q by remember { mutableStateOf("") }
    val grouped = remember(entries, q) {
        entries.filter { q.isBlank() || it.subject.contains(q, true) || it.teacher.contains(q, true) }
            .groupBy { it.subject }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (onPick != null) "Выберите предмет и преподавателя" else "Предметы и преподаватели") },
        text = {
            Column {
                OutlinedTextField(q, { q = it }, label = { Text("Поиск") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                if (grouped.isEmpty()) Text("Пока ничего нет — загрузите расписание или добавьте пары.")
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    grouped.forEach { (subj, list) ->
                        item {
                            Text(
                                subj,
                                Modifier.fillMaxWidth().clickable { onPick?.invoke(DirEntry(subj, "")) }.padding(top = 10.dp, bottom = 2.dp),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        items(list.filter { it.teacher.isNotBlank() }) { e ->
                            Text(
                                "👤 ${e.teacher}",
                                Modifier.fillMaxWidth().clickable { onPick?.invoke(e) }.padding(vertical = 6.dp, horizontal = 8.dp),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } },
    )
}
