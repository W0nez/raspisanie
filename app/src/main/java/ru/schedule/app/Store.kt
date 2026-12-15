package ru.schedule.app

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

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
        addToDir(c, new.map { DirEntry(it.subject, it.teacher) })
    }

    fun newId(): String = "u|${System.currentTimeMillis()}"

    fun saveLesson(c: Context, l: Lesson) {
        val m = LinkedHashMap(edits(c))
        m[l.key] = Edit(false, l.copy(id = l.key))
        writeEdits(c, m)
        addToDir(c, listOf(DirEntry(l.subject, l.teacher)))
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


    // ---- справочник «предмет — преподаватель» ----
    private fun dirPrefs(c: Context) = c.getSharedPreferences("dir", Context.MODE_PRIVATE)

    private fun persistedDir(c: Context): MutableSet<DirEntry> {
        val out = LinkedHashSet<DirEntry>()
        try {
            val a = JSONArray(dirPrefs(c).getString("list", "[]"))
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                out.add(DirEntry(o.getString("s"), o.getString("t")))
            }
        } catch (e: Exception) {
        }
        return out
    }

    private fun addToDir(c: Context, entries: Collection<DirEntry>) {
        val set = persistedDir(c)
        var changed = false
        for (e in entries) {
            if (e.subject.isNotBlank() && e.teacher.isNotBlank() && set.add(e)) changed = true
        }
        if (!changed) return
        val a = JSONArray()
        set.forEach { a.put(JSONObject().put("s", it.subject).put("t", it.teacher)) }
        dirPrefs(c).edit().putString("list", a.toString()).apply()
    }

    /** Все известные пары «предмет — преподаватель»: из расписания и из всего, что вы когда-либо вводили. */
    fun directory(c: Context): List<DirEntry> {
        val set = LinkedHashSet<DirEntry>(persistedDir(c))
        val ls = lessons(c)
        for (l in ls) {
            if (!l.isStudy && l.subject.isNotBlank() && l.teacher.isNotBlank()) set.add(DirEntry(l.subject, l.teacher))
        }
        val withTeacher = set.map { it.subject }.toSet()
        ls.filter { !it.isStudy }.map { it.subject }.filter { it.isNotBlank() && it !in withTeacher }.distinct()
            .forEach { set.add(DirEntry(it, "")) }
        return set.sortedWith(compareBy({ it.subject.lowercase(RU) }, { it.teacher }))
    }

    fun teachersFor(c: Context, subject: String): List<String> =
        directory(c).filter { it.subject.equals(subject.trim(), ignoreCase = true) && it.teacher.isNotBlank() }
            .map { it.teacher }

    // ---- вложения к домашнему заданию ----
    private const val MAX_ATT = 25L * 1024 * 1024

    private fun attPrefs(c: Context) = c.getSharedPreferences("hwfiles", Context.MODE_PRIVATE)

    fun attachments(c: Context, l: Lesson): List<Att> = try {
        val a = JSONArray(attPrefs(c).getString(l.key, "[]"))
        (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Att(o.getString("id"), o.getString("name"), o.optString("mime"), o.optLong("size"))
        }
    } catch (e: Exception) {
        emptyList()
    }

    fun attachmentCount(c: Context, l: Lesson): Int = attachments(c, l).size

    fun attFile(c: Context, a: Att): File {
        val safe = a.name.replace(Regex("[^\\p{L}\\p{N}._-]"), "_")
        return File(File(c.filesDir, "hw"), a.id + "_" + safe)
    }

    private fun writeAtts(c: Context, l: Lesson, list: List<Att>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("mime", it.mime).put("size", it.size)) }
        val e = attPrefs(c).edit()
        if (list.isEmpty()) e.remove(l.key) else e.putString(l.key, a.toString())
        e.apply()
    }

    /** Копирует выбранный файл в память приложения. null — не получилось или файл больше 25 МБ. */
    fun addAttachment(c: Context, l: Lesson, uri: Uri): Att? {
        val cr = c.contentResolver
        var name = "файл"
        var size = -1L
        cr.query(uri, null, null, null, null)?.use { cur ->
            if (cur.moveToFirst()) {
                val ni = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (ni >= 0) name = cur.getString(ni) ?: name
                val si = cur.getColumnIndex(OpenableColumns.SIZE)
                if (si >= 0 && !cur.isNull(si)) size = cur.getLong(si)
            }
        }
        if (size > MAX_ATT) return null
        val mime = cr.getType(uri)
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
            ?: "application/octet-stream"
        val att = Att(UUID.randomUUID().toString().replace("-", ""), name, mime, size)
        val out = attFile(c, att)
        out.parentFile?.mkdirs()
        val input = cr.openInputStream(uri) ?: return null
        input.use { ins -> out.outputStream().use { os -> ins.copyTo(os) } }
        if (out.length() > MAX_ATT) {
            out.delete()
            return null
        }
        val real = att.copy(size = out.length())
        writeAtts(c, l, attachments(c, l) + real)
        return real
    }

    fun removeAttachment(c: Context, l: Lesson, a: Att) {
        attFile(c, a).delete()
        writeAtts(c, l, attachments(c, l).filter { it.id != a.id })
    }

    // ---- свойства домашнего задания: тип (важность), срок сдачи, выполнено ----
    private fun metaPrefs(c: Context) = c.getSharedPreferences("hwmeta", Context.MODE_PRIVATE)

    fun hwMeta(c: Context, l: Lesson): HwMeta {
        val j = metaPrefs(c).getString(l.key, null) ?: return HwMeta()
        return try {
            val o = JSONObject(j)
            HwMeta(
                HwType.values().firstOrNull { it.name == o.optString("t") } ?: HwType.NORMAL,
                o.optString("d").takeIf { it.isNotEmpty() }?.let { LocalDate.parse(it) },
                o.optBoolean("x"),
            )
        } catch (e: Exception) {
            HwMeta()
        }
    }

    fun setHwMeta(c: Context, l: Lesson, m: HwMeta) {
        val o = JSONObject().put("t", m.type.name).put("x", m.done)
        if (m.due != null) o.put("d", m.due.toString())
        metaPrefs(c).edit().putString(l.key, o.toString()).apply()
    }

    /** Срок сдачи: заданный вручную или дата следующей пары по этому предмету. */
    fun dueFor(c: Context, l: Lesson, m: HwMeta): LocalDate =
        m.due ?: lessons(c).filter { it.subject == l.subject && !it.isStudy && it.date > l.date }
            .minByOrNull { it.date }?.date ?: l.date

    fun hasAnyHomework(c: Context): Boolean = hw(c).all.isNotEmpty() || attPrefs(c).all.isNotEmpty()

    fun hwEntries(c: Context): List<HwEntry> {
        val keys = hw(c).all.keys + attPrefs(c).all.keys
        if (keys.isEmpty()) return emptyList()
        val byKey = lessons(c).associateBy { it.key }
        return keys.mapNotNull { k ->
            val l = byKey[k] ?: return@mapNotNull null
            val text = homework(c, l)
            val n = attachmentCount(c, l)
            if (text.isBlank() && n == 0) null else {
                val m = hwMeta(c, l)
                HwEntry(l, text, m, dueFor(c, l, m), n)
            }
        }
    }

    fun saveHomework(c: Context, l: Lesson, text: String, m: HwMeta) {
        setHomework(c, l, text)
        if (text.isBlank() && attachmentCount(c, l) == 0) metaPrefs(c).edit().remove(l.key).apply() else setHwMeta(c, l, m)
    }

    fun clearHomework(c: Context, l: Lesson) {
        attachments(c, l).forEach { attFile(c, it).delete() }
        attPrefs(c).edit().remove(l.key).apply()
        hw(c).edit().remove(l.key).apply()
        metaPrefs(c).edit().remove(l.key).apply()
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
            s.getBoolean("roll", d.rollover), s.getInt("rollh", d.rolloverHour),
            s.getBoolean("notify", d.notify), s.getInt("ndays", d.notifyDays), s.getInt("hwrem", d.hwRemind),
        )
    }

    fun saveApp(c: Context, l: AppLook) {
        sp(c).edit()
            .putInt("mode", l.mode).putInt("accent", l.accent).putInt("radius", l.radius)
            .putFloat("scale", l.scale).putInt("font", l.font).putBoolean("gradient", l.gradient)
            .putBoolean("teacher", l.showTeacher).putInt("sub", l.subgroup)
            .putBoolean("ptag", l.showPracticeTag)
            .putBoolean("roll", l.rollover).putInt("rollh", l.rolloverHour)
            .putBoolean("notify", l.notify).putInt("ndays", l.notifyDays).putInt("hwrem", l.hwRemind)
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
