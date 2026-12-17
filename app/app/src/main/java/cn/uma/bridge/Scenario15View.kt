package cn.uma.bridge

import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import cn.uma.bridge.game.Scenario15Data
import cn.uma.bridge.game.Scenario15Engine
import cn.uma.bridge.game.SkillItem
import java.util.Locale

/**
 * 剧本 15「朋、史解き　―午式駿大祭―」育成主画面（v0.37 实机版式重建）。
 *
 * 专属素材全部来自官方资源卷 016「atlas/singlemodescenariofesta」图集（112 个 sprite，
 * 已切片为 assets/ui/official/festa_*.png）、041「uianimation/flash/singlemode/festa」
 * 与 039「single/scenariofesta」，版式按官网实机截图（2026-10 新剧本页训练主画面）排布：
 *  顶部：トレーニング 标题 + 回合日历卡 + 進捗発表会まで + ジュニア級阶段条 + 目標条 + 体力条 + 絶好調
 *  舞台：演目稽古 Lv 粉色条 + 流鏑馬 横幅 + 左侧 演目 面板（5 演目 Lv/5 格演目槽/目標Lv）
 *        + 右侧支援角色圆头像列 + 底部 5 训练位（演目稽古为粉色方块，普通为绿圆训练钮）+ 決定 箭头 + 失敗率气泡
 *  底部：+gain 粉色蝴蝶结气泡行 + 橙字加值 + 蓝头属性条（F/E/D…排名徽章 + 数值/上限）+ スキルPt 独立列
 *  底栏：戻る / 休む / スキル / ログ / メニュー（官方白胶囊 + 方钮）
 *
 * 不含任何自绘圆角块 / GradientDrawable；底板、按钮、图标、文字底板全部使用官方 PNG。
 */
class Scenario15View(
    context: Context,
    private val data: Scenario15Data,
    private val onExit: () -> Unit,
    private val traineeName: String = "スペシャルウィーク",
    private val deckLabel: String = "默认全解锁 6 张",
    initialSeed: Long = System.currentTimeMillis(),
    private val deckEffects: List<cn.uma.bridge.game.SupportEffect> = emptyList(),
    private val skillCatalog: List<SkillItem> = emptyList(),
    private val traineeId: Int = 0,
) : FrameLayout(context) {

    private var engine = Scenario15Engine(data, initialSeed, traineeName, deckLabel, deckEffects, skillCatalog)
    private var selectedTrain = 0
    private var skillOverlay: FrameLayout? = null
    private var skillHeaderTv: TextView? = null
    private var skillAdapter: SkillRowAdapter? = null
    private var skillFilter: Int = -1
    private var logOverlay: FrameLayout? = null
    private var menuOverlay: FrameLayout? = null
    private var hallSaved: Boolean = false
    private val main = LinearLayout(context)

    private val statNames = arrayOf("スピード", "スタミナ", "パワー", "根性", "賢さ")
    private val trainLabels = arrayOf("スピード", "スタミナ", "パワー", "根性", "賢さ")
    private val trainingIconIds = intArrayOf(1, 5, 2, 3, 6)

    init {
        setBackgroundColor(Color.rgb(22, 26, 38))
        addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageBitmap(odOfficial(context, "bg_scenario15.jpg"))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(View(context).apply { setBackgroundColor(0x1AFFFFFF) }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        main.orientation = LinearLayout.VERTICAL
        odInsets(main)
        addView(main, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        refresh()
        post { main.requestApplyInsets() }
    }

    private fun dp(v: Float): Int = odCtx(context, v)

    private fun refresh() {
        selectedTrain = selectedTrain.coerceIn(0, 4)
        main.removeAllViews()
        buildTopHud()
        buildStage()
        buildBottomStats()
        buildFooter()
    }

    // ───────────────────────── 通用官方素材小部件 ─────────────────────────

    private fun officialImage(name: String, w: Int, h: Int, tint: Int? = null, scale: ImageView.ScaleType = ImageView.ScaleType.FIT_XY): ImageView =
        ImageView(context).apply {
            scaleType = scale
            setImageBitmap(odOfficial(context, name))
            if (tint != null) colorFilter = PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN)
        }.also {
            // 由调用方挂到容器上时再给 LayoutParams，这里不预设尺寸
        }

    private fun addOfficialFill(parent: FrameLayout, name: String, tint: Int? = null) {
        parent.addView(officialImage(name, 0, 0, tint), FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
    }

    private fun tv(text: String, size: Float, color: Int, bold: Boolean = true): TextView =
        odText(context, text, size, color, bold).apply { includeFontPadding = false }

    private fun pillButton(label: String, color: Int, green: Boolean, onClick: () -> Unit): FrameLayout =
        FrameLayout(context).apply {
            isClickable = true
            setOnClickListener { onClick() }
            addView(officialImage("common_utx_btn_skill_base_00_sl.png", 0, 0,
                if (green) Color.rgb(124, 201, 62) else null).apply {
                if (green) colorFilter = PorterDuffColorFilter(Color.rgb(124, 201, 62), PorterDuff.Mode.MULTIPLY)
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            addView(tv(label, 9.2f, color), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
                gravity = Gravity.CENTER
            })
        }

    private fun squareButton(label: String, iconName: String, onClick: () -> Unit): FrameLayout =
        FrameLayout(context).apply {
            isClickable = true
            setOnClickListener { onClick() }
            addView(officialImage("common_utx_btn_square_00_sl.png", 0, 0), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            if (iconName.isEmpty()) {
                addView(tv("≡", 16f, Color.rgb(86, 62, 44)), LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
                    topMargin = dp(-2f)
                })
            } else {
                addView(officialImage(iconName, 0, 0, null, ImageView.ScaleType.FIT_CENTER), LayoutParams(dp(19f), dp(16f), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
                    topMargin = dp(2f)
                })
            }
            addView(tv(label, 6.2f, Color.rgb(86, 62, 44)), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
                bottomMargin = dp(1f)
            })
        }

    private fun rankIndex(v: Int): Int = when {
        v >= 1000 -> 7
        v >= 800 -> 6
        v >= 600 -> 5
        v >= 450 -> 4
        v >= 300 -> 3
        v >= 200 -> 2
        v >= 100 -> 1
        else -> 0
    }

    private fun rankPlus(v: Int): Boolean = (v / 50) % 2 == 1

    // ───────────────────────── 顶部 HUD（実机 1080 宽比例 → 360dp） ─────────────────────────

    private fun buildTopHud() {
        val wrap = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        // 第 0 行：トレーニング 标题（左侧半透明黑条 + (i) 按钮）
        val head = FrameLayout(context)
        head.addView(View(context).apply { setBackgroundColor(0x66000000) }, LayoutParams(dp(176f), LayoutParams.MATCH_PARENT, Gravity.START))
        head.addView(tv("トレーニング", 13.5f, Color.WHITE).apply {
            setShadowLayer(1.5f, 0f, 1f, 0x66000000)
        }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT, Gravity.START or Gravity.CENTER_VERTICAL).apply {
            leftMargin = dp(7f)
        })
        head.addView(officialImage("common_utx_btn_info_01.png", 0, 0, null, ImageView.ScaleType.FIT_CENTER), LayoutParams(dp(15f), dp(16f), Gravity.START or Gravity.CENTER_VERTICAL).apply {
            leftMargin = dp(133f)
        })
        wrap.addView(head, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(20f)))

        // 主区：左侧日历 + 進捗 / 右侧阶段 + 目標 + 体力/干劲
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(3f), dp(1f), dp(3f), 0)
        }

        val left = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val remainToCheck = run {
            val next = data.schedule.map { it.turn }.firstOrNull { it >= engine.turn } ?: (data.turns.lastOrNull()?.turn ?: engine.turn)
            (next - engine.turn).coerceAtLeast(0)
        }
        // 回合日历卡：官方 festa utx_frm_festa_training_turn_bg_00（204×131）
        val cal = FrameLayout(context)
        addOfficialFill(cal, "festa_utx_frm_festa_training_turn_bg_00.png")
        cal.addView(tv("あと", 8.6f, Color.WHITE), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = dp(2f)
        })
        cal.addView(tv(remainToCheck.toString(), 20.5f, Color.rgb(198, 56, 134)), LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL or Gravity.TOP).apply {
            topMargin = dp(14f)
        })
        cal.addView(tv("ターン", 7.8f, Color.rgb(198, 66, 136)), LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL or Gravity.TOP).apply {
            topMargin = dp(31f); leftMargin = dp(20f)
        })
        left.addView(cal, LinearLayout.LayoutParams(dp(73f), dp(45f)))

        // 進捗発表会まで N ターン：官方粉色圆角按钮底板
        val progress = FrameLayout(context)
        addOfficialFill(progress, "festa_utx_frm_festa_training_target_bg_00.png")
        progress.addView(tv("進捗発表会まで\n${remainToCheck} ターン", 6.9f, Color.WHITE), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
            gravity = Gravity.CENTER
        })
        left.addView(progress, LinearLayout.LayoutParams(dp(72f), dp(24f)).apply { topMargin = dp(2f) })
        row.addView(left, LinearLayout.LayoutParams(dp(76f), LinearLayout.LayoutParams.WRAP_CONTENT))

        val right = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        // 阶段胶囊（ジュニア級 デビュー前）
        val stagePill = FrameLayout(context)
        addOfficialFill(stagePill, "festa_utx_frm_festa_act_lv_label_00_sl.png", Color.rgb(92, 122, 146))
        val yearLabel = when {
            engine.finished -> "育成終了"
            engine.turnInfo().year <= 1 -> "ジュニア級 デビュー前"
            engine.turnInfo().year == 2 -> "クラシック級"
            else -> "シニア級"
        }
        stagePill.addView(tv(yearLabel, 7.6f, Color.WHITE), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
            gravity = Gravity.CENTER_VERTICAL; leftMargin = dp(8f)
        })
        right.addView(stagePill, LinearLayout.LayoutParams(dp(112f), dp(14f)))

        // 目標条：官方 utx_frm_route_singlefesta_base_00_sl（312×92：黄标 + 粉块 + 白底）
        val goal = FrameLayout(context)
        addOfficialFill(goal, "festa_utx_frm_route_singlefesta_base_00_sl.png")
        goal.addView(tv("目標", 9.2f, Color.WHITE), LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.START or Gravity.CENTER_VERTICAL).apply {
            leftMargin = dp(40f)
        })
        val goalText = when {
            engine.finished -> "育成完了・${if (engine.isAllGreat()) "大成功" else "成功"}"
            engine.turnInfo().year <= 1 -> "ジュニア級メイクデビュー に出走"
            engine.turnInfo().year == 2 -> "クラシック級 目標レースに出走"
            else -> "シニア級 目標レースに出走"
        }
        goal.addView(tv(goalText, 8.4f, Color.rgb(92, 58, 38)).apply {
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT, Gravity.START or Gravity.CENTER_VERTICAL).apply {
            leftMargin = dp(106f); rightMargin = dp(36f)
        })
        val detailBtn = FrameLayout(context).apply {
            isClickable = true
            setOnClickListener { openLogOverlay() }
            addView(officialImage("common_utx_btn_skill_base_00_sl.png", 0, 0), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            addView(tv("詳細", 7.2f, Color.rgb(100, 96, 104)), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply { gravity = Gravity.CENTER })
        }
        goal.addView(detailBtn, LayoutParams(dp(30f), dp(18f), Gravity.END or Gravity.CENTER_VERTICAL).apply { rightMargin = dp(3f) })
        right.addView(goal, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(28f)).apply { topMargin = dp(1f) })

        // 体力条 + 干劲胶囊
        val statusRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val hpBox = FrameLayout(context)
        addOfficialFill(hpBox, "common_utx_frm_info_bg_00_sl.png")
        hpBox.addView(tv("体力", 8.2f, Color.rgb(108, 74, 52)), LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT, Gravity.START or Gravity.CENTER_VERTICAL).apply {
            leftMargin = dp(6f)
        })
        val hpTrack = FrameLayout(context)
        addOfficialFill(hpTrack, "common_utx_frm_list_base_05_sl.png", Color.rgb(228, 218, 230))
        val ratio = (engine.hp.toFloat() / engine.maxHp.coerceAtLeast(1)).coerceIn(0f, 1f)
        val hpColor = when {
            engine.hp < 30 -> Color.rgb(238, 96, 96)
            engine.hp < 60 -> Color.rgb(242, 179, 61)
            else -> Color.rgb(104, 201, 79)
        }
        hpTrack.addView(View(context).apply {
            background = odBg(context, "common_utx_frm_btnstatus_00_sl.png", hpColor)
        }, FrameLayout.LayoutParams(0, FrameLayout.LayoutParams.MATCH_PARENT).apply {
            width = dp((118f * ratio).coerceAtLeast(2f))
        })
        hpBox.addView(hpTrack, LayoutParams(dp(122f), dp(8f), Gravity.START or Gravity.CENTER_VERTICAL).apply { leftMargin = dp(27f) })
        hpBox.addView(tv("${engine.hp} / ${engine.maxHp}", 7.8f, Color.WHITE).apply {
            setShadowLayer(1.4f, 0f, 1f, 0xFF2A6FB0.toInt())
        }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER).apply {
            leftMargin = dp(14f)
        })
        statusRow.addView(hpBox, LinearLayout.LayoutParams(0, dp(22f), 1f))

        val moto = FrameLayout(context)
        addOfficialFill(moto, "festa_utx_frm_festa_training_target_bg_00.png")
        val motoLabel = when (engine.motivation) {
            1 -> "絶不調"; 2 -> "不調"; 3 -> "普通"; 4 -> "好調"; else -> "絶好調"
        }
        moto.addView(tv("↑ $motoLabel", 8.2f, Color.WHITE).apply {
            setShadowLayer(1.2f, 0f, 1f, 0x66A0286A)
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply { gravity = Gravity.CENTER })
        statusRow.addView(moto, LinearLayout.LayoutParams(dp(70f), dp(22f)).apply { leftMargin = dp(4f) })
        right.addView(statusRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(22f)).apply { topMargin = dp(2f) })

        row.addView(right, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(4f) })
        wrap.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        main.addView(wrap, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
    }

    // ───────────────────────── 舞台：演目横幅 + 左侧演目栏 + 支援列 + 角色 + 训练钮 ─────────────────────────

    private fun buildStage() {
        val stage = FrameLayout(context)
        val p = engine.preview(selectedTrain)
        val act = engine.acts[selectedTrain]
        val def = data.acts[selectedTrain]

        // 背景 2D 立绘（官方 catalog/chara）
        val chara = odAsset(context, "catalog/chara/${traineeId}.png") ?: odAsset(context, "catalog/chara/1001.png")
        if (chara != null) {
            stage.addView(ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageBitmap(chara)
            }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT).apply {
                leftMargin = dp(78f); rightMargin = dp(40f); topMargin = dp(36f); bottomMargin = dp(74f)
            })
        }

        // 演目稽古 Lv 粉色小条
        val ribbon = FrameLayout(context)
        addOfficialFill(ribbon, "festa_utx_frm_festa_listlabel_singlefesta_s_00_sl.png")
        ribbon.addView(tv("演目稽古 Lv${engine.trainingLevel()}", 8.4f, Color.WHITE), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
            gravity = Gravity.CENTER_VERTICAL; leftMargin = dp(8f)
        })
        stage.addView(ribbon, FrameLayout.LayoutParams(dp(128f), dp(15f), Gravity.TOP or Gravity.START).apply {
            leftMargin = dp(6f); topMargin = 0
        })

        // 当前演目横幅（粉色 + 官方 168×168 演目图标）
        val banner = FrameLayout(context)
        addOfficialFill(banner, "festa_utx_frm_festa_listlabel_singlefesta_s_00_sl.png")
        banner.addView(officialImage(String.format(Locale.US, "festa_utx_ico_festa_act_%02d.png", selectedTrain + 1), 0, 0, null, ImageView.ScaleType.FIT_CENTER),
            FrameLayout.LayoutParams(dp(25f), dp(25f), Gravity.START or Gravity.CENTER_VERTICAL).apply { leftMargin = dp(5f) })
        banner.addView(tv(def.name, 13.5f, Color.WHITE).apply {
            setShadowLayer(1.4f, 0f, 1f, 0x66A62B72)
        }, FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT, Gravity.START or Gravity.CENTER_VERTICAL).apply { leftMargin = dp(36f) })
        stage.addView(banner, FrameLayout.LayoutParams(dp(208f), dp(27f), Gravity.TOP or Gravity.START).apply {
            leftMargin = 0; topMargin = dp(14f)
        })

        // 左侧 演目 面板：官方 utx_frm_festa_act_frame_01_sl（206×480 粉头白底框）
        val side = FrameLayout(context)
        side.background = odBg(context, "festa_utx_frm_festa_act_frame_01_sl.png")
        val sideBody = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(3f), dp(4f), dp(3f), dp(5f))
        }
        val sideHead = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4f), 0, 0, 0)
        }
        sideHead.addView(tv("演目", 10.2f, Color.WHITE), LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        sideHead.addView(officialImage("common_utx_btn_info_01.png", 0, 0, null, ImageView.ScaleType.FIT_CENTER),
            LinearLayout.LayoutParams(dp(13f), dp(13f)).apply { leftMargin = dp(2f) })
        sideBody.addView(sideHead, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(24f)))
        for (i in 0 until 5) {
            val sel = i == selectedTrain
            val a = engine.acts[i]
            val item = FrameLayout(context).apply {
                isClickable = true
                setOnClickListener { selectedTrain = i; refresh() }
            }
            item.addView(officialImage(String.format(Locale.US, "festa_utx_ico_festa_act_%02d.png", i + 1), 0, 0, null, ImageView.ScaleType.FIT_CENTER),
                FrameLayout.LayoutParams(dp(20f), dp(20f), Gravity.START or Gravity.TOP).apply { leftMargin = dp(4f); topMargin = dp(6f) })
            val info = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(25f), dp(3f), 0, 0)
            }
            info.addView(tv("Lv ${a.level}", 8.4f, if (sel) Color.rgb(208, 60, 136) else Color.rgb(176, 98, 42)),
                LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
            val gauge = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            for (g in 0 until 5) {
                val filled = g < a.gauge.coerceIn(0, 5)
                val tint = when {
                    !filled -> Color.rgb(190, 184, 196)
                    sel -> Color.rgb(242, 92, 168)
                    else -> Color.rgb(248, 172, 42)
                }
                gauge.addView(officialImage("festa_utx_ico_festa_list_point_00.png", 0, 0, tint, ImageView.ScaleType.FIT_CENTER),
                    LinearLayout.LayoutParams(dp(8.4f), dp(8.4f)).apply { rightMargin = dp(0.9f) })
            }
            info.addView(gauge, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, dp(12f)).apply { topMargin = dp(1f) })
            item.addView(info, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            sideBody.addView(item, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(35f)))
        }
        sideBody.addView(View(context), LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        val goalLv = data.schedule.firstOrNull { it.turn >= engine.turn }?.need_act_level ?: 6
        val goalLvPill = FrameLayout(context)
        addOfficialFill(goalLvPill, "festa_utx_frm_festa_progress_00_sl.png", Color.rgb(226, 100, 172))
        goalLvPill.addView(tv("目標Lv $goalLv", 7.6f, Color.WHITE), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
            gravity = Gravity.CENTER
        })
        sideBody.addView(goalLvPill, LinearLayout.LayoutParams(dp(60f), dp(17f)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })
        side.addView(sideBody, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        stage.addView(side, FrameLayout.LayoutParams(dp(78f), dp(250f), Gravity.START or Gravity.TOP).apply {
            leftMargin = dp(2f); topMargin = dp(45f)
        })

        // 右侧支援角色圆头像列（官方支援卡完整卡面裁圆 + 官方演目小图标 + 官方气泡）
        val supports = deckEffects.filter { it.kind >= 1 }.take(5)
        if (supports.isNotEmpty()) {
            val supCol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            for ((idx, e) in supports.withIndex()) {
                val cell = FrameLayout(context)
                val avatar = ImageView(context).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    val bmp = odAsset(context, "catalog/support_card/${e.id}.webp")
                    if (bmp != null) setImageBitmap(bmp)
                    clipToOutline = true
                    outlineProvider = object : ViewOutlineProvider() {
                        override fun getOutline(view: View, outline: Outline) {
                            outline.setOval(0, 0, view.width, view.height)
                        }
                    }
                }
                cell.addView(avatar, FrameLayout.LayoutParams(dp(36f), dp(36f), Gravity.CENTER_HORIZONTAL or Gravity.TOP))
                val actIcon = if (e.axis in 0..4) e.axis + 1 else (idx % 5) + 1
                cell.addView(officialImage(String.format(Locale.US, "festa_utx_ico_festa_act_%02d.png", actIcon), 0, 0, null, ImageView.ScaleType.FIT_CENTER),
                    FrameLayout.LayoutParams(dp(14f), dp(14f), Gravity.START or Gravity.TOP).apply { leftMargin = dp(3f); topMargin = dp(1f) })
                cell.addView(officialImage("common_utx_frm_list_base_05_sl.png", 0, 0, Color.rgb(78, 170, 240)),
                    FrameLayout.LayoutParams(dp(28f), dp(4f), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(0f) })
                val bubble = FrameLayout(context)
                addOfficialFill(bubble, "festa_utx_frm_festa_advice_balloon_00.png", Color.rgb(30, 155, 240))
                bubble.addView(tv("!", 9.5f, Color.WHITE), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply { gravity = Gravity.CENTER })
                cell.addView(bubble, FrameLayout.LayoutParams(dp(19f), dp(17f), Gravity.END or Gravity.BOTTOM).apply { rightMargin = dp(2f); bottomMargin = dp(4f) })
                supCol.addView(cell, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(45f)))
            }
            stage.addView(supCol, FrameLayout.LayoutParams(dp(44f), LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply {
                rightMargin = dp(1f); topMargin = dp(52f)
            })
        }

        // 底部：5 个训练位（普通=官方绿圆底+官方 on/off 图标；演目稽古=官方粉色方块+官方 168 图标）
        val trainHolder = FrameLayout(context)
        val trainRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            setPadding(dp(3f), 0, dp(3f), dp(1f))
        }
        for (i in 0 until 5) {
            val sel = i == selectedTrain
            val a = engine.acts[i]
            val isKeiko = sel && p.keiko
            val slot = FrameLayout(context).apply {
                isClickable = true
                setOnClickListener {
                    if (sel && !engine.finished) {
                        engine.train(i)
                        refresh()
                    } else {
                        selectedTrain = i
                        refresh()
                    }
                }
            }
            if (isKeiko) {
                val box = FrameLayout(context)
                addOfficialFill(box, "festa_utx_frm_festa_training_target_bg_00.png")
                box.addView(officialImage(String.format(Locale.US, "festa_utx_ico_festa_acttraining_command_%d_01.png", 5101 + i), 0, 0, null, ImageView.ScaleType.FIT_CENTER),
                    FrameLayout.LayoutParams(dp(31f), dp(31f), Gravity.CENTER_HORIZONTAL or Gravity.TOP).apply { topMargin = dp(3f) })
                box.addView(officialImage(String.format(Locale.US, "festa_utx_ico_festa_acttraining_obtain_%02d.png", i), 0, 0, null, ImageView.ScaleType.FIT_CENTER),
                    FrameLayout.LayoutParams(dp(12f), dp(12f), Gravity.START or Gravity.BOTTOM).apply { leftMargin = dp(3f); bottomMargin = dp(12f) })
                box.addView(tv("${data.acts[i].name} Lv${a.level}", 7.2f, Color.WHITE).apply { setShadowLayer(1.2f, 0f, 1f, 0x66A62B72) },
                    FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(2f); gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL })
                slot.addView(box, FrameLayout.LayoutParams(dp(50f), dp(50f), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(2f) })
            } else {
                val circle = FrameLayout(context)
                addOfficialFill(circle, "singlemode_base_training_01.png")
                circle.addView(officialImage(String.format(Locale.US, "singlemode_training_%s_001%02d.png", if (sel) "on" else "off", trainingIconIds[i]), 0, 0, null, ImageView.ScaleType.FIT_CENTER),
                    FrameLayout.LayoutParams(dp(36f), dp(36f), Gravity.CENTER_HORIZONTAL or Gravity.TOP).apply { topMargin = dp(3f) })
                circle.addView(tv("${trainLabels[i]}\nLv${a.level}", 7.6f, Color.WHITE).apply {
                    gravity = Gravity.CENTER
                    setShadowLayer(1.4f, 0f, 1f, 0xFF3E8C1A.toInt())
                }, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
                    bottomMargin = dp(4f)
                })
                slot.addView(circle, FrameLayout.LayoutParams(dp(50f), dp(50f), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(2f) })
            }
            if (sel) {
                val dec = FrameLayout(context)
                addOfficialFill(dec, "festa_utx_eff_festa_rise_arrow_00.png")
                dec.addView(tv("決定", 8.4f, Color.WHITE).apply {
                    setShadowLayer(1.3f, 0f, 1f, 0xAA8A4A12.toInt())
                }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply { gravity = Gravity.CENTER })
                slot.addView(dec, FrameLayout.LayoutParams(dp(36f), dp(16f), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = 0 })
            }
            trainRow.addView(slot, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        }
        trainHolder.addView(trainRow, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(72f), Gravity.BOTTOM))

        // 失敗率蓝色气泡（官方 single_utx_frm_turncount_balloon_00_sl）
        val bubble = FrameLayout(context)
        addOfficialFill(bubble, "single_utx_frm_turncount_balloon_00_sl.png", if (p.failRate <= 0f) Color.rgb(30, 155, 240) else Color.rgb(226, 92, 92))
        bubble.addView(tv("失敗率 ${String.format(Locale.US, "%.0f", p.failRate)}%", 8.6f, Color.WHITE), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
            gravity = Gravity.CENTER
        })
        stage.addView(bubble, FrameLayout.LayoutParams(dp(88f), dp(21f), Gravity.BOTTOM or Gravity.START).apply {
            leftMargin = dp(8f); bottomMargin = dp(78f)
        })

        if (engine.finished) {
            val fin = tv("育成結束・${if (engine.isAllGreat()) "大成功" else "成功"}　タップしてもう一度", 9.0f, Color.WHITE).apply {
                gravity = Gravity.CENTER
                setPadding(dp(8f), dp(5f), dp(8f), dp(5f))
                background = odBg(context, "festa_utx_frm_festa_act_detail_05_sl.png")
                isClickable = true
                setOnClickListener {
                    engine = Scenario15Engine(data, System.currentTimeMillis(), traineeName, deckLabel, deckEffects, skillCatalog)
                    hallSaved = false; selectedTrain = 0; refresh()
                }
            }
            trainHolder.addView(fin, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
                topMargin = dp(140f); leftMargin = dp(20f); rightMargin = dp(20f)
            })
        }

        stage.addView(trainHolder, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(74f), Gravity.BOTTOM))
        main.addView(stage, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
    }

    // ───────────────────────── 底部属性区块：粉色 gain 气泡 + 橙字 + 蓝头属性面板 ─────────────────────────

    private fun buildBottomStats() {
        val wrap = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val p = engine.preview(selectedTrain)

        // +gain 粉色蝴蝶结气泡行（6 个：5 属性 + スキルPt）
        val gainRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4f), 0, dp(4f), 0)
        }
        for (i in 0 until 6) {
            val isSp = i == 5
            val g = if (isSp) p.spGain else p.gains.getOrElse(i) { 0 }
            val pill = FrameLayout(context)
            addOfficialFill(pill, "festa_utx_frm_festa_training_target_bg_00.png")
            pill.addView(tv("+$g", 9.8f, Color.WHITE).apply {
                setShadowLayer(1.4f, 0f, 1f, 0xCCC03278.toInt())
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply { gravity = Gravity.CENTER })
            if (isSp) gainRow.addView(pill, LinearLayout.LayoutParams(dp(46f), dp(19f)).apply { leftMargin = dp(2f) })
            else gainRow.addView(pill, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { leftMargin = dp(2f) })
        }
        wrap.addView(gainRow, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(20f)))

        // 橙色大字加值行
        val orgRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(4f), 0, dp(4f), 0)
        }
        for (i in 0 until 6) {
            val isSp = i == 5
            val g = if (isSp) p.spGain else p.gains.getOrElse(i) { 0 }
            val t = tv(if (g > 0) "+$g" else "", 10.6f, Color.rgb(255, 150, 12)).apply {
                gravity = Gravity.CENTER
                setShadowLayer(1.5f, 0f, 1f, 0xCCFFFFFF.toInt())
            }
            if (isSp) orgRow.addView(t, LinearLayout.LayoutParams(dp(46f), dp(13f)).apply { leftMargin = dp(2f) })
            else orgRow.addView(t, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { leftMargin = dp(2f) })
        }
        wrap.addView(orgRow, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(13f)))

        // 属性面板：蓝色表头 + 白色数值格
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(3f), 0, dp(3f), dp(2f))
        }
        val headRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val valRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        for (i in 0 until 6) {
            val isSp = i == 5
            // 表头
            val hcell = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                background = odBg(context, "common_utx_frm_btnstatus_00_sl.png", Color.rgb(78, 155, 234))
            }
            if (isSp) {
                hcell.addView(tv("スキルPt", 6.3f, Color.WHITE))
            } else {
                hcell.addView(officialImage(String.format(Locale.US, "common_utx_ico_charastatus_w_%02d.png", i), 0, 0, null, ImageView.ScaleType.FIT_CENTER),
                    LinearLayout.LayoutParams(dp(9f), dp(9f)).apply { rightMargin = dp(1.2f) })
                hcell.addView(tv(statNames[i], 6.5f, Color.WHITE))
            }
            // 数值格
            val vcell = FrameLayout(context).apply {
                background = odBg(context, "common_utx_frm_info_bg_00_sl.png")
                alpha = 0.96f
            }
            if (isSp) {
                vcell.addView(tv(engine.skillPt.toString(), 14f, Color.rgb(122, 74, 46)), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply { gravity = Gravity.CENTER })
            } else {
                val val0 = engine.stats.getOrElse(i) { 0 }
                vcell.addView(officialImage(String.format(Locale.US, "common_utx_ico_statusrank_%02d.png", rankIndex(val0)), 0, 0, null, ImageView.ScaleType.FIT_CENTER),
                    FrameLayout.LayoutParams(dp(14f), dp(17f), Gravity.START or Gravity.CENTER_VERTICAL).apply { leftMargin = dp(2f) })
                if (rankPlus(val0)) {
                    vcell.addView(tv("+", 6.8f, Color.rgb(126, 70, 180)), FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.TOP).apply {
                        leftMargin = dp(12f); topMargin = dp(1f)
                    })
                }
                vcell.addView(tv(val0.toString(), 13.4f, Color.rgb(122, 74, 46)), FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.START or Gravity.TOP).apply {
                    leftMargin = dp(19f); topMargin = dp(2f)
                })
                vcell.addView(tv("/${data.statsCap.getOrElse(i) { 1800 }}", 6.4f, Color.rgb(144, 108, 84)), FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.START or Gravity.BOTTOM).apply {
                    leftMargin = dp(21f); bottomMargin = dp(2f)
                })
            }
            if (isSp) {
                headRow.addView(hcell, LinearLayout.LayoutParams(dp(46f), dp(16f)).apply { leftMargin = dp(1f) })
                valRow.addView(vcell, LinearLayout.LayoutParams(dp(46f), dp(29f)).apply { leftMargin = dp(1f) })
            } else {
                headRow.addView(hcell, LinearLayout.LayoutParams(0, dp(16f), 1f).apply { leftMargin = dp(1f) })
                valRow.addView(vcell, LinearLayout.LayoutParams(0, dp(29f), 1f).apply { leftMargin = dp(1f); topMargin = dp(1f) })
            }
        }
        panel.addView(headRow, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(16f)))
        panel.addView(valRow, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(30f)))
        wrap.addView(panel, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(48f)))
        main.addView(wrap, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(81f)))
    }

    // ───────────────────────── 底栏：戻る / 休む / スキル / ログ / メニュー ─────────────────────────

    private fun buildFooter() {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4f), dp(1f), dp(4f), dp(2f))
        }
        val back = pillButton("戻る", Color.rgb(84, 54, 38), false) { onExit() }
        row.addView(back, LinearLayout.LayoutParams(dp(56f), dp(29f)).apply { leftMargin = dp(3f); rightMargin = dp(3f) })
        val rest = pillButton("休む", Color.WHITE, true) { if (!engine.finished) { engine.rest(); refresh() } }
        row.addView(rest, LinearLayout.LayoutParams(dp(84f), dp(29f)).apply { leftMargin = dp(3f); rightMargin = dp(3f) })
        val skill = pillButton("スキル", Color.rgb(84, 54, 38), false) { openSkillOverlay() }
        row.addView(skill, LinearLayout.LayoutParams(dp(74f), dp(29f)).apply { leftMargin = dp(3f); rightMargin = dp(3f) })
        val log = squareButton("ログ", "common_utx_ico_log_00.png") { openLogOverlay() }
        row.addView(log, LinearLayout.LayoutParams(dp(54f), dp(31f)).apply { leftMargin = dp(3f); rightMargin = dp(3f) })
        val menu = squareButton("メニュー", "") { openMenuOverlay() }
        row.addView(menu, LinearLayout.LayoutParams(dp(54f), dp(31f)).apply { leftMargin = dp(3f); rightMargin = dp(3f) })
        main.addView(row, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(35f)))
    }

    private fun openMenuOverlay() {
        if (menuOverlay != null) return
        val ov = FrameLayout(context).apply { isClickable = true }
        addView(ov, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        menuOverlay = ov
        ov.addView(View(context).apply { setBackgroundColor(0x88000000.toInt()) }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
            background = odBg(context, "common_utx_frm_info_bg_00_sl.png")
        }
        val head = FrameLayout(context)
        head.addView(officialImage("festa_utx_frm_festa_detail_header_04_sl.png", 0, 0), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        head.addView(tv("メニュー", 13f, Color.WHITE), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
            gravity = Gravity.CENTER_VERTICAL; leftMargin = dp(12f)
        })
        panel.addView(head, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(34f)))
        fun close() { val o = menuOverlay ?: return; menuOverlay = null; try { removeView(o) } catch (_: Throwable) {} }
        val items = listOf<Pair<String, () -> Unit>>(
            "外出" to { if (!engine.finished) engine.outing(); close(); refresh() },
            "目標レース" to { if (!engine.finished) engine.race(); close(); refresh() },
            "教え改派（${data.acts[selectedTrain].name}）" to { engine.cycleAdvice(selectedTrain); close(); refresh() },
            "詳細ログ" to { close(); openLogOverlay() },
            "スキル習得" to { close(); openSkillOverlay() },
            "閉じる" to { close() }
        )
        for ((label, fn) in items) {
            val b = FrameLayout(context).apply {
                isClickable = true
                setOnClickListener { fn() }
                addView(officialImage("common_utx_btn_skill_base_00_sl.png", 0, 0), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
                addView(tv(label, 10f, Color.rgb(84, 54, 38)), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply { gravity = Gravity.CENTER })
            }
            panel.addView(b, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(34f)).apply { topMargin = dp(3f) })
        }
        ov.addView(panel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER).apply {
            leftMargin = dp(28f); rightMargin = dp(28f)
        })
    }

    private fun openLogOverlay() {
        if (logOverlay != null) return
        val ov = FrameLayout(context).apply { isClickable = true }
        addView(ov, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        logOverlay = ov
        buildLogOverlay()
    }

    private fun closeLogOverlay() {
        val ov = logOverlay ?: return
        logOverlay = null
        try { removeView(ov) } catch (_: Throwable) {}
    }

    private fun buildLogOverlay() {
        val ov = logOverlay ?: return
        ov.removeAllViews()
        ov.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageBitmap(odOfficial(context, "bg_classroom.jpg"))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        ov.addView(View(context).apply { setBackgroundColor(0x88000000.toInt()) }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8f), dp(6f), dp(8f), dp(8f))
            background = odBg(context, "common_utx_frm_info_bg_00_sl.png")
        }
        val head = FrameLayout(context)
        head.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(odOfficial(context, "singlestart_utx_frm_status_common_header_00_sl.png"))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        head.addView(odText(context, "ログ・詳細情報", 13.5f, Color.rgb(58, 46, 36), true).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14f), 0, dp(46f), 0)
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        head.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(odOfficial(context, "home_utx_ico_history_back_00.png"))
            setPadding(dp(5f), dp(5f), dp(5f), dp(5f))
            isClickable = true
            setOnClickListener { closeLogOverlay() }
        }, LayoutParams(dp(40f), dp(40f), Gravity.END or Gravity.CENTER_VERTICAL))
        panel.addView(head, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(40f)))
        panel.addView(odText(
            context,
            "得意${engine.permDeyilv}　友${engine.permFriendship}%　靈${engine.permHintRate}%　賽${engine.permRaceBonus}%　助${engine.assistSupportLeft}　轉${engine.fusionStage}",
            9f, Color.rgb(84, 72, 60), true
        ).apply { setPadding(dp(4f), dp(4f), dp(4f), dp(2f)) })
        val scroll = ScrollView(context)
        val lines = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(4f), 0, dp(4f), dp(4f)) }
        for (line in engine.recentLogs(24)) {
            lines.addView(odText(context, line, 9f, Color.rgb(64, 60, 56), false).apply {
                setPadding(0, dp(2f), 0, dp(2f))
            })
        }
        scroll.addView(lines)
        panel.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        ov.addView(panel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
            setMargins(dp(8f), dp(34f), dp(8f), dp(34f))
        })
    }

    private fun openSkillOverlay() {
        if (skillOverlay != null) return
        val ov = FrameLayout(context).apply { isClickable = true }
        addView(ov, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        skillOverlay = ov
        buildSkillOverlay()
    }

    private fun closeSkillOverlay() {
        val ov = skillOverlay ?: return
        skillOverlay = null
        skillHeaderTv = null
        skillAdapter = null
        try { removeView(ov) } catch (_: Throwable) {}
    }

    private fun buildSkillOverlay() {
        val ov = skillOverlay ?: return
        ov.removeAllViews()
        ov.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageBitmap(odOfficial(context, "bg_scenario15.jpg"))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            odInsets(this)
            setPadding(dp(8f), dp(6f), dp(8f), dp(8f))
            background = odBg(context, "common_utx_frm_info_bg_00_sl.png")
        }
        ov.addView(panel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
            setMargins(dp(6f), dp(4f), dp(6f), dp(6f))
        })
        val head = FrameLayout(context)
        head.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(odOfficial(context, "singlestart_utx_frm_status_common_header_00_sl.png"))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        val title = odText(context, "", 14f, Color.rgb(58, 46, 36), true).apply {
            gravity = Gravity.CENTER_VERTICAL
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(14f), 0, dp(46f), 0)
        }
        skillHeaderTv = title
        head.addView(title, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        head.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(odOfficial(context, "home_utx_ico_history_back_00.png"))
            setPadding(dp(5f), dp(5f), dp(5f), dp(5f))
            isClickable = true
            setOnClickListener { closeSkillOverlay() }
        }, LayoutParams(dp(42f), dp(42f), Gravity.END or Gravity.CENTER_VERTICAL))
        panel.addView(head, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(42f)))

        val summary = odText(context, "", 9.2f, Color.rgb(84, 72, 60), true).apply {
            setPadding(dp(4f), dp(4f), dp(4f), dp(3f))
            maxLines = 2
        }
        panel.addView(summary)

        val filters = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val chips = listOf("全部" to -1, "速度" to 1, "加速" to 2, "回復" to 3, "其他" to 0)
        val listRef = arrayOfNulls<ListView>(1)
        fun updateHeader() {
            val sp = engine.skillPt
            val counts = IntArray(4) { engine.learnedSkillCount(it) }
            title.text = "技能習得　SP $sp　已習得 ${engine.learnedSkillIds().size}"
            summary.text = "速度 ${counts[1]} / 加速 ${counts[2]} / 回復 ${counts[3]} / 其他 ${counts[0]}　支援卡固有116 按已習得技能數生效"
            listRef[0]?.invalidateViews()
        }
        for ((label, value) in chips) {
            val selected = skillFilter == value
            val chip = FrameLayout(context).apply {
                isClickable = true
                setOnClickListener {
                    skillFilter = value
                    val list = listRef[0] ?: return@setOnClickListener
                    val filtered = filterSkills()
                    val ad = SkillRowAdapter(context, filtered, engine) { sk ->
                        if (engine.isSkillLearned(sk.id)) {
                            Toast.makeText(context, "已習得：${sk.name}", Toast.LENGTH_SHORT).show()
                        } else if (engine.skillPt >= sk.cost) {
                            if (engine.learnSkill(sk.id)) {
                                refresh()
                                updateHeader()
                            }
                        } else {
                            Toast.makeText(context, "SP不足：需要 ${sk.cost}，当前 ${engine.skillPt}", Toast.LENGTH_SHORT).show()
                        }
                    }
                    skillAdapter = ad
                    list.adapter = ad
                    buildSkillOverlay()
                }
            }
            chip.addView(ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_XY
                setImageBitmap(odOfficial(context, if (selected) "home_utx_btn_s_04_sl.png" else "home_utx_btn_home_sub_02.png"))
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            chip.addView(odText(context, label, 10.5f, if (selected) Color.WHITE else Color.rgb(72, 60, 72), true).apply {
                gravity = Gravity.CENTER
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            filters.addView(chip, LinearLayout.LayoutParams(0, dp(34f), 1f).apply {
                leftMargin = dp(2f); rightMargin = dp(2f)
            })
        }
        panel.addView(filters, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(3f)
        })

        val list = ListView(context).apply {
            divider = null
            setSelector(android.R.color.transparent)
            setCacheColorHint(Color.TRANSPARENT)
            setBackgroundColor(Color.TRANSPARENT)
            clipToPadding = false
            setPadding(0, dp(4f), 0, dp(4f))
        }
        listRef[0] = list
        val ad = SkillRowAdapter(context, filterSkills(), engine) { sk ->
            if (engine.isSkillLearned(sk.id)) {
                Toast.makeText(context, "已習得：${sk.name}", Toast.LENGTH_SHORT).show()
            } else if (engine.skillPt >= sk.cost) {
                if (engine.learnSkill(sk.id)) {
                    refresh()
                    updateHeader()
                }
            } else {
                Toast.makeText(context, "SP不足：需要 ${sk.cost}，当前 ${engine.skillPt}", Toast.LENGTH_SHORT).show()
            }
        }
        skillAdapter = ad
        list.adapter = ad
        panel.addView(list, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        updateHeader()
    }

    private fun filterSkills(): List<SkillItem> {
        val f = skillFilter
        val base = skillCatalog.sortedWith(compareBy<SkillItem> { engine.isSkillLearned(it.id) }.thenBy { it.cost }.thenBy { it.id })
        return if (f < 0) base else base.filter { it.kind == f }
    }
}

/** 技能列表行：官方白瓷片底板 + 官方 CDN 技能图标（catalog/skill/<icon_id>.webp） */
private class SkillRowAdapter(
    private val ctx: Context,
    private val items: List<SkillItem>,
    private val engine: Scenario15Engine,
    private val onLearn: (SkillItem) -> Unit,
) : BaseAdapter() {
    override fun getCount(): Int = items.size
    override fun getItem(position: Int): Any = items[position]
    override fun getItemId(position: Int): Long = items[position].id.toLong()

    override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup?): View {
        val d = ctx.resources.displayMetrics.density
        val sk = items[position]
        val learned = engine.isSkillLearned(sk.id)
        val row = FrameLayout(ctx)
        row.minimumHeight = (58f * d).toInt()
        row.addView(ImageView(ctx).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(odOfficial(ctx, "home_utx_btn_home_sub_00.png"))
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        row.addView(ImageView(ctx).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(odAsset(ctx, sk.iconAsset))
        }, FrameLayout.LayoutParams((46f * d).toInt(), (46f * d).toInt(), Gravity.START or Gravity.CENTER_VERTICAL).apply {
            leftMargin = (8f * d).toInt()
        })

        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }
        col.addView(TextView(ctx).apply {
            text = sk.name
            textSize = 11f
            setTextColor(Color.rgb(58, 46, 38))
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            includeFontPadding = false
        })
        col.addView(TextView(ctx).apply {
            text = sk.desc.replace("\n", " ")
            textSize = 8.2f
            setTextColor(Color.rgb(104, 94, 84))
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            includeFontPadding = false
            setPadding(0, (2f * d).toInt(), 0, 0)
        })
        row.addView(col, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT).apply {
            leftMargin = (60f * d).toInt(); rightMargin = (70f * d).toInt()
        })

        val badge = TextView(ctx).apply {
            text = if (learned) "已習得" else "SP ${sk.cost}"
            textSize = 10f
            gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            includeFontPadding = false
            setTextColor(Color.WHITE)
            background = odBg(ctx, "common_utx_frm_btnstatus_00_sl.png", when {
                learned -> Color.rgb(62, 152, 86)
                engine.skillPt >= sk.cost -> Color.rgb(84, 132, 198)
                else -> Color.rgb(166, 170, 178)
            })
            setPadding((6f * d).toInt(), (3f * d).toInt(), (6f * d).toInt(), (3f * d).toInt())
        }
        row.addView(badge, FrameLayout.LayoutParams((58f * d).toInt(), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.CENTER_VERTICAL).apply {
            rightMargin = (8f * d).toInt()
        })

        val kind = TextView(ctx).apply {
            text = sk.kindLabel
            textSize = 7.8f
            setTextColor(Color.rgb(128, 116, 106))
            gravity = Gravity.CENTER
            includeFontPadding = false
        }
        row.addView(kind, FrameLayout.LayoutParams((58f * d).toInt(), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.BOTTOM).apply {
            rightMargin = (8f * d).toInt(); bottomMargin = (5f * d).toInt()
        })

        row.isClickable = true
        row.setOnClickListener { onLearn(sk) }
        return row
    }
}
