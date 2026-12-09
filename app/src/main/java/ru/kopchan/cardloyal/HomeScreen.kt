package ru.kopchan.cardloyal

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle

/**
 * Главный экран: сетка карт в два столбца, отсортированных
 * по убыванию использования. Тап — показать код и засчитать использование,
 * долгое нажатие — сразу открыть редактирование карты.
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
    cards: SnapshotStateList<LoyaltyCard>,
    selectedGroup: String?,
    onGroupSelected: (String?) -> Unit,
    onScanClick: () -> Unit,
    onUseCard: (LoyaltyCard) -> Unit,
    onEditRequest: (LoyaltyCard) -> Unit,
) {
    val gridState = rememberLazyGridState()
    val statusBarHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val groups = CardStore.sortedGroups(cards)
    val visibleCards = if (selectedGroup == null) {
        cards
    } else {
        cards.filter { selectedGroup in it.groups }
    }
    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            floatingActionButton = {
                ExtendedFloatingActionButton(
                    onClick = onScanClick,
                    icon = { Icon(Icons.Filled.QrCodeScanner, contentDescription = null) },
                    text = { Text("Сканировать") },
                )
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
                        // Scaffold не включает FAB в innerPadding: отступ по высоте
                        // кнопки «Сканировать» (56.dp) + её нижний отступ (16.dp),
                        // чтобы кнопка не перекрывала последнюю карту, плюс зазор
                        // как между картами (12.dp).
                        bottom = innerPadding.calculateBottomPadding() + 56.dp + 16.dp + 12.dp,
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
                            modifier = if (index % 2 == 0) {
                                Modifier.padding(start = 16.dp)
                            } else {
                                Modifier.padding(end = 16.dp)
                            },
                            onClick = { onUseCard(card) },
                            onLongClick = { onEditRequest(card) },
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
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Название и группы идут плотной колонкой (фиксированный зазор
            // между ними), а счётчик использований прижат к низу карточки.
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        imageVector = if (isQr) Icons.Filled.QrCode else Icons.Filled.ConfirmationNumber,
                        contentDescription = null,
                        tint = foreground,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = card.name,
                        color = foreground,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        maxLines = if (card.groups.isEmpty()) 3 else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                // Группы карты — компактные капсулы: фон капсулы = цвет текста
                // карточки; фиксированная низкая высота вместо больших полей.
                if (card.groups.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        card.groups.forEach { group ->
                            Box(
                                modifier = Modifier
                                    .height(18.dp)
                                    .background(foreground, RoundedCornerShape(percent = 50))
                                    .padding(horizontal = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = group,
                                    color = background,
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
                    }
                }
            }
            Text(
                text = if (card.usageCount == 0) {
                    "Ещё не использовалась"
                } else {
                    "${card.usageCount} ${pluralRu(card.usageCount, "раз", "раза", "раз")}"
                },
                color = foreground.copy(alpha = 0.85f),
                fontSize = 12.sp,
            )
        }
    }
}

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
