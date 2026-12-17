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
                val sc = o.optInt("score", 0)
                val (rk, ic) = rankFor(ctx, sc)
                out.add(HallRecord(
                    charaId = o.optInt("charaId", 0),
                    name = o.optString("name", "ウマ娘"),
                    rank = rk,
                    rankIcon = ic,
                    score = sc,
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

    data class RankRow(val rank: String, val min: Int, val max: Int, val icon: Int)

    @Volatile private var table: List<RankRow>? = null

    /** 官方 master single_mode_rank 全 298 级（G..SS+ / UG..US / LG..LF..LS 共 24 阶），
     *  顺序与官方 statusrank 图集 298 个图标一一对应（00..297）。 */
    fun rankTable(ctx: Context): List<RankRow> {
        table?.let { return it }
        val rows = ArrayList<RankRow>(298)
        try {
            val raw = ctx.assets.open("game/rank_table.json").bufferedReader().use { it.readText() }
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                rows.add(RankRow(o.getString("rank"), o.getInt("min"), o.optInt("max", Int.MAX_VALUE), o.optInt("icon", i)))
            }
        } catch (_: Throwable) {}
        val out = if (rows.isNotEmpty()) rows else fallbackTable()
        table = out
        return out
    }

    private fun fallbackTable(): List<RankRow> = listOf(
        RankRow("G", 0, 299, 0), RankRow("G+", 300, 599, 1),
        RankRow("F", 600, 899, 2), RankRow("F+", 900, 1299, 3),
        RankRow("E", 1300, 1799, 4), RankRow("E+", 1800, 2299, 5),
        RankRow("D", 2300, 2899, 6), RankRow("D+", 2900, 3499, 7),
        RankRow("C", 3500, 4899, 8), RankRow("C+", 4900, 6499, 9),
        RankRow("B", 6500, 8199, 10), RankRow("B+", 8200, 9999, 11),
        RankRow("A", 10000, 12099, 12), RankRow("A+", 12100, 14499, 13),
        RankRow("S", 14500, 15899, 14), RankRow("S+", 15900, 17499, 15),
        RankRow("SS", 17500, 19199, 16), RankRow("SS+", 19200, 19599, 17),
        RankRow("UG", 19600, 19999, 18), RankRow("LG", 54800, 55399, 98),
        RankRow("LF", 91400, 91999, 123), RankRow("LS24", 190400, Int.MAX_VALUE, 297),
    )

    /** 评价分 → 官方 rank 文本 + statusrank 图标编号（完整 298 级，最高 LS24；含 LG/LF）。 */
    fun rankFor(ctx: Context, score: Int): Pair<String, Int> {
        val rows = rankTable(ctx)
        var lo = 0; var hi = rows.size - 1; var best = 0
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (rows[mid].min <= score) { best = mid; lo = mid + 1 } else hi = mid - 1
        }
        val r = rows[best.coerceIn(0, rows.size - 1)]
        return r.rank to r.icon
    }
}
