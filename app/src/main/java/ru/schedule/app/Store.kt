package ru.schedule.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.LocalTime

object Store {
    @Volatile private var cache: List<Lesson>? = null

    private fun file(c: Context) = File(c.filesDir, "lessons.json")

    fun lessons(c: Context): List<Lesson> {
        cache?.let { return it }
        val f = file(c)
        val list: List<Lesson> = if (f.exists()) {
            try {
                val a = JSONArray(f.readText())
                (0 until a.length()).map {
                    val o = a.getJSONObject(it)
                    Lesson(
                        LocalDate.parse(o.getString("d")), o.getInt("n"),
                        LocalTime.parse(o.getString("s")), LocalTime.parse(o.getString("e")),
                        o.getString("subj"), o.optString("kind"), o.optString("t"),
                        o.optString("r"), o.optString("note"),
                    )
                }
            } catch (e: Exception) {
                emptyList()
            }
        } else emptyList()
        cache = list
        return list
    }

    /** Заменяет пары в диапазоне дат нового файла, остальные оставляет (можно грузить файлы по очереди). */
    fun merge(c: Context, new: List<Lesson>) {
        if (new.isEmpty()) return
        val min = new.minOf { it.date }
        val max = new.maxOf { it.date }
        val kept = lessons(c).filter { it.date < min || it.date > max }
        val all = (kept + new).sortedWith(compareBy({ it.date }, { it.num }))
        val a = JSONArray()
        all.forEach { l ->
            a.put(JSONObject().apply {
                put("d", l.date.toString()); put("n", l.num)
                put("s", l.start.toString()); put("e", l.end.toString())
                put("subj", l.subject); put("kind", l.kind); put("t", l.teacher)
                put("r", l.room); put("note", l.note)
            })
        }
        file(c).writeText(a.toString())
        cache = all
    }

    private fun hw(c: Context) = c.getSharedPreferences("hw", Context.MODE_PRIVATE)

    fun homework(c: Context, l: Lesson): String = hw(c).getString(l.key, "") ?: ""

    fun allHomework(c: Context): Map<String, String> =
        hw(c).all.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap()

    fun setHomework(c: Context, l: Lesson, text: String) {
        val e = hw(c).edit()
        if (text.isBlank()) e.remove(l.key) else e.putString(l.key, text.trim())
        e.apply()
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
        )
    }

    fun saveApp(c: Context, l: AppLook) {
        sp(c).edit()
            .putInt("mode", l.mode).putInt("accent", l.accent).putInt("radius", l.radius)
            .putFloat("scale", l.scale).putInt("font", l.font).putBoolean("gradient", l.gradient)
            .putBoolean("teacher", l.showTeacher).putInt("sub", l.subgroup)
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
