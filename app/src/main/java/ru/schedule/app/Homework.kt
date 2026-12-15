package ru.schedule.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private val DUE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, d MMMM", RU)

/** Шторка домашнего задания: текст, тип (важность), срок сдачи, файлы. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeworkSheet(
    l: Lesson,
    onSave: (text: String, meta: HwMeta) -> Unit,
    onEditLesson: () -> Unit,
    onClear: () -> Unit,
    onChanged: () -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val initialMeta = remember(l) { Store.hwMeta(ctx, l) }
    var text by remember(l) { mutableStateOf(Store.homework(ctx, l)) }
    var type by remember(l) { mutableStateOf(initialMeta.type) }
    var dueText by remember(l) { mutableStateOf(initialMeta.due?.format(DMY) ?: "") }
    var done by remember(l) { mutableStateOf(initialMeta.done) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    val atts = remember(l, tick) { Store.attachments(ctx, l) }
    var viewing by remember { mutableStateOf<Att?>(null) }
    var saving by remember { mutableStateOf<Att?>(null) }
    val autoDue = remember(l) { Store.dueFor(ctx, l, HwMeta()) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val a = withContext(Dispatchers.IO) {
                    try {
                        Store.addAttachment(ctx, l, uri)
                    } catch (e: Exception) {
                        null
                    }
                }
                if (a == null) {
                    toast(ctx, "Не удалось прикрепить файл (максимум 25 МБ)")
                } else {
                    tick++
                    onChanged()
                }
            }
        }
    }

    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val a = saving
        if (uri != null && a != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    try {
                        ctx.contentResolver.openOutputStream(uri)!!.use { out ->
                            Store.attFile(ctx, a).inputStream().use { it.copyTo(out) }
                        }
                        true
                    } catch (e: Exception) {
                        false
                    }
                }
                toast(ctx, if (ok) "Файл сохранён" else "Не удалось сохранить файл")
            }
        }
    }

    fun save() {
        val due: LocalDate? = if (dueText.isBlank()) null else parseDate(dueText)
        if (dueText.isNotBlank() && due == null) {
            error = "Дата сдачи в формате 10.12.2026 или оставьте пустой"
            return
        }
        onSave(text, HwMeta(type, due, done))
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
        ) {
            Text(l.subject, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            val numText = if (l.num > 0) " · ${l.num} пара" else ""
            Text(
                l.date.format(DUE_FMT) + numText + " · ${l.start}" +
                    if (l.teacher.isNotBlank()) "\n👤 ${l.teacher}" else "",
                style = MaterialTheme.typography.bodyMedium,
            )

            Spacer(Modifier.height(12.dp))
            Text("Важность / вид", style = MaterialTheme.typography.labelLarge)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                HwType.values().forEach { t ->
                    FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t.label) })
                }
            }

            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = dueText, onValueChange = { dueText = it },
                label = { Text("Сдать до (пусто — к следующей паре: ${autoDue.format(DMY)})") },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = text, onValueChange = { text = it },
                label = { Text("Домашнее задание") }, minLines = 3,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )

            Spacer(Modifier.height(8.dp))
            atts.forEach { a ->
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(
                        "📎 ${a.name}",
                        Modifier.fillMaxWidth().clickable { viewing = a },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Row {
                        TextButton(onClick = { viewing = a }) { Text("Открыть") }
                        TextButton(onClick = { saving = a; saver.launch(a.name) }) { Text("Скачать") }
                        TextButton(onClick = {
                            Store.removeAttachment(ctx, l, a)
                            tick++
                            onChanged()
                        }) { Text("Удалить") }
                    }
                }
            }
            OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text("📎 Прикрепить файл") }

            SwitchRow("Выполнено", done) { done = it }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { save() }) { Text("Сохранить") }
                TextButton(onClick = onEditLesson) { Text("✎ Пара") }
                TextButton(onClick = { if (confirmClear) onClear() else confirmClear = true }) {
                    Text(if (confirmClear) "Точно удалить?" else "🗑 Удалить ДЗ", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    viewing?.let { a ->
        AttachmentViewer(
            att = a,
            file = Store.attFile(ctx, a),
            onDownload = { saving = a; saver.launch(a.name) },
            onClose = { viewing = null },
        )
    }
}

@Composable
fun HomeworkScreen(
    entries: List<HwEntry>,
    onOpen: (Lesson) -> Unit,
    onToggleDone: (HwEntry) -> Unit,
) {
    val today = LocalDate.now()
    val active = entries.filter { !it.meta.done }
    val overdue = active.filter { it.due.isBefore(today) }.sortedBy { it.due }
    val upcoming = active.filter { !it.due.isBefore(today) }
        .sortedWith(compareBy<HwEntry> { it.due }.thenByDescending { it.meta.type.priority })
    val finished = entries.filter { it.meta.done }.sortedByDescending { it.due }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Домашние задания", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            "Нажмите на задание, чтобы открыть его, поменять срок и важность или посмотреть файлы.",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(8.dp))
        if (overdue.isNotEmpty()) {
            Text("Просрочено", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
            overdue.forEach { HwCard(it, today, false, onOpen, onToggleDone) }
        }
        if (upcoming.isNotEmpty()) {
            Text("Предстоящие", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge)
            upcoming.forEach { HwCard(it, today, false, onOpen, onToggleDone) }
        }
        if (overdue.isEmpty() && upcoming.isEmpty()) {
            Text("Невыполненных заданий нет 🎉", Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.titleMedium)
        }
        if (finished.isNotEmpty()) {
            Text("Выполненные", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.labelLarge)
            finished.forEach { HwCard(it, today, true, onOpen, onToggleDone) }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun HwCard(e: HwEntry, today: LocalDate, finished: Boolean, onOpen: (Lesson) -> Unit, onToggleDone: (HwEntry) -> Unit) {
    val color = Color(e.meta.type.color)
    val days = ChronoUnit.DAYS.between(today, e.due)
    val left = when {
        finished -> "выполнено"
        days < 0 -> "просрочено на ${-days} дн."
        days == 0L -> "сегодня"
        days == 1L -> "завтра"
        else -> "через $days дн."
    }
    Card(
        onClick = { onOpen(e.lesson) },
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).then(if (finished) Modifier.alpha(0.55f) else Modifier),
        colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.10f).compositeOverSurface()),
    ) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(6.dp).fillMaxHeight().background(color))
            Column(Modifier.weight(1f).padding(12.dp)) {
                Text(
                    "Сдать: ${e.due.format(DUE_FMT)} · $left",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (days < 0 && !finished) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
                Text(e.lesson.subject, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (e.lesson.teacher.isNotBlank()) Text("👤 ${e.lesson.teacher}", style = MaterialTheme.typography.bodySmall)
                if (e.text.isNotBlank()) {
                    Text(e.text, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    Text(
                        e.meta.type.label, color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(color.copy(alpha = 0.18f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                    if (e.attCount > 0) Text("   📎 ${e.attCount}", style = MaterialTheme.typography.labelMedium)
                }
            }
            Checkbox(checked = e.meta.done, onCheckedChange = { onToggleDone(e) })
        }
    }
}

@Composable
private fun Color.compositeOverSurface(): Color = this.compositeOver(MaterialTheme.colorScheme.surfaceVariant)
