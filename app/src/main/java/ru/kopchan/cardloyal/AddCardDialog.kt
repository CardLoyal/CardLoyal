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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
 * Группы — tag input (одно поле): выбранные группы показаны чипами внутри
 * поля (× убирает); под полем — список подсказок с галочками, который
 * фильтруется по мере ввода; Enter или «Создать «…»» добавляет введённое
 * имя новой группой (если группа с таким именем уже есть — выбирает её).
 * Группа, к которой не привязана ни одна карта, при выходе из диалога
 * исчезает (группы всегда выводятся из карт, отдельного хранилища нет).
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
    // Группы, созданные в этом диалоге: привязываются к карте при сохранении;
    // если чип сняли (×) и ни одна карта не получила эту группу — при выходе
    // она исчезнет.
    var extraGroups by remember { mutableStateOf(listOf<String>()) }
    var groupsFieldFocused by remember { mutableStateOf(false) }
    val groupOptions = (allGroups + extraGroups).distinct().sorted()
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    // Добавляет введённое в поле имя группой-чипом: если группа с таким
    // именем (без учёта регистра) уже есть — выбирает её, иначе создаёт новую.
    fun addGroupFromQuery() {
        val query = newGroupName.trim()
        if (query.isEmpty()) return
        val match = groupOptions.firstOrNull { it.equals(query, ignoreCase = true) }
        val group = match ?: query
        if (match == null) {
            extraGroups = extraGroups + group
        }
        if (group !in selectedGroups) {
            selectedGroups = selectedGroups + group
        }
        newGroupName = ""
    }

    // При сохранении введённая в поле группа (если есть) создаётся и
    // привязывается к карте — иначе она исчезла бы при выходе из диалога.
    fun saveCard() {
        addGroupFromQuery()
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
                // Tag input: выбранные группы — чипы внутри поля, ввод
                // фильтрует список подсказок; Enter или «Создать «…»» добавляет группу
                Text(
                    text = "Группы",
                    style = MaterialTheme.typography.labelLarge,
                )
                Spacer(Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .border(
                            width = 1.dp,
                            color = if (groupsFieldFocused) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outline
                            },
                            shape = MaterialTheme.shapes.extraSmall,
                        )
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        selectedGroups.sorted().forEach { group ->
                            InputChip(
                                selected = true,
                                onClick = { toggleGroup(group) },
                                label = { Text(group) },
                                trailingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Убрать группу $group",
                                    )
                                },
                            )
                        }
                        BasicTextField(
                            value = newGroupName,
                            onValueChange = { if (it.length <= 30) newGroupName = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { addGroupFromQuery() }),
                            modifier = Modifier
                                .widthIn(min = 120.dp)
                                .onFocusChanged { focusState ->
                                    groupsFieldFocused = focusState.isFocused
                                },
                            decorationBox = { innerTextField ->
                                Box(contentAlignment = Alignment.CenterStart) {
                                    if (newGroupName.isEmpty() && selectedGroups.isEmpty()) {
                                        Text(
                                            text = "Например: Семья, Магазины…",
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    innerTextField()
                                }
                            },
                        )
                    }
                }
                // Инлайн-«дропдаун»: список подсказок под полем. Не popup-окно,
                // поэтому поле не теряет фокус и фильтрация идёт живьём по мере ввода.
                if (groupsFieldFocused) {
                    val query = newGroupName.trim()
                    val queryIsNew = query.isNotEmpty() &&
                        groupOptions.none { it.equals(query, ignoreCase = true) }
                    val suggestions = groupOptions.filter {
                        query.isEmpty() || it.contains(query, ignoreCase = true)
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                            .heightIn(max = 240.dp)
                            .border(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.outlineVariant,
                                shape = MaterialTheme.shapes.extraSmall,
                            )
                            .verticalScroll(rememberScrollState()),
                    ) {
                        if (queryIsNew) {
                            GroupSuggestionRow(
                                text = "Создать «$query»",
                                icon = Icons.Filled.Add,
                                onClick = { addGroupFromQuery() },
                            )
                        }
                        suggestions.forEach { group ->
                            GroupSuggestionRow(
                                text = group,
                                icon = if (group in selectedGroups) Icons.Filled.Check else null,
                                onClick = { toggleGroup(group) },
                            )
                        }
                        if (suggestions.isEmpty() && !queryIsNew) {
                            Text(
                                text = "Групп пока нет",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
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

/** Строка списка подсказок групп: иконка (✓ выбрана / + создать) + название. */
@Composable
private fun GroupSuggestionRow(
    text: String,
    icon: ImageVector?,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
        )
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