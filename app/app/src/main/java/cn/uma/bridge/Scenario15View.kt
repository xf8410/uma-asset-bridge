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

    private fun pillButton(label: String, color: Int, green: Boolean, size: Float = 11.0f, onClick: () -> Unit): FrameLayout =
        FrameLayout(context).apply {
            isClickable = true
            setOnClickListener { onClick() }
            addView(officialImage("common_utx_btn_skill_base_00_sl.png", 0, 0,
                if (green) Color.rgb(124, 201, 62) else null).apply {
                if (green) colorFilter = PorterDuffColorFilter(Color.rgb(124, 201, 62), PorterDuff.Mode.MULTIPLY)
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            addView(tv(label, size, color), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
                gravity = Gravity.CENTER
            })
        }

    private fun squareButton(label: String, iconName: String, onClick: () -> Unit): FrameLayout =
        FrameLayout(context).apply {
            isClickable = true
            setOnClickListener { onClick() }
            addView(officialImage("common_utx_btn_square_00_sl.png", 0, 0), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            if (iconName.isEmpty()) {
                addView(tv("≡", 19f, Color.rgb(86, 54, 30)), LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
                    topMargin = dp(-2f)
                })
            } else {
                addView(officialImage(iconName, 0, 0, null, ImageView.ScaleType.FIT_CENTER), LayoutParams(dp(18f), dp(15f), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
                    topMargin = dp(2f)
                })
            }
            addView(tv(label, 7.2f, Color.rgb(86, 54, 30)), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
                bottomMargin = dp(2.8f)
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

        // 第 0 行：官方 festa 标题条（斜切紫灰条+菱形渐变）+ トレーニング + (i)
        val head = FrameLayout(context)
        head.addView(officialImage("festa_ui_header_title.png", 0, 0, null, ImageView.ScaleType.FIT_XY),
            LayoutParams(dp(112f), dp(19f), Gravity.START or Gravity.CENTER_VERTICAL))
        head.addView(tv("トレーニング", 16.0f, Color.WHITE).apply {
            setShadowLayer(1.6f, 0f, 1f, 0x99000000.toInt())
        }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT, Gravity.START or Gravity.CENTER_VERTICAL).apply {
            leftMargin = dp(8f)
        })
        head.addView(officialImage("common_utx_btn_info_01.png", 0, 0, null, ImageView.ScaleType.FIT_CENTER),
            LayoutParams(dp(17f), dp(17f), Gravity.START or Gravity.CENTER_VERTICAL).apply { leftMargin = dp(102f) })
        wrap.addView(head, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(20f)))

        // 主区：左侧日历 + 進捗 / 右侧阶段 + 目標 + 体力/干劲
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(4f), dp(1f), dp(4f), 0)
        }

        val left = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val remainToCheck = run {
            val next = data.schedule.map { it.turn }.firstOrNull { it >= engine.turn } ?: (data.turns.lastOrNull()?.turn ?: engine.turn)
            (next - engine.turn).coerceAtLeast(0)
        }
        // 回合日历卡：官方 turn_bg_00（204×131）+ 大号回合数字 / 小号ターン
        val cal = FrameLayout(context)
        addOfficialFill(cal, "festa_utx_frm_festa_training_turn_bg_00.png")
        cal.addView(tv("あと", 10.6f, Color.WHITE), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = dp(1f)
        })
        cal.addView(tv(remainToCheck.toString(), 30.5f, Color.rgb(176, 58, 138)), LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START).apply {
            leftMargin = dp(9f); topMargin = dp(10f)
        })
        cal.addView(tv("ターン", 10.2f, Color.rgb(190, 72, 142)), LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply {
            rightMargin = dp(5f); topMargin = dp(26f)
        })
        left.addView(cal, LinearLayout.LayoutParams(dp(70f), dp(45f)))

        // 進捗発表会まで N ターン：官方粉渐变卡 + 两行白字（主行大）
        val progress = FrameLayout(context)
        addOfficialFill(progress, "festa_utx_frm_festa_training_target_bg_00.png")
        val pcol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        pcol.addView(tv("進捗発表会まで", 9.0f, Color.WHITE).apply { setShadowLayer(1.2f, 0f, 1f, 0xCCA0286A.toInt()) }, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        pcol.addView(tv("${remainToCheck} ターン", 11.4f, Color.WHITE).apply { setShadowLayer(1.2f, 0f, 1f, 0xCCA0286A.toInt()) }, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        progress.addView(pcol, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply { gravity = Gravity.CENTER })
        left.addView(progress, LinearLayout.LayoutParams(dp(68f), dp(27f)).apply { topMargin = dp(1f) })
        row.addView(left, LinearLayout.LayoutParams(dp(72f), LinearLayout.LayoutParams.WRAP_CONTENT))

        val right = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        // 阶段标签：官方浅色胶囊染半透明深灰 + 白字（不是实心蓝条）
        val stagePill = FrameLayout(context)
        addOfficialFill(stagePill, "festa_utx_frm_festa_act_lv_label_00_sl.png", Color.argb(78, 52, 62, 58))
        val yearLabel = when {
            engine.finished -> "育成終了"
            engine.turnInfo().year <= 1 -> "ジュニア級 デビュー前"
            engine.turnInfo().year == 2 -> "クラシック級"
            else -> "シニア級"
        }
        stagePill.addView(tv(yearLabel, 10.2f, Color.WHITE).apply {
            setShadowLayer(1.4f, 0f, 1f, 0xCC1E2A24.toInt())
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
            gravity = Gravity.CENTER_VERTICAL; leftMargin = dp(8f)
        })
        right.addView(stagePill, LinearLayout.LayoutParams(dp(118f), dp(15f)))

        // 目標条：官方 utx_frm_route_singlefesta_base_00_sl（312×92）
        val goal = FrameLayout(context)
        addOfficialFill(goal, "festa_utx_frm_route_singlefesta_base_00_sl.png")
        goal.addView(tv("目標", 11.2f, Color.WHITE).apply {
            setShadowLayer(1.2f, 0f, 1f, 0x66A0286A.toInt())
        }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.START or Gravity.CENTER_VERTICAL).apply {
            leftMargin = dp(38f)
        })
        val goalText = when {
            engine.finished -> "育成完了・${if (engine.isAllGreat()) "大成功" else "成功"}"
            engine.turnInfo().year <= 1 -> "ジュニア級メイクデビュー に出走"
            engine.turnInfo().year == 2 -> "クラシック級 目標レースに出走"
            else -> "シニア級 目標レースに出走"
        }
        goal.addView(tv(goalText, 9.8f, Color.rgb(92, 58, 38)).apply {
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT, Gravity.START or Gravity.CENTER_VERTICAL).apply {
            leftMargin = dp(88f); rightMargin = dp(36f)
        })
        val detailBtn = FrameLayout(context).apply {
            isClickable = true
            setOnClickListener { openLogOverlay() }
            addView(officialImage("common_utx_btn_skill_base_00_sl.png", 0, 0), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            addView(tv("詳細", 9.8f, Color.rgb(92, 64, 44)), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply { gravity = Gravity.CENTER })
        }
        goal.addView(detailBtn, LayoutParams(dp(34f), dp(21f), Gravity.END or Gravity.CENTER_VERTICAL).apply { rightMargin = dp(3f) })
        right.addView(goal, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(32f)).apply { topMargin = dp(1f) })

        // 体力条（官方彩虹槽） + 干劲胶囊
        val statusRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val hpBox = FrameLayout(context)
        addOfficialFill(hpBox, "common_utx_frm_info_bg_00_sl.png")
        hpBox.addView(tv("体力", 11.4f, Color.rgb(108, 72, 48)), LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT, Gravity.START or Gravity.CENTER_VERTICAL).apply {
            leftMargin = dp(7f)
        })
        val hpTrack = FrameLayout(context)
        addOfficialFill(hpTrack, "free_utx_gau_stamina_base_00_sl.png")
        val ratio = (engine.hp.toFloat() / engine.maxHp.coerceAtLeast(1)).coerceIn(0f, 1f)
        hpTrack.addView(officialImage("free_utx_gau_stamina_00_sl.png", 0, 0, null, ImageView.ScaleType.FIT_XY),
            FrameLayout.LayoutParams(dp((112f * ratio).coerceAtLeast(3f)), dp(9f), Gravity.START or Gravity.CENTER_VERTICAL).apply {
                leftMargin = dp(2f)
            })
        hpBox.addView(hpTrack, LayoutParams(dp(116f), dp(12f), Gravity.START or Gravity.CENTER_VERTICAL).apply { leftMargin = dp(33f) })
        hpBox.addView(tv("${engine.hp}/${engine.maxHp}", 10.4f, Color.WHITE).apply {
            setShadowLayer(1.4f, 0f, 1f, 0xFF2A6FB0.toInt())
        }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER).apply {
            leftMargin = dp(30f)
        })
        statusRow.addView(hpBox, LinearLayout.LayoutParams(0, dp(26f), 1f))

        val moto = FrameLayout(context)
        addOfficialFill(moto, "festa_utx_frm_festa_training_target_bg_00.png")
        val motoLabel = when (engine.motivation) {
            1 -> "絶不調"; 2 -> "不調"; 3 -> "普通"; 4 -> "好調"; else -> "絶好調"
        }
        moto.addView(tv("↑ $motoLabel", 11.2f, Color.WHITE).apply {
            setShadowLayer(1.2f, 0f, 1f, 0x66A0286A)
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply { gravity = Gravity.CENTER })
        statusRow.addView(moto, LinearLayout.LayoutParams(dp(72f), dp(26f)).apply { leftMargin = dp(4f) })
        right.addView(statusRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(26f)).apply { topMargin = dp(2f) })

        row.addView(right, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(3f) })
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
                leftMargin = dp(78f); rightMargin = dp(42f); topMargin = dp(48f); bottomMargin = dp(86f)
            })
        }

        // 演目稽古 Lv 小缎带（官方粉渐变 label + 官方演目稽古图标 command_510x_01）
        val ribbon = FrameLayout(context)
        addOfficialFill(ribbon, "festa_utx_frm_festa_listlabel_singlefesta_s_00_sl.png")
        ribbon.addView(tv("演目稽古 Lv${engine.trainingLevel()}", 10.4f, Color.WHITE).apply {
            setShadowLayer(1.2f, 0f, 1f, 0x66A62B72)
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
            gravity = Gravity.CENTER_VERTICAL; leftMargin = dp(24f)
        })
        stage.addView(ribbon, FrameLayout.LayoutParams(dp(108f), dp(14f), Gravity.TOP or Gravity.START).apply {
            leftMargin = dp(5f); topMargin = 0
        })
        stage.addView(officialImage(String.format(Locale.US, "festa_utx_ico_festa_acttraining_command_%d_01.png", 5101 + selectedTrain), 0, 0, null, ImageView.ScaleType.FIT_CENTER),
            FrameLayout.LayoutParams(dp(21f), dp(21f), Gravity.TOP or Gravity.START).apply { leftMargin = dp(3f); topMargin = dp(0f) })

        // 当前演目横幅（粉色 208×29 + 官方演目图标 + 大号白色演目名）
        val banner = FrameLayout(context)
        addOfficialFill(banner, "festa_utx_frm_festa_listlabel_singlefesta_s_00_sl.png")
        banner.addView(officialImage(String.format(Locale.US, "festa_utx_ico_festa_acttraining_command_%d_01.png", 5101 + selectedTrain), 0, 0, null, ImageView.ScaleType.FIT_CENTER),
            FrameLayout.LayoutParams(dp(27f), dp(27f), Gravity.START or Gravity.CENTER_VERTICAL).apply { leftMargin = dp(2f); topMargin = dp(2f) })
        banner.addView(tv(def.name, 16.5f, Color.WHITE).apply {
            setShadowLayer(1.6f, 0f, 1f, 0x88A62B72.toInt())
        }, FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT, Gravity.START or Gravity.CENTER_VERTICAL).apply { leftMargin = dp(31f) })
        stage.addView(banner, FrameLayout.LayoutParams(dp(208f), dp(29f), Gravity.TOP or Gravity.START).apply {
            leftMargin = 0; topMargin = dp(12f)
        })

        // 左侧 演目 面板：官方 act_frame_01_sl；每行官方白卡 act_lv_detail_base_00_sl + 大号棕字 Lv + 5 菱形之字槽
        val side = FrameLayout(context)
        side.background = odBg(context, "festa_utx_frm_festa_act_frame_01_sl.png")
        val sideBody = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(3f), dp(3f), dp(3f), dp(4f))
        }
        val sideHead = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(5f), 0, 0, 0)
        }
        sideHead.addView(tv("演 目", 11.2f, Color.WHITE), LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        sideHead.addView(officialImage("common_utx_btn_info_01.png", 0, 0, null, ImageView.ScaleType.FIT_CENTER),
            LinearLayout.LayoutParams(dp(14f), dp(14f)).apply { leftMargin = dp(3f) })
        sideBody.addView(sideHead, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(21f)))
        for (i in 0 until 5) {
            val sel = i == selectedTrain
            val a = engine.acts[i]
            val item = FrameLayout(context).apply {
                isClickable = true
                setOnClickListener { selectedTrain = i; refresh() }
                background = odBg(context, "festa_utx_frm_festa_act_lv_detail_base_00_sl.png")
            }
            item.addView(officialImage(String.format(Locale.US, "festa_utx_ico_festa_act_%02d.png", i + 1), 0, 0, null, ImageView.ScaleType.FIT_CENTER),
                FrameLayout.LayoutParams(dp(19f), dp(19f), Gravity.START or Gravity.CENTER_VERTICAL).apply { leftMargin = dp(3f) })
            item.addView(tv("Lv ${a.level}", 12.4f, if (sel) Color.rgb(206, 58, 132) else Color.rgb(140, 84, 38)),
                FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START).apply { leftMargin = dp(24f); topMargin = dp(3f) })
            // 5 格菱形之字槽（官方 diamond sprite 三层叠色：粉边 / 白线 / 填充 金·深灰）
            for (g in 0 until 5) {
                val filled = g < a.gauge.coerceIn(0, 5)
                val d = FrameLayout(context)
                addOfficialFill(d, "festa_utx_ico_festa_list_point_00.png", Color.rgb(240, 112, 178))
                d.addView(officialImage("festa_utx_ico_festa_list_point_00.png", 0, 0, Color.WHITE), LayoutParams(dp(7.2f), dp(7.2f), Gravity.CENTER))
                d.addView(officialImage("festa_utx_ico_festa_list_point_00.png", 0, 0,
                    if (filled) (if (sel) Color.rgb(238, 92, 164) else Color.rgb(230, 162, 54)) else Color.rgb(88, 78, 78)),
                    LayoutParams(dp(5.6f), dp(5.6f), Gravity.CENTER))
                item.addView(d, FrameLayout.LayoutParams(dp(9.2f), dp(9.2f), Gravity.TOP or Gravity.START).apply {
                    leftMargin = dp(22.5f + g * 6.6f); topMargin = dp(17.5f + (g % 2) * 3.8f)
                })
            }
            sideBody.addView(item, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(38f)).apply { bottomMargin = dp(1f) })
        }
        sideBody.addView(View(context), LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        val goalLv = data.schedule.firstOrNull { it.turn >= engine.turn }?.needActLevel ?: 6
        val goalLvPill = FrameLayout(context)
        addOfficialFill(goalLvPill, "festa_utx_frm_festa_act_lv_detail_base_00_sl.png")
        goalLvPill.addView(tv("目標Lv $goalLv", 9.6f, Color.rgb(208, 96, 178)), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
            gravity = Gravity.CENTER
        })
        sideBody.addView(goalLvPill, LinearLayout.LayoutParams(dp(58f), dp(17f)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })
        side.addView(sideBody, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        stage.addView(side, FrameLayout.LayoutParams(dp(68f), dp(247f), Gravity.START or Gravity.TOP).apply {
            leftMargin = dp(5f); topMargin = dp(46f)
        })

        // 右侧支援角色圆头像列（官方支援卡完整卡面裁圆 + 官方演目小图标 + 粉色「!」气泡）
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
                cell.addView(avatar, FrameLayout.LayoutParams(dp(40f), dp(40f), Gravity.CENTER_HORIZONTAL or Gravity.TOP).apply { topMargin = dp(2f) })
                val actIcon = if (e.axis in 0..4) e.axis + 1 else (idx % 5) + 1
                cell.addView(officialImage(String.format(Locale.US, "festa_utx_ico_festa_act_%02d.png", actIcon), 0, 0, null, ImageView.ScaleType.FIT_CENTER),
                    FrameLayout.LayoutParams(dp(14f), dp(14f), Gravity.START or Gravity.TOP).apply { leftMargin = dp(1f); topMargin = dp(1f) })
                cell.addView(officialImage("common_utx_frm_list_base_05_sl.png", 0, 0, Color.rgb(132, 208, 52)),
                    FrameLayout.LayoutParams(dp(30f), dp(5f), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(2f) })
                val bubble = FrameLayout(context)
                addOfficialFill(bubble, "festa_utx_frm_festa_advice_balloon_00.png", Color.rgb(255, 72, 138))
                bubble.addView(tv("!", 10.0f, Color.WHITE), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply { gravity = Gravity.CENTER })
                cell.addView(bubble, FrameLayout.LayoutParams(dp(17f), dp(17f), Gravity.END or Gravity.BOTTOM).apply { rightMargin = dp(1f); bottomMargin = dp(3f) })
                supCol.addView(cell, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48f)))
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
            setPadding(dp(2f), 0, dp(2f), 0)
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
                    FrameLayout.LayoutParams(dp(22f), dp(22f), Gravity.CENTER_HORIZONTAL or Gravity.TOP).apply { topMargin = dp(1f) })
                box.addView(officialImage(String.format(Locale.US, "festa_utx_ico_festa_acttraining_obtain_%02d.png", i), 0, 0, null, ImageView.ScaleType.FIT_CENTER),
                    FrameLayout.LayoutParams(dp(10f), dp(10f), Gravity.START or Gravity.BOTTOM).apply { leftMargin = dp(3f); bottomMargin = dp(12f) })
                val names = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
                names.addView(tv(data.acts[i].name, 9.2f, Color.WHITE).apply { setShadowLayer(1.2f, 0f, 1f, 0xCCA62B72.toInt()) })
                names.addView(tv("Lv${a.level}", 7.8f, Color.WHITE).apply { setShadowLayer(1.2f, 0f, 1f, 0xCCA62B72.toInt()) })
                box.addView(names, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(3.2f) })
                slot.addView(box, FrameLayout.LayoutParams(dp(46f), dp(47f), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(1f) })
                val ex = FrameLayout(context)
                addOfficialFill(ex, "festa_utx_frm_festa_advice_balloon_00.png", Color.rgb(255, 72, 138))
                ex.addView(tv("!", 9.0f, Color.WHITE), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply { gravity = Gravity.CENTER })
                slot.addView(ex, FrameLayout.LayoutParams(dp(14f), dp(14f), Gravity.TOP or Gravity.END).apply { rightMargin = dp(6f); topMargin = dp(-1f) })
            } else {
                val circle = FrameLayout(context)
                addOfficialFill(circle, "singlemode_base_training_01.png")
                circle.addView(officialImage(String.format(Locale.US, "singlemode_training_%s_001%02d.png", if (sel) "on" else "off", trainingIconIds[i]), 0, 0, null, ImageView.ScaleType.FIT_CENTER),
                    FrameLayout.LayoutParams(dp(31f), dp(31f), Gravity.CENTER_HORIZONTAL or Gravity.TOP).apply { topMargin = dp(2f) })
                val lbl = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
                lbl.addView(tv(trainLabels[i], 10.2f, Color.WHITE).apply { setShadowLayer(1.5f, 0f, 1f, 0xFF2E6E12.toInt()) })
                lbl.addView(tv("Lv${a.level}", 8.6f, Color.WHITE).apply { setShadowLayer(1.5f, 0f, 1f, 0xFF2E6E12.toInt()) })
                circle.addView(lbl, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(3f) })
                slot.addView(circle, FrameLayout.LayoutParams(dp(52f), dp(52f), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(8f) })
            }
            if (sel) {
                val dec = FrameLayout(context)
                addOfficialFill(dec, "festa_utx_eff_festa_rise_arrow_00.png")
                dec.addView(tv("決定", 10.4f, Color.rgb(128, 68, 22)).apply {
                    setShadowLayer(1.6f, 0f, 0f, Color.WHITE)
                }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply { gravity = Gravity.CENTER })
                slot.addView(dec, FrameLayout.LayoutParams(dp(38f), dp(22f), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(1f) })
            }
            trainRow.addView(slot, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        }
        trainHolder.addView(trainRow, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(78f), Gravity.BOTTOM))

        // 失敗率蓝色气泡（官方 single_utx_frm_turncount_balloon_00_sl）
        val bubble = FrameLayout(context)
        addOfficialFill(bubble, "single_utx_frm_turncount_balloon_00_sl.png", if (p.failRate <= 0f) Color.rgb(30, 155, 240) else Color.rgb(226, 92, 92))
        bubble.addView(tv("失敗率 ${String.format(Locale.US, "%.0f", p.failRate)}%", 11.4f, Color.WHITE), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
            gravity = Gravity.CENTER
        })
        stage.addView(bubble, FrameLayout.LayoutParams(dp(90f), dp(22f), Gravity.BOTTOM or Gravity.START).apply {
            leftMargin = dp(7f); bottomMargin = dp(84f)
        })

        if (engine.finished) {
            val fin = tv("育成結束・${if (engine.isAllGreat()) "大成功" else "成功"}　タップしてもう一度", 10.0f, Color.WHITE).apply {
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

        stage.addView(trainHolder, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(78f), Gravity.BOTTOM))
        main.addView(stage, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
    }

    // ───────────────────────── 底部属性区块：粉色 gain 气泡 + 橙字 + 蓝头属性面板 ─────────────────────────

    private fun buildBottomStats() {
        val wrap = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val p = engine.preview(selectedTrain)

        // +gain 粉色蝴蝶结气泡行（官方 prefab 贴图 festa_ui_gain_pink.png）
        val gainRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4f), 0, dp(4f), 0)
        }
        for (i in 0 until 6) {
            val isSp = i == 5
            val g = if (isSp) p.spGain else p.gains.getOrElse(i) { 0 }
            val pill = FrameLayout(context)
            addOfficialFill(pill, "festa_ui_gain_pink.png")
            pill.addView(tv("+$g", 12.8f, Color.rgb(255, 226, 96)).apply {
                setShadowLayer(1.6f, 0f, 1f, 0xFFB52A72.toInt())
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply { gravity = Gravity.CENTER; rightMargin = dp(9f) })
            if (isSp) gainRow.addView(pill, LinearLayout.LayoutParams(dp(48f), dp(21f)).apply { leftMargin = dp(1f) })
            else gainRow.addView(pill, LinearLayout.LayoutParams(0, dp(21f), 1f).apply { leftMargin = dp(1f) })
        }
        wrap.addView(gainRow, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(23f)))

        // 橙色大字加值行（大号 16.5sp，带白描边感阴影）
        val orgRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(4f), 0, dp(4f), 0)
        }
        for (i in 0 until 6) {
            val isSp = i == 5
            val g = if (isSp) p.spGain else p.gains.getOrElse(i) { 0 }
            val t = tv(if (g > 0) "+$g" else "", 16.5f, Color.rgb(255, 140, 22)).apply {
                gravity = Gravity.CENTER
                setShadowLayer(2.0f, 0f, 0f, Color.WHITE)
            }
            if (isSp) orgRow.addView(t, LinearLayout.LayoutParams(dp(48f), dp(16f)).apply { leftMargin = dp(1f) })
            else orgRow.addView(t, LinearLayout.LayoutParams(0, dp(16f), 1f).apply { leftMargin = dp(1f) })
        }
        wrap.addView(orgRow, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(15f)))

        // 属性面板：连续蓝表头 + 官方白色数值格（大数值 15.5sp）+ 官方 skillPt 单元格
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(4f), 0, dp(4f), dp(2f))
        }
        val attrCol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        // 表头：整条官方蓝条 + 5 等分（官方 white 属性图标 + 白字）
        val headBar = FrameLayout(context)
        addOfficialFill(headBar, "common_utx_frm_btnstatus_00_sl.png", Color.rgb(86, 154, 232))
        val heads = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        for (i in 0 until 5) {
            val hc = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
            hc.addView(officialImage(String.format(Locale.US, "common_utx_ico_charastatus_w_%02d.png", i), 0, 0, null, ImageView.ScaleType.FIT_CENTER),
                LinearLayout.LayoutParams(dp(10f), dp(10f)).apply { rightMargin = dp(1.5f) })
            hc.addView(tv(statNames[i], 8.8f, Color.WHITE))
            heads.addView(hc, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        }
        headBar.addView(heads, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        attrCol.addView(headBar, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(17f)))
        // 数值：整块官方白底 + 5 等分（官方排名徽章 + 大号棕字 + 上限）
        val valBar = FrameLayout(context)
        addOfficialFill(valBar, "common_utx_frm_info_bg_00_sl.png")
        val vals = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        for (i in 0 until 5) {
            val vcell = FrameLayout(context)
            val val0 = engine.stats.getOrElse(i) { 0 }
            vcell.addView(officialImage(String.format(Locale.US, "common_utx_ico_statusrank_%02d.png", rankIndex(val0)), 0, 0, null, ImageView.ScaleType.FIT_CENTER),
                FrameLayout.LayoutParams(dp(20f), dp(22f), Gravity.START or Gravity.CENTER_VERTICAL).apply { leftMargin = dp(1f) })
            if (rankPlus(val0)) {
                vcell.addView(tv("+", 8.4f, Color.rgb(126, 70, 180)), FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START).apply {
                    leftMargin = dp(15f); topMargin = dp(0f)
                })
            }
            vcell.addView(tv(val0.toString(), 15.4f, Color.rgb(122, 74, 46)), FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START).apply {
                leftMargin = dp(20f); topMargin = dp(1f)
            })
            vcell.addView(tv("/${data.statsCap.getOrElse(i) { 1800 }}", 7.8f, Color.rgb(144, 108, 84)), FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.START).apply {
                leftMargin = dp(24f); bottomMargin = dp(1f)
            })
            vals.addView(vcell, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        }
        valBar.addView(vals, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        attrCol.addView(valBar, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(30f)))
        panel.addView(attrCol, LinearLayout.LayoutParams(0, dp(47f), 1f).apply { rightMargin = dp(2f) })

        // スキルPt 独立列：官方 prefab 贴图（青色表头 + 白底框）+ 大号数值
        val spCell = FrameLayout(context)
        addOfficialFill(spCell, "festa_ui_skillpt_cell.png")
        spCell.addView(tv("スキルPt", 8.4f, Color.WHITE), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = dp(4f)
        })
        spCell.addView(tv(engine.skillPt.toString(), 18.0f, Color.rgb(122, 74, 46)), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; bottomMargin = dp(5f)
        })
        panel.addView(spCell, LinearLayout.LayoutParams(dp(48f), dp(47f)))

        wrap.addView(panel, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(47f)))
        main.addView(wrap, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(85f)))
    }

    // ───────────────────────── 底栏：戻る / SKIP / 短縮版 / ログ / メニュー ─────────────────────────

    private fun buildFooter() {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4f), dp(1f), dp(4f), dp(2f))
        }
        val back = pillButton("戻る", Color.rgb(84, 54, 38), false, 12.6f) { onExit() }
        row.addView(back, LinearLayout.LayoutParams(dp(60f), dp(28f)).apply { leftMargin = dp(3f); rightMargin = dp(4f) })
        val skip = pillButton("SKIP ▶▶", Color.WHITE, true, 12.2f) {
            Toast.makeText(context, "演出スキップ", Toast.LENGTH_SHORT).show()
        }
        row.addView(skip, LinearLayout.LayoutParams(dp(80f), dp(26f)).apply { leftMargin = dp(4f); rightMargin = dp(4f) })
        val short = pillButton("短縮版", Color.rgb(84, 54, 38), false, 10.8f) {
            Toast.makeText(context, "短縮版表示", Toast.LENGTH_SHORT).show()
        }
        row.addView(short, LinearLayout.LayoutParams(dp(78f), dp(25f)).apply { leftMargin = dp(4f); rightMargin = dp(4f) })
        val log = squareButton("ログ", "common_utx_ico_log_00.png") { openLogOverlay() }
        row.addView(log, LinearLayout.LayoutParams(dp(52f), dp(32f)).apply { leftMargin = dp(3f); rightMargin = dp(3f) })
        val menu = squareButton("メニュー", "") { openMenuOverlay() }
        row.addView(menu, LinearLayout.LayoutParams(dp(52f), dp(32f)).apply { leftMargin = dp(3f); rightMargin = dp(3f) })
        main.addView(row, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(36f)))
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
