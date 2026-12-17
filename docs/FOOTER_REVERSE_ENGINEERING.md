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
