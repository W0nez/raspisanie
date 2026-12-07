package ru.schedule.app

import java.io.InputStream
import java.time.LocalDate
import java.time.LocalTime

/**
 * Разбор расписания УрТИСИ: несколько блоков по 6 недель рядом.
 * В каждом блоке: слева колонка «ВРЕМЯ / №(время)», дальше пары колонок [дата-неделя | АУД.].
 * Строка с датами — над парами дня. Блоки находятся по ячейкам «ВРЕМЯ».
 */
object ScheduleParser {
    private val TIME = Regex("(\\d+)\\s*\\(\\s*(\\d{1,2}:\\d{2})\\s*-\\s*(\\d{1,2}:\\d{2})\\s*\\)")
    private val EPOCH = LocalDate.of(1899, 12, 30)

    fun parse(input: InputStream): List<Lesson> = parseGrid(XlsxReader.read(input))

    fun parseGrid(g: Map<Long, Cell>): List<Lesson> {
        if (g.isEmpty()) return emptyList()
        fun cell(r: Int, c: Int) = g[XlsxReader.key(r, c)]
        fun str(r: Int, c: Int): String? = cell(r, c)?.text?.takeIf { it.isNotBlank() }
        fun date(r: Int, c: Int): LocalDate? {
            val n = cell(r, c)?.num ?: return null
            return if (n in 30000.0..80000.0) EPOCH.plusDays(n.toLong()) else null
        }

        val maxRow = g.keys.maxOf { (it / 1000).toInt() }
        val maxCol = g.keys.maxOf { (it % 1000).toInt() }
        val starts = g.filter { it.value.text?.trim() == "ВРЕМЯ" }
            .keys.map { (it % 1000).toInt() }.distinct().sorted()

        val out = ArrayList<Lesson>()
        for ((bi, c0) in starts.withIndex()) {
            val end = if (bi + 1 < starts.size) starts[bi + 1] - 1 else maxCol
            val weeks = (end - (c0 + 2) + 1) / 2
            var dateRow = -1
            for (r in 0..maxRow) {
                val m = str(r, c0 + 1)?.let { TIME.find(it) }
                if (m != null) {
                    if (dateRow < 0) continue
                    for (k in 0 until weeks) {
                        val dc = c0 + 2 + 2 * k
                        val d = date(dateRow, dc) ?: continue
                        val txt = str(r, dc) ?: continue
                        out += makeLesson(d, m, txt, str(r, dc + 1))
                    }
                } else if ((0 until weeks).any { date(r, c0 + 2 + 2 * it) != null }) {
                    dateRow = r
                }
            }
        }
        return out.sortedWith(compareBy({ it.date }, { it.num }))
    }

    private fun lt(s: String): LocalTime {
        val (h, m) = s.split(":")
        return LocalTime.of(h.toInt(), m.toInt())
    }

    private val NAME_FIX = Regex("([а-яё])([А-ЯЁ]\\.)")
    private val TEACHER_PREFIX = Regex("^(преподаватель\\s+)?((высш\\.|1|2)?\\s?кат\\.\\s*)?", RegexOption.IGNORE_CASE)

    private fun cleanTeacher(s: String): String =
        NAME_FIX.replace(TEACHER_PREFIX.replace(s.trim(), ""), "$1 $2").trim()

    private fun makeLesson(d: LocalDate, m: MatchResult, raw: String, aud: String?): Lesson {
        val t = raw.replace('\u00A0', ' ').trim()
        val subject: String
        var kind = ""
        var teacher = ""
        val semi = t.indexOf(';')
        if (semi >= 0) {
            subject = t.substring(0, semi).trim()
            val rest = t.substring(semi + 1)
            val colon = rest.indexOf(':')
            if (colon >= 0) {
                kind = rest.substring(0, colon).trim()
                teacher = cleanTeacher(rest.substring(colon + 1))
            } else kind = rest.trim()
        } else {
            val colon = t.indexOf(':')
            if (colon >= 0) {
                subject = t.substring(0, colon).trim()
                teacher = cleanTeacher(t.substring(colon + 1).replace('\n', ' '))
            } else subject = t
        }
        var room = ""
        var note = ""
        if (aud != null) {
            val lines = aud.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isNotEmpty()) {
                room = lines.last()
                note = lines.dropLast(1).joinToString(" ")
            }
        }
        return Lesson(
            date = d,
            num = m.groupValues[1].toInt(),
            start = lt(m.groupValues[2]),
            end = lt(m.groupValues[3]),
            subject = subject.replace("\n", " · "),
            kind = kind,
            teacher = teacher,
            room = room,
            note = note,
        )
    }
}
