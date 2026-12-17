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

## v0.27 支援卡全量实装与页面拆分（2026-12）

### 支援卡数据
- 来源：日服 2.33.5 `master.mdb` 的 `support_card_data` / `support_card_effect_table` / `support_card_unique_effect`。
- 覆盖：全部 572 张支援卡，满破 Lv50 面板（`assets/game/support_effects.json`，与旧 `cardDB.json` 563 张 rank4 逐字段校验 0 mismatch），并修正 `support_catalog.json` 的 type/axis 映射（101 速 / 105 耐 / 102 力 / 103 根 / 106 智，友人/团队 axis=-1）。
- 已接入面板：友情 youQing、干劲 ganJing、训练效果 xunLian、训练加成 bonus[速/耐/力/根/智/SP]、初始属性 initialBonus、初始羁绊 initialJiBan、失败率下降 failRateDrop、体力消耗下降 vitalCostDrop、智力训练回体 wizVitalBonus、赛后 saiHou、得意率 deYiLv（记录字段）。
- 已接入固有：`type_0<=30` 的无条件两条 line 已合并入面板；特殊固有已实现 101、102、103、104、106、107、108、109、110、111、112、113、114、116、117、120、121；105/115 在初始属性/初始羁绊结算。118/119/122 因缺位置分布/下回合状态模型仍未建模，界面不宣称已生效。
- 技能系统（v0.30）：提取日服 2.33.5 master `skill_data ⋈ single_mode_skill_need_point` 全部 457 个可习得技能（name/desc/SP cost/官方 icon_id），图标来自 vol031 `outgame/skillicon`；育成内「技能」按钮打开官方素材技能列表，可消耗 SP 习得（不耗回合），116 固有按已习得的速度/加速/回復技能数触发。
- 参与规则（当前简化）：普通支援卡仅参与同轴训练位；友人/团队卡视为全训练位参与；每个训练位人数 = 1 担当 + 参与卡数量，上限 5；演目稽古仍按友情训练处理。
- 仍非官方/未建模：PRNG 为单流 `java.util.Random(seed)` 替代实现；失败率二次曲线为社区拟合，`failure_rate` 仅是阈值；得意率/位置分布/事件/技能灵感/比赛加成/支援卡事件尚未建模；`good_trainer` 保留 ±2 公式但暂无事件来源。

### 界面
- 底栏「编组强化」与主页「育成」已拆分为两个独立页面：`DeckBuildView` 只负责 6 张支援卡编成（官方 ribbon `common_utx_frm_ribbon_01_sl.png` + 官方卡图），`PrepView` 负责剧本 15 育成准备（官方 `home_utx_btn_traning_00.png` 育成图 + 官方卡图/马娘图）。
- 所有支援卡默认全解锁；在编成页编辑后返回编成页，不再回到育成准备页。


## v0.28：官方资源复刻页面与支援卡固有扩展（2026-12）

### 页面（不再使用深色自绘 PrepView / CatalogPageView / DeckBuildView）
- 「強化編成」：官方教室背景 `ui/official/bg_classroom.jpg`（资源卷 028 `bg/bg_0001_06130`）+ 官方菜单卡片 + 官方图标，入口 `OfficialHubView`。
- 「シナリオ選択」：官方剧本 15 竖版背景 `bg_scenario15.jpg`（资源卷 028 `bg/vertical_bg_0152_00130`）+ 官方剧本大主视觉 `scenario15_keyvisual.webp`（资源卷 039 `single/banner/bnr_chara_big_015`，1024×1024 含角色群像）+ 官方大 logo `scenario15_logo_l.webp`（`single/banner/bnr_015`）；小缩略图 `scenario15_logo.png` 仅用于列表/确认页 54dp 图标+ 官方 text_data[120] 剧本说明文。
- 「育成ウマ娘選択」：官方绿色 header bar `teambuilding_utx_frm_teambuilding_name_bg_03.png`、白色面板、继承 1/2 槽位、175 马娘官方图鉴网格选择。
- 「サポートカード編成」：官方教室背景、白色面板、官方绿色 bar `デッキ1`、2×3 官方完整卡面 `catalog/support_card/<id>.webp`（由资源卷 035/036 `tex_support_card_*` 1350×1800 官方原图缩至 300×400）、官方属性图标 `common_utx_ico_charastatus_0..4`、官方 SSR/SR 渐变边框 `tex_supportcard_bg_ssr/sr`；底部「リセット」「おまかせ編成」「次へ」。
- 「サポートカード一覧」：官方风格白色面板 + 4 列卡面网格 + 官方排序按钮 + 底部说明（含官方固有描述）+ 戻る/決定；不再使用深色自绘 4 列图标页。
- 「育成開始確認」：官方卡面/马娘/剧本确认页。
- 官方返回按钮使用 `common_utx_btn_arrow_m_00` 旋转 180°，下一页使用 `single_utx_btn_next_main_00 + single_utx_txt_next_00`；页头使用官方 `common_utx_bg_white_00_sl` 白色素材。

### 支援卡固有效果（官方数据 + 已实现分支）
- 数据来源：`support_card_unique_effect`（参数）+ `text_data[155]` 官方描述文，已写入 `support_effects.json` 的 `uniqueDesc` 并在支援卡详情条显示。
- 已实现：
  - 101 羁绊阈值触发词条；102 非本轴训练效果；103 编成卡种数阈值训练效果；104 粉丝/step 换算训练效果；105 编成类型对应初始属性+10、友人/团队全属性+2；106 友情训练次数×每层友情；107 体力>100→0、≤30→最大、30~100 线性；108 `clamp(5+(maxHp-100)*0.75, 5, 20)`（当前 maxHp=100 → +5）；109 编成全部羁绊总和每 30 点 +1%，上限 20%；110 同训练参加支援卡每张 +5%（含自身，最多 5 张 +25%）；111 当前训练设施 Lv 每级 +5%，最大 25%（Lv1=+5）；112 参加训练时 20% 概率失败率归零；113 友情训练触发任意词条；114 当前体力每 5 点 +1%，上限 20%（100 体力→+20%）；115 初始羁绊 +5；117 全训练设施 Lv 合计每 1 点 +1%，上限 20%；120 羁绊≥80 按编成类型加属性/SP 上限 2；121 所有训练涨绊 +1，秋川理事长（30207）自身参加时再额外 +2。
- 仍**未建模**（当前简化模型不含对应系统，不宣称生效，界面保留官方描述）：
    - 118 羁绊≥60 可出现在 2 个位置（无位置/出率分布）
  - 119 羁绊≥60 编成卡出现率提升（无出现率分布）
  - 122 一起训练的其他支援卡下回合得意率 +60（无逐卡得意率/下回合状态）
- 技能习得简化：不校验技能 hint/前置技能链，任意可习得技能只要有 SP 即可学习；116 类别按技能主效果 ability_type 划分（27=速度，31=加速，9=回复）。
- 注意：公式依据 `umamusu.wiki/Module:Game/Supports/Data/Effects`（同步官方数据的社区模块）的 `getUniqueBonuses` 参数语义与卡片页数值，客户端 master/CDN 中不含服务器端结算代码；其他数据（卡面、参数、描述文）来自日服 2.33.5 master/CDN。

## v0.33：支援卡片一覧全图比例修正、殿堂评价 298 级全量、育成 HUD 官方布局（2026-12）

- 支援卡片一覧（编成选卡页 & 编成强化列表）：卡面 `catalog/support_card/<id>.webp` 为官方 300×400（3:4），改为按屏幕宽度与列间距动态算 5 列单元高度（`odSupportTileHeight(ctx, totalHorizontalDp)`），卡面 `FIT_XY` 完整显示不裁切；底部改官方白胶囊条「◆◆◆◆ + Lv50」；背景 `supportcard_bg_ssr/sr.png` 为 512×512 方形渐变底，仅随单元拉伸填充。编成页 2×3 槽位也改为 3:4（130dp 高）并 `FIT_XY` 完整显示卡面。
- 殿堂评价：从 master `single_mode_rank` 导出全 298 级阈值到 `assets/game/rank_table.json`（G/G+/F/F+ ... SS/SS+/UG/UG1..UG9/UF..US/LG1..24/LF1..24/LE..LS 1..24，最高 LS24），与 `statusrank` 图集 298 个官方图标 00..297 一一对应并全部切图入 `assets/ui/official/rankicon_utx_ico_statusrank_XX.png`；`HallStore.rankFor(ctx, score)` 二分查找完整等级；旧殿堂记录载入时按分数重算等级/图标（含 LF24=104800 / LF=91400）。
- 育成内 UI（`Scenario15View`）：不再用 5 条大蓝条铺满屏幕。改为官方实机 HUD 结构：顶部官方色板染蓝条 + 白页签「トレーニング」+ 第二行日期/阶段/官方 HP 条；中央用官方教室背景 `bg_classroom.jpg` + 官方角色立绘 `catalog/chara/<id>.png` 全图；左侧紧凑「演目」5 行列表（可点选，当前项粉框高亮）；下方 5 个官方圆形按钮底 `common_utx_btn_circle_m_00_sl.png` 染色 + 官方属性图标 `common_utx_ico_charastatus_0x.png` 选择训练；官方训练按钮 `single_utx_btn_training_main_00.png` 执行；底部官方指令按钮 休息/外出/目標比賽/スキル/ログ/戻る；机制日志与详细属性移到「ログ」浮层，技能习得浮层保留。

## v0.34：去除自绘圆角块，统一改官方底板素材（2026-12）

- 新增 `odBg(ctx, name, tint)`：官方 PNG 底板/按钮/色板直接作为 View 背景（可官方色板染色），替换 `Scenario15View`、`OfficialHubView`、`OfficialViews` 中全部 `odRounded` / `GradientDrawable` 自绘圆角块（检查结果：三文件自绘调用 0 处）。
- 具体替换：白色面板 → `common_utx_frm_info_bg_00_sl.png`；页签/页头 → `single_utx_frm_status_chara_00_sl.png`；小胶囊/阶段/等级/技能按钮/必成/HP → `common_utx_frm_btnstatus_00_sl.png` 染色；白色按钮 → `home_utx_btn_home_sub_02.png`；选中行/横幅 → `home_utx_btn_home_sub_03.png` / `common_utx_frm_ribbon_02_sl.png`；顶部 HUD → `home_utx_frm_timebase_00_sl.png`；紫色标题 → `common_utx_frm_colorplate_00_sl.png` 染紫；深色条 → `common_utx_frm_header_00_sl.png` 染深；支援卡稀有度/属性/好友徽章 → `common_utx_frm_btnstatus_00_sl.png` 染色 + 官方属性图标；选中标记 → 官方 `single_utx_ico_actionflow_check_00.png`（不再用自绘黄框）。
- 编成选卡页底部状态条改官方白底深字样式（同官方「支援卡片一覧」截图），面板与脚注均使用官方底图。


## v0.35（资源卷 041 官方训练 HUD 素材接入）

- 从 `data/voljson/vol-041.json` 对应的 `041.tar`（`uianimation/flash/singlemode/*`）解包、解密、ETC2_RGBA8 解码并入库到 `assets/ui/official/`：
  - `singlemode_base_training_01..05.png`：官方 5 个训练圆形按钮底（绿/蓝/橙/红/紫）
  - `singlemode_training_on/off_00101/102/103/105/106.png`：官方训练 on/off 图标（靴/哑铃/扩音器/心形/笔记）
  - `utx_ico_charastatus_l_00..04.png`：官方属性圆图标（速/耐/力/根/智）
  - `utx_ico_motivation_l_00..04.png`：官方干劲徽章（絶不調〜絶好調）
  - `utx_ico_trainingcut_status_00..04.png`：官方白色属性表头小图标
  - `utx_txt_charastatus_l_00..02.png`、`utx_ico_performance_l_00..04.png`、`utx_ico_supportcharastatus_00..04.png` 等 statusicon 素材备用
  - `chr_training_turn_bg_<id>.png`：136 张官方回合日历底板（按马娘 ID 取色，缺省 1001）
  - `flash_header_turncounter.png`（終了）、`flash_trainingmenu_base.png`、`flash_training_statusbox.png`（数字/箭头）、`flash_btn_trainingmenu.png`
- `Scenario15View.kt` v0.35：
  - 顶部改为官方回合日历 `chr_training_turn_bg_<traineeId>` + 蓝色标题条（官方色板染色）+ 白色信息条（阶段/体力/SP/官方干劲徽章/Lv）
  - 演目列表头改官方 `single_utx_frm_class_08_sl` 粉条，行底板用官方 `single_utx_frm_class_07_sl`（选中）/`single_utx_frm_class_03_sl`，行首用官方属性圆图标
  - 属性栏改为青绿表头条（官方胶囊染色 + `utx_ico_trainingcut_status_0x` 白色图标 + 日文属性名）+ 官方白底数值格（当前值/上限）
  - 训练按钮改用官方 `singlemode_base_training_0x` 圆底 + 官方 on/off 图标 + 官方胶囊标签
  - 训练执行按钮内改用官方 `single_utx_txt_training_00.png` 文字图 + `実施する`
  - 底栏四个指令按钮改用官方文字图 `single_utx_txt_rest/play/raceentry/skillget_00.png`


## v0.36（按实机训练画面版式重排）

- 顶部改为全宽蓝色标题条（「トレーニング」），下方 左·官方回合日历 `chr_training_turn_bg_<id>` + 右·阶段/目标行（官方白底 + 粉色「目標」标签）+ 体力条/干劲行（体力青绿标签、官方 `utx_ico_motivation_l_0x` 干劲徽章）
- 左侧增加官方粉色「演目稽古 LvN」缎带（`single_utx_frm_class_08_sl`）、演目白底面板改为官方粉色全宽表头（`common_utx_frm_colorplate_00_sl` 染 #E873A8）+ 官方椭圆行底板 `single_utx_frm_class_03_sl/07_sl` + 官方属性圆图标
- 属性栏改为：+gain 粉色气泡（官方 `single_utx_frm_class_08_sl`）→ 青绿表头条（`common_utx_frm_btnstatus_00_sl` 染 #2AA7A0 + 官方白色 `utx_ico_trainingcut_status_0x` 图标）→ 白色数值格；最右独立「スキルPt」列
- 训练按钮上方增加官方语音气泡 `single_utx_frm_turncount_balloon_00_sl` 染蓝显示「失敗率 N%」
- 训练按钮改大（46dp 圆底 + 34dp 官方 on/off 图标 + 官方胶囊标签）
- 底栏改为官方白色胶囊 `common_utx_btn_skill_base_00_sl`（休息为绿色）+ 官方文字图 play/raceentry/skillget + 官方白色方钮ログ，同实机底部白钮排版


## v0.37 训练主画面（剧本15专属 UI）

- 剧本 15 对应资源代码 **festa**：`singlemodescenariofesta` 图集 112 个 sprite（`utx_ico_festa_act_01..05` 五演目、`utx_txt_festa_training_00` 演目稽古、`utx_frm_festa_training_turn_bg_00` 回合卡、`utx_frm_festa_training_target_bg_00` 粉色气泡、`utx_frm_festa_act_frame_01_sl` 演目栏、`utx_frm_festa_route_*` 目标条、`utx_frm_festa_act_lv_label_00_sl` 阶段签、`utx_frm_festa_advice_balloon_00` 支援气泡、`utx_eff_festa_rise_arrow_00` 决定箭头等）。
- `Scenario15View` 按官网实机训练截图重排：顶部回合卡/进度/阶段/目标/体力干劲 → 演目稽古标题带 + 演目横幅 + 左侧演目栏（5 演目 icon/Lv/5 段 diamond）+ 右侧 5 支援圆头像 → 底部 5 训练位（演目稽古态粉色方块 + 官方演目图标 + 決定箭头，其余官方绿圆训练钮）+ 失败率气泡 → +gain 粉色气泡 + 橙字 → 官方蓝头属性条（官方 F〜S 排名徽章 + 数值/上限 + スキルPt 独立列）→ 底栏 戻る/休む/スキル/ログ/メニュー。
- 不再引用歌姬杯 `live` 的 `utx_ico_performance_l_*` 或通用拼料；所有底板/按钮/图标/文字图均来自 `assets/ui/official/festa_*` 与 `common_*` 官方切片。


## v0.38 训练主画面字辈/层级校对（对照官网实机截图）

- 缺件从资源卷 041 的官方 prefab 解码后按原样切片：`festa_ui_header_title.png`（紫灰斜切标题条）、`festa_ui_gain_pink.png`（粉色蝴蝶结 +gain 气泡）、`festa_ui_skillpt_cell.png`（青色スキルPt 单元格）；体力槽改用 `free_utx_gau_stamina_base_00_sl.png` + `free_utx_gau_stamina_00_sl.png` 彩虹渐变。
- 文字层级：标题 16sp；日历大号回合数字 30.5sp / ターン 10.2sp；进度两行 9.0/11.4sp；目标条 9.8sp；演目栏每行白卡底 + 大号棕色 Lv 12.4sp + 5 格菱形之字演目槽；演目横幅名 16.5sp；训练圆钮属性名 10.2sp / Lv 8.6sp；选中粉色方块演目名 9.2sp / Lv 7.8sp；+gain 12.8sp、橙色加值 16.5sp、属性数值 15.4sp、スキルPt 18sp。
- 底栏改为官方训练画面：戻る / 绿色 SKIP ▶▶ / 短縮版 / ログ / メニュー；休む・スキル移入メニュー。
