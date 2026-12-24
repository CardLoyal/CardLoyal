package ru.kopchan.cardloyal

import android.content.Context
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Простое хранилище карт в SharedPreferences в виде JSON.
 * Список карт всегда сортируется: чаще используемые — выше.
 *
 * Группы — не отдельная сущность (выводятся из карт), но у каждой есть собственный
 * [createdAt] в реестре `groups_meta` ({имя группы → метка создания}). Дата
 * проставляется один раз — при первом появлении группы (её самой ранней картой) —
 * и сохраняется, поэтому не «съезжает», если самую раннюю карту удалить.
 */
object CardStore {

    private const val PREFS = "loyalty_cards"
    private const val KEY_CARDS = "cards_json"
    private const val KEY_LAST_GROUP = "last_group"
    private const val KEY_GROUPS = "groups_meta"

    private lateinit var prefs: android.content.SharedPreferences

    /** Реестр дат создания групп: имя → createdAt (загружается при init). */
    private val groupCreatedAt = mutableMapOf<String, Long>()

    fun init(context: Context): Boolean {
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return try {
            loadGroupMeta()
            true
        } catch (_: JSONException) {
            groupCreatedAt.clear()
            preserveOriginal(KEY_GROUPS)
            false
        }
    }

    // При последующем сохранении не затираем единственный экземпляр повреждённых данных.
    private fun preserveOriginal(key: String) {
        val backup = "${key}_recovery"
        if (!prefs.contains(backup)) {
            prefs.edit().putString(backup, prefs.getString(key, null)).apply()
        }
    }

    fun loadSorted(onDamage: () -> Unit): List<LoyaltyCard> =
        decodeCards(prefs.getString(KEY_CARDS, "[]") ?: "[]") {
            preserveOriginal(KEY_CARDS)
            onDamage()
        }

    internal fun decodeCards(json: String, onDamage: () -> Unit): List<LoyaltyCard> {
        val cards = mutableListOf<LoyaltyCard>()
        val array = try {
            JSONArray(json)
        } catch (_: JSONException) {
            onDamage()
            return emptyList()
        }
        var damaged = false
        val ids = mutableSetOf<String>()
        for (i in 0 until array.length()) {
            try {
                val card = array.getJSONObject(i).toStoredCard()
                cards += if (ids.add(card.id)) card else card.copy(id = java.util.UUID.randomUUID().toString())
            } catch (_: JSONException) {
                damaged = true
            }
        }
        if (damaged) onDamage()
        return sortCards(cards)
    }

    private fun JSONObject.toStoredCard(): LoyaltyCard {
        val groupsArray = optJSONArray("groups")
        return LoyaltyCard(
            id = optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
            name = getString("name"),
            code = getString("code"),
            cardNumber = if (isNull("cardNumber")) "" else optString("cardNumber"),
            logoId = optString("logoId").takeIf { it.matches(Regex("[a-f0-9]{32}")) },
            format = getString("format"),
            colorArgb = getLong("colorArgb"),
            usageCount = optInt("usageCount", 0),
            groups = if (groupsArray == null) emptyList() else {
                (0 until groupsArray.length()).map { i -> groupsArray.getString(i) }
            },
            belonging = optString("belonging", ""),
            createdAt = optLong("createdAt", System.currentTimeMillis()),
            qr = optJSONObject("qr")?.toQrInfo(),
        )
    }

    fun save(cards: List<LoyaltyCard>) {
        val array = JSONArray()
        cards.forEach { c ->
            array.put(JSONObject().apply {
                put("id", c.id)
                put("name", c.name)
                put("code", c.code)
                if (c.cardNumber.isNotBlank()) put("cardNumber", c.cardNumber)
                c.logoId?.let { put("logoId", it) }
                put("format", c.format)
                put("colorArgb", c.colorArgb)
                put("usageCount", c.usageCount)
                put("groups", JSONArray(c.groups))
                put("belonging", c.belonging)
                put("createdAt", c.createdAt)
                c.qr?.let { put("qr", it.toJson()) }
            })
        }
        prefs.edit().putString(KEY_CARDS, array.toString()).apply()
        syncGroups(cards)
    }

    fun groupUsage(cards: List<LoyaltyCard>): Map<String, Int> =
        cards.asSequence().flatMap { it.groups.distinct() }.groupingBy { it }.eachCount()

    /**
     * Группы, отсортированные для отображения: сначала по количеству связанных
     * карт (больше — выше), затем по дате создания (свежее — выше), при равенстве
     * — по алфавиту. Используется и для капсул-фильтров, и для списка выбора
     * групп при связывании.
     */
    fun sortedGroups(cards: List<LoyaltyCard>, usage: Map<String, Int> = groupUsage(cards)): List<String> =
        usage.keys.sortedWith(
            compareByDescending<String> { group -> usage.getValue(group) }
                .thenByDescending { group -> createdAtOf(group, cards) }
                .thenBy { it }
        )

    /**
     * Группы карты для капсул на карточке: исключается [hiddenGroup] (при
     * активном фильтре эту группу на картах не показываем), остальные идут
     * от самых редких — с наименьшим числом связанных карт, — к самым
     * свежим (при равном количестве — новые раньше старых).
     */
    fun cardGroupsForDisplay(
        card: LoyaltyCard,
        cards: List<LoyaltyCard>,
        usage: Map<String, Int>,
        hiddenGroup: String?,
    ): List<String> {
        return card.groups
            .filter { it != hiddenGroup }
            .sortedWith(
                compareBy({ group -> usage[group] ?: 0 }, { group -> -createdAtOf(group, cards) })
            )
    }

    /**
     * Синхронизирует реестр дат с текущими группами: новым группам проставляет
     * дату их самой ранней карты (миграция существующих и регистрация новых),
     * неиспользуемые удаляет. Вызывается при каждом [save].
     */
    private fun syncGroups(cards: List<LoyaltyCard>) {
        val current = cards.flatMap { it.groups }.distinct().toSet()
        var changed = false
        current.forEach { group ->
            if (group !in groupCreatedAt) {
                groupCreatedAt[group] = earliestCardCreatedAt(group, cards)
                changed = true
            }
        }
        if (groupCreatedAt.keys.retainAll(current)) {
            changed = true
        }
        if (changed) persistGroupMeta()
    }

    /** Дата создания группы: из реестра, иначе — по самой ранней её карте. */
    private fun createdAtOf(group: String, cards: List<LoyaltyCard>): Long =
        groupCreatedAt[group] ?: earliestCardCreatedAt(group, cards)

    private fun earliestCardCreatedAt(group: String, cards: List<LoyaltyCard>): Long =
        cards.filter { group in it.groups }.minOf { it.createdAt }

    private fun loadGroupMeta() {
        groupCreatedAt.clear()
        val json = prefs.getString(KEY_GROUPS, null) ?: return
        val obj = JSONObject(json)
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            groupCreatedAt[key] = obj.optLong(key)
        }
    }

    private fun persistGroupMeta() {
        val obj = JSONObject()
        groupCreatedAt.forEach { (name, createdAt) -> obj.put(name, createdAt) }
        prefs.edit().putString(KEY_GROUPS, obj.toString()).apply()
    }

    /** Последняя открытая группа (null — «Все»); открывается при запуске. */
    fun saveLastGroup(name: String?) {
        prefs.edit().putString(KEY_LAST_GROUP, name).apply()
    }

    fun loadLastGroup(): String? = prefs.getString(KEY_LAST_GROUP, null)

    /** Сначала по убыванию использований, затем по свежести добавления. */
    fun sortCards(cards: List<LoyaltyCard>): List<LoyaltyCard> =
        cards.sortedWith(
            compareByDescending<LoyaltyCard> { it.usageCount }
                .thenByDescending { it.createdAt }
        )
}

/** QR-структура карты → JSON (сохраняется вместе с картой). */
private fun QrInfo.toJson(): JSONObject = JSONObject().apply {
    put("v", version)
    put("ecc", ecLevel)
    put("mask", mask)
    put("mode", mode)
    anomalies?.let { put("anomalies", it) }
    matrix?.let { put("matrix", it) }
}

/** JSON → QR-структура; null для карт, отсканированных до появления #111. */
private fun JSONObject.toQrInfo(): QrInfo? {
    if (!has("v")) return null
    return QrInfo(
        version = optInt("v"),
        ecLevel = optString("ecc"),
        mask = optInt("mask"),
        mode = optString("mode"),
        anomalies = if (has("anomalies")) optInt("anomalies") else null,
        matrix = optString("matrix").takeIf { it.isNotEmpty() },
    )
}
