package cn.uma.bridge

import android.content.Context
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import cn.uma.bridge.game.CharaItem
import cn.uma.bridge.game.HallRecord
import cn.uma.bridge.game.HallStore
import cn.uma.bridge.game.SupportEffect
import cn.uma.bridge.game.SupportItem
import kotlin.math.roundToInt

/**
 * 台服「編組強化」官方页面还原（v0.29）。
 * 背景 bg_classroom.jpg、白瓷片/标题/图标/素材全部取自官方 CDN 资源卷 016 的 home / single atlas，
 * 支援卡用 572 张官方完整卡面（catalog/support_card 目录下的 .webp），不使用自绘插画或 AI 生成图。
 */
class OfficialHubView(
    context: Context,
    private val supportList: List<SupportItem>,
    private val effectMap: Map<Int, SupportEffect>,
    private val charaList: List<CharaItem>,
    initialCharaId: Int,
    initialDeck: List<Int>,
    private val onDeckChanged: (List<Int>) -> Unit,
    private val onOpenDeck: () -> Unit,
    private val onOpenTrain: () -> Unit,
    private val onExit: () -> Unit,
) : FrameLayout(context) {

    private var supportSelectedId: Int = supportList.firstOrNull()?.id ?: 0
    private var traineeSelectedId: Int = initialCharaId
    private val deck: ArrayList<Int> = ArrayList<Int>().apply {
        for (i in 0 until 6) add(initialDeck.getOrNull(i) ?: 0)
    }

    init {
        showHub()
    }

    private fun mount(v: View) {
        removeAllViews()
        addView(v, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    private fun dp(v: Float): Int = odCtx(context, v)

    private fun ts(size: Float, color: Int = Color.rgb(58, 47, 37), bold: Boolean = true): TextView =
        odText(context, "", size, color, bold)

    /** 官方背景 + 顶部 HUD + 底部页签栏 + 标题粉色缎带。内容区由调用方提供。 */
    private fun shell(
        title: String?,
        onBack: (() -> Unit)?,
        showFooter: Boolean = true,
    ): Pair<FrameLayout, LinearLayout> {
        val root = FrameLayout(context)

        val bg = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageBitmap(odOfficial(context, "bg_classroom.jpg"))
        }
        root.addView(bg, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        // 顶部 HUD（截图顶部白色半透明条：TEAM RANK / TP / RP / 金币 / 萝卜 / 選單）
        val hud = FrameLayout(context).apply {
            background = odRounded(0xD9FFFFFF.toInt(), 0, 0f, 0f, resources.displayMetrics.density)
        }
        root.addView(hud, LayoutParams(LayoutParams.MATCH_PARENT, dp(26f), Gravity.TOP).apply {
            leftMargin = dp(6f); rightMargin = dp(6f); topMargin = dp(5f)
        })
        val hudRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8f), 0, dp(8f), 0)
        }
        hud.addView(hudRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        fun hudText(t: String, weight: Float = 1f) {
            hudRow.addView(odText(context, t, 8.5f, Color.rgb(84, 92, 108), true).apply {
                maxLines = 1
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight))
        }
        hudText("TEAM RANK 5", 1.2f)
        hudText("TP 123", 0.8f)
        hudText("RP 100", 0.8f)
        hudText("金幣 12,345,678", 1.4f)
        hudText("蘿蔔 9,999", 1.0f)
        hudText("選單", 0.7f)

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12f), dp(38f), dp(12f), if (showFooter) dp(70f) else dp(12f))
        }
        root.addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        if (title != null) {
            val ribbon = FrameLayout(context).apply {
                layoutParams = LinearLayout.LayoutParams(dp(196f), dp(56f))
            }
            ribbon.addView(ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_XY
                setImageBitmap(odOfficial(context, "common_utx_frm_ribbon_01_sl.png"))
            }, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            ribbon.addView(odText(context, title, 18f, Color.WHITE, true).apply {
                gravity = Gravity.CENTER
                setShadowLayer(3f, 0f, 1.5f, 0x66000000.toInt())
            }, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
                topMargin = dp(2f)
            })
            content.addView(ribbon)
        }

        if (onBack != null) {
            val back = FrameLayout(context).apply {
                layoutParams = FrameLayout.LayoutParams(dp(54f), dp(54f), Gravity.START or Gravity.BOTTOM).apply {
                    leftMargin = dp(14f); bottomMargin = if (showFooter) dp(74f) else dp(16f)
                }
                isClickable = true
                setOnClickListener { onBack() }
            }
            back.addView(ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageBitmap(odOfficial(context, "home_utx_ico_history_back_00.png"))
                setPadding(dp(4f), dp(4f), dp(4f), dp(4f))
            }, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            root.addView(back)
        }

        if (showFooter) {
            root.addView(bottomTabs(), FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(58f), Gravity.BOTTOM).apply {
                leftMargin = dp(4f); rightMargin = dp(4f); bottomMargin = dp(4f)
            })
        }
        return root to content
    }

    private fun bottomTabs(): View {
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4f), dp(4f), dp(4f), dp(4f))
            background = odRounded(0xF2FFFFFF.toInt(), 0, 0f, 10f, resources.displayMetrics.density)
        }
        val labels = listOf("編組強化", "故事", "主頁面", "競賽", "轉蛋")
        val icons = listOf(
            "home_utx_ico_home_umamusume_15.png",
            "home_utx_ico_home_umamusume_17.png",
            "home_utx_btn_traning_00.png",
            "home_utx_ico_home_umamusume_09.png",
            "home_utx_ico_home_umamusume_00.png"
        )
        for (i in labels.indices) {
            val col = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                isClickable = true
                setOnClickListener {
                    if (i == 0) showHub()
                    else Toast.makeText(context, labels[i], Toast.LENGTH_SHORT).show()
                }
            }
            val icon = ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageBitmap(odOfficial(context, icons[i]))
            }
            col.addView(icon, LinearLayout.LayoutParams(dp(34f), dp(30f)))
            col.addView(odText(context, labels[i], 8.5f, if (i == 0) Color.rgb(235, 70, 130) else Color.rgb(92, 100, 116), i == 0).apply {
                gravity = Gravity.CENTER
                maxLines = 1
            })
            bar.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        }
        return bar
    }

    /** 截图 9：編組強化首页（3 大官方白瓷片：培育賽馬娘 / 支援卡片 / 殿堂賽馬娘） */
    private fun showHub() {
        val (root, content) = shell("編組強化", onExit)
        val spacer = View(context)
        content.addView(spacer, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        // 官方角色头像居中展示（官方 catalog/chara 原始 PNG，不使用自绘/生成图）
        val curChara = charaList.firstOrNull { it.id == traineeSelectedId } ?: charaList.firstOrNull()
        if (curChara != null) {
            val hero = ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageBitmap(odAsset(context, curChara.icon))
            }
            content.addView(hero, LinearLayout.LayoutParams(dp(190f), dp(190f)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            })
        }

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6f), 0, 0)
        }
        row.addView(hubBigTile(
            "home_utx_txt_title_00.png", "home_utx_ico_home_umamusume_03.png",
            "培育賽馬娘", true
        ) { showTraineeMenu() }, LinearLayout.LayoutParams(0, dp(104f), 1f).apply { rightMargin = dp(5f) })
        row.addView(hubBigTile(
            "home_utx_txt_title_01.png", "home_utx_ico_home_umamusume_07.png",
            "支援卡片", false
        ) { showSupportMenu() }, LinearLayout.LayoutParams(0, dp(104f), 1f).apply { leftMargin = dp(5f) })
        content.addView(row)

        content.addView(hubBigTile(
            "home_utx_txt_title_02.png", "home_utx_ico_home_umamusume_09.png",
            "殿堂賽馬娘", false
        ) { showHallMenu() }, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(82f)).apply {
            topMargin = dp(10f)
        })
        mount(root)
    }

    private fun hubBigTile(titleAsset: String, iconAsset: String, subtitle: String, wide: Boolean, click: () -> Unit): View {
        val tile = FrameLayout(context).apply {
            isClickable = true
            setOnClickListener { click() }
        }
        tile.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(odOfficial(context, if (wide) "home_utx_btn_home_sub_00.png" else "home_utx_btn_home_sub_02.png"))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        val icon = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(odOfficial(context, iconAsset))
        }
        tile.addView(icon, LayoutParams(dp(if (wide) 72f else 60f), dp(if (wide) 72f else 60f), Gravity.END or Gravity.CENTER_VERTICAL).apply {
            rightMargin = dp(10f)
        })
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), 0, dp(if (wide) 70f else 56f), 0)
        }
        col.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_START
            setImageBitmap(odOfficial(context, titleAsset))
        }, LinearLayout.LayoutParams(if (wide) dp(148f) else dp(112f), dp(if (wide) 34f else 27f)))
        col.addView(odText(context, subtitle, 10.5f, Color.rgb(110, 94, 110), true).apply {
            setPadding(0, dp(3f), 0, 0)
        })
        tile.addView(col, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        return tile
    }

    /** 截图 10：支援卡片子菜单（強化Lv / 開放上限 / 編組 / 保管室 / 一覧） */
    private fun showSupportMenu() {
        val (root, content) = shell("支援卡片", { showHub() })
        content.addView(View(context), LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        val grid = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        fun pair(left: View, right: View) {
            val r = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            r.addView(left, LinearLayout.LayoutParams(0, dp(76f), 1f).apply { rightMargin = dp(5f) })
            r.addView(right, LinearLayout.LayoutParams(0, dp(76f), 1f).apply { leftMargin = dp(5f) })
            grid.addView(r, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(8f)
            })
        }
        pair(
            menuTile("home_utx_ico_home_umamusume_04.png", "強化Lv", "提升支援卡等級") {
                supportSelectedId = supportList.firstOrNull()?.id ?: 0
                showSupportDetail()
            },
            menuTile("home_utx_ico_home_umamusume_06.png", "開放上限", "解放等級上限") {
                Toast.makeText(context, "開放上限", Toast.LENGTH_SHORT).show()
            }
        )
        pair(
            menuTile("home_utx_ico_home_umamusume_10.png", "編組", "編成支援卡牌組") { onOpenDeck() },
            menuTile("home_utx_ico_home_umamusume_08.png", "保管室", "支援卡保管室") {
                Toast.makeText(context, "保管室", Toast.LENGTH_SHORT).show()
            }
        )
        val lastRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8f), 0, 0)
        }
        lastRow.addView(menuTile("home_utx_ico_home_umamusume_07.png", "一覧", "支援卡一覧") {
            showSupportList()
        }, LinearLayout.LayoutParams(0, dp(76f), 1f).apply { rightMargin = dp(5f) })
        lastRow.addView(View(context), LinearLayout.LayoutParams(0, dp(76f), 1f).apply { leftMargin = dp(5f) })
        grid.addView(lastRow)
        content.addView(grid)
        mount(root)
    }

    /** 截图 13：培育賽馬娘子菜单 */
    private fun showTraineeMenu() {
        val (root, content) = shell("培育賽馬娘", { showHub() })
        content.addView(View(context), LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        val grid = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        fun pair(left: View, right: View) {
            val r = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            r.addView(left, LinearLayout.LayoutParams(0, dp(76f), 1f).apply { rightMargin = dp(5f) })
            r.addView(right, LinearLayout.LayoutParams(0, dp(76f), 1f).apply { leftMargin = dp(5f) })
            grid.addView(r, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(8f)
            })
        }
        pair(
            menuTile("home_utx_ico_home_umamusume_04.png", "強化覺醒Lv", "提升覺醒等級") {
                Toast.makeText(context, "強化覺醒Lv", Toast.LENGTH_SHORT).show()
            },
            menuTile("home_utx_ico_home_umamusume_05.png", "強化靈感Lv", "提升靈感等級") {
                Toast.makeText(context, "強化靈感Lv", Toast.LENGTH_SHORT).show()
            }
        )
        pair(
            menuTile("home_utx_ico_home_umamusume_14.png", "綻放天賦", "解放綻放天賦") {
                Toast.makeText(context, "綻放天賦", Toast.LENGTH_SHORT).show()
            },
            menuTile("home_utx_ico_home_umamusume_13.png", "一覧・開放", "馬娘一覧與開放") { showTraineeList() }
        )
        content.addView(grid)

        // 全宽：碎片保管室
        content.addView(wideMenuTile("home_utx_ico_home_umamusume_08.png", "碎片保管室", "") {
            Toast.makeText(context, "碎片保管室", Toast.LENGTH_SHORT).show()
        }, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(74f)).apply { topMargin = dp(8f) })
        mount(root)
    }

    /** 截图 14：殿堂賽馬娘子菜单 */
    private fun showHallMenu() {
        val (root, content) = shell("殿堂賽馬娘", { showHub() })
        content.addView(View(context), LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        content.addView(wideMenuTile("home_utx_ico_home_umamusume_09.png", "一覧", "殿堂馬娘一覧") {
            showHallList()
        }, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(78f)).apply { topMargin = dp(8f) })

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8f), 0, 0)
        }
        row.addView(menuTile("home_utx_ico_home_umamusume_10.png", "編組隊伍", "隊伍編成") {
            Toast.makeText(context, "編組隊伍", Toast.LENGTH_SHORT).show()
        }, LinearLayout.LayoutParams(0, dp(78f), 1f).apply { rightMargin = dp(5f) })
        row.addView(menuTile("home_utx_ico_home_umamusume_12.png", "特殊轉籍", "特殊轉籍") {
            Toast.makeText(context, "特殊轉籍", Toast.LENGTH_SHORT).show()
        }, LinearLayout.LayoutParams(0, dp(78f), 1f).apply { leftMargin = dp(5f) })
        content.addView(row)
        mount(root)
    }

    private fun menuTile(iconAsset: String, title: String, sub: String, click: () -> Unit): View {
        val tile = FrameLayout(context).apply {
            isClickable = true
            setOnClickListener { click() }
        }
        tile.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(odOfficial(context, "home_utx_btn_home_sub_02.png"))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        tile.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(odOfficial(context, iconAsset))
        }, LayoutParams(dp(54f), dp(54f), Gravity.START or Gravity.CENTER_VERTICAL).apply {
            leftMargin = dp(10f)
        })
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(70f), 0, dp(6f), 0)
        }
        col.addView(odText(context, title, 15f, Color.rgb(64, 52, 74), true).apply {
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        })
        if (sub.isNotEmpty()) {
            col.addView(odText(context, sub, 8.5f, Color.rgb(128, 116, 138), false).apply {
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dp(2f), 0, 0)
            })
        }
        tile.addView(col, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        return tile
    }

    private fun wideMenuTile(iconAsset: String, title: String, sub: String, click: () -> Unit): View {
        val tile = FrameLayout(context).apply {
            isClickable = true
            setOnClickListener { click() }
        }
        tile.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(odOfficial(context, "home_utx_btn_home_sub_00.png"))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        tile.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(odOfficial(context, iconAsset))
        }, LayoutParams(dp(58f), dp(58f), Gravity.START or Gravity.CENTER_VERTICAL).apply {
            leftMargin = dp(14f)
        })
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(84f), 0, dp(10f), 0)
        }
        col.addView(odText(context, title, 16f, Color.rgb(64, 52, 74), true))
        if (sub.isNotEmpty()) {
            col.addView(odText(context, sub, 9f, Color.rgb(128, 116, 138), false).apply {
                setPadding(0, dp(2f), 0, 0)
            })
        }
        tile.addView(col, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        return tile
    }

    /** 截图 11：支援卡片一覧（5 列官方卡面网格、底部持有數/篩選/降序） */
    private fun showSupportList() {
        val (root, content) = shell(null, { showSupportMenu() })
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
            background = odRounded(0xF2FFFFFF.toInt(), 0, 0f, 16f, resources.displayMetrics.density)
        }
        val head = FrameLayout(context)
        head.addView(odText(context, "支援卡片一覧", 16f, Color.WHITE, true).apply {
            setPadding(dp(14f), dp(8f), dp(14f), dp(8f))
            background = odRounded(Color.rgb(118, 92, 170), 0, 0f, 8f, resources.displayMetrics.density)
        }, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.START })
        panel.addView(head, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        val grid = GridView(context).apply {
            numColumns = 5
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            horizontalSpacing = dp(4f)
            verticalSpacing = dp(6f)
            setPadding(0, dp(6f), 0, dp(4f))
            clipToPadding = false
            setSelector(android.R.color.transparent)
            setCacheColorHint(Color.TRANSPARENT)
            setBackgroundColor(Color.TRANSPARENT)
        }
        grid.adapter = HubCardGridAdapter(supportList) { item ->
            supportSelectedId = item.id
            showSupportDetail()
        }
        panel.addView(grid, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        val foot = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(3f), 0, 0)
        }
        foot.addView(odText(context, "持有數 ${supportList.size}/${supportList.size}", 10f, Color.rgb(86, 74, 62), true))
        foot.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        foot.addView(odText(context, "篩選 ON", 10f, Color.rgb(86, 74, 62), true))
        foot.addView(odText(context, "　開放上限", 10f, Color.rgb(86, 74, 62), true))
        foot.addView(odText(context, "　降序", 10f, Color.rgb(86, 74, 62), true))
        panel.addView(foot)
        content.addView(panel, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        mount(root)
    }

    /** 截图 4/12：強化Lv 详情（左右布局 + 固有/支援效果 + 5 列卡格 + 選擇） */
    private fun showSupportDetail() {
        val (root, content) = shell(null, { showSupportList() })
        val item = supportList.firstOrNull { it.id == supportSelectedId } ?: supportList.firstOrNull()
        val eff = item?.let { effectMap[it.id] }

        val tabs = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(6f))
        }
        tabs.addView(odText(context, "強化Lv", 14f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            background = odRounded(Color.rgb(236, 92, 150), 0, 0f, 8f, resources.displayMetrics.density)
        }, LinearLayout.LayoutParams(dp(120f), dp(36f)).apply { rightMargin = dp(6f) })
        tabs.addView(odText(context, "開放上限", 14f, Color.rgb(92, 80, 96), true).apply {
            gravity = Gravity.CENTER
            background = odRounded(0xE6FFFFFF.toInt(), 0, 0f, 8f, resources.displayMetrics.density)
        }, LinearLayout.LayoutParams(dp(120f), dp(36f)))
        content.addView(tabs)

        val top = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            background = odRounded(0xF2FFFFFF.toInt(), 0, 0f, 12f, resources.displayMetrics.density)
            setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
        }
        if (item != null) {
            val cardBox = FrameLayout(context)
            cardBox.addView(ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_XY
                setImageBitmap(odOfficial(context, if (item.rarityLabel == "SSR") "supportcard_bg_ssr.png" else "supportcard_bg_sr.png"))
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            cardBox.addView(ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setImageBitmap(odAsset(context, "catalog/support_card/${item.id}.webp") ?: odAsset(context, item.icon))
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
                setMargins(dp(3f), dp(3f), dp(3f), dp(3f))
            })
            cardBox.addView(odText(context, item.short, 8.5f, Color.WHITE, true).apply {
                gravity = Gravity.CENTER
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(3f), dp(1f), dp(3f), dp(2f))
                background = odRounded(0xBB241E2E.toInt(), 0, 0f, 0f, resources.displayMetrics.density)
            }, LayoutParams(LayoutParams.MATCH_PARENT, dp(17f), Gravity.BOTTOM))
            top.addView(cardBox, LinearLayout.LayoutParams(dp(118f), dp(158f)))

            val info = ScrollView(context).apply {
                setPadding(dp(8f), 0, 0, 0)
                isFillViewport = true
            }
            val infoCol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            infoCol.addView(odText(context, "${item.rarityLabel} ${item.name}", 12.5f, Color.rgb(56, 46, 38), true).apply {
                maxLines = 2; ellipsize = TextUtils.TruncateAt.END
            })
            infoCol.addView(odText(context, "固有加成", 10.5f, Color.rgb(236, 92, 150), true).apply {
                setPadding(0, dp(5f), 0, dp(2f))
            })
            val uniqueText = if (eff != null && eff.uniqueDesc.isNotEmpty()) eff.uniqueDesc else "—"
            infoCol.addView(odText(context, uniqueText, 9.5f, Color.rgb(78, 68, 58), false).apply {
                setLineSpacing(dp(1.5f).toFloat(), 1f)
            })
            infoCol.addView(odText(context, "支援效果", 10.5f, Color.rgb(236, 92, 150), true).apply {
                setPadding(0, dp(5f), 0, dp(2f))
            })
            if (eff != null) {
                val lines = ArrayList<String>()
                if (eff.youQing > 0f) lines.add("友情加成 +${fmt1(eff.youQing)}%")
                if (eff.xunLian > 0) lines.add("訓練效果 +${eff.xunLian}%")
                if (eff.ganJing > 0) lines.add("幹勁效果 +${eff.ganJing}%")
                if (eff.initialJiBan > 0) lines.add("初期羈絆 +${eff.initialJiBan}")
                if (eff.deYiLv > 0f) lines.add("得意率 +${fmt1(eff.deYiLv)}")
                val attrNames = arrayOf("速度", "耐力", "力量", "根性", "智力", "技能點")
                for (i in 0 until 6) if (eff.bonus.getOrNull(i) ?: 0 > 0) lines.add("${attrNames[i]}訓練加成 +${eff.bonus[i]}%")
                for (s in lines) {
                    infoCol.addView(odText(context, "・$s", 9.2f, Color.rgb(78, 68, 58), false))
                }
            }
            info.addView(infoCol, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            top.addView(info, LinearLayout.LayoutParams(0, dp(158f), 1f))
        }
        content.addView(top, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        // 粉色「支援協力加成」按钮
        val bonus = odText(context, "支援協力加成  ${if (eff != null) fmt2(eff.youQing + eff.xunLian + eff.bonus.sum() * 1f) else "0.00"}%", 14f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            background = odRounded(Color.rgb(240, 112, 168), 0, 0f, 10f, resources.displayMetrics.density)
        }
        content.addView(bonus, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(42f)).apply {
            topMargin = dp(6f)
        })

        val grid = GridView(context).apply {
            numColumns = 5
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            horizontalSpacing = dp(4f)
            verticalSpacing = dp(5f)
            setPadding(0, dp(5f), 0, dp(4f))
            clipToPadding = false
            setSelector(android.R.color.transparent)
            setCacheColorHint(Color.TRANSPARENT)
            setBackgroundColor(Color.TRANSPARENT)
        }
        grid.adapter = HubCardGridAdapter(supportList) { it ->
            supportSelectedId = it.id
            showSupportDetail()
        }
        content.addView(grid, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        val bottom = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        bottom.addView(odText(context, "選擇", 15f, Color.rgb(64, 52, 44), true).apply {
            gravity = Gravity.CENTER
            background = odRounded(0xF2FFFFFF.toInt(), Color.rgb(210, 198, 214), 1.2f, 16f, resources.displayMetrics.density)
            isClickable = true
            setOnClickListener {
                if (item != null) {
                    val idx = deck.indexOfFirst { it <= 0 }
                    if (idx >= 0) deck[idx] = item.id else deck[0] = item.id
                    onDeckChanged(deck.filter { it > 0 })
                    Toast.makeText(context, "已加入編組：${item.short}", Toast.LENGTH_SHORT).show()
                }
            }
        }, LinearLayout.LayoutParams(0, dp(42f), 1f))
        bottom.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(odOfficial(context, "common_utx_btn_sort_00.png"))
            setPadding(dp(5f), dp(5f), dp(5f), dp(5f))
            isClickable = true
            setOnClickListener { Toast.makeText(context, "降序", Toast.LENGTH_SHORT).show() }
        }, LinearLayout.LayoutParams(dp(46f), dp(42f)).apply { leftMargin = dp(8f) })
        content.addView(bottom, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        mount(root)
    }

    /** 截图 16：育成賽馬娘一覧・開放（5 列官方角色头像 + 覚醒Lv5 + 星） */
    private fun showTraineeList() {
        val (root, content) = shell(null, { showTraineeMenu() })
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
            background = odRounded(0xF2FFFFFF.toInt(), 0, 0f, 16f, resources.displayMetrics.density)
        }
        val head = odText(context, "育成賽馬娘一覧・開放", 15f, Color.WHITE, true).apply {
            setPadding(dp(14f), dp(7f), dp(14f), dp(7f))
            background = odRounded(Color.rgb(118, 92, 170), 0, 0f, 8f, resources.displayMetrics.density)
        }
        panel.addView(head, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        val grid = GridView(context).apply {
            numColumns = 5
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            horizontalSpacing = dp(4f)
            verticalSpacing = dp(6f)
            setPadding(0, dp(6f), 0, dp(4f))
            clipToPadding = false
            setSelector(android.R.color.transparent)
            setCacheColorHint(Color.TRANSPARENT)
            setBackgroundColor(Color.TRANSPARENT)
        }
        grid.adapter = HubCharaGridAdapter(charaList, hall = false) { c ->
            traineeSelectedId = c.id
            Toast.makeText(context, "已選擇：${c.name}", Toast.LENGTH_SHORT).show()
        }
        panel.addView(grid, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        val foot = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        foot.addView(odText(context, "篩選 OFF", 10f, Color.rgb(86, 74, 62), true))
        foot.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        foot.addView(odText(context, "★數　降序", 10f, Color.rgb(86, 74, 62), true))
        panel.addView(foot)
        content.addView(panel, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        mount(root)
    }

    /** 截图 15：殿堂賽馬娘一覧（只显示育成结束登录的赛马娘；初始为空） */
    private fun showHallList() {
        val records = HallStore.load(context)
        val (root, content) = shell(null, { showHallMenu() })
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
            background = odRounded(0xEFFFFFFF.toInt(), 0, 0f, 16f, resources.displayMetrics.density)
        }
        // 官方色板 sprite 染蓝 + 白字标题（同游戏蓝色标题牌）
        val head = FrameLayout(context)
        head.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(odOfficial(context, "common_utx_frm_colorplate_00_sl.png"))
            colorFilter = PorterDuffColorFilter(Color.rgb(66, 132, 208), PorterDuff.Mode.SRC_IN)
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        head.addView(odText(context, "殿堂賽馬娘一覧", 15f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        panel.addView(head, LinearLayout.LayoutParams(dp(156f), dp(36f)))

        if (records.isEmpty()) {
            val empty = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(16f), dp(30f), dp(16f), dp(30f))
            }
            empty.addView(ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                alpha = 0.55f
                setImageBitmap(odOfficial(context, "home_utx_ico_home_umamusume_09.png"))
            }, LinearLayout.LayoutParams(dp(84f), dp(84f)))
            empty.addView(odText(context, "殿堂賽馬娘はまだいません", 14f, Color.rgb(84, 74, 64), true).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(10f), 0, dp(4f))
            })
            empty.addView(odText(context, "育成を完了すると、ここに殿堂登録されます", 10.5f, Color.rgb(130, 118, 108), false).apply {
                gravity = Gravity.CENTER
            })
            panel.addView(empty, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        } else {
            val grid = GridView(context).apply {
                numColumns = 5
                stretchMode = GridView.STRETCH_COLUMN_WIDTH
                horizontalSpacing = dp(4f)
                verticalSpacing = dp(6f)
                setPadding(0, dp(6f), 0, dp(4f))
                clipToPadding = false
                setSelector(android.R.color.transparent)
                setCacheColorHint(Color.TRANSPARENT)
                setBackgroundColor(Color.TRANSPARENT)
            }
            grid.adapter = HubHallGridAdapter(records, charaList) { rec ->
                val c = charaList.firstOrNull { it.id == rec.charaId }
                Toast.makeText(context, "${c?.name ?: rec.name}　${rec.rank}　${rec.score}", Toast.LENGTH_SHORT).show()
            }
            panel.addView(grid, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        }
        val foot = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        foot.addView(odText(context, "登録數 ${records.size}", 10f, Color.rgb(255, 255, 255), true).apply {
            setShadowLayer(2f, 0f, 1f, 0x88000000.toInt())
        })
        foot.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        foot.addView(odText(context, "篩選 OFF　登録日期　降序", 10f, Color.rgb(255, 255, 255), true).apply {
            setShadowLayer(2f, 0f, 1f, 0x88000000.toInt())
        })
        panel.addView(foot)
        content.addView(panel, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        mount(root)
    }

    private fun fmt1(v: Float): String = ((v * 10f).roundToInt() / 10f).toString()
    private fun fmt2(v: Float): String = ((v * 100f).roundToInt() / 100f).toString()
}

/** 5 列官方完整支援卡面（300×400 webp + 官方 SSR/SR 框 + Lv50 白条） */
private class HubCardGridAdapter(
    private val items: List<SupportItem>,
    private val onClick: (SupportItem) -> Unit,
) : BaseAdapter() {
    override fun getCount(): Int = items.size
    override fun getItem(position: Int): Any = items[position]
    override fun getItemId(position: Int): Long = items[position].id.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
        val ctx = parent!!.context
        val item = items[position]
        val cell = FrameLayout(ctx)
        val d = ctx.resources.displayMetrics.density
        val border = ImageView(ctx).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(odOfficial(ctx, if (item.rarityLabel == "SSR") "supportcard_bg_ssr.png" else "supportcard_bg_sr.png"))
        }
        cell.addView(border, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        val art = ImageView(ctx).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageBitmap(odAsset(ctx, "catalog/support_card/${item.id}.webp") ?: odAsset(ctx, item.icon))
        }
        val inset = (1.5f * d + 0.5f).toInt()
        cell.addView(art, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT).apply {
            setMargins(inset, inset, inset, inset)
        })
        val lv = TextView(ctx).apply {
            text = "Lv50"
            textSize = 7.5f
            setTextColor(Color.rgb(74, 62, 52))
            gravity = Gravity.CENTER
            includeFontPadding = false
            background = GradientDrawable().apply {
                cornerRadius = 3f * d
                setColor(0xEEFFFFFF.toInt())
            }
        }
        cell.addView(lv, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, (12f * d + 0.5f).toInt(), Gravity.BOTTOM).apply {
            leftMargin = (3f * d).toInt(); rightMargin = (3f * d).toInt(); bottomMargin = (3f * d).toInt()
        })
        cell.isClickable = true
        cell.setOnClickListener { onClick(item) }
        return cell
    }
}

/** 5 列官方角色头像（育成一覧：金框+覚醒Lv5+星；殿堂一覧：圆形勋章+ランク+分数） */
private class HubCharaGridAdapter(
    private val chars: List<CharaItem>,
    private val hall: Boolean,
    private val onClick: (CharaItem) -> Unit,
) : BaseAdapter() {
    override fun getCount(): Int = chars.size
    override fun getItem(position: Int): Any = chars[position]
    override fun getItemId(position: Int): Long = chars[position].id.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
        val ctx = parent!!.context
        val c = chars[position]
        val d = ctx.resources.displayMetrics.density
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            isClickable = true
            setOnClickListener { onClick(c) }
        }
        val box = FrameLayout(ctx)
        if (hall) {
            // 白瓷片底 + 圆形头像 + 官方 SSR 金框（缩成圆形裁切效果用 clipToOutline 需要 API21+，这里用圆角框）
            box.addView(ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.FIT_XY
                setImageBitmap(odOfficial(ctx, "supportcard_bg_ssr.png"))
            }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            box.addView(ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setImageBitmap(odAsset(ctx, c.icon))
            }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT).apply {
                val ins = (2f * d).toInt(); setMargins(ins, ins, ins, ins)
            })
        } else {
            box.addView(ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.FIT_XY
                setImageBitmap(odOfficial(ctx, "supportcard_bg_ssr.png"))
            }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            box.addView(ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setImageBitmap(odAsset(ctx, c.icon))
            }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT).apply {
                val ins = (2f * d).toInt(); setMargins(ins, ins, ins, ins)
            })
        }
        val badge = TextView(ctx).apply {
            text = if (hall) "SS+" else "覚醒Lv5"
            textSize = if (hall) 7.5f else 6.8f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            includeFontPadding = false
            setPadding(0, (1f * d).toInt(), 0, (1f * d).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 3f * d
                setColor(if (hall) Color.rgb(238, 138, 60) else Color.rgb(76, 124, 208))
            }
        }
        box.addView(badge, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP).apply {
            leftMargin = (3f * d).toInt(); rightMargin = (3f * d).toInt(); topMargin = (3f * d).toInt()
        })
        if (hall) {
            box.addView(TextView(ctx).apply {
                text = "${(c.id % 900 + 100)}"
                textSize = 7.5f
                setTextColor(Color.WHITE)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                includeFontPadding = false
                background = GradientDrawable().apply {
                    cornerRadius = 3f * d
                    setColor(0xCC2A3448.toInt())
                }
            }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM).apply {
                leftMargin = (3f * d).toInt(); rightMargin = (3f * d).toInt(); bottomMargin = (3f * d).toInt()
            })
        }
        // 1:1.33 卡面比例
        col.addView(box, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (82f * d).toInt()))
        col.addView(TextView(ctx).apply {
            text = if (hall) "UG1　16500" else c.name
            textSize = 7.5f
            setTextColor(if (hall) Color.rgb(255, 255, 255) else Color.rgb(64, 52, 42))
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            includeFontPadding = false
            setPadding(0, (2f * d).toInt(), 0, 0)
            if (hall) setShadowLayer(2f, 0f, 1f, 0x88000000.toInt())
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        return col
    }
}

/** 殿堂赛马娘卡片：官方圆角底板(single frm_status_chara) + 官方色板(rank/编号) + 官方 statusrank 图标 */
private class HubHallGridAdapter(
    private val records: List<HallRecord>,
    private val chars: List<CharaItem>,
    private val onClick: (HallRecord) -> Unit,
) : BaseAdapter() {
    override fun getCount(): Int = records.size
    override fun getItem(position: Int): Any = records[position]
    override fun getItemId(position: Int): Long = records[position].date

    private val pastels = intArrayOf(
        0xFFE7E4FF.toInt(), 0xFFD9F0FF.toInt(), 0xFFFFE3F0.toInt(), 0xFFFFF1D6.toInt(), 0xFFE0F8E8.toInt()
    )

    override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
        val ctx = parent!!.context
        val r = records[position]
        val c = chars.firstOrNull { it.id == r.charaId }
        val d = ctx.resources.displayMetrics.density
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            isClickable = true
            setOnClickListener { onClick(r) }
        }
        val box = FrameLayout(ctx)
        box.addView(ImageView(ctx).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(odOfficial(ctx, "single_utx_frm_status_chara_00_sl.png"))
            colorFilter = PorterDuffColorFilter(pastels[(r.charaId + r.charaId / 7) % pastels.size], PorterDuff.Mode.SRC_IN)
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        box.addView(ImageView(ctx).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageBitmap(odAsset(ctx, c?.icon ?: ""))
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT).apply {
            val ins = (3f * d).toInt(); setMargins(ins, ins, ins, ins)
        })
        // 顶部评价缎带（官方色板 tint 橙 + 白字）
        val rankBox = FrameLayout(ctx)
        rankBox.addView(ImageView(ctx).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(odOfficial(ctx, "common_utx_frm_colorplate_00_sl.png"))
            colorFilter = PorterDuffColorFilter(Color.rgb(238, 138, 60), PorterDuff.Mode.SRC_IN)
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        rankBox.addView(TextView(ctx).apply {
            text = r.rank
            textSize = 8.2f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            includeFontPadding = false
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        box.addView(rankBox, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, (18f * d).toInt(), Gravity.TOP).apply {
            leftMargin = (2f * d).toInt(); rightMargin = (2f * d).toInt(); topMargin = (2f * d).toInt()
        })
        // 底部角色编号胶囊
        val idBox = FrameLayout(ctx)
        idBox.addView(ImageView(ctx).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(odOfficial(ctx, "common_utx_frm_colorplate_00_sl.png"))
            colorFilter = PorterDuffColorFilter(0xCC2A3448.toInt(), PorterDuff.Mode.SRC_IN)
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        idBox.addView(TextView(ctx).apply {
            text = "${r.charaId}"
            textSize = 7.6f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            includeFontPadding = false
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        box.addView(idBox, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, (16f * d).toInt(), Gravity.BOTTOM).apply {
            leftMargin = (4f * d).toInt(); rightMargin = (4f * d).toInt(); bottomMargin = (2f * d).toInt()
        })
        col.addView(box, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (82f * d).toInt()))
        // 底部一行：官方 statusrank 图标 + 评价值
        val bottom = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        bottom.addView(ImageView(ctx).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(odOfficial(ctx, "rankicon_utx_ico_statusrank_%02d.png".format(r.rankIcon)))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, (18f * d).toInt()))
        bottom.addView(TextView(ctx).apply {
            text = " ${r.score}"
            textSize = 8.5f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            includeFontPadding = false
            setShadowLayer(2f, 0f, 1f, 0x88000000.toInt())
        })
        col.addView(bottom, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = (2f * d).toInt()
        })
        return col
    }
}
