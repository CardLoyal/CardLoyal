package ru.kopchan.cardloyal

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

internal const val LOGO_SIZE = 192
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

@Composable
internal fun LogoPicker(
    name: String,
    logoId: String?,
    busy: Boolean,
    onOpen: () -> Unit,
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
    var open by rememberSaveable { mutableStateOf(false) }
    LogoTile(logoId, busy) {
        onOpen()
        open = true
    }
    if (open) {
        LogoSheet(
            logoId = logoId,
            name = name,
            onDismiss = { open = false },
            onGallery = {
                open = false
                picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
            },
            onApp = { icon ->
                open = false
                save { icon }
            },
            onRemove = {
                open = false
                onChange(null)
            },
        )
    }
}
