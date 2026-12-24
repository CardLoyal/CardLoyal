package ru.kopchan.cardloyal

import com.google.zxing.BinaryBitmap
import com.google.zxing.EncodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.BitMatrix
import com.google.zxing.common.DecoderResult
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.decoder.Decoder
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.detector.Detector
import com.google.zxing.qrcode.encoder.ByteMatrix
import com.google.zxing.qrcode.encoder.Encoder
import com.google.zxing.qrcode.encoder.QRCode

/**
 * Пиксельно точная структура отсканированного QR-кода.
 *
 * При сканировании QR мы не просто берём строку от ML Kit, а вытаскиваем из
 * бит-матрицы кадра версию, уровень коррекции, маску и режим кодирования,
 * затем пересоздаём QR теми же штатными алгоритмами ZXing (та же версия, ECC
 * и маска) и сравниваем модуль за модулем. Расхождения — «правки»: логотип,
 * нестандартные узоры, иной кодер. Их число и исходная матрица сохраняются,
 * чтобы карту можно было показать ровно такой, какой она была в оригинале.
 *
 * Версия и ECC восстанавливаются из служебных полей формата, поэтому даже
 * кастомный QR (если его ещё можно распознать) получает корректную подпись
 * вида «QR числовой v2-ecQ-m3».
 */
data class QrInfo(
    /** Версия QR (1..40); сторона матрицы = 17 + 4·version модулей. */
    val version: Int,
    /** Уровень коррекции: "L", "M", "Q" или "H". */
    val ecLevel: String,
    /** Маска данных (0..7). */
    val mask: Int,
    /** Режим основного сегмента: NUMERIC, ALPHANUMERIC, BYTE, KANJI и т. п. */
    val mode: String,
    /**
     * Расхождения с пересозданным QR — число отличающихся модулей.
     * null — код не воспроизводится штатными алгоритмами (проприетарный).
     */
    val anomalies: Int? = null,
    /** Оригинальная матрица модулей «сторона:hex» (при правках и у проприетарных). */
    val matrix: String? = null,
) {
    /** Сторона матрицы в модулях (без тихой зоны). */
    val dimension: Int get() = 17 + 4 * version

    /**
     * Проприетарный QR: либо не воспроизводится штатным энкодером, либо
     * расходится с пересозданным больше чем на четверть модулей.
     */
    val isProprietary: Boolean
        get() = anomalies == null || anomalies * 4 > dimension * dimension
}

/** Результат одного сканирования: значение, формат и (для QR) его структура. */
data class ScannedCode(
    val code: String,
    val format: String,
    val qr: QrInfo? = null,
)

// ZXing молча заменяет символы вне Latin-1 на '?'. Для остальных сохраняем
// штатное кодирование без дополнительного ECI-сегмента.
internal fun charsetHints(content: String): Map<EncodeHintType, Any> =
    if (content.any { it.code > 255 }) mapOf(EncodeHintType.CHARACTER_SET to "UTF-8") else emptyMap()

object QrAnalyzer {

    /** Человекочитаемый режим кодирования. */
    fun modeRu(mode: String): String = when (mode) {
        "NUMERIC" -> "числовой"
        "ALPHANUMERIC" -> "буквенный"
        "BYTE" -> "байтовый"
        "KANJI" -> "кандзи"
        "ECI" -> "с ECI"
        "FNC1_FIRST_POSITION" -> "GS1"
        "FNC1_SECOND_POSITION" -> "GS1 (второй)"
        "STRUCTURED_APPEND" -> "составной"
        else -> mode.lowercase()
    }

    /** Подпись QR для диалога карты: «QR числовой v2-ecQ-m3». */
    fun summaryRu(qr: QrInfo): String {
        val base = "v${qr.version}-ec${qr.ecLevel}-m${qr.mask}"
        val anomalies = qr.anomalies
        return when {
            anomalies == null -> "QR проприетарный $base"
            anomalies * 4 > qr.dimension * qr.dimension ->
                "QR проприетарный $base, правок: $anomalies"
            anomalies > 0 -> "QR ${modeRu(qr.mode)} $base, с правками: $anomalies"
            else -> "QR ${modeRu(qr.mode)} $base"
        }
    }

    /**
     * Разбирает кадр и собирает структуру QR. [content] — уже распознанное
     * значение (нужно, чтобы пересоздать код теми же алгоритмами).
     * Возвращает null, если кадр не похож на QR или восстановить маску/версию
     * не удалось.
     */
    fun analyze(pixels: IntArray, width: Int, height: Int, content: String): QrInfo? =
        analyzeSource(RGBLuminanceSource(width, height, pixels), content)

    /**
     * Разбор QR по кадру камеры: [luma] — Y-плоскость кадра YUV_420_888,
     * свёрнутая в плотный массив (width×height, по байту на пиксель).
     */
    fun analyzeLuma(luma: ByteArray, width: Int, height: Int, content: String): QrInfo? =
        analyzeSource(
            PlanarYUVLuminanceSource(luma, width, height, 0, 0, width, height, false),
            content,
        )

    private fun analyzeSource(source: LuminanceSource, content: String): QrInfo? {
        detectMatrix(source)?.let { bits ->
            analyzeMatrix(bits, content)?.let { return it }
        }
        // Сцену/камеру иногда показывает код зеркально: искатели стоят
        // не на своих местах, и ZXing такой кадр не находит. Пробуем зеркало.
        val mirrored = mirrorSource(source) ?: return null
        val bits = detectMatrix(mirrored) ?: return null
        return analyzeMatrix(bits, content)
    }

    private fun detectMatrix(source: LuminanceSource): BitMatrix? = try {
        Detector(BinaryBitmap(HybridBinarizer(source)).blackMatrix)
            .detect(null)
            .bits
    } catch (e: Exception) {
        null
    }

    /** Та же яркость, отражённая слева направо. */
    private fun mirrorSource(source: LuminanceSource): LuminanceSource? {
        val width = source.width
        val height = source.height
        if (width <= 0 || height <= 0) return null
        val luma = source.matrix ?: return null
        val out = ByteArray(width * height)
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                out[row + x] = luma[row + (width - 1 - x)]
            }
        }
        return PlanarYUVLuminanceSource(out, width, height, 0, 0, width, height, false)
    }

    /**
     * Разбор уже снятой матрицы модулей (после детектора). Возвращает null,
     * если по кадру не удалось понять даже версию/ECC/маску.
     */
    fun analyzeMatrix(bits: BitMatrix, content: String): QrInfo? {
        val dimension = bits.width
        if (bits.height != dimension || dimension < 21) return null
        val version = (dimension - 17) / 4
        if (version !in 1..40 || 17 + 4 * version != dimension) return null

        // Кадр камеры сэмплируется с шумом: служебные биты в углу (в версии 1
        // там нет выравнивающего узора) читаются нестабильно. Поэтому структуру
        // берём только у матрицы, которая действительно читается как [content],
        // а ECC — из результата штатного декодера, а не из шумных бит формата.
        val decoded = decodeResult(bits)
        if (decoded == null || decoded.text != content) {
            // Данные кадра не декодируются (сильный наклон/размытие), но размер
            // сетки известен: подбираем ECC и маску по совпадению с кадром —
            // подпись и картинка будут верными, код пересоздадим штатно.
            val match = bestMatch(content, version, bits) ?: return null
            // Больше 12.5% расхождений — это уже не шум наклона, а чужой код.
            if (match.anomalies * 8 > dimension * dimension) return null
            return QrInfo(
                version = version,
                ecLevel = match.ecLevel.name,
                mask = match.mask,
                mode = Encoder.chooseMode(content).name,
                anomalies = 0,
                matrix = null,
            )
        }
        val format = readFormatInformation(bits)
        val ecLevel = decoded.ecLevel
            ?.let { runCatching { ErrorCorrectionLevel.valueOf(it) }.getOrNull() }
            ?: format?.let { ecLevelOf(it.ecLevelBits) }
            ?: return null
        val formatMask = format?.mask

        // У нестандартного потока похожая матрица может иметь чужую маску.
        // Если служебное поле прочитано, доверяем ему.
        var mask = formatMask ?: 0
        var expected = encode(content, ecLevel, version, mask)
        var anomalies = expected?.let { countAnomalies(it.matrix, bits) } ?: Int.MAX_VALUE
        if (formatMask == null) for (candidate in 0..7) {
            if (candidate == mask) continue
            val encoded = encode(content, ecLevel, version, candidate) ?: continue
            val diff = countAnomalies(encoded.matrix, bits)
            if (diff < anomalies) {
                anomalies = diff
                expected = encoded
                mask = candidate
            }
            if (diff == 0) break
        }

        val mode = (expected ?: encode(content, ecLevel, version, mask))
            ?.mode?.name
            ?: Encoder.chooseMode(content).name

        if (expected == null) {
            // Штатный энкодер не воспроизводит код ни одной маской — он собран
            // не по стандарту (например, данные не влезли в версию). Собираем
            // его заново из декодированных кодовых слов: матрица получается
            // ровно такой, какой была напечатана (v1).
            return QrInfo(
                version = version,
                ecLevel = ecLevel.name,
                mask = mask,
                mode = mode,
                anomalies = null,
                matrix = rebuildMatrix(bits, version, ecLevel, mask, content)
                    ?: trustedMatrix(bits, content),
            )
        }

        return QrInfo(
            version = version,
            ecLevel = ecLevel.name,
            mask = mask,
            mode = mode,
            anomalies = anomalies,
            matrix = if (anomalies > 0) trustedMatrix(bits, content) else null,
        )
    }

    /**
     * Мелкие расхождения (до 6% модулей) — это шум сэмплирования кадра,
     * а не правки: штатный код рисуется точно по версии/ECC/маске.
     */
    fun hasOnlySamplingNoise(qr: QrInfo): Boolean {
        val anomalies = qr.anomalies ?: return false
        return anomalies * 16 <= qr.dimension * qr.dimension
    }

    /** Копия без шумовых расхождений: показываем штатный код. */
    fun cleaned(qr: QrInfo): QrInfo =
        if (hasOnlySamplingNoise(qr)) qr.copy(anomalies = 0, matrix = null) else qr

    /**
     * Слияние матриц нескольких кадров: по каждому модулю берём большинство.
     * Случайный шум кадров так гасится, а настоящие правки (логотип) остаются.
     */
    fun mergeMatrices(packed: List<String>): BitMatrix? {
        val matrices = packed.mapNotNull { unpackMatrix(it) }
            .groupBy { it.width }
            .maxByOrNull { it.value.size }
            ?.value
            ?: return null
        val side = matrices.first().width
        val merged = BitMatrix(side)
        for (y in 0 until side) {
            for (x in 0 until side) {
                val dark = matrices.count { it.get(x, y) }
                if (dark * 2 > matrices.size) merged.set(x, y)
            }
        }
        return merged
    }

    /**
     * Итог по нескольким кадрам. Правки — только те модули, что расходятся с
     * пересозданным кодом во ВСЕХ кадрах: случайный шум сэмплирования в разных
     * кадрах попадает в разные модули и отсеивается. Даже небольшие устойчивые
     * отличия сохраняем: это может быть часть оригинального рисунка.
     */
    fun resolveFrames(frames: List<QrInfo>, content: String): QrInfo? {
        if (frames.isEmpty()) return null
        val base = frames.minByOrNull { it.anomalies ?: Int.MAX_VALUE } ?: return null
        val ecLevel = runCatching { ErrorCorrectionLevel.valueOf(base.ecLevel) }.getOrNull()
            ?: return cleaned(base)
        val ideal = encode(content, ecLevel, base.version, base.mask)?.matrix
            ?: return cleaned(base)
        val matrices = frames.mapNotNull { it.matrix?.let(::unpackMatrix) }
            .filter { it.width == ideal.width }
        if (matrices.size < 2) return cleaned(base)

        var consistent = 0
        for (y in 0 until ideal.height) {
            for (x in 0 until ideal.width) {
                val dark = ideal.get(x, y).toInt() == 1
                if (matrices.all { it.get(x, y) != dark }) consistent++
            }
        }
        if (consistent == 0) return cleaned(base)

        // Правки устойчивы — показываем слитую матрицу кадров (без случайного шума).
        val packed = mergeMatrices(frames.mapNotNull { it.matrix })
            ?.takeIf { decodesTo(it, content) }
            ?.let { packMatrix(it) }
        return base.copy(anomalies = consistent, matrix = packed ?: base.matrix)
    }

    /** Пересоздание QR штатным энкодером с заданными версией, ECC и маской. */
    private fun encode(
        content: String,
        ecLevel: ErrorCorrectionLevel,
        version: Int,
        mask: Int,
    ): QRCode? = try {
        Encoder.encode(
            content,
            ecLevel,
            charsetHints(content) + mapOf(
                EncodeHintType.QR_VERSION to version,
                EncodeHintType.QR_MASK_PATTERN to mask,
            ),
        )
    } catch (e: Exception) {
        null
    }

    /** Лучшее совпадение снятой матрицы с пересозданным кодом по ECC и маске. */
    private class Match(val ecLevel: ErrorCorrectionLevel, val mask: Int, val anomalies: Int)

    private fun bestMatch(content: String, version: Int, bits: BitMatrix): Match? {
        var best: Match? = null
        for (ec in ErrorCorrectionLevel.values()) {
            for (mask in 0..7) {
                val encoded = encode(content, ec, version, mask) ?: continue
                val diff = countAnomalies(encoded.matrix, bits)
                val current = best
                if (current == null || diff < current.anomalies) {
                    best = Match(ec, mask, diff)
                }
            }
        }
        return best
    }

    /** Сколько модулей пересозданного кода не совпадает со снятой матрицей. */
    private fun countAnomalies(expected: ByteMatrix, bits: BitMatrix): Int {
        var diff = 0
        for (y in 0 until expected.height) {
            for (x in 0 until expected.width) {
                val dark = expected.get(x, y).toInt() == 1
                if (dark != bits.get(x, y)) diff++
            }
        }
        return diff
    }

    /** Уровень коррекции по служебным битам формата (запасной путь). */
    private fun ecLevelOf(bits: Int): ErrorCorrectionLevel? = when (bits) {
        0 -> ErrorCorrectionLevel.M
        1 -> ErrorCorrectionLevel.L
        2 -> ErrorCorrectionLevel.H
        3 -> ErrorCorrectionLevel.Q
        else -> null
    }

    /**
     * Упаковывает матрицу и проверяет, что она читается декодером ровно как
     * [content]. Декодер ZXing снимает маску прямо в переданной матрице,
     * поэтому проверяем отдельную копию, а не исходные биты кадра.
     */
    private fun trustedMatrix(bits: BitMatrix, content: String): String? {
        val packed = packMatrix(bits)
        val copy = unpackMatrix(packed) ?: return null
        return if (decodesTo(copy, content)) packed else null
    }

    /** Сохранённая матрица QR читается как код [content] — её можно показывать. */
    fun isUsableMatrix(qr: QrInfo?, content: String): Boolean = verifiedMatrix(qr, content) != null

    internal fun verifiedMatrix(qr: QrInfo?, content: String): BitMatrix? {
        val bits = unpackMatrix(qr?.matrix ?: return null) ?: return null
        return bits.takeIf { decodesTo(it, content) }
    }

    /** Результат декодирования модулей (матрица при этом не портится). */
    private fun decodeResult(bits: BitMatrix): DecoderResult? = try {
        Decoder().decode(bits.clone(), emptyMap<com.google.zxing.DecodeHintType, Any>())
    } catch (e: Exception) {
        null
    }

    /**
     * Пересборка QR версии 1 из декодированных кодовых слов: данные берём у
     * декодера (он уже поправил ошибки сэмплирования), ECC досчитываем
     * стандартным Рида-Соломоном, модули расставляем стандартной змейкой с той
     * же маской. Так код с нестандартным бит-потоком (данные не влезли в
     * версию, как у «Магнита») воспроизводится ровно напечатанным.
     *
     * Для версий 2+ нужны таблицы блоков (интерливинг) — пока возвращаем null
     * и сохраняем снятую с кадра матрицу.
     */
    private fun rebuildMatrix(
        source: BitMatrix,
        version: Int,
        ecLevel: ErrorCorrectionLevel,
        mask: Int,
        content: String,
    ): String? {
        if (version != 1) return null
        val decoded = decodeResult(source) ?: return null
        if (decoded.text != content) return null
        val data = decoded.rawBytes ?: return null
        val ecCount = when (ecLevel) {
            ErrorCorrectionLevel.L -> 7
            ErrorCorrectionLevel.M -> 10
            ErrorCorrectionLevel.Q -> 13
            ErrorCorrectionLevel.H -> 17
        }
        val total = 26
        if (data.size != total - ecCount) return null
        val codewords = data + reedSolomon(data, ecCount)

        val dim = 21
        val cells = IntArray(dim * dim) { -1 }

        fun set(x: Int, y: Int, value: Int) {
            if (x in 0 until dim && y in 0 until dim) cells[y * dim + x] = value
        }

        fun finder(x0: Int, y0: Int) {
            for (dy in -1..7) {
                for (dx in -1..7) {
                    val x = x0 + dx
                    val y = y0 + dy
                    if (x !in 0 until dim || y !in 0 until dim) continue
                    val inside = dx in 0..6 && dy in 0..6
                    val dark = inside && (
                        dx == 0 || dx == 6 || dy == 0 || dy == 6 ||
                            (dx in 2..4 && dy in 2..4)
                        )
                    set(x, y, if (dark) 1 else 0)
                }
            }
        }
        finder(0, 0)
        finder(dim - 7, 0)
        finder(0, dim - 7)

        // Синхронизирующие дорожки между искателями.
        for (i in 8 until dim - 8) {
            val bit = if (i % 2 == 0) 1 else 0
            set(i, 6, bit)
            set(6, i, bit)
        }

        // Поля формата (обе копии) и тёмный модуль.
        val typeInfo = formatBits((ecBits(ecLevel) shl 3) or mask)
        for (i in 0..14) {
            val bit = (typeInfo shr i) and 1
            set(FORMAT_X[i], FORMAT_Y[i], bit)
            if (i < 8) set(dim - 1 - i, 8, bit) else set(8, dim - 7 + (i - 8), bit)
        }
        set(8, dim - 8, 1)

        // Кодовые слова стандартной змейкой, с маской.
        var bitIndex = 0
        var upward = true
        var column = dim - 1
        while (column > 0) {
            if (column == 6) column--
            var row = if (upward) dim - 1 else 0
            while (row in 0 until dim) {
                for (i in 0..1) {
                    val x = column - i
                    if (cells[row * dim + x] != -1) continue
                    var bit = if (bitIndex < codewords.size * 8) {
                        (codewords[bitIndex / 8].toInt() shr (7 - bitIndex % 8)) and 1
                    } else {
                        0
                    }
                    bitIndex++
                    if (masked(mask, row, x)) bit = bit xor 1
                    set(x, row, bit)
                }
                row += if (upward) -1 else 1
            }
            upward = !upward
            column -= 2
        }
        if (cells.any { it < 0 }) return null

        val bits = BitMatrix(dim)
        for (y in 0 until dim) {
            for (x in 0 until dim) {
                if (cells[y * dim + x] == 1) bits.set(x, y)
            }
        }
        return if (decodesTo(bits, content)) packMatrix(bits) else null
    }

    /** Служебные биты уровня коррекции в поле формата: M=0, L=1, H=2, Q=3. */
    private fun ecBits(level: ErrorCorrectionLevel): Int = when (level) {
        ErrorCorrectionLevel.M -> 0
        ErrorCorrectionLevel.L -> 1
        ErrorCorrectionLevel.H -> 2
        ErrorCorrectionLevel.Q -> 3
    }

    /** Кодовые слова коррекции Рида-Соломона для одного блока (GF(256)). */
    private fun reedSolomon(data: ByteArray, ecCount: Int): ByteArray {
        var gen = intArrayOf(1)
        var root = 1
        repeat(ecCount) {
            val next = IntArray(gen.size + 1)
            for (j in gen.indices) {
                next[j] = next[j] xor gfMul(gen[j], root)
                next[j + 1] = next[j + 1] xor gen[j]
            }
            gen = next
            root = gfMul(root, 2)
        }

        val work = IntArray(data.size + ecCount)
        for (i in data.indices) work[i] = data[i].toInt() and 0xFF
        for (i in data.indices) {
            val factor = work[i]
            if (factor == 0) continue
            for (k in 0..ecCount) {
                work[i + ecCount - k] = work[i + ecCount - k] xor gfMul(gen[k], factor)
            }
        }
        return ByteArray(ecCount) { work[data.size + it].toByte() }
    }

    /** Умножение в GF(256) по модулю 0x11D (как в Риде-Соломоне QR). */
    private fun gfMul(a: Int, b: Int): Int {
        var x = a
        var y = b
        var z = 0
        while (y != 0) {
            if (y and 1 != 0) z = z xor x
            x = x shl 1
            if (x and 0x100 != 0) x = x xor 0x11D
            y = y shr 1
        }
        return z
    }

    /**
     * Матрица модулей действительно кодирует [content] — проверяем штатным
     * декодером. Кадр камеры может сэмплироваться с шумом; такую матрицу
     * нельзя сохранять: показанная с неё карта не считалась бы на кассе.
     */
    private fun decodesTo(bits: BitMatrix, content: String): Boolean = try {
        // ZXing снимает маску прямо в переданной матрице — декодируем копию.
        Decoder().decode(bits.clone(), emptyMap<com.google.zxing.DecodeHintType, Any>()).text == content
    } catch (e: Exception) {
        false
    }

    /** Упакованная матрица модулей: «сторона:hex», по биту на модуль. */
    fun packMatrix(bits: BitMatrix): String {
        val dimension = bits.width
        val hex = StringBuilder(dimension * dimension / 4 + 4)
        hex.append(dimension).append(':')
        var acc = 0
        var count = 0
        for (y in 0 until dimension) {
            for (x in 0 until dimension) {
                acc = (acc shl 1) or (if (bits.get(x, y)) 1 else 0)
                if (++count == 4) {
                    hex.append(HEX[acc])
                    acc = 0
                    count = 0
                }
            }
        }
        if (count > 0) hex.append(HEX[acc shl (4 - count)])
        return hex.toString()
    }

    /**
     * Обратная распаковка сохранённой матрицы («сторона:hex» → модули).
     * null — если строка повреждена или сторона не похожа на QR.
     */
    fun unpackMatrix(packed: String): BitMatrix? {
        val colon = packed.indexOf(':')
        if (colon <= 0) return null
        val side = packed.substring(0, colon).toIntOrNull() ?: return null
        if (side < 21 || side > 177 || (side - 17) % 4 != 0) return null
        val hex = packed.substring(colon + 1)
        if (hex.length < (side * side + 3) / 4) return null

        val bits = BitMatrix(side)
        var index = 0
        val total = side * side
        for (ch in hex) {
            val value = Character.digit(ch, 16)
            if (value < 0) return null
            for (shift in 3 downTo 0) {
                if (index >= total) return bits
                if ((value shr shift) and 1 == 1) bits.set(index % side, index / side)
                index++
            }
        }
        return if (index >= total) bits else null
    }

    private const val HEX = "0123456789abcdef"

    /** Координаты 15 бит поля формата (первая копия), как в ZXing MatrixUtil. */
    private val FORMAT_X = intArrayOf(8, 8, 8, 8, 8, 8, 8, 8, 7, 5, 4, 3, 2, 1, 0)
    private val FORMAT_Y = intArrayOf(0, 1, 2, 3, 4, 5, 7, 8, 8, 8, 8, 8, 8, 8, 8)

    /** ECC (0..3) и маска (0..7), прочитанные из служебных полей формата. */
    private class FormatInfo(val ecLevelBits: Int, val mask: Int)

    /**
     * Читает 15 служебных бит формата (две копии) и находит ближайший по
     * Хэммингу код ECC+маски. Терпит до 3 битых модулей — как в ZXing.
     */
    private fun readFormatInformation(bits: BitMatrix): FormatInfo? {
        val dimension = bits.width
        var first = 0
        for (i in 0..5) first = (first shl 1) or bit(bits, i, 8)
        first = (first shl 1) or bit(bits, 7, 8)
        first = (first shl 1) or bit(bits, 8, 8)
        first = (first shl 1) or bit(bits, 8, 7)
        for (j in 5 downTo 0) first = (first shl 1) or bit(bits, 8, j)

        var second = 0
        for (j in dimension - 1 downTo dimension - 7) {
            second = (second shl 1) or bit(bits, 8, j)
        }
        for (i in dimension - 8 until dimension) {
            second = (second shl 1) or bit(bits, i, 8)
        }

        var best = -1
        var bestDifference = Int.MAX_VALUE
        for (combined in 0 until 32) {
            val target = formatBits(combined)
            val d1 = Integer.bitCount(first xor target)
            if (d1 < bestDifference) {
                bestDifference = d1
                best = combined
            }
            val d2 = Integer.bitCount(second xor target)
            if (d2 < bestDifference) {
                bestDifference = d2
                best = combined
            }
        }
        if (best < 0 || bestDifference > 3) return null
        return FormatInfo(ecLevelBits = best shr 3, mask = best and 0x7)
    }

    private fun bit(bits: BitMatrix, x: Int, y: Int): Int = if (bits.get(x, y)) 1 else 0

    /** Формула маски QR (ISO 18004, 6.8.1): row = i, col = j. */
    private fun masked(mask: Int, row: Int, col: Int): Boolean = when (mask) {
        0 -> (row + col) % 2 == 0
        1 -> row % 2 == 0
        2 -> col % 3 == 0
        3 -> (row + col) % 3 == 0
        4 -> (row / 2 + col / 3) % 2 == 0
        5 -> (row * col) % 6 == 0
        6 -> (row * col) % 6 < 3
        else -> (row + col + (row * col) % 3) % 2 == 0
    }

    /**
     * 15 бит поля формата для пары «ECC + маска»: 5 информационных бит
     * дополняются BCH(15,5) и складываются (XOR) с маской 0x5412.
     */
    private fun formatBits(combined: Int): Int {
        var remainder = combined shl 10
        for (i in 14 downTo 10) {
            if ((remainder shr i) and 1 == 1) remainder = remainder xor (0x537 shl (i - 10))
        }
        return ((combined shl 10) or (remainder and 0x3FF)) xor 0x5412
    }
}
