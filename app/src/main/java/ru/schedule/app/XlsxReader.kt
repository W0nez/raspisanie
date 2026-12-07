package ru.schedule.app

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

class Cell(val text: String?, val num: Double?)

/** Минимальный читатель .xlsx без внешних библиотек: первый лист -> карта ячеек. */
object XlsxReader {
    fun key(r: Int, c: Int): Long = r.toLong() * 1000 + c

    fun read(input: InputStream): Map<Long, Cell> {
        var shared: ByteArray? = null
        val sheets = sortedMapOf<String, ByteArray>()
        ZipInputStream(input).use { zip ->
            var e = zip.nextEntry
            while (e != null) {
                val n = e.name
                if (n == "xl/sharedStrings.xml") shared = zip.readBytes()
                else if (n.startsWith("xl/worksheets/sheet") && n.endsWith(".xml")) sheets[n] = zip.readBytes()
                e = zip.nextEntry
            }
        }
        require(sheets.isNotEmpty()) { "это не файл .xlsx" }
        val sst = shared?.let { parseShared(it) } ?: emptyList()
        return parseSheet(sheets.values.first(), sst)
    }

    private fun parseShared(b: ByteArray): List<String> {
        val p = Xml.newPullParser()
        p.setInput(ByteArrayInputStream(b), null)
        val out = ArrayList<String>()
        val sb = StringBuilder()
        var inT = false
        var skip = 0
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "si" -> sb.setLength(0)
                    "rPh" -> skip++
                    "t" -> inT = true
                }
                XmlPullParser.TEXT -> if (inT && skip == 0) sb.append(p.text)
                XmlPullParser.END_TAG -> when (p.name) {
                    "t" -> inT = false
                    "rPh" -> skip--
                    "si" -> out.add(sb.toString())
                }
            }
            ev = p.next()
        }
        return out
    }

    private fun colIndex(ref: String): Int {
        var n = 0
        for (ch in ref) {
            if (ch in 'A'..'Z') n = n * 26 + (ch - 'A' + 1) else break
        }
        return n - 1
    }

    private fun rowIndex(ref: String): Int = ref.dropWhile { it in 'A'..'Z' }.toInt() - 1

    private fun parseSheet(b: ByteArray, sst: List<String>): Map<Long, Cell> {
        val p = Xml.newPullParser()
        p.setInput(ByteArrayInputStream(b), null)
        val out = HashMap<Long, Cell>()
        var ref = ""
        var type = ""
        var v: String? = null
        var inV = false
        var inT = false
        val inline = StringBuilder()
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "c" -> {
                        ref = p.getAttributeValue(null, "r") ?: ""
                        type = p.getAttributeValue(null, "t") ?: ""
                        v = null
                        inline.setLength(0)
                    }
                    "v" -> inV = true
                    "t" -> inT = true
                }
                XmlPullParser.TEXT -> {
                    if (inV) v = (v ?: "") + p.text
                    if (inT) inline.append(p.text)
                }
                XmlPullParser.END_TAG -> when (p.name) {
                    "v" -> inV = false
                    "t" -> inT = false
                    "c" -> if (ref.isNotEmpty()) {
                        val cell: Cell? = when (type) {
                            "s" -> v?.toIntOrNull()?.let { Cell(sst.getOrNull(it), null) }
                            "inlineStr" -> Cell(inline.toString(), null)
                            "str", "e", "b" -> v?.let { Cell(it, null) }
                            else -> v?.toDoubleOrNull()?.let { Cell(null, it) }
                        }
                        if (cell != null) out[key(rowIndex(ref), colIndex(ref))] = cell
                    }
                }
            }
            ev = p.next()
        }
        return out
    }
}
