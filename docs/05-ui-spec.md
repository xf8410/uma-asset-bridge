# 05 · 竖屏 UI 布局规格（照台服截图「照猫画虎」，资源用日服）

参考：用户 7 张**台服**竖屏截图，1080×2378。其中顶部 120px 黑边是当前 app 的 bug，**真实手机没有黑边**，本文全部按「无黑边、内容贴屏幕顶（edge-to-edge + `WindowInsets` 安全区）」计算：基准内容区 **1080×2258**。
资源是**日服**归档（比台服全）：文案以 `master.mdb` → `text_data` 日服为准，布局照截图。

标注图见 `docs/ui/main-portrait-annotated.png`（主页首屏 14 个槽位）。

## 1. 三分段骨架（竖屏）

| 段 | 基准 y（1080×2258） | 占比 | 锚点/行为 |
|---|---|---|---|
| **HUD 顶栏** | 0 – 188 | 0 – 8.3% H | 贴 top + 安全区；高度不随屏幕拉伸 |
| **内容区** | 188 – 2022 | 8.3% – 89.6% | 吃剩余高度（flex）；内部再分锚点 |
| **底部导航** | 2022 – 2258（条体 ~2140 起） | 89.6% – 100%（条体 10.4%） | 贴 bottom + 手势条安全区；5 格等宽 216px；图标上探约 60px 到内容区 |

### HUD 内部槽位（比例均相对 1080 宽）

| 槽位 | 基准矩形 x0,y0 – x1,y1 | 锚点 | 说明 |
|---|---|---|---|
| 队伍 Rank 徽章 `TEAM RANK UE1 / 450667` | 5,0 – 260,190 | 左上 | 贴左上，宽 24% W |
| TP 条（還剩00:00 100/100 + 绿色+） | 228,20 – 612,128 | 左上·接徽章右 | 宽 35.5% W |
| RP 条（還剩0:00:00 5/5 蓝点×5 + 绿色+） | 596,20 – 944,128 | 上·右（"選單"左） | 宽 32% W |
| 選單按钮（绿圆角 + 红!提醒） | 898,20 – 1065,152 | 右上 | 宽 15.5% W |
| 货币行（金币 122,634,750 · 萝卜 530 +） | 246,122 – 770,186 | 左上·TP 条下方 | 高 2.8% H |

### 主页（主頁面）内容区槽位

| 槽位 | 基准矩形 | 锚点 | 说明 |
|---|---|---|---|
| 左侧快捷入口（圆图标 + CHECK! 活动小助手） | 12,188 – 205,545 | 左上·HUD 下 | 竖排；可折叠/可换内容 |
| 顶部活动 Logo/轮播（聖英聯賽…） | 600,190 – 1010,555 | 右上 | 活动期换图，来自 `outgame/banner/*` |
| 中央 3D 角色台 | 205,380 – 905,1170 | 中心 | 场景 `3d/env/set/set20048/*` + 角色 `home/*` + camera/character layout |
| 对话气泡 | 105,1195 – 690,1405 | 左·中下 | 半透明白框，文字来自 `master.mdb`；角色语音 `lipsync/*` + `sound/*` |
| 右列图标（书/邮件/任务/礼物…） | 915,1225 – 1065,1670 | 右上列 | 竖排 4 个 + 2 个左右翻页小圆点 |
| 活动 banner（閃耀收藏 Pretty Derby 轉蛋） | 35,1635 – 465,1765 | 左下 | 图来自 `outgame/banner/img_bnr_home_*` |
| 功能圆钮 ×4（社團/演唱會劇場/商店/全國巡演） | 35,1825 – 640,1975 | 左下·贴底部导航上沿 | 圆形图标 4 个，均分 |
| 培育大按钮（绿字「培育」+ 活动丝带） | 640,1805 – 1005,1985 | 右下·贴底部导航上沿 | 最大按钮；动效 `tat_home_btn_training_00` |

### 底部导航（所有主界面共用）

| 格 | 宽 | 标签（台服截图 / 日服文字以 text_data 为准） | 对应官方动效名（manifest 实查） |
|---|---|---|---|
| 1 | 216 | 編組強化 | `uianimation/flash/footer/pf_fl_footer_btn_umamusume00` |
| 2 | 216 | 故事 | `uianimation/flash/footer/pf_fl_footer_btn_story00` |
| 3 | 216 | 主頁面（高亮蓝） | `uianimation/flash/footer/pf_fl_footer_btn_home00` |
| 4 | 216 | 競賽 | `uianimation/flash/footer/pf_fl_footer_btn_race00` |
| 5 | 216 | 轉蛋 | `uianimation/flash/footer/pf_fl_footer_btn_gacha00` |

- 公共网格：`sourceresources/flash/footer/fl_footer_btn00/meshparameter/as_umeshparam_fl_footer_btn00`（251 KB）。
- **横屏**变体：`uianimation/flash/footer/pf_fl_footer_landscape_btn00..06` + `sourceresources/flash/footer/fl_footer_landscape_btn00/...`（7 个横屏按钮槽）。
- 未读/活动角标：`uianimation/flash/common/pf_fl_cmn_badge00`、`pf_fl_cmn_icon_new00`（截图里的 NEW / ! / 红点）。

## 2. 五个主 tab 的官方 UI 素材名（manifest 实查，可直接 `locate`）

| 用途 | 官方逻辑名（可 `GET /api/locate?name=` 验证） |
|---|---|
| 主页顶栏动效 | `uianimation/flash/home/pf_fl_home_header00` |
| 通用页头标题（ribbon） | `uianimation/flash/common/pf_fl_cmn_header_title00` |
| 丝带底色 | `uianimation/flash/common/pf_fl_cmn_color_ribbonbase00` |
| 主页图集（整张） | `atlas/home/home` + `atlas/home/home_tex` |
| 主页按钮贴图（竞赛/故事） | `home/ui/texture/utx_btn_home_race_00..13`、`utx_btn_home_race_aggregate_01`、`utx_btn_home_story_00..0x`、`home/ui/texture/champions/utx_btn_home_race_champions_00..17` |
| 培育按钮时间线 / 光效 | `uianimation/flashcombine/timeline/home/tat_home_btn_training_00`、`uianimation/uieffect/home/pfb_uieff_home_btn_training_glitter_00` |
| 主页活动 banner | `outgame/banner/img_bnr_home_*`（43 条样例，实际更多按活动） |
| 字体 | `font/dynamic01.otf`（日服字体，日文/数字） |
| 文案 | `master.mdb.lz4` → `text_data` 表（99,637 行；台服截图文字仅作位置参考） |
| 主页场景/相机/站位/时间线 | `3d/env/set/set20048/main/pfb_env_set20048_main000_000_lobby`、`home/camera/home_camera_layout10001`、`home/character/home_character_layout10001`、`home/data/00000/01/ast_*hometimeline*` |
| 通用 UI 动效（按钮/弹窗/获得） | `uianimation/flash/common/pf_fl_cmn_*`（57 条，如 `pf_fl_cmn_autobutton00`、`pf_fl_cmn_selectballoon00`、`pf_fl_cmn_presentbox00`） |

> 命名规律：底部导航/通用件在 `uianimation/flash/{footer,common}/pf_fl_*`；单模式（育成）在 `uianimation/flash/singlemode/*`；图集在 `atlas/<screen>/<screen>_tex`；主页 3D 的 UI 贴图在 `home/ui/texture/*`。

## 3. 其余截图 = 同一套模板的子页（速记）

| 截图 | 页面 | 布局要点（1080×2258 基准，±2%） |
|---|---|---|
| _0 | 編組隊伍 | 左上返回+标题 ribbon `0,20–330,120` → Team Rank 对比条 `y≈100–230` → 5 角色立绘 `y≈230–760` → 5 列×3 行马娘卡（列宽 216）`y≈760–1580` → 「自動編組」右下 `620–1000,1580–1670` → 「返回」左 `20–190,1790–1870` + 「確定編組」中 `340–760,1780–1890` → 底部导航 |
| _1 | 主頁面（另一种活动态） | 同主页；顶部 HUD + 大立绘 + 3 个白卡片入口（一覽 / 編組隊伍 / 特殊轉籍）+ 左下「返回」圆角键 `110–270,1960–2050` |
| _2 | 殿堂賽馬娘一覽 | 标题 ribbon + 右上「統一設定為我的最愛」；5 列×7 行圆头像网格（每格 ~216×250）；底部工具条（登錄數 255/340 / 篩選 OFF / 登錄日期 / 降序）+ 返回/轉籍/特殊轉籍 |
| _3 | 故事 | HUD 下橙色 ribbon「故事」`0,220–480,310`；2×2 大卡片 `100–520 / 560–990` × `y≈1330–1590 / 1630–1830`（主線故事 / 賽馬娘故事 / 支線故事 / 培育事件鑑賞室），卡片带 NEW 角标；底部导航 |
| _4 | 競賽 | 绿色 ribbon「競賽」；2×2 卡片（隊伍競技場 / 競賽活動 / 每日挑戰內容 / 友誼賽）`y≈1350–1610 / 1650–1850`；底部导航 |
| _5 | 轉蛋 | 粉色 ribbon；顶部切页 + 两个白胶囊（轉蛋詳情 / 培育賽馬娘詳情）；中央 banner 轮播；3 个抽卡键（橙 1日1次限定 50 / 绿 抽1次 150 / 绿 抽10次 1500）`y≈1440–1660`；底部「持有/兌換陣容/轉蛋紀錄」条 |

## 4. 自适应规则（结合 03 节，不写死像素）

- 基准宽 1080 → `scale = realShortSide / 1080`（或 min(sw/1080, sh/2258) 取整策略，待定，先按短边）。
- 每个槽位存**归一化锚点**（`ax, ay ∈ [0,1]` + `w%, h%`），不存绝对像素；竖屏/横屏各有一份排布变体（同一组 slot id）。
- 顶部/底部用 `WindowInsets` 安全区避让（挖孔/状态栏/手势条），**不许画黑边**。
- 全屏主视觉（主视觉图、场景）用 cover 居中裁切；卡面/图标用 contain。
- 宽度容忍范围：竖屏 1080×2258(20.9:9) 到 1080×2400(20:9)、1170×2532、1080×1920(16:9)、平板 4:3；横屏对称。

## 5. 第一步（可验收）

先把 **主页（主頁面）** 一屏按本规格画出来（纯色块占位也算过）：
14 个槽位矩形与标注图一致、底部 5 个导航格各 216 宽、HUD 高 8.3% H、无黑边、切到 16:9 设备时内容区伸缩而 HUD/导航高度不变。
过了再做子页（故事/競賽/轉蛋/編組/殿堂），每页同样先槽位后贴图。