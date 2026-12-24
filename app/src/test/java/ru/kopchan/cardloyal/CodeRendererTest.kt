package ru.kopchan.cardloyal

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import org.junit.Assert.assertEquals
import org.junit.Test

class CodeRendererTest {
    @Test
    fun scannerFormatsSurviveRendering() {
        for (format in listOf("AZTEC", "DATA_MATRIX", "PDF417", "QR_CODE", "CODE_128", "EAN_13")) {
            val text = if (format == "EAN_13") "4006381333931" else "1234567890"
            val image = requireNotNull(CodeRenderer.renderMatrix(text, format))
            val width = image.width + 80
            val height = image.height + 80
            val pixels = IntArray(width * height) { -1 }
            for (y in 0 until image.height) for (x in 0 until image.width) {
                if (image[x, y]) pixels[(y + 40) * width + x + 40] = 0
            }
            val source = RGBLuminanceSource(width, height, pixels)
            val result = MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(source)))
            val expected = if (format == "PDF417") BarcodeFormat.PDF_417 else BarcodeFormat.valueOf(format)
            assertEquals(expected, result.barcodeFormat)
            assertEquals(text, result.text)
        }
    }
}
