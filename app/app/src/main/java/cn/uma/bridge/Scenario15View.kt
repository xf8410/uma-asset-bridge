package cn.uma.bridge

import android.content.Context
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.BitmapDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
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
 * 剧本 15 育成界面（v0.33 官方育成 HUD 布局重做）。
 * 全部沿用官方 CDN 资源：bg_classroom 教室背景、catalog/chara 角色立绘、
 * single_utx_btn_training_main_00 训练按钮、single_utx_btn_rest/play/raceentry/skillget/next_main 指令按钮、
 * common_utx_btn_circle_m_00_sl 圆形训练按钮底、common_utx_ico_charastatus 属性图标、
 * common_utx_frm_colorplate_00_sl 蓝色标题条、single2 HP 箭头图标等。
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
    private var hallSaved: Boolean = false
    private val main = LinearLayout(context)
    private val statColors = intArrayOf(
        Color.rgb(62, 126, 208),
        Color.rgb(214, 88, 96),
        Color.rgb(214, 138, 52),
        Color.rgb(196, 88, 168),
        Color.rgb(68, 168, 112),
    )
    private val statTints = intArrayOf(
        Color.rgb(96, 158, 226), Color.rgb(232, 118, 128), Color.rgb(236, 170, 84),
        Color.rgb(220, 122, 196), Color.rgb(104, 194, 146),
    )

    init {
        setBackgroundColor(Color.rgb(28, 40, 70))
        addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageBitmap(odOfficial(context, "bg_classroom.jpg"))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        // 官方教室背景上压一层淡蓝，保证白色 HUD 与立绘清晰
        addView(View(context).apply { setBackgroundColor(0x22304A78) }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        main.orientation = LinearLayout.VERTICAL
        odInsets(main)
        main.setPadding(dp(6f), dp(2f), dp(6f), dp(4f))
        addView(main, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        refresh()
        post { main.requestApplyInsets() }
    }

    private fun dp(v: Float): Int = odCtx(context, v)

    private data class FooterCmd(val asset: String, val label: String, val color: Int, val fn: () -> Unit, val labelAsset: String? = null, val green: Boolean = false)

    private fun refresh() {
        selectedTrain = selectedTrain.coerceIn(0, 4)
        main.removeAllViews()
        buildTopBar()
        buildStage()
        buildStatStrip()
        buildTrainRow()
        buildDetailPanel()
        buildFooter()
    }

    private fun buildTopBar() {
        val wrap = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        // 1) 全宽官方蓝色标题条（同实机训练画面最顶部「トレーニング」栏）
        val bar = FrameLayout(context)
        bar.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(odOfficial(context, "common_utx_frm_colorplate_00_sl.png"))
            colorFilter = PorterDuffColorFilter(Color.rgb(43, 143, 214), PorterDuff.Mode.SRC_IN)
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        val titleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8f), 0, dp(3f), 0)
        }
        titleRow.addView(odText(context, "トレーニング", 12.5f, Color.WHITE, true).apply {
            maxLines = 1; setShadowLayer(1.5f, 0f, 1f, 0x55000000)
        })
        titleRow.addView(odText(context, "  ${data.name}", 7.6f, Color.rgb(232, 242, 255), true).apply {
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        titleRow.addView(odText(context, "必成 ${if (engine.forceSuccess) "ON" else "OFF"}", 7.2f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(5f), dp(1.5f), dp(5f), dp(1.5f))
            maxLines = 1
            background = odBg(
                context, "common_utx_frm_btnstatus_00_sl.png",
                if (engine.forceSuccess) Color.rgb(226, 110, 166) else Color.rgb(96, 128, 170)
            )
            isClickable = true
            setOnClickListener { engine.toggleForceSuccess(); refresh() }
        })
        titleRow.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(odOfficial(context, "home_utx_ico_history_back_00.png"))
            setPadding(dp(4f), dp(4f), dp(4f), dp(4f))
            isClickable = true
            setOnClickListener { onExit() }
        }, LinearLayout.LayoutParams(dp(28f), dp(28f)).apply { leftMargin = dp(3f) })
        bar.addView(titleRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        wrap.addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(30f)))

        // 2) 左侧官方回合日历 + 右侧阶段/目标行 + 体力/干劲行（同实机顶部 HUD 层次）
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val cal = FrameLayout(context)
        val calBmp = odOfficial(context, "chr_training_turn_bg_${traineeId}.png")
            ?: odOfficial(context, "chr_training_turn_bg_1001.png")
        cal.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(calBmp)
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        val calText = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(0, dp(10f), 0, 0)
        }
        calText.addView(odText(context, "ターン", 6.2f, Color.rgb(110, 112, 124), true).apply { gravity = Gravity.CENTER; includeFontPadding = false })
        calText.addView(odText(context, engine.turn.toString(), 16f, Color.rgb(70, 74, 92), true).apply {
            gravity = Gravity.CENTER; includeFontPadding = false
        })
        calText.addView(odText(context, "/${data.turns.size}", 6.5f, Color.rgb(110, 112, 124), true).apply { gravity = Gravity.CENTER; includeFontPadding = false })
        cal.addView(calText, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        row.addView(cal, LinearLayout.LayoutParams(dp(56f), dp(60f)))

        val right = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        // 阶段 + 目标行（官方白底 + 粉色「目標」标签条）
        val goal = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4f), 0, dp(3f), 0)
            background = odBg(context, "common_utx_frm_info_bg_00_sl.png")
        }
        goal.addView(odText(context, engine.phaseLabel(), 6.8f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(4f), dp(1.5f), dp(4f), dp(1.5f))
            background = odBg(context, "common_utx_frm_btnstatus_00_sl.png", Color.rgb(126, 146, 178))
            maxLines = 1
        })
        val goalTag = FrameLayout(context)
        goalTag.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(odOfficial(context, "single_utx_frm_class_08_sl.png"))
            alpha = 0.95f
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        goalTag.addView(odText(context, "目標", 6.5f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER; maxLines = 1; includeFontPadding = false
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        goal.addView(goalTag, LinearLayout.LayoutParams(dp(24f), dp(15f)).apply { leftMargin = dp(3f) })
        goal.addView(odText(context, "${engine.turnInfo().year}年${engine.turnInfo().month}月 ${if (engine.turnInfo().half == 1) "前半" else "後半"}・${data.name}", 7.6f, Color.rgb(54, 66, 92), true).apply {
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(dp(4f), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        right.addView(goal, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(27f)))

        // 体力条 + 干劲徽章行（同实机 体力 ラベル + 官方干劲徽章）
        val sub = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4f), 0, dp(3f), 0)
            background = odBg(context, "common_utx_frm_info_bg_00_sl.png")
        }
        sub.addView(odText(context, "体力", 6.6f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(5f), dp(1.5f), dp(5f), dp(1.5f))
            background = odBg(context, "common_utx_frm_btnstatus_00_sl.png", Color.rgb(42, 167, 160))
            maxLines = 1
        })
        sub.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(odOfficial(context, "single2_utx_ico_single_hp_gauge_arrow_limit_00.png"))
        }, LinearLayout.LayoutParams(dp(11f), dp(10f)).apply { leftMargin = dp(3f) })
        val track = FrameLayout(context).apply {
            background = odBg(context, "common_utx_frm_list_base_05_sl.png", Color.rgb(218, 226, 238))
        }
        val ratio = (engine.hp.toFloat() / engine.maxHp.coerceAtLeast(1)).coerceIn(0f, 1f)
        track.addView(View(context).apply {
            background = odBg(
                context, "common_utx_frm_btnstatus_00_sl.png",
                when {
                    engine.hp < 30 -> Color.rgb(238, 96, 96)
                    engine.hp < 60 -> Color.rgb(240, 186, 84)
                    else -> Color.rgb(92, 194, 124)
                }
            )
        }, LayoutParams((dp(62f) * ratio).toInt().coerceAtLeast(0), dp(7f), Gravity.START or Gravity.CENTER_VERTICAL))
        sub.addView(track, LinearLayout.LayoutParams(dp(62f), dp(11f)).apply { leftMargin = dp(2f) })
        sub.addView(odText(context, " ${engine.hp}/${engine.maxHp}", 7.2f, if (engine.hp < 30) Color.rgb(214, 58, 58) else Color.rgb(44, 116, 78), true).apply { maxLines = 1 })
        sub.addView(odText(context, "SP${engine.skillPt}", 7.4f, Color.rgb(64, 94, 150), true).apply { maxLines = 1; setPadding(dp(4f), 0, 0, 0) })
        sub.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        val moodIdx = (engine.motivation - 1).coerceIn(0, 4)
        sub.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(odOfficial(context, String.format(Locale.US, "utx_ico_motivation_l_%02d.png", moodIdx)))
        }, LinearLayout.LayoutParams(dp(36f), dp(18f)))
        sub.addView(odText(context, "Lv${engine.trainingLevel()}", 7.2f, Color.rgb(72, 80, 100), true).apply {
            maxLines = 1; setPadding(dp(2f), 0, 0, 0)
        })
        right.addView(sub, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(29f)).apply {
            topMargin = dp(2f)
        })
        row.addView(right, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
            leftMargin = dp(3f)
        })
        wrap.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(62f)).apply {
            topMargin = dp(2f)
        })
        main.addView(wrap, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(94f)))
    }

    private fun buildStage() {
        val stage = FrameLayout(context)
        // 中央角色立绘（官方 catalog/chara/<id>.png 全图 FIT_CENTER）
        val chara = odAsset(context, "catalog/chara/${traineeId}.png") ?: odAsset(context, "catalog/chara/1001.png")
        if (chara != null) {
            stage.addView(ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageBitmap(chara)
                setPadding(dp(96f), dp(2f), 0, 0)
            }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT).apply {
                bottomMargin = dp(2f)
            })
        }
        // 官方粉色「演目稽古 LvN」缎带（同实机左侧课目列表上方的粉色条）
        val ribbon = FrameLayout(context)
        ribbon.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(odOfficial(context, "single_utx_frm_class_08_sl.png"))
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        ribbon.addView(odText(context, "演目稽古  Lv${engine.trainingLevel()}", 8.4f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(8f), 0, 0, 0)
            setShadowLayer(1.2f, 0f, 1f, 0x66000000)
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        stage.addView(ribbon, FrameLayout.LayoutParams(dp(126f), dp(20f), Gravity.START or Gravity.TOP).apply {
            leftMargin = dp(1f); topMargin = dp(2f)
        })

        // 左侧官方「演目」栏（白底 + 官方粉色全宽表头 + 官方椭圆行底板，同实机左侧课目列表）
        val left = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4f), dp(3f), dp(4f), dp(4f))
            background = odBg(context, "common_utx_frm_info_bg_00_sl.png")
        }
        val leftHead = FrameLayout(context)
        leftHead.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(odOfficial(context, "common_utx_frm_colorplate_00_sl.png"))
            colorFilter = PorterDuffColorFilter(Color.rgb(232, 115, 168), PorterDuff.Mode.SRC_IN)
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        leftHead.addView(odText(context, "演目", 9.2f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(8f), 0, 0, 0)
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        leftHead.addView(odText(context, "目標Lv${engine.trainingLevel()}", 6.4f, Color.rgb(255, 242, 248), true).apply {
            gravity = Gravity.CENTER_VERTICAL or Gravity.END; setPadding(0, 0, dp(6f), 0)
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        left.addView(leftHead, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(21f)).apply { bottomMargin = dp(1f) })
        for (i in 0 until 5) {
            val act = engine.acts[i]
            val def = data.acts[i]
            val sel = i == selectedTrain
            val item = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(4f), dp(2f), dp(4f), dp(2f))
                background = odBg(context, if (sel) "single_utx_frm_class_07_sl.png" else "single_utx_frm_class_03_sl.png")
                isClickable = true
                setOnClickListener { selectedTrain = i; refresh() }
            }
            val title = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            title.addView(ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageBitmap(odOfficial(context, String.format(Locale.US, "utx_ico_charastatus_l_%02d.png", i)))
            }, LinearLayout.LayoutParams(dp(14f), dp(14f)).apply { rightMargin = dp(2f) })
            title.addView(odText(context, def.name.take(7), 8.2f, if (sel) Color.rgb(30, 52, 108) else Color.rgb(52, 58, 78), true).apply {
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            title.addView(odText(context, "Lv${act.level}", 7.6f, Color.WHITE, true).apply {
                setPadding(dp(3f), dp(1f), dp(3f), dp(1f))
                background = odBg(context, "common_utx_frm_btnstatus_00_sl.png", statTints[i])
            })
            item.addView(title)
            val gauge = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(2f), 0, 0) }
            for (g in 0 until 8) {
                val filled = g < act.gauge
                gauge.addView(ImageView(context).apply {
                    scaleType = ImageView.ScaleType.FIT_XY
                    setImageBitmap(odOfficial(context, "common_utx_frm_list_base_05_sl.png"))
                    colorFilter = PorterDuffColorFilter(if (filled) statColors[i] else Color.rgb(226, 232, 242), PorterDuff.Mode.SRC_IN)
                }, LinearLayout.LayoutParams(dp(8f), dp(5f)).apply { rightMargin = dp(2f) })
            }
            item.addView(gauge)
            left.addView(item, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(31f)).apply {
                topMargin = dp(1f)
            })
        }
        stage.addView(left, FrameLayout.LayoutParams(dp(132f), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.START or Gravity.TOP).apply {
            leftMargin = dp(1f); topMargin = dp(25f)
        })

        if (engine.finished) {
            stage.addView(odText(
                context,
                "育成結束・殿堂登録済み · ${if (engine.isAllGreat()) "大成功" else "成功"}　発表会：${engine.checkPointStates().joinToString(" / ") { if (it == 1) "大成功" else if (it == 0) "成功" else "未到" }}\nタップしてもう一度育成",
                9.2f, Color.WHITE, true
            ).apply {
                gravity = Gravity.CENTER
                setPadding(dp(8f), dp(5f), dp(8f), dp(5f))
                background = odBg(context, "common_utx_frm_ribbon_02_sl.png")
                isClickable = true
                setOnClickListener {
                    engine = Scenario15Engine(data, System.currentTimeMillis(), traineeName, deckLabel, deckEffects, skillCatalog)
                    hallSaved = false
                    selectedTrain = 0
                    refresh()
                }
            }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM).apply {
                leftMargin = dp(2f); rightMargin = dp(2f); bottomMargin = dp(2f)
            })
        }
        main.addView(stage, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
            topMargin = dp(3f)
        })
    }

    private fun buildStatStrip() {
        val wrap = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val p = engine.preview(selectedTrain)
        // 属性增益气泡行（同实机底部 +10 粉色气泡，素材用官方 single_utx_frm_class_08_sl 胶囊）
        val gainRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4f), 0, dp(4f), 0)
        }
        for (i in 0 until 5) {
            val g = p.gains.getOrElse(i) { 0 }
            gainRow.addView(odText(context, "+$g", 8f, if (g > 0) Color.rgb(122, 46, 104) else Color.rgb(156, 150, 164), true).apply {
                gravity = Gravity.CENTER
                includeFontPadding = false
                background = odBg(context, "single_utx_frm_class_08_sl.png")
            }, LinearLayout.LayoutParams(0, dp(18f), 1f).apply {
                leftMargin = dp(2f); rightMargin = dp(2f)
            })
        }
        // スキルPt 卡片占位保持与实机一致（最右独立列）
        gainRow.addView(View(context), LinearLayout.LayoutParams(dp(42f), dp(18f)))
        wrap.addView(gainRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(20f)))

        val panel = FrameLayout(context).apply {
            background = odBg(context, "common_utx_frm_info_bg_00_sl.png")
            setPadding(dp(3f), dp(3f), dp(3f), dp(3f))
        }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val names = arrayOf("スピード", "スタミナ", "パワー", "根性", "賢さ")
        for (i in 0 until 6) {
            val isSp = i == 5
            val cell = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            // 青绿表头条 + 官方白色图标 utx_ico_trainingcut_status_00..04（卷 041）
            val head = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                background = odBg(context, "common_utx_frm_btnstatus_00_sl.png", Color.rgb(42, 167, 160))
            }
            if (isSp) {
                head.addView(odText(context, "スキルPt", 6.4f, Color.WHITE, true).apply { maxLines = 1; includeFontPadding = false })
            } else {
                head.addView(ImageView(context).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setImageBitmap(odOfficial(context, String.format(Locale.US, "utx_ico_trainingcut_status_%02d.png", i)))
                }, LinearLayout.LayoutParams(dp(9f), dp(9f)).apply { rightMargin = dp(1.2f) })
                head.addView(odText(context, names[i], 6.4f, Color.WHITE, true).apply { maxLines = 1; includeFontPadding = false })
            }
            cell.addView(head, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(15f)))
            val valRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                background = odBg(context, "common_utx_frm_page_00_sl.png")
            }
            if (isSp) {
                valRow.addView(odText(context, engine.skillPt.toString(), 11.5f, Color.rgb(64, 74, 92), true).apply {
                    maxLines = 1; includeFontPadding = false
                })
            } else {
                valRow.addView(odText(context, engine.stats[i].toString(), 11.5f, statColors[i], true).apply {
                    maxLines = 1; includeFontPadding = false
                })
                valRow.addView(odText(context, "/${data.statsCap[i]}", 5.8f, Color.rgb(126, 132, 150), true).apply {
                    maxLines = 1; includeFontPadding = false; setPadding(dp(1f), dp(3f), 0, 0)
                })
            }
            cell.addView(valRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                topMargin = dp(1f)
            })
            if (isSp) {
                row.addView(cell, LinearLayout.LayoutParams(dp(42f), LinearLayout.LayoutParams.MATCH_PARENT).apply {
                    leftMargin = dp(1f)
                })
            } else {
                row.addView(cell, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                    leftMargin = dp(1f); rightMargin = dp(1f)
                })
            }
        }
        panel.addView(row, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        wrap.addView(panel, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(43f)).apply {
            topMargin = dp(1f)
        })
        main.addView(wrap, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(65f)).apply {
            topMargin = dp(2f)
        })
    }

    private fun buildTrainRow() {
        val holder = FrameLayout(context)
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2f), dp(11f), dp(2f), 0)
        }
        // 资源卷 041：官方 5 个训练圆形底 singlemode_base_training_01..05 + 官方 on/off 图标 001xx
        val iconIds = intArrayOf(1, 5, 2, 3, 6)
        for (i in 0 until 5) {
            val act = engine.acts[i]
            val def = data.acts[i]
            val sel = i == selectedTrain
            val btn = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                isClickable = true
                setOnClickListener { selectedTrain = i; refresh() }
            }
            val circle = FrameLayout(context).apply { alpha = if (sel) 1f else 0.9f }
            circle.addView(ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_XY
                setImageBitmap(odOfficial(context, String.format(Locale.US, "singlemode_base_training_%02d.png", i + 1)))
            }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            circle.addView(ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageBitmap(odOfficial(context, String.format(Locale.US, "singlemode_training_%s_001%02d.png", if (sel) "on" else "off", iconIds[i])))
            }, FrameLayout.LayoutParams(dp(34f), dp(34f), Gravity.CENTER))
            if (sel) circle.addView(ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageBitmap(odOfficial(context, "single_utx_ico_actionflow_check_00.png"))
            }, FrameLayout.LayoutParams(dp(14f), dp(14f), Gravity.END or Gravity.TOP).apply {
                rightMargin = dp(0f); topMargin = dp(0f)
            })
            btn.addView(circle, LinearLayout.LayoutParams(dp(46f), dp(46f)))
            btn.addView(odText(context, "${def.trainName} Lv${act.level}", 6.9f, Color.WHITE, true).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                includeFontPadding = false
                setPadding(dp(3f), dp(1f), dp(3f), dp(1f))
                background = odBg(context, "common_utx_frm_btnstatus_00_sl.png", if (sel) statColors[i] else statTints[i])
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(1f)
            })
            row.addView(btn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        holder.addView(row, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        // 官方蓝色气泡 single_utx_frm_turncount_balloon_00_sl 染蓝显示失败率（同实机中央蓝色「失敗率 0%」气泡）
        val p = engine.preview(selectedTrain)
        val bubble = FrameLayout(context)
        bubble.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(odOfficial(context, "single_utx_frm_turncount_balloon_00_sl.png"))
            colorFilter = PorterDuffColorFilter(if (p.failRate == 0f) Color.rgb(43, 143, 214) else Color.rgb(220, 96, 96), PorterDuff.Mode.SRC_IN)
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        bubble.addView(odText(context, "失敗率 ${String.format(Locale.US, "%.0f", p.failRate)}%", 8.2f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER; maxLines = 1; includeFontPadding = false
            setPadding(0, 0, 0, dp(2f))
            setShadowLayer(1.2f, 0f, 1f, 0x55000000)
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        holder.addView(bubble, FrameLayout.LayoutParams(dp(86f), dp(20f), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = dp(0f)
        })
        main.addView(holder, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(70f)).apply {
            topMargin = dp(1f)
        })
    }

    private fun buildDetailPanel() {
        val act = engine.acts[selectedTrain]
        val def = data.acts[selectedTrain]
        val p = engine.preview(selectedTrain)
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8f), dp(4f), dp(6f), dp(4f))
            background = odBg(context, "common_utx_frm_info_bg_00_sl.png")
        }
        val info = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val titleRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        titleRow.addView(odText(context, "#${selectedTrain + 1} ${def.name}（${def.trainName}）Lv${act.level}", 10f, Color.rgb(48, 56, 78), true).apply {
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        titleRow.addView(odText(context, "改派", 8f, Color.rgb(38, 76, 142), true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(10f), dp(2f), dp(10f), dp(2f))
            background = odBg(context, "home_utx_btn_home_sub_02.png")
            isClickable = true
            setOnClickListener { engine.cycleAdvice(selectedTrain); refresh() }
        })
        info.addView(titleRow)
        val g = p.gains
        info.addView(odText(context, "速+${g[0]} 耐+${g[1]} 力+${g[2]} 根+${g[3]} 智+${g[4]} SP+${p.spGain}", 9.2f, Color.rgb(52, 62, 90), true).apply {
            setPadding(0, dp(1f), 0, 0); maxLines = 1
        })
        info.addView(odText(
            context,
            String.format(Locale.US, "失敗%.1f%% 成功%.1f%%  体力%+d　教誨 %s Lv%d", p.failRate, 100f - p.failRate, p.hpDelta, engine.adviceName(p.adviceId), act.level),
            8.2f, if (p.failRate == 0f) Color.rgb(42, 132, 78) else Color.rgb(196, 72, 62), true
        ).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(0, dp(1f), 0, 0) })
        panel.addView(info, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))

        val go = FrameLayout(context).apply {
            isClickable = true
            alpha = if (engine.finished) 0.45f else 1f
            setOnClickListener { if (!engine.finished) { engine.train(selectedTrain); refresh() } }
        }
        go.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(odOfficial(context, "single_utx_btn_training_main_00.png"))
            if (p.keiko) colorFilter = PorterDuffColorFilter(Color.rgb(236, 112, 170), PorterDuff.Mode.MULTIPLY)
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        // 官方按钮图 single_utx_btn_training_main_00 + 官方文字图 single_utx_txt_training_00
        go.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(odOfficial(context, "single_utx_txt_training_00.png"))
        }, LayoutParams(dp(104f), dp(26f), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(3f) })
        go.addView(odText(context, "実施する", 7.2f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER; maxLines = 1; includeFontPadding = false
            setShadowLayer(1.2f, 0f, 1f, 0x66000000)
        }, LayoutParams(LayoutParams.MATCH_PARENT, dp(18f), Gravity.BOTTOM).apply { bottomMargin = dp(4f) })
        panel.addView(go, LinearLayout.LayoutParams(dp(126f), dp(54f)).apply { leftMargin = dp(4f) })
        main.addView(panel, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(64f)).apply {
            topMargin = dp(2f)
        })
    }

    private fun buildFooter() {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        // 底部：官方白色胶囊按钮 common_utx_btn_skill_base_00_sl（同实机底部白色「戻る/SKIP/短縮版/ログ」栏）
        val items = listOf(
            FooterCmd("common_utx_btn_skill_base_00_sl.png", "戻る", Color.rgb(70, 62, 54), { onExit() }),
            FooterCmd("common_utx_btn_skill_base_00_sl.png", "休息", Color.WHITE, { engine.rest(); refresh() }, null, true),
            FooterCmd("common_utx_btn_skill_base_00_sl.png", "外出", Color.rgb(70, 62, 54), { engine.outing(); refresh() }, "single_utx_txt_play_00.png"),
            FooterCmd("common_utx_btn_skill_base_00_sl.png", "目標比賽", Color.rgb(70, 62, 54), { engine.race(); refresh() }, "single_utx_txt_raceentry_00.png"),
            FooterCmd("common_utx_btn_skill_base_00_sl.png", "スキル", Color.rgb(70, 62, 54), { openSkillOverlay() }, "single_utx_txt_skillget_00.png"),
            FooterCmd("common_utx_btn_square_00_sl.png", "ログ", Color.rgb(70, 62, 54), { openLogOverlay() }),
        )
        for ((idx, cmd) in items.withIndex()) {
            val btn = FrameLayout(context).apply {
                isClickable = true
                setOnClickListener { cmd.fn() }
            }
            btn.addView(ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_XY
                setImageBitmap(odOfficial(context, cmd.asset))
                if (idx == 1) {
                    colorFilter = PorterDuffColorFilter(Color.rgb(88, 186, 96), PorterDuff.Mode.MULTIPLY)
                }
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            if (cmd.labelAsset != null) {
                btn.addView(ImageView(context).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setImageBitmap(odOfficial(context, cmd.labelAsset))
                }, LayoutParams(LayoutParams.MATCH_PARENT, dp(15f), Gravity.CENTER).apply {
                    leftMargin = dp(4f); rightMargin = dp(4f)
                })

            } else {
                btn.addView(odText(context, cmd.label, 8.6f, cmd.color, true).apply {
                    gravity = Gravity.CENTER
                    maxLines = 1
                    includeFontPadding = false
                }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            }
            row.addView(btn, LinearLayout.LayoutParams(0, dp(33f), 1f).apply {
                leftMargin = dp(1.5f); rightMargin = dp(1.5f)
            })
        }
        main.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(36f)).apply {
            topMargin = dp(2f)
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
