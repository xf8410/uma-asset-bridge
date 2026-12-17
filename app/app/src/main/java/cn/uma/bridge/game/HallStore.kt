package cn.uma.bridge.game

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 殿堂赛马娘记录：只在育成结束后写入，初始为空。 */
data class HallRecord(
    val charaId: Int,
    val name: String,
    val rank: String,
    val rankIcon: Int,
    val score: Int,
    val date: Long,
    val great: Boolean,
)

object HallStore {
    private const val PREFS = "uma_hall_v1"
    private const val KEY = "records"

    fun load(ctx: Context): List<HallRecord> {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "") ?: ""
        if (raw.isBlank()) return emptyList()
        val out = ArrayList<HallRecord>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(HallRecord(
                    charaId = o.optInt("charaId", 0),
                    name = o.optString("name", "ウマ娘"),
                    rank = o.optString("rank", "G"),
                    rankIcon = o.optInt("rankIcon", 0),
                    score = o.optInt("score", 0),
                    date = o.optLong("date", 0L),
                    great = o.optBoolean("great", false),
                ))
            }
        } catch (_: Throwable) {}
        return out.sortedByDescending { it.date }
    }

    fun add(ctx: Context, r: HallRecord) {
        val list = ArrayList(load(ctx))
        list.add(0, r)
        val arr = JSONArray()
        for (x in list.take(300)) {
            arr.put(JSONObject().apply {
                put("charaId", x.charaId); put("name", x.name); put("rank", x.rank)
                put("rankIcon", x.rankIcon); put("score", x.score); put("date", x.date); put("great", x.great)
            })
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }

    /** 评价分 → 官方 rank 图标编号（statusrank: 0=G ... 17=SS+, 18..26=UG1..UG9）。 */
    fun rankFor(score: Int): Pair<String, Int> = when {
        score >= 20000 -> "UG3" to 20
        score >= 17500 -> "UG2" to 19
        score >= 15000 -> "UG1" to 18
        score >= 13500 -> "SS+" to 17
        score >= 12000 -> "SS" to 16
        score >= 10500 -> "S+" to 15
        score >= 9000 -> "S" to 14
        score >= 7500 -> "A+" to 13
        score >= 6000 -> "A" to 12
        score >= 4500 -> "B+" to 11
        score >= 3500 -> "B" to 10
        score >= 2500 -> "C+" to 9
        score >= 2000 -> "C" to 8
        score >= 1600 -> "D+" to 7
        score >= 1200 -> "D" to 6
        score >= 900 -> "E+" to 5
        score >= 600 -> "E" to 4
        score >= 400 -> "F+" to 3
        score >= 200 -> "F" to 2
        score >= 100 -> "G+" to 1
        else -> "G" to 0
    }
}
