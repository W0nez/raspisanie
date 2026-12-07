package ru.schedule.app

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Locale

val RU: Locale = Locale.forLanguageTag("ru")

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
) {
    val key: String get() = "$date|$num"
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
