package ru.kopchan.cardloyal

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Rect
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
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
    onDetected: (code: String, format: String) -> Unit,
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
        val analysisUseCase = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()

        analysisUseCase.setAnalyzer(ContextCompat.getMainExecutor(context)) { proxy ->
            handleFrame(proxy, scanner, handled, framePxRef, windowPxRef) { code, format ->
                onDetected(code, format)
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

private fun handleFrame(
    proxy: ImageProxy,
    scanner: com.google.mlkit.vision.barcode.BarcodeScanner,
    handled: AtomicBoolean,
    framePxRef: AtomicReference<IntSize>,
    windowPxRef: AtomicReference<IntSize>,
    onDetected: (String, String) -> Unit,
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
                onDetected(found.rawValue!!, formatName(found.format))
            }
            proxy.close()
        }
        .addOnFailureListener { proxy.close() }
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