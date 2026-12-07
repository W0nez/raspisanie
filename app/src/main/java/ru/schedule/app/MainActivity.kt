package ru.schedule.app

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { App() }
    }
}

private fun toast(c: Context, s: String) = Toast.makeText(c, s, Toast.LENGTH_LONG).show()
private val FULL_DAY = DateTimeFormatter.ofPattern("EEEE, d MMMM", RU)
private val SHORT = DateTimeFormatter.ofPattern("d MMM", RU)

@Composable
fun App() {
    val ctx = LocalContext.current
    var look by remember { mutableStateOf(Prefs.app(ctx)) }
    var lessons by remember { mutableStateOf(Store.lessons(ctx)) }
    var hw by remember { mutableStateOf(Store.allHomework(ctx)) }
    var tab by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(look.subgroup) { Refresh.all(ctx) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val list = ctx.contentResolver.openInputStream(uri)!!.use { ScheduleParser.parse(it) }
                    if (list.isNotEmpty()) Store.merge(ctx, list)
                    list
                }
            }
            res.onSuccess { list ->
                if (list.isEmpty()) {
                    toast(ctx, "В файле не найдено пар. Это расписание в нужном формате?")
                } else {
                    lessons = Store.lessons(ctx)
                    toast(ctx, "Загружено пар: ${list.size} (${list.first().date.format(SHORT)} – ${list.last().date.format(SHORT)})")
                    Refresh.all(ctx)
                    Refresh.scheduleNext(ctx)
                }
            }.onFailure { toast(ctx, "Не удалось прочитать файл: ${it.message}") }
        }
    }
    val openFile = {
        picker.launch(arrayOf(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/octet-stream", "*/*",
        ))
    }

    AppTheme(look) {
        val bgColor = MaterialTheme.colorScheme.background
        val brush = if (look.gradient) {
            Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = 0.22f).compositeOver(bgColor), bgColor))
        } else SolidColor(bgColor)
        Scaffold(
            bottomBar = {
                NavigationBar {
                    listOf("📅" to "Расписание", "🧩" to "Виджеты", "🎨" to "Настройки").forEachIndexed { i, (e, l) ->
                        NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Text(e) }, label = { Text(l) })
                    }
                }
            },
        ) { pad ->
            Box(Modifier.padding(pad).fillMaxSize().background(brush)) {
                when (tab) {
                    0 -> ScheduleScreen(lessons, hw, look, openFile) { l, text ->
                        Store.setHomework(ctx, l, text)
                        hw = Store.allHomework(ctx)
                        scope.launch { Refresh.all(ctx) }
                    }
                    1 -> WidgetsScreen()
                    else -> SettingsScreen(look) { look = it; Prefs.saveApp(ctx, it) }
                }
            }
        }
    }
}

@Composable
fun ScheduleScreen(
    lessons: List<Lesson>,
    hw: Map<String, String>,
    look: AppLook,
    onImport: () -> Unit,
    onSaveHw: (Lesson, String) -> Unit,
) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(20_000)
            now = LocalDateTime.now()
        }
    }
    val today = now.toLocalDate()
    var selected by remember { mutableStateOf(LocalDate.now()) }
    var editing by remember { mutableStateOf<Lesson?>(null) }

    if (lessons.isEmpty()) {
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("📄", fontSize = 56.sp)
            Spacer(Modifier.height(12.dp))
            Text("Расписания пока нет", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(8.dp))
            Text(
                "Загрузите Excel-файл с расписанием (.xlsx) — приложение само разберёт даты, время, пары и аудитории.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(20.dp))
            Button(onClick = onImport) { Text("Загрузить расписание") }
        }
        return
    }

    val visibleAll = remember(lessons, look.subgroup) { lessons.filter { it.visible(look.subgroup) } }
    val lessonDates = remember(visibleAll) { visibleAll.map { it.date }.toSet() }
    val first = minOf(lessons.first().date, today)
    val last = maxOf(lessons.last().date, today)
    val days = remember(first, last) {
        generateSequence(first) { it.plusDays(1) }.takeWhile { !it.isAfter(last) }.toList()
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = maxOf(0, days.indexOf(today) - 2))
    val dayLessons = visibleAll.filter { it.date == selected }
    val next = if (selected == today) dayLessons.firstOrNull { it.startDt > now } else null

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                val title = when (selected) {
                    today -> "Сегодня"
                    today.plusDays(1) -> "Завтра"
                    today.minusDays(1) -> "Вчера"
                    else -> selected.format(DateTimeFormatter.ofPattern("EEEE", RU)).replaceFirstChar { it.uppercase() }
                }
                Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(selected.format(FULL_DAY), style = MaterialTheme.typography.bodyMedium)
            }
            TextButton(onClick = onImport) { Text("＋ Файл") }
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = selected == today, onClick = { selected = today }, label = { Text("Сегодня") })
            FilterChip(selected = selected == today.plusDays(1), onClick = { selected = today.plusDays(1) }, label = { Text("Завтра") })
        }
        LazyRow(state = listState, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp)) {
            items(days) { d ->
                DayChip(d, d == selected, d == today, d in lessonDates) { selected = d }
            }
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (dayLessons.isEmpty()) {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Text("Пар нет 🎉", Modifier.padding(20.dp), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
            items(dayLessons) { l ->
                val state = when {
                    selected != today -> 0
                    now >= l.startDt && now < l.endDt -> 1
                    l == next -> 2
                    now >= l.endDt -> 3
                    else -> 0
                }
                LessonCard(l, state, now, hw[l.key].orEmpty(), look.showTeacher) { editing = l }
            }
        }
    }

    editing?.let { l ->
        var text by remember(l) { mutableStateOf(hw[l.key].orEmpty()) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(l.subject) },
            text = {
                Column {
                    Text("${l.date.format(SHORT)} · ${l.num} пара · ${l.start}", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = text, onValueChange = { text = it },
                        label = { Text("Домашнее задание") }, minLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = { TextButton(onClick = { onSaveHw(l, text); editing = null }) { Text("Сохранить") } },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Отмена") } },
        )
    }
}

@Composable
private fun DayChip(d: LocalDate, selected: Boolean, today: Boolean, has: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val bg = if (selected) cs.primary else cs.surfaceVariant.copy(alpha = 0.6f)
    val fg = if (selected) cs.onPrimary else cs.onSurfaceVariant
    val shape = MaterialTheme.shapes.medium
    Column(
        Modifier
            .padding(end = 6.dp)
            .clip(shape)
            .background(bg)
            .then(if (today) Modifier.border(1.5.dp, cs.primary, shape) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(d.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, RU), color = fg, fontSize = 12.sp)
        Text(d.dayOfMonth.toString(), color = fg, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Text(if (has) "●" else " ", color = fg, fontSize = 8.sp)
    }
}

/** state: 0 обычная, 1 идёт сейчас, 2 следующая, 3 уже прошла */
@Composable
private fun LessonCard(l: Lesson, state: Int, now: LocalDateTime, hw: String, showTeacher: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().then(if (state == 3) Modifier.alpha(0.55f) else Modifier),
        colors = CardDefaults.cardColors(
            containerColor = if (state == 1) cs.primaryContainer else cs.surfaceVariant.copy(alpha = 0.7f),
        ),
        border = if (state == 1) BorderStroke(2.dp, cs.primary) else null,
    ) {
        Row(Modifier.padding(14.dp)) {
            Column(Modifier.width(64.dp)) {
                Text("${l.num}", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = cs.primary)
                Text(l.start.toString(), style = MaterialTheme.typography.labelMedium)
                Text(l.end.toString(), style = MaterialTheme.typography.labelMedium)
            }
            Column(Modifier.weight(1f)) {
                when (state) {
                    1 -> Text(
                        "Идёт сейчас · осталось ${ChronoUnit.MINUTES.between(now, l.endDt)} мин",
                        color = cs.primary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                    )
                    2 -> Text(
                        "Следующая · через ${ChronoUnit.MINUTES.between(now, l.startDt)} мин",
                        color = cs.primary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                    )
                }
                Text(l.subject, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                val line = listOf(l.room, l.note, l.kind).filter { it.isNotBlank() }.joinToString(" · ")
                if (line.isNotBlank()) Text(line, style = MaterialTheme.typography.bodyMedium)
                if (showTeacher && l.teacher.isNotBlank()) Text(l.teacher, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(4.dp))
                if (hw.isNotBlank()) {
                    Text("📝 $hw", style = MaterialTheme.typography.bodyMedium, color = cs.primary)
                } else {
                    Text("＋ домашнее задание", style = MaterialTheme.typography.labelSmall, color = cs.outline)
                }
            }
        }
    }
}

private fun pin(ctx: Context, cls: Class<*>) {
    val m = AppWidgetManager.getInstance(ctx)
    if (m.isRequestPinAppWidgetSupported) {
        m.requestPinAppWidget(ComponentName(ctx, cls), null, null)
    } else {
        toast(ctx, "Лаунчер не поддерживает быстрое добавление. Долгое нажатие на рабочем столе → Виджеты → Расписание.")
    }
}

@Composable
fun WidgetsScreen() {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Виджеты", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            "После добавления откроется настройка: цвет, прозрачность («стекло»), скругление, размер текста. " +
                "Изменить потом — долгое нажатие на виджете.",
            style = MaterialTheme.typography.bodyMedium,
        )
        listOf(
            Triple("Сейчас и дальше", "Какая пара идёт, до скольки, что потом", NowReceiver::class.java),
            Triple("Сегодня", "Весь список пар на сегодня", TodayReceiver::class.java),
            Triple("Завтра", "Весь список пар на завтра", TomorrowReceiver::class.java),
        ).forEach { (title, desc, cls) ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(desc, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { pin(ctx, cls) }) { Text("Добавить на экран") }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(look: AppLook, onChange: (AppLook) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Оформление", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text("Тема", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Системная", "Светлая", "Тёмная").forEachIndexed { i, s ->
                FilterChip(selected = look.mode == i, onClick = { onChange(look.copy(mode = i)) }, label = { Text(s) })
            }
        }
        ColorPicker("Акцентный цвет", look.accent) { onChange(look.copy(accent = it)) }
        SliderRow("Скругление углов", look.radius.toFloat(), 0f..32f, "${look.radius} dp") { onChange(look.copy(radius = it.toInt())) }
        SliderRow("Размер текста", look.scale, 0.8f..1.4f, "${(look.scale * 100).toInt()}%") { onChange(look.copy(scale = it)) }
        Text("Шрифт", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Обычный", "С засечками", "Моно").forEachIndexed { i, s ->
                FilterChip(selected = look.font == i, onClick = { onChange(look.copy(font = i)) }, label = { Text(s) })
            }
        }
        Spacer(Modifier.height(8.dp))
        SwitchRow("Градиентный фон", look.gradient) { onChange(look.copy(gradient = it)) }
        SwitchRow("Показывать преподавателя", look.showTeacher) { onChange(look.copy(showTeacher = it)) }
        Text("Моя подгруппа (для лаб. работ «1п/гр», «2п/гр»)", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Все", "1 подгруппа", "2 подгруппа").forEachIndexed { i, s ->
                FilterChip(selected = look.subgroup == i, onClick = { onChange(look.copy(subgroup = i)) }, label = { Text(s) })
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
