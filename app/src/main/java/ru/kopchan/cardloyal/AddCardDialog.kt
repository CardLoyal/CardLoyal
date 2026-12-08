package ru.kopchan.cardloyal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Диалог добавления новой карты после сканирования:
 * название + выбор цвета. Если карта с таким кодом уже есть —
 * обновляет её название и цвет.
 *
 * В режиме редактирования ([isEditing]) заголовок — «Редактирование карты»,
 * а при переданном [onDelete] появляется кнопка удаления карты.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddCardDialog(
    code: String,
    format: String,
    existing: LoyaltyCard?,
    onDismiss: () -> Unit,
    onSave: (name: String, colorArgb: Int) -> Unit,
    isEditing: Boolean = false,
    onDelete: (() -> Unit)? = null,
) {
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    var selectedColor by rememberSaveable {
        mutableStateOf(existing?.colorArgb?.toInt() ?: CardPalette.random())
    }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when {
                    isEditing -> "Редактирование карты"
                    existing != null -> "Карта уже есть в списке"
                    else -> "Новая карта"
                }
            )
        },
        text = {
            Column {
                if (existing != null && !isEditing) {
                    Text(
                        text = "Скорее всего, это та же карта. Можно обновить её название и цвет.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                }
                Text(
                    text = "Код: ${formatRu(format)}",
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(
                    text = code,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = 16.dp),
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 40) name = it },
                    label = { Text("Название карты") },
                    placeholder = { Text("Например: Пятёрочка, Апельсин…") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "Цвет карточки",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CardPalette.forEach { color ->
                        ColorDot(
                            color = color,
                            selected = color == selectedColor,
                            onClick = { selectedColor = color },
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (onDelete != null) {
                // Мусорка — у левого края, действия — у правого, на одном уровне
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = "Удалить карту",
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) {
                        Text("Отмена")
                    }
                    Button(
                        onClick = { onSave(name.trim(), selectedColor) },
                        enabled = name.isNotBlank(),
                    ) {
                        Text("Сохранить")
                    }
                }
            } else {
                Button(
                    onClick = { onSave(name.trim(), selectedColor) },
                    enabled = name.isNotBlank(),
                ) {
                    Text(if (existing != null && !isEditing) "Обновить" else "Сохранить")
                }
            }
        },
        dismissButton = if (onDelete == null) {
            {
                TextButton(onClick = onDismiss) {
                    Text("Отмена")
                }
            }
        } else {
            null
        },
    )
}

@Composable
private fun ColorDot(color: Int, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(Color(color.toLong()))
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    Color.Black.copy(alpha = 0.15f)
                },
                shape = CircleShape,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Text(
                text = "✓",
                color = Color(textColorFor(color).toLong()),
            )
        }
    }
}

/** Человекочитаемое название формата кода. */
fun formatRu(mlKitFormat: String): String = when (mlKitFormat) {
    "QR_CODE" -> "QR-код"
    "CODE_128" -> "штрих-код Code 128"
    "CODE_39" -> "штрих-код Code 39"
    "CODE_93" -> "штрих-код Code 93"
    "CODABAR" -> "штрих-код Codabar"
    "EAN_13" -> "штрих-код EAN-13"
    "EAN_8" -> "штрих-код EAN-8"
    "UPC_A" -> "штрих-код UPC-A"
    "UPC_E" -> "штрих-код UPC-E"
    "ITF" -> "штрих-код ITF"
    "DATA_MATRIX" -> "Data Matrix"
    "AZTEC" -> "Aztec"
    "PDF417" -> "PDF417"
    else -> mlKitFormat.lowercase().replace('_', ' ')
}