package ru.kopchan.cardloyal

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

private val spectrum = (0..6).map { Color.hsv(it * 60f, 1f, 1f) }

@Composable
internal fun CustomColorButton(selectedColor: Int, onClick: () -> Unit) {
    val custom = selectedColor !in CardPalette
    Row(
        modifier = Modifier.clip(CircleShape).clickable(onClick = onClick).padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier.size(40.dp)
                .background(Brush.sweepGradient(spectrum), CircleShape)
                .border(if (custom) 3.dp else 1.dp, MaterialTheme.colorScheme.outline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.Palette,
                contentDescription = if (custom) "Свой цвет" else null,
                tint = Color.Black,
                modifier = Modifier.size(26.dp).background(Color.White, CircleShape).padding(3.dp),
            )
        }
        Text(
            if (custom) CardExport.colorHex(selectedColor.toLong()) else "Свой цвет",
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

internal fun parseCardHex(input: String): Int? {
    val hex = input.trim().removePrefix("#")
    if (hex.length != 6 || hex.any { it !in "0123456789abcdefABCDEF" }) return null
    return CardExport.parseColor("#$hex")?.toInt()
}

private fun hsv(color: Int) = FloatArray(3).also { AndroidColor.colorToHSV(color, it) }

@Composable
internal fun CardColorDialog(initialColor: Int, onDismiss: () -> Unit, onApply: (Int) -> Unit) {
    val initial = remember(initialColor) { hsv(initialColor) }
    // У серого нет однозначного оттенка. Храним координаты раздельно, чтобы
    // при уменьшении насыщенности или яркости до нуля ползунки не сбрасывались.
    var hue by rememberSaveable { mutableFloatStateOf(initial[0]) }
    var saturation by rememberSaveable { mutableFloatStateOf(initial[1]) }
    var brightness by rememberSaveable { mutableFloatStateOf(initial[2]) }
    var hex by rememberSaveable { mutableStateOf(CardExport.colorHex(initialColor.toLong())) }
    val parsed = parseCardHex(hex)
    val preview = parsed ?: AndroidColor.HSVToColor(floatArrayOf(hue, saturation, brightness))

    fun updateHex() {
        val color = AndroidColor.HSVToColor(floatArrayOf(hue, saturation, brightness))
        hex = CardExport.colorHex(color.toLong())
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Свой цвет") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
                        .height(68.dp).background(Color(preview), RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        CardExport.colorHex(preview.toLong()),
                        color = Color(textColorFor(preview)),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                ColorSlider("Оттенок", hue / 360f, "${hue.roundToInt()}°", spectrum) {
                    hue = it * 360f
                    updateHex()
                }
                ColorSlider(
                    "Насыщенность", saturation, "${(saturation * 100).roundToInt()}%",
                    listOf(Color.White, Color.hsv(hue, 1f, 1f)),
                ) {
                    saturation = it
                    updateHex()
                }
                ColorSlider(
                    "Яркость", brightness, "${(brightness * 100).roundToInt()}%",
                    listOf(Color.Black, Color.hsv(hue, saturation, 1f)),
                ) {
                    brightness = it
                    updateHex()
                }
                OutlinedTextField(
                    value = hex,
                    onValueChange = { input ->
                        hex = input
                        parseCardHex(input)?.let {
                            val values = hsv(it)
                            if (values[1] > 0) hue = values[0]
                            saturation = values[1]
                            brightness = values[2]
                        }
                    },
                    label = { Text("HEX") },
                    placeholder = { Text("#1E88E5") },
                    singleLine = true,
                    isError = parsed == null,
                    supportingText = if (parsed == null) {
                        { Text("Введите 6 символов: 0–9, A–F") }
                    } else null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(enabled = parsed != null, onClick = { parsed?.let(onApply) }) { Text("Применить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ColorSlider(
    label: String,
    value: Float,
    reading: String,
    colors: List<Color>,
    onChange: (Float) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Text(reading, style = MaterialTheme.typography.labelLarge)
    }
    Slider(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.semantics { contentDescription = label },
        track = {
            Box(Modifier.fillMaxWidth().height(14.dp).background(Brush.horizontalGradient(colors), CircleShape))
        },
        thumb = {
            Box(Modifier.size(24.dp).background(Color.White, CircleShape).border(2.dp, Color.DarkGray, CircleShape))
        },
    )
}
