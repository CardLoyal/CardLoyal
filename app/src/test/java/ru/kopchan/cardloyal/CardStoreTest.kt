package ru.kopchan.cardloyal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CardStoreTest {
    @Test
    fun localLogoIsValidatedAndNeverShared() {
        val id = "a".repeat(32)
        fun read(value: String) = CardStore.decodeCards(
            """[{"name":"A","code":"555","format":"CODE_128","logoId":"$value","colorArgb":1}]"""
        ) { error("Не удалось прочитать карту") }.single()
        val card = read(id)
        assertEquals(id, card.logoId)
        assertEquals(null, read("../file").logoId)
        assertEquals(null, CardExport.fromLink(CardExport.deeplink(card))!!.single().logoId)
    }

    @Test
    fun storedNumberIsIndependentOfScannedCode() {
        val json = """[{"name":"A","code":"555","format":"CODE_128","cardNumber":"001-23","colorArgb":1}]"""
        val card = CardStore.decodeCards(json) { error("Не удалось прочитать карту") }.single()
        assertEquals("555", card.code)
        assertEquals("001-23", card.cardNumber)
    }

    @Test
    fun damagedRecordDoesNotHideHealthyCardsOrQr() {
        val json = """[{},{"id":"a","name":"A","code":" 123 ","format":"QR_CODE","colorArgb":1,
            "qr":{"v":1,"ecc":"M","mask":2,"mode":"BYTE","matrix":"stored"}}]"""
        var warnings = 0
        val card = CardStore.decodeCards(json) { warnings++ }.single()
        assertEquals(" 123 ", card.code)
        assertEquals(QrInfo(1, "M", 2, "BYTE", matrix = "stored"), card.qr)
        assertEquals(1, warnings)
        assertTrue(CardStore.decodeCards("[") { warnings++ }.isEmpty())
        assertEquals(2, warnings)
    }

    @Test
    fun groupOrderingUsesAllCardsAndHidesActiveGroup() {
        val first = LoyaltyCard(name = "A", code = "1", format = "QR_CODE", colorArgb = 1,
            groups = listOf("A", "B", "C"), createdAt = 1)
        val cards = listOf(first, first.copy(groups = listOf("C", "D"), createdAt = 2))
        val usage = CardStore.groupUsage(cards)
        assertEquals(listOf("C", "D", "A", "B"), CardStore.sortedGroups(cards, usage))
        assertEquals(listOf("B", "C"), CardStore.cardGroupsForDisplay(first, cards, usage, "A"))
    }
}
