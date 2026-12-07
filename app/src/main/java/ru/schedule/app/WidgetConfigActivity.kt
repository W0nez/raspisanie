package ru.schedule.app

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        val id = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        setContent {
            AppTheme(Prefs.app(this)) {
                Surface(Modifier.fillMaxSize()) {
                    ConfigScreen(Prefs.widget(this, id)) { look ->
                        Prefs.saveWidget(this, id, look)
                        lifecycleScope.launch {
                            Refresh.all(this@WidgetConfigActivity)
                            Refresh.scheduleNext(this@WidgetConfigActivity)
                            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
                            finish()
                        }
                    }
                }
            }
        }
    }
}

private data class Preset(val name: String, val bg: Int, val alpha: Int, val text: Int, val accent: Int)

private val PRESETS = listOf(
    Preset("Стекло светлое", 0xFFFFFFFF.toInt(), 25, 0xFFFFFFFF.toInt(), 0xFFFFD54F.toInt()),
    Preset("Стекло тёмное", 0xFF000000.toInt(), 35, 0xFFFFFFFF.toInt(), 0xFF80CBC4.toInt()),
    Preset("Тёмный", 0xFF1E1E2E.toInt(), 100, 0xFFE6E6F0.toInt(), 0xFFB39DDB.toInt()),
    Preset("Светлый", 0xFFFFFFFF.toInt(), 100, 0xFF1B1B1F.toInt(), 0xFF6750A4.toInt()),
)

@Composable
private fun ConfigScreen(initial: WidgetLook, onSave: (WidgetLook) -> Unit) {
    var look by remember { mutableStateOf(initial) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Настройка виджета", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))

        // Предпросмотр на «обоях», чтобы было видно прозрачность
        Box(
            Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(12.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF3949AB), Color(0xFFEC407A), Color(0xFFFFB300)))),
        ) {
            Column(
                Modifier.align(Alignment.Center).fillMaxWidth(0.92f)
                    .clip(RoundedCornerShape(look.radius.dp))
                    .background(Color(look.bg).copy(alpha = look.alpha / 100f))
                    .padding(12.dp),
            ) {
                Text("Дальше", color = Color(look.accent), fontWeight = FontWeight.Bold, fontSize = (14 * look.scale).sp)
                Text("2. 10:15–11:45  Математика", color = Color(look.text), fontWeight = FontWeight.Bold, fontSize = (13 * look.scale).sp)
                Text("407 УК№1 · практика", color = Color(look.text), fontSize = (11 * look.scale).sp)
                if (look.homework) Text("ДЗ: №12–15", color = Color(look.accent), fontSize = (11 * look.scale).sp)
            }
        }

        Spacer(Modifier.height(12.dp))
        Text("Готовые стили", style = MaterialTheme.typography.labelLarge)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PRESETS.forEach { p ->
                AssistChip(
                    onClick = { look = look.copy(bg = p.bg, alpha = p.alpha, text = p.text, accent = p.accent) },
                    label = { Text(p.name) },
                )
            }
        }

        ColorPicker("Цвет фона", look.bg) { look = look.copy(bg = it) }
        SliderRow("Прозрачность фона (меньше — «стекло»)", look.alpha.toFloat(), 0f..100f, "${look.alpha}%") { look = look.copy(alpha = it.toInt()) }
        ColorPicker("Цвет текста", look.text) { look = look.copy(text = it) }
        ColorPicker("Акцентный цвет", look.accent) { look = look.copy(accent = it) }
        SliderRow("Скругление углов", look.radius.toFloat(), 0f..40f, "${look.radius} dp") { look = look.copy(radius = it.toInt()) }
        SliderRow("Размер текста", look.scale, 0.8f..1.5f, "${(look.scale * 100).toInt()}%") { look = look.copy(scale = it) }
        SwitchRow("Показывать преподавателя", look.teacher) { look = look.copy(teacher = it) }
        SwitchRow("Показывать домашнее задание", look.homework) { look = look.copy(homework = it) }
        Text(
            "Скругление работает на Android 12+. Настоящего размытия фона у виджетов в Android нет — «стекло» это полупрозрачная заливка.",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = { onSave(look) }, modifier = Modifier.fillMaxWidth()) { Text("Готово") }
        Spacer(Modifier.height(24.dp))
    }
}
