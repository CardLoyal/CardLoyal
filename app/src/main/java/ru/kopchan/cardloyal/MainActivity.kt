package ru.kopchan.cardloyal

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    /**
     * Ссылка-приглашение (`https://cardloyal.github.io/import?json=…` или
     * старая `cardloyal://import?json=…`), по которой запустили
     * приложение. Читается из Compose: если ссылка пришла при уже открытом
     * приложении, [onNewIntent] обновляет состояние — диалог импорта появится
     * без перезапуска.
     */
    internal val importLink = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Edge-to-edge: системные бары прозрачные, иконки адаптируются под тему
        enableEdgeToEdge()
        if (!CardStore.init(this)) {
            Toast.makeText(this, "Не удалось прочитать даты создания групп", Toast.LENGTH_LONG).show()
        }
        var damaged = false
        val cards = CardStore.loadSorted {
            damaged = true
            Toast.makeText(this, "Часть данных повреждена. Исходная копия сохранена.", Toast.LENGTH_LONG).show()
        }.toMutableStateList()
        handleImportIntent(intent)
        setContent {
            LaunchedEffect(Unit) {
                if (!damaged) {
                    val used = cards.mapNotNull { it.logoId }.toSet()
                    withContext(Dispatchers.IO) { cleanOldLogos(applicationContext, used) }
                }
            }
            val darkTheme = isSystemInDarkTheme()
            MaterialTheme(
                colorScheme = if (darkTheme) darkColorScheme() else lightColorScheme(),
            ) {
                Surface {
                    App(lifecycleOwner = this, activity = this, cards = cards)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleImportIntent(intent)
    }

    private fun handleImportIntent(intent: Intent?) {
        val url = intent?.data?.toString() ?: return
        if (CardExport.isOurLink(url)) importLink.value = url
    }
}

@androidx.compose.runtime.Composable
private fun App(lifecycleOwner: LifecycleOwner, activity: MainActivity, cards: SnapshotStateList<LoyaltyCard>) {
    val context = LocalContext.current
    var scanning by remember { mutableStateOf(false) }
    // Код, формат и (для QR) структура freshly отсканированного кода
    var scannedCode by remember { mutableStateOf<ScannedCode?>(null) }
    var showCard by remember { mutableStateOf<LoyaltyCard?>(null) }
    var editTarget by remember { mutableStateOf<LoyaltyCard?>(null) }

    // Режим редактирования: долгое нажатие по карте включает его и выделяет
    // эту карту; тап по картам переключает галочки; нижнее меню — групповые
    // действия.
    var selectionMode by remember { mutableStateOf(false) }
    val selectedIds = remember { mutableStateListOf<String>() }
    var showAddGroup by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    // Карты, для которых открыто меню «Поделиться» (выделение или одна карта).
    var exportCards by remember { mutableStateOf<List<LoyaltyCard>?>(null) }
    // Карты, ожидающие подтверждения импорта из файла или ссылки.
    var pendingImport by remember { mutableStateOf<List<LoyaltyCard>?>(null) }

    // При запуске открывается последняя открытая группа; если её уже нет
    // (все карты удалены или из группы убрали все отметки) — «Все».
    var selectedGroup by remember {
        val saved = CardStore.loadLastGroup()
        mutableStateOf(saved?.takeIf { group -> cards.any { group in it.groups } })
    }
    // Варианты для single-select поля «Принадлежность».
    val allBelongings = cards
        .map { it.belonging }
        .filter { it.isNotBlank() }
        .distinct()
        .sorted()

    fun exitSelection() {
        selectionMode = false
        selectedIds.clear()
    }

    fun persistAndResort() {
        val sorted = CardStore.sortCards(cards.toList())
        cards.clear()
        cards.addAll(sorted)
        // Если выбранная группа исчезла (удалили все её карты) — сброс на «Все»
        if (selectedGroup != null && cards.none { selectedGroup in it.groups }) {
            selectedGroup = null
            CardStore.saveLastGroup(null)
        }
        CardStore.save(cards)
        // Удалённые/пересозданные карты не должны оставаться выделенными.
        selectedIds.removeAll { id -> cards.none { it.id == id } }
    }

    fun importCards(incoming: List<LoyaltyCard>) {
        val existingCodes = cards.map { it.code }.toSet()
        val fresh = incoming.filter { it.code.isNotBlank() && it.code !in existingCodes }
        if (fresh.isNotEmpty()) {
            cards.addAll(fresh)
            persistAndResort()
        }
        Toast.makeText(
            context,
            if (fresh.isEmpty()) {
                "Все карты уже есть в приложении"
            } else {
                "Импортировано карт: ${fresh.size}"
            },
            Toast.LENGTH_SHORT,
        ).show()
    }

    // Ссылка-приглашение: разбираем JSON из URL и показываем подтверждение.
    val incomingLink = activity.importLink.value
    LaunchedEffect(incomingLink) {
        val url = incomingLink ?: return@LaunchedEffect
        val imported = withContext(Dispatchers.Default) { CardExport.fromLink(url) }
        activity.importLink.value = null
        if (imported.isNullOrEmpty()) {
            Toast.makeText(context, "Не удалось прочитать ссылку", Toast.LENGTH_SHORT).show()
        } else {
            pendingImport = imported
        }
    }

    BackHandler(enabled = scanning || selectionMode) {
        when {
            scanning -> scanning = false
            selectionMode -> exitSelection()
        }
    }

    val gridState = rememberLazyGridState()
    if (scanning) {
        ScanScreen(
            lifecycleOwner = lifecycleOwner,
            onBack = { scanning = false },
            onDetected = { scanned ->
                scanning = false
                scannedCode = scanned
            },
            onImportCards = { imported ->
                scanning = false
                pendingImport = imported
            },
        )
    } else if (scannedCode == null && editTarget == null) {
        HomeScreen(
            gridState = gridState,
            cards = cards.toList(),
            selectedGroup = selectedGroup,
            onGroupSelected = { group ->
                selectedGroup = group
                CardStore.saveLastGroup(group)
            },
            onScanClick = { scanning = true },
            onUseCard = { card ->
                val index = cards.indexOfFirst { it.id == card.id }
                if (index >= 0) {
                    val updated = cards[index].copy(usageCount = cards[index].usageCount + 1)
                    cards[index] = updated
                    persistAndResort()
                    showCard = updated
                }
            },
            selectionMode = selectionMode,
            selectedIds = selectedIds.toSet(),
            onEnterSelection = { card ->
                selectionMode = true
                if (card.id !in selectedIds) selectedIds.add(card.id)
            },
            onToggleSelection = { card ->
                if (card.id in selectedIds) {
                    selectedIds.remove(card.id)
                } else {
                    selectedIds.add(card.id)
                }
            },
            onExitSelection = { exitSelection() },
            onSelectAll = { ids ->
                selectedIds.clear()
                selectedIds.addAll(ids)
            },
            onAddGroup = { showAddGroup = true },
            onDeleteSelected = { showDeleteConfirm = true },
            onExportSelected = {
                val chosen = cards.filter { it.id in selectedIds }
                if (chosen.isNotEmpty()) exportCards = chosen
            },
        )
    }

    // Добавление и повторное сканирование карты.
    scannedCode?.let { scanned ->
        val existing = cards.firstOrNull { it.code == scanned.code }
        // Матрица не нужна, если код штатный: он и так воспроизводится точно.
        val reusableQr = existing?.qr?.takeIf {
            it.matrix == null || QrAnalyzer.isUsableMatrix(it, scanned.code)
        }
        CardEditorScreen(
            code = scanned.code,
            format = scanned.format,
            qr = scanned.qr ?: reusableQr,
            suggestedName = remember(scanned) {
                if (existing == null) suggestCardName(scanned.code, scanned.format, cards) else null
            },
            existing = existing,
            allGroups = CardStore.sortedGroups(cards),
            allBelongings = allBelongings,
            onDismiss = { scannedCode = null },
            onSave = { name, color, groups, belonging, cardNumber, logoId ->
                val index = existing?.let { c -> cards.indexOfFirst { it.id == c.id } }
                if (index != null && index >= 0) {
                    cards[index] = cards[index].copy(
                        name = name,
                        cardNumber = cardNumber,
                        logoId = logoId,
                        colorArgb = color.toLong(),
                        groups = groups,
                        belonging = belonging,
                        // Новая матрица битая/не разобралась — старую невалидную
                        // не тащим дальше, показываем код сверху.
                        qr = scanned.qr ?: reusableQr,
                    )
                } else {
                    cards.add(
                        0,
                        LoyaltyCard(
                            name = name,
                            cardNumber = cardNumber,
                            logoId = logoId,
                            code = scanned.code,
                            format = scanned.format,
                            colorArgb = color.toLong(),
                            groups = groups,
                            belonging = belonging,
                            qr = scanned.qr,
                        )
                    )
                }
                persistAndResort()
                scannedCode = null
            },
        )
    }

    // Диалог показа кода карты; карандаш — переход к редактированию,
    // «поделиться» — одиночный экспорт.
    showCard?.let { card ->
        ShowCardDialog(
            card = card,
            onDismiss = { showCard = null },
            onEdit = {
                // Открытие карты ради редактирования — не использование:
                // отменяем +1, который поставил тап по карточке
                val index = cards.indexOfFirst { it.id == card.id }
                if (index >= 0) {
                    val current = cards[index]
                    val updated = if (current.usageCount > 0) {
                        current.copy(usageCount = current.usageCount - 1)
                    } else {
                        current
                    }
                    cards[index] = updated
                    // persistAndResort() пересортировывает список — карта может
                    // переехать на другой индекс, поэтому открываем сам объект,
                    // а не cards[index] (иначе редактируется другая карта)
                    persistAndResort()
                    editTarget = updated
                }
                showCard = null
            },
            onShare = {
                // Экспорт одной карты; использование при этом не отменяем.
                showCard = null
                exportCards = listOf(card)
            },
        )
    }

    // Редактирование существующей карты.
    editTarget?.let { card ->
        CardEditorScreen(
            code = card.code,
            format = card.format,
            qr = card.qr,
            existing = card,
            allGroups = CardStore.sortedGroups(cards),
            allBelongings = allBelongings,
            isEditing = true,
            onDismiss = { editTarget = null },
            onSave = { name, color, groups, belonging, cardNumber, logoId ->
                val index = cards.indexOfFirst { it.id == card.id }
                if (index >= 0) {
                    cards[index] = cards[index].copy(
                        name = name,
                        cardNumber = cardNumber,
                        logoId = logoId,
                        colorArgb = color.toLong(),
                        groups = groups,
                        belonging = belonging,
                    )
                    persistAndResort()
                }
                editTarget = null
            },
            onDelete = {
                cards.removeAll { it.id == card.id }
                persistAndResort()
                editTarget = null
            },
        )
    }

    // Группа сразу для всех выделенных карт.
    if (showAddGroup) {
        val chosen = selectedIds.toSet()
        AddGroupToSelectedDialog(
            cardCount = chosen.size,
            allGroups = CardStore.sortedGroups(cards),
            onDismiss = { showAddGroup = false },
            onApply = { group ->
                cards.indices.toList().forEach { index ->
                    val card = cards[index]
                    if (card.id in chosen && group !in card.groups) {
                        cards[index] = card.copy(groups = (card.groups + group).sorted())
                    }
                }
                persistAndResort()
                showAddGroup = false
                exitSelection()
            },
        )
    }

    // Удаление всех выделенных карт.
    if (showDeleteConfirm) {
        val chosen = cards.filter { it.id in selectedIds }
        DeleteCardsDialog(
            cards = chosen,
            onDismiss = { showDeleteConfirm = false },
            onConfirm = {
                cards.removeAll { it.id in selectedIds }
                persistAndResort()
                showDeleteConfirm = false
                exitSelection()
            },
        )
    }

    // Экспорт: выделенные карты или одна карта из диалога показа.
    exportCards?.let { chosen ->
        CardExportDialog(
            cards = chosen,
            onDismiss = { exportCards = null },
        )
    }

    // Подтверждение импорта из файла или ссылки.
    pendingImport?.let { incoming ->
        ImportCardsDialog(
            incoming = incoming,
            existingCodes = cards.map { it.code }.toSet(),
            onDismiss = { pendingImport = null },
            onImport = {
                pendingImport = null
                importCards(incoming)
            },
        )
    }
}
