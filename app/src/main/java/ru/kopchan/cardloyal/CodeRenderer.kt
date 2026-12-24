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
        format == "QR_CODE" || format == "AZTEC" || format == "DATA_MATRIX" ||
            format == "PDF417" || format == "PDF_417"

    fun render(code: String, format: String, qr: QrInfo? = null): Bitmap? =
        renderMatrix(code, format, qr)?.let(::toBitmap)

    internal fun renderMatrix(code: String, format: String, qr: QrInfo? = null): BitMatrix? {
        val type = zxingFormat(format) ?: BarcodeFormat.CODE_128
        val options = hints + charsetHints(code)
        if (type == BarcodeFormat.QR_CODE && qr != null) {
            renderQr(code, qr, options)?.let { return it }
        }
        val square = type == BarcodeFormat.AZTEC || type == BarcodeFormat.DATA_MATRIX ||
            type == BarcodeFormat.QR_CODE
        val writerHints = if (type == BarcodeFormat.DATA_MATRIX && EncodeHintType.CHARACTER_SET in options) {
            options + (EncodeHintType.DATA_MATRIX_COMPACT to true)
        } else options
        return try {
            MultiFormatWriter().encode(
                code, type, if (square) QR_SIZE else BARCODE_WIDTH,
                if (square) QR_SIZE else BARCODE_HEIGHT, writerHints,
            )
        } catch (e: Exception) {
            // Сохраняем прежний запасной вариант для неподдерживаемых штрих-кодов.
            if (isQr(format)) return null
            try {
                QRCodeWriter().encode(code, BarcodeFormat.QR_CODE, QR_SIZE, QR_SIZE, options)
            } catch (e: Exception) {
                null
            }
        }
    }

    /**
     * В сохранённой матрице меняем только три поисковых маркера при показе.
     * Если матрицы нет, пересоздаём QR с той же версией, ECC и маской.
     */
    private fun renderQr(code: String, qr: QrInfo, options: Map<EncodeHintType, Any>): BitMatrix? {
        QrAnalyzer.verifiedMatrix(qr, code)?.let { return withQuietZone(withSquareFinders(it)) }
        val ecLevel = runCatching { ErrorCorrectionLevel.valueOf(qr.ecLevel) }.getOrNull()
            ?: return null
        return try {
            val extra = mapOf<EncodeHintType, Any>(
                EncodeHintType.ERROR_CORRECTION to ecLevel,
                EncodeHintType.QR_VERSION to qr.version,
                EncodeHintType.QR_MASK_PATTERN to qr.mask,
            )
            QRCodeWriter().encode(code, BarcodeFormat.QR_CODE, QR_SIZE, QR_SIZE, options + extra)
        } catch (e: Exception) {
            null
        }
    }

    // Стилизованные круги после дискретизации могут не распознаваться.
    // Границы 7×7 не включают разделители, формат и данные. Нижний правый
    // угол не трогаем: там может быть выравнивающий узор.
    private fun withSquareFinders(source: BitMatrix): BitMatrix {
        val result = source.clone()
        fun draw(left: Int, top: Int) {
            for (y in 0..6) for (x in 0..6) {
                val border = x == 0 || x == 6 || y == 0 || y == 6
                val center = x in 2..4 && y in 2..4
                if (border || center) result.set(left + x, top + y)
                else result.unset(left + x, top + y)
            }
        }
        draw(0, 0)
        draw(source.width - 7, 0)
        draw(0, source.height - 7)
        return result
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
