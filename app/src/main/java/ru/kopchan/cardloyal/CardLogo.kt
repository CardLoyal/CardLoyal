package ru.kopchan.cardloyal

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

private const val LOGO_SIZE = 192
private fun directory(context: Context) = File(context.noBackupFilesDir, "logos")

// Не удаляем свежие миниатюры, пока они могут использоваться в черновике.
internal fun cleanOldLogos(context: Context, used: Set<String>) {
    val cutoff = System.currentTimeMillis() - 86_400_000L
    directory(context).listFiles()?.forEach {
        if (it.name !in used && it.lastModified() < cutoff) it.delete()
    }
}

private fun storeLogo(context: Context, image: Bitmap): String {
    val id = UUID.randomUUID().toString().replace("-", "")
    val dir = directory(context)
    dir.mkdirs()
    File(dir, id).outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    return id
}

@Composable
internal fun CardLogo(id: String?, size: Dp, fallback: @Composable () -> Unit) {
    if (id == null) return fallback()
    val context = LocalContext.current
    key(id) {
        val image by produceState<Bitmap?>(null) {
            value = withContext(Dispatchers.IO) {
                BitmapFactory.decodeFile(File(directory(context), id).path)
            }
        }
        val logo = image
        if (logo == null) fallback()
        else Image(logo.asImageBitmap(), null, Modifier.size(size).clip(RoundedCornerShape(20)))
    }
}

private fun launcherIcons(context: Context): Map<String, () -> Bitmap> {
    val pm = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(intent, 0)
        .filter { it.activityInfo.packageName != context.packageName }
        .groupBy { it.loadLabel(pm).toString().trim().lowercase() }
        .filterValues { it.size == 1 }
        .mapValues { (_, apps) ->
            { apps.single().loadIcon(pm).toBitmap(LOGO_SIZE, LOGO_SIZE) }
        }
}

@Composable
internal fun LogoPicker(
    name: String,
    logoId: String?,
    busy: Boolean,
    onBusy: (Boolean) -> Unit,
    onChange: (String?) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun save(load: () -> Bitmap?) {
        onBusy(true)
        scope.launch {
            val id = withContext(Dispatchers.IO) {
                runCatching { load()?.let { storeLogo(context, it) } }.getOrNull()
            }
            onBusy(false)
            if (id != null) onChange(id)
            else Toast.makeText(context, "Не удалось загрузить логотип", Toast.LENGTH_SHORT).show()
        }
    }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) save { decodeGalleryBitmap(context, uri, LOGO_SIZE) }
    }
    val apps by produceState<Map<String, () -> Bitmap>>(emptyMap()) {
        value = withContext(Dispatchers.IO) { runCatching { launcherIcons(context) }.getOrDefault(emptyMap()) }
    }
    val match = apps[name.trim().lowercase()]
    Column {
        Text("Логотип", style = MaterialTheme.typography.labelLarge)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            CardLogo(logoId, 36.dp) {}
            TextButton(enabled = !busy, onClick = {
                picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
            }) { Text(if (busy) "Загрузка…" else "Из галереи") }
            if (logoId != null) {
                TextButton(enabled = !busy, onClick = { onChange(null) }) { Text("Убрать") }
            }
        }
        if (match != null && logoId == null) {
            key(match) {
                val icon by produceState<Bitmap?>(null) {
                    delay(250)
                    value = withContext(Dispatchers.IO) { runCatching(match).getOrNull() }
                }
                icon?.let { bitmap ->
                    TextButton(enabled = !busy, onClick = { save { bitmap } }) {
                        Image(bitmap.asImageBitmap(), null, Modifier.size(32.dp))
                        Text(" Взять иконку приложения")
                    }
                }
            }
        }
    }
}
