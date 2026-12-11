package ru.kopchan.cardloyal

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Rect
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.math.max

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
) {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission = granted }

    if (!hasPermission) {
        PermissionRequest(onRequest = { permissionLauncher.launch(Manifest.permission.CAMERA) })
        return
    }

    val cameraProviderFuture = remember { ProcessCameraProvider.getInstance(context) }
    var previewView by remember { mutableStateOf<PreviewView?>(null) }
    val handled = remember { AtomicBoolean(false) }
    // Сколько кадров уже пробовали разобрать как QR (для повторных попыток,
    // если кадр сэмплировался с шумом и матрица не читается).
    val qrAttempts = remember { AtomicInteger(0) }
    // Матрицы QR, снятые с нескольких кадров: сливаем их по большинству,
    // чтобы погасить шум сэмплирования.
    val qrFrames = remember { mutableListOf<QrInfo>() }
    // Геометрия прицельной рамки и окна — для отсева кодов вне рамки
    val framePxRef = remember { AtomicReference(IntSize.Zero) }
    val windowPxRef = remember { AtomicReference(IntSize.Zero) }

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

        val scanner = BarcodeScanning.getClient()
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { windowPxRef.set(it.size) },
    ) {
        // Кнопка «назад» — ниже статус-бара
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
        // Подсказка — ниже статус-бара
        Text(
            text = "Наведите камеру на штрих-код\nили QR-код карты",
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
        }
    }
}