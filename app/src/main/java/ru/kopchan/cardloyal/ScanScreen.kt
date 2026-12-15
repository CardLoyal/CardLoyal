package ru.kopchan.cardloyal

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Экран сканера: CameraX-превью + ML Kit. Принимаются только коды, центр
 * которых попадает в прицельную рамку (коды за рамкой отсеиваются).
 * При распознавании вызывает [onDetected] с значением и форматом
 * (например QR_CODE, CODE_128).
 */
@Composable
fun ScanScreen(
    lifecycleOwner: LifecycleOwner,
    onBack: () -> Unit,
    onDetected: (ScannedCode) -> Unit,
    onImportCards: (List<LoyaltyCard>) -> Unit,
) {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var overlayError by remember { mutableStateOf<String?>(null) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
        if (granted) overlayError = null
    }

    val handled = remember { AtomicBoolean(false) }
    val scanner = remember { BarcodeScanning.getClient() }
    var galleryBusy by remember { mutableStateOf(false) }
    var pickedUri by remember { mutableStateOf<Uri?>(null) }
    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) {
            galleryBusy = false
            handled.set(false)
        } else {
            galleryBusy = true
            pickedUri = uri
        }
    }

    // Импорт карт из JSON-файла — без камеры и без сканирования.
    var importBusy by remember { mutableStateOf(false) }
    var pickedImportUri by remember { mutableStateOf<Uri?>(null) }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) {
            importBusy = false
            // Импорт отменили — возвращаем сканирование камерой.
            handled.set(false)
        } else {
            importBusy = true
            pickedImportUri = uri
        }
    }

    LaunchedEffect(pickedImportUri) {
        val uri = pickedImportUri ?: return@LaunchedEffect
        importBusy = true
        overlayError = null
        val result = runCatching {
            withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    CardExport.fromJson(stream.readBytes().toString(Charsets.UTF_8))
                } ?: throw IllegalArgumentException("Не удалось открыть файл")
            }
        }
        pickedImportUri = null
        importBusy = false
        val imported = result.getOrNull()
        if (imported.isNullOrEmpty()) {
            overlayError = result.exceptionOrNull()?.message ?: "Не удалось прочитать файл"
            // Ошибка импорта — камера снова может сканировать.
            handled.set(false)
        } else {
            onImportCards(imported)
        }
    }

    // Сканер общий для камеры и галереи; живёт, пока открыт экран.
    DisposableEffect(scanner) {
        onDispose { scanner.close() }
    }

    // Разбор выбранного изображения — вне главного потока.
    LaunchedEffect(pickedUri) {
        val uri = pickedUri ?: return@LaunchedEffect
        galleryBusy = true
        overlayError = null
        val result = runCatching {
            withContext(Dispatchers.IO) { analyzeGalleryImage(context, uri, scanner) }
        }
        pickedUri = null
        galleryBusy = false
        val scanned = result.getOrNull()
        if (scanned == null) {
            overlayError = "Не удалось распознать код на изображении"
            handled.set(false)
        } else {
            onDetected(scanned)
        }
    }

    // Сколько кадров уже пробовали разобрать как QR (для повторных попыток,
    // если кадр сэмплировался с шумом и матрица не читается).
    val qrAttempts = remember { AtomicInteger(0) }
    // Матрицы QR, снятые с нескольких кадров: сливаем их по большинству,
    // чтобы погасить шум сэмплирования.
    val qrFrames = remember { mutableListOf<QrInfo>() }
    // Геометрия прицельной рамки и окна — для отсева кодов вне рамки
    val framePxRef = remember { AtomicReference(IntSize.Zero) }
    val windowPxRef = remember { AtomicReference(IntSize.Zero) }

    if (hasPermission) {
        val cameraProviderFuture = remember { ProcessCameraProvider.getInstance(context) }
        var previewView by remember { mutableStateOf<PreviewView?>(null) }

        AndroidView(
            factory = { ctx ->
                PreviewView(ctx).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    previewView = this
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        LaunchedEffect(Unit) {
            val provider = suspendCancellableCoroutine { cont ->
                cameraProviderFuture.addListener(
                    { cont.resume(cameraProviderFuture.get()) },
                    ContextCompat.getMainExecutor(context),
                )
            }

            val previewUseCase = Preview.Builder().build()
            // Разрешение анализа повыше: для точного сэмплирования модулей QR
            // нужно ~10+ пикселей на модуль (640×480 даёт вчетверо меньше).
            val analysisUseCase = ImageAnalysis.Builder()
                .setResolutionSelector(
                    ResolutionSelector.Builder()
                        .setResolutionStrategy(
                            ResolutionStrategy(
                                Size(1920, 1080),
                                ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                            )
                        )
                        .build()
                )
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()

            analysisUseCase.setAnalyzer(ContextCompat.getMainExecutor(context)) { proxy ->
                handleFrame(proxy, scanner, handled, qrAttempts, qrFrames, framePxRef, windowPxRef) { scanned ->
                    onDetected(scanned)
                }
            }

            provider.unbindAll()
            val view = previewView
            if (view != null) {
                provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    previewUseCase,
                    analysisUseCase,
                )
                previewUseCase.setSurfaceProvider(view.surfaceProvider)
            }
        }

        DisposableEffect(Unit) {
            onDispose {
                runCatching {
                    if (cameraProviderFuture.isDone) cameraProviderFuture.get().unbindAll()
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { windowPxRef.set(it.size) },
    ) {
        if (!hasPermission) {
            PermissionRequest(onRequest = { permissionLauncher.launch(Manifest.permission.CAMERA) })
        }
        // Кнопка «назад» — ниже статус-бара; доступна всегда, в том числе
        // без разрешения на камеру.
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(16.dp)
                .size(44.dp)
                .background(Color.Black.copy(alpha = 0.4f), CircleShape),
        ) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Назад",
                tint = Color.White,
            )
        }
        if (hasPermission) {
            // Подсказка — ниже статус-бара
            Text(
                text = "Наведите камеру на код\nили выберите фото из галереи",
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 24.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
            )
            // Рамка видоискателя
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(260.dp)
                    .onGloballyPositioned { framePxRef.set(it.size) }
                    .border(3.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(20.dp)),
            )
        }

        overlayError?.let { message ->
            Text(
                text = message,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 160.dp, start = 24.dp, end = 24.dp)
                    .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }

        // Нижние кнопки: импорт JSON-файла и выбор из системной галереи.
        // Обе работают без разрешения на камеру.
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = {
                    if (!importBusy) {
                        overlayError = null
                        handled.set(true)
                        importLauncher.launch(
                            arrayOf(
                                "application/json",
                                "text/plain",
                                "application/octet-stream",
                            )
                        )
                    }
                },
                enabled = !importBusy,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = Color.White,
                    disabledContentColor = Color.White.copy(alpha = 0.7f),
                ),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    Color.White.copy(alpha = 0.7f),
                ),
            ) {
                if (importBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = Color.White,
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        Icons.Filled.FileOpen,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Text(
                    text = if (importBusy) "Импорт…" else "Импорт из файла",
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            Button(
                onClick = {
                    if (!galleryBusy) {
                        overlayError = null
                        // Останавливаем камеру, чтобы она не отправила код раньше.
                        handled.set(true)
                        galleryLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                },
                enabled = !galleryBusy,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.Black.copy(alpha = 0.55f),
                    contentColor = Color.White,
                    disabledContainerColor = Color.Black.copy(alpha = 0.35f),
                    disabledContentColor = Color.White.copy(alpha = 0.7f),
                ),
                shape = RoundedCornerShape(50),
            ) {
                if (galleryBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = Color.White,
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        Icons.Filled.PhotoLibrary,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Text(
                    text = if (galleryBusy) "Обработка…" else "Из галереи",
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}

@androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
private fun handleFrame(
    proxy: ImageProxy,
    scanner: com.google.mlkit.vision.barcode.BarcodeScanner,
    handled: AtomicBoolean,
    qrAttempts: AtomicInteger,
    qrFrames: MutableList<QrInfo>,
    framePxRef: AtomicReference<IntSize>,
    windowPxRef: AtomicReference<IntSize>,
    onDetected: (ScannedCode) -> Unit,
) {
    if (handled.get()) {
        proxy.close()
        return
    }
    val image = proxy.image
    if (image == null) {
        proxy.close()
        return
    }
    val inputImage = InputImage.fromMediaImage(image, proxy.imageInfo.rotationDegrees)
    scanner.process(inputImage)
        .addOnSuccessListener { barcodes ->
            val rotated = proxy.imageInfo.rotationDegrees == 90 ||
                proxy.imageInfo.rotationDegrees == 270
            val imgW = if (rotated) proxy.height else proxy.width
            val imgH = if (rotated) proxy.width else proxy.height
            val found = barcodes.firstOrNull { barcode ->
                barcode.rawValue != null &&
                    isInsideFrame(
                        barcode.boundingBox,
                        imgW,
                        imgH,
                        framePxRef.get().width,
                        windowPxRef.get(),
                    )
            }
            if (found != null && handled.compareAndSet(false, true)) {
                val value = found.rawValue!!
                val format = formatName(found.format)
                var submit: ScannedCode? = null
                if (format == "QR_CODE") {
                    // Для QR вытаскиваем точную структуру: версия, ECC, маска,
                    // режим и расхождения с пересозданной матрицей (#111).
                    val qr = analyzeQr(proxy, found, value)
                    when {
                        // Кадр не разобрался — пробуем следующий.
                        qr == null -> Unit
                        // Точное совпадение или проприетарный код с готовой
                        // матрицей — ждать больше нечего.
                        qr.anomalies == null || qr.anomalies == 0 ->
                            submit = ScannedCode(value, format, qr)
                        else -> {
                            qrFrames.add(qr)
                            if (qrFrames.size >= QR_FRAMES) {
                                submit = ScannedCode(value, format, QrAnalyzer.resolveFrames(qrFrames, value))
                            }
                        }
                    }
                    if (submit == null) {
                        if (qrAttempts.incrementAndGet() < MAX_QR_ATTEMPTS) {
                            handled.set(false)
                        } else {
                            // Кадры кончились: берём лучшее, что сняли.
                            submit = ScannedCode(
                                value,
                                format,
                                QrAnalyzer.resolveFrames(qrFrames, value),
                            )
                        }
                    }
                } else {
                    submit = ScannedCode(value, format, null)
                }
                submit?.let(onDetected)
            }
            proxy.close()
        }
        .addOnFailureListener { proxy.close() }
}

/** Сколько кадров снимаем, чтобы погасить шум сэмплирования. */
private const val QR_FRAMES = 5

/** Сколько кадров всего пробуем, прежде чем принять неидеальный результат. */
private const val MAX_QR_ATTEMPTS = 6

/**
 * Точная структура QR по кадру камеры. Кадр приходит в YUV_420_888 в
 * сенсорной ориентации; берём Y-плоскость (яркость) напрямую, без
 * ImageProxy.toBitmap() — так не зависим от её поворотов и padding'а строк.
 * ZXing-детектор сам разбирается с поворотом кода. Если в полном кадре сетка
 * не нашлась — пробуем кроп по рамке от ML Kit с запасом.
 */
@androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
private fun analyzeQr(proxy: ImageProxy, barcode: Barcode, content: String): QrInfo? {
    val image = proxy.image ?: return null
    val plane = image.planes.firstOrNull() ?: return null
    val width = image.width
    val height = image.height
    if (width <= 0 || height <= 0) return null
    val pixelStride = plane.pixelStride
    if (pixelStride <= 0) return null
    val rowStride = plane.rowStride
    val buffer = plane.buffer
    buffer.rewind()
    val luma = ByteArray(width * height)
    val row = ByteArray(rowStride)
    for (y in 0 until height) {
        val len = minOf(rowStride, buffer.remaining())
        if (len <= 0) break
        buffer.get(row, 0, len)
        var src = 0
        var dst = y * width
        for (x in 0 until width) {
            if (src >= len) break
            luma[dst++] = row[src]
            src += pixelStride
        }
    }

    QrAnalyzer.analyzeLuma(luma, width, height, content)?.let { return it }
    val box = barcode.boundingBox ?: return null
    val rect = mapBoxToBuffer(box, width, height, proxy.imageInfo.rotationDegrees) ?: return null
    val crop = cropLuma(luma, width, rect)
    return QrAnalyzer.analyzeLuma(crop, rect.width(), rect.height(), content)
}

/**
 * Рамка кода в координатах повёрнутого кадра → прямоугольник исходного
 * (сенсорного) буфера с запасом 20%, чтобы попала тихая зона.
 */
private fun mapBoxToBuffer(box: Rect, width: Int, height: Int, rotation: Int): Rect? {
    val rotated = rotation % 180 != 0
    val rotatedW = if (rotated) height else width
    val rotatedH = if (rotated) width else height
    val margin = (max(box.width(), box.height()) * 0.2f).toInt()
    val left = (box.left - margin).coerceIn(0, rotatedW - 1)
    val top = (box.top - margin).coerceIn(0, rotatedH - 1)
    val right = (box.right + margin).coerceIn(left + 1, rotatedW)
    val bottom = (box.bottom + margin).coerceIn(top + 1, rotatedH)
    val rect = when (rotation) {
        90 -> Rect(top, height - right, bottom, height - left)
        180 -> Rect(width - right, height - bottom, width - left, height - top)
        270 -> Rect(width - bottom, left, width - top, right)
        else -> Rect(left, top, right, bottom)
    }
    return rect.takeIf { it.width() > 0 && it.height() > 0 }
}

/** Копия прямоугольной области Y-плоскости (для повторного разбора QR). */
private fun cropLuma(luma: ByteArray, width: Int, rect: Rect): ByteArray {
    val w = rect.width()
    val h = rect.height()
    val out = ByteArray(w * h)
    for (y in 0 until h) {
        System.arraycopy(luma, (rect.top + y) * width + rect.left, out, y * w, w)
    }
    return out
}

/**
 * Отсев кодов вне прицельной рамки: центр [box] (координаты повёрнутого кадра)
 * должен попадать в центральную область кадра, соответствующую рамке на экране.
 *
 * Превью заполняет экран (FILL_CENTER), поэтому сторона рамки в пикселях кадра
 * равна framePx / scale, где scale = max(screenW/imgW, screenH/imgH). Небольшой
 * запас 1.1x страхует от погрешностей соответствия ResolutionView и кадра анализа.
 */
private fun isInsideFrame(
    box: Rect?,
    imgW: Int,
    imgH: Int,
    framePx: Int,
    windowPx: IntSize,
): Boolean {
    if (box == null || framePx <= 0 || windowPx.width <= 0 || imgW <= 0 || imgH <= 0) {
        return true // Рамка ещё не измерена — не ограничиваем сканирование
    }
    val scale = max(windowPx.width.toFloat() / imgW, windowPx.height.toFloat() / imgH)
    val side = framePx * 1.1f / scale // сторона рамки в координатах кадра, с запасом
    val fx = (side / imgW).coerceIn(0f, 1f)
    val fy = (side / imgH).coerceIn(0f, 1f)
    val left = (1f - fx) / 2f
    val top = (1f - fy) / 2f
    val cx = box.exactCenterX() / imgW
    val cy = box.exactCenterY() / imgH
    return cx >= left && cx <= left + fx && cy >= top && cy <= top + fy
}

/** Числовой формат ML Kit → имя в терминах ZXing/ML Kit. */
private fun formatName(format: Int?): String = when (format) {
    Barcode.FORMAT_CODE_128 -> "CODE_128"
    Barcode.FORMAT_CODE_39 -> "CODE_39"
    Barcode.FORMAT_CODE_93 -> "CODE_93"
    Barcode.FORMAT_CODABAR -> "CODABAR"
    Barcode.FORMAT_DATA_MATRIX -> "DATA_MATRIX"
    Barcode.FORMAT_AZTEC -> "AZTEC"
    Barcode.FORMAT_EAN_13 -> "EAN_13"
    Barcode.FORMAT_EAN_8 -> "EAN_8"
    Barcode.FORMAT_ITF -> "ITF"
    Barcode.FORMAT_QR_CODE -> "QR_CODE"
    Barcode.FORMAT_UPC_A -> "UPC_A"
    Barcode.FORMAT_UPC_E -> "UPC_E"
    Barcode.FORMAT_PDF417 -> "PDF417"
    else -> "QR_CODE"
}

/** Максимальная сторона изображения из галереи: хватает для QR и экономит память. */
private const val MAX_GALLERY_SIDE = 2560

/**
 * Разбор выбранного из галереи изображения: ML Kit находит код, а для QR
 * дополнительно восстанавливается точная структура (версия/ECC/маска).
 */
private suspend fun analyzeGalleryImage(
    context: Context,
    uri: Uri,
    scanner: BarcodeScanner,
): ScannedCode? {
    val image = withContext(Dispatchers.IO) { InputImage.fromFilePath(context, uri) }
    val imageWidth = image.width
    val imageHeight = image.height
    val barcodes = suspendCancellableCoroutine<List<Barcode>> { cont ->
        scanner.process(image)
            .addOnSuccessListener { cont.resume(it) }
            .addOnFailureListener { cont.resumeWithException(it) }
    }
    val found = barcodes
        .asSequence()
        .filter { !it.rawValue.isNullOrBlank() }
        .maxByOrNull { barcode ->
            barcode.boundingBox?.let { box -> box.width().toLong() * box.height() } ?: 0L
        }
        ?: return null
    val value = found.rawValue ?: return null
    val format = formatName(found.format)
    val qr = if (format == "QR_CODE") {
        analyzeGalleryQr(context, uri, found, value, imageWidth, imageHeight)
    } else {
        null
    }
    return ScannedCode(value, format, qr)
}

/** Точная структура QR по изображению из галереи. */
private fun analyzeGalleryQr(
    context: Context,
    uri: Uri,
    barcode: Barcode,
    content: String,
    imageWidth: Int,
    imageHeight: Int,
): QrInfo? {
    val bitmap = decodeGalleryBitmap(context, uri) ?: return null
    try {
        val box = barcode.boundingBox
        // ImageDecoder на API 28+ уже применяет EXIF-поворот, поэтому bbox
        // совпадает по ориентации. Пересчитываем его в координаты уменьшенного
        // bitmap. На старых версиях разбираем весь кадр.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            box != null &&
            imageWidth > 0 &&
            imageHeight > 0
        ) {
            val sx = bitmap.width.toFloat() / imageWidth
            val sy = bitmap.height.toFloat() / imageHeight
            val scaledBox = Rect(
                (box.left * sx).roundToInt().coerceIn(0, bitmap.width - 1),
                (box.top * sy).roundToInt().coerceIn(0, bitmap.height - 1),
                (box.right * sx).roundToInt().coerceIn(0, bitmap.width),
                (box.bottom * sy).roundToInt().coerceIn(0, bitmap.height),
            )
            val crop = cropBitmap(bitmap, scaledBox)
            if (crop != null) {
                try {
                    analyzeBitmap(crop, content)?.let { return it }
                } finally {
                    if (crop !== bitmap) crop.recycle()
                }
            }
        }
        return analyzeBitmap(bitmap, content)
    } finally {
        bitmap.recycle()
    }
}

/** Декодирует изображение с ограничением размера, чтобы не съесть память. */
private fun decodeGalleryBitmap(context: Context, uri: Uri): Bitmap? {
    return try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val size = info.size
                val maxSide = max(size.width, size.height)
                if (maxSide > MAX_GALLERY_SIDE) {
                    val scale = MAX_GALLERY_SIDE.toFloat() / maxSide
                    decoder.setTargetSize(
                        (size.width * scale).toInt().coerceAtLeast(1),
                        (size.height * scale).toInt().coerceAtLeast(1),
                    )
                }
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            } ?: return null
            val maxSide = max(bounds.outWidth, bounds.outHeight)
            if (maxSide <= 0) return null
            var sample = 1
            while (maxSide / sample > MAX_GALLERY_SIDE) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            }
        }
    } catch (e: Exception) {
        null
    }
}

/** Прямоугольник кода с запасом, чтобы в кроп попала тихая зона QR. */
private fun cropBitmap(bitmap: Bitmap, box: Rect): Bitmap? {
    val margin = (max(box.width(), box.height()) * 0.25f).toInt()
    val left = (box.left - margin).coerceIn(0, bitmap.width - 1)
    val top = (box.top - margin).coerceIn(0, bitmap.height - 1)
    val right = (box.right + margin).coerceIn(left + 1, bitmap.width)
    val bottom = (box.bottom + margin).coerceIn(top + 1, bitmap.height)
    val width = right - left
    val height = bottom - top
    if (width <= 0 || height <= 0) return null
    return runCatching {
        Bitmap.createBitmap(bitmap, left, top, width, height)
    }.getOrNull()
}

/** ARGB-пиксели bitmap → анализатор QR. */
private fun analyzeBitmap(bitmap: Bitmap, content: String): QrInfo? {
    val width = bitmap.width
    val height = bitmap.height
    if (width <= 0 || height <= 0) return null
    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
    return QrAnalyzer.analyze(pixels, width, height, content)
}

@Composable
private fun PermissionRequest(onRequest: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(32.dp),
        ) {
            Icon(
                Icons.Filled.PhotoCamera,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(64.dp),
            )
            Text(
                text = "Для сканирования карт нужен доступ к камере",
                color = Color.White,
                textAlign = TextAlign.Center,
            )
            Button(onClick = onRequest) {
                Text("Разрешить доступ")
            }
            Text(
                text = "Камера не обязательна: можно выбрать готовый снимок из галереи",
                color = Color.White.copy(alpha = 0.8f),
                textAlign = TextAlign.Center,
            )
        }
    }
}