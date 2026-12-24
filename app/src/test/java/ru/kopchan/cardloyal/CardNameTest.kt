package ru.kopchan.cardloyal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CardNameTest {
    private val first = LoyaltyCard(name = "Сеть", code = "0012345678901", format = "CODE_128", colorArgb = 1)
    private val second = first.copy(code = "0012341000002", name = "сеть")
    private val scanned = "0012340000003"

    @Test
    fun requiresTwoDifferentMatchingBarcodesAndUnambiguousName() {
        fun suggest(vararg cards: LoyaltyCard) = suggestCardName(scanned, first.format, cards.toList())
        assertEquals("Сеть", suggest(first, second))
        assertNull(suggest(first, first.copy(id = "duplicate")))
        assertNull(suggest(first, second, first.copy(name = "Другая сеть")))
        assertNull(suggest(first, second.copy(format = "EAN_13")))
        assertNull(suggest(first, second.copy(code = second.code.dropLast(1))))
        assertNull(suggest(first, second.copy(code = "0012350000002", cardNumber = second.code)))
        assertNull(suggest(first, second.copy(code = scanned)))
    }

    @Test
    fun ignoresNumericQrAndNonNumericCodes() {
        val cards = listOf(first, second)
        assertNull(suggestCardName(scanned, "QR_CODE", cards.map { it.copy(format = "QR_CODE") }))
        assertNull(suggestCardName("001234000000A", first.format, cards))
    }
}
