package ru.kopchan.cardloyal

import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.decoder.Decoder
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Проверки анализатора QR: штатный код воспроизводится без правок, лого
 * в центре даёт «правки», сильно изменённый код — проприетарный.
 */
class QrAnalyzerTest {

    @Test
    fun cameraDoesNotCombineDifferentCodesOrMasks() {
        val frames = QrFrames()
        val info = QrInfo(2, "M", 1, "BYTE", anomalies = 5)
        repeat(4) { assertNull(frames.accept("A", info)) }
        repeat(4) { assertNull(frames.accept("B", info)) }
        repeat(4) { assertNull(frames.accept("B", info.copy(mask = 2))) }
        assertEquals(2, frames.accept("B", info.copy(mask = 2))!!.qr!!.mask)
        repeat(5) { assertNull(frames.accept("C", null)) }
        assertEquals(ScannedCode("C", "QR_CODE"), frames.accept("C", null))
    }

    @Test
    fun compactVersionOneSurvivesScanAndSharingModuleForModule() {
        // Многосегментный поток помещается в v1-M, один BYTE-сегмент — нет.
        val code = "1234567890123456a"
        val original = Encoder.encode(
            code, ErrorCorrectionLevel.M, mapOf(EncodeHintType.QR_COMPACT to true),
        ).matrix
        assertEquals(21, original.width)
        val bits = BitMatrix(original.width)
        for (y in 0 until bits.height) for (x in 0 until bits.width) {
            if (original.get(x, y).toInt() == 1) bits.set(x, y)
        }
        val info = requireNotNull(QrAnalyzer.analyzeMatrix(bits, code))
        assertTrue(info.isProprietary)
        assertTrue(QrAnalyzer.isUsableMatrix(info, code))
        val card = LoyaltyCard(name = "Тест", code = code, format = "QR_CODE", colorArgb = 0xff000000, qr = info)
        val restored = CardExport.fromLink(CardExport.deeplink(card))!!.single()
        assertEquals(bits, QrAnalyzer.unpackMatrix(restored.qr!!.matrix!!))
        assertEquals(bits, renderedModules(restored.code, restored.qr))
    }

    private fun renderedModules(code: String, info: QrInfo): BitMatrix {
        val image = requireNotNull(CodeRenderer.renderMatrix(code, "QR_CODE", info))
        val modules = BitMatrix(info.dimension)
        val scale = image.width / (info.dimension + 2)
        val start = (image.width - info.dimension * scale) / 2 + scale / 2
        for (y in 0 until modules.height) for (x in 0 until modules.width) {
            if (image[start + x * scale, start + y * scale]) modules.set(x, y)
        }
        return modules
    }

    @Test
    fun onlyThreeFindersChangeWhenRenderingStoredQr() {
        val text = "sample.example"
        val info = QrInfo(2, "M", 0, "BYTE")
        val expected = renderedModules(text, info)
        // Отличие от штатного энкодера за пределами маркеров должно сохраниться.
        expected.flip(12, 12)
        val styled = expected.clone()
        val circle = listOf("0011100", "0100010", "1011101", "1011101", "1011101", "0100010", "0011100")
        val far = styled.width - 7
        for ((left, top) in listOf(0 to 0, far to 0, 0 to far)) {
            for (y in 0..6) for (x in 0..6) {
                if (circle[y][x] == '1') styled.set(left + x, top + y)
                else styled.unset(left + x, top + y)
            }
        }
        styled.set(far + 1, 3)
        val stored = info.copy(matrix = QrAnalyzer.packMatrix(styled))
        val actual = renderedModules(text, stored)
        assertEquals(expected, actual)
        assertEquals(text, Decoder().decode(actual).text)
        assertEquals(styled, QrAnalyzer.unpackMatrix(stored.matrix!!))
    }

    @Test
    fun cyrillicSurvivesRenderingAndAnalysis() {
        val text = "Карта 123"
        val info = QrInfo(3, "M", 4, "BYTE")
        val bits = renderedModules(text, info)
        assertEquals(text, Decoder().decode(bits.clone()).text)
        assertEquals(info.copy(anomalies = 0), QrAnalyzer.analyzeMatrix(bits, text))
    }

    @Test
    fun matrixFromAnotherCardIsNeverDisplayed() {
        val info = QrInfo(3, "M", 4, "BYTE")
        val other = QrAnalyzer.packMatrix(renderedModules("OTHER", info))
        assertEquals("TEST", Decoder().decode(renderedModules("TEST", info.copy(matrix = other))).text)
    }

    /** Рисует матрицу QR на белом фоне (масштаб + тихая зона). */
    private fun render(
        matrix: com.google.zxing.qrcode.encoder.ByteMatrix,
        scale: Int = 6,
        quiet: Int = 4,
    ): IntArray {
        val dimension = matrix.width
        val side = (dimension + 2 * quiet) * scale
        val pixels = IntArray(side * side) { 0xFFFFFFFF.toInt() }
        for (y in 0 until dimension) {
            for (x in 0 until dimension) {
                if (matrix.get(x, y).toInt() == 1) {
                    for (dy in 0 until scale) {
                        for (dx in 0 until scale) {
                            val px = (x + quiet) * scale + dx
                            val py = (y + quiet) * scale + dy
                            pixels[py * side + px] = 0xFF000000.toInt()
                        }
                    }
                }
            }
        }
        return pixels
    }

    private fun encode(content: String, version: Int, mask: Int): com.google.zxing.qrcode.encoder.QRCode =
        Encoder.encode(
            content,
            ErrorCorrectionLevel.Q,
            mapOf(
                EncodeHintType.QR_VERSION to version,
                EncodeHintType.QR_MASK_PATTERN to mask,
            ),
        )

    @Test
    fun cleanQrIsReproducedExactly() {
        val qr = encode("TEST-12345", version = 1, mask = 2)
        val pixels = render(qr.matrix)
        val side = (qr.matrix.width + 8) * 6

        val info = QrAnalyzer.analyze(pixels, side, side, "TEST-12345")
        assertNotNull(info)
        info!!
        assertEquals(1, info.version)
        assertEquals("Q", info.ecLevel)
        assertEquals(2, info.mask)
        assertEquals("ALPHANUMERIC", info.mode)
        assertEquals(0, info.anomalies)
        assertNull(info.matrix)
        assertFalse(info.isProprietary)
        assertEquals("QR буквенный v1-ecQ-m2", QrAnalyzer.summaryRu(info))
    }

    @Test
    fun numericQrModeIsDetected() {
        val qr = encode("1234567890", version = 1, mask = 0)
        val pixels = render(qr.matrix)
        val side = (qr.matrix.width + 8) * 6

        val info = QrAnalyzer.analyze(pixels, side, side, "1234567890")
        assertNotNull("QR не распознан", info)
        assertEquals("режим", "NUMERIC", info!!.mode)
        assertEquals("QR числовой v1-ecQ-m0", QrAnalyzer.summaryRu(info))
    }

    @Test
    fun logoCountsAsEdits() {
        // v6: у неё много кодовых слов коррекции, поэтому код с логотипом
        // в центре всё ещё читается — как настоящий QR с логотипом.
        val content = "TEST-12345-ABCDEFGH"
        val qr = encode(content, version = 6, mask = 2)
        // «Логотип» 9×9 модулей в центре — 81 перевёрнутый модуль.
        val flipped = flipBlock(qr.matrix, 16, 16, 24, 24)
        assertEquals(81, flipped)
        val pixels = render(qr.matrix)
        val side = (qr.matrix.width + 8) * 6

        val info = QrAnalyzer.analyze(pixels, side, side, content)
        assertNotNull("QR не распознан", info)
        info!!
        assertEquals(81, info.anomalies)
        assertNotNull(info.matrix)
        assertFalse(info.isProprietary)
        val resolved = requireNotNull(QrAnalyzer.resolveFrames(List(5) { info }, content))
        assertEquals(QrAnalyzer.unpackMatrix(info.matrix!!), renderedModules(content, resolved))
        assertEquals(
            "QR буквенный v6-ecQ-m2, с правками: 81",
            QrAnalyzer.summaryRu(info),
        )
    }

    private fun flipBlock(
        matrix: com.google.zxing.qrcode.encoder.ByteMatrix,
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
    ): Int {
        var flipped = 0
        for (y in y0..y1) for (x in x0..x1) {
            matrix.set(x, y, if (matrix.get(x, y).toInt() == 1) 0 else 1)
            flipped++
        }
        return flipped
    }

    @Test
    fun heavilyEditedQrIsRejected() {
        val qr = encode("TEST-12345", version = 1, mask = 2)
        // Переворачиваем больше четверти модулей: такой код уже не читается
        // штатным декодером, значит это шум или чужая генерация — сохранять
        // и показывать его нельзя.
        flipBlock(qr.matrix, 9, 9, 20, 20)
        val pixels = render(qr.matrix)
        val side = (qr.matrix.width + 8) * 6

        assertNull(QrAnalyzer.analyze(pixels, side, side, "TEST-12345"))
    }

    @Test
    fun smallEditsAreTreatedAsSamplingNoise() {
        val content = "TEST-12345-ABCDEFGH"
        val qr = encode(content, version = 6, mask = 2)
        // 3×3 модуля (~0.5%) — это шум сэмплирования, а не правка: код
        // показываем штатный, без сохранения матрицы кадра.
        flipBlock(qr.matrix, 19, 19, 21, 21)
        val pixels = render(qr.matrix)
        val side = (qr.matrix.width + 8) * 6

        val info = QrAnalyzer.analyze(pixels, side, side, content)
        assertNotNull(info)
        info!!
        assertEquals(9, info.anomalies)
        assertNotNull(info.matrix)
        assertFalse(info.isProprietary)
        assertTrue(QrAnalyzer.hasOnlySamplingNoise(info))
        val clean = QrAnalyzer.cleaned(info)
        assertEquals(0, clean.anomalies)
        assertNull(clean.matrix)
    }

    @Test
    fun mergedFramesRemoveSamplingNoise() {
        val content = "TEST-12345-ABCDEFGH"
        val qr = encode(content, version = 6, mask = 2)
        val side = (qr.matrix.width + 8) * 6
        // Три кадра, в каждом «сбой сэмплирования» в своём месте: слияние
        // по большинству должно вернуть исходный код без этих расхождений.
        fun frame(block: Int): QrInfo? {
            val x0 = 10 + block * 4
            flipBlock(qr.matrix, x0, 12, x0 + 2, 14)
            val pixels = render(qr.matrix)
            flipBlock(qr.matrix, x0, 12, x0 + 2, 14)
            return QrAnalyzer.analyze(pixels, side, side, content)
        }
        val frames = (0..2).mapNotNull { frame(it) }
        assertEquals(3, frames.size)
        assertTrue(frames.all { it.anomalies == 9 && it.matrix != null })

        val merged = QrAnalyzer.mergeMatrices(frames.map { it.matrix!! })
        assertNotNull(merged)
        val info = QrAnalyzer.analyzeMatrix(merged!!, content)
        assertNotNull(info)
        assertEquals(0, info!!.anomalies)
        assertNull(info.matrix)

        // Шум в разных модулях каждого кадра — это не правки.
        val resolved = QrAnalyzer.resolveFrames(frames, content)
        assertNotNull(resolved)
        assertEquals(0, resolved!!.anomalies)
        assertNull(resolved.matrix)
    }

    @Test
    fun storedMatrixUnpacksBackToOriginal() {
        val content = "TEST-12345-ABCDEFGH"
        val qr = encode(content, version = 6, mask = 2)
        flipBlock(qr.matrix, 16, 16, 24, 24)
        val pixels = render(qr.matrix)
        val side = (qr.matrix.width + 8) * 6
        val info = QrAnalyzer.analyze(pixels, side, side, content)
        assertNotNull(info)
        val unpacked = QrAnalyzer.unpackMatrix(info!!.matrix!!)
        assertNotNull(unpacked)
        assertEquals(41, unpacked!!.width)
        for (y in 0 until 41) {
            for (x in 0 until 41) {
                assertEquals(
                    "модуль ($x,$y)",
                    qr.matrix.get(x, y).toInt() == 1,
                    unpacked.get(x, y),
                )
            }
        }
    }

    @Test
    fun brokenStoredMatrixIsRejected() {
        assertNull(QrAnalyzer.unpackMatrix(""))
        assertNull(QrAnalyzer.unpackMatrix("21"))
        assertNull(QrAnalyzer.unpackMatrix("21:zzzz"))
        assertNull(QrAnalyzer.unpackMatrix("100:00ff"))
    }

    @Test
    fun notAQuarReturnsNull() {
        val pixels = IntArray(200 * 200) { 0xFFFFFFFF.toInt() }
        assertNull(QrAnalyzer.analyze(pixels, 200, 200, "TEST-12345"))
    }
}
