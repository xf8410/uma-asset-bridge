package cn.uma.bridge

import android.content.Context
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import cn.uma.bridge.game.CharaItem
import cn.uma.bridge.game.SupportEffect
import cn.uma.bridge.game.SupportItem
import kotlin.math.max

/**
 * 官方资源复刻的育成/编成页面（v0.28）。
 * 所有界面底板/背景/按钮/图标均取自游戏 CDN 原始资产（资源卷 016 atlas / 028 bg / 031 outgame /
 * 035-036 supportcard / 039 single），卡片使用官方完整卡面 tex_support_card_*，不是自绘背景或圆角卡片。
 */

fun odp(view: View, v: Float): Int =
    (v * view.resources.displayMetrics.density + 0.5f).toInt()

fun odCtx(ctx: Context, v: Float): Int =
    (v * ctx.resources.displayMetrics.density + 0.5f).toInt()

fun odInsets(view: View) {
    view.setOnApplyWindowInsetsListener { v, ins ->
        val top: Int
        val bottom: Int
        if (Build.VERSION.SDK_INT >= 30) {
            val i = ins.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            top = i.top
            bottom = i.bottom
        } else {
            @Suppress("DEPRECATION")
            top = ins.systemWindowInsetTop
            @Suppress("DEPRECATION")
            bottom = ins.systemWindowInsetBottom
        }
        v.setPadding(v.paddingLeft, top, v.paddingRight, bottom)
        ins
    }
}

fun odRounded(fill: Int, stroke: Int = 0, strokeDp: Float = 1.5f, radiusDp: Float, density: Float): GradientDrawable =
    GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radiusDp * density
        setColor(fill)
        if (stroke != 0) setStroke(max(1, (strokeDp * density + 0.5f).toInt()), stroke)
    }

fun odText(ctx: Context, text: String, sizeSp: Float, color: Int, bold: Boolean = false): TextView =
    TextView(ctx).apply {
        this.text = text
        textSize = sizeSp
        setTextColor(color)
        includeFontPadding = false
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

fun odAsset(ctx: Context, path: String): android.graphics.Bitmap? = AssetBitmaps.load(ctx, path)

fun odOfficial(ctx: Context, name: String): android.graphics.Bitmap? = AssetBitmaps.load(ctx, "ui/official/$name")

/** 官方 UI 底板/按钮素材直接作为 View 背景（可选用官方白/灰底染色，不再用 GradientDrawable 自绘圆角块）。 */
fun odBg(ctx: Context, name: String, tint: Int? = null): android.graphics.drawable.BitmapDrawable? {
    val bmp = odOfficial(ctx, name) ?: return null
    return android.graphics.drawable.BitmapDrawable(ctx.resources, bmp).apply {
        if (tint != null) setColorFilter(tint, PorterDuff.Mode.SRC_IN)
    }
}

/** 官方白色半透明页头 + 官方绿色返回按钮（common_utx_btn_arrow_m_00 旋转 180°）+ 居中标题 */
class OfficialScaffold(
    context: Context,
    bgAsset: String,
    title: String,
    onBack: () -> Unit,
) : FrameLayout(context) {
    val body: FrameLayout = FrameLayout(context)
    val header: FrameLayout = FrameLayout(context)

    init {
        setBackgroundColor(Color.rgb(20, 24, 30))
        val bg = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageBitmap(odOfficial(context, bgAsset))
        }
        addView(bg, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.TRANSPARENT)
        }
        odInsets(content)
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        header.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, odCtx(context, 54f))
        val strip = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(odOfficial(context, "common_utx_bg_white_00_sl.png"))
            alpha = 0.88f
        }
        header.addView(strip, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        val titleTv = odText(context, title, 19f, Color.rgb(62, 51, 40), true).apply {
            gravity = Gravity.CENTER
        }
        header.addView(titleTv, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        val back = ImageView(context).apply {
            setImageBitmap(odOfficial(context, "common_utx_btn_arrow_m_00.png"))
            rotation = 180f
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(odCtx(context, 5f), odCtx(context, 5f), odCtx(context, 5f), odCtx(context, 5f))
            isClickable = true
            setOnClickListener { onBack() }
        }
        val backLp = LayoutParams(odCtx(context, 44f), odCtx(context, 44f), Gravity.START or Gravity.CENTER_VERTICAL).apply {
            leftMargin = odCtx(context, 8f)
        }
        header.addView(back, backLp)
        content.addView(header)
        content.addView(body, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
    }
}

private class OfficialPillButton(
    context: Context,
    label: String,
    green: Boolean = false,
    onClick: () -> Unit,
) : FrameLayout(context) {
    init {
        val d = resources.displayMetrics.density
        val bg = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(odOfficial(context, "common_utx_btn_skill_base_00_sl.png"))
            if (green) setColorFilter(PorterDuffColorFilter(Color.rgb(116, 190, 54), PorterDuff.Mode.MULTIPLY))
        }
        addView(bg, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        val tv = odText(context, label, 14f, if (green) Color.WHITE else Color.rgb(74, 60, 46), true).apply {
            gravity = Gravity.CENTER
        }
        addView(tv, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        minimumHeight = odCtx(context, 44f)
        isClickable = true
        setOnClickListener { onClick() }
    }
}

private class OfficialNextButton(
    context: Context,
    label: String,
    onClick: () -> Unit,
) : FrameLayout(context) {
    init {
        val bg = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(odOfficial(context, "single_utx_btn_next_main_00.png"))
        }
        addView(bg, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        if (label == "次へ") {
            val txt = ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageBitmap(odOfficial(context, "single_utx_txt_next_00.png"))
            }
            addView(txt, LayoutParams(odCtx(context, 70f), odCtx(context, 38f), Gravity.CENTER).apply {
                topMargin = -odCtx(context, 2f)
            })
        } else {
            val tv = odText(context, label, 16f, Color.rgb(255, 255, 255), true).apply {
                gravity = Gravity.CENTER
            }
            addView(tv, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }
        isClickable = true
        setOnClickListener { onClick() }
    }
}

/** 官方卡面 + 官方稀有度渐变边框（supportcard_bg_ssr / bg_sr）+ 官方属性图标 */
class OfficialCardTile(
    context: Context,
    private val item: SupportItem,
    private val compact: Boolean = false,
) : FrameLayout(context) {
    init {
        val d = resources.displayMetrics.density
        setBackgroundColor(Color.TRANSPARENT)
        val border = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            val name = if (item.rarityLabel == "SSR") "supportcard_bg_ssr.png" else "supportcard_bg_sr.png"
            setImageBitmap(odOfficial(context, name))
            if (item.rarityLabel == "R") {
                setColorFilter(PorterDuffColorFilter(Color.rgb(165, 182, 200), PorterDuff.Mode.MULTIPLY))
            }
        }
        addView(border, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        val art = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            val bmp = odAsset(context, "catalog/support_card/${item.id}.webp")
                ?: odAsset(context, item.icon)
            setImageBitmap(bmp)
        }
        val inset = odCtx(context, if (compact) 2f else 3.5f)
        addView(art, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
            setMargins(inset, inset, inset, inset)
        })

        val rarity = odText(context, item.rarityLabel, if (compact) 8.5f else 9.5f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            setPadding(odCtx(context, 4f), odCtx(context, 1f), odCtx(context, 4f), odCtx(context, 1f))
            background = odBg(
                context, "common_utx_frm_btnstatus_00_sl.png",
                if (item.rarityLabel == "SSR") Color.rgb(196, 96, 180) else if (item.rarityLabel == "SR") Color.rgb(96, 142, 208) else Color.rgb(126, 146, 168)
            )
        }
        addView(rarity, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.START or Gravity.TOP).apply {
            leftMargin = odCtx(context, 4f); topMargin = odCtx(context, 4f)
        })
        if (item.kind >= 2) {
            val badge = odText(context, if (item.kind == 3) "チーム" else "友人", if (compact) 7f else 8f, Color.WHITE, true).apply {
                setPadding(odCtx(context, 4f), odCtx(context, 1f), odCtx(context, 4f), odCtx(context, 1f))
                background = odBg(context, "common_utx_frm_btnstatus_00_sl.png", if (item.kind == 3) Color.rgb(76, 142, 208) else Color.rgb(240, 96, 150))
            }
            addView(badge, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.TOP).apply {
                rightMargin = odCtx(context, 4f); topMargin = odCtx(context, 4f)
            })
        }
        if (!compact) {
            val info = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setGravity(Gravity.CENTER_VERTICAL)
                setPadding(odCtx(context, 4f), odCtx(context, 2f), odCtx(context, 4f), odCtx(context, 2f))
                background = odBg(context, "common_utx_frm_info_bg_00_sl.png")
            }
            val name = odText(context, item.short, 9.5f, Color.rgb(58, 47, 37), true).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            info.addView(name, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(odText(context, "Lv50", 8f, Color.rgb(104, 88, 72), true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(odText(context, "◆◆◆◆", 7.5f, Color.rgb(214, 88, 142), true))
            val iconRes = odOfficial(context, "common_utx_ico_charastatus_0${item.axis}.png")
            if (item.axis in 0..4 && iconRes != null) {
                row.addView(ImageView(context).apply {
                    setImageBitmap(iconRes)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }, LinearLayout.LayoutParams(odCtx(context, 14f), odCtx(context, 14f)).apply { leftMargin = odCtx(context, 3f) })
            }
            info.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(info, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        }
    }
}

/** 5 列支援卡片列表：按屏幕宽度与官方卡面 300×400（3:4）计算单元高度，完整显示卡面不裁切。 */
fun odSupportTileHeight(ctx: Context, totalHorizontalDp: Float = 52f): Int {
    val wpx = (ctx.resources.displayMetrics.widthPixels - odCtx(ctx, totalHorizontalDp)).coerceAtLeast(1) / 5
    return (wpx * 4f / 3f).toInt().coerceAtLeast(odCtx(ctx, 60f))
}

/** 支援卡片一覧 5 列紧凑卡：官方卡面 + 官方稀有度边框 + SSR/属性图标 + 突破◆/Lv50（同游戏列表样式） */
class OfficialSupportListTile(
    context: Context,
    private val item: SupportItem,
    private val selected: Boolean = false,
) : FrameLayout(context) {
    init {
        val d = resources.displayMetrics.density
        setBackgroundColor(Color.TRANSPARENT)
        addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            val name = if (item.rarityLabel == "SSR") "supportcard_bg_ssr.png" else "supportcard_bg_sr.png"
            setImageBitmap(odOfficial(context, name))
            if (item.rarityLabel == "R") setColorFilter(PorterDuffColorFilter(Color.rgb(165, 182, 200), PorterDuff.Mode.MULTIPLY))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(odAsset(context, "catalog/support_card/${item.id}.webp") ?: odAsset(context, item.icon))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
            val ins = odCtx(context, 1f); setMargins(ins, ins, ins, ins)
        })

        // 左上稀有度：官方色板 tint + 白字
        val rarityBg = when (item.rarityLabel) {
            "SSR" -> Color.rgb(226, 120, 186)
            "SR" -> Color.rgb(118, 158, 214)
            else -> Color.rgb(140, 152, 168)
        }
        val rarity = FrameLayout(context)
        rarity.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(odOfficial(context, "common_utx_frm_colorplate_00_sl.png"))
            colorFilter = PorterDuffColorFilter(rarityBg, PorterDuff.Mode.SRC_IN)
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        rarity.addView(odText(context, item.rarityLabel, 6.8f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(rarity, LayoutParams(odCtx(context, 30f), odCtx(context, 14f), Gravity.START or Gravity.TOP).apply {
            leftMargin = odCtx(context, 3f); topMargin = odCtx(context, 3f)
        })

        // 右上类型图标：速度/耐力/力量/根性/智力 用官方属性图标；友人/团队用文字牌
        if (item.kind == 1 && item.axis in 0..4) {
            val iconBox = FrameLayout(context)
            iconBox.addView(ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_XY
                setImageBitmap(odOfficial(context, "common_utx_frm_colorplate_00_sl.png"))
                colorFilter = PorterDuffColorFilter(0xF2FFFFFF.toInt(), PorterDuff.Mode.SRC_IN)
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            iconBox.addView(ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageBitmap(odOfficial(context, "common_utx_ico_charastatus_0${item.axis}.png"))
                setPadding(odCtx(context, 2f), odCtx(context, 2f), odCtx(context, 2f), odCtx(context, 2f))
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            addView(iconBox, LayoutParams(odCtx(context, 17f), odCtx(context, 17f), Gravity.END or Gravity.TOP).apply {
                rightMargin = odCtx(context, 3f); topMargin = odCtx(context, 3f)
            })
        } else if (item.kind >= 2) {
            val badge = odText(context, if (item.kind == 3) "チーム" else "友人", 6.2f, Color.WHITE, true).apply {
                gravity = Gravity.CENTER
                background = odBg(context, "common_utx_frm_btnstatus_00_sl.png", if (item.kind == 3) Color.rgb(76, 142, 208) else Color.rgb(240, 150, 70))
            }
            addView(badge, LayoutParams(odCtx(context, 28f), odCtx(context, 14f), Gravity.END or Gravity.TOP).apply {
                rightMargin = odCtx(context, 3f); topMargin = odCtx(context, 3f)
            })
        }

        // 底部：官方白色胶囊条（◆◆◆◆ + 深色 Lv50，同官方「支援卡片一覧」截图）
        val bottom = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL or Gravity.CENTER_HORIZONTAL
            setPadding(odCtx(context, 2f), 0, odCtx(context, 2f), 0)
            background = odBg(context, "common_utx_frm_info_bg_00_sl.png")
        }
        bottom.addView(odText(context, "◆◆◆◆", 5.6f, Color.rgb(86, 170, 224), true).apply {
            includeFontPadding = false
        })
        bottom.addView(odText(context, "Lv50", 8f, Color.rgb(64, 66, 80), true).apply {
            includeFontPadding = false
            setPadding(odCtx(context, 3f), 0, 0, 0)
        })
        addView(bottom, LayoutParams(LayoutParams.MATCH_PARENT, odCtx(context, 17f), Gravity.BOTTOM).apply {
            leftMargin = odCtx(context, 3f); rightMargin = odCtx(context, 3f); bottomMargin = odCtx(context, 3f)
        })

        if (selected) {
            addView(ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageBitmap(odOfficial(context, "single_utx_ico_actionflow_check_00.png"))
            }, LayoutParams(odCtx(context, 18f), odCtx(context, 18f), Gravity.END or Gravity.TOP).apply {
                rightMargin = odCtx(context, 4f); topMargin = odCtx(context, 22f)
            })
        }
        isClickable = true
    }
}

private class OfficialCharaTile(
    context: Context,
    private val item: CharaItem,
    selected: Boolean,
) : FrameLayout(context) {
    init {
        val d = resources.displayMetrics.density
        background = odBg(context, "common_utx_frm_info_bg_00_sl.png")
        if (selected) addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(odOfficial(context, "single_utx_ico_actionflow_check_00.png"))
        }, LayoutParams(odCtx(context, 16f), odCtx(context, 16f), Gravity.END or Gravity.TOP).apply {
            rightMargin = odCtx(context, 3f); topMargin = odCtx(context, 3f)
        })
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(odCtx(context, 3f), odCtx(context, 3f), odCtx(context, 3f), odCtx(context, 3f))
        }
        val icon = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(odAsset(context, item.icon))
        }
        col.addView(icon, LinearLayout.LayoutParams(odCtx(context, 68f), odCtx(context, 68f)))
        val name = odText(context, item.name, 9f, Color.rgb(64, 52, 42), true).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        col.addView(name, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = odCtx(context, 2f)
        })
        addView(col, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }
}

private class OfficialCharaAdapter(
    private val ctx: Context,
    private val list: List<CharaItem>,
    private val selectedId: Int,
    private val onSelect: (CharaItem) -> Unit,
) : BaseAdapter() {
    override fun getCount(): Int = list.size
    override fun getItem(position: Int): Any = list[position]
    override fun getItemId(position: Int): Long = list[position].id.toLong()
    override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
        val item = list[position]
        val v = OfficialCharaTile(ctx, item, item.id == selectedId)
        v.layoutParams = AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, odCtx(ctx, 104f))
        v.setOnClickListener { onSelect(item) }
        return v
    }
}

private class OfficialCharaPickerPage(
    context: Context,
    title: String,
    private val charaList: List<CharaItem>,
    initialId: Int,
    private val onBack: () -> Unit,
    private val onPicked: (CharaItem) -> Unit,
) : FrameLayout(context) {
    private val scaffold = OfficialScaffold(context, "bg_classroom.jpg", title, onBack)
    private var selectedId = initialId
    private var adapter: OfficialCharaAdapter? = null
    private val grid = GridView(context)
    private val detail = odText(context, "", 14f, Color.rgb(64, 52, 42), true)

    init {
        val panel = FrameLayout(context).apply {
            background = odBg(context, "common_utx_frm_info_bg_00_sl.png")
        }
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(odCtx(context, 8f), odCtx(context, 8f), odCtx(context, 8f), odCtx(context, 8f))
        }
        grid.numColumns = 4
        grid.stretchMode = GridView.STRETCH_COLUMN_WIDTH
        grid.horizontalSpacing = odCtx(context, 4f)
        grid.verticalSpacing = odCtx(context, 6f)
        grid.setPadding(odCtx(context, 4f), odCtx(context, 4f), odCtx(context, 4f), odCtx(context, 4f))
        grid.clipToPadding = false
        grid.setSelector(android.R.color.transparent)
        grid.setCacheColorHint(Color.TRANSPARENT)
        grid.setBackgroundColor(Color.TRANSPARENT)
        col.addView(grid, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        val detailBox = FrameLayout(context).apply {
            background = odBg(context, "common_utx_frm_info_bg_00_sl.png")
            setPadding(odCtx(context, 10f), odCtx(context, 5f), odCtx(context, 10f), odCtx(context, 5f))
        }
        detail.gravity = Gravity.CENTER_VERTICAL
        detailBox.addView(detail, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        col.addView(detailBox, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, odCtx(context, 42f)).apply {
            topMargin = odCtx(context, 4f)
        })

        val btnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val backBtn = OfficialPillButton(context, "戻る", false) { onBack() }
        btnRow.addView(backBtn, LinearLayout.LayoutParams(0, odCtx(context, 46f), 1f).apply { rightMargin = odCtx(context, 5f) })
        val okBtn = OfficialPillButton(context, "決定", true) {
            val item = charaList.firstOrNull { it.id == selectedId }
            if (item != null) onPicked(item) else Toast.makeText(context, "ウマ娘を選択してください", Toast.LENGTH_SHORT).show()
        }
        btnRow.addView(okBtn, LinearLayout.LayoutParams(0, odCtx(context, 46f), 1f).apply { leftMargin = odCtx(context, 5f) })
        col.addView(btnRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = odCtx(context, 6f)
        })

        panel.addView(col, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        scaffold.body.addView(panel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
            setMargins(odCtx(context, 10f), odCtx(context, 6f), odCtx(context, 10f), odCtx(context, 10f))
        })
        addView(scaffold, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        adapter = OfficialCharaAdapter(context, charaList, selectedId) { item ->
            selectedId = item.id
            refresh()
        }
        grid.adapter = adapter
        refresh()
    }

    private fun refresh() {
        detail.text = "選択中：${charaList.firstOrNull { it.id == selectedId }?.name ?: "未選択"}"
        adapter = OfficialCharaAdapter(context, charaList, selectedId) { item ->
            selectedId = item.id
            refresh()
        }
        grid.adapter = adapter
    }
}

/** 強化編成（官方底栏第 1 格）：官方教室背景 + 白色菜单按钮 */
/** サポートカード編成（官方布局：教室背景、白色面板、官方绿条「デッキ1」、2×3 カード、タイプ集計、下部ボタン、カード一覧） */
class OfficialDeckView(
    context: Context,
    private val supportList: List<SupportItem>,
    private val effectMap: Map<Int, SupportEffect>,
    initialDeck: List<Int>,
    private val fromTraining: Boolean,
    private val onDeckChanged: (List<Int>) -> Unit,
    private val onBack: () -> Unit,
    private val onNext: () -> Unit,
) : FrameLayout(context) {
    private val supportById = supportList.associateBy { it.id }
    private val deck = ArrayList<Int>(6)
    private var pickerSlot = -1
    private var pickerSelectedId = 0
    private var sortRarity = false
    private var gridAdapter: SupportGridAdapter? = null
    private var detailName: TextView? = null
    private var detailDesc: TextView? = null
    private var deckPage: FrameLayout? = null
    private var pickerPage: FrameLayout? = null
    private var rowsBox: LinearLayout? = null
    private var summaryRow: LinearLayout? = null

    init {
        for (i in 0 until 6) deck.add(initialDeck.getOrNull(i) ?: 0)
        val dp = buildDeckPage()
        val pp = buildPickerPage().also { it.visibility = View.GONE }
        deckPage = dp
        pickerPage = pp
        addView(dp, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(pp, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    private fun buildDeckPage(): FrameLayout {
        val scaffold = OfficialScaffold(
            context, "bg_classroom.jpg", "サポートカード編成",
            onBack = { if (pickerSlot >= 0) closePicker() else onBack() }
        )
        val scroll = ScrollView(context).apply {
            isFillViewport = true
            setBackgroundColor(Color.TRANSPARENT)
        }
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(odCtx(context, 12f), odCtx(context, 6f), odCtx(context, 12f), odCtx(context, 12f))
        }
        scroll.addView(col, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))

        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(odCtx(context, 8f), odCtx(context, 6f), odCtx(context, 8f), odCtx(context, 10f))
            background = odBg(context, "common_utx_frm_info_bg_00_sl.png")
        }

        // 官方绿条 teambuilding_name_bg_03
        val headerBar = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, odCtx(context, 36f))
        }
        headerBar.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(odOfficial(context, "teambuilding_utx_frm_teambuilding_name_bg_03.png"))
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        headerBar.addView(odText(context, "デッキ1", 15f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(odCtx(context, 16f), 0, 0, 0)
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        headerBar.addView(odText(context, "カードをタップで変更", 10.5f, 0xE6FFFFFF.toInt(), true).apply {
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            setPadding(0, 0, odCtx(context, 14f), 0)
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        panel.addView(headerBar)

        rowsBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(odCtx(context, 2f), odCtx(context, 6f), odCtx(context, 2f), odCtx(context, 2f))
        }
        panel.addView(rowsBox, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        summaryRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, odCtx(context, 6f), 0, odCtx(context, 6f))
        }
        panel.addView(summaryRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val btnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val resetBtn = OfficialPillButton(context, "リセット", false) {
            for (i in deck.indices) deck[i] = 0
            onDeckChanged(deck.filter { it > 0 })
            refreshDeckUi()
        }
        btnRow.addView(resetBtn, LinearLayout.LayoutParams(0, odCtx(context, 44f), 1f).apply { rightMargin = odCtx(context, 5f) })
        val autoBtn = OfficialPillButton(context, "おまかせ編成", true) {
            val auto = autoDeck()
            for (i in 0 until 6) deck[i] = auto.getOrElse(i) { 0 }
            onDeckChanged(deck.filter { it > 0 })
            refreshDeckUi()
        }
        btnRow.addView(autoBtn, LinearLayout.LayoutParams(0, odCtx(context, 44f), 1f).apply { leftMargin = odCtx(context, 5f) })
        panel.addView(btnRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = odCtx(context, 2f)
        })

        if (fromTraining) {
            val next = OfficialNextButton(context, "次へ") {
                if (deck.none { it > 0 }) {
                    Toast.makeText(context, "支援カードを編成してください", Toast.LENGTH_SHORT).show()
                } else {
                    onNext()
                }
            }
            panel.addView(next, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, odCtx(context, 52f)).apply {
                topMargin = odCtx(context, 8f)
            })
        }
        col.addView(panel)
        scaffold.body.addView(scroll, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        refreshDeckUi()
        return scaffold
    }

    private fun buildPickerPage(): FrameLayout {
        val root = FrameLayout(context)
        root.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageBitmap(odOfficial(context, "bg_classroom.jpg"))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        // 顶部官方色板染紫标题带「支援卡片一覧」（同游戏支援卡片一覧页）
        val head = FrameLayout(context)
        head.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(odOfficial(context, "common_utx_frm_colorplate_00_sl.png"))
            colorFilter = PorterDuffColorFilter(Color.rgb(112, 88, 164), PorterDuff.Mode.SRC_IN)
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        head.addView(odText(context, "支援卡片一覧", 16f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(odCtx(context, 16f), 0, 0, 0)
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        root.addView(head, LayoutParams(odCtx(context, 160f), odCtx(context, 38f), Gravity.TOP or Gravity.START).apply {
            leftMargin = odCtx(context, 8f); topMargin = odCtx(context, 10f)
        })

        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(odCtx(context, 6f), odCtx(context, 6f), odCtx(context, 6f), odCtx(context, 4f))
            background = odBg(context, "common_utx_frm_info_bg_00_sl.png")
        }
        val grid = GridView(context).apply {
            numColumns = 5
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            horizontalSpacing = odCtx(context, 4f)
            verticalSpacing = odCtx(context, 5f)
            setPadding(odCtx(context, 4f), odCtx(context, 2f), odCtx(context, 4f), odCtx(context, 2f))
            clipToPadding = false
            setSelector(android.R.color.transparent)
            setCacheColorHint(Color.TRANSPARENT)
            setBackgroundColor(Color.TRANSPARENT)
        }
        gridAdapter = SupportGridAdapter(context, sortedCards(), pickerSelectedId) { item ->
            pickerSelectedId = item.id
            updatePickerDetail()
            refreshPickerGrid()
        }
        grid.adapter = gridAdapter
        panel.addView(grid, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        // 底部状态条（深色半透明，同游戏「持有數 / 篩選 / 開放上限 / 降序」）
        val foot = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(odCtx(context, 8f), 0, odCtx(context, 8f), 0)
            background = odBg(context, "common_utx_frm_info_bg_00_sl.png")
        }
        foot.addView(odText(context, "持有數　${supportList.size}/${supportList.size}", 9.5f, Color.rgb(86, 74, 62), true))
        foot.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        foot.addView(odText(context, "篩選：OFF", 9.5f, Color.rgb(86, 74, 62), true))
        foot.addView(odText(context, "　開放上限", 9.5f, Color.rgb(86, 74, 62), true))
        foot.addView(odText(context, "　降序", 9.5f, Color.rgb(86, 74, 62), true))
        panel.addView(foot, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, odCtx(context, 26f)))

        root.addView(panel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
            setMargins(odCtx(context, 8f), odCtx(context, 54f), odCtx(context, 8f), odCtx(context, 78f))
        })

        // 底部：官方白瓷片「戻る」+ 官方绿色「決定」
        val btnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val backBtn = OfficialPillButton(context, "戻る", false) { closePicker() }
        btnRow.addView(backBtn, LinearLayout.LayoutParams(0, odCtx(context, 46f), 1f).apply { rightMargin = odCtx(context, 6f) })
        val okBtn = OfficialPillButton(context, "決定", true) {
            if (pickerSlot >= 0 && pickerSlot < 6 && pickerSelectedId > 0) {
                deck[pickerSlot] = pickerSelectedId
                onDeckChanged(deck.filter { it > 0 })
                closePicker()
                refreshDeckUi()
            } else {
                Toast.makeText(context, "カードを選択してください", Toast.LENGTH_SHORT).show()
            }
        }
        btnRow.addView(okBtn, LinearLayout.LayoutParams(0, odCtx(context, 46f), 1f).apply { leftMargin = odCtx(context, 6f) })
        root.addView(btnRow, LayoutParams(LayoutParams.MATCH_PARENT, odCtx(context, 46f), Gravity.BOTTOM).apply {
            leftMargin = odCtx(context, 12f); rightMargin = odCtx(context, 12f); bottomMargin = odCtx(context, 16f)
        })
        // 右上角官方排序按钮
        val sort = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(odOfficial(context, "common_utx_ico_sort_00.png"))
            setBackgroundColor(Color.rgb(244, 247, 252))
            setPadding(odCtx(context, 5f), odCtx(context, 5f), odCtx(context, 5f), odCtx(context, 5f))
            isClickable = true
            setOnClickListener {
                sortRarity = !sortRarity
                Toast.makeText(context, if (sortRarity) "SSR優先で並べ替え" else "標準順", Toast.LENGTH_SHORT).show()
                refreshPickerGrid()
            }
        }
        root.addView(sort, LayoutParams(odCtx(context, 36f), odCtx(context, 36f), Gravity.TOP or Gravity.END).apply {
            rightMargin = odCtx(context, 12f); topMargin = odCtx(context, 12f)
        })
        // keep references used by updatePickerDetail harmless
        detailName = null
        detailDesc = null
        return root
    }

    private fun sortedCards(): List<SupportItem> =
        if (sortRarity) supportList.sortedWith(compareByDescending<SupportItem> { it.rarity }.thenBy { it.id })
        else supportList.sortedBy { it.id }

    private fun refreshPickerGrid() {
        val grid = (pickerPage as? ViewGroup)?.let { findGridView(it, pickerPage!!) }
        gridAdapter = SupportGridAdapter(context, sortedCards(), pickerSelectedId) { item ->
            pickerSelectedId = item.id
            updatePickerDetail()
            refreshPickerGrid()
        }
        grid?.adapter = gridAdapter
    }

    private fun findGridView(root: View, page: View): GridView? {
        if (root is GridView) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val r = findGridView(root.getChildAt(i), page)
                if (r != null) return r
            }
        }
        return null
    }

    private fun closePicker() {
        pickerSlot = -1
        pickerPage?.visibility = View.GONE
        deckPage?.visibility = View.VISIBLE
    }

    private fun openPicker(slot: Int) {
        pickerSlot = slot
        pickerSelectedId = deck.getOrElse(slot) { 0 }
        sortRarity = false
        updatePickerDetail()
        refreshPickerGrid()
        deckPage?.visibility = View.GONE
        pickerPage?.visibility = View.VISIBLE
    }

    private fun updatePickerDetail() {
        val item = supportById[pickerSelectedId]
        if (item == null) {
            detailName?.text = "カードを選択"
            detailDesc?.text = "全 ${supportList.size} 枚（公式 2.33.5 資源・満破 Lv50 パネル）"
        } else {
            val eff = effectMap[item.id]
            detailName?.text = "${item.rarityLabel} [${item.type}] ${item.name}  Lv50"
            val panel = if (eff != null) {
                "固有: ${eff.xunLian}%  友情: ${eff.youQing}%  体力消費軽減: ${eff.vitalCostDrop}%  失敗率軽減: ${eff.failRateDrop}%"
            } else ""
            val uniq = eff?.uniqueDesc?.takeIf { it.isNotBlank() } ?: "固有效果なし（パネル合成済み）"
            detailDesc?.text = "$panel\n$uniq"
        }
    }

    private fun autoDeck(): List<Int> {
        val out = ArrayList<Int>(6)
        for (axis in 0..4) {
            val pick = supportList.filter { it.kind == 1 && it.axis == axis }
                .sortedWith(compareByDescending<SupportItem> { it.rarity }.thenByDescending { it.id })
                .firstOrNull()
            if (pick != null) out.add(pick.id)
        }
        val friend = supportList.filter { it.kind >= 2 }
            .sortedWith(compareByDescending<SupportItem> { it.rarity }.thenByDescending { it.id })
            .firstOrNull()
        if (friend != null && out.size < 6) out.add(0, friend.id)
        for (item in supportList) {
            if (out.size >= 6) break
            if (item.id !in out) out.add(item.id)
        }
        return out.take(6)
    }

    private fun refreshDeckUi() {
        val box = rowsBox ?: return
        box.removeAllViews()
        for (row in 0 until 2) {
            val rowView = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(0, odCtx(context, 2f), 0, odCtx(context, 2f))
            }
            for (c in 0 until 3) {
                val slot = row * 3 + c
                val slotView = FrameLayout(context).apply {
                    layoutParams = LinearLayout.LayoutParams(0, odCtx(context, 130f), 1f).apply {
                        setMargins(odCtx(context, 4f), odCtx(context, 2f), odCtx(context, 4f), odCtx(context, 2f))
                    }
                    isClickable = true
                    setOnClickListener { openPicker(slot) }
                }
                val item = supportById[deck.getOrElse(slot) { 0 }]
                if (item != null) {
                    val tile = OfficialCardTile(context, item, false)
                    slotView.addView(tile, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
                } else {
                    val bg = ImageView(context).apply {
                        scaleType = ImageView.ScaleType.FIT_XY
                        setImageBitmap(odOfficial(context, "common_utx_frm_listlabel_00_sl.png"))
                        alpha = 0.92f
                    }
                    slotView.addView(bg, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
                    val plus = ImageView(context).apply {
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        setImageBitmap(odOfficial(context, "common_utx_ico_plus_00.png"))
                    }
                    slotView.addView(plus, FrameLayout.LayoutParams(odCtx(context, 30f), odCtx(context, 30f), Gravity.CENTER))
                }
                rowView.addView(slotView)
            }
            box.addView(rowView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        val sum = summaryRow ?: return
        sum.removeAllViews()
        for (axis in 0..4) {
            val count = deck.count { id -> supportById[id]?.let { it.kind == 1 && it.axis == axis } == true }
            val one = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(odCtx(context, 4f), 0, odCtx(context, 4f), 0)
            }
            one.addView(ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageBitmap(odOfficial(context, "common_utx_ico_charastatus_0$axis.png"))
            }, LinearLayout.LayoutParams(odCtx(context, 21f), odCtx(context, 21f)))
            one.addView(odText(context, "×$count", 12.5f, Color.rgb(66, 54, 43), true).apply {
                setPadding(odCtx(context, 2f), 0, 0, 0)
            })
            sum.addView(one)
        }
        val friendCount = deck.count { id -> supportById[id]?.kind?.let { it >= 2 } == true }
        if (friendCount > 0) {
            sum.addView(odText(context, "友人/团队 ×$friendCount", 11.5f, Color.rgb(214, 84, 144), true))
        }
    }

    private inner class SupportGridAdapter(
        private val ctx: Context,
        private val items: List<SupportItem>,
        private val selectedId: Int,
        private val onPick: (SupportItem) -> Unit,
    ) : BaseAdapter() {
        override fun getCount(): Int = items.size
        override fun getItem(position: Int): Any = items[position]
        override fun getItemId(position: Int): Long = items[position].id.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val item = items[position]
            val tile = OfficialSupportListTile(ctx, item, item.id == selectedId)
            tile.layoutParams = AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, odSupportTileHeight(ctx, 52f))
            tile.setOnClickListener { onPick(item) }
            return tile
        }
    }
}

/** シナリオ選択：公式 scenario 15 縦背景（資源巻 028 の bg_0152_00130）+ 公式ロゴ + 公式説明文 */
class OfficialScenarioSelectView(
    context: Context,
    onBack: () -> Unit,
    onNext: () -> Unit,
) : FrameLayout(context) {
    init {
        val scaffold = OfficialScaffold(context, "bg_scenario15.jpg", "シナリオ選択", onBack)
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(odCtx(context, 14f), odCtx(context, 8f), odCtx(context, 14f), odCtx(context, 14f))
        }

        val top = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        // 官方剧本大主视觉（vol039 single/banner/bnr_chara_big_015）+ 官方大 logo（bnr_015）
        val key = FrameLayout(context)
        key.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(odOfficial(context, "scenario15_keyvisual.webp"))
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        key.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(odOfficial(context, "scenario15_logo_l.webp"))
        }, FrameLayout.LayoutParams(odCtx(context, 150f), odCtx(context, 150f), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = odCtx(context, 2f)
        })
        top.addView(key, FrameLayout.LayoutParams(odCtx(context, 252f), odCtx(context, 252f), Gravity.CENTER))
        val leftArrow = ImageView(context).apply {
            setImageBitmap(odOfficial(context, "common_utx_btn_arrow_m_00.png"))
            rotation = 180f
            alpha = 0.35f
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        top.addView(leftArrow, FrameLayout.LayoutParams(odCtx(context, 40f), odCtx(context, 40f), Gravity.START or Gravity.CENTER_VERTICAL))
        val rightArrow = ImageView(context).apply {
            setImageBitmap(odOfficial(context, "common_utx_btn_arrow_m_00.png"))
            alpha = 0.35f
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        top.addView(rightArrow, FrameLayout.LayoutParams(odCtx(context, 40f), odCtx(context, 40f), Gravity.END or Gravity.CENTER_VERTICAL))
        col.addView(top)

        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(odCtx(context, 12f), odCtx(context, 8f), odCtx(context, 12f), odCtx(context, 12f))
            background = odBg(context, "common_utx_frm_info_bg_00_sl.png")
        }
        val greenBar = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, odCtx(context, 34f))
        }
        greenBar.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(odOfficial(context, "teambuilding_utx_frm_teambuilding_name_bg_03.png"))
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        greenBar.addView(odText(context, "朋、史解き ―午式駿大祭―", 14f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        panel.addView(greenBar)

        panel.addView(odText(
            context,
            "十二年に一度のお祭り『午式駿大祭』。\nその祭りの特別な役割・神駒に数名の\nウマ娘が任命された。祭りの巫女は言う\n『ウマ娘と人の絆のために』これより\n始まるは古と――未来へ繋がるお話。",
            12.5f, Color.rgb(72, 60, 48), false
        ).apply {
            setLineSpacing(odCtx(context, 3f).toFloat(), 1f)
            setPadding(odCtx(context, 4f), odCtx(context, 10f), odCtx(context, 4f), odCtx(context, 6f))
        })
        panel.addView(odText(context, "シナリオ 15 / 全解放・公式 master 2.33.5 + CDN 資源巻 028/039", 10f, Color.rgb(132, 118, 104)), LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { })
        col.addView(panel)

        // 下部：公式戻る + 公式単一「次へ」ボタン
        val btnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, odCtx(context, 8f), 0, 0)
        }
        val backBtn = OfficialPillButton(context, "戻る", false) { onBack() }
        btnRow.addView(backBtn, LinearLayout.LayoutParams(0, odCtx(context, 48f), 1f).apply { rightMargin = odCtx(context, 6f) })
        val nextBtn = OfficialNextButton(context, "次へ") { onNext() }
        btnRow.addView(nextBtn, LinearLayout.LayoutParams(0, odCtx(context, 56f), 1.35f).apply { leftMargin = odCtx(context, 6f) })
        col.addView(btnRow)
        scaffold.body.addView(col, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        addView(scaffold, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }
}

/** 育成ウマ娘選択：公式白パネル + 公式緑ヘッダー + 継承スロット + 公式キャラ一覧ページ */
class OfficialTraineeSelectView(
    context: Context,
    private val charaList: List<CharaItem>,
    initialCharaId: Int,
    initialParents: List<Int>,
    private val onCharaChanged: (Int) -> Unit,
    private val onParentsChanged: (List<Int>) -> Unit,
    private val onBack: () -> Unit,
    private val onNext: () -> Unit,
) : FrameLayout(context) {
    private var charaId = initialCharaId
    private val parents = ArrayList<Int>()
    private var mainPage: FrameLayout? = null
    private var pickerPage: FrameLayout? = null

    init {
        for (i in 0 until 2) initialParents.getOrNull(i)?.let { if (it > 0) parents.add(it) }
        val mp = buildMainPage()
        mainPage = mp
        addView(mp, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    private fun charaById(id: Int): CharaItem? = charaList.firstOrNull { it.id == id }

    private fun buildMainPage(): FrameLayout {
        val scaffold = OfficialScaffold(context, "bg_classroom.jpg", "育成ウマ娘選択", onBack)
        val scroll = ScrollView(context).apply { isFillViewport = true; setBackgroundColor(Color.TRANSPARENT) }
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(odCtx(context, 12f), odCtx(context, 6f), odCtx(context, 12f), odCtx(context, 84f))
        }
        scroll.addView(col, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))

        val hero = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(odCtx(context, 10f), odCtx(context, 10f), odCtx(context, 10f), odCtx(context, 10f))
            background = odBg(context, "common_utx_frm_info_bg_00_sl.png")
        }
        val cur = charaById(charaId)
        val iconBox = FrameLayout(context).apply {
            background = odBg(context, "supportcard_bg_ssr.png")
            setPadding(odCtx(context, 3f), odCtx(context, 3f), odCtx(context, 3f), odCtx(context, 3f))
        }
        iconBox.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(odAsset(context, cur?.icon ?: ""))
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        hero.addView(iconBox, LinearLayout.LayoutParams(odCtx(context, 104f), odCtx(context, 104f)))
        val heroInfo = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(odCtx(context, 12f), 0, 0, 0)
        }
        val bar = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, odCtx(context, 30f))
        }
        bar.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(odOfficial(context, "teambuilding_utx_frm_teambuilding_name_bg_03.png"))
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        bar.addView(odText(context, "育成ウマ娘", 12.5f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(odCtx(context, 12f), 0, 0, 0)
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        heroInfo.addView(bar)
        heroInfo.addView(odText(context, cur?.name ?: "未選択", 22f, Color.rgb(54, 44, 34), true).apply {
            setPadding(0, odCtx(context, 8f), 0, odCtx(context, 6f))
        })
        heroInfo.addView(odText(context, "タップでウマ娘を変更（${charaList.size} 人 全解放）", 11f, Color.rgb(112, 99, 86)))
        val changeBtn = OfficialPillButton(context, "変更", false) { openPicker(0) }
        heroInfo.addView(changeBtn, LinearLayout.LayoutParams(odCtx(context, 104f), odCtx(context, 38f)).apply {
            topMargin = odCtx(context, 6f)
        })
        hero.addView(heroInfo, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        hero.setOnClickListener { openPicker(0) }
        col.addView(hero)

        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(odCtx(context, 10f), odCtx(context, 8f), odCtx(context, 10f), odCtx(context, 10f))
            background = odBg(context, "common_utx_frm_info_bg_00_sl.png")
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = odCtx(context, 10f)
            }
        }
        val pbar = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, odCtx(context, 34f))
        }
        pbar.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(odOfficial(context, "teambuilding_utx_frm_teambuilding_name_bg_03.png"))
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        pbar.addView(odText(context, "継承ウマ娘", 14f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(odCtx(context, 14f), 0, 0, 0)
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        panel.addView(pbar)

        val parentsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, odCtx(context, 8f), 0, 0)
        }
        for (i in 0 until 2) {
            val parent = parents.getOrNull(i)?.let { charaById(it) }
            val box = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(odCtx(context, 6f), odCtx(context, 6f), odCtx(context, 6f), odCtx(context, 8f))
                background = odBg(context, "common_utx_frm_info_bg_00_sl.png")
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(odCtx(context, 4f), 0, odCtx(context, 4f), 0)
                }
                setOnClickListener { openPicker(1 + i) }
            }
            box.addView(odText(context, if (i == 0) "1人目" else "2人目", 12f, Color.rgb(96, 84, 72), true))
            val pIcon = ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageBitmap(odAsset(context, parent?.icon ?: ""))
            }
            box.addView(pIcon, LinearLayout.LayoutParams(odCtx(context, 60f), odCtx(context, 60f)).apply { topMargin = odCtx(context, 4f) })
            box.addView(odText(context, parent?.name ?: "未選択", 12f, Color.rgb(58, 47, 37), true).apply {
                gravity = Gravity.CENTER
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                setPadding(0, odCtx(context, 4f), 0, odCtx(context, 4f))
            })
            val b = OfficialPillButton(context, "変更", false) { openPicker(1 + i) }
            box.addView(b, LinearLayout.LayoutParams(odCtx(context, 86f), odCtx(context, 34f)))
            parentsRow.addView(box)
        }
        panel.addView(parentsRow)

        val scen = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, odCtx(context, 12f), 0, odCtx(context, 2f))
        }
        scen.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(odOfficial(context, "scenario15_logo.png"))
        }, LinearLayout.LayoutParams(odCtx(context, 54f), odCtx(context, 54f)))
        scen.addView(odText(context, "シナリオ：朋、史解き ―午式駿大祭―\n全支援カード 572 枚・全馬娘 175 人 解放済み", 11.5f, Color.rgb(76, 64, 52), true).apply {
            setPadding(odCtx(context, 10f), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        panel.addView(scen)
        col.addView(panel)

        scaffold.body.addView(scroll, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        // 底部固定按钮（公式白ピル + 公式次へ）
        val bottom = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(odCtx(context, 14f), odCtx(context, 6f), odCtx(context, 14f), odCtx(context, 10f))
            background = odBg(context, "common_utx_frm_info_bg_00_sl.png")
        }
        val backBtn = OfficialPillButton(context, "戻る", false) { onBack() }
        bottom.addView(backBtn, LinearLayout.LayoutParams(0, odCtx(context, 46f), 1f).apply { rightMargin = odCtx(context, 5f) })
        val nextBtn = OfficialNextButton(context, "次へ") { onNext() }
        bottom.addView(nextBtn, LinearLayout.LayoutParams(0, odCtx(context, 54f), 1.35f).apply { leftMargin = odCtx(context, 5f) })
        scaffold.body.addView(bottom, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        return scaffold
    }

    private fun openPicker(target: Int) {
        val initial = when (target) {
            0 -> charaId
            1 -> parents.getOrNull(0) ?: 0
            else -> parents.getOrNull(1) ?: 0
        }
        val title = when (target) {
            0 -> "育成ウマ娘選択"
            1 -> "継承ウマ娘 1人目"
            else -> "継承ウマ娘 2人目"
        }
        pickerPage = OfficialCharaPickerPage(
            context, title, charaList, initial,
            onBack = { closePicker() },
            onPicked = { item ->
                if (target == 0) {
                    charaId = item.id
                    onCharaChanged(item.id)
                } else {
                    while (parents.size <= target - 1) parents.add(0)
                    parents[target - 1] = item.id
                    onParentsChanged(parents.filter { it > 0 })
                }
                closePicker()
            }
        )
        val pp = pickerPage!!
        addView(pp, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        mainPage?.visibility = View.GONE
    }

    private fun closePicker() {
        val p = pickerPage
        pickerPage = null
        if (p != null) try { removeView(p) } catch (_: Throwable) {}
        val old = mainPage
        val mp = buildMainPage()
        mainPage = mp
        if (old != null) try { removeView(old) } catch (_: Throwable) {}
        addView(mp, 0, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }
}

/** 育成開始確認：公式カード/キャラ/シナリオの最終確認 */
class OfficialStartConfirmView(
    context: Context,
    charaList: List<CharaItem>,
    supportList: List<SupportItem>,
    deck: List<Int>,
    charaId: Int,
    parents: List<Int>,
    onBack: () -> Unit,
    onStart: () -> Unit,
) : FrameLayout(context) {
    init {
        val scaffold = OfficialScaffold(context, "bg_classroom.jpg", "育成開始確認", onBack)
        val scroll = ScrollView(context).apply { isFillViewport = true; setBackgroundColor(Color.TRANSPARENT) }
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(odCtx(context, 12f), odCtx(context, 8f), odCtx(context, 12f), odCtx(context, 86f))
        }
        scroll.addView(col, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(odCtx(context, 10f), odCtx(context, 8f), odCtx(context, 10f), odCtx(context, 12f))
            background = odBg(context, "common_utx_frm_info_bg_00_sl.png")
        }
        val bar = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, odCtx(context, 34f))
        }
        bar.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(odOfficial(context, "teambuilding_utx_frm_teambuilding_name_bg_03.png"))
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        bar.addView(odText(context, "朋、史解き ―午式駿大祭―", 14f, Color.WHITE, true).apply { gravity = Gravity.CENTER },
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        panel.addView(bar)

        val trainee = charaList.firstOrNull { it.id == charaId }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, odCtx(context, 10f), 0, odCtx(context, 6f))
        }
        row.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(odAsset(context, trainee?.icon ?: ""))
        }, LinearLayout.LayoutParams(odCtx(context, 62f), odCtx(context, 62f)))
        row.addView(odText(context, "育成ウマ娘：${trainee?.name ?: "未選択"}\n継承：${parents.mapNotNull { pid -> charaList.firstOrNull { it.id == pid }?.name }.joinToString(" / ").ifBlank { "未選択" }}",
            13f, Color.rgb(62, 51, 40), true).apply { setPadding(odCtx(context, 10f), 0, 0, 0) },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        panel.addView(row)

        panel.addView(odText(context, "支援カード編成 ${deck.size}/6（全カード Lv50 満破パネル + 固有效果）", 12f, Color.rgb(76, 64, 52), true).apply {
            setPadding(0, odCtx(context, 4f), 0, odCtx(context, 6f))
        })
        val deckRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val supportById = supportList.associateBy { it.id }
        for ((idx, id) in deck.take(6).withIndex()) {
            val item = supportById[id]
            val holder = FrameLayout(context).apply {
                layoutParams = LinearLayout.LayoutParams(0, odCtx(context, 82f), 1f).apply {
                    setMargins(odCtx(context, 2f), 0, odCtx(context, 2f), 0)
                }
            }
            if (item != null) holder.addView(OfficialCardTile(context, item, true), FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            deckRow.addView(holder)
        }
        panel.addView(deckRow)
        panel.addView(odText(context, "① シナリオ選択 → ② 育成ウマ娘選択 → ③ サポートカード編成 → ④ 開始\n公式 CDN 素材：bg_0001_06130 / bg_0152_00130 / atlas 016 / supportcard 035-036 / single 039",
            10.5f, Color.rgb(116, 102, 86)).apply { setPadding(0, odCtx(context, 10f), 0, 0) })
        col.addView(panel)
        scaffold.body.addView(scroll, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        val bottom = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(odCtx(context, 14f), odCtx(context, 6f), odCtx(context, 14f), odCtx(context, 10f))
            background = odBg(context, "common_utx_frm_info_bg_00_sl.png")
        }
        val backBtn = OfficialPillButton(context, "戻る", false) { onBack() }
        bottom.addView(backBtn, LinearLayout.LayoutParams(0, odCtx(context, 46f), 1f).apply { rightMargin = odCtx(context, 5f) })
        val startBtn = OfficialNextButton(context, "育成開始") { onStart() }
        bottom.addView(startBtn, LinearLayout.LayoutParams(0, odCtx(context, 54f), 1.5f).apply { leftMargin = odCtx(context, 5f) })
        scaffold.body.addView(bottom, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        addView(scaffold, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }
}