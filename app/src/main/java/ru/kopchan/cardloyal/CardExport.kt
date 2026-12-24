package ru.kopchan.cardloyal

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * Обмен картами: читаемый JSON, ссылка-приглашение и разбор импорта.
 *
 * Формат JSON — конверт с версией схемы и массивом карт:
 * ```
 * {
 *   "app": "CardLoyal",
 *   "schema": 1,
 *   "exportedAt": 1765800000000,
 *   "cards": [ { "name": "...", "code": "...", ... } ]
 * }
 * ```
 * Для импорта принимается и просто массив карт (так удобно готовить файлы
 * вручную). Неизвестные поля игнорируются, отсутствующие — заполняются
 * значениями по умолчанию, чтобы файл из будущей версии не ломал импорт.
 *
 * Ссылка-приглашение — `https://cardloyal.github.io/import?d=<base64url>`:
 * JSON сжимается deflate и кодируется base64url, поэтому в URL нет `%`-кодировок
 * и ссылка заметно короче. Кастомная схема `cardloyal://import?d=…` работает
 * так же; старые ссылки `...?json=<percent-encoded>` по-прежнему принимаются.
 * Если приложение не установлено, https-ссылка откроет страницу на GitHub Pages
 * с кнопкой установки.
 */
object CardExport {

    const val SCHEMA = 1

    private const val APP_NAME = "CardLoyal"
    private const val LINK_BASE = "https://cardloyal.github.io/import"
    private const val DATA_PARAM = "d"
    private const val LEGACY_DATA_PARAM = "data"
    private const val LEGACY_JSON_PARAM = "json"
    internal const val MAX_IMPORT_BYTES = 8 * 1024 * 1024

    fun fromStream(input: InputStream): List<LoyaltyCard> {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(out.size() + count <= MAX_IMPORT_BYTES) { "Файл больше 8 МБ" }
            out.write(buffer, 0, count)
        }
        return fromJson(out.toString(Charsets.UTF_8.name()))
    }

    /** JSON всех карт: [pretty] — с отступами для файла, иначе компактно. */
    fun toJson(cards: List<LoyaltyCard>, pretty: Boolean = true): String {
        val root = JSONObject()
        root.put("app", APP_NAME)
        root.put("schema", SCHEMA)
        root.put("exportedAt", System.currentTimeMillis())
        val array = JSONArray()
        cards.forEach { array.put(it.toJson()) }
        root.put("cards", array)
        return if (pretty) root.toString(2) else root.toString()
    }

    /**
     * Разбор JSON-файла или текста: конверт с `cards` либо голый массив.
     * Бросает [IllegalArgumentException], если это не JSON карт.
     */
    fun fromJson(text: String): List<LoyaltyCard> {
        val trimmed = text.trim().trimStart('\uFEFF')
        if (trimmed.isEmpty()) throw IllegalArgumentException("Пустой файл")
        val array = when {
            trimmed.startsWith("[") -> JSONArray(trimmed)
            trimmed.startsWith("{") -> JSONObject(trimmed).optJSONArray("cards")
                ?: throw IllegalArgumentException("В файле нет поля «cards»")
            else -> throw IllegalArgumentException("Это не JSON")
        }
        val cards = mutableListOf<LoyaltyCard>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            obj.toCard()?.let { cards += it }
        }
        if (cards.isEmpty()) throw IllegalArgumentException("В файле нет карт")
        // Как и при повторном сканировании, идентификатор карты — точное значение кода.
        return cards.distinctBy { it.code }
    }

    /** Ссылка-приглашение со всеми картами (сжатый JSON в base64url). */
    fun deeplink(cards: List<LoyaltyCard>): String =
        "$LINK_BASE?$DATA_PARAM=" + encodePayload(toJson(cards, pretty = false))

    /** Ссылка-приглашение для одной карты. */
    fun deeplink(card: LoyaltyCard): String = deeplink(listOf(card))

    /**
     * Карты из ссылки-приглашения; null — если ссылка не наша или данные битые.
     * Понимает и новый `?d=<base64url>`, и старый `?json=<percent-encoded>`,
     * и на https-домене, и на схеме `cardloyal:`.
     */
    fun fromLink(url: String): List<LoyaltyCard>? {
        if (!isOurLink(url)) return null
        val json = extractJson(url) ?: return null
        return runCatching { fromJson(json) }.getOrNull()
    }

    /** Ссылка ведёт в CardLoyal (схема cardloyal: или домен приложения). */
    fun isOurLink(url: String): Boolean {
        val target = url.substringBefore('?').trim().trimEnd('/').lowercase(Locale.ROOT)
        return target == LINK_BASE || target == "http://cardloyal.github.io/import" ||
            target == "cardloyal://import" || target == "cardloyal:import"
    }

    /**
     * JSON из ссылки: сначала новый `?d=` (deflate + base64url), затем
     * `?data=`, в конце — старый `?json=` с percent-кодированием.
     */
    internal fun extractJson(url: String): String? {
        queryParam(url, DATA_PARAM)?.let { payload ->
            decodePayload(payload)?.let { return it }
        }
        queryParam(url, LEGACY_DATA_PARAM)?.let { payload ->
            decodePayload(payload)?.let { return it }
        }
        val legacy = queryParam(url, LEGACY_JSON_PARAM) ?: return null
        if (legacy.isEmpty()) return null
        return percentDecode(legacy)
    }

    /** JSON → deflate (raw) → base64url без `=`, `+`, `/` и `%`. */
    internal fun encodePayload(json: String): String {
        val deflater = Deflater(Deflater.BEST_COMPRESSION, true)
        try {
            deflater.setInput(json.toByteArray(Charsets.UTF_8))
            deflater.finish()
            val out = ByteArrayOutputStream(json.length / 2 + 64)
            val buffer = ByteArray(1024)
            while (!deflater.finished()) {
                val count = deflater.deflate(buffer)
                if (count <= 0) break
                out.write(buffer, 0, count)
            }
            return base64UrlEncode(out.toByteArray())
        } finally {
            deflater.end()
        }
    }

    /** base64url → inflate (raw) → JSON; null для битых данных. */
    internal fun decodePayload(payload: String): String? {
        val bytes = base64UrlDecode(payload) ?: return null
        val inflater = Inflater(true)
        try {
            inflater.setInput(bytes)
            val out = ByteArrayOutputStream(bytes.size * 2 + 64)
            val buffer = ByteArray(1024)
            while (!inflater.finished()) {
                val count = inflater.inflate(buffer)
                if (count == 0 && !inflater.finished()) return null
                if (out.size() + count > MAX_IMPORT_BYTES) return null
                out.write(buffer, 0, count)
            }
            return out.toString(Charsets.UTF_8.name())
        } catch (e: Exception) {
            return null
        } finally {
            inflater.end()
        }
    }

    /** Значение query-параметра без зависимости от android.net.Uri. */
    private fun queryParam(url: String, name: String): String? {
        val query = url.substringAfter('?', missingDelimiterValue = "")
        if (query.isEmpty()) return null
        return query.split('&').firstNotNullOfOrNull { pair ->
            if (pair.substringBefore('=') == name) pair.substringAfter('=', "") else null
        }?.substringBefore('#')
    }

    private const val BASE64URL =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    /** base64url без padding (RFC 4648 §5). */
    internal fun base64UrlEncode(bytes: ByteArray): String {
        val out = StringBuilder((bytes.size * 4 + 2) / 3)
        var index = 0
        while (index + 2 < bytes.size) {
            val value = ((bytes[index].toInt() and 0xFF) shl 16) or
                    ((bytes[index + 1].toInt() and 0xFF) shl 8) or
                    (bytes[index + 2].toInt() and 0xFF)
            out.append(BASE64URL[(value ushr 18) and 63])
            out.append(BASE64URL[(value ushr 12) and 63])
            out.append(BASE64URL[(value ushr 6) and 63])
            out.append(BASE64URL[value and 63])
            index += 3
        }
        when (bytes.size - index) {
            1 -> {
                val value = (bytes[index].toInt() and 0xFF) shl 16
                out.append(BASE64URL[(value ushr 18) and 63])
                out.append(BASE64URL[(value ushr 12) and 63])
            }
            2 -> {
                val value = ((bytes[index].toInt() and 0xFF) shl 16) or
                        ((bytes[index + 1].toInt() and 0xFF) shl 8)
                out.append(BASE64URL[(value ushr 18) and 63])
                out.append(BASE64URL[(value ushr 12) and 63])
                out.append(BASE64URL[(value ushr 6) and 63])
            }
        }
        return out.toString()
    }

    /** base64url → байты; null при недопустимых символах. */
    internal fun base64UrlDecode(value: String): ByteArray? {
        val clean = value.trim().substringBefore('#')
        if (clean.isEmpty()) return null
        val out = ByteArrayOutputStream(clean.length * 3 / 4 + 8)
        var buffer = 0
        var bits = 0
        for (char in clean) {
            if (char == '=') break
            val digit = when {
                char in 'A'..'Z' -> char - 'A'
                char in 'a'..'z' -> char - 'a' + 26
                char in '0'..'9' -> char - '0' + 52
                char == '-' || char == '+' -> 62
                char == '_' || char == '/' -> 63
                else -> return null
            }
            buffer = (buffer shl 6) or digit
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out.write((buffer ushr bits) and 0xFF)
            }
        }
        return out.toByteArray()
    }

    /** ARGB → "#RRGGBB" (альфа не выгружается: карточка всегда непрозрачная). */
    fun colorHex(colorArgb: Long): String =
        String.format(Locale.ROOT, "#%06X", colorArgb and 0xFFFFFF)

    /** "#RRGGBB", "RRGGBB" или число → ARGB. */
    internal fun parseColor(value: String?): Long? {
        val text = value?.trim().orEmpty()
        if (text.isEmpty()) return null
        if (text.startsWith("#")) {
            val hex = text.removePrefix("#")
            val parsed = hex.toLongOrNull(16) ?: return null
            return when (hex.length) {
                6 -> 0xFF000000L or parsed
                8 -> parsed
                else -> null
            }
        }
        return text.toLongOrNull()
    }

    private fun LoyaltyCard.toJson(): JSONObject = JSONObject().apply {
        put("name", name)
        put("code", code)
        if (cardNumber.isNotBlank()) put("cardNumber", cardNumber)
        put("format", format)
        put("color", colorHex(colorArgb))
        put("groups", JSONArray(groups))
        put("belonging", belonging)
        put("usageCount", usageCount)
        put("createdAt", createdAt)
        qr?.let { put("qr", it.toJson()) }
    }

    private fun QrInfo.toJson(): JSONObject = JSONObject().apply {
        put("version", version)
        put("ecLevel", ecLevel)
        put("mask", mask)
        put("mode", mode)
        anomalies?.let { put("anomalies", it) }
        matrix?.let { put("matrix", it) }
    }

    private fun JSONObject.toCard(): LoyaltyCard? {
        if (isNull("code")) return null
        val code = optString("code")
        if (code.isBlank()) return null
        val name = optString("name").trim().ifEmpty { "Карта" }
        val format = optString("format").trim().ifEmpty { "QR_CODE" }
        val color = parseColor(opt("color")?.toString())
            ?: parseColor(optString("colorArgb").takeIf { it.isNotEmpty() })
            ?: (CardPalette.first().toLong() and 0xFFFFFFFFL)
        val groupsArray = optJSONArray("groups")
        val groups = if (groupsArray == null) {
            emptyList()
        } else {
            (0 until groupsArray.length())
                .mapNotNull { groupsArray.optString(it).trim().takeIf(String::isNotEmpty) }
                .distinct()
        }
        return LoyaltyCard(
            name = name,
            code = code,
            cardNumber = if (isNull("cardNumber")) "" else optString("cardNumber").trim(),
            format = format,
            colorArgb = color,
            usageCount = optInt("usageCount", 0).coerceAtLeast(0),
            groups = groups,
            belonging = optString("belonging").trim(),
            createdAt = optLong("createdAt", System.currentTimeMillis()),
            qr = optJSONObject("qr")?.toQrInfoOrNull(),
        )
    }

    private fun JSONObject.toQrInfoOrNull(): QrInfo? {
        val version = optInt("version", optInt("v", 0))
        val ecLevel = optString("ecLevel", optString("ecc", ""))
        if (version !in 1..40 || ecLevel.isEmpty()) return null
        return QrInfo(
            version = version,
            ecLevel = ecLevel,
            mask = optInt("mask", 0),
            mode = optString("mode", "BYTE"),
            anomalies = if (has("anomalies")) optInt("anomalies") else null,
            matrix = optString("matrix").takeIf { it.isNotEmpty() },
        )
    }

    private const val HEX = "0123456789ABCDEF"

    /** Percent-encoding без зависимости от android.net.Uri (тестируется на JVM). */
    internal fun percentEncode(value: String): String {
        val bytes = value.toByteArray(Charsets.UTF_8)
        val out = StringBuilder(bytes.size * 3)
        for (byte in bytes) {
            val code = byte.toInt() and 0xFF
            val char = code.toChar()
            val unreserved = code < 0x80 && (char.isLetterOrDigit() || char in "-_.~")
            if (unreserved) {
                out.append(char)
            } else {
                out.append('%')
                out.append(HEX[code shr 4])
                out.append(HEX[code and 0x0F])
            }
        }
        return out.toString()
    }

    /** Декодирование %XX (включая кириллицу в UTF-8); «+» остаётся плюсом. */
    internal fun percentDecode(value: String): String {
        val bytes = ArrayList<Byte>(value.length)
        var i = 0
        while (i < value.length) {
            val char = value[i]
            if (char == '%' && i + 2 < value.length) {
                val high = HEX.indexOf(value[i + 1].uppercaseChar())
                val low = HEX.indexOf(value[i + 2].uppercaseChar())
                if (high >= 0 && low >= 0) {
                    bytes += ((high shl 4) or low).toByte()
                    i += 3
                    continue
                }
            }
            bytes += char.toString().toByteArray(Charsets.UTF_8).toList()
            i++
        }
        return String(bytes.toByteArray(), Charsets.UTF_8)
    }
}
