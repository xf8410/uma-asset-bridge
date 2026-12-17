# v0.25 马娘/支援卡页面与剧本开始前流程

## 官方资源来源
- 马娘图标：`chara/chrXXXX/chr_icon_XXXX`，来自 GitHub 资源镜像卷 `034_android-034-chara.tar`（xf8410/uma-android-assets-07），
  Texture2D 256×256 ETC2_RGBA8；按资源 hash 从卷内取出 bundle，用 `crypto/tools/texture2d.js` 解密/读取后
  用 `texture-codec` 解 ETC2，垂直翻转写 PNG；175 只全部成功。
- 支援卡小图：`supportcard/supportXXXXX/support_card_s_XXXXX`，来自卷 `035/036_android-036-supportcard.tar`
  （xf8410/uma-android-assets-07/08），256×256 ETC2_RGBA8，自带官方稀有度徽章/卡框；572 张全部成功。
- 输出：`app/app/src/main/assets/catalog/chara/<id>.png`、`.../catalog/support/<id>.png`（官方像素原样，无重绘/无 AI 生图）。
- 元数据：`assets/game/chara_catalog.json`（chara_data 175 + text_data category 6 名字 + ui_color_main）、
  `assets/game/support_catalog.json`（support_card_data 572 + text_data category 75/77 卡名 + rarity/type/command_id 类型）。
- 默认全解锁：不做持有/等级/突破校验，全部 175 只马娘与 572 张支援卡可浏览和选择。

## 页面
- `PrepView`：育成入口后进入（大厅「育成」按钮或底栏「编组强化」）。
  - 剧本固定为剧本 15「朋、史解き ―午式駿大祭―」；显示 78 回合 / T3 起操作。
  - 担当马娘：显示官方圆头像与名字，点「选择马娘」开 `CatalogPageView(MODE_CHARA)`。
  - 支援卡编成：6 槽显示官方小卡图；点「编辑支援卡编成」开 `CatalogPageView(MODE_SUPPORT)`，最多选 6 张。
  - 继承：可选 0–2 名马娘，仅记录，不结算相性/因子（界面已明示简化）。
  - 「开始剧本 15」把担当名、支援卡编成与随机种子传入 `Scenario15Engine`。
- `CatalogPageView`：原生 Android `GridView` + `ImageView`/`TextView`，官方 PNG 直接显示；不是 Canvas 自绘、不是 WebView。
  - 4 列网格；马娘 175 项 / 支援卡 572 项；选择状态用边框高亮；默认无任何锁定。

## 仍未实装（后续）
- 支援卡逐卡效果（训练效果/初始羁绊/事件/固有效果/类型分布）、支援卡等级与突破、每回合人头分布与羁绊。
- 继承相性/因子/初始属性、序盘 T1–T2 剧情与事件选项、比赛名次模拟、技能购买/灵感、疾病/休息/外出细节。
- 日服启动画面顺序与 5.5 周年标题资源（仍为待办）。
