package ru.kopchan.cardloyal

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.qrcode.QRCodeWriter

/**
 * Генерация изображения кода (штрих-код или QR) по сохранённому значению,
 * чтобы карту можно было показать на кассе.
 */
object CodeRenderer {

    private const val BARCODE_WIDTH = 1000
    private const val BARCODE_HEIGHT = 360
    private const val QR_SIZE = 700

    private val hints = mapOf(
        EncodeHintType.CHARACTER_SET to "UTF-8",
        EncodeHintType.MARGIN to 1,
    )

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

    fun render(code: String, format: String): Bitmap? {
        val matrix = try {
            if (isQr(format)) {
                QRCodeWriter().encode(code, BarcodeFormat.QR_CODE, QR_SIZE, QR_SIZE, hints)
            } else {
                val zxingFormat = zxingFormat(format) ?: BarcodeFormat.CODE_128
                MultiFormatWriter().encode(code, zxingFormat, BARCODE_WIDTH, BARCODE_HEIGHT, hints)
            }
        } catch (e: Exception) {
            // Не удалось сгенерировать указанный формат — пробуем QR как запасной вариант
            try {
                QRCodeWriter().encode(code, BarcodeFormat.QR_CODE, QR_SIZE, QR_SIZE, hints)
            } catch (e2: Exception) {
                return null
            }
        }
        return toBitmap(matrix)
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