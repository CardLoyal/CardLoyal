package ru.kopchan.cardloyal

import java.util.UUID

/**
 * Карта лояльности: код (штрих-/QR), имя, выбранный цвет, счётчик использований
 * и список групп (категорий), к которым относится карта.
 */
data class LoyaltyCard(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val code: String,
    /** Формат кода в терминах ML Kit, например QR_CODE или CODE_128. */
    val format: String,
    /** ARGB-цвет карточки, например 0xFF1E88E5. */
    val colorArgb: Long,
    val usageCount: Int = 0,
    /** Группы (категории), к которым относится карта. */
    val groups: List<String> = emptyList(),
    /**
     * Принадлежность карты — одна связь (например, «Мама», «Работа»).
     * Показывается на карточке вместо счётчика использований.
     */
    val belonging: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    /**
     * Точная структура QR-кода (версия, ECC, маска, режим, правки) —
     * заполняется при сканировании QR, для штрих-кодов null.
     */
    val qr: QrInfo? = null,
    /** Номер с пластика для ручного ввода на кассе. Кодируется только [code]. */
    val cardNumber: String = "",
    /** Локальный идентификатор миниатюры, не передаётся при обмене картой. */
    val logoId: String? = null,
) {
    val displayValue: String get() = cardNumber.ifBlank { code }
    val displayLabel: String get() = if (cardNumber.isBlank()) codeLabel(format) else "Номер карты"
}

/** Эвристика для повторяющихся карт одной сети. Префикс сам по себе не уникален. */
internal fun suggestCardName(code: String, format: String, cards: List<LoyaltyCard>): String? {
    if (format !in setOf("EAN_13", "CODE_128", "ITF", "CODE_39", "UPC_A")) return null
    if (code.length !in 12..24 || code.any { it !in '0'..'9' }) return null
    val prefix = code.take(6)
    val similar = cards.filter {
        it.format == format && it.code.length == code.length && it.code != code &&
            it.code.startsWith(prefix) && it.code.all { digit -> digit in '0'..'9' }
    }
    if (similar.distinctBy { it.code }.size < 2) return null
    return similar.map { it.name.trim() }.distinctBy { it.lowercase() }.singleOrNull()
        ?.takeIf { it.length in 1..40 && '\n' !in it && '\r' !in it }
}

internal fun codeLabel(format: String): String = when (format) {
    "QR_CODE" -> "Данные QR-кода"
    "DATA_MATRIX", "AZTEC", "PDF417", "PDF_417" -> "Данные кода"
    else -> "Данные штрихкода"
}

/** Палитра цветов для выбора при добавлении карты. */
val CardPalette = listOf(
    0xFFE53935.toInt(), // красный
    0xFFD81B60.toInt(), // малиновый
    0xFF8E24AA.toInt(), // фиолетовый
    0xFF5E35B1.toInt(), // глубокий фиолетовый
    0xFF3949AB.toInt(), // индиго
    0xFF1E88E5.toInt(), // синий
    0xFF00ACC1.toInt(), // бирюзовый
    0xFF00897B.toInt(), // морской
    0xFF43A047.toInt(), // зелёный
    0xFF7CB342.toInt(), // лаймовый
    0xFFF4511E.toInt(), // оранжевый
    0xFF6D4C41.toInt(), // коричневый
    0xFF546E7A.toInt(), // серый синий
    0xFFFDD835.toInt(), // жёлтый
    0xFFFFB300.toInt(), // янтарный
)

/** Светлый текст на тёмном фоне и тёмный — на светлом. */
fun textColorFor(colorArgb: Long): Int = textColorFor(colorArgb.toInt())

fun textColorFor(colorArgb: Int): Int {
    val r = (colorArgb shr 16) and 0xFF
    val g = (colorArgb shr 8) and 0xFF
    val b = colorArgb and 0xFF
    val luminance = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
    return if (luminance > 0.6) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
}

/** Склонение: plural(5, "раз", "раза", "раз") → "раз". */
fun pluralRu(n: Int, one: String, few: String, many: String): String {
    val mod10 = n % 10
    val mod100 = n % 100
    return when {
        mod10 == 1 && mod100 != 11 -> one
        mod10 in 2..4 && mod100 !in 12..14 -> few
        else -> many
    }
}
