package cn.uma.bridge.game

import android.content.Context
import org.json.JSONObject

/**
 * 育成技能（日服 2.33.5 master.mdb skill_data ⋈ single_mode_skill_need_point，
 * 仅 disable_singlemode=0 的 457 个可习得技能）。
 * kind: 1=速度技能(ability_type 27), 2=加速力技能(31), 3=回复技能(9), 0=其他。
 * 图标来自官方 CDN outgame/skillicon/utx_ico_skill_*。
 */
data class SkillItem(
    val id: Int,
    val name: String,
    val desc: String,
    val cost: Int,
    val rarity: Int,
    val category: Int,
    val kind: Int,
    val icon: Int,
) {
    val iconAsset: String get() = "catalog/skill/$icon.webp"
    val kindLabel: String get() = when (kind) {
        1 -> "速度"
        2 -> "加速"
        3 -> "回復"
        else -> "其他"
    }
}

object SkillData {
    fun load(context: Context): List<SkillItem> {
        val text = context.assets.open("game/skills.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        val arr = JSONObject(text).getJSONArray("items")
        val out = ArrayList<SkillItem>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(
                SkillItem(
                    id = o.getInt("id"),
                    name = o.optString("name", ""),
                    desc = o.optString("desc", ""),
                    cost = o.optInt("cost", 0),
                    rarity = o.optInt("rarity", 1),
                    category = o.optInt("category", 0),
                    kind = o.optInt("kind", 0),
                    icon = o.optInt("icon", 0),
                )
            )
        }
        return out
    }
}