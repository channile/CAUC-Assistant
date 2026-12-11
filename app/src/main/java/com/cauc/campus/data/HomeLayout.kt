package com.cauc.campus.data

import org.json.JSONArray
import org.json.JSONObject

enum class HomeItem { CARD, ELECTRICITY, NETWORK, VENUE, COURSES, EXAMS, GRADES, QUICK }
data class HomeEntry(val item: HomeItem, val visible: Boolean = true)
data class HomeLayout(val cards: List<HomeEntry>, val shortcuts: List<HomeEntry>) {
    fun toJson(): String {
        fun encode(items: List<HomeEntry>) = JSONArray().apply { items.forEach { put(JSONObject().put("item", it.item.name).put("visible", it.visible)) } }
        return JSONObject().put("cards", encode(cards)).put("shortcuts", encode(shortcuts)).toString()
    }
    companion object {
        fun default() = HomeLayout(listOf(HomeEntry(HomeItem.CARD), HomeEntry(HomeItem.ELECTRICITY), HomeEntry(HomeItem.NETWORK),
            HomeEntry(HomeItem.COURSES), HomeEntry(HomeItem.EXAMS), HomeEntry(HomeItem.QUICK)),
            listOf(HomeEntry(HomeItem.CARD), HomeEntry(HomeItem.ELECTRICITY), HomeEntry(HomeItem.NETWORK), HomeEntry(HomeItem.VENUE),
                HomeEntry(HomeItem.COURSES), HomeEntry(HomeItem.EXAMS), HomeEntry(HomeItem.GRADES)))
        fun fromJson(value: String): HomeLayout {
            val defaults = default()
            val json = runCatching { JSONObject(value) }.getOrNull() ?: return defaults
            fun decode(key: String, allowed: List<HomeEntry>): List<HomeEntry> {
                val array = json.optJSONArray(key) ?: return allowed
                val known = allowed.map { it.item }.toSet()
                val result = (0 until array.length()).mapNotNull { index -> array.optJSONObject(index)?.let {
                    val item = runCatching { HomeItem.valueOf(it.optString("item")) }.getOrNull()
                    if (item in known) HomeEntry(item!!, it.optBoolean("visible", true)) else null
                } }.distinctBy { it.item }
                return result + allowed.filter { entry -> result.none { it.item == entry.item } }
            }
            return HomeLayout(decode("cards", defaults.cards), decode("shortcuts", defaults.shortcuts))
        }
    }
}
