package ru.kopchan.cardloyal

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Меню экспорта выбранных карт:
 * - JSON-файлом (мессенджер, почта, «Сохранить в файлы» из системного листа);
 * - JSON в буфер обмена;
 * - PNG-изображениями (каждая карта — диалог на прозрачном фоне);
 * - PNG-файлами в выбранную папку;
 * - ссылкой `cardloyal://…` c JSON внутри.
 *
 * Дорогие операции (отрисовка картинок) выполняются в фоне, поэтому диалог
 * показывает индикатор и не закрывается, пока файлы не готовы.
 */
@Composable
fun CardExportDialog(
    cards: List<LoyaltyCard>,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }

    val folderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                CardShare.saveImagesToFolder(context, cards, treeUri)
            }
            busy = false
            android.widget.Toast.makeText(
                context,
                if (saved > 0) "Сохранено изображений: $saved" else "Не удалось сохранить",
                android.widget.Toast.LENGTH_SHORT,
            ).show()
            onDismiss()
        }
    }

    fun shareImages() {
        busy = true
        scope.launch {
            val uris = withContext(Dispatchers.IO) { CardShare.imageUris(context, cards) }
            busy = false
            val subject = if (cards.size == 1) "Карта ${cards.first().name}" else "Карты CardLoyal"
            CardShare.shareFiles(context, uris, "image/png", subject)
            onDismiss()
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (cards.size == 1) "Поделиться картой" else "Поделиться картами",
                    modifier = Modifier.weight(1f),
                )
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = if (cards.size == 1) {
                        cards.first().name
                    } else {
                        "Выбрано карт: ${cards.size}"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                ExportRow(
                    icon = Icons.AutoMirrored.Filled.InsertDriveFile,
                    title = "JSON-файл",
                    subtitle = "Отправить в мессенджер или сохранить",
                    enabled = !busy,
                    onClick = {
                        CardShare.shareJson(context, cards)
                        onDismiss()
                    },
                )
                ExportRow(
                    icon = Icons.Filled.ContentCopy,
                    title = "JSON в буфер",
                    subtitle = "Вставить в чат или текстовый файл",
                    enabled = !busy,
                    onClick = {
                        CardShare.copyJson(context, cards)
                        onDismiss()
                    },
                )
                ExportRow(
                    icon = Icons.Filled.Image,
                    title = "Изображения карт",
                    subtitle = "PNG с прозрачным фоном, по одной на карту",
                    enabled = !busy,
                    onClick = { shareImages() },
                )
                ExportRow(
                    icon = Icons.Filled.Folder,
                    title = "Изображения в папку",
                    subtitle = "Сохранить PNG в выбранную папку",
                    enabled = !busy,
                    onClick = { folderLauncher.launch(null) },
                )
                ExportRow(
                    icon = Icons.Filled.Link,
                    title = "Ссылка CardLoyal",
                    subtitle = "JSON прямо в ссылке — откроется в приложении",
                    enabled = !busy,
                    onClick = {
                        CardShare.shareLink(context, cards)
                        onDismiss()
                    },
                )
                ExportRow(
                    icon = Icons.Filled.ContentCopy,
                    title = "Ссылку в буфер",
                    subtitle = "Отправить позже любым способом",
                    enabled = !busy,
                    onClick = {
                        CardShare.copyLink(context, cards)
                        onDismiss()
                    },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, enabled = !busy) {
                Text("Закрыть")
            }
        },
    )
}

@Composable
private fun ExportRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            },
            modifier = Modifier.size(24.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                },
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                    alpha = if (enabled) 1f else 0.5f,
                ),
            )
        }
    }
}