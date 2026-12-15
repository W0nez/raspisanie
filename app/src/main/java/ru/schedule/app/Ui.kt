package ru.schedule.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Shapes
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp

private fun Typography.withFont(f: FontFamily) = Typography(
    displayLarge = displayLarge.copy(fontFamily = f), displayMedium = displayMedium.copy(fontFamily = f),
    displaySmall = displaySmall.copy(fontFamily = f), headlineLarge = headlineLarge.copy(fontFamily = f),
    headlineMedium = headlineMedium.copy(fontFamily = f), headlineSmall = headlineSmall.copy(fontFamily = f),
    titleLarge = titleLarge.copy(fontFamily = f), titleMedium = titleMedium.copy(fontFamily = f),
    titleSmall = titleSmall.copy(fontFamily = f), bodyLarge = bodyLarge.copy(fontFamily = f),
    bodyMedium = bodyMedium.copy(fontFamily = f), bodySmall = bodySmall.copy(fontFamily = f),
    labelLarge = labelLarge.copy(fontFamily = f), labelMedium = labelMedium.copy(fontFamily = f),
    labelSmall = labelSmall.copy(fontFamily = f),
)

@Composable
fun AppTheme(look: AppLook, content: @Composable () -> Unit) {
    val dark = when (look.mode) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }
    val accent = Color(look.accent)
    val onAcc = if (accent.luminance() > 0.5f) Color.Black else Color.White
    val scheme = if (dark) {
        darkColorScheme(
            primary = accent, onPrimary = onAcc, secondary = accent,
            primaryContainer = accent.copy(alpha = 0.28f).compositeOver(Color(0xFF1C1B1F)),
            onPrimaryContainer = Color.White,
        )
    } else {
        lightColorScheme(
            primary = accent, onPrimary = onAcc, secondary = accent,
            primaryContainer = accent.copy(alpha = 0.16f).compositeOver(Color.White),
            onPrimaryContainer = Color(0xFF1C1B1F),
        )
    }
    val family = when (look.font) {
        1 -> FontFamily.Serif
        2 -> FontFamily.Monospace
        else -> FontFamily.Default
    }
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale * look.scale)) {
        MaterialTheme(
            colorScheme = scheme,
            typography = Typography().withFont(family),
            shapes = Shapes(
                small = RoundedCornerShape((look.radius / 2).dp),
                medium = RoundedCornerShape(look.radius.dp),
                large = RoundedCornerShape((look.radius + 6).dp),
            ),
            content = content,
        )
    }
}

val SWATCHES: List<Int> = listOf(
    0xFF6750A4, 0xFF1E88E5, 0xFF00897B, 0xFF43A047, 0xFFFB8C00, 0xFFE53935, 0xFFD81B60,
    0xFF8E24AA, 0xFF546E7A, 0xFF80CBC4, 0xFFFFD54F, 0xFFB39DDB, 0xFF000000, 0xFFFFFFFF,
).map { it.toInt() }

fun parseHex(h: String): Int? {
    val s = h.trim().removePrefix("#")
    if (s.length != 6) return null
    return s.toIntOrNull(16)?.let { it or 0xFF000000.toInt() }
}

@Composable
fun ColorPicker(title: String, value: Int, onChange: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge)
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SWATCHES.forEach { c ->
                val sel = c == value
                Column(
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color(c))
                        .border(
                            if (sel) 3.dp else 1.dp,
                            if (sel) MaterialTheme.colorScheme.onSurface else Color.Gray,
                            CircleShape,
                        )
                        .clickable { onChange(c) },
                ) {}
            }
        }
        var hex by remember(value) { mutableStateOf(String.format("#%06X", value and 0xFFFFFF)) }
        OutlinedTextField(
            value = hex,
            onValueChange = { hex = it; parseHex(it)?.let(onChange) },
            label = { Text("HEX, например #FF8800") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
fun SliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, shown: String, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text(shown, style = MaterialTheme.typography.labelLarge)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}

@Composable
fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

val SHORT: java.time.format.DateTimeFormatter = java.time.format.DateTimeFormatter.ofPattern("d MMM", RU)
val FULL_DAY: java.time.format.DateTimeFormatter = java.time.format.DateTimeFormatter.ofPattern("EEEE, d MMMM", RU)

fun toast(c: android.content.Context, s: String) =
    android.widget.Toast.makeText(c, s, android.widget.Toast.LENGTH_LONG).show()
