package ru.kopchan.cardloyal

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * Генерация изображения кода (штрих-код или QR) по сохранённому значению,
 * чтобы карту можно было показать на кассе.
 */
object CodeRenderer {

    private const val BARCODE_WIDTH = 1000
    private const val BARCODE_HEIGHT = 360
    private const val QR_SIZE = 700

    private val hints = mapOf(EncodeHintType.MARGIN to 1)

    /**
     * Запасной вариант для не-латиницы: без явной кодировки ZXing берёт
     * ISO-8859-1 и падает на кириллице. Для ASCII кодировку не задаём — иначе
     * ZXing добавляет ECI-сегмент, и код перестаёт совпадать с оригиналом.
     */
    private val utf8Hints = hints + (EncodeHintType.CHARACTER_SET to "UTF-8")

    /** ML Kit может называть формат чуть иначе, чем ZXing. */
    private val formatAliases = mapOf(
        "PDF417" to BarcodeFormat.PDF_417,
    )

    fun zxingFormat(mlKitFormat: String): BarcodeFormat? {
        formatAliases[mlKitFormat]?.let { return it }
        return try {
            BarcodeFormat.valueOf(mlKitFormat)
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    fun isQr(format: String): Boolean =
        format == "QR_CODE" || format == "AZTEC" || format == "DATA_MATRIX" || format == "PDF417"

    fun render(code: String, format: String, qr: QrInfo? = null): Bitmap? {
        if (format == "QR_CODE" && qr != null) {
            renderQr(code, qr)?.let { return it }
        }
        val matrix = try {
            encode(code, format, hints)
        } catch (e: Exception) {
            // Не удалось закодировать (например, кириллица без UTF-8) —
            // пробуем UTF-8, затем QR как запасной вариант.
            try {
                encode(code, format, utf8Hints)
            } catch (e2: Exception) {
                try {
                    encodeQr(code, utf8Hints)
                } catch (e3: Exception) {
                    return null
                }
            }
        }
        return toBitmap(matrix)
    }

    private fun encode(
        code: String,
        format: String,
        hints: Map<EncodeHintType, Any>,
    ): com.google.zxing.common.BitMatrix =
        if (isQr(format)) {
            encodeQr(code, hints)
        } else {
            val zxingFormat = zxingFormat(format) ?: BarcodeFormat.CODE_128
            MultiFormatWriter().encode(code, zxingFormat, BARCODE_WIDTH, BARCODE_HEIGHT, hints)
        }

    private fun encodeQr(code: String, hints: Map<EncodeHintType, Any>): com.google.zxing.common.BitMatrix =
        QRCodeWriter().encode(code, BarcodeFormat.QR_CODE, QR_SIZE, QR_SIZE, hints)

    /**
     * QR ровно таким, каким он был в оригинале. Если при сканировании
     * сохранилась матрица (правки, проприетарный код) — рисуем прямо из неё,
     * иначе пересоздаём штатным энкодером с той же версией, ECC и маской.
     */
    private fun renderQr(code: String, qr: QrInfo): Bitmap? {
        val packed = qr.matrix
        // Матрица из старых сканов могла быть снята с шумом: такой код
        // не считался бы на кассе, поэтому её не показываем.
        if (packed != null &&
            !QrAnalyzer.hasOnlySamplingNoise(qr) &&
            QrAnalyzer.isUsableMatrix(qr, code)
        ) {
            QrAnalyzer.unpackMatrix(packed)?.let { return toBitmap(withQuietZone(it)) }
        }
        val ecLevel = runCatching { ErrorCorrectionLevel.valueOf(qr.ecLevel) }.getOrNull()
            ?: return null
        return try {
            val extra = mapOf<EncodeHintType, Any>(
                EncodeHintType.ERROR_CORRECTION to ecLevel,
                EncodeHintType.QR_VERSION to qr.version,
                EncodeHintType.QR_MASK_PATTERN to qr.mask,
            )
            toBitmap(encodeQr(code, hints + extra))
        } catch (e: Exception) {
            // Кириллица и прочая не-латиница: без UTF-8 ZXing не закодирует.
            try {
                val extra = mapOf<EncodeHintType, Any>(
                    EncodeHintType.ERROR_CORRECTION to ecLevel,
                    EncodeHintType.QR_VERSION to qr.version,
                    EncodeHintType.QR_MASK_PATTERN to qr.mask,
                )
                toBitmap(encodeQr(code, utf8Hints + extra))
            } catch (e2: Exception) {
                null
            }
        }
    }

    /** Матрица модулей → картинка [QR_SIZE] px с тихой зоной в 1 модуль. */
    private fun withQuietZone(bits: BitMatrix): BitMatrix {
        val dimension = bits.width
        val margin = 1
        val scale = QR_SIZE / (dimension + 2 * margin)
        val side = (dimension + 2 * margin) * scale
        val out = BitMatrix(side)
        for (y in 0 until dimension) {
            for (x in 0 until dimension) {
                if (!bits.get(x, y)) continue
                val left = (x + margin) * scale
                val top = (y + margin) * scale
                for (dy in 0 until scale) {
                    for (dx in 0 until scale) out.set(left + dx, top + dy)
                }
            }
        }
        return out
    }

    private fun toBitmap(matrix: com.google.zxing.common.BitMatrix): Bitmap {
        val width = matrix.width
        val height = matrix.height
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            val offset = y * width
            for (x in 0 until width) {
                pixels[offset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
            }
        }
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
        return bitmap
    }
}