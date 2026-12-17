package cn.uma.bridge

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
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
 * 剧本 15「朋、史解き ―午式駿大祭―」机制实装界面（v0.29）。
 * 画面全部使用官方 CDN 资源（资源卷 028 bg_scenario15、016 single atlas：官方训练/休息/保健室/
 * 大赛/技能/下一步按钮、状态框、属性图标、白瓷片），不再用 Canvas 自绘界面。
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
    private var skillOverlay: FrameLayout? = null
    private var skillHeaderTv: TextView? = null
    private var skillAdapter: SkillRowAdapter? = null
    private var skillFilter: Int = -1
    private var hallSaved: Boolean = false
    private val scroll = ScrollView(context)
    private val midCol = LinearLayout(context)
    private val statusBox = LinearLayout(context)
    private val footerRow = LinearLayout(context)
    private val statColors = intArrayOf(
        Color.rgb(62, 126, 208),
        Color.rgb(214, 88, 96),
        Color.rgb(214, 138, 52),
        Color.rgb(196, 88, 168),
        Color.rgb(68, 168, 112),
    )

    init {
        setBackgroundColor(Color.rgb(246, 248, 252))

        addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageBitmap(odOfficial(context, "bg_scenario15.jpg"))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        val main = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            odInsets(this)
            setPadding(odCtx(context, 8f), odCtx(context, 4f), odCtx(context, 8f), odCtx(context, 6f))
        }
        addView(main, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        // 顶部：官方绿色标题条 + 官方返回箭头
        val header = FrameLayout(context)
        header.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(odOfficial(context, "singlestart_utx_frm_status_common_header_00_sl.png"))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        header.addView(odText(context, "剧本15 · ${data.name}", 15f, Color.rgb(58, 46, 36), true).apply {
            gravity = Gravity.CENTER_VERTICAL
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            setPadding(odCtx(context, 14f), 0, odCtx(context, 128f), 0)
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        header.addView(odText(context, "必成 ${if (engine.forceSuccess) "ON" else "OFF"}", 9.5f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            background = odRounded(
                if (engine.forceSuccess) Color.rgb(214, 102, 142) else Color.rgb(112, 132, 156),
                0, 0f, 8f, resources.displayMetrics.density
            )
            isClickable = true
            setOnClickListener { engine.toggleForceSuccess(); refresh() }
        }, LayoutParams(odCtx(context, 68f), odCtx(context, 30f), Gravity.END or Gravity.CENTER_VERTICAL).apply {
            rightMargin = odCtx(context, 44f)
        })
        header.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(odOfficial(context, "home_utx_ico_history_back_00.png"))
            setPadding(odCtx(context, 5f), odCtx(context, 5f), odCtx(context, 5f), odCtx(context, 5f))
            isClickable = true
            setOnClickListener { onExit() }
        }, LayoutParams(odCtx(context, 42f), odCtx(context, 42f), Gravity.END or Gravity.CENTER_VERTICAL).apply {
            rightMargin = odCtx(context, 2f)
        })
        main.addView(header, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, odCtx(context, 42f)))

        // 状态面板（官方 status_common_base 白瓷片底 + 官方属性图标）
        statusBox.orientation = LinearLayout.VERTICAL
        statusBox.setPadding(odCtx(context, 10f), odCtx(context, 5f), odCtx(context, 10f), odCtx(context, 5f))
        main.addView(statusBox, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = odCtx(context, 4f)
        })

        scroll.isFillViewport = true
        scroll.setBackgroundColor(Color.TRANSPARENT)
        midCol.orientation = LinearLayout.VERTICAL
        midCol.setPadding(0, odCtx(context, 4f), 0, odCtx(context, 6f))
        scroll.addView(midCol, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        main.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        // 底部固定官方指令按钮行
        footerRow.orientation = LinearLayout.HORIZONTAL
        footerRow.gravity = Gravity.CENTER_VERTICAL
        main.addView(footerRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, odCtx(context, 62f)))

        refresh()
    }

    private data class Cmd(val asset: String, val label: String, val sub: String, val fn: () -> Unit)

    private fun dp(v: Float): Int = odCtx(context, v)

    private fun refresh() {
        buildStatus()
        buildBody()
        buildFooter()
    }

    private fun buildStatus() {
        statusBox.removeAllViews()
        statusBox.background = android.graphics.drawable.BitmapDrawable(resources, odOfficial(context, "singlestart_utx_frm_status_common_base_00_sl.png"))

        val info = engine.turnInfo()
        val row1 = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row1.addView(odText(context, "T${engine.turn}/78", 17f, Color.rgb(54, 44, 34), true))
        row1.addView(odText(context, " 第${info.year}年 ${info.month}月${if (info.half == 1) "前半" else "後半"}", 12f, Color.rgb(74, 62, 50), true))
        val phaseColor = when {
            engine.isCampTurn() -> Color.rgb(214, 112, 34)
            engine.isUraTurn() -> Color.rgb(214, 62, 108)
            engine.isCheckPointTurn() -> Color.rgb(42, 138, 202)
            else -> Color.rgb(54, 142, 74)
        }
        row1.addView(odText(context, engine.phaseLabel(), 10.5f, Color.WHITE, true).apply {
            setPadding(dp(8f), dp(2f), dp(8f), dp(2f))
            gravity = Gravity.CENTER
            background = odRounded(phaseColor, 0, 0f, 8f, resources.displayMetrics.density)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = dp(8f)
        })
        row1.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        row1.addView(odText(context, "体力 ${engine.hp}/${engine.maxHp}", 12f, if (engine.hp < 30) Color.rgb(214, 58, 58) else Color.rgb(54, 132, 82), true))
        statusBox.addView(row1)

        // HP 条（官方 HP 箭头图标 + 官方色条框）
        val hpRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(3f), 0, dp(2f))
        }
        hpRow.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(odOfficial(context, "single2_utx_ico_single_hp_gauge_arrow_limit_00.png"))
        }, LinearLayout.LayoutParams(dp(18f), dp(16f)))
        val hpTrack = FrameLayout(context).apply {
            background = odRounded(Color.rgb(226, 230, 238), Color.rgb(180, 188, 200), 1f, 6f, resources.displayMetrics.density)
        }
        val hpFill = View(context).apply {
            background = odRounded(if (engine.hp < 30) Color.rgb(238, 96, 96) else Color.rgb(98, 198, 128), 0, 0f, 6f, resources.displayMetrics.density)
        }
        hpTrack.addView(hpFill, LayoutParams((dp(220f) * engine.hp / engine.maxHp).coerceAtLeast(0), dp(8f), Gravity.START or Gravity.CENTER_VERTICAL))
        hpRow.addView(hpTrack, LinearLayout.LayoutParams(dp(220f), dp(12f)).apply { leftMargin = dp(5f) })
        hpRow.addView(odText(context, " 幹勁 ${engine.motivationName()}　SP ${engine.skillPt}　Lv${engine.trainingLevel()}(+${engine.trainLevelBonus})　粉絲 ${engine.fans}", 10.5f, Color.rgb(84, 72, 60), true))
        statusBox.addView(hpRow)

        // 五维（官方属性图标 common_utx_ico_charastatus_00..04）
        val statsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        for (i in 0 until 5) {
            statsRow.addView(ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageBitmap(odOfficial(context, "common_utx_ico_charastatus_0${i}.png"))
            }, LinearLayout.LayoutParams(dp(16f), dp(16f)))
            statsRow.addView(odText(context, engine.stats[i].toString(), 11f, statColors[i], true).apply {
                setPadding(dp(2f), 0, dp(6f), 0)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        statusBox.addView(statsRow)

        statusBox.addView(odText(
            context,
            "得意${engine.permDeyilv}　友${engine.permFriendship}%　靈${engine.permHintRate}%　賽${engine.permRaceBonus}%　助${engine.assistSupportLeft}　轉${engine.fusionStage}",
            9f, Color.rgb(112, 100, 88), false
        ).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
    }

    private fun buildBody() {
        midCol.removeAllViews()
        val rowH = dp(92f)
        for (i in 0 until 5) {
            val act = engine.acts[i]
            val def = data.acts[i]
            val p = engine.preview(i)
            val row = FrameLayout(context).apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, rowH).apply {
                    topMargin = dp(4f)
                }
            }
            row.addView(ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_XY
                setImageBitmap(odOfficial(context, "home_utx_btn_home_sub_03.png"))
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

            // 左侧信息
            val left = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(10f), dp(4f), dp(4f), dp(4f))
            }
            val titleRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            titleRow.addView(odText(context, "#${i + 1} ${def.name}（${def.trainName}）", 11.5f, Color.rgb(54, 44, 34), true).apply {
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            titleRow.addView(odText(context, "Lv${act.level}", 10.5f, Color.rgb(255, 255, 255), true).apply {
                setPadding(dp(6f), dp(1f), dp(6f), dp(1f))
                background = odRounded(phaseColorFor(i), 0, 0f, 6f, resources.displayMetrics.density)
            })
            left.addView(titleRow)

            val gaugeRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(2f), 0, 0) }
            gaugeRow.addView(odText(context, "演目槽 ", 8.5f, Color.rgb(110, 96, 82), true))
            for (g in 0 until data.baseGaugeMax) {
                val filled = g < act.gauge
                gaugeRow.addView(View(context).apply {
                    background = odRounded(if (filled) statColors[i] else Color.rgb(232, 236, 244), 0, 0f, 3f, resources.displayMetrics.density)
                }, LinearLayout.LayoutParams(dp(11f), dp(8f)).apply { rightMargin = dp(2f) })
            }
            left.addView(gaugeRow)

            val adviceRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(3f), 0, 0) }
            adviceRow.addView(odText(context, "教誨 ${engine.adviceName(p.adviceId)} Lv${act.level}", 9f, Color.rgb(184, 92, 26), true).apply {
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            adviceRow.addView(odText(context, "改派", 8.5f, Color.WHITE, true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(6f), dp(2f), dp(6f), dp(2f))
                background = odRounded(Color.rgb(72, 124, 188), 0, 0f, 6f, resources.displayMetrics.density)
                isClickable = true
                setOnClickListener { engine.cycleAdvice(i); refresh() }
            })
            left.addView(adviceRow)
            left.addView(odText(context, p.advice.shortText().take(20), 8.5f, Color.rgb(128, 114, 100), false).apply {
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            })
            row.addView(left, LayoutParams((resources.displayMetrics.widthPixels * 0.42f).toInt(), LayoutParams.MATCH_PARENT))

            // 右侧官方训练按钮（single_utx_btn_training_main_00 蓝底白面板）
            val trainBtn = FrameLayout(context).apply {
                isClickable = true
                setOnClickListener { engine.train(i); refresh() }
            }
            trainBtn.addView(ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_XY
                setImageBitmap(odOfficial(context, "single_utx_btn_training_main_00.png"))
                if (p.keiko) setColorFilter(PorterDuffColorFilter(Color.rgb(236, 112, 170), PorterDuff.Mode.MULTIPLY))
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            val btnCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(8f), dp(2f), dp(8f), dp(4f))
            }
            val g = p.gains
            btnCol.addView(odText(context, "▶ ${p.label}", 10.5f, Color.rgb(40, 66, 118), true).apply {
                gravity = Gravity.CENTER
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            })
            btnCol.addView(odText(context, "速+${g[0]} 耐+${g[1]} 力+${g[2]} 根+${g[3]} 智+${g[4]} SP+${p.spGain}", 8.5f, Color.rgb(52, 64, 88), true).apply {
                gravity = Gravity.CENTER
                maxLines = 1
            })
            btnCol.addView(odText(
                context,
                String.format(Locale.US, "失敗%.1f%% 成功%.1f%%  体力%+d", p.failRate, 100f - p.failRate, p.hpDelta),
                8.5f, if (p.failRate == 0f) Color.rgb(42, 132, 78) else Color.rgb(196, 72, 62), true
            ).apply { gravity = Gravity.CENTER; maxLines = 1 })
            trainBtn.addView(btnCol, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            row.addView(trainBtn, LayoutParams((resources.displayMetrics.widthPixels * 0.54f).toInt(), dp(74f), Gravity.END or Gravity.CENTER_VERTICAL).apply {
                rightMargin = dp(6f)
            })
            midCol.addView(row)
        }

        // 机制日志（官方白面板底板）
        val logPanel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10f), dp(5f), dp(10f), dp(5f))
            background = odRounded(0xE6FFFFFF.toInt(), 0, 0f, 10f, resources.displayMetrics.density)
        }
        logPanel.addView(odText(context, "機制日誌（最近）", 10f, Color.rgb(54, 44, 34), true))
        val rawLogs = engine.recentLogs(12)
        val wrapped = ArrayList<String>()
        for (line in rawLogs) {
            var s = line
            while (s.length > 54) { wrapped.add(s.substring(0, 54)); s = s.substring(54) }
            wrapped.add(s)
        }
        val show = if (wrapped.size > 7) wrapped.subList(wrapped.size - 7, wrapped.size) else wrapped
        for (line in show) {
            logPanel.addView(odText(context, line, 8.5f, Color.rgb(70, 64, 58), false).apply {
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            })
        }
        midCol.addView(logPanel, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(5f)
        })

        if (engine.finished) {
            if (!hallSaved) {
                val sc = engine.ratingScore()
                val (rk, ic) = cn.uma.bridge.game.HallStore.rankFor(sc)
                cn.uma.bridge.game.HallStore.add(context, cn.uma.bridge.game.HallRecord(
                    traineeId, traineeName, rk, ic, sc, System.currentTimeMillis(), engine.isAllGreat()
                ))
                hallSaved = true
                engine.log("殿堂登録：${traineeName}（$rk / $sc）")
            }
            midCol.addView(odText(
                context,
                "育成結束・殿堂登録済み · ${if (engine.isAllGreat()) "大成功" else "成功"}　三場發表會：${engine.checkPointStates().joinToString(" / ") { if (it == 1) "大成功" else if (it == 0) "成功" else "未到" }}",
                11f, Color.WHITE, true
            ).apply {
                gravity = Gravity.CENTER
                setPadding(dp(8f), dp(6f), dp(8f), dp(6f))
                background = odRounded(Color.rgb(226, 132, 62), 0, 0f, 10f, resources.displayMetrics.density)
                isClickable = true
                setOnClickListener {
                    engine = Scenario15Engine(data, System.currentTimeMillis(), traineeName, deckLabel, deckEffects, skillCatalog)
                    hallSaved = false
                    refresh()
                }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(6f)
            })
        }
    }

    private fun phaseColorFor(i: Int): Int = intArrayOf(
        Color.rgb(78, 138, 208), Color.rgb(214, 88, 96), Color.rgb(214, 138, 52), Color.rgb(196, 88, 168), Color.rgb(68, 168, 112)
    )[i % 5]

    private fun commandButton(asset: String, label: String, sub: String, textColor: Int, click: () -> Unit): View {
        val btn = FrameLayout(context).apply {
            isClickable = true
            setOnClickListener { click() }
        }
        btn.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(odOfficial(context, asset))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(4f), 0, dp(4f), dp(2f))
        }
        col.addView(odText(context, label, 11f, textColor, true).apply { gravity = Gravity.CENTER; maxLines = 1 })
        if (sub.isNotEmpty()) {
            col.addView(odText(context, sub, 7.2f, textColor, true).apply {
                gravity = Gravity.CENTER; maxLines = 1; alpha = 0.8f
            })
        }
        btn.addView(col, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        return btn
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
            background = odRounded(0xF2FFFFFF.toInt(), 0, 0f, 14f, resources.displayMetrics.density)
        }
        ov.addView(panel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
            setMargins(dp(6f), dp(4f), dp(6f), dp(6f))
        })

        // 官方绿色标题条（同 status_common_header_00_sl）+ 官方返回按钮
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

        // 筛选行：全部 / 速度 / 加速 / 回復 / 其他（官方白瓷片 + 官方粉色按钮）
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
                    // 刷新筛选按钮选中态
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

    private fun buildFooter() {
        footerRow.removeAllViews()
        val items = listOf(
            Cmd("single_utx_btn_rest_main_00.png", "休息", "体力+20 幹勁+1") { engine.rest(); refresh() },
            Cmd("single_utx_btn_play_main_00.png", "外出", "体力+10 幹勁+1") { engine.outing(); refresh() },
            Cmd("single_utx_btn_raceentry_main_00.png", "目標比賽", "槽+4 SP+15") { engine.race(); refresh() },
            Cmd("single_utx_btn_skillget_main_00.png", "技能", "SP ${engine.skillPt}") { openSkillOverlay() },
            Cmd("single_utx_btn_next_main_00.png", "返回", "大廳") { onExit() }
        )
        for (cmd in items) {
            val asset = cmd.asset; val label = cmd.label; val sub = cmd.sub
            val isNext = asset.contains("next_main")
            val textCol = if (isNext) Color.rgb(255, 255, 255) else Color.rgb(52, 62, 84)
            footerRow.addView(commandButton(asset, label, sub, textCol) { cmd.fn() },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, if (asset.contains("next_main")) 1.25f else 1f).apply {
                    leftMargin = dp(2f); rightMargin = dp(2f)
                })
        }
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
            background = GradientDrawable().apply {
                cornerRadius = 8f * d
                setColor(when {
                    learned -> Color.rgb(62, 152, 86)
                    engine.skillPt >= sk.cost -> Color.rgb(84, 132, 198)
                    else -> Color.rgb(166, 170, 178)
                })
            }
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
