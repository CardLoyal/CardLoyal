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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Диалог добавления новой карты после сканирования:
 * название + выбор цвета + выбор групп. Если карта с таким кодом уже есть —
 * обновляет её название, цвет и группы.
 *
 * Группы: новое название вписывается в поле ввода — создаётся кнопкой «+»
 * или Enter (появляется в dropdown без отметки); при сохранении карты
 * несохранённая группа создаётся и сразу привязывается к этой карте.
 * В dropdown — отметки выбора. Группа, к которой не привязана ни одна карта,
 * при выходе из диалога исчезает (группы всегда выводятся из карт,
 * отдельного хранилища нет).
 *
 * В режиме редактирования ([isEditing]) заголовок — «Редактирование карты»,
 * а при переданном [onDelete] появляется кнопка удаления карты.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun AddCardDialog(
    code: String,
    format: String,
    existing: LoyaltyCard?,
    allGroups: List<String>,
    onDismiss: () -> Unit,
    onSave: (name: String, colorArgb: Int, groups: List<String>) -> Unit,
    isEditing: Boolean = false,
    onDelete: (() -> Unit)? = null,
) {
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    var selectedColor by rememberSaveable {
        mutableStateOf(existing?.colorArgb?.toInt() ?: CardPalette.random())
    }
    var selectedGroups by rememberSaveable {
        mutableStateOf(existing?.groups ?: emptyList())
    }
    var newGroupName by rememberSaveable { mutableStateOf("") }
    // Группы, созданные в этом диалоге, но ещё не привязанные ни к одной карте:
    // если их не отметили в dropdown, при выходе они просто исчезнут.
    var extraGroups by remember { mutableStateOf(listOf<String>()) }
    var groupsMenuExpanded by remember { mutableStateOf(false) }
    val groupOptions = (allGroups + extraGroups).distinct().sorted()
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    fun addGroup() {
        val group = newGroupName.trim()
        if (group.isNotEmpty() && group !in groupOptions) {
            extraGroups = extraGroups + group
        }
        newGroupName = ""
    }

    // При сохранении введённая, но не созданная группа создаётся и сразу
    // привязывается к карте — иначе она исчезла бы при выходе из диалога.
    fun saveCard() {
        val pending = newGroupName.trim()
        if (pending.isNotEmpty() && pending !in selectedGroups) {
            selectedGroups = selectedGroups + pending
        }
        newGroupName = ""
        onSave(name.trim(), selectedColor, selectedGroups.sorted())
    }

    fun toggleGroup(group: String) {
        selectedGroups = if (group in selectedGroups) {
            selectedGroups - group
        } else {
            selectedGroups + group
        }
    }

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
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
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
                Spacer(Modifier.height(12.dp))
                // Новую группу можно создать кнопкой «+», по Enter или при сохранении
                OutlinedTextField(
                    value = newGroupName,
                    onValueChange = { if (it.length <= 30) newGroupName = it },
                    label = { Text("Новая группа") },
                    placeholder = { Text("Например: Семья, Магазины…") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { addGroup() }),
                    trailingIcon = {
                        IconButton(
                            onClick = { addGroup() },
                            enabled = newGroupName.isNotBlank(),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = "Создать группу",
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                ExposedDropdownMenuBox(
                    expanded = groupsMenuExpanded,
                    onExpandedChange = { groupsMenuExpanded = it },
                ) {
                    OutlinedTextField(
                        value = selectedGroups.sorted().joinToString(", "),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Группы") },
                        placeholder = { Text("Не выбрано") },
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = groupsMenuExpanded)
                        },
                        colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable),
                    )
                    ExposedDropdownMenu(
                        expanded = groupsMenuExpanded,
                        onDismissRequest = { groupsMenuExpanded = false },
                    ) {
                        if (groupOptions.isEmpty()) {
                            DropdownMenuItem(
                                text = { Text("Групп пока нет") },
                                onClick = { groupsMenuExpanded = false },
                            )
                        }
                        groupOptions.forEach { group ->
                            DropdownMenuItem(
                                leadingIcon = {
                                    Checkbox(
                                        checked = group in selectedGroups,
                                        onCheckedChange = { toggleGroup(group) },
                                    )
                                },
                                text = { Text(group) },
                                onClick = { toggleGroup(group) },
                            )
                        }
                    }
                }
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
                        onClick = {
                            saveCard()
                        },
                        enabled = name.isNotBlank(),
                    ) {
                        Text("Сохранить")
                    }
                }
            } else {
                Button(
                    onClick = {
                        saveCard()
                    },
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