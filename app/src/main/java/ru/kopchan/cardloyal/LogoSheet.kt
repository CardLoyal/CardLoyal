package ru.kopchan.cardloyal

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Collator

@Composable
internal fun LogoTile(logoId: String?, busy: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick, enabled = !busy,
        shape = RoundedCornerShape(20.dp), color = colors.surfaceContainerHigh,
    ) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                if (busy) CircularProgressIndicator(Modifier.size(24.dp))
                else CardLogo(logoId, 52.dp) {
                    Icon(
                        Icons.Default.AddPhotoAlternate, null,
                        Modifier.size(52.dp).background(colors.primaryContainer, RoundedCornerShape(14.dp))
                            .padding(12.dp),
                        colors.onPrimaryContainer,
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(if (logoId == null) "Добавить логотип" else "Изменить логотип",
                    style = MaterialTheme.typography.titleMedium)
                Text("Фото или иконка приложения", style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = colors.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LogoSheet(
    logoId: String?, name: String, onDismiss: () -> Unit, onGallery: () -> Unit,
    onApp: (Bitmap) -> Unit, onRemove: () -> Unit,
) {
    var apps by rememberSaveable { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        if (apps) {
            AppList(name, onBack = { apps = false }, onApp)
        } else {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
                .padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(bottom = 16.dp)) {
                    CardLogo(logoId, 44.dp) {}
                    Text("Логотип карты", style = MaterialTheme.typography.headlineSmall)
                }
                LogoAction("Из галереи", Icons.Default.PhotoLibrary, onGallery)
                LogoAction("Из приложения", Icons.Default.Apps, { apps = true })
                if (logoId != null) LogoAction("Убрать логотип", Icons.Default.DeleteOutline, onRemove, true)
            }
        }
    }
}

@Composable
private fun LogoAction(title: String, icon: ImageVector, onClick: () -> Unit, remove: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick = onClick, shape = RoundedCornerShape(18.dp), color = colors.surfaceContainerHigh) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(40.dp).background(if (remove) colors.errorContainer else colors.secondaryContainer,
                CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = if (remove) colors.onErrorContainer else colors.onSecondaryContainer)
            }
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                color = if (remove) colors.error else colors.onSurface)
            if (!remove) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
        }
    }
}

private data class AppIcon(val packageName: String, val label: String, val load: () -> Bitmap)

private fun installedApps(context: Context): List<AppIcon> {
    val pm = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val collator = Collator.getInstance().apply { strength = Collator.PRIMARY }
    return pm.queryIntentActivities(intent, 0)
        .distinctBy { it.activityInfo.packageName }
        .map { app ->
            val pkg = app.activityInfo.packageName
            val label = runCatching { app.loadLabel(pm).toString().trim() }.getOrDefault(pkg)
            AppIcon(pkg, label.ifBlank { pkg }) { app.loadIcon(pm).toBitmap(LOGO_SIZE, LOGO_SIZE) }
        }.sortedWith(compareBy(collator) { it.label })
}

private val separators = Regex("[^\\p{L}\\p{N}]+")
private fun words(text: String) = text.lowercase().replace('ё', 'е').split(separators).filter { it.isNotEmpty() }

internal fun logoRank(name: String, label: String): Int {
    val card = words(name)
    val app = words(label)
    val a = card.joinToString("")
    val b = app.joinToString("")
    return when {
        a.isEmpty() || b.isEmpty() -> 0
        a == b -> 3
        minOf(a.length, b.length) >= 3 && (a in b || b in a) -> 2
        card.any { it.length >= 4 && it in app } -> 1
        else -> 0
    }
}

@Composable
private fun AppList(name: String, onBack: () -> Unit, onApp: (Bitmap) -> Unit) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    val apps by produceState<List<AppIcon>?>(null) {
        value = withContext(Dispatchers.IO) { runCatching { installedApps(context) }.getOrDefault(emptyList()) }
    }
    val ranked = remember(apps, name) {
        apps.orEmpty().map { it to logoRank(name, it.label) }.sortedByDescending { it.second }
    }
    val (similar, others) = remember(query, ranked) {
        val filter = query.trim().lowercase().replace('ё', 'е')
        ranked.filter { (app, _) ->
            filter in app.label.lowercase().replace('ё', 'е') || app.packageName.contains(filter, true)
        }.partition { it.second > 0 }
    }
    Column(Modifier.fillMaxWidth().fillMaxHeight(.88f)) {
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад к выбору") }
            Text("Иконка приложения", style = MaterialTheme.typography.titleLarge)
        }
        OutlinedTextField(
            value = query, onValueChange = { query = it }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
            shape = CircleShape, placeholder = { Text("Поиск приложений") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = if (query.isEmpty()) null else {
                { IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "Очистить") } }
            },
        )
        when {
            apps == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
            similar.isEmpty() && others.isEmpty() -> Text(
                if (query.isBlank()) "Нет доступных приложений" else "Ничего не найдено",
                Modifier.padding(24.dp))
            else -> key(query) {
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 20.dp)) {
                    for ((title, group) in listOf("Похожие названия" to similar,
                        (if (similar.isEmpty()) "Все приложения" else "Остальные приложения") to others)) {
                        if (group.isEmpty()) continue
                        item {
                            Text(title, Modifier.padding(horizontal = 24.dp, vertical = 10.dp),
                                color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                        }
                        items(group, key = { it.first.packageName }) { (app, _) ->
                            AppRow(app, onApp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppRow(app: AppIcon, onApp: (Bitmap) -> Unit) {
    val bitmap by produceState<Bitmap?>(null, app) {
        value = withContext(Dispatchers.IO) { runCatching(app.load).getOrNull() }
    }
    Row(Modifier.fillMaxWidth().clickable(enabled = bitmap != null) { bitmap?.let(onApp) }
        .padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        val icon = bitmap
        if (icon == null) Icon(Icons.Default.Apps, null, Modifier.size(44.dp))
        else Image(icon.asImageBitmap(), null, Modifier.size(44.dp))
        Text(app.label, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
