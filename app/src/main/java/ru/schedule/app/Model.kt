package ru.schedule.app

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Locale

val RU: Locale = Locale.forLanguageTag("ru")

enum class Tag(val label: String, val color: Int, val loud: Boolean) {
    NORMAL("", 0, false),
    PRACTICE("ПРАКТИКА", 0xFF66BB6A.toInt(), false),
    CREDIT("ЗАЧЁТ", 0xFF42A5F5.toInt(), true),
    DIFF("ДИФ. ЗАЧЁТ", 0xFFFFA726.toInt(), true),
    EXAM("ЭКЗАМЕН", 0xFFEF5350.toInt(), true),
}

enum class HwType(val label: String, val color: Int, val priority: Int) {
    NORMAL("К следующей паре", 0xFF78909C.toInt(), 0),
    WORK("Практическая / лабораторная", 0xFF42A5F5.toInt(), 1),
    REPORT("Реферат / доклад", 0xFF26A69A.toInt(), 2),
    TEST("Контрольная / подготовка", 0xFFFFA726.toInt(), 3),
    PROJECT("Проектная деятельность", 0xFFAB47BC.toInt(), 4),
    COURSE("Курсовая / индивид. проект", 0xFFEF5350.toInt(), 5),
}

/** due == null — «к следующей паре по этому предмету» (считается автоматически). */
data class HwMeta(val type: HwType = HwType.NORMAL, val due: LocalDate? = null, val done: Boolean = false)

data class HwEntry(val lesson: Lesson, val text: String, val meta: HwMeta, val due: LocalDate, val attCount: Int)

val Lesson.isStudy: Boolean get() = subject.contains("самоподготовк", ignoreCase = true)

data class Att(val id: String, val name: String, val mime: String, val size: Long)

data class DirEntry(val subject: String, val teacher: String)

data class SessionPeriod(val start: LocalDate, val end: LocalDate, val title: String)

data class Lesson(
    val date: LocalDate,
    val num: Int,
    val start: LocalTime,
    val end: LocalTime,
    val subject: String,
    val kind: String,
    val teacher: String,
    val room: String,
    val note: String,
    val id: String = "",     // пусто у пар из файла; "u|..." у добавленных вручную
    val mark: String = "",   // ручная метка типа ("" = определить автоматически)
) {
    val key: String get() = id.ifEmpty { "$date|$num" }

    val tag: Tag
        get() {
            if (mark.isNotEmpty()) return Tag.values().firstOrNull { it.name == mark } ?: Tag.NORMAL
            val u = "$subject $kind".uppercase(RU).replace('Ё', 'Е')
            return when {
                u.contains("ЭКЗАМЕН") || u.contains("ЭКЗ.") -> Tag.EXAM
                u.contains("ДИФ") && u.contains("ЗАЧ") -> Tag.DIFF
                u.contains("ЗАЧЕТ") -> Tag.CREDIT
                u.contains("ПРАКТИК") -> Tag.PRACTICE
                else -> Tag.NORMAL
            }
        }
    val startDt: LocalDateTime get() = LocalDateTime.of(date, start)
    val endDt: LocalDateTime get() = LocalDateTime.of(date, end)
}

/** sub: 0 = все, 1 = первая подгруппа, 2 = вторая */
fun Lesson.visible(sub: Int): Boolean {
    val has1 = kind.contains("1п/гр")
    val has2 = kind.contains("2п/гр")
    return when (sub) {
        1 -> !(has2 && !has1)
        2 -> !(has1 && !has2)
        else -> true
    }
}

data class AppLook(
    val mode: Int = 0,                       // 0 система, 1 светлая, 2 тёмная
    val accent: Int = 0xFF6750A4.toInt(),
    val radius: Int = 18,
    val scale: Float = 1f,
    val font: Int = 0,                       // 0 обычный, 1 с засечками, 2 моно
    val gradient: Boolean = true,
    val showTeacher: Boolean = true,
    val subgroup: Int = 0,
    val showPracticeTag: Boolean = true,
    val rollover: Boolean = true,            // вечером виджеты переключаются на завтра
    val rolloverHour: Int = 20,
    val notify: Boolean = true,              // уведомления о зачётах, сессии и сроках ДЗ
    val notifyDays: Int = 7,                 // за сколько дней предупреждать о зачётах/сессии
    val hwRemind: Int = 1,                   // за сколько дней напоминать о сдаче ДЗ (0 — не напоминать)
)

data class WidgetLook(
    val bg: Int = 0xFF000000.toInt(),
    val alpha: Int = 40,                     // прозрачность фона, %
    val text: Int = 0xFFFFFFFF.toInt(),
    val accent: Int = 0xFF80CBC4.toInt(),
    val radius: Int = 22,
    val scale: Float = 1f,
    val teacher: Boolean = false,
    val homework: Boolean = true,
)
