package cn.uma.bridge.game

import java.util.Locale
import java.util.Random
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 剧本 15「朋、史解き ―午式駿大祭―」机制引擎（纯 Kotlin，无 Android 依赖）。
 *
 * 已实装（按日服 2.33.5 master.mdb / single_mode_15_* 与官方机制资料）：
 *  - 78 回合时间轴：T1–T2 引导跳过，从 T3 开始；第 1/2/3 年 4 月～第 4 年 1 月
 *  - 5 演目：流鏑馬(速)/神旗争奪戦(耐)/納舞(力)/大曳神輿(根)/飛駆(智)，演目 Lv 1..10、演目槽 0..5
 *  - 演目槽：普通训练成功 → 对应演目 +1；休息/外出 → 最低演目 +1；目标比赛 → 最低演目 +4（逐次分摊）
 *  - 演目稽古：槽满 5 / 合宿 / URA 决赛时可用；成功 Lv+1 并清槽（合宿不升不清）；失败无收益
 *  - 训练两层公式：下层基础值 + 上层剧本乘区（友情/训练效果/主获得/副获得/SP训练/演目全属性+10/上限裁切）
 *  - 教诲 101–501 与转成 601–1001，5 槽可改派；教诲等级=绑定演目 Lv；转成固定效果（101→601 等默认预设）
 *  - 进度发表会 T24 / T48 / T68：5 演目达 3 / 5 / 6 为大成功，否则成功；发放五维/SP/训练 Lv/永久加成
 *  - 合宿 T13–16 / T37–40 / T61–64：全训练位转演目稽古，不升 Lv/不清槽；T16 / T40 / T64 结束全演目 Lv+1
 *  - URA 决赛 T73–78：全演目稽古，成功照常升 Lv/清槽；演出效果 体力+30/干劲+1/失败率-100%
 *  - 育成终了：三场全大成功 → 大成功奖励，否则成功奖励
 *
 * 简化说明（无支援卡编组/分布模型）：每个训练位按 1 名演目担当参与计算；演目稽古期间视作友情训练；
 * 编成视作 5 种类型齐全（sp_training / sp_limit / status_limit 生效）；目标比赛不模拟具体赛事，只发
 * 放 +4 最低演目槽与基础 SP/粉丝；休息/外出按固定值回复；无自选比赛/友人外出/疾病。
 */
class Scenario15Engine(
    val data: Scenario15Data,
    seed: Long = 20261217L,
    val traineeName: String = "スペシャルウィーク",
    val deckLabel: String = "默认全解锁 6 张",
) {
    val seed: Long = seed
    private val rng = Random(seed)

    class ActState(var level: Int = 1, var gauge: Int = 0, var boundSlot: Int = 0)

    data class TrainingPreview(
        val actIndex: Int,
        val keiko: Boolean,
        val label: String,
        val gains: IntArray,
        val spGain: Int,
        val hpDelta: Int,
        val failRate: Float,
        val advice: Scenario15Data.AdviceEffect,
        val adviceId: Int,
        val adviceOrigin: Int,
        val note: String,
    )

    var turn: Int = data.careerStartTurn
        private set
    var finished: Boolean = false
        private set
    var stats: IntArray = intArrayOf(120, 120, 120, 120, 120)
        private set
    val maxHp = 100
    var hp: Int = 100
        private set
    var motivation: Int = 3 // 1 絶不調 .. 5 絶好調
        private set
    var skillPt: Int = 120
        private set
    var fans: Int = 0
        private set
    var normalSuccessCount: Int = 0
        private set
    var trainLevelBonus: Int = 0
        private set
    var assistSupportLeft: Int = 0
        private set
    var forceSuccess: Boolean = false
    /** 生病/不擅长训练（大失败 flag）：失败率 +2%，文档见 SCENARIO15_MECHANICS.md；暂未有治病/事件恢复路径 */
    var badTrainer: Boolean = false
        private set
    /** 良训练员：失败率 -2%（事件选项可给；当前无事件系统，保留字段与公式） */
    var goodTrainer: Boolean = false
        private set

    // 永久骏大祭加成（发表会累计）
    var permFriendship: Int = 0
        private set
    var permDeyilv: Int = 20 // schedule 0 基线得意率 +20
        private set
    var permHintRate: Int = 0
        private set
    var permRaceBonus: Int = 0
        private set

    val acts: Array<ActState> = Array(5) { ActState(1, 0, it) }
    private val slotAdviceId = intArrayOf(101, 201, 301, 401, 501)
    private val slotFusionOrigin = intArrayOf(0, 0, 0, 0, 0)
    var fusionStage: Int = 0
        private set
    private val checkPointResults = IntArray(3) { -1 } // -1 未到, 0 成功, 1 大成功

    private val logLines = ArrayDeque<String>()

    init {
        log("剧本 15「${data.name}」启动：担当 $traineeName｜支援卡 $deckLabel｜种子 $seed")
        log("日服 2.33.5 master，从 T${data.careerStartTurn} 开始（T1–T2 序盘引导跳过）；随机数用种子 PRNG（java.util.Random）")
        log("教诲传授：5 个基础教诲 101–501 已分配（默认 101→速 201→耐 301→力 401→根 501→智）")
        log("基线：得意率 +20；演目 Lv 上限 ${data.actLevelCap}（含友人卡吾妻）；进度发表会 T24/T48/T68")
    }

    fun isAllGreat(): Boolean = checkPointResults.all { it == 1 }

    fun checkPointStates(): List<Int> = checkPointResults.toList()

    fun logs(): List<String> = logLines.toList()

    fun log(msg: String) {
        logLines.addLast(msg)
        while (logLines.size > 120) logLines.removeFirst()
    }

    fun turnInfo(): Scenario15Data.TurnInfo = data.turns.getOrElse(turn - 1) { data.turns.last() }

    fun isCampTurn(): Boolean = data.campWindows.any { turn in it }

    fun isUraTurn(): Boolean = turn in data.uraTurns

    fun isCheckPointTurn(): Boolean = data.schedule.any { it.turn == turn }

    fun isAdviceWindow(): Boolean = turn in data.adviceWindows

    fun phaseLabel(): String = when {
        isCampTurn() -> "骏大祭合宿"
        isUraTurn() -> "URA 决赛"
        isCheckPointTurn() -> "进度发表会日"
        else -> "通常"
    }

    fun trainingLevel(): Int = min(5, normalSuccessCount / data.rules.trainLevelUpCount + 1 + trainLevelBonus)

    fun statName(i: Int): String = listOf("速度", "耐力", "力量", "根性", "智力")[i]

    fun motivationName(): String = listOf("绝不调", "不调", "普通", "好调", "绝好调")[motivation - 1]

    fun adviceName(adviceId: Int): String = data.advices[adviceId]?.name ?: adviceId.toString()

    fun actIsKeiko(i: Int): Boolean = isCampTurn() || isUraTurn() || acts[i].gauge >= data.baseGaugeMax

    fun adviceForAct(i: Int): Scenario15Data.AdviceEffect {
        val slot = acts[i].boundSlot
        return data.adviceEffect(slotAdviceId[slot], acts[i].level, slotFusionOrigin[slot])
    }

    fun adviceIdForAct(i: Int): Int = slotAdviceId[acts[i].boundSlot]

    fun adviceOriginForAct(i: Int): Int = slotFusionOrigin[acts[i].boundSlot]

    /** 缩短后的日志（UI 用） */
    fun recentLogs(maxLines: Int): List<String> {
        val all = logLines.toList()
        return if (all.size <= maxLines) all else all.subList(all.size - maxLines, all.size)
    }

    fun toggleForceSuccess() {
        forceSuccess = !forceSuccess
        log("演示开关：必定成功 = ${if (forceSuccess) "ON" else "OFF"}")
    }

    /** 改派：轮换该演目绑定的教诲槽（不耗回合） */
    fun cycleAdvice(actIndex: Int) {
        if (finished) return
        val a = acts[actIndex]
        a.boundSlot = (a.boundSlot + 1) % 5
        log("改派：${data.acts[actIndex].name} ← ${adviceName(slotAdviceId[a.boundSlot])}（Lv${a.level}）")
    }

    fun preview(actIndex: Int): TrainingPreview {
        val def = data.acts[actIndex]
        val act = acts[actIndex]
        val keiko = actIsKeiko(actIndex)
        val baseRow: IntArray = if (keiko) {
            if (turn >= 25) data.keikoClassic[actIndex] else data.keikoJunior[actIndex]
        } else {
            val lv = trainingLevel().coerceIn(1, data.normal[actIndex].size)
            data.normal[actIndex][lv - 1]
        }
        val advice = adviceForAct(actIndex)
        val actEff = if (keiko) data.actEffect(act.level) else null

        // 无实际编组：演目稽古视作友情训练（演出担当参与），普通训练不触发友情
        val friendTraining = keiko
        var friendshipPct = 0
        if (friendTraining) {
            friendshipPct += permFriendship
            friendshipPct += advice.cooperateFriendship
            if (actEff != null) {
                friendshipPct += actEff.friendship
                friendshipPct += advice.keikoFriendship
            }
        }
        var trainEffect = 0
        if (!friendTraining) trainEffect += advice.trainingEffect
        if (assistSupportLeft > 0) trainEffect += data.assistSupportEffect
        if (keiko) trainEffect += advice.keikoTrainingEffect

        var mainPct = advice.mainGain
        if (keiko) mainPct += advice.keikoMainBonus
        val subPct = advice.subGain
        var statusCap = data.upperCap + advice.statusLimit
        if (keiko && actEff != null) statusCap += actEff.statusLimit
        var spTraining = 0
        var spCap = data.upperCap
        if (keiko && actEff != null) {
            spTraining = actEff.spTraining
            spCap += actEff.spLimit
        }
        val flat = if (keiko && actEff != null) actEff.allStatusBonus else 0

        val gains = IntArray(5)
        for (axis in 0 until 5) {
            val base = baseRow[axis].coerceAtMost(data.upperCap)
            if (base <= 0) {
                gains[axis] = flat.coerceIn(0, statusCap)
                continue
            }
            val rate1 = if (axis == actIndex) 100 + trainEffect else 100 + trainEffect + subPct
            val rate2 = if (axis == actIndex) 100 + mainPct else 100
            val real = base.toLong() * (100 + friendshipPct) * rate1 * rate2 / 1_000_000L
            val upper = (real - base + flat).coerceIn(0L, statusCap.toLong()).toInt()
            gains[axis] = base + upper
        }

        var spGain = 0
        val spBase = baseRow[5].coerceAtMost(data.upperCap)
        if (spBase > 0) {
            val real = spBase.toLong() * (100 + friendshipPct) * (100 + trainEffect + spTraining) / 10_000L
            val upper = (real - spBase).coerceIn(0L, spCap.toLong()).toInt()
            spGain = spBase + upper
        }

        var hpDelta = baseRow[6]
        if (keiko && hpDelta < 0) {
            val drop = advice.keikoVitalCostDrop.coerceIn(0, 100)
            hpDelta = -((-hpDelta) * (100 - drop) / 100)
        }
        if (isUraTurn() && keiko) hpDelta += data.finalsAct.vital

        // 社区拟合失败率公式（umaai-next/umasim calc_training_failure_rate，源码自述粗略拟合；非官方公式）：
        // x0 = single_mode_training.failure_rate / 10（按演目顺序 速度101/耐力105/力量102/根性103/智力106 与当前等级）
        // base = (!(体力 < x0)) ? 0 : clamp((100 - 体力) * (x0 - 体力) / 40, 0, 99)
        // final = base * (100 - scenarioDrop) / 100 + 良/恶训练员 ±2；URA 本番 / 不屈阈值 令 drop=100；编成支援卡 fail_rate_drop 数据已入目录但参与分布未建模=0
        val failRate: Float = if (forceSuccess) 0f else {
            val drop = when {
                isUraTurn() && keiko -> data.finalsAct.failRateDrop
                advice.failVitalThreshold >= 0 && hp >= advice.failVitalThreshold -> 100
                else -> 0
            }
            if (drop >= 100) 0f else {
                val levelIdx = ((if (keiko) act.level else trainingLevel()).coerceIn(1, 10)) - 1
                val row = if (keiko) data.keikoFailThresholds.getOrNull(actIndex) else data.normalFailThresholds.getOrNull(actIndex)
                val x0 = (row?.getOrNull(levelIdx) ?: 520) / 10f
                val base = (if (hp < x0) (100f - hp) * (x0 - hp) / 40f else 0f).coerceIn(0f, 99f)
                val bias = if (goodTrainer) -2f else if (badTrainer) 2f else 0f
                // 社区拟合式：base × 卡面失败率下降 × 剧本失败率下降 + 良/恶训练员 ±2，夹 0..100
                (base * (100 - drop) / 100f + bias).coerceIn(0f, 100f)
            }
        }
        val label = when {
            isCampTurn() -> "合宿·演目稽古"
            isUraTurn() -> "本番·演目稽古"
            keiko -> "演目稽古"
            else -> "通常训练"
        }
        val note = when {
            isCampTurn() -> "合宿中不升 Lv、不清槽；T${nextCampLevelUpTurn()} 结束全演目 Lv+1"
            isUraTurn() -> "本番演出：体力+${data.finalsAct.vital} 干劲+${data.finalsAct.motivation} 失败率-${data.finalsAct.failRateDrop}%"
            keiko -> "槽满：成功 Lv+1 并清槽"
            else -> "成功：对应演目槽 +1；普通成功计数 ${normalSuccessCount}→${normalSuccessCount + 1}"
        }
        val slot = acts[actIndex].boundSlot
        return TrainingPreview(actIndex, keiko, label, gains, spGain, hpDelta, failRate, advice, slotAdviceId[slot], slotFusionOrigin[slot], note)
    }

    private fun nextCampLevelUpTurn(): Int = data.campLevelUpTurns.firstOrNull { it >= turn } ?: turn

    fun train(actIndex: Int): Boolean {
        if (finished) return false
        val p = preview(actIndex)
        val roll: Float? = if (p.failRate > 0f) rng.nextInt(10000) / 100f else null
        val failed = roll != null && roll < p.failRate
        val rateText = String.format(Locale.US, "失败%.1f%% 成功%.1f%%", p.failRate, 100f - p.failRate)
        val rollText = roll?.let { String.format(Locale.US, "骰子%.2f", it) } ?: "必成/免检"
        if (failed) {
            // 二次判定：同失败率再掷一次，仍失败 → 大失败（training_fail_low，置生病/不擅长）
            val roll2 = rng.nextInt(10000) / 100f
            val bigFail = roll2 < p.failRate
            val roll2Text = String.format(Locale.US, "二骰%.2f", roll2)
            if (bigFail) {
                badTrainer = true
                goodTrainer = false
            }
            hp = (hp - 5).coerceAtLeast(0)
            motivation = (motivation - 1).coerceAtLeast(1)
            if (bigFail) {
                log("T$turn ${data.acts[actIndex].name} ${p.label}大失败（$rateText，$rollText，$roll2Text < 失败率）：training_fail_low → 生病/不擅长（后续失败率+2%）；体力-5 干劲-1；演目槽/等级不变")
            } else {
                log("T$turn ${data.acts[actIndex].name} ${p.label}失败（$rateText，$rollText，$roll2Text ≥ 失败率）：training_fail；体力-5 干劲-1；演目槽/等级不变")
            }
            advanceTurn()
            return false
        }

        val gainedParts = ArrayList<String>()
        for (axis in 0 until 5) {
            val room = (data.statsCap[axis] - stats[axis]).coerceAtLeast(0)
            val add = min(p.gains[axis], room)
            if (add > 0) {
                stats[axis] += add
                gainedParts.add("${statName(axis)}+$add")
            }
        }
        val spRoom = 99999 - skillPt
        val spAdd = min(p.spGain, spRoom)
        skillPt += spAdd
        if (spAdd > 0) gainedParts.add("SP+$spAdd")
        val oldHp = hp
        hp = (hp + p.hpDelta).coerceIn(0, maxHp)
        if (isUraTurn() && p.keiko) {
            motivation = (motivation + data.finalsAct.motivation).coerceAtMost(5)
        }
        val gainText = if (gainedParts.isEmpty()) "无属性增长" else gainedParts.joinToString(" ")
        val hpText = if (hp - oldHp >= 0) "体力+${hp - oldHp}" else "体力${hp - oldHp}"

        val act = acts[actIndex]
        if (p.keiko) {
            if (!isCampTurn()) {
                val beforeLv = act.level
                act.level = min(data.actLevelCap, act.level + 1)
                act.gauge = 0
                log("T$turn ${data.acts[actIndex].name} ${p.label}成功（$rateText，$rollText）：$gainText $hpText；演目 Lv $beforeLv→${act.level}，槽清零")
            } else {
                log("T$turn ${data.acts[actIndex].name} ${p.label}成功（$rateText，$rollText）：$gainText $hpText；合宿中不升 Lv、不清槽")
            }
            if (p.advice.supportAssist) {
                assistSupportLeft = data.assistSupportCount
                log("　助力の支え：剩余 ${assistSupportLeft} 次训练效果 +${data.assistSupportEffect}%")
            } else if (assistSupportLeft > 0) {
                assistSupportLeft--
                log("　助力の支え生效：剩余次数 $assistSupportLeft")
            }
            if (p.advice.kensanRate > 0 && rng.nextInt(100) < p.advice.kensanRate) {
                hp = (hp - 5).coerceAtLeast(0)
                skillPt += 20
                log("　追加の稽古触发（${p.advice.kensanRate}%）：SP+20 体力-5")
            }
        } else {
            normalSuccessCount++
            gainGauge(actIndex, 1)
            log("T$turn ${data.acts[actIndex].name} 通常训练成功（$rateText，$rollText）：$gainText $hpText；${data.acts[actIndex].name}槽 +1")
            if (p.advice.kensanRate > 0 && rng.nextInt(100) < p.advice.kensanRate) {
                hp = (hp - 5).coerceAtLeast(0)
                skillPt += 20
                log("　追加の稽古触发（${p.advice.kensanRate}%）：SP+20 体力-5")
            }
            if (assistSupportLeft > 0) assistSupportLeft--
        }
        advanceTurn()
        return true
    }

    fun rest() {
        if (finished) return
        hp = min(maxHp, hp + 20)
        val target = gainLowest(1)
        log("T$turn 休息：体力+20；${data.acts[target].name}槽 +1（最低演目分配）")
        advanceTurn()
    }

    fun outing() {
        if (finished) return
        hp = min(maxHp, hp + 10)
        motivation = min(5, motivation + 1)
        val target = gainLowest(1)
        log("T$turn 外出：体力+10 干劲+1；${data.acts[target].name}槽 +1（最低演目分配）")
        advanceTurn()
    }

    fun race(): Boolean {
        if (finished) return false
        if (isCampTurn() || isUraTurn()) {
            log("T$turn 当前为${phaseLabel()}，不可自选比赛（未消耗回合）")
            return false
        }
        skillPt += 15
        fans += 5000
        val before = IntArray(5) { acts[it].gauge }
        gainLowest(4)
        val diff = (0 until 5).filter { acts[it].gauge != before[it] }.joinToString(",") { "${data.acts[it].name}+${acts[it].gauge - before[it]}" }
        log("T$turn 目标比赛：粉丝+5000 SP+15；演目槽逐次分摊：${diff.ifEmpty { "全部已满" }}")
        advanceTurn()
        return true
    }

    private fun gainGauge(index: Int, amount: Int): Int {
        val before = acts[index].gauge
        acts[index].gauge = (acts[index].gauge + amount).coerceAtMost(data.baseGaugeMax)
        return acts[index].gauge - before
    }

    /** 通用落点：演目 Lv 最低 → 当前槽最低 → 起始下标最低（速→耐→力→根→智）；满槽跳过。返回最后落点下标 */
    private fun gainLowest(count: Int): Int {
        var last = -1
        repeat(count) {
            var best = -1
            for (i in 0 until 5) {
                if (acts[i].gauge >= data.baseGaugeMax) continue
                if (best < 0) {
                    best = i
                } else {
                    val a = acts[i]; val b = acts[best]
                    if (a.level < b.level || (a.level == b.level && a.gauge < b.gauge)) best = i
                }
            }
            if (best < 0) return last
            acts[best].gauge++
            last = best
        }
        return last
    }

    private fun advanceTurn() {
        if (finished) return
        endTurnSettlement()
        if (turn >= 78) {
            finishCareer()
            return
        }
        turn++
        val info = turnInfo()
        val marks = ArrayList<String>()
        if (isAdviceWindow()) marks.add("教诲调整窗口")
        if (turn in data.campWindows.map { it.first }) marks.add("驹大祭合宿开始（全位演目稽古）")
        if (isCheckPointTurn()) marks.add("进度发表会/午式驹大祭演出")
        if (turn == 73) marks.add("URA 决赛开始（全位演目稽古·本番演出生效）")
        val suffix = if (marks.isEmpty()) "" else "｜" + marks.joinToString(" / ")
        log("—— 进入 T$turn（第${info.year}年 ${info.month}月${if (info.half == 1) "前半" else "后半"}）${suffix}")
    }

    private fun endTurnSettlement() {
        // 1) 合宿结束：全演目 Lv+1（T16 / T40 / T64）
        if (turn in data.campLevelUpTurns) {
            val before = IntArray(5) { acts[it].level }
            for (i in 0 until 5) acts[i].level = min(data.actLevelCap, acts[i].level + 1)
            log("T$turn 合宿结束：全演目 Lv+1 → ${(0 until 5).joinToString(" ") { "${data.acts[it].name}Lv${before[it]}→${acts[it].level}" }}")
        }

        // 2) 进度发表会 / 午式驹大祭演出（T24 / T48 / T68）
        val schedIdx = data.schedule.indexOfFirst { it.turn == turn }
        if (schedIdx >= 0) {
            val sched = data.schedule[schedIdx]
            val reached = (0 until 5).count { acts[it].level >= sched.needActLevel }
            val great = reached >= sched.needActNum
            checkPointResults[schedIdx] = if (great) 1 else 0
            val resultKey = if (great) "great_success" else "success"
            val cn = if (great) "大成功" else "成功"
            log("T$turn 第${schedIdx + 1}回发表会：${reached}/5 演目达 Lv${sched.needActLevel} → $cn")

            val reward = data.checkPointRewards.firstOrNull { it.schedule == schedIdx + 1 && it.result == resultKey }
            if (reward != null) {
                for (axis in 0 until 5) stats[axis] = min(data.statsCap[axis], stats[axis] + reward.status)
                skillPt += reward.skillPt
                hp = min(maxHp, hp + reward.vital)
                motivation = min(5, motivation + reward.motivation)
                if (reward.trainingLevelUp > 0) trainLevelBonus += reward.trainingLevelUp
                log("　奖励：五维+${reward.status} SP+${reward.skillPt} 体力+${reward.vital} 干劲+${reward.motivation} 训练Lv+${reward.trainingLevelUp}")
            }
            val perm = data.checkPoints.firstOrNull { it.schedule == schedIdx + 1 && it.result == resultKey }
            if (perm != null) {
                permFriendship += perm.friendship
                permDeyilv += perm.deyilv
                permHintRate += perm.hintRate
                permRaceBonus += perm.raceBonus
                log("　永久加成：友情+${perm.friendship}% 得意率+${perm.deyilv} 灵感+${perm.hintRate}% 赛后+${perm.raceBonus}%")
            }
        }

        // 3) 教诲转成（默认预设：T24 101→601 / 201→701；T48 301→901 / 401→1001 / 501→801）
        if (turn == 24) {
            slotAdviceId[0] = 601; slotFusionOrigin[0] = 101
            slotAdviceId[1] = 701; slotFusionOrigin[1] = 201
            fusionStage = 1
            log("T$turn 教诲转成①：101 絆→601 特化；201 得意率→701 研鑽（可点演目【改派】调整绑位）")
        } else if (turn == 48) {
            slotAdviceId[2] = 901; slotFusionOrigin[2] = 301
            slotAdviceId[3] = 1001; slotFusionOrigin[3] = 401
            slotAdviceId[4] = 801; slotFusionOrigin[4] = 501
            fusionStage = 2
            log("T$turn 教诲转成②：301 ヒント→901 不屈；401 助力→1001 両道；501 体力→801 協力（可点演目【改派】调整绑位）")
        }
    }

    private fun finishCareer() {
        val allGreat = checkPointResults.all { it == 1 }
        val resultKey = if (allGreat) "great_success" else "success"
        val reward = data.careerEndRewards.firstOrNull { it.result == resultKey }
        if (reward != null) {
            for (axis in 0 until 5) stats[axis] = min(data.statsCap[axis], stats[axis] + reward.status)
            skillPt += reward.skillPt
            hp = min(maxHp, hp + reward.vital)
            motivation = min(5, motivation + reward.motivation)
        }
        finished = true
        val cn = if (allGreat) "大成功" else "成功"
        log("T78 育成结束（三场发表会结果 ${checkPointResults.joinToString("/") { if (it == 1) "大" else if (it == 0) "成" else "未" }}）→ 终局评价：$cn")
        if (reward != null) log("　终局奖励：五维+${reward.status} SP+${reward.skillPt} 干劲+${reward.motivation}")
    }
}