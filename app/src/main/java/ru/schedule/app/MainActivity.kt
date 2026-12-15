package ru.schedule.app

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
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
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { App() }
    }
}

private const val TAB_SCHEDULE = 0
private const val TAB_HOMEWORK = 1
private const val TAB_SESSION = 2
private const val TAB_SETTINGS = 3

@Composable
fun App() {
    val ctx = LocalContext.current
    var look by remember { mutableStateOf(Prefs.app(ctx)) }
    var lessons by remember { mutableStateOf(Store.lessons(ctx)) }
    var hw by remember { mutableStateOf(Store.allHomework(ctx)) }
    var sessions by remember { mutableStateOf(Store.sessions(ctx)) }
    var tab by remember { mutableIntStateOf(TAB_SCHEDULE) }
    var hwTick by remember { mutableIntStateOf(0) }
    var editor by remember { mutableStateOf<EditorState?>(null) }
    var hwSheet by remember { mutableStateOf<Lesson?>(null) }
    var update by remember { mutableStateOf<UpdateInfo?>(null) }
    val scope = rememberCoroutineScope()

    fun afterChange() {
        scope.launch {
            Refresh.all(ctx)
            Notifier.run(ctx)
            Refresh.scheduleNext(ctx)
        }
    }

    fun reload() {
        lessons = Store.lessons(ctx)
        hw = Store.allHomework(ctx)
        hwTick++
        afterChange()
    }

    LaunchedEffect(look.subgroup, look.showPracticeTag, look.rollover, look.rolloverHour) { Refresh.all(ctx); Refresh.scheduleNext(ctx) }
    LaunchedEffect(look.notify, look.notifyDays, look.hwRemind) { Notifier.run(ctx); Refresh.scheduleNext(ctx) }

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        Notifier.run(ctx)
    }
    LaunchedEffect(look.notify) {
        if (look.notify && Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(Unit) {
        if (Updater.shouldAutoCheck(ctx)) {
            val r = withContext(Dispatchers.IO) { runCatching { Updater.check(ctx) } }
            Updater.markChecked(ctx)
            update = r.getOrNull()
        }
    }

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
                    reload()
                    toast(ctx, "Загружено пар: ${list.size} (${list.first().date.format(SHORT)} – ${list.last().date.format(SHORT)})")
                }
            }.onFailure { toast(ctx, "Не удалось прочитать файл: ${it.message}") }
        }
    }
    val openFile = {
        picker.launch(
            arrayOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/octet-stream", "*/*"),
        )
    }

    val defaults = remember(lessons) { computeDefaults(lessons) }
    val hasHw = remember(hwTick, lessons) { Store.hasAnyHomework(ctx) }
    val entries = remember(hwTick, lessons) { if (hasHw) Store.hwEntries(ctx) else emptyList() }
    val tabIds = if (hasHw) listOf(TAB_SCHEDULE, TAB_HOMEWORK, TAB_SESSION, TAB_SETTINGS) else listOf(TAB_SCHEDULE, TAB_SESSION, TAB_SETTINGS)
    val curTab = if (tab in tabIds) tab else TAB_SCHEDULE

    AppTheme(look) {
        val bgColor = MaterialTheme.colorScheme.background
        val brush = if (look.gradient) {
            Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = 0.22f).compositeOver(bgColor), bgColor))
        } else SolidColor(bgColor)
        Scaffold(
            bottomBar = {
                NavigationBar {
                    tabIds.forEach { id ->
                        val (emoji, label) = when (id) {
                            TAB_SCHEDULE -> "📅" to "Пары"
                            TAB_HOMEWORK -> "📝" to "Домашка"
                            TAB_SESSION -> "🎓" to "Сессия"
                            else -> "⚙️" to "Настройки"
                        }
                        NavigationBarItem(selected = curTab == id, onClick = { tab = id }, icon = { Text(emoji) }, label = { Text(label, maxLines = 1) })
                    }
                }
            },
        ) { pad ->
            Column(Modifier.padding(pad).fillMaxSize().background(brush)) {
                update?.let { u ->
                    Card(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    ) {
                        Row(Modifier.padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Доступна новая версия: ${u.name}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            TextButton(onClick = { Updater.openUrl(ctx, u.url) }) { Text("Скачать") }
                            TextButton(onClick = { update = null }) { Text("✕") }
                        }
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (curTab) {
                        TAB_SCHEDULE -> ScheduleScreen(
                            lessons, hw, look, sessions, defaults, hwTick, openFile,
                            onOpenHomework = { hwSheet = it },
                            onOpenEditor = { editor = it },
                        )
                        TAB_HOMEWORK -> HomeworkScreen(
                            entries,
                            onOpen = { hwSheet = it },
                            onToggleDone = { e ->
                                Store.setHwMeta(ctx, e.lesson, e.meta.copy(done = !e.meta.done))
                                hwTick++
                                afterChange()
                            },
                        )
                        TAB_SESSION -> SessionScreen(
                            lessons, sessions,
                            onSessions = {
                                sessions = it
                                Store.saveSessions(ctx, it)
                                afterChange()
                            },
                            onAddEvent = { editor = EditorState(newEvent(LocalDate.now()), true) },
                            onEdit = { editor = EditorState(it, false) },
                        )
                        else -> SettingsScreen(
                            look,
                            onChange = { look = it; Prefs.saveApp(ctx, it) },
                            onResetEdits = { Store.resetEdits(ctx); reload() },
                        )
                    }
                }
            }
        }

        editor?.let { st ->
            LessonEditor(
                st = st,
                defaults = defaults,
                canRevert = !st.isNew && Store.canRevert(ctx, st.lesson),
                onSave = { Store.saveLesson(ctx, it); reload(); editor = null },
                onDelete = { Store.deleteLesson(ctx, st.lesson); reload(); editor = null },
                onRevert = { Store.revertLesson(ctx, st.lesson); reload(); editor = null },
                onDismiss = { editor = null },
            )
        }

        hwSheet?.let { l ->
            HomeworkSheet(
                l = l,
                onSave = { text, meta ->
                    Store.saveHomework(ctx, l, text, meta)
                    reload()
                    hwSheet = null
                },
                onEditLesson = { editor = EditorState(l, false); hwSheet = null },
                onClear = { Store.clearHomework(ctx, l); reload(); hwSheet = null },
                onChanged = { hwTick++ },
                onDismiss = { hwSheet = null; reload() },
            )
        }
    }
}

@Composable
fun ScheduleScreen(
    lessons: List<Lesson>,
    hw: Map<String, String>,
    look: AppLook,
    sessions: List<SessionPeriod>,
    defaults: Map<Int, Pair<LocalTime, LocalTime>>,
    hwTick: Int,
    onImport: () -> Unit,
    onOpenHomework: (Lesson) -> Unit,
    onOpenEditor: (EditorState) -> Unit,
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
                "Загрузите Excel-файл с расписанием (.xlsx) — приложение само разберёт даты, время, пары и аудитории. " +
                    "Или добавьте пары вручную.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(20.dp))
            Button(onClick = onImport) { Text("Загрузить расписание") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { onOpenEditor(EditorState(newLessonFor(defaults, today, emptyList()), true)) }) {
                Text("Добавить пару вручную")
            }
        }
        return
    }

    // «День самоподготовки» — это не пара
    val visibleAll = remember(lessons, look.subgroup) { lessons.filter { it.visible(look.subgroup) && !it.isStudy } }
    val studyDays = remember(lessons) { lessons.filter { it.isStudy }.map { it.date }.toSet() }
    val lessonDates = remember(visibleAll) { visibleAll.map { it.date }.toSet() }
    val dayTag: Map<LocalDate, Tag> = remember(visibleAll) {
        visibleAll.filter { it.tag.loud }.groupBy { it.date }
            .mapValues { (_, v) -> v.map { it.tag }.maxByOrNull { it.ordinal } ?: Tag.NORMAL }
    }
    val first = minOf(lessons.first().date, today)
    val last = maxOf(lessons.last().date, today)
    val days = remember(first, last) {
        generateSequence(first) { it.plusDays(1) }.takeWhile { !it.isAfter(last) }.toList()
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = maxOf(0, days.indexOf(today) - 2))
    val dayLessons = visibleAll.filter { it.date == selected }
    val next = if (selected == today) dayLessons.firstOrNull { it.startDt > now } else null
    val session = sessions.firstOrNull { !selected.isBefore(it.start) && !selected.isAfter(it.end) }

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
            TextButton(onClick = { onOpenEditor(EditorState(newLessonFor(defaults, selected, dayLessons), true)) }) { Text("＋ Пара") }
            TextButton(onClick = onImport) { Text("📄 Файл") }
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = selected == today, onClick = { selected = today }, label = { Text("Сегодня") })
            FilterChip(selected = selected == today.plusDays(1), onClick = { selected = today.plusDays(1) }, label = { Text("Завтра") })
        }
        LazyRow(state = listState, contentPadding = PaddingValues(horizontal = 16.dp)) {
            items(days) { d ->
                DayChip(
                    d, d == selected, d == today, d in lessonDates, dayTag[d],
                    sessions.any { !d.isBefore(it.start) && !d.isAfter(it.end) },
                ) { selected = d }
            }
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (session != null) {
                item {
                    Card(
                        Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                    ) {
                        Text(
                            "🎓 ${session.title.ifBlank { "Сессия" }} · до ${session.end.format(SHORT)}",
                            Modifier.padding(14.dp),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
            if (dayLessons.isEmpty()) {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Text(
                            if (selected in studyDays) "Пар нет · день самоподготовки" else "Пар нет 🎉",
                            Modifier.padding(20.dp), style = MaterialTheme.typography.titleMedium,
                        )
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
                LessonCard(
                    l, state, now, hw[l.key].orEmpty(), hwTick, look.showTeacher, look.showPracticeTag,
                    Store.isEdited(LocalContext.current, l),
                ) { onOpenHomework(l) }
            }
        }
    }
}

@Composable
private fun DayChip(
    d: LocalDate, selected: Boolean, today: Boolean, has: Boolean,
    tag: Tag?, session: Boolean, onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val bg = when {
        selected -> cs.primary
        session -> cs.tertiaryContainer
        else -> cs.surfaceVariant.copy(alpha = 0.6f)
    }
    val fg = when {
        selected -> cs.onPrimary
        session -> cs.onTertiaryContainer
        else -> cs.onSurfaceVariant
    }
    val dot = if (tag != null && tag != Tag.NORMAL) Color(tag.color) else fg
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
        Text(if (has) "●" else " ", color = dot, fontSize = if (tag != null && tag != Tag.NORMAL) 11.sp else 8.sp)
    }
}

/** state: 0 обычная, 1 идёт сейчас, 2 следующая, 3 уже прошла */
@Composable
private fun LessonCard(
    l: Lesson, state: Int, now: LocalDateTime, hw: String, hwTick: Int,
    showTeacher: Boolean, showPracticeTag: Boolean, edited: Boolean, onClick: () -> Unit,
) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val tag = l.tag
    val tagColor = Color(tag.color)
    val practiceOn = tag == Tag.PRACTICE && showPracticeTag
    val showTag = tag != Tag.NORMAL && (tag != Tag.PRACTICE || showPracticeTag)
    val attCount = remember(l, hwTick) { Store.attachmentCount(ctx, l) }
    val hwType = remember(l, hwTick) { Store.hwMeta(ctx, l).type }
    val container = when {
        state == 1 -> cs.primaryContainer
        tag.loud -> tagColor.copy(alpha = 0.14f).compositeOver(cs.surfaceVariant)
        practiceOn -> tagColor.copy(alpha = 0.14f).compositeOver(cs.surfaceVariant)
        else -> cs.surfaceVariant.copy(alpha = 0.7f)
    }
    val border = when {
        state == 1 -> BorderStroke(2.dp, cs.primary)
        tag.loud -> BorderStroke(2.dp, tagColor)
        practiceOn -> BorderStroke(1.dp, tagColor.copy(alpha = 0.75f))
        else -> null
    }
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().then(if (state == 3) Modifier.alpha(0.55f) else Modifier),
        colors = CardDefaults.cardColors(containerColor = container),
        border = border,
    ) {
        Row(Modifier.padding(14.dp)) {
            Column(Modifier.width(64.dp)) {
                Text(if (l.num > 0) "${l.num}" else "🎓", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = cs.primary)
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
                if (showTag) {
                    Text(
                        tag.label, color = tagColor, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .padding(vertical = 2.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(tagColor.copy(alpha = 0.18f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                Text(
                    l.subject + if (edited) "  ✎" else "",
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                )
                val line = listOf(l.room, l.note, l.kind).filter { it.isNotBlank() }.joinToString(" · ")
                if (line.isNotBlank()) Text(line, style = MaterialTheme.typography.bodyMedium)
                if (showTeacher && l.teacher.isNotBlank()) Text(l.teacher, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(4.dp))
                if (hw.isNotBlank() || attCount > 0) {
                    Text(
                        (if (hw.isNotBlank()) "📝 $hw" else "📝 домашнее задание") + if (attCount > 0) "  📎$attCount" else "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(hwType.color),
                    )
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
fun SettingsScreen(
    look: AppLook,
    onChange: (AppLook) -> Unit,
    onResetEdits: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmReset by remember { mutableStateOf(false) }
    var showDir by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var info by remember { mutableStateOf<UpdateInfo?>(null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Настройки", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)

        Spacer(Modifier.height(12.dp))
        Text("Виджеты", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            "После добавления откроется настройка: цвет, прозрачность («стекло»), скругление, размер текста. " +
                "Изменить потом — долгое нажатие на виджете.",
            style = MaterialTheme.typography.bodySmall,
        )
        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { pin(ctx, NowReceiver::class.java) }) { Text("Сейчас") }
            OutlinedButton(onClick = { pin(ctx, TodayReceiver::class.java) }) { Text("Сегодня") }
            OutlinedButton(onClick = { pin(ctx, TomorrowReceiver::class.java) }) { Text("Завтра") }
        }
        SwitchRow("Вечером показывать расписание на завтра", look.rollover) { onChange(look.copy(rollover = it)) }
        if (look.rollover) {
            SliderRow("Время переключения", look.rolloverHour.toFloat(), 15f..23f, "${look.rolloverHour}:00") {
                onChange(look.copy(rolloverHour = it.toInt()))
            }
        }

        Spacer(Modifier.height(16.dp))
        Text("Уведомления", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        SwitchRow("Напоминать о зачётах, сессии и сроках ДЗ", look.notify) { onChange(look.copy(notify = it)) }
        if (look.notify) {
            SliderRow("О зачётах, экзаменах и сессии — за", look.notifyDays.toFloat(), 1f..30f, "${look.notifyDays} дн.") {
                onChange(look.copy(notifyDays = it.toInt()))
            }
            SliderRow(
                "О сдаче домашнего задания — за", look.hwRemind.toFloat(), 0f..7f,
                if (look.hwRemind == 0) "не напоминать" else "${look.hwRemind} дн.",
            ) { onChange(look.copy(hwRemind = it.toInt())) }
            Text("Уведомления приходят в 9:00.", style = MaterialTheme.typography.bodySmall)
        }

        Spacer(Modifier.height(16.dp))
        Text("Оформление", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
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
        SwitchRow("Выделять практики (цвет и метка)", look.showPracticeTag) { onChange(look.copy(showPracticeTag = it)) }
        Text(
            "Зачёты, диф. зачёты и экзамены выделяются всегда: цветной рамкой в приложении и цветом в виджетах.",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(8.dp))
        Text("Моя подгруппа (для лаб. работ «1п/гр», «2п/гр»)", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Все", "1 подгруппа", "2 подгруппа").forEachIndexed { i, s ->
                FilterChip(selected = look.subgroup == i, onClick = { onChange(look.copy(subgroup = i)) }, label = { Text(s) })
            }
        }

        Spacer(Modifier.height(16.dp))
        Text("Расписание", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        OutlinedButton(onClick = { showDir = true }) { Text("📚 Предметы и преподаватели") }
        Text(
            "Ваши изменения и добавленные пары сохраняются при загрузке нового файла.",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedButton(
            onClick = { if (confirmReset) { onResetEdits(); confirmReset = false } else confirmReset = true },
            modifier = Modifier.padding(top = 4.dp),
        ) { Text(if (confirmReset) "Точно сбросить все правки?" else "Сбросить все мои правки") }

        Spacer(Modifier.height(16.dp))
        Text("Обновления", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            "Установлена версия ${Updater.installedName(ctx)} (сборка ${Updater.installedCode(ctx)}). " +
                "Новая версия ставится поверх, данные сохраняются.",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedButton(
            onClick = {
                status = "Проверяю…"
                scope.launch {
                    val r = withContext(Dispatchers.IO) { runCatching { Updater.check(ctx) } }
                    r.onSuccess {
                        info = it
                        status = if (it == null) "У вас последняя версия" else "Доступна версия ${it.name}"
                    }.onFailure { status = "Не удалось проверить: ${it.message}" }
                }
            },
            modifier = Modifier.padding(top = 4.dp),
        ) { Text("Проверить обновления") }
        if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodyMedium)
        info?.let { u -> Button(onClick = { Updater.openUrl(ctx, u.url) }) { Text("Скачать и установить") } }

        Spacer(Modifier.height(16.dp))
        Text("Автор", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        OutlinedButton(
            onClick = { Updater.openUrl(ctx, "https://github.com/W0nez/raspisanie") },
            modifier = Modifier.padding(top = 4.dp),
        ) { Text("GitHub — W0nez/raspisanie") }
        Spacer(Modifier.height(24.dp))
    }

    if (showDir) DirectoryDialog(Store.directory(ctx), null) { showDir = false }
}
