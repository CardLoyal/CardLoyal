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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * Главный экран: сетка карт в два столбца, отсортированных
 * по убыванию использования. Тап — показать код и засчитать использование,
 * долгое нажатие — сразу открыть редактирование карты.
 *
 * В шапке — заголовок и горизонтальный список групп-капсул с количеством
 * карт («Все N» + каждая группа). Шапка целиком (заголовок и строка групп)
 * уезжает при прокрутке как единое целое, только когда список реально
 * прокручиваем (на коротком списке остаётся на месте); список рисуется
 * под статус-баром и под панелью системной навигации, сверху — градиент
 * от цвета фона, чтобы элементы статус-бара не сливались с карточками.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    cards: SnapshotStateList<LoyaltyCard>,
    selectedGroup: String?,
    onGroupSelected: (String?) -> Unit,
    onScanClick: () -> Unit,
    onUseCard: (LoyaltyCard) -> Unit,
    onEditRequest: (LoyaltyCard) -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    val gridState = rememberLazyGridState()
    // Заголовок «уходит» только когда список реально прокручиваем —
    // на коротком списке он остаётся на месте.
    val listScrollable = gridState.canScrollForward || gridState.canScrollBackward
    val statusBarHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // Высота всей шапки (заголовок + строка групп): уезжает как единое целое.
    var headerHeightPx by remember { mutableFloatStateOf(0f) }
    val groups = groupsOf(cards)
    val visibleCards = if (selectedGroup == null) {
        cards
    } else {
        cards.filter { selectedGroup in it.groups }
    }
    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                // Шапка — один блок: заголовок и капсулы групп. Вся шапка сдвигается
                // на свою высоту при сворачивании, поэтому полоса в зоне статус-бара
                // не остаётся, а строка групп уезжает вместе с заголовком.
                Column(
                    modifier = Modifier
                        .onGloballyPositioned { coords ->
                            headerHeightPx = coords.size.height.toFloat()
                            // Предел смещения задаёт вся шапка, а не отдельный TopAppBar
                            scrollBehavior.state.heightOffsetLimit = -headerHeightPx
                        }
                        .offset {
                            IntOffset(
                                x = 0,
                                y = -(headerHeightPx * scrollBehavior.state.collapsedFraction)
                                    .roundToInt(),
                            )
                        },
                ) {
                    CenterAlignedTopAppBar(
                        title = { Text("Карты лояльности") },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background,
                            scrolledContainerColor = MaterialTheme.colorScheme.background,
                        ),
                    )
                    if (cards.isNotEmpty()) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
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
            },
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
                // Список рисуется на весь экран — под статус-баром и под панелью
                // навигации; отступы только в contentPadding, поэтому элементы
                // прокручиваются под системными барами.
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        top = innerPadding.calculateTopPadding(),
                        end = 16.dp,
                        bottom = innerPadding.calculateBottomPadding(),
                    ),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .nestedScroll(
                            if (listScrollable) {
                                scrollBehavior.nestedScrollConnection
                            } else {
                                EmptyNestedScroll
                            }
                        ),
                ) {
                    items(visibleCards, key = { it.id }) { card ->
                        CardItem(
                            card = card,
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
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val background = Color(card.colorArgb)
    val foreground = Color(textColorFor(card.colorArgb).toLong())
    val isQr = CodeRenderer.isQr(card.format)

    Card(
        colors = CardDefaults.cardColors(containerColor = background),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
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
            // Группы карты — капсулы: фон капсулы = цвет текста карточки
            if (card.groups.isNotEmpty()) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    card.groups.forEach { group ->
                        Box(
                            modifier = Modifier
                                .background(foreground, RoundedCornerShape(percent = 50))
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = group,
                                color = background,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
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

/** Пустое соединение: когда список не прокручиваем, жесты не уходят заголовку. */
private object EmptyNestedScroll : NestedScrollConnection