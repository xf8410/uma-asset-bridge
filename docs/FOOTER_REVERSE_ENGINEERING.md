# 赛马娘官方底栏（footer）逆向记录

## 已确认的官方数据
- 顺序（用户给定 & prefab 一致）：编组强化、故事、主页面、竞赛、扭蛋
- prefab RectTransform：Footer 锚底高 180；CharacterRoot x=-426、StoryRoot x=-246、MyPageRoot x=0、RaceRoot x=+246、GachaRoot x=+426，y=-16，宽 172~200
- 图集：tx_uTex_fl_footer_btn00_0_C.png 1024x1024（已解码）
- 网格参数：041 卷 bundles/4C/4CAC5BL4FLNJVJ24XUCMF7G2N4GBMP6J（hash_key_map 中 key=251200B）
  -> dl/uish/mesh/mp.bundle 解密为明文 UnityFS；MonoBehaviour as_uMeshParam_fl_footer_btn00
  -> 77 个命名部件，结构 [w,h,pivotX=w/2,pivotY=-h/2,uvW,uvH,u0,v0,6 zeros]（float32）
  -> 解析结果：dl/uish/mesh/footer_parts.json
- 5 个按钮运动参数（MonoBehaviour as_uParam_fl_footer_btn_*）已导出：
  dl/uish/mesh/{home,story,race,gacha,uma}_motion.bin
  含标签 in00/in/in_end/out/end/loop/select_in/select_in_end/select_out/next_in 等；
  嵌套符号 mc_btn_* -> mc_ico_txt_btn_*/mc_frm_btn_*/mc_base_btn_*/mc_ico_btn_*/mc_txt_btn_*；
  关键帧为 (time,value) float 对；每实例带变换矩阵块（约 290 字节一组，175 处）。

## 扫描结论
- scan_cab.py 旧版查节点路径无效（CAB 名是 SerializedFile 内部名）
- scan_cab2.py 有 bugs（flags&0x40 未对齐），有效解块率仅 ~4.5%
- scan_cab3.py 修正 16 字节对齐后全量扫 41 卷 301371 bundle，0 条 CAB-a59071 / fl_footer
- APK 主包 xf8410/anthro-racehorse-game parts/main 合并 151166206B；builtin Data 4003 个为明文 SerializedFile，无 footer 符号；config 包仅 libs

## 待办
- 解析 *_motion.bin 嵌套实例表 -> 各按钮静态 x/y/rot/scale
- 按部件表+矩阵渲染底栏，替换 footer.png，出 v0.17

## 进展
- home_motion.bin 名字记录共 155 条（含标签 loop/select_in/select_in_end/select_out/next_in 与符号路径 mc_btn_home00、mc_ico_txt_btn_home00/mc_ico_btn_home00、.../mc_txt_btn_home00 等），偏移已可枚举。

- home_motion.bin 表项扫描：5 条带尺寸字段的记录（home_transforms.json）——mc_base_btn_home00 312x134、mc_ico_btn_home00 229x125、mc_txt_btn_home00 100x35、mc_ico_txt_btn_home00 229x141.3、mc_btn_home00 312x151.45，与 footer_parts.json 中部件尺寸吻合；字段(x,y)为元件宽高(注册点),需要再结合矩阵块求屏幕平移。

## 最终映射表 footer_layout_final.json
5 按钮槽位：编组强化(umamusume) x=-426 / 故事(story) x=-246 / 主页面(home) x=0 / 竞赛(race) x=246 / 扭蛋(gacha) x=426，y=-16。
各按钮绑定 *__transforms.json 记录与 footer_parts.json 部件：
- umamusume(编组强化) 4 条记录, 15 个部件
- story(故事) 4 条记录, 10 个部件
- home(主页面) 5 条记录, 13 个部件
- race(竞赛) 5 条记录, 12 个部件
- gacha(扭蛋) 7 条记录, 15 个部件
合计 25 条容器记录。


## v0.17 实现（官方精灵重建底栏）
- 数据源：uma-offline 已导出的官方 `ui/motion/pf_fl_footer_btn_{home,story,race,gacha,umamusume}00.motion.json` + `ui/slices/pf_fl_footer_btn_*00.json`（77 个官方部件，全部来自 bundle 4CAC5BL4FLNJVJ24XUCMF7G2N4GBMP6J 的 as_umeshparam_fl_footer_btn00 / as_uParam_*，见 footer_parts.json、*_transforms.json、footer_slices/）。
- 求值器（Python 移植 uma-offline UiMotion/UiEval）：修正 obj_matrix 的 scale 必须用关键帧绝对值（不能除以 base scale，否则 home_on00 被放大成 182×161）。
- 静态稳态：home 选中 = 根 local 0.25 的 in 求值 + 嵌套 `mc_mc_ico_btn_home00` 取 loop 稳态 T=1.0（旋转 ±0.74°、scale≈0.999）；其余 4 槽未选中 = 根 local 0.25 + 子 motion rest local 0.0333。
- 以官方截图 refs/home.jpg（1080×2378，底栏底边 y=2354 → design 偏移 434，繁中客户端）对齐校准：
  · 槽位中心 x=114/294/540/786/966，锚点 oy=1864，底板 180×112、底边=1920。
  · home 选中：home_off00 原生 229×125 @ (536,1832.5)；home_on00 原生 172×143 @ (536,1816.5)；txt_home_on 原生 100×35 @ (539,1892)。日服图集文字为 強化編成/ストーリー/ホーム/レース/ガチャ（参考截图为繁中 編組強化/故事/主頁面/競賽/轉蛋，精灵结构一致）。
  · 粉色马蹄铁徽标 utx_ico_badge_01（common 图集 52×56）：槽位+58，home 为 540+126；y=1804。
  · 未绘制动态活动角标（ico_champaign00 / ico_matomete00 / utx_ico_raceevent_00 等）与不可见的 home_on01 米色椭圆高亮。
- 输出：`app/src/main/assets/ui/footer_draw.json`（32 quads，含四角 UV：TL,TR,BR,BL，rotated 精灵按“存储为直立顺时针 90°”映射）；`footer_atlas.png`（解码官方图集，ASTC 不可用时回退）；`footer_badge.png`。MainActivity 新增 `drawQuadUV` 逐 quad 绘制，移除 footer.png。

## v0.18 修复（APK 真机底栏全黑）
- 现象：v0.17 真机截图中底栏 5 槽全部是不透明黑色剪影（alpha 轮廓正确、RGB 全黑），PNG 徽标与 4x4 ASTC 的育成按钮正常。
- 原因：底栏图集 tx_uTex_fl_footer_btn00_0_C 为 6x6 ASTC（1024²，467,856B = 171×171×16），其上传/采样在真机 GLES 环境异常，采样返回 (0,0,0,1)。
- 修复：MainActivity 底栏统一使用 `assets/ui/footer_atlas.png`（由官方 ASTC 无损解码的 1024² RGBA PNG，UV/几何/footer_draw.json 完全不变）；ASTC 仅作 PNG 缺失时的回退。

## v0.19 修复（PNG 纹理 V 方向）
- v0.17 真机截图中 PNG 徽标上下颠倒：证明 loadPng（GLUtils.texImage2D）上传的 Bitmap 顶行对应 GL 纹理 v=0（不翻转）。此前 footer.png/其它 PNG 的 v=1 在顶部约定与之相反。
- 重新导出 footer_draw.json：所有 UV 由 GL v 向上换算为 app PNG 采样 v_app = 1 - v（含 rotated 精灵四角）；底栏仅用 footer_atlas.png，不再回退 ASTC。
