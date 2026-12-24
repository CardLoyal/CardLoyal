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
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Меню «Поделиться» с вложенным выбором: сначала группа — JSON, изображения
 * или ссылка, — потом способ (сохранить, отправить, скопировать).
 *
 * Дорогие операции (отрисовка картинок, запись файлов) выполняются в фоне,
 * поэтому диалог показывает индикатор и закрывается только после результата.
 */
@Composable
fun CardExportDialog(
    cards: List<LoyaltyCard>,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    // Какая группа раскрыта; одновременно — только одна.
    var expanded by remember { mutableStateOf<String?>(null) }

    fun toast(text: String) {
        android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()
    }

    fun finishWith(message: String) {
        busy = false
        toast(message)
        onDismiss()
    }

    // JSON → «Сохранить файлом».
    val jsonSaveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                CardShare.saveJsonToUri(context, cards, uri)
            }
            finishWith(if (ok) "JSON сохранён" else "Не удалось сохранить JSON")
        }
    }

    // Изображения → «Сохранить в папку».
    val folderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                CardShare.saveImagesToFolder(context, cards, treeUri)
            }
            finishWith(
                if (saved > 0) "Сохранено изображений: $saved" else "Не удалось сохранить"
            )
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
                    .heightIn(max = 460.dp)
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
                Spacer(Modifier.height(4.dp))

                ExportGroup(
                    icon = Icons.AutoMirrored.Filled.InsertDriveFile,
                    title = "Файл-бэкап",
                    subtitle = "JSON со всеми данными карт: имя, номер, код, цвет, группы, QR",
                    expanded = expanded == GROUP_JSON,
                    enabled = !busy,
                    onToggle = { expanded = toggle(expanded, GROUP_JSON) },
                ) {
                    ExportRow(
                        icon = Icons.Filled.Save,
                        title = "Сохранить файлом",
                        enabled = !busy,
                        onClick = { jsonSaveLauncher.launch(CardShare.jsonFileName(cards)) },
                    )
                    ExportRow(
                        icon = Icons.Filled.Share,
                        title = "Поделиться файлом",
                        enabled = !busy,
                        onClick = {
                            CardShare.shareJson(context, cards)
                            onDismiss()
                        },
                    )
                    ExportRow(
                        icon = Icons.Filled.ContentCopy,
                        title = "Скопировать в буфер",
                        enabled = !busy,
                        onClick = {
                            CardShare.copyJson(context, cards)
                            onDismiss()
                        },
                    )
                }
                HorizontalDivider()
                ExportGroup(
                    icon = Icons.Filled.Image,
                    title = if (cards.size == 1) "Изображение" else "Изображения",
                    subtitle = "PNG на прозрачном фоне, по одной карте",
                    expanded = expanded == GROUP_IMAGES,
                    enabled = !busy,
                    onToggle = { expanded = toggle(expanded, GROUP_IMAGES) },
                ) {
                    ExportRow(
                        icon = Icons.Filled.Folder,
                        title = "Сохранить в папку",
                        enabled = !busy,
                        onClick = { folderLauncher.launch(null) },
                    )
                    ExportRow(
                        icon = Icons.Filled.Share,
                        title = if (cards.size == 1) {
                            "Поделиться изображением"
                        } else {
                            "Поделиться изображениями"
                        },
                        enabled = !busy,
                        onClick = { shareImages() },
                    )
                }
                HorizontalDivider()
                ExportGroup(
                    icon = Icons.Filled.Link,
                    title = "Ссылка",
                    subtitle = "https://cardloyal.github.io/import?d=…",
                    subtitleMonospace = true,
                    expanded = expanded == GROUP_LINK,
                    enabled = !busy,
                    onToggle = { expanded = toggle(expanded, GROUP_LINK) },
                ) {
                    ExportRow(
                        icon = Icons.Filled.Share,
                        title = "Поделиться",
                        enabled = !busy,
                        onClick = {
                            CardShare.shareLink(context, cards)
                            onDismiss()
                        },
                    )
                    ExportRow(
                        icon = Icons.Filled.ContentCopy,
                        title = "Скопировать в буфер",
                        enabled = !busy,
                        onClick = {
                            CardShare.copyLink(context, cards)
                            onDismiss()
                        },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, enabled = !busy) {
                Text("Закрыть")
            }
        },
    )
}

private const val GROUP_JSON = "json"
private const val GROUP_IMAGES = "images"
private const val GROUP_LINK = "link"

private fun toggle(current: String?, group: String): String? =
    if (current == group) null else group

/**
 * Группа меню: заголовок с иконкой и стрелкой, под ним — вложенные способы.
 * Раскрыта максимум одна группа, чтобы список не разрастался.
 */
@Composable
private fun ExportGroup(
    icon: ImageVector,
    title: String,
    subtitle: String,
    expanded: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    subtitleMonospace: Boolean = false,
    content: @Composable () -> Unit,
) {
    val contentColor = if (enabled) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    }
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = enabled, onClick = onToggle)
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(24.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = contentColor,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = if (subtitleMonospace) FontFamily.Monospace else null,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                        alpha = if (enabled) 1f else 0.5f,
                    ),
                )
            }
            Icon(
                imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = if (expanded) "Свернуть" else "Развернуть",
                tint = contentColor,
                modifier = Modifier.size(22.dp),
            )
        }
        if (expanded) {
            Column(modifier = Modifier.padding(start = 38.dp, bottom = 4.dp)) {
                content()
            }
        }
    }
}

/** Вложенный способ действия: иконка + название, без описания. */
@Composable
private fun ExportRow(
    icon: ImageVector,
    title: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            },
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            },
        )
    }
}
