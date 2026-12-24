package ru.kopchan.cardloyal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Экспорт/импорт карт: JSON, ссылка-приглашение, разбор ссылок. */
class CardExportTest {

    @Test
    fun manualNumberIsOnlyACaptionAndSurvivesSharing() {
        val source = card(code = "2053000000001").copy(cardNumber = "0012 345-A")
        val restored = CardExport.fromLink(CardExport.deeplink(source))!!.single()
        assertEquals("Номер карты", restored.displayLabel)
        assertEquals("0012 345-A", restored.displayValue)
        assertEquals(source.code, restored.code)
        assertEquals(source.qr, restored.qr)
        assertEquals(
            CodeRenderer.renderMatrix(source.code, source.format),
            CodeRenderer.renderMatrix(restored.code, restored.format),
        )
        val cleared = restored.copy(cardNumber = "")
        assertEquals("Данные штрихкода", cleared.displayLabel)
        assertEquals(source.code, cleared.displayValue)
        assertFalse(CardExport.toJson(listOf(cleared)).contains("cardNumber"))
    }

    @Test
    fun legacyCardUsesScannedValue() {
        val card = CardExport.fromJson("""[{"code":"abc","format":"QR_CODE"}]""").single()
        assertEquals("", card.cardNumber)
        assertEquals("Данные QR-кода", card.displayLabel)
        assertEquals("abc", card.displayValue)
    }

    @Test
    fun importPreservesRawValuesAndSkipsExactDuplicates() {
        val json = """[{"code":" 123 "},{"code":"123"},{"code":" 123 "},{"code":null}]"""
        val cards = CardExport.fromStream(json.byteInputStream())
        assertEquals(listOf(" 123 ", "123"), cards.map { it.code })
        assertEquals(cards.map { it.code }, CardExport.fromLink(CardExport.deeplink(cards))!!.map { it.code })
    }

    @Test
    fun incompleteAndOversizedLinksAreRejected() {
        val payload = CardExport.encodePayload("abc")
        assertNull(CardExport.decodePayload(payload.dropLast(2)))
        assertNull(CardExport.decodePayload(CardExport.encodePayload("a".repeat(CardExport.MAX_IMPORT_BYTES + 1))))
        assertFalse(CardExport.isOurLink("https://cardloyal.github.io.example.com/import?d=abc"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun fileLimitIsCheckedBeforeParsing() {
        CardExport.fromStream(ByteArray(CardExport.MAX_IMPORT_BYTES + 1).inputStream())
    }

    private fun card(
        name: String = "Магнит",
        code: String = "4600123456789",
        format: String = "CODE_128",
        groups: List<String> = listOf("Продукты", "Семья"),
        belonging: String = "Мама",
    ) = LoyaltyCard(
        name = name,
        code = code,
        format = format,
        colorArgb = 0xFF1E88E5L,
        usageCount = 7,
        groups = groups,
        belonging = belonging,
        createdAt = 1765800000000L,
        qr = QrInfo(
            version = 3,
            ecLevel = "M",
            mask = 4,
            mode = "BYTE",
            anomalies = 0,
            matrix = "0101",
        ),
    )

    @Test
    fun jsonRoundTripKeepsAllFields() {
        val source = card()
        val restored = CardExport.fromJson(CardExport.toJson(listOf(source)))

        assertEquals(1, restored.size)
        val out = restored.first()
        assertEquals(source.name, out.name)
        assertEquals(source.code, out.code)
        assertEquals(source.format, out.format)
        assertEquals(source.colorArgb, out.colorArgb)
        assertEquals(source.usageCount, out.usageCount)
        assertEquals(source.groups, out.groups)
        assertEquals(source.belonging, out.belonging)
        assertEquals(source.createdAt, out.createdAt)
        assertNotNull(out.qr)
        assertEquals(3, out.qr?.version)
        assertEquals("M", out.qr?.ecLevel)
        assertEquals(4, out.qr?.mask)
        assertEquals("0101", out.qr?.matrix)
    }

    @Test
    fun jsonIsHumanReadable() {
        val json = CardExport.toJson(listOf(card()))
        assertTrue(json.contains("\"name\": \"Магнит\""))
        assertTrue(json.contains("\"color\": \"#1E88E5\""))
        assertTrue(json.contains("\"groups\""))
        assertTrue(json.contains("\n"))
    }

    @Test
    fun bareArrayIsAccepted() {
        val json = """
            [
              { "name": "Пятёрочка", "code": "1234567890", "format": "EAN_13" }
            ]
        """.trimIndent()
        val cards = CardExport.fromJson(json)
        assertEquals(1, cards.size)
        assertEquals("Пятёрочка", cards.first().name)
        // Цвет по умолчанию — из палитры, а не 0 (невидимая карточка).
        assertEquals(0xFF000000L or (CardPalette.first().toLong() and 0xFFFFFF), cards.first().colorArgb)
    }

    @Test(expected = IllegalArgumentException::class)
    fun garbageThrows() {
        CardExport.fromJson("не json")
    }

    @Test
    fun deeplinkRoundTrip() {
        val source = card(name = "Лента", code = "QR-Кириллица 1")
        val link = CardExport.deeplink(source)

        assertTrue(link.startsWith("https://cardloyal.github.io/import?d="))
        val payload = link.substringAfter("?d=")
        assertFalse(payload.contains('%'))
        assertFalse(payload.contains('+'))
        assertFalse(payload.contains('/'))
        assertFalse(payload.contains('='))
        // JSON виден после распаковки — это не бинарный блоб.
        val json = CardExport.extractJson(link)
        assertNotNull(json)
        assertTrue(json!!.contains("\"name\":\"Лента\""))

        val restored = CardExport.fromLink(link)
        assertNotNull(restored)
        assertEquals("Лента", restored!!.first().name)
        assertEquals("QR-Кириллица 1", restored.first().code)
    }

    @Test
    fun compressedLinkShorterThanPercentEncodedJson() {
        val cards = listOf(
            card(name = "Лента", code = "4600123456789"),
            card(name = "Магнит", code = "4600987654321"),
        )
        val compressed = CardExport.deeplink(cards)
        val legacy = "https://cardloyal.github.io/import?json=" +
                CardExport.percentEncode(CardExport.toJson(cards, pretty = false))
        assertTrue(compressed.length < legacy.length)
    }

    @Test
    fun customSchemeWithCompressedPayload() {
        val inner = CardExport.encodePayload(CardExport.toJson(listOf(card(name = "Новая схема")), pretty = false))
        val restored = CardExport.fromLink("cardloyal://import?d=$inner")
        assertNotNull(restored)
        assertEquals("Новая схема", restored!!.first().name)
    }

    @Test
    fun foreignLinkIsIgnored() {
        assertNull(CardExport.fromLink("https://example.com/?json=%7B%7D"))
        assertNull(CardExport.fromLink("cardloyal://import"))
    }

    @Test
    fun futureWebLinkIsAccepted() {
        val inner = CardExport.toJson(listOf(card()), pretty = false)
        val link = "https://cardloyal.github.io/import?json=" + CardExport.percentEncode(inner)
        val restored = CardExport.fromLink(link)
        assertNotNull(restored)
        assertEquals("Магнит", restored!!.first().name)
    }

    @Test
    fun customSchemeStillAccepted() {
        val inner = CardExport.toJson(listOf(card(name = "Старая схема")), pretty = false)
        val link = "cardloyal://import?json=" + CardExport.percentEncode(inner)
        val restored = CardExport.fromLink(link)
        assertNotNull(restored)
        assertEquals("Старая схема", restored!!.first().name)
    }

    @Test
    fun percentEncodingHandlesCyrillicAndReservedChars() {
        val value = "Лента & \"Магнит\" 100%"
        assertEquals(value, CardExport.percentDecode(CardExport.percentEncode(value)))
    }
}
