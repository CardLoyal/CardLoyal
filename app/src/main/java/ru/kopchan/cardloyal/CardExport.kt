package ru.kopchan.cardloyal

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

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
 * Ссылка-приглашение — `cardloyal://import?json=<percent-encoded json>`:
 * внутри обычный JSON, поэтому её можно прочитать глазами после декодирования
 * и она не требует сервера.
 */
object CardExport {

    const val SCHEMA = 1

    private const val APP_NAME = "CardLoyal"
    private const val LINK_SCHEME = "cardloyal"
    private const val LINK_HOST = "import"
    private const val JSON_PARAM = "json"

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
        return cards
    }

    /** Ссылка-приглашение со всеми картами (JSON закодирован в query). */
    fun deeplink(cards: List<LoyaltyCard>): String =
        "$LINK_SCHEME://$LINK_HOST?$JSON_PARAM=" + percentEncode(toJson(cards, pretty = false))

    /** Ссылка-приглашение для одной карты. */
    fun deeplink(card: LoyaltyCard): String = deeplink(listOf(card))

    /**
     * Карты из ссылки-приглашения; null — если ссылка не наша или JSON битый.
     * Понимает и `cardloyal://import?json=…`, и будущий
     * `https://cardloyal.github.io/…?json=…`.
     */
    fun fromLink(url: String): List<LoyaltyCard>? {
        if (!isOurLink(url)) return null
        val json = extractJson(url) ?: return null
        return runCatching { fromJson(json) }.getOrNull()
    }

    /** Ссылка ведёт в CardLoyal (схема cardloyal: или домен приложения). */
    fun isOurLink(url: String): Boolean {
        val lower = url.trim().lowercase(Locale.ROOT)
        return lower.startsWith("$LINK_SCHEME:") ||
                lower.startsWith("https://cardloyal.github.io") ||
                lower.startsWith("http://cardloyal.github.io")
    }

    /** Значение параметра `json` из URL, уже раскодированное. */
    internal fun extractJson(url: String): String? {
        val marker = "$JSON_PARAM="
        val start = url.indexOf(marker)
        if (start < 0) return null
        var raw = url.substring(start + marker.length)
        val amp = raw.indexOf('&')
        if (amp >= 0) raw = raw.substring(0, amp)
        raw = raw.substringBefore('#')
        if (raw.isEmpty()) return null
        return percentDecode(raw)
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
        val code = optString("code").trim()
        if (code.isEmpty()) return null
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
        if (version <= 0 || ecLevel.isEmpty()) return null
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