package ru.kopchan.cardloyal

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Простое хранилище карт в SharedPreferences в виде JSON.
 * Список всегда сортируется: чаще используемые — выше.
 */
object CardStore {

    private const val PREFS = "loyalty_cards"
    private const val KEY_CARDS = "cards_json"
    private const val KEY_LAST_GROUP = "last_group"

    private lateinit var prefs: android.content.SharedPreferences

    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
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
                createdAt = o.optLong("createdAt", System.currentTimeMillis()),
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
                put("createdAt", c.createdAt)
            })
        }
        prefs.edit().putString(KEY_CARDS, array.toString()).apply()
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