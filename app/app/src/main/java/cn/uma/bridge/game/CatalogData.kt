package cn.uma.bridge.game

import android.content.Context
import org.json.JSONObject

/** 马娘一览（日服 2.33.5 master.mdb chara_data + text_data[6]）；默认全解锁 */
data class CharaItem(
    val id: Int,
    val name: String,
    val color: String,
    val icon: String,
)

/** 支援卡一览（日服 2.33.5 master.mdb support_card_data + text_data[75/77]）；默认全解锁 */
data class SupportItem(
    val id: Int,
    val name: String,
    val short: String,
    val rarity: Int,
    val type: String,
    val icon: String,
    val failRateDrop: Int = 0,
    val kind: Int = 1,
    val axis: Int = -1,
) {
    val rarityLabel: String get() = when (rarity) { 1 -> "R"; 2 -> "SR"; 3 -> "SSR"; else -> "?" }
}

object CatalogData {
    fun loadChara(context: Context): List<CharaItem> {
        val text = context.assets.open("game/chara_catalog.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        val arr = JSONObject(text).getJSONArray("items")
        return ArrayList<CharaItem>(arr.length()).apply {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                add(CharaItem(o.getInt("id"), o.getString("name"), o.optString("color", "FFFFFF"), o.getString("icon")))
            }
        }
    }

    fun loadSupport(context: Context): List<SupportItem> {
        val text = context.assets.open("game/support_catalog.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        val arr = JSONObject(text).getJSONArray("items")
        return ArrayList<SupportItem>(arr.length()).apply {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                add(SupportItem(
                    o.getInt("id"), o.getString("name"), o.optString("short", o.getString("name")),
                    o.optInt("rarity", 1), o.optString("type", ""), o.getString("icon"), o.optInt("failRateDrop", 0),
                    o.optInt("kind", 1), o.optInt("axis", -1),
                ))
            }
        }
    }
}