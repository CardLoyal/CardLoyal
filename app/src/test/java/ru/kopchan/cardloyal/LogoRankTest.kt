package ru.kopchan.cardloyal

import org.junit.Assert.assertEquals
import org.junit.Test

class LogoRankTest {
    @Test
    fun exactNamesComeBeforeSubstringsAndSharedWords() {
        assertEquals(3, logoRank("Пятёрочка", "пятерочка!"))
        assertEquals(3, logoRank("Fix Price", "FixPrice"))
        assertEquals(2, logoRank("Магнит", "Магнит: скидки и доставка"))
        assertEquals(2, logoRank("Лента Мама", "Лента"))
        assertEquals(1, logoRank("Моя Лента", "Лента Онлайн"))
    }

    @Test
    fun noSuggestionsForBlankNamesAndShortFragments() {
        assertEquals(0, logoRank("", "Настройки"))
        assertEquals(0, logoRank("!!!", "Настройки"))
        assertEquals(0, logoRank("Ма", "Магнит"))
        assertEquals(0, logoRank("Магнит", "Лента"))
    }
}
