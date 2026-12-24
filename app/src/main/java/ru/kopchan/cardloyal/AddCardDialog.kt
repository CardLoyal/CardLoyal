package ru.kopchan.cardloyal

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dokar.chiptextfield.Chip
import com.dokar.chiptextfield.m3.OutlinedChipTextField
import com.dokar.chiptextfield.rememberChipTextFieldState

/**
 * Диалог добавления новой карты после сканирования:
 * название + выбор цвета + выбор групп. Если карта с таким кодом уже есть —
 * обновляет её название, цвет и группы.
 *
 * Группы — [OutlinedChipTextField] (ChipTextField): выбранные группы —
 * чипсы внутри поля (× или клик по чипсу убирает), лейбл «Группы» — родной
 * плавающий, как у поля названия. Под полем — ExposedDropdownMenu с только
 * ещё не выбранными группами (фильтр по вводу + «Создать «…»»). Enter в
 * поле добавляет группу; Enter с пустым вводом закрывает дропдаун и снимает
 * фокус (клавиатура уходит). Пока чипсы есть, а ввод пуст, после чипсов
 * показывается подсказка «Можно ещё». Enter в поле названия переводит фокус
 * на номер карты. При открытии диалога фокус ни на чём — клавиатура не
 * перекрывает элементы.
 *
 * Группа, к которой не привязана ни одна карта, при выходе из диалога
 * исчезает (состав групп выводится из карт; в хранилище хранятся только их
 * даты создания — см. CardStore.sortedGroups).
 *
 * В режиме редактирования ([isEditing]) заголовок — «Редактирование карты»,
 * а при переданном [onDelete] появляется кнопка удаления карты.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun AddCardDialog(
    code: String,
    format: String,
    qr: QrInfo? = null,
    existing: LoyaltyCard?,
    allGroups: List<String>,
    allBelongings: List<String>,
    onDismiss: () -> Unit,
    onSave: (name: String, colorArgb: Int, groups: List<String>, belonging: String, cardNumber: String) -> Unit,
    isEditing: Boolean = false,
    onDelete: (() -> Unit)? = null,
) {
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    var cardNumber by rememberSaveable { mutableStateOf(existing?.cardNumber.orEmpty()) }
    var selectedColor by rememberSaveable {
        mutableStateOf(existing?.colorArgb?.toInt() ?: CardPalette.random())
    }
    var belonging by rememberSaveable { mutableStateOf(existing?.belonging ?: "") }
    var belongingExpanded by remember { mutableStateOf(false) }
    // Чипсы в поле = выбранные группы (единый источник истины). Поле не в
    // фокусе при открытии — клавиатура не перекрывает элементы.
    val groupChipState = rememberChipTextFieldState(
        chips = (existing?.groups ?: emptyList()).sorted().map { GroupChip(it) },
    )
    val selectedGroups = groupChipState.chips.map { it.text }
    var newGroupName by rememberSaveable { mutableStateOf("") }
    // Группы, созданные в этом диалоге: привязываются к карте при сохранении;
    // если чип убрали (×) и ни одна карта не получила эту группу — при выходе
    // она исчезнет.
    var extraGroups by remember { mutableStateOf(listOf<String>()) }
    // «Приёмник» фокуса: clearFocus() в диалоге бесполезен — Android сразу
    // отдаёт фокус первому фокусируемому элементу (полю «Название»), и
    // клавиатура возвращается. Переводим фокус на невидимый узел: ввод теряет
    // фокус, дропдаун закрывается, клавиатура уходит.
    val dialogFocusRequester = remember { FocusRequester() }
    val numberFocusRequester = remember { FocusRequester() }
    val belongingFocusRequester = remember { FocusRequester() }
    // Порядок вариантов не пересортировываем: allGroups уже отсортированы
    // (по количеству карт, затем по новизне — см. CardStore.sortedGroups),
    // новые группы, заведённые в этом диалоге, добавляются в конец.
    val groupOptions = (allGroups + extraGroups).distinct()

    // Enter / «Создать «…»»: если группа с таким именем (без учёта регистра)
    // уже есть — выбирает её, иначе создаёт новую. Возвращает чип, который
    // библиотека должна добавить сама (null — уже добавили/ничего не нужно).
    fun submitQuery(): GroupChip? {
        val query = newGroupName.trim()
        if (query.isEmpty()) return null
        val match = groupOptions.firstOrNull { it.equals(query, ignoreCase = true) }
        return if (match != null) {
            if (match !in selectedGroups) {
                groupChipState.addChip(GroupChip(match))
            }
            newGroupName = ""
            null
        } else {
            extraGroups = extraGroups + query
            GroupChip(query)
        }
    }

    // При сохранении введённая в поле группа (если есть) создаётся и
    // привязывается к карте — иначе она исчезла бы при выходе из диалога.
    fun saveCard() {
        submitQuery()?.let { groupChipState.addChip(it) }
        onSave(
            name.trim(),
            selectedColor,
            groupChipState.chips.map { it.text }.sorted(),
            belonging.trim(),
            cardNumber.trim(),
        )
    }

    // Есть ли что терять при выходе: в создании новой карты — всегда (карта
    // ещё не существует), в редактировании — только при реальных изменениях.
    val hasChanges = if (existing == null) {
        true
    } else {
        name.trim() != existing.name ||
                cardNumber.trim() != existing.cardNumber ||
                selectedColor != existing.colorArgb.toInt() ||
                selectedGroups.sorted() != existing.groups.sorted() ||
                belonging.trim() != existing.belonging ||
                newGroupName.isNotBlank()
    }
    var showDiscardConfirm by remember { mutableStateOf(false) }

    // Дропдаун групп открыт, пока поле групп в фокусе. Back закрывает меню,
    // снимая фокус на служебный узел, поэтому тап по полю снова его открывает.
    val groupInteractionSource = remember { MutableInteractionSource() }
    val groupsFieldFocused by groupInteractionSource.collectIsFocusedAsState()
    val groupMenuExpanded = groupsFieldFocused

    // Выход из диалога (Back, тап мимо, кнопки выхода). Back идёт по шагам:
    // 1) спрятать клавиатуру, 2) закрыть дропдаун принадлежности, 3) закрыть
    // дропдаун групп, 4) при несохранённых данных — спросить подтверждение,
    // иначе просто закрыть диалог.
    val imeVisible = WindowInsets.isImeVisible
    val keyboardController = LocalSoftwareKeyboardController.current
    fun requestDismiss() {
        if (imeVisible) {
            keyboardController?.hide()
            return
        }
        if (belongingExpanded) {
            belongingExpanded = false
            dialogFocusRequester.requestFocus()
            return
        }
        if (groupMenuExpanded) {
            // Снимаем фокус: меню закрывается, а повторный тап по полю фокусирует
            // его заново и снова раскрывает список.
            dialogFocusRequester.requestFocus()
            return
        }
        if (hasChanges) {
            showDiscardConfirm = true
        } else {
            onDismiss()
        }
    }

    AlertDialog(
        onDismissRequest = { requestDismiss() },
        title = {
            Text(
                when {
                    isEditing -> "Редактирование карты"
                    existing != null -> "Карта уже есть"
                    else -> "Новая карта"
                }
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                // Невидимый узел для снятия фокуса (см. dialogFocusRequester).
                Box(
                    modifier = Modifier
                        .size(1.dp)
                        .focusRequester(dialogFocusRequester)
                        .focusable(),
                )
                if (existing != null && !isEditing) {
                    Text(
                        text = "Карта с таким кодом уже есть. Можно обновить её данные.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                }
                Text(
                    text = "${codeLabel(format)} · " + (qr?.let { QrAnalyzer.summaryRu(it) } ?: formatRu(format)),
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
                    label = { Text("Название") },
                    placeholder = { Text("Например: Магнит, Лента") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(
                        onNext = {
                            if (name.isNotBlank()) numberFocusRequester.requestFocus()
                        },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        // Аппаратный Enter — тоже переход к номеру (IME Next
                        // срабатывает только с виртуальной клавиатуры).
                        .onPreviewKeyEvent {
                            if (it.type == KeyEventType.KeyDown &&
                                (it.key == Key.Enter || it.key == Key.NumPadEnter) &&
                                name.isNotBlank()
                            ) {
                                numberFocusRequester.requestFocus()
                                true
                            } else {
                                false
                            }
                        },
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = cardNumber,
                    onValueChange = { cardNumber = it.filterNot { ch -> ch == '\n' || ch == '\r' } },
                    label = { Text("Номер карты") },
                    placeholder = { Text("Как на пластике") },
                    supportingText = { Text("Необязательно. Покажем под кодом. Сам код не изменится.") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { belongingFocusRequester.requestFocus() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(numberFocusRequester),
                )
                Spacer(Modifier.height(12.dp))
                BelongingField(
                    value = belonging,
                    options = allBelongings,
                    expanded = belongingExpanded,
                    focusRequester = belongingFocusRequester,
                    onExpandedChange = { belongingExpanded = it },
                    onValueChange = { belonging = it },
                    onRequestFocusLoss = { dialogFocusRequester.requestFocus() },
                    onImeNext = { groupChipState.focusTextField() },
                )
                Spacer(Modifier.height(12.dp))
                // ChipTextField: выбранные группы — чипсы внутри поля (× или
                // клик по чипсу убирает). Дропдаун показывает только группы,
                // которых ещё нет среди чипсов, отфильтрованные по вводу.
                // Фокус поля отслеживаем через interactionSource: в версии
                // библиотеки 0.7.0-alpha05 state.isTextFieldFocused не сбрасывается
                // при потере фокуса (исправлено только в поздних версиях), поэтому
                // дропдаун оставался открытым. BasicTextField эмитит
                // FocusInteraction через наш interactionSource — по нему и вешаем
                // раскрытие: потеря фокуса закрывает меню.
                val query = newGroupName.trim()
                val exactMatch = groupOptions.firstOrNull {
                    it.equals(query, ignoreCase = true)
                }
                val queryIsNew = query.isNotEmpty() && exactMatch == null
                val suggestions = groupOptions.filter { group ->
                    group !in selectedGroups &&
                            (query.isEmpty() || group.contains(query, ignoreCase = true))
                }
                ExposedDropdownMenuBox(
                    // Раскрытие управляется фокусом поля: Back снимает фокус
                    // (меню закрывается), тап по полю — открывает снова.
                    expanded = groupMenuExpanded,
                    onExpandedChange = { },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    OutlinedChipTextField(
                        state = groupChipState,
                        value = newGroupName,
                        onValueChange = { if (it.length <= 30) newGroupName = it },
                        onSubmit = { submitQuery() },
                        label = { Text("Группы") },
                        placeholder = { Text("Например: Продукты, Авто") },
                        readOnlyChips = true,
                        onChipClick = { chip -> groupChipState.removeChip(chip) },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        // Enter (Done) с пустым вводом: библиотека сама чипс не
                        // добавляет — закрываем дропдаун и снимаем фокус
                        // (клавиатура уходит). С непустым вводом штатно
                        // добавляется чипс, фокус остаётся в поле.
                        keyboardActions = KeyboardActions(
                            onDone = {
                                if (newGroupName.isBlank()) {
                                    // Пустой Done: фокус на «приёмник» →
                                    // дропдаун закрывается, клавиатура уходит.
                                    dialogFocusRequester.requestFocus()
                                }
                            },
                        ),
                        // Подсказка после чипсов: библиотека показывает её, пока
                        // ввод пуст; выводим только когда есть выбранные группы.
                        hint = {
                            if (selectedGroups.isNotEmpty()) {
                                Text(
                                    text = "Можно ещё",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        interactionSource = groupInteractionSource,
                        modifier = Modifier.fillMaxWidth(),
                        // Якорь меню — сам ввод, а не всё поле: при раскрытии
                        // меню Material 3 просит фокус у «якоря», и если якорь
                        // на контейнере поля, фокус попадает в чипс/крестик,
                        // а дропдаун мигает и закрывается.
                        inputModifier = Modifier.menuAnchor(
                            ExposedDropdownMenuAnchorType.PrimaryEditable,
                        ),
                    )
                    ExposedDropdownMenu(
                        expanded = groupMenuExpanded,
                        onDismissRequest = { dialogFocusRequester.requestFocus() },
                        // Ограничиваем высоту меню: material3 считает максимальную
                        // высоту как max(место над полем, место под полем), и если
                        // групп много, меню не влезает под поле — позиция откатывается
                        // и дропдаун ложится поверх поля. С ограничением меню всегда
                        // помещается под полем, а лишние элементы скроллятся внутри.
                        modifier = Modifier.heightIn(max = 320.dp),
                    ) {
                        if (queryIsNew) {
                            DropdownMenuItem(
                                text = { Text("Создать «$query»") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Add,
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    // Как при Enter: сразу добавляем чип новой
                                    // группы и очищаем ввод (библиотека при Enter
                                    // делает то же сама, здесь — вручную)
                                    submitQuery()?.let { groupChipState.addChip(it) }
                                    newGroupName = ""
                                },
                            )
                        }
                        suggestions.forEach { group ->
                            DropdownMenuItem(
                                text = { Text(group) },
                                onClick = {
                                    groupChipState.addChip(GroupChip(group))
                                    newGroupName = ""
                                },
                            )
                        }
                        val emptyMessage = when {
                            queryIsNew || suggestions.isNotEmpty() -> null
                            exactMatch != null -> "Группа уже выбрана"
                            groupOptions.isEmpty() -> "Групп пока нет"
                            query.isNotEmpty() -> "Ничего не найдено"
                            else -> "Все группы уже выбраны"
                        }
                        if (emptyMessage != null) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = emptyMessage,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                },
                                enabled = false,
                                onClick = { },
                            )
                        }
                    }
                }
                // Back: сначала закрыть дропдаун (если открыт), затем —
                // подтверждение выхода. BackHandler объявлен ПОСЛЕ поля, чтобы
                // перекрыть собственный обработчик Back у ExposedDropdownMenuBox.
                BackHandler { requestDismiss() }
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

    if (showDiscardConfirm) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            title = { Text("Закрыть без сохранения?") },
            text = {
                Text(
                    if (existing == null) {
                        "Новая карта не будет создана."
                    } else {
                        "Изменения не будут сохранены."
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = { onDismiss() }) {
                    Text("Закрыть")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardConfirm = false }) {
                    Text("Остаться")
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BelongingField(
    value: String,
    options: List<String>,
    expanded: Boolean,
    focusRequester: FocusRequester,
    onExpandedChange: (Boolean) -> Unit,
    onValueChange: (String) -> Unit,
    onRequestFocusLoss: () -> Unit,
    onImeNext: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    LaunchedEffect(focused) {
        onExpandedChange(focused)
    }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = onExpandedChange,
        modifier = Modifier.fillMaxWidth(),
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = {
                onValueChange(it)
                onExpandedChange(true)
            },
            label = { Text("Принадлежность") },
            placeholder = { Text("Например: Семья") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(
                onNext = {
                    onExpandedChange(false)
                    onRequestFocusLoss()
                    onImeNext()
                },
            ),
            trailingIcon = {
                if (value.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            onValueChange("")
                            onExpandedChange(false)
                            onRequestFocusLoss()
                        },
                    ) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = "Очистить принадлежность",
                        )
                    }
                } else {
                    Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                }
            },
            interactionSource = interactionSource,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable),
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = {
                onExpandedChange(false)
                onRequestFocusLoss()
            },
            modifier = Modifier.heightIn(max = 280.dp),
        ) {
            val query = value.trim()
            val matches = options.filter { it.contains(query, ignoreCase = true) }
            if (query.isNotEmpty() && options.none { it.equals(query, ignoreCase = true) }) {
                DropdownMenuItem(
                    text = { Text("Выбрать «$query»") },
                    onClick = {
                        onValueChange(query)
                        onExpandedChange(false)
                        onRequestFocusLoss()
                    },
                    leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null) },
                )
            }
            matches.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        onValueChange(option)
                        onExpandedChange(false)
                        onRequestFocusLoss()
                    },
                )
            }
            if (matches.isEmpty() && query.isEmpty()) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "Пока нет принадлежностей",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    enabled = false,
                    onClick = {},
                )
            }
        }
    }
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

/** Чип поля групп: хранит имя группы. */
class GroupChip(text: String) : Chip(text)

/** Человекочитаемое название формата кода. */
fun formatRu(mlKitFormat: String): String = when (mlKitFormat) {
    "QR_CODE" -> "QR"
    "CODE_128" -> "штрих Code 128"
    "CODE_39" -> "штрих Code 39"
    "CODE_93" -> "штрих Code 93"
    "CODABAR" -> "штрих Codabar"
    "EAN_13" -> "штрих EAN-13"
    "EAN_8" -> "штрих EAN-8"
    "UPC_A" -> "штрих UPC-A"
    "UPC_E" -> "штрих UPC-E"
    "ITF" -> "штрих ITF"
    "DATA_MATRIX" -> "Data Matrix"
    "AZTEC" -> "Aztec"
    "PDF417" -> "PDF417"
    else -> mlKitFormat.lowercase().replace('_', ' ')
}
