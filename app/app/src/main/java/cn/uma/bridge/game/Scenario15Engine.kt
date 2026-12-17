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
 * 支援卡（v0.27）：全部 572 张按日服 2.33.5 master 满破 Lv50 面板 + 固有接入；普通卡同轴训练位参与，
 * 友人/团队卡全训练位参与；演目稽古视作友情训练。仍简化：无位置溢出/得意率随机分布模型；
 * 目标比赛不模拟具体赛事，只发放 +4 最低演目槽与基础 SP/粉丝；休息/外出按固定值回复。
 */
class Scenario15Engine(
    val data: Scenario15Data,
    seed: Long = 20261217L,
    val traineeName: String = "スペシャルウィーク",
    val deckLabel: String = "默认全解锁 6 张",
    val deckEffects: List<SupportEffect> = emptyList(),
    val skillCatalog: List<SkillItem> = emptyList(),
) {
    val seed: Long = seed
    private val skillById: Map<Int, SkillItem> = skillCatalog.associateBy { it.id }
    private val learnedSkillIds = LinkedHashSet<Int>()
    fun learnedSkillIds(): List<Int> = learnedSkillIds.toList()
    fun learnedSkills(): List<SkillItem> = learnedSkillIds.mapNotNull { skillById[it] }
    fun isSkillLearned(id: Int): Boolean = learnedSkillIds.contains(id)
    fun learnedSkillCount(kind: Int): Int = learnedSkillIds.count { skillById[it]?.kind == kind }
    /** 消耗 SP 习得一个技能；返回是否成功。不消耗回合。 */
    fun learnSkill(id: Int): Boolean {
        if (finished) return false
        val sk = skillById[id] ?: return false
        if (learnedSkillIds.contains(id)) return false
        if (skillPt < sk.cost) return false
        skillPt -= sk.cost
        learnedSkillIds.add(id)
        log("T$turn 技能習得：${sk.name}（SP-${sk.cost}，剩余 SP $skillPt）")
        return true
    }
    private val rng = Random(seed)

    class ActState(var level: Int = 1, var gauge: Int = 0, var boundSlot: Int = 0)

    /** 编成支援卡局内状态：bond 为羁绊（满破面板初始羁绊 + 训练成长），friendTrainCount 用于 106 型固有 */
    class DeckCard(val eff: SupportEffect, var bond: Int, var friendTrainCount: Int = 0)

    private val deck: List<DeckCard> = run {
        val extra = deckEffects.filter { it.uniqueType == 115 }.sumOf { it.uniqueParam.getOrElse(1) { 0 } }
        deckEffects.map { DeckCard(it, (it.initialJiBan + extra).coerceIn(0, 100)) }
    }

    private fun combinePct(a: Float, b: Float): Float =
        (100f - (100f - a) * (100f - b) / 100f).coerceIn(0f, 100f)

    private fun buildInitialStats(): IntArray {
        val st = intArrayOf(120, 120, 120, 120, 120)
        for (e in deckEffects) for (i in 0 until 5) st[i] += e.initialBonus.getOrElse(i) { 0 }
        for (e in deckEffects) if (e.uniqueType == 105) {
            val p = e.uniqueParam
            val perType = p.getOrElse(0) { 0 }
            val perFriend = p.getOrElse(1) { 0 }
            val present = BooleanArray(5)
            for (d in deckEffects) if (d.kind == 1 && d.axis in 0..4) present[d.axis] = true
            for (i in 0 until 5) if (present[i]) st[i] += perType
            val fc = deckEffects.count { it.kind >= 2 }
            if (fc > 0) for (i in 0 until 5) st[i] += perFriend * fc
        }
        for (i in 0 until 5) st[i] = st[i].coerceAtMost((data.statsCap.getOrNull(i) ?: 1800).let { if (it > 0) it else 1800 })
        return st
    }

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
    var stats: IntArray = buildInitialStats()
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
        if (deck.isNotEmpty()) {
            val initSum = IntArray(5)
            for (d in deck) for (i in 0 until 5) initSum[i] += d.eff.initialBonus.getOrElse(i) { 0 }
            log("支援卡：${deck.size} 张满破面板已载入（初始羁绊+${deck.firstOrNull()?.bond ?: 0}；固有类型 ${deck.count { it.eff.uniqueType > 0 }} 张；同类型卡参与对应训练位，友人/团队卡视为全位参与）")
        }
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

    private fun participantsFor(actIndex: Int): List<DeckCard> =
        deck.filter { it.eff.kind >= 2 || it.eff.axis == actIndex }

    fun preview(actIndex: Int): TrainingPreview {
        val def = data.acts[actIndex]
        val act = acts[actIndex]
        val keiko = actIsKeiko(actIndex)
        val friendTraining = keiko // 本引擎简化：演目稽古视作友情训练
        val baseRow: IntArray = if (keiko) {
            if (turn >= 25) data.keikoClassic[actIndex] else data.keikoJunior[actIndex]
        } else {
            val lv = trainingLevel().coerceIn(1, data.normal[actIndex].size)
            data.normal[actIndex][lv - 1]
        }
        val advice = adviceForAct(actIndex)
        val actEff = if (keiko) data.actEffect(act.level) else null

        // ---- 支援卡（满破面板 + 固有）----
        val participants = deck.filter { it.eff.kind >= 2 || it.eff.axis == actIndex }
        val kindCount = run {
            val seen = BooleanArray(7)
            for (d in deck) if (d.eff.kind in 0..6) seen[d.eff.kind] = true
            seen.count { it }
        }
        class Buff {
            var youQing = 0f; var ganJing = 0; var xunLian = 0
            var failDrop = 0f; var vitalDrop = 0f; var wizVital = 0
            val bonus = IntArray(6)
        }
        fun applyLine(b: Buff, t: Int, v: Int) {
            when (t) {
                1 -> b.youQing = combinePct(b.youQing, v.toFloat())
                2 -> b.ganJing += v
                in 3..7 -> b.bonus[t - 3] += v
                8 -> b.xunLian += v
                19 -> {}
                27 -> b.failDrop = combinePct(b.failDrop, v.toFloat())
                28 -> b.vitalDrop = combinePct(b.vitalDrop, v.toFloat())
                30 -> b.bonus[5] += v
                31 -> b.wizVital += v
            }
        }
        val total = Buff()
        for (card in participants) {
            val e = card.eff
            val cb = Buff()
            cb.youQing = combinePct(cb.youQing, e.youQing)
            cb.ganJing = e.ganJing
            cb.xunLian = e.xunLian
            cb.failDrop = combinePct(cb.failDrop, e.failRateDrop)
            cb.vitalDrop = combinePct(cb.vitalDrop, e.vitalCostDrop)
            cb.wizVital = e.wizVitalBonus
            for (i in 0 until 6) cb.bonus[i] = e.bonus.getOrElse(i) { 0 }
            val p = e.uniqueParam
            when (e.uniqueType) {
                101 -> if (card.bond >= p.getOrElse(0) { 0 }) {
                    if (p.getOrElse(1) { 0 } > 0) applyLine(cb, p[1], p.getOrElse(2) { 0 })
                    if (p.getOrElse(3) { 0 } > 0) applyLine(cb, p[3], p.getOrElse(4) { 0 })
                }
                102 -> if (card.bond >= p.getOrElse(0) { 0 } && actIndex != e.axis) cb.xunLian += p.getOrElse(1) { 0 }
                103 -> if (kindCount >= p.getOrElse(0) { 0 }) cb.xunLian += p.getOrElse(1) { 0 }
                104 -> if (p.getOrElse(0) { 0 } > 0) cb.xunLian += min(p.getOrElse(1) { 0 }, fans / p[0])
                106 -> {
                    val cnt = min(card.friendTrainCount, p.getOrElse(0) { 0 })
                    val add = cnt * p.getOrElse(2) { 0 }
                    if (add > 0) applyLine(cb, 1, add)
                }
                107 -> {
                    // p=[effect1, 10, 阈值30, 最大15, 最小5]：体力>100→0；≤30→15；30<hp≤100 线性 100→5~30→15
                    val low = p.getOrElse(2) { 30 }; val mx = p.getOrElse(3) { 15 }; val mn = p.getOrElse(4) { 5 }
                    val extra = if (hp > 100) 0 else if (hp <= low) mx else if (hp >= 100) mn else mn + (mx - mn) * (100 - hp) / (100 - low)
                    if (extra > 0) applyLine(cb, 1, extra)
                }
                108 -> {
                    // p=[effect8, base100, slope75, min5, max20]：上限每+1 → +0.75%，夹在 5..20
                    val base = p.getOrElse(1) { 100 }; val slope = p.getOrElse(2) { 75 }
                    val mn = p.getOrElse(3) { 5 }; val mx = p.getOrElse(4) { 20 }
                    val extra = (mn + (maxHp - base) * slope / 100.0f).coerceIn(mn.toFloat(), mx.toFloat()).toInt()
                    cb.xunLian += extra.coerceAtLeast(0)
                }
                109 -> {
                    // p=[effect8, step30]：编成全部羁绊之和每 30 点 +1%，上限 20%（6 张满绊 600/30）
                    val step = p.getOrElse(1) { 30 }.coerceAtLeast(1)
                    val totalBond = deck.sumOf { it.bond }
                    cb.xunLian += min(20, totalBond / step)
                }
                110 -> {
                    // p=[effect8, perCard5]：同训练参加支援卡每张 +5%，含自身，最多 5 张 +25%
                    cb.xunLian += min(5, participants.size) * p.getOrElse(1) { 5 }
                }
                111 -> {
                    // p=[effect8, perLv5]：当前训练设施 Lv 每级 +5%，最大 5 级 +25%（Lv1=+5）
                    val lv = if (keiko) act.level else trainingLevel()
                    cb.xunLian += min(25, lv.coerceAtLeast(0) * p.getOrElse(1) { 5 })
                }
                113 -> if (friendTraining && p.getOrElse(0) { 0 } > 0) applyLine(cb, p[0], p.getOrElse(1) { 0 })
                114 -> {
                    // p=[effect8, step5, cap20]：当前体力每 5 点 +1%，上限 20%（100 体力→+20%）
                    cb.xunLian += min(p.getOrElse(2) { 20 }, hp.coerceAtLeast(0) / p.getOrElse(1) { 5 }.coerceAtLeast(1))
                }
                116 -> {
                    // p=[category(1速度/2加速/3回复), effectId, perSkill, maxCount]：按已习得技能数加效果
                    val cat = p.getOrElse(0) { 0 }
                    val effId = p.getOrElse(1) { 0 }
                    val per = p.getOrElse(2) { 0 }
                    val cap = p.getOrElse(3) { 0 }
                    val cnt = min(cap, learnedSkillCount(cat))
                    if (cnt > 0 && effId > 0) applyLine(cb, effId, cnt * per)
                }
                // 118/119（位置分布/出现率）、122（下回合得意率）仍需位置分布模型，当前引擎未建模。
                117 -> {
                    // p=[effect8, step25, cap20]：全训练设施 Lv 合计，每 1 点 +1%，上限 20%
                    val sumLv = trainingLevel() * 5
                    cb.xunLian += min(p.getOrElse(2) { 20 }, sumLv)
                }
                120 -> if (card.bond >= p.getOrElse(1) { 80 }) {
                    val counts = IntArray(6)
                    for (d in deck) { if (d.eff.kind == 1 && d.eff.axis in 0..4) counts[d.eff.axis]++ else if (d.eff.kind >= 2) counts[5]++ }
                    val unit = p.getOrElse(2) { 1 }; val cap = p.getOrElse(3) { 2 }
                    for (i in 0 until 6) if (counts[i] > 0) cb.bonus[i] += min(counts[i] * unit, cap)
                }
            }
            if (friendTraining) total.youQing = combinePct(total.youQing, cb.youQing)
            total.ganJing += cb.ganJing
            total.xunLian += cb.xunLian
            total.failDrop = combinePct(total.failDrop, cb.failDrop)
            total.vitalDrop = combinePct(total.vitalDrop, cb.vitalDrop)
            total.wizVital += cb.wizVital
            for (i in 0 until 6) total.bonus[i] += cb.bonus[i]
        }
        val personCount = min(5, 1 + participants.size)

        // 上层剧本乘区（友情/训练效果/主获得/副获得）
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

        // 下层：基础值 + 卡面副属性，× 友情(友情训练时)/干劲(含干劲加成)/训练效果/人数(每名+5%)，裁 100
        val motPct = (motivation - 3) * 10f * (1f + total.ganJing / 100f)
        val personPct = 5f * personCount
        fun lowerGain(basic: Int, flatBonus: Int): Int {
            if (basic <= 0) return 0
            var v = (basic + flatBonus).toDouble()
            v *= (100f + (if (friendTraining) total.youQing else 0f)) / 100f
            v *= (100f + motPct) / 100f
            v *= (100f + total.xunLian) / 100f
            v *= (100f + personPct) / 100f
            return kotlin.math.floor(v).toInt().coerceIn(0, data.upperCap)
        }

        val gains = IntArray(5)
        for (axis in 0 until 5) {
            val base = baseRow[axis].coerceAtMost(data.upperCap)
            val lower = lowerGain(base, total.bonus.getOrElse(axis) { 0 })
            if (lower <= 0) {
                gains[axis] = flat.coerceIn(0, statusCap)
                continue
            }
            val rate1 = if (axis == actIndex) 100 + trainEffect else 100 + trainEffect + subPct
            val rate2 = if (axis == actIndex) 100 + mainPct else 100
            val real = lower.toLong() * (100 + friendshipPct) * rate1.toLong() * rate2 / 1_000_000L
            val upper = (real - lower + flat).coerceIn(0L, statusCap.toLong()).toInt()
            gains[axis] = lower + upper
        }

        var spGain = 0
        val spBase = baseRow[5].coerceAtMost(data.upperCap)
        val lowerSp = lowerGain(spBase, total.bonus.getOrElse(5) { 0 })
        if (lowerSp > 0) {
            val real = lowerSp.toLong() * (100 + friendshipPct) * (100 + trainEffect + spTraining) / 10_000L
            val upper = (real - lowerSp).coerceIn(0L, spCap.toLong()).toInt()
            spGain = lowerSp + upper
        }

        var hpDelta = baseRow[6]
        var vitalDrop = total.vitalDrop
        if (keiko) vitalDrop = combinePct(vitalDrop, advice.keikoVitalCostDrop.toFloat())
        if (hpDelta < 0) hpDelta = -((-hpDelta) * (100f - vitalDrop) / 100f).toInt()
        if (actIndex == 4 && total.wizVital > 0) hpDelta += total.wizVital
        if (isUraTurn() && keiko) hpDelta += data.finalsAct.vital

        // 失败率：社区拟合式 base × 卡面失败率下降 × 剧本下降 + 良/恶训练员 ±2（非官方公式）
        val failRate: Float = if (forceSuccess) 0f else {
            val scenarioDrop = when {
                isUraTurn() && keiko -> data.finalsAct.failRateDrop
                advice.failVitalThreshold >= 0 && hp >= advice.failVitalThreshold -> 100
                else -> 0
            }
            if (scenarioDrop >= 100) 0f else {
                val levelIdx = ((if (keiko) act.level else trainingLevel()).coerceIn(1, 10)) - 1
                val row = if (keiko) data.keikoFailThresholds.getOrNull(actIndex) else data.normalFailThresholds.getOrNull(actIndex)
                val x0 = (row?.getOrNull(levelIdx) ?: 520) / 10f
                val baseFail = (if (hp < x0) (100f - hp) * (x0 - hp) / 40f else 0f).coerceIn(0f, 99f)
                val bias = if (goodTrainer) -2f else if (badTrainer) 2f else 0f
                (baseFail * (100f - total.failDrop) / 100f * (100f - scenarioDrop) / 100f + bias).coerceIn(0f, 100f)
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
        var p = preview(actIndex)
        if (p.failRate > 0f) {
            val chance = participantsFor(actIndex)
                .filter { it.eff.uniqueType == 112 }
                .maxOfOrNull { it.eff.uniqueParam.getOrElse(0) { 0 } } ?: 0
            if (chance > 0 && rng.nextInt(100) < chance) {
                log("T$turn ${data.acts[actIndex].name} 固有発動：${chance}%で失敗率0%")
                p = p.copy(failRate = 0f)
            }
        }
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
        val part = deck.filter { it.eff.kind >= 2 || it.eff.axis == actIndex }
        // 121: p=[全卡绊+1, 该卡自身额外+2]（秋川理事长 30207 参加训练时自己再 +2，其余卡只 +1）
        val akikawaCard = deck.firstOrNull { it.eff.uniqueType == 121 }
        val bondFlat = akikawaCard?.eff?.uniqueParam?.getOrElse(0) { 0 } ?: 0
        val akikawaSelf = akikawaCard?.eff?.uniqueParam?.getOrElse(1) { 0 } ?: 0
        for (c in part) {
            val baseGain = when (c.eff.kind) { 2 -> 4; 3 -> 5; else -> 7 }
            val extra = bondFlat + (if (akikawaCard != null && c.eff.id == akikawaCard.eff.id) akikawaSelf else 0)
            c.bond = min(100, c.bond + baseGain + extra)
            if (p.keiko) c.friendTrainCount = min(99, c.friendTrainCount + 1)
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

    /** 终局评价分：五维合计×1.1 + 已习得技能加权（仅用于殿堂登录/评价显示）。 */
    fun ratingScore(): Int = (stats.sum() * 1.1f).toInt() + learnedSkillIds.size * 150

    fun finalStats(): List<Int> = stats.toList()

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