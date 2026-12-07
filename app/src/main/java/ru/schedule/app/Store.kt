package ru.schedule.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.LocalTime

internal class Edit(val deleted: Boolean, val lesson: Lesson?)

object Store {
    @Volatile private var imp: List<Lesson>? = null
    @Volatile private var eds: Map<String, Edit>? = null
    @Volatile private var eff: List<Lesson>? = null

    private fun impFile(c: Context) = File(c.filesDir, "lessons.json")
    private fun edFile(c: Context) = File(c.filesDir, "edits.json")

    private fun Lesson.toJson() = JSONObject().apply {
        put("d", date.toString()); put("n", num)
        put("s", start.toString()); put("e", end.toString())
        put("subj", subject); put("kind", kind); put("t", teacher)
        put("r", room); put("note", note); put("id", id); put("mark", mark)
    }

    private fun lessonFrom(o: JSONObject) = Lesson(
        LocalDate.parse(o.getString("d")), o.getInt("n"),
        LocalTime.parse(o.getString("s")), LocalTime.parse(o.getString("e")),
        o.getString("subj"), o.optString("kind"), o.optString("t"),
        o.optString("r"), o.optString("note"), o.optString("id"), o.optString("mark"),
    )

    /** Пары, загруженные из Excel (без ручных правок). */
    fun imported(c: Context): List<Lesson> {
        imp?.let { return it }
        val f = impFile(c)
        val list: List<Lesson> = if (!f.exists()) emptyList() else try {
            val a = JSONArray(f.readText())
            (0 until a.length()).map { lessonFrom(a.getJSONObject(it)) }
        } catch (e: Exception) {
            emptyList()
        }
        imp = list
        return list
    }

    private fun edits(c: Context): Map<String, Edit> {
        eds?.let { return it }
        val m = LinkedHashMap<String, Edit>()
        val f = edFile(c)
        if (f.exists()) {
            try {
                val a = JSONArray(f.readText())
                for (i in 0 until a.length()) {
                    val o = a.getJSONObject(i)
                    val id = o.getString("id")
                    if (o.optBoolean("deleted")) m[id] = Edit(true, null)
                    else m[id] = Edit(false, lessonFrom(o).copy(id = id))
                }
            } catch (e: Exception) {
            }
        }
        eds = m
        return m
    }

    private fun writeEdits(c: Context, m: Map<String, Edit>) {
        val a = JSONArray()
        m.forEach { (id, e) ->
            val les = e.lesson
            if (e.deleted || les == null) a.put(JSONObject().put("id", id).put("deleted", true))
            else a.put(les.toJson().put("id", id))
        }
        edFile(c).writeText(a.toString())
        eds = m
        eff = null
    }

    /** Итоговое расписание: файл + ручные правки. */
    fun lessons(c: Context): List<Lesson> {
        eff?.let { return it }
        val ed = edits(c)
        val base = imported(c)
        val baseKeys = HashSet<String>()
        val list = ArrayList<Lesson>()
        for (b in base) {
            baseKeys.add(b.key)
            val e = ed[b.key]
            if (e == null) {
                list.add(b)
            } else if (!e.deleted) {
                val les = e.lesson
                if (les != null) list.add(les.copy(id = b.key))
            }
        }
        for ((id, e) in ed) {
            val les = e.lesson
            if (!e.deleted && les != null && id !in baseKeys) list.add(les.copy(id = id))
        }
        val sorted = list.sortedWith(compareBy({ it.date }, { it.start }, { it.num }))
        eff = sorted
        return sorted
    }

    /** Заменяет пары в диапазоне дат нового файла, остальные оставляет. Ручные правки сохраняются. */
    fun merge(c: Context, new: List<Lesson>) {
        if (new.isEmpty()) return
        val min = new.minOf { it.date }
        val max = new.maxOf { it.date }
        val kept = imported(c).filter { it.date < min || it.date > max }
        val all = (kept + new).sortedWith(compareBy({ it.date }, { it.num }))
        val a = JSONArray()
        all.forEach { a.put(it.toJson()) }
        impFile(c).writeText(a.toString())
        imp = all
        eff = null
    }

    fun newId(): String = "u|${System.currentTimeMillis()}"

    fun saveLesson(c: Context, l: Lesson) {
        val m = LinkedHashMap(edits(c))
        m[l.key] = Edit(false, l.copy(id = l.key))
        writeEdits(c, m)
    }

    fun deleteLesson(c: Context, l: Lesson) {
        val m = LinkedHashMap(edits(c))
        if (l.key.startsWith("u|")) m.remove(l.key) else m[l.key] = Edit(true, null)
        writeEdits(c, m)
    }

    fun revertLesson(c: Context, l: Lesson) {
        val m = LinkedHashMap(edits(c))
        m.remove(l.key)
        writeEdits(c, m)
    }

    fun resetEdits(c: Context) = writeEdits(c, emptyMap())

    fun isEdited(c: Context, l: Lesson): Boolean = edits(c).containsKey(l.key)

    fun canRevert(c: Context, l: Lesson): Boolean =
        edits(c).containsKey(l.key) && imported(c).any { it.key == l.key }

    // ---- домашнее задание ----
    private fun hw(c: Context) = c.getSharedPreferences("hw", Context.MODE_PRIVATE)

    fun homework(c: Context, l: Lesson): String = hw(c).getString(l.key, "") ?: ""

    fun allHomework(c: Context): Map<String, String> =
        hw(c).all.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap()

    fun setHomework(c: Context, l: Lesson, text: String) {
        val e = hw(c).edit()
        if (text.isBlank()) e.remove(l.key) else e.putString(l.key, text.trim())
        e.apply()
    }

    // ---- сессии ----
    private fun sess(c: Context) = c.getSharedPreferences("sessions", Context.MODE_PRIVATE)

    fun sessions(c: Context): List<SessionPeriod> = try {
        val a = JSONArray(sess(c).getString("list", "[]"))
        (0 until a.length()).map {
            val o = a.getJSONObject(it)
            SessionPeriod(LocalDate.parse(o.getString("s")), LocalDate.parse(o.getString("e")), o.optString("t"))
        }
    } catch (e: Exception) {
        emptyList()
    }

    fun saveSessions(c: Context, list: List<SessionPeriod>) {
        val a = JSONArray()
        list.sortedBy { it.start }.forEach {
            a.put(JSONObject().put("s", it.start.toString()).put("e", it.end.toString()).put("t", it.title))
        }
        sess(c).edit().putString("list", a.toString()).apply()
    }
}

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("look", Context.MODE_PRIVATE)

    fun app(c: Context): AppLook {
        val s = sp(c)
        val d = AppLook()
        return AppLook(
            s.getInt("mode", d.mode), s.getInt("accent", d.accent), s.getInt("radius", d.radius),
            s.getFloat("scale", d.scale), s.getInt("font", d.font), s.getBoolean("gradient", d.gradient),
            s.getBoolean("teacher", d.showTeacher), s.getInt("sub", d.subgroup),
            s.getBoolean("ptag", d.showPracticeTag),
        )
    }

    fun saveApp(c: Context, l: AppLook) {
        sp(c).edit()
            .putInt("mode", l.mode).putInt("accent", l.accent).putInt("radius", l.radius)
            .putFloat("scale", l.scale).putInt("font", l.font).putBoolean("gradient", l.gradient)
            .putBoolean("teacher", l.showTeacher).putInt("sub", l.subgroup)
            .putBoolean("ptag", l.showPracticeTag)
            .apply()
    }

    fun widget(c: Context, id: Int): WidgetLook {
        val d = WidgetLook()
        val j = sp(c).getString("w_$id", null) ?: return d
        return try {
            val o = JSONObject(j)
            WidgetLook(
                o.optInt("bg", d.bg), o.optInt("alpha", d.alpha), o.optInt("text", d.text),
                o.optInt("accent", d.accent), o.optInt("radius", d.radius),
                o.optDouble("scale", d.scale.toDouble()).toFloat(),
                o.optBoolean("teacher", d.teacher), o.optBoolean("hw", d.homework),
            )
        } catch (e: Exception) {
            d
        }
    }

    fun saveWidget(c: Context, id: Int, l: WidgetLook) {
        val o = JSONObject().apply {
            put("bg", l.bg); put("alpha", l.alpha); put("text", l.text); put("accent", l.accent)
            put("radius", l.radius); put("scale", l.scale.toDouble())
            put("teacher", l.teacher); put("hw", l.homework)
        }
        sp(c).edit().putString("w_$id", o.toString()).apply()
    }

    fun deleteWidget(c: Context, id: Int) {
        sp(c).edit().remove("w_$id").apply()
    }
}
