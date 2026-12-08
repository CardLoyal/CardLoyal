package ru.kopchan.cardloyal

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.lifecycle.LifecycleOwner

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Edge-to-edge: системные бары прозрачные, иконки адаптируются под тему
        enableEdgeToEdge()
        CardStore.init(this)
        setContent {
            val darkTheme = isSystemInDarkTheme()
            MaterialTheme(
                colorScheme = if (darkTheme) darkColorScheme() else lightColorScheme(),
            ) {
                Surface {
                    App(lifecycleOwner = this)
                }
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun App(lifecycleOwner: LifecycleOwner) {
    var scanning by remember { mutableStateOf(false) }
    // Код и формат freshly отсканированного кода (для диалога добавления)
    var scannedCode by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showCard by remember { mutableStateOf<LoyaltyCard?>(null) }
    var editTarget by remember { mutableStateOf<LoyaltyCard?>(null) }
    var deleteTarget by remember { mutableStateOf<LoyaltyCard?>(null) }

    val cards: SnapshotStateList<LoyaltyCard> = remember {
        CardStore.loadSorted().toMutableStateList()
    }

    fun persistAndResort() {
        val sorted = CardStore.sortCards(cards.toList())
        cards.clear()
        cards.addAll(sorted)
        CardStore.save(cards)
    }

    BackHandler(enabled = scanning) { scanning = false }

    if (scanning) {
        ScanScreen(
            lifecycleOwner = lifecycleOwner,
            onBack = { scanning = false },
            onDetected = { code, format ->
                scanning = false
                scannedCode = code to format
            },
        )
    } else {
        HomeScreen(
            cards = cards,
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
            onDeleteRequest = { card -> deleteTarget = card },
        )
    }

    // Диалог добавления новой карты после сканирования
    scannedCode?.let { (code, format) ->
        val existing = cards.firstOrNull { it.code == code }
        AddCardDialog(
            code = code,
            format = format,
            existing = existing,
            onDismiss = { scannedCode = null },
            onSave = { name, color ->
                val index = existing?.let { c -> cards.indexOfFirst { it.id == c.id } }
                if (index != null && index >= 0) {
                    cards[index] = cards[index].copy(name = name, colorArgb = color.toLong())
                } else {
                    cards.add(
                        0,
                        LoyaltyCard(
                            name = name,
                            code = code,
                            format = format,
                            colorArgb = color.toLong(),
                        )
                    )
                }
                persistAndResort()
                scannedCode = null
            },
        )
    }

    // Диалог показа кода карты; карандаш — переход к редактированию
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
                    if (current.usageCount > 0) {
                        cards[index] = current.copy(usageCount = current.usageCount - 1)
                    }
                    persistAndResort()
                    editTarget = cards[index]
                }
                showCard = null
            },
        )
    }

    // Диалог редактирования существующей карты (тот же, что и после сканирования)
    editTarget?.let { card ->
        AddCardDialog(
            code = card.code,
            format = card.format,
            existing = card,
            isEditing = true,
            onDismiss = { editTarget = null },
            onSave = { name, color ->
                val index = cards.indexOfFirst { it.id == card.id }
                if (index >= 0) {
                    cards[index] = cards[index].copy(name = name, colorArgb = color.toLong())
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

    // Подтверждение удаления
    deleteTarget?.let { card ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Удалить карту?") },
            text = { Text("Карта «${card.name}» будет удалена из списка.") },
            confirmButton = {
                TextButton(onClick = {
                    cards.removeAll { it.id == card.id }
                    persistAndResort()
                    deleteTarget = null
                }) {
                    Text("Удалить")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("Отмена")
                }
            },
        )
    }
}