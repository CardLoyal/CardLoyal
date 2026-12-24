package ru.kopchan.cardloyal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Добавление группы сразу нескольким выбранным картам. Существующие группы
 * подставляются капсулами, новую можно ввести текстом.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddGroupToSelectedDialog(
    cardCount: Int,
    allGroups: List<String>,
    onDismiss: () -> Unit,
    onApply: (String) -> Unit,
) {
    var value by remember { mutableStateOf("") }
    val name = value.trim()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Добавить в группу") },
        text = {
            Column {
                Text(
                    text = if (cardCount == 1) "Будет добавлена 1 карта" else "Будет добавлено карт: $cardCount",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = value,
                    onValueChange = { if (it.length <= 30) value = it },
                    label = { Text("Группа") },
                    placeholder = { Text("Например: Семья") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (allGroups.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Существующие группы",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        allGroups.forEach { group ->
                            FilterChip(
                                selected = name.equals(group, ignoreCase = true),
                                onClick = { value = group },
                                label = { Text(group) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onApply(name) },
                enabled = name.isNotEmpty(),
            ) {
                Text(if (cardCount == 1) "Добавить" else "Добавить всем")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        },
    )
}

/** Подтверждение удаления нескольких карт. */
@Composable
fun DeleteCardsDialog(
    cards: List<LoyaltyCard>,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (cards.size == 1) "Удалить карту?" else "Удалить карты?") },
        text = {
            Column {
                Text(
                    if (cards.size == 1) {
                        "Карта «${cards.first().name}» будет удалена."
                    } else {
                        "Будет удалено карт: ${cards.size}."
                    }
                )
                Spacer(Modifier.height(8.dp))
                if (cards.size > 1) {
                    Text(
                        text = cards.joinToString(", ") { it.name },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 4,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Действие нельзя отменить.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Удалить", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        },
    )
}

/**
 * Подтверждение импорта карт из файла или ссылки. Карты с уже существующим
 * кодом пропускаются — чтобы импорт не плодил дубликаты.
 */
@Composable
fun ImportCardsDialog(
    incoming: List<LoyaltyCard>,
    existingCodes: Set<String>,
    onDismiss: () -> Unit,
    onImport: () -> Unit,
) {
    val fresh = incoming.count { it.code !in existingCodes }
    val skipped = incoming.size - fresh
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Импорт карт") },
        text = {
            Column {
                Text(
                    text = if (incoming.size == 1) {
                        "Найдена 1 карта: ${incoming.first().name}"
                    } else {
                        "Найдено карт: ${incoming.size}"
                    },
                    style = MaterialTheme.typography.bodyLarge,
                )
                if (skipped > 0) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Уже есть в приложении и будут пропущены: $skipped",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (fresh == 0) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Все карты из импорта уже есть.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = onImport, enabled = fresh > 0) {
                Text("Импортировать")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        },
    )
}
