package ru.kopchan.cardloyal

import android.content.Context
import org.json.JSONArray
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

    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        loadGroupMeta()
    }

    fun loadSorted(): List<LoyaltyCard> {
        val json = prefs.getString(KEY_CARDS, "[]") ?: "[]"
        val cards = mutableListOf<LoyaltyCard>()
        val array = JSONArray(json)
        for (i in 0 until array.length()) {
            val o = array.getJSONObject(i)
            val groupsArray = o.optJSONArray("groups")
            cards += LoyaltyCard(
                id = o.optString("id", java.util.UUID.randomUUID().toString()),
                name = o.getString("name"),
                code = o.getString("code"),
                format = o.getString("format"),
                colorArgb = o.getLong("colorArgb"),
                usageCount = o.optInt("usageCount", 0),
                groups = if (groupsArray == null) {
                    emptyList()
                } else {
                    (0 until groupsArray.length()).map { i -> groupsArray.getString(i) }
                },
                belonging = o.optString("belonging", ""),
                createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                qr = o.optJSONObject("qr")?.toQrInfo(),
            )
        }
        return sortCards(cards)
    }

    fun save(cards: List<LoyaltyCard>) {
        val array = JSONArray()
        cards.forEach { c ->
            array.put(JSONObject().apply {
                put("id", c.id)
                put("name", c.name)
                put("code", c.code)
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

    /**
     * Группы, отсортированные для отображения: сначала по количеству связанных
     * карт (больше — выше), затем по дате создания (свежее — выше), при равенстве
     * — по алфавиту. Используется и для капсул-фильтров, и для списка выбора
     * групп при связывании.
     */
    fun sortedGroups(cards: List<LoyaltyCard>): List<String> =
        cards.flatMap { it.groups }.distinct().sortedWith(
            compareByDescending<String> { group -> cards.count { group in it.groups } }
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
        hiddenGroup: String?,
    ): List<String> {
        val usage = cards.flatMap { it.groups }.groupingBy { it }.eachCount()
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
