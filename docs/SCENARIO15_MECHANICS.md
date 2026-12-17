# 剧本 15「朋、史解き ―午式駿大祭―」机制实装（v0.24）

## 数据来源
- 日服 2.33.5 `master.mdb`（sha256 记录于 `assets/game/scenario15.json.masterSha256`）：
  `single_mode_scenario`、`single_mode_turn`(turn_set_id=15, 78 回合)、`single_mode_15_*` 11 张表、
  `text_data`（官方剧本名 / 5 演目名 / 10 教诲名）。
- 基础训练表 / 演目效果 / 教诲分级数值与第三方逆向资料 `umaai-project/umaai-matsuri` 对齐，并与 master 的
  `single_mode_training_effect(scenario_id=15)` 逐项校验（普通 Lv1 与 5 个稽古命令 5101–5105 基础值一致）。
- 15 个官方表：`act_effect / act_info / act_member / advice / advice_effect / advice_recommend /
  check_point_effect / finals_act_effect / fusion_effect / outing_effect / schedule`。

## 已实装机制（`cn.uma.bridge.game.Scenario15Engine`）
- **时间轴**：T1–T2 序盘引导跳过，从 T3 开始；T24/T48/T68 进度发表会；合宿 T13–16 / T37–40 / T61–64；
  URA 决赛 T73–78；T78 后结算终局奖励。
- **5 演目**：流鏑馬(速度/5101)、神旗争奪戦(耐力/5102)、納舞(力量/5103)、大曳神輿(根性/5104)、飛駆(智力/5105)。
  演目 Lv 上限 10（含友人卡吾妻配置），演目槽上限 5。
- **演目槽**：普通训练成功 → 对应演目 +1；休息/外出 → 最低演目 +1；目标比赛 → 演目槽 +4（逐次按
  「演目 Lv 最低 → 当前槽最低 → 下标最低」分摊，满槽跳过）。
- **演目稽古**：演目槽满 5 / 合宿 / URA 决赛时该位训练自动转为稽古。
  - 日常稽古成功：演目 Lv+1（上限 10）且清槽；失败：无收益，Lv/槽不变。
  - 合宿稽古：不升 Lv、不清槽；T16 / T40 / T64 结束全演目 Lv+1。
  - URA 稽古：成功仍升 Lv+1 并清槽；T73–78 生效本番演出（体力+30、干劲+1、失败率-100%）。
- **训练公式**：
  - 普通训练：`training.normal[位][训练Lv-1]`；训练 Lv = `min(5, 普通成功次数/4 + 1 + trainLevelBonus)`。
  - 稽古基础：T25 前 `training.keiko.junior`；T25 起 `training.keiko.classic`。
  - 上层乘区：`floor(基础 × (1+友情%) × (1+训练效果%) × (1+主获得%)) - 基础`；副属性吃副获得%，
    SP 吃 SP 训练效果，稽古额外全五维 +10（`act_effects.all_status_bonus`），统一受 100 + 特化/演目 `status_limit` 上限裁切。
  - 稽古体力消耗吃 `keiko_vital_cost_drop` 百分比减免；URA 再 +30。
- **教诲**：基础 101–501 一开始分配至 5 槽，等级 = 绑定演目 Lv；点演目【改派】可轮换 5 槽绑定。
  - 转成时机：T24 结束：101→601（特化，含 101 转成固定效果主属性+15%/合宿+1人）、201→701（研鑽，含得意率+50/稽古友情+10%）；
    T48 结束：301→901（不屈，含灵感+80%/灵感等级+1）、401→1001（両道，含训练效果+20%/助力支撑）、501→801（協力，含体力消耗-15%）。
  - 已实装：絆+3（平摊）、主/副获得%、稽古主属性%、得意率、灵感率、训练效果%、助力支撑（3 次 +5%）、
    稽古耗体减免、属性/SP 上限、追加の稽古（按概率触发 SP+20/体力-5）、友情%、稽古训练效果%、不屈体力阈值必成。
- **进度发表会**：T24/T48/T68 判定：5 演目均达 Lv 3/5/6 → 大成功，否则成功；发放五维/SP/体力/干劲/训练 Lv+1
  与永久加成（友情/得意率/灵感/赛后），失败无未达成惩罚（与官方 2 档一致）。

## 简化项（未建模）
- 支援卡已可真实编成 6 张并传入引擎记录，但尚未建模每张卡的具体效果表、每回合分布/羁绊/闪彩/缺席/分身；
  每训练位按 1 名演目担当参与；稽古视作友情训练；编成仍视作 5 种卡类型齐全（sp_training / sp_limit / status_limit 生效）。
- 继承仅选择 2 名马娘并记录，不结算相性/因子/初始属性；序盘 T1–T2 引导剧情直接跳过到 T3。
- 目标比赛不模拟具体赛程与名次，仅发放 SP+15 / 粉丝+5000 / 最低演目槽 +4 次分摊；休息 +20 体力，外出 +10 体力/干劲+1。
- 不模拟自选比赛、友人外出、疾病、事件选项、技能灵感/技能购买。
- **失败率/成功率**（v0.26 复核）：`x0 = single_mode_training.failure_rate / 10`（普通按演目顺序 速度101/耐力105/力量102/根性103/智力106 训练 Lv1–5；稽古按 5101–5105 演目 Lv1–10）；`base = 体力 < x0 ? clamp((100-体力)*(x0-体力)/40, 0, 99) : 0`；`final = base * (100 - scenarioDrop) / 100`，URA 本番与 901「不屈」体力阈值令 drop=100；成功率为 `100 - 失败率`。注意：`single_mode_training.failure_rate` 只提供阈值，二次曲线来自 umaai-next/umasim 的社区拟合式（其源码自述「粗略拟合」），并非官方公式。
- **v0.26 客户端/资源复核结论**：
  - 官方客户端（`libil2cpp.so` + dump）：训练成败由服务端下发 `SingleModeCommandResult.result_state`，`SingleModeAPI.SendExecCommand` 只发请求；`SingleModeCommandInfo.failure_rate` 是服务端算好的失败率。客户端 `SingleModeTrainingFailureRateService.GetTrainingFailureRateIgnoreCharaEffect` 只做显示值扣减（`POOR_TRAINING_FAILURE_RATE=2`，按 `poor training` 角色效果扣 2/点），不计算基础失败率，也不在客户端对训练成败掷骰。因此育成 PRNG 属于服务端，master/CDN 无实现可对齐；本 app 的 `java.util.Random(seed)` 仅为本机替代。
  - 支援卡 `TrainingFailureRateDown`(type=27)：master `support_card_effect_table` 共 23 张卡（均为 `support_card_type=2` 友人卡），满级（Lv50 列）数值 10%–30%；`support_card_unique_effect` 另有 4 条 type=27（20021/30021/30036/30078，value=10）未计入。已写入 `support_catalog.json` 的 `failRateDrop` 并在准备页/图鉴显示；因本引擎未建支援卡参与分布（效果仅在卡参与该训练位时生效），暂不并入结算公式。
  - 失败判定按 umaai-matsuri：失败后再用同一失败率掷第二次，仍失败 → 大失败 `training_fail_low`（置生病/不擅长 `bad_trainer`），否则 `training_fail`；v0.26 已实装二掷与 `bad_trainer`（后续失败率 +2%），大失败属性/事件选项仍简化为 体力-5 干劲-1。`good_trainer`（失败率 -2%）字段与公式已留，但事件选项系统未建，暂无来源。
  - 良/恶训练员 ±2 及 `training_fail` / `training_fail_low` 事件结构（事件 ID 4003/4004，选项概率与效果）来自 umaai-next/umaai-matsuri 的 `data/events.json`（社区逆向，不在 master 表）；master 中 `single_mode_training_effect` 的失败行仅查到 106/5105 的 体力+5（即扣 5 体力）。
- **随机数**：`Scenario15Engine(data, seed, ...)` 用 `java.util.Random(seed)` 单局单一 PRNG 流（时间戳种子，入场/再来一局重取）；每次训练记录骰子 `rng.nextInt(10000)/100` 与失败率/成功率；追加稽古也走同一流；种子在界面日志显示，同种子可复现。这是替代实现，官方客户端 PRNG 算法/调用顺序不在 master/CDN 中，未对齐。
- 剧本开始前流程（v0.25）：育成入口 → 剧本确认 → 担当马娘（175 全解锁，官方 `chara/chrXXXX/chr_icon_XXXX`）→ 支援卡编成 6 张（572 全解锁，官方 `supportcard/supportXXXXX/support_card_s_XXXXX`）→ 继承（简化：仅选 2 名，不结算相性/因子）→ 开始剧本 15。界面用原生 Android View + 官方 PNG，不再用 Canvas 画卡片/图标。
- 教诲转成按默认预设自动配对；游戏内由玩家自选配对，机制上任意 2+3 组合可换成表驱动参数。