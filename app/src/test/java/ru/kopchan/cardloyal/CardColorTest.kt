package ru.kopchan.cardloyal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CardColorTest {
    @Test
    fun hexAcceptsOptionalHashAndPreservesLeadingZeros() {
        assertEquals(0xFF00A2EF.toInt(), parseCardHex("  #00a2Ef "))
        assertEquals(0xFF000000.toInt(), parseCardHex("000000"))
        assertEquals(0xFFFFFFFF.toInt(), parseCardHex("FFFFFF"))
        listOf("", "#XYZ123", "001", "ff001122", "-12345", "##000000").forEach {
            assertNull(it, parseCardHex(it))
        }
    }

    @Test
    fun customAndLegacyGraphiteColorsSurviveSharing() {
        for (hex in listOf("#00A2EF", "#212121")) {
            val color = requireNotNull(parseCardHex(hex))
            val card = LoyaltyCard(name = "A", code = "123", format = "QR_CODE", colorArgb = color.toLong())
            val restored = CardExport.fromLink(CardExport.deeplink(card))!!.single()
            assertEquals(hex, CardExport.colorHex(restored.colorArgb))
            assertEquals(color, restored.colorArgb.toInt())
        }
    }
}
