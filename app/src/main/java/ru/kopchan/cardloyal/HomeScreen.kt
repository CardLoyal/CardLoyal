package ru.kopchan.cardloyal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle

/**
 * Главный экран: сетка карт в два столбца, отсортированных
 * по убыванию использования. Тап — показать код и засчитать использование.
 * Долгое нажатие включает режим редактирования: карта сразу выделяется,
 * один раз вибрирует телефон, у карт появляются кружки выбора, а снизу —
 * меню batch-действий (группа, удаление, экспорт). В этом режиме тап по карте
 * переключает галочку, а не открывает код.
 *
 * Шапка — первый элемент скролл-контейнера и прокручивается вместе с картами:
 * она не закреплена к верху экрана и не сворачивается. Если групп нет,
 * показывается заголовок «Карты» и сразу за ним общее количество карт мелким
 * шрифтом (просто число); если группы есть — вместо заголовка безрамочная
 * горизонтальная прокручиваемая строка капсул-групп («Все N» + каждая группа).
 * Список рисуется на весь экран, сверху — градиент от цвета фона, чтобы
 * элементы статус-бара не сливались с карточками.
 */
@Composable
fun HomeScreen(
    gridState: LazyGridState,
    cards: List<LoyaltyCard>,
    selectedGroup: String?,
    onGroupSelected: (String?) -> Unit,
    onScanClick: () -> Unit,
    onUseCard: (LoyaltyCard) -> Unit,
    selectionMode: Boolean,
    selectedIds: Set<String>,
    onEnterSelection: (LoyaltyCard) -> Unit,
    onToggleSelection: (LoyaltyCard) -> Unit,
    onExitSelection: () -> Unit,
    onSelectAll: (List<String>) -> Unit,
    onAddGroup: () -> Unit,
    onDeleteSelected: () -> Unit,
    onExportSelected: () -> Unit,
) {
    val statusBarHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val haptics = LocalHapticFeedback.current
    val usage = remember(cards) { CardStore.groupUsage(cards) }
    val groups = remember(cards) { CardStore.sortedGroups(cards, usage) }
    val visibleCards = if (selectedGroup == null) {
        cards
    } else {
        cards.filter { selectedGroup in it.groups }
    }
    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            floatingActionButton = {
                // В режиме выбора кнопка «Сканировать» не нужна и мешала бы
                // нижнему меню действий.
                if (!selectionMode) {
                    ExtendedFloatingActionButton(
                        onClick = onScanClick,
                        icon = { Icon(Icons.Filled.QrCodeScanner, contentDescription = null) },
                        text = { Text("Сканировать") },
                    )
                }
            },
            bottomBar = {
                if (selectionMode) {
                    SelectionActionBar(
                        selectedCount = selectedIds.size,
                        totalVisible = visibleCards.size,
                        onSelectAll = { onSelectAll(visibleCards.map { it.id }) },
                        onClearSelection = { onSelectAll(emptyList()) },
                        onAddGroup = onAddGroup,
                        onDelete = onDeleteSelected,
                        onExport = onExportSelected,
                        onDone = onExitSelection,
                    )
                }
            },
        ) { innerPadding ->
            if (cards.isEmpty()) {
                EmptyState(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(24.dp),
                    onScanClick = onScanClick,
                )
            } else {
                // Список рисуется на весь экран; шапка — его первый элемент и
                // прокручивается вместе с картами. Сверху отступ равен высоте
                // статус-бара (Scaffold учитывает inset сам, когда topBar нет).
                // Горизонтальные края (16.dp) заданы у каждой карточки отдельно —
                // у левой колонки start, у правой end, — чтобы строка капсул-групп
                // в шапке была безрамочной и прокручивалась на всю ширину экрана.
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(
                        top = innerPadding.calculateTopPadding(),
                        // Scaffold учитывает bottomBar в innerPadding. Без меню
                        // выбора добавляем место под FAB: его высота (56.dp) +
                        // нижний отступ (16.dp) + зазор между картами (12.dp),
                        // чтобы кнопка не перекрывала последнюю карту.
                        bottom = if (selectionMode) {
                            innerPadding.calculateBottomPadding() + 12.dp
                        } else {
                            innerPadding.calculateBottomPadding() + 56.dp + 16.dp + 12.dp
                        },
                    ),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    // Шапка — обычный элемент списка на всю ширину: заголовок «Карты»
                    // с количеством карт мелким шрифтом или строка капсул-групп.
                    item(key = "header", span = { GridItemSpan(maxLineSpan) }) {
                        if (groups.isEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 12.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Карты",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.alignByBaseline(),
                                )
                                Text(
                                    text = cards.size.toString(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .padding(start = 8.dp)
                                        .alignByBaseline(),
                                )
                            }
                        } else {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                item {
                                    GroupCapsule(
                                        label = "Все",
                                        count = cards.size,
                                        selected = selectedGroup == null,
                                        onClick = { onGroupSelected(null) },
                                    )
                                }
                                groups.forEach { group ->
                                    item {
                                        GroupCapsule(
                                            label = group,
                                            count = cards.count { group in it.groups },
                                            selected = selectedGroup == group,
                                            onClick = { onGroupSelected(group) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    itemsIndexed(
                        items = visibleCards,
                        key = { _, card -> card.id },
                    ) { index, card ->
                        CardItem(
                            card = card,
                            // При активном фильтре текущая группа на картах
                            // не показывается (иначе она была бы у всех карт).
                            groups = CardStore.cardGroupsForDisplay(
                                card = card,
                                cards = cards,
                                usage = usage,
                                hiddenGroup = selectedGroup,
                            ),
                            modifier = if (index % 2 == 0) {
                                Modifier.padding(start = 16.dp)
                            } else {
                                Modifier.padding(end = 16.dp)
                            },
                            onClick = {
                                if (selectionMode) onToggleSelection(card) else onUseCard(card)
                            },
                            onLongClick = {
                                if (!selectionMode) {
                                    // Одна вибрация на вход в режим редактирования.
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onEnterSelection(card)
                                }
                            },
                            selecting = selectionMode,
                            selected = card.id in selectedIds,
                        )
                    }
                }
            }
        }
        // Градиент от полупрозрачного цвета фона до полностью прозрачного поверх
        // статуса-бара: карточки заметно просвечивают под иконками, но не сливаются
        // с ними, а плавный переход читается как градиент, а не как полоса.
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(statusBarHeight + 40.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.background.copy(alpha = 0.5f),
                            MaterialTheme.colorScheme.background.copy(alpha = 0f),
                        ),
                    )
                ),
        )
    }
}

/** Капсула группы в шапке: название + количество карт. */
@Composable
private fun GroupCapsule(
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(percent = 50),
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest
        },
        contentColor = if (selected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun CardItem(
    card: LoyaltyCard,
    groups: List<String>,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    selecting: Boolean = false,
    selected: Boolean = false,
) {
    val background = Color(card.colorArgb)
    val foreground = Color(textColorFor(card.colorArgb).toLong())
    val isQr = CodeRenderer.isQr(card.format)

    Card(
        colors = CardDefaults.cardColors(containerColor = background),
        shape = RoundedCornerShape(18.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(130.dp)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                // Название и группы идут плотной колонкой (фиксированный зазор
                // между ними), а счётчик использований прижат к низу карточки.
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        // В режиме выбора справа сверху — кружок галочки,
                        // поэтому название не заезжает под него.
                        modifier = Modifier.padding(end = if (selecting) 28.dp else 0.dp),
                    ) {
                        CardLogo(card.logoId, 32.dp) {
                            Icon(
                                imageVector = if (isQr) Icons.Filled.QrCode else Icons.Filled.ConfirmationNumber,
                                contentDescription = null,
                                tint = foreground,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = card.name,
                            color = foreground,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            maxLines = if (card.groups.isEmpty()) 3 else 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    // Группы карты — компактные капсулы: фон капсулы = цвет текста
                    // карточки; фиксированная низкая высота вместо больших полей.
                    if (groups.isNotEmpty()) {
                        GroupCapsuleRow(
                            groups = groups,
                            capsuleBackground = foreground,
                            capsuleContent = background,
                        )
                    }
                }
                if (card.belonging.isNotBlank() || card.usageCount > 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (card.belonging.isNotBlank()) {
                            Text(
                                text = card.belonging,
                                color = foreground.copy(alpha = 0.85f),
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                        if (card.usageCount > 0) {
                            Text(
                                text = "${card.usageCount}x",
                                color = foreground.copy(alpha = 0.85f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 6.dp),
                            )
                        }
                    }
                }
            }
            if (selecting) {
                SelectionMark(
                    selected = selected,
                    foreground = foreground,
                    background = background,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp),
                )
            }
        }
    }
}

/**
 * Кружок выбора в правом верхнем углу карточки: пустой контур или залитый
 * с галочкой. Хитбокс чуть больше видимого круга — удобнее попадать пальцем.
 */
@Composable
private fun SelectionMark(
    selected: Boolean,
    foreground: Color,
    background: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(if (selected) foreground else background.copy(alpha = 0.35f))
            .border(2.dp, foreground, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = "Выбрана",
                tint = background,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

/**
 * Нижнее меню режима редактирования. Слева — сколько карт выбрано и быстрые
 * «Все» / «Снять», справа — действия: группа, удаление, экспорт и выход.
 */
@Composable
private fun SelectionActionBar(
    selectedCount: Int,
    totalVisible: Int,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onAddGroup: () -> Unit,
    onDelete: () -> Unit,
    onExport: () -> Unit,
    onDone: () -> Unit,
) {
    val hasSelection = selectedCount > 0
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 3.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.padding(start = 8.dp)) {
                Text(
                    text = if (hasSelection) "Выбрано: $selectedCount" else "Выберите карты",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = if (hasSelection && selectedCount == totalVisible) {
                        "Снять выделение"
                    } else {
                        "Выбрать все ($totalVisible)"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable(
                        onClick = if (hasSelection && selectedCount == totalVisible) {
                            onClearSelection
                        } else {
                            onSelectAll
                        },
                    ),
                )
            }
            Spacer(Modifier.weight(1f))
            SelectionAction(
                icon = Icons.Filled.CreateNewFolder,
                label = "Группа",
                enabled = hasSelection,
                onClick = onAddGroup,
            )
            SelectionAction(
                icon = Icons.Filled.Delete,
                label = "Удалить",
                enabled = hasSelection,
                onClick = onDelete,
            )
            SelectionAction(
                icon = Icons.Filled.Share,
                label = "Экспорт",
                enabled = hasSelection,
                onClick = onExport,
            )
            TextButton(onClick = onDone) {
                Text("Готово")
            }
        }
    }
}

/** Кнопка нижнего меню: иконка с подписью, гаснет без выбранных карт. */
@Composable
private fun SelectionAction(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val color = if (enabled) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    }
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = color,
            modifier = Modifier.size(22.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontSize = 10.sp,
            maxLines = 1,
        )
    }
}

/**
 * Капсулы групп на карте: максимум две строки. Если все группы не помещаются,
 * в конце последней строки показывается капсула «...» — так место остаётся под
 * уже показанные группы, а не под горизонтальную прокрутку.
 *
 * Порядок групп приходит отсортированным (сначала редкие и свежие).
 */
@Composable
private fun GroupCapsuleRow(
    groups: List<String>,
    capsuleBackground: Color,
    capsuleContent: Color,
) {
    val density = LocalDensity.current
    val capsuleHeightPx = with(density) { CAPSULE_HEIGHT.roundToPx() }
    val gapPx = with(density) { 4.dp.roundToPx() }

    SubcomposeLayout { constraints ->
        val itemConstraints = Constraints(maxWidth = constraints.maxWidth)

        val capsules = subcompose("capsules") {
            groups.forEach { group ->
                GroupCapsuleCard(group, capsuleBackground, capsuleContent)
            }
        }.map { it.measure(itemConstraints) }
        val overflow = subcompose("overflow") {
            GroupCapsuleCard("...", capsuleBackground, capsuleContent)
        }.first().measure(itemConstraints)

        // Раскладываем по двум строкам; если что-то не влезает, резервируем
        // место под капсулу «...» и укладываем остальное заново.
        val widths = capsules.map { it.width }
        val fullLimits = listOf(constraints.maxWidth, constraints.maxWidth)
        var rows = packRows(widths, fullLimits, gapPx)

        if (widths.size > rows.sumOf { it.size }) {
            val reducedLimit = (constraints.maxWidth - overflow.width - gapPx).coerceAtLeast(0)
            // Если вторая строка пуста, троеточие попадёт в первую строку — урезаем её;
            // иначе урезаем только вторую строку.
            val limitsWithOverflow = if (rows[1].isEmpty()) {
                listOf(reducedLimit, constraints.maxWidth)
            } else {
                listOf(constraints.maxWidth, reducedLimit)
            }
            rows = packRows(widths, limitsWithOverflow, gapPx)

            // На случай если после урезания второй строки она вдруг опустела:
            if (rows[1].isEmpty()) {
                rows = packRows(widths, listOf(reducedLimit, constraints.maxWidth), gapPx)
            }
        }
        val hidden = widths.size - rows.sumOf { it.size }
        val visibleRows = rows.filter { it.isNotEmpty() }
        val lastRow = visibleRows.lastOrNull()

        val rowWidth = visibleRows.maxOf { row ->
            val baseWidth = row.sumOf { capsules[it].width } + gapPx * (row.size - 1)
            if (row === lastRow && hidden > 0) {
                baseWidth + gapPx + overflow.width
            } else {
                baseWidth
            }
        }.coerceAtMost(constraints.maxWidth)
        val height = visibleRows.size * capsuleHeightPx +
                (visibleRows.size - 1).coerceAtLeast(0) * gapPx

        layout(width = rowWidth, height = height.coerceAtLeast(capsuleHeightPx)) {
            var y = 0
            visibleRows.forEach { row ->
                var x = 0
                row.forEach { index ->
                    capsules[index].place(x, y)
                    x += capsules[index].width + gapPx
                }
                if (row === lastRow && hidden > 0) {
                    overflow.place(x, y)
                }
                y += capsuleHeightPx + gapPx
            }
        }
    }
}

/** Капсула группы на карте: компактная, фон — цвет текста карточки. */
@Composable
private fun GroupCapsuleCard(
    label: String,
    capsuleBackground: Color,
    capsuleContent: Color,
) {
    Box(
        modifier = Modifier
            .height(CAPSULE_HEIGHT)
            .background(capsuleBackground, RoundedCornerShape(percent = 50))
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = capsuleContent,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(
                platformStyle = PlatformTextStyle(
                    includeFontPadding = false
                ),
                lineHeight = 10.sp, // Делаем высоту строки равной размеру шрифта
                lineHeightStyle = LineHeightStyle(
                    alignment = LineHeightStyle.Alignment.Center,
                    trim = LineHeightStyle.Trim.Both
                )
            )
        )
    }
}

/**
 * Раскладка капсул по строкам: [widths] — ширины в px, [limit] — доступная
 * ширина, [gap] — зазор между капсулами. Возвращает индексы капсул по строкам
 * (не более двух); непоместившиеся в строки просто не попадают в результат.
 */
private fun packRows(widths: List<Int>, limits: List<Int>, gap: Int): List<List<Int>> {
    val rows = MutableList(2) { mutableListOf<Int>() }
    val used = MutableList(2) { 0 }
    var currentRow = 0

    widths.forEachIndexed { index, width ->
        if (currentRow > 1) return@forEachIndexed
        val limit = limits[currentRow]
        val needed = if (rows[currentRow].isEmpty()) width else used[currentRow] + gap + width

        if (needed <= limit) {
            used[currentRow] = needed
            rows[currentRow].add(index)
        } else if (currentRow == 0 && width <= limits[1]) {
            currentRow = 1
            used[1] = width
            rows[1].add(index)
        } else {
            currentRow = 2 // Дальше не помещается, прекращаем раскладку
        }
    }
    return rows
}

private val CAPSULE_HEIGHT = 18.dp

@Composable
private fun EmptyState(modifier: Modifier = Modifier, onScanClick: () -> Unit) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            Icons.Filled.CardGiftcard,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(72.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = "Карт пока нет",
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Text(
            text = "Отсканируйте штрих-код или QR-код карты лояльности, чтобы добавить её в список",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp, bottom = 24.dp),
        )
        Box(contentAlignment = Alignment.Center) {
            Button(onClick = onScanClick) {
                Text("Отсканировать карту")
            }
        }
    }
}
