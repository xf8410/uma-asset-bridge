package cn.uma.bridge.game

import android.content.Context
import org.json.JSONObject

/** 单张支援卡满破（Lv50 档）面板 + 固有（日服 2.33.5 master support_card_effect_table / support_card_unique_effect） */
data class SupportEffect(
    val id: Int,
    val kind: Int,          // 1 普通, 2 友人, 3 团队
    val axis: Int,          // 0 速 1 耐 2 力 3 根 4 智, 友人/团队 -1
    val youQing: Float,
    val ganJing: Int,
    val xunLian: Int,
    val saiHou: Int,
    val deYiLv: Float,
    val initialJiBan: Int,
    val wizVitalBonus: Int,
    val failRateDrop: Float,
    val vitalCostDrop: Float,
    val bonus: IntArray,        // 速/耐/力/根/智/SP 训练加成（加在基础值上）
    val initialBonus: IntArray, // 速/耐/力/根/智 初始属性
    val uniqueType: Int,
    val uniqueParam: IntArray,
    val uniqueDesc: String = "",   // 官方 text_data[155] 固有描述（日服 2.33.5）
)

object SupportEffectData {
    fun load(context: Context): Map<Int, SupportEffect> {
        val text = context.assets.open("game/support_effects.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        val arr = JSONObject(text).getJSONArray("cards")
        val out = HashMap<Int, SupportEffect>(arr.length() * 2)
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            fun intArr(key: String, n: Int): IntArray {
                val a = o.optJSONArray(key) ?: return IntArray(n)
                return IntArray(n) { idx -> if (idx < a.length()) a.optInt(idx, 0) else 0 }
            }
            val eff = SupportEffect(
                id = o.getInt("id"),
                kind = o.optInt("kind", 1),
                axis = o.optInt("axis", -1),
                youQing = o.optDouble("youQing", 0.0).toFloat(),
                ganJing = o.optInt("ganJing", 0),
                xunLian = o.optInt("xunLian", 0),
                saiHou = o.optInt("saiHou", 0),
                deYiLv = o.optDouble("deYiLv", 0.0).toFloat(),
                initialJiBan = o.optInt("initialJiBan", 0),
                wizVitalBonus = o.optInt("wizVitalBonus", 0),
                failRateDrop = o.optDouble("failRateDrop", 0.0).toFloat(),
                vitalCostDrop = o.optDouble("vitalCostDrop", 0.0).toFloat(),
                bonus = intArr("bonus", 6),
                initialBonus = intArr("initialBonus", 5),
                uniqueType = o.optInt("uniqueType", 0),
                uniqueParam = intArr("uniqueParam", 5),
                uniqueDesc = o.optString("uniqueDesc", ""),
            )
            out[eff.id] = eff
        }
        return out
    }
}
