package cn.uma.bridge.game

import android.content.Context
import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject

/** 剧本 15「朋、史解き ―午式駿大祭―」静态数据（由日服 2.33.5 master.mdb + scenario_matsuri.json 生成） */
class Scenario15Data(
    val scenarioId: Int,
    val name: String,
    val masterSha256: String,
    val statsCap: IntArray,
    val acts: Array<ActDef>,
    val normal: Array<Array<IntArray>>,
    val keikoJunior: Array<IntArray>,
    val keikoClassic: Array<IntArray>,
    val normalFailThresholds: Array<IntArray>,
    val keikoFailThresholds: Array<IntArray>,
    val actEffects: Array<ActEffect>,
    val advices: Map<Int, AdviceDef>,
    val fusion: Map<Int, FusionDef>,
    val checkPoints: List<CheckPointPermanent>,
    val checkPointRewards: List<Reward>,
    val careerEndRewards: List<Reward>,
    val finalsAct: FinalsAct,
    val schedule: List<CheckPointSchedule>,
    val adviceWindows: Set<Int>,
    val campWindows: List<IntRange>,
    val campLevelUpTurns: Set<Int>,
    val uraTurns: IntRange,
    val careerStartTurn: Int,
    val rules: Rules,
    val turns: Array<TurnInfo>,
    val actLevelCap: Int,
    val baseGaugeMax: Int,
    val upperCap: Int,
    val assistSupportCount: Int,
    val assistSupportEffect: Int,
) {
    data class ActDef(val actType: Int, val commandId: Int, val trainIndex: Int, val name: String, val trainName: String, val npcCharaId: Int)
    data class ActEffect(
        val level: Int, val allStatusBonus: Int, val friendship: Int, val spTraining: Int,
        val hintEvent: Boolean, val allHint: Boolean, val spLimit: Int, val statusLimit: Int,
    )
    data class AdviceDef(val id: Int, val name: String, val fusionType: Int, val addScheduleType: Int, val kind: String, val levels: Array<JSONObject>)
    data class FusionDef(val originId: Int, val kind: String, val keikoMainBonus: Int, val campExtraPerson: Int, val deyilv: Int, val keikoFriendship: Int, val hintRate: Int, val hintLevel: Int, val trainingEffect: Int, val supportAssist: Boolean, val keikoVitalCostDrop: Int)
    data class CheckPointPermanent(val schedule: Int, val result: String, val friendship: Int, val deyilv: Int, val hintRate: Int, val raceBonus: Int)
    data class Reward(val schedule: Int, val result: String, val status: Int, val skillPt: Int, val vital: Int, val motivation: Int, val trainingLevelUp: Int)
    data class FinalsAct(val vital: Int, val motivation: Int, val failRateDrop: Int, val extraMember: Int)
    data class CheckPointSchedule(val turn: Int, val needActNum: Int, val needActLevel: Int)
    data class Rules(val trainLevelUpCount: Int, val normalTrainLevelMax: Int, val actLevelMax: Int, val actLevelMaxWithFriend: Int, val trainingUpperCap: Int)
    data class TurnInfo(val turn: Int, val year: Int, val month: Int, val half: Int, val uniqueCommand: Int, val trainingSetId: Int)

    class AdviceEffect {
        var relationshipGain = 0       // 101 絆の教え：全卡羁绊 +N（平摊，不乘人数）
        var mainGain = 0               // 601 特化：主属性获得 +%
        var subGain = 0                // 1001 両道：副属性获得 +%
        var keikoMainBonus = 0         // 101 / 601：演目稽古主属性 +%
        var deyilv = 0                 // 201：得意率 +
        var hintRate = 0               // 301：灵感率 +%
        var trainingEffect = 0         // 401：非友情训练效果 +%
        var supportAssist = false      // 401：演目稽古后获得“助力の支え”
        var keikoVitalCostDrop = 0     // 501：演目稽古体力消耗下降 %
        var statusLimit = 0            // 601：上层属性上限 +N
        var kensanRate = 0             // 701：追加の稽古发生率 %
        var cooperateFriendship = 0    // 801：友情 +%
        var keikoFriendship = 0        // 201 转成：演目稽古友情 +%
        var failVitalThreshold = -1    // 901：体力 >= 阈值时失败率 -100%
        var keikoTrainingEffect = 0    // 901 / 1001：演目稽古训练效果 +%
        var campExtraPerson = 0        // 101 转成：合宿追加人头

        fun shortText(): String {
            val sb = StringBuilder()
            if (relationshipGain > 0) sb.append("羁绊+${relationshipGain} ")
            if (mainGain > 0) sb.append("主属性+${mainGain}% ")
            if (subGain > 0) sb.append("副属性+${subGain}% ")
            if (keikoMainBonus > 0) sb.append("稽古主属性+${keikoMainBonus}% ")
            if (deyilv > 0) sb.append("得意率+${deyilv} ")
            if (hintRate > 0) sb.append("灵感+${hintRate}% ")
            if (trainingEffect > 0) sb.append("训练效果+${trainingEffect}% ")
            if (supportAssist) sb.append("助力支撑 ")
            if (keikoVitalCostDrop > 0) sb.append("稽古耗体-${keikoVitalCostDrop}% ")
            if (statusLimit > 0) sb.append("属性上限+${statusLimit} ")
            if (kensanRate > 0) sb.append("追加稽古${kensanRate}% ")
            if (cooperateFriendship > 0) sb.append("友情+${cooperateFriendship}% ")
            if (keikoFriendship > 0) sb.append("稽古友情+${keikoFriendship}% ")
            if (failVitalThreshold >= 0) sb.append("体力≥${failVitalThreshold}必成 ")
            if (keikoTrainingEffect > 0) sb.append("稽古效果+${keikoTrainingEffect}% ")
            if (campExtraPerson > 0) sb.append("合宿+${campExtraPerson}人 ")
            return sb.toString().trim().ifEmpty { "—" }
        }
    }

    fun actEffect(level: Int): ActEffect = actEffects[(level - 1).coerceIn(0, actEffects.size - 1)]

    fun adviceEffect(adviceId: Int, level: Int, fusionOrigin: Int): AdviceEffect {
        val out = AdviceEffect()
        val def = advices[adviceId] ?: return out
        val lv = level.coerceIn(1, def.levels.size)
        val row = def.levels[lv - 1]
        when (def.kind) {
            "friendship" -> {
                out.relationshipGain = row.optInt("gauge", 0)
                out.keikoMainBonus += row.optInt("keiko_main_bonus", 0)
            }
            "deyilv" -> out.deyilv += row.optInt("deyilv", 0)
            "hint" -> out.hintRate += row.optInt("hint_rate", 0)
            "assist" -> {
                out.trainingEffect += row.optInt("training_effect", 0)
                out.supportAssist = out.supportAssist || row.optBoolean("support_assist", false)
            }
            "vital" -> out.keikoVitalCostDrop += row.optInt("keiko_vital_cost_drop", 0)
            "special" -> {
                out.mainGain += row.optInt("main_gain", 0)
                out.statusLimit += row.optInt("status_limit", 0)
            }
            "kensan" -> out.kensanRate += row.optInt("rate", 0)
            "cooperate" -> out.cooperateFriendship += row.optInt("friendship", 0)
            "unyielding" -> {
                out.failVitalThreshold = row.optInt("fail_vital_threshold", 0)
                out.keikoTrainingEffect += row.optInt("keiko_training_effect", 0)
            }
            "dual" -> {
                out.subGain += row.optInt("sub_gain", 0)
                out.keikoTrainingEffect += row.optInt("keiko_training_effect", 0)
            }
        }
        if (fusionOrigin in 101..501) {
            val f = fusion[fusionOrigin]
            if (f != null) {
                out.keikoMainBonus += f.keikoMainBonus
                out.campExtraPerson += f.campExtraPerson
                out.deyilv += f.deyilv
                out.keikoFriendship += f.keikoFriendship
                out.hintRate += f.hintRate
                out.trainingEffect += f.trainingEffect
                out.supportAssist = out.supportAssist || f.supportAssist
                out.keikoVitalCostDrop += f.keikoVitalCostDrop
            }
        }
        return out
    }

    companion object {
        fun load(context: Context, assetPath: String = "game/scenario15.json"): Scenario15Data {
            val text = context.assets.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
            return parse(JSONObject(text))
        }

        fun parse(root: JSONObject): Scenario15Data {
            val limits = root.optJSONObject("limits")
            val statsCap = limits?.optJSONArray("five_status_limit_base")?.toIntArray() ?: intArrayOf(3200, 2500, 2400, 2200, 2400)
            val actsJa = root.getJSONArray("acts")
            val acts = Array(actsJa.length()) { i ->
                val o = actsJa.getJSONObject(i)
                ActDef(o.getInt("actType"), o.getInt("commandId"), o.getInt("train"), o.getString("name"), o.getString("trainName"), o.optInt("npcCharaId", 0))
            }
            val training = root.getJSONObject("training")
            val normal = parse3d(training.getJSONArray("normal"))
            val keiko = training.getJSONObject("keiko")
            val keikoJunior = parse2d(keiko.getJSONArray("junior"))
            val keikoClassic = parse2d(keiko.getJSONArray("classic"))
            val failO = root.optJSONObject("failureThresholds")
            val normalFail = failO?.optJSONArray("normal")?.let { parse2d(it) } ?: Array(5) { IntArray(5) { 520 } }
            val keikoFail = failO?.optJSONArray("keiko")?.let { parse2d(it) } ?: Array(5) { IntArray(10) { 520 } }

            val actEffJa = root.getJSONArray("actEffects")
            val actEffects = Array(actEffJa.length()) { i ->
                val o = actEffJa.getJSONObject(i)
                ActEffect(
                    o.getInt("level"), o.optInt("all_status_bonus", 0), o.optInt("friendship", 0),
                    o.optInt("sp_training", 0), o.optBoolean("hint_event", false), o.optBoolean("all_hint", false),
                    o.optInt("sp_limit", 0), o.optInt("status_limit", 0),
                )
            }

            val advices = LinkedHashMap<Int, AdviceDef>()
            val advJa = root.getJSONArray("advices")
            for (i in 0 until advJa.length()) {
                val o = advJa.getJSONObject(i)
                val eff = o.getJSONObject("effect")
                val levelsJa = eff.getJSONArray("levels")
                val levels = Array(levelsJa.length()) { levelsJa.getJSONObject(it) }
                advices[o.getInt("id")] = AdviceDef(o.getInt("id"), o.optString("name"), o.optInt("fusionType", o.optInt("fusion_type", 0)), o.optInt("addScheduleType", o.optInt("add_schedule_type", 0)), eff.getString("kind"), levels)
            }

            val fusion = HashMap<Int, FusionDef>()
            val fusionJa = root.getJSONArray("fusion")
            for (i in 0 until fusionJa.length()) {
                val o = fusionJa.getJSONObject(i)
                val eff = o.getJSONObject("effect")
                fusion[o.getInt("advice_id")] = FusionDef(
                    o.getInt("advice_id"), eff.getString("kind"),
                    eff.optInt("keiko_main_bonus", 0), eff.optInt("camp_extra_person", 0),
                    eff.optInt("deyilv", 0), eff.optInt("keiko_friendship", 0),
                    eff.optInt("hint_rate", 0), eff.optInt("hint_level", 0),
                    eff.optInt("training_effect", 0), eff.optBoolean("support_assist", false),
                    eff.optInt("keiko_vital_cost_drop", 0),
                )
            }

            val cps = ArrayList<CheckPointPermanent>()
            root.getJSONArray("checkPoints").forEachObj { o ->
                cps.add(CheckPointPermanent(o.getInt("schedule"), o.getString("result"), o.optInt("friendship", 0), o.optInt("deyilv", 0), o.optInt("hint_rate", 0), o.optInt("race_bonus", 0)))
            }
            val rewards = ArrayList<Reward>()
            root.getJSONArray("checkPointRewards").forEachObj { o ->
                rewards.add(Reward(o.getInt("schedule"), o.getString("result"), o.optInt("status", 0), o.optInt("skill_pt", 0), o.optInt("vital", 0), o.optInt("motivation", 0), o.optInt("training_level_up", 0)))
            }
            val endRewards = ArrayList<Reward>()
            root.getJSONArray("careerEndRewards").forEachObj { o ->
                endRewards.add(Reward(0, o.getString("result"), o.optInt("status", 0), o.optInt("skill_pt", 0), o.optInt("vital", 0), o.optInt("motivation", 0), o.optInt("training_level_up", 0)))
            }
            val finalsO = root.getJSONObject("finalsAct")
            val finals = FinalsAct(finalsO.optInt("vital", 30), finalsO.optInt("motivation", 1), finalsO.optInt("fail_rate_drop", 100), finalsO.optInt("extra_member", 1))

            val schedule = ArrayList<CheckPointSchedule>()
            root.getJSONArray("schedule").forEachObj { o ->
                schedule.add(CheckPointSchedule(o.getInt("turn"), o.getInt("need_act_num"), o.getInt("need_act_level")))
            }
            val adviceWindows = HashSet<Int>()
            root.getJSONArray("adviceWindows1Based").forEachInt { adviceWindows.add(it) }
            val campWindows = ArrayList<IntRange>()
            root.getJSONArray("campWindows1Based").forEachArr { a -> campWindows.add(a.getInt(0)..a.getInt(1)) }
            val campLevelUp = HashSet<Int>()
            root.getJSONArray("campLevelUpTurns1Based").forEachInt { campLevelUp.add(it) }
            val ura = root.getJSONArray("uraFinalsTurns1Based")
            val uraRange = ura.getInt(0)..ura.getInt(1)
            val startTurn = root.optInt("careerStartTurn1Based", 3)

            val rulesO = root.getJSONObject("rules")
            val rules = Rules(
                rulesO.optInt("train_level_up_count", 4),
                rulesO.optInt("normal_train_level_max", 5),
                rulesO.optInt("act_level_max", 6),
                rulesO.optInt("act_level_max_with_friend", 10),
                rulesO.optInt("training_upper_cap", 100),
            )
            val turns = ArrayList<TurnInfo>()
            root.getJSONArray("turns").forEachObj { o ->
                turns.add(TurnInfo(o.getInt("turn"), o.getInt("year"), o.getInt("month"), o.getInt("half"), o.optInt("unique_command", 0), o.optInt("training_set_id", 1)))
            }
            val limitCap = limits?.optJSONArray("five_status_limit_upper")?.toIntArray()?.maxOrNull() ?: 2500
            return Scenario15Data(
                scenarioId = root.optInt("scenarioId", 15),
                name = root.optString("name", "朋、史解き　―午式駿大祭―"),
                masterSha256 = root.optString("masterSha256", ""),
                statsCap = statsCap,
                acts = acts,
                normal = normal,
                keikoJunior = keikoJunior,
                keikoClassic = keikoClassic,
                normalFailThresholds = normalFail,
                keikoFailThresholds = keikoFail,
                actEffects = actEffects,
                advices = advices,
                fusion = fusion,
                checkPoints = cps,
                checkPointRewards = rewards,
                careerEndRewards = endRewards,
                finalsAct = finals,
                schedule = schedule,
                adviceWindows = adviceWindows,
                campWindows = campWindows,
                campLevelUpTurns = campLevelUp,
                uraTurns = uraRange,
                careerStartTurn = startTurn,
                rules = rules,
                turns = turns.toTypedArray(),
                actLevelCap = rules.actLevelMaxWithFriend,
                baseGaugeMax = rulesO.optInt("act_gauge_max", 5),
                upperCap = rules.trainingUpperCap,
                assistSupportCount = rulesO.optJSONObject("assist_support")?.optInt("count", 3) ?: 3,
                assistSupportEffect = rulesO.optJSONObject("assist_support")?.optInt("effect", 5) ?: 5,
            )
        }

        private fun parse3d(a: JSONArray): Array<Array<IntArray>> = Array(a.length()) { i ->
            val row = a.getJSONArray(i)
            Array(row.length()) { j -> row.getJSONArray(j).toIntArray() }
        }

        private fun parse2d(a: JSONArray): Array<IntArray> = Array(a.length()) { i -> a.getJSONArray(i).toIntArray() }

        private fun JSONArray.toIntArray(): IntArray = IntArray(length()) { getInt(it) }

        private inline fun JSONArray.forEachObj(block: (JSONObject) -> Unit) {
            for (i in 0 until length()) block(getJSONObject(i))
        }

        private inline fun JSONArray.forEachInt(block: (Int) -> Unit) {
            for (i in 0 until length()) block(getInt(i))
        }

        private inline fun JSONArray.forEachArr(block: (JSONArray) -> Unit) {
            for (i in 0 until length()) block(getJSONArray(i))
        }
    }
}