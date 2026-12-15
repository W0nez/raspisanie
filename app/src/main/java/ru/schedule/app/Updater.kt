package ru.schedule.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.pm.PackageInfoCompat
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(val code: Long, val name: String, val url: String)

/**
 * Проверка обновлений: смотрит последний релиз в GitHub-репозитории.
 * Сам ничего не устанавливает — открывает страницу загрузки APK; установка поверх старой версии
 * сохраняет все данные, если APK подписан тем же ключом (см. README).
 */
object Updater {
    const val REPO = "W0nez/raspisanie"

    fun installedCode(c: Context): Long =
        PackageInfoCompat.getLongVersionCode(c.packageManager.getPackageInfo(c.packageName, 0))

    fun installedName(c: Context): String =
        c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: ""

    /** Возвращает релиз, если он новее установленной версии, иначе null. Бросает исключение при ошибке сети. */
    fun check(c: Context): UpdateInfo? {
        val conn = URL("https://api.github.com/repos/$REPO/releases/latest").openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            when (conn.responseCode) {
                200 -> {}
                404 -> throw Exception("релизов пока нет")
                else -> throw Exception("ответ сервера ${conn.responseCode}")
            }
            val o = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val tag = o.getString("tag_name")
            val code = tag.filter { it.isDigit() }.toLongOrNull() ?: throw Exception("не понял номер версии «$tag»")
            if (code <= installedCode(c)) return null
            var url = o.optString("html_url")
            val assets = o.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    if (a.optString("name").endsWith(".apk")) url = a.getString("browser_download_url")
                }
            }
            return UpdateInfo(code, o.optString("name").ifBlank { tag }, url)
        } finally {
            conn.disconnect()
        }
    }

    private fun sp(c: Context) = c.getSharedPreferences("updater", Context.MODE_PRIVATE)

    fun shouldAutoCheck(c: Context): Boolean =
        System.currentTimeMillis() - sp(c).getLong("last", 0L) > 12L * 3600 * 1000

    fun markChecked(c: Context) {
        sp(c).edit().putLong("last", System.currentTimeMillis()).apply()
    }

    fun openUrl(c: Context, url: String) {
        try {
            c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            toast(c, "Не удалось открыть ссылку")
        }
    }
}
