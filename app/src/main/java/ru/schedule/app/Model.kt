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
