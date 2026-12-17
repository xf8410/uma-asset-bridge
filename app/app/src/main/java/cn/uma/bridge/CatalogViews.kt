package cn.uma.bridge

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.TextUtils
import android.util.LruCache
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
import cn.uma.bridge.game.SupportItem

/** 官方目录图标解码缓存（assets/catalog 下为 2.33.5 资源卷 034/035/036 的原始官方 PNG） */
object AssetBitmaps {
    private val cache = object : LruCache<String, Bitmap>(192) {}

    fun load(context: Context, path: String): Bitmap? {
        cache.get(path)?.let { return it }
        return try {
            context.assets.open(path).use { BitmapFactory.decodeStream(it) }?.also { cache.put(path, it) }
        } catch (_: Throwable) {
            null
        }
    }
}

private fun dp(view: View, v: Float): Int =
    (v * view.resources.displayMetrics.density + 0.5f).toInt()

private fun rounded(fill: Int, stroke: Int = 0, radiusDp: Float, density: Float): GradientDrawable =
    GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radiusDp * density
        setColor(fill)
        if (stroke != 0) setStroke((1f * density + 0.5f).toInt().coerceAtLeast(1), stroke)
    }

private fun applyInsets(view: View) {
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

/** 育成准备：剧本确认 → 担当马娘 → 支援卡编成 → 继承（简化）→ 开始剧本 15 */
class PrepView(
    context: Context,
    private val charaList: List<CharaItem>,
    private val supportList: List<SupportItem>,
    private val selectedCharaId: Int,
    private val selectedDeck: List<Int>,
    private val selectedParents: List<Int>,
    private val onPickChara: () -> Unit,
    private val onPickDeck: () -> Unit,
    private val onPickParents: () -> Unit,
    private val onStart: () -> Unit,
    private val onExit: () -> Unit,
) : FrameLayout(context) {
    private val density = resources.displayMetrics.density
    private val charaById = charaList.associateBy { it.id }
    private val supportById = supportList.associateBy { it.id }

    private fun tv(text: String, sizeSp: Float, color: Int = Color.WHITE, bold: Boolean = false): TextView =
        TextView(context).apply {
            this.text = text
            textSize = sizeSp
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

    private fun action(label: String, fill: Int, fg: Int, stroke: Int = 0, onClick: () -> Unit): TextView =
        tv(label, 15f, fg, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(this, 14f), dp(this, 10f), dp(this, 14f), dp(this, 10f))
            background = rounded(fill, stroke, 10f, density)
            isClickable = true
            setOnClickListener { onClick() }
        }

    private fun cardContainer(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(this, 14f), dp(this, 14f), dp(this, 14f), dp(this, 14f))
        background = rounded(Color.rgb(22, 31, 52), Color.rgb(54, 74, 112), 14f, density)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(this@PrepView, 12f) }
    }

    private fun sectionTitle(text: String): TextView = tv(text, 16f, Color.rgb(255, 222, 152), true).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(this@PrepView, 8f) }
    }

    init {
        setBackgroundColor(Color.rgb(11, 15, 27))
        applyInsets(this)

        val scroll = ScrollView(context).apply {
            isFillViewport = true
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        }
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(this, 16f), dp(this, 10f), dp(this, 16f), dp(this, 24f))
        }
        scroll.addView(col, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))

        // 顶栏
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(this@PrepView, 12f) }
        }
        bar.addView(action("← 返回大厅", Color.rgb(40, 48, 72), Color.WHITE, Color.rgb(92, 112, 152)) { onExit() })
        bar.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        bar.addView(ImageView(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(this@PrepView, 82f), dp(this@PrepView, 45f))
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(AssetBitmaps.load(context, "ui/official/home_utx_btn_traning_00.png"))
        })
        bar.addView(tv("育成", 22f, Color.rgb(255, 224, 150), true).apply {
            setPadding(dp(this@PrepView, 6f), 0, 0, 0)
        })
        col.addView(bar)

        // 剧本
        val scenarioCard = cardContainer()
        scenarioCard.addView(sectionTitle("剧本（固定）"))
        scenarioCard.addView(tv("剧本 15 · 朋、史解き ―午式駿大祭―", 20f, Color.WHITE, true))
        scenarioCard.addView(tv("日服 2.33.5 master · 78 回合（T1–T2 序盘引导，T3 起由玩家操作）", 13f, Color.rgb(170, 190, 220)).apply {
            setPadding(0, dp(this@PrepView, 6f), 0, 0)
        })
        col.addView(scenarioCard)

        // 担当马娘
        val traineeCard = cardContainer()
        traineeCard.addView(sectionTitle("担当马娘（${charaList.size} 只全解锁）"))
        val traineeRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val chara = charaById[selectedCharaId] ?: charaList.firstOrNull()
        val icon = ImageView(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(this@PrepView, 96f), dp(this@PrepView, 96f))
            scaleType = ImageView.ScaleType.FIT_CENTER
            if (chara != null) setImageBitmap(AssetBitmaps.load(context, chara.icon))
        }
        traineeRow.addView(icon)
        val traineeInfo = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(this@PrepView, 12f), 0, dp(this@PrepView, 8f), 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        traineeInfo.addView(tv(chara?.name ?: "未选择", 19f, Color.WHITE, true))
        traineeInfo.addView(tv("ID ${chara?.id ?: "-"} · 未持有/等级限制默认解除", 13f, Color.rgb(165, 185, 215)))
        traineeRow.addView(traineeInfo)
        traineeRow.addView(action("选择马娘", Color.rgb(46, 62, 96), Color.WHITE, Color.rgb(110, 150, 220)) { onPickChara() })
        traineeCard.addView(traineeRow)
        col.addView(traineeCard)

        // 支援卡编成
        val deckCard = cardContainer()
        deckCard.addView(sectionTitle("支援卡编成（${selectedDeck.size}/6 · ${supportList.size} 张全解锁）"))
        val grid = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        for (row in 0 until 2) {
            val rowView = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(this@PrepView, 8f) }
            }
            for (colIdx in 0 until 3) {
                val slot = row * 3 + colIdx
                val holder = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                val id = selectedDeck.getOrNull(slot)
                val item = id?.let { supportById[it] }
                val iv = ImageView(context).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(this@PrepView, 78f), dp(this@PrepView, 78f))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    if (item != null) setImageBitmap(AssetBitmaps.load(context, item.icon))
                    else { background = rounded(Color.rgb(18, 26, 44), Color.rgb(64, 84, 118), 10f, density); setPadding(dp(this@PrepView, 12f), dp(this@PrepView, 12f), dp(this@PrepView, 12f), dp(this@PrepView, 12f)) }
                }
                holder.addView(iv)
                holder.addView(tv(item?.short ?: "空位", 11f, if (item != null) Color.rgb(215, 225, 245) else Color.rgb(110, 130, 160)).apply {
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(0, dp(this@PrepView, 3f), 0, 0)
                })
                if (item != null && item.failRateDrop > 0) {
                    holder.addView(tv("失败率↓${item.failRateDrop}%", 10f, Color.rgb(255, 205, 120)).apply { gravity = Gravity.CENTER })
                }
                rowView.addView(holder)
            }
            grid.addView(rowView)
        }
        deckCard.addView(grid)
        deckCard.addView(action("编辑支援卡编成 →", Color.rgb(46, 62, 96), Color.rgb(190, 225, 255), Color.rgb(110, 150, 220)) { onPickDeck() }.apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(this@PrepView, 8f)
            }
        })
        col.addView(deckCard)

        // 继承
        val parentCard = cardContainer()
        parentCard.addView(sectionTitle("继承马娘（简化：仅记录选择，不结算相性/因子）"))
        val parentRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        for (pid in selectedParents) {
            val item = charaById[pid] ?: continue
            val pv = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
            val iv = ImageView(context).apply {
                layoutParams = LinearLayout.LayoutParams(dp(this@PrepView, 62f), dp(this@PrepView, 62f))
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageBitmap(AssetBitmaps.load(context, item.icon))
            }
            pv.addView(iv)
            pv.addView(tv(item.name, 11f, Color.rgb(205, 220, 242)).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
            parentRow.addView(pv)
        }
        if (selectedParents.isEmpty()) {
            parentRow.addView(tv("未选择继承马娘（最多 2 名）", 14f, Color.rgb(150, 170, 200)).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
        } else {
            parentRow.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        }
        parentRow.addView(action("选择继承", Color.rgb(46, 62, 96), Color.WHITE, Color.rgb(110, 150, 220)) { onPickParents() })
        parentCard.addView(parentRow)
        col.addView(parentCard)

        // 开始按钮
        col.addView(action("开始剧本 15（进入 T3）", Color.rgb(36, 128, 96), Color.WHITE, Color.rgb(105, 225, 170)) { onStart() }.apply {
            textSize = 18f
            setPadding(dp(this@PrepView, 18f), dp(this@PrepView, 16f), dp(this@PrepView, 18f), dp(this@PrepView, 16f))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(this@PrepView, 4f)
            }
        })
        col.addView(tv("流程：育成入口 → 剧本确认 → 担当马娘 → 支援卡编成 → 继承 → 开始；界面图标/卡片均为官方资源（catalog/chara|support PNG），默认全解锁。", 12f, Color.rgb(145, 165, 195)).apply {
            setPadding(0, dp(this@PrepView, 10f), 0, 0)
        })

        addView(scroll)
    }
}

/** 官方资源 GridView：马娘一览 / 支援卡一览 / 继承选择 */
class CatalogPageView(
    context: Context,
    private val mode: Int,
    private val charaList: List<CharaItem>,
    private val supportList: List<SupportItem>,
    private var selectedCharaId: Int,
    initialDeck: List<Int>,
    initialParents: List<Int>,
    private val onBack: () -> Unit,
    private val onCharaPicked: (Int) -> Unit,
    private val onDeckChanged: (List<Int>) -> Unit,
    private val onParentsChanged: (List<Int>) -> Unit,
    private val onDone: () -> Unit,
) : FrameLayout(context) {
    companion object {
        const val MODE_CHARA = 0
        const val MODE_SUPPORT = 1
        const val MODE_PARENT = 2
    }

    private val density = resources.displayMetrics.density
    private val currentDeck = initialDeck.toMutableList()
    private val currentParents = initialParents.toMutableList()
    private val subtitleView: TextView
    private val adapter: CatalogAdapter

    init {
        setBackgroundColor(Color.rgb(11, 15, 27))
        applyInsets(this)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        }

        // 顶栏
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(this, 12f), dp(this, 8f), dp(this, 12f), dp(this, 8f))
            setBackgroundColor(Color.rgb(19, 26, 45))
        }
        val topRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val back = TextView(context).apply {
            text = "← 返回"
            textSize = 15f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(this, 12f), dp(this, 8f), dp(this, 12f), dp(this, 8f))
            background = rounded(Color.rgb(40, 48, 72), Color.rgb(92, 112, 152), 10f, density)
            setOnClickListener { onBack() }
        }
        topRow.addView(back)
        val title = TextView(context).apply {
            text = when (mode) {
                MODE_CHARA -> "马娘页面"
                MODE_SUPPORT -> "支援卡页面"
                else -> "继承马娘"
            }
            textSize = 20f
            setTextColor(Color.rgb(255, 224, 150))
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(this, 12f), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        topRow.addView(title)
        if (mode == MODE_SUPPORT || mode == MODE_PARENT) {
            val done = TextView(context).apply {
                text = "完成"
                textSize = 15f
                setTextColor(Color.WHITE)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(dp(this, 16f), dp(this, 8f), dp(this, 16f), dp(this, 8f))
                background = rounded(Color.rgb(36, 128, 96), Color.rgb(105, 225, 170), 10f, density)
                setOnClickListener { onDone() }
            }
            topRow.addView(done)
        }
        header.addView(topRow)
        subtitleView = TextView(context).apply {
            textSize = 12f
            setTextColor(Color.rgb(165, 185, 215))
            setPadding(dp(this, 4f), dp(this, 6f), dp(this, 4f), 0)
        }
        header.addView(subtitleView)
        root.addView(header)

        // 官方图标网格
        val grid = GridView(context).apply {
            numColumns = 4
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            horizontalSpacing = dp(this, 6f)
            verticalSpacing = dp(this, 8f)
            setPadding(dp(this, 8f), dp(this, 8f), dp(this, 8f), dp(this, 12f))
            clipToPadding = false
            setBackgroundColor(Color.rgb(11, 15, 27))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            selector = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
        }
        adapter = CatalogAdapter(context)
        grid.adapter = adapter
        val cols = 4
        grid.setOnItemClickListener { _, _, position, _ ->
            if (mode == MODE_SUPPORT) {
                val item = supportList.getOrNull(position) ?: return@setOnItemClickListener
                if (currentDeck.contains(item.id)) {
                    currentDeck.remove(item.id)
                } else if (currentDeck.size >= 6) {
                    Toast.makeText(context, "支援卡最多编成 6 张", Toast.LENGTH_SHORT).show()
                    return@setOnItemClickListener
                } else {
                    currentDeck.add(item.id)
                }
                onDeckChanged(currentDeck.toList())
                updateSubtitle()
                adapter.notifyDataSetChanged()
            } else {
                val item = charaList.getOrNull(position) ?: return@setOnItemClickListener
                if (mode == MODE_CHARA) {
                    onCharaPicked(item.id)
                } else {
                    if (currentParents.contains(item.id)) currentParents.remove(item.id)
                    else if (currentParents.size >= 2) {
                        Toast.makeText(context, "继承马娘最多选择 2 名", Toast.LENGTH_SHORT).show()
                        return@setOnItemClickListener
                    } else currentParents.add(item.id)
                    onParentsChanged(currentParents.toList())
                    updateSubtitle()
                    adapter.notifyDataSetChanged()
                }
            }
        }
        root.addView(grid)
        addView(root)
        updateSubtitle()
    }

    private fun updateSubtitle() {
        subtitleView.text = when (mode) {
            MODE_CHARA -> "全解锁 ${charaList.size} 只 · 点击选择担当 · 日服 2.33.5 官方图标（资源卷 034）"
            MODE_SUPPORT -> "全解锁 ${supportList.size} 张 · 已选 ${currentDeck.size}/6 · 官方卡面小图（资源卷 035/036）"
            else -> "全解锁 ${charaList.size} 只 · 已选 ${currentParents.size}/2 · 点击切换继承马娘"
        }
    }

    private inner class CatalogAdapter(private val ctx: Context) : BaseAdapter() {
        override fun getCount(): Int = if (mode == MODE_SUPPORT) supportList.size else charaList.size
        override fun getItem(position: Int): Any = if (mode == MODE_SUPPORT) supportList[position] else charaList[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val root: LinearLayout
            val image: ImageView
            val name: TextView
            val meta: TextView
            if (convertView is LinearLayout && convertView.tag === "catalogItem") {
                root = convertView
                image = root.getChildAt(0) as ImageView
                name = root.getChildAt(1) as TextView
                meta = root.getChildAt(2) as TextView
            } else {
                root = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    tag = "catalogItem"
                    layoutParams = AbsListView.LayoutParams(
                        AbsListView.LayoutParams.MATCH_PARENT, dp(this, if (mode == MODE_SUPPORT) 146f else 126f)
                    )
                    setPadding(dp(this, 2f), dp(this, 4f), dp(this, 2f), dp(this, 4f))
                }
                val size = if (mode == MODE_SUPPORT) 80f else 82f
                image = ImageView(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(this, size), dp(this, size))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }
                name = TextView(ctx).apply {
                    textSize = 11f
                    setTextColor(Color.rgb(230, 238, 252))
                    gravity = Gravity.CENTER
                    maxLines = if (mode == MODE_SUPPORT) 1 else 2
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(0, dp(this, 2f), 0, 0)
                }
                meta = TextView(ctx).apply {
                    textSize = 10f
                    setTextColor(Color.rgb(155, 180, 215))
                    gravity = Gravity.CENTER
                    maxLines = 1
                }
                root.addView(image)
                root.addView(name)
                root.addView(meta)
            }

            if (mode == MODE_SUPPORT) {
                val item = supportList[position]
                image.setImageBitmap(AssetBitmaps.load(ctx, item.icon))
                name.text = item.short
                meta.text = "${item.rarityLabel} · ${item.type}" + if (item.failRateDrop > 0) " · 失败率↓${item.failRateDrop}%" else ""
                val sel = currentDeck.contains(item.id)
                root.background = rounded(
                    if (sel) Color.rgb(32, 58, 86) else Color.rgb(18, 26, 44),
                    if (sel) Color.rgb(120, 215, 255) else Color.rgb(42, 58, 88),
                    10f, density
                )
                meta.setTextColor(if (sel) Color.rgb(150, 225, 255) else Color.rgb(155, 180, 215))
            } else {
                val item = charaList[position]
                image.setImageBitmap(AssetBitmaps.load(ctx, item.icon))
                name.text = item.name
                val sel = if (mode == MODE_PARENT) currentParents.contains(item.id) else selectedCharaId == item.id
                meta.text = if (sel) (if (mode == MODE_PARENT) "已选继承" else "当前担当") else "#${item.id}"
                root.background = rounded(
                    if (sel) Color.rgb(62, 36, 64) else Color.rgb(18, 26, 44),
                    if (sel) Color.rgb(255, 122, 184) else Color.rgb(42, 58, 88),
                    10f, density
                )
                meta.setTextColor(if (sel) Color.rgb(255, 180, 215) else Color.rgb(155, 180, 215))
            }
            return root
        }
    }
}
/** 编组强化（底栏第 1 格）：与育成入口分开的官方支援卡编成页，使用官方 ribbon/卡图 */
class DeckBuildView(
    context: Context,
    private val supportList: List<SupportItem>,
    private val selectedDeck: List<Int>,
    private val onEditDeck: () -> Unit,
    private val onExit: () -> Unit,
) : FrameLayout(context) {
    private val density = resources.displayMetrics.density
    private val supportById = supportList.associateBy { it.id }

    private fun tv(text: String, sizeSp: Float, color: Int = Color.WHITE, bold: Boolean = false): TextView =
        TextView(context).apply {
            this.text = text
            textSize = sizeSp
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

    private fun action(label: String, fill: Int, fg: Int, stroke: Int = 0, onClick: () -> Unit): TextView =
        tv(label, 15f, fg, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(this, 14f), dp(this, 11f), dp(this, 14f), dp(this, 11f))
            background = rounded(fill, stroke, 10f, density)
            isClickable = true
            setOnClickListener { onClick() }
        }

    init {
        setBackgroundColor(Color.rgb(11, 15, 27))
        applyInsets(this)

        val scroll = ScrollView(context).apply {
            isFillViewport = true
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        }
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(this, 16f), dp(this, 10f), dp(this, 16f), dp(this, 24f))
        }
        scroll.addView(col, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))

        // 官方 ribbon 标题（assets/ui/official/common_utx_frm_ribbon_01_sl.png）
        val header = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(this@DeckBuildView, 72f))
            addView(ImageView(context).apply {
                layoutParams = FrameLayout.LayoutParams(dp(this@DeckBuildView, 248f), dp(this@DeckBuildView, 72f), Gravity.CENTER)
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageBitmap(AssetBitmaps.load(context, "ui/official/common_utx_frm_ribbon_01_sl.png"))
            })
            addView(tv("编组强化", 19f, Color.WHITE, true).apply {
                layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
            })
        }
        col.addView(header)
        col.addView(tv("支援卡编成 · ${supportList.size} 张全解锁（官方卡图 + 2.33.5 master 面板）", 13f, Color.rgb(170, 190, 220)).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(this@DeckBuildView, 2f), 0, dp(this@DeckBuildView, 12f))
        })

        // 6 槽
        val gridCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(this, 12f), dp(this, 12f), dp(this, 12f), dp(this, 12f))
            background = rounded(Color.rgb(22, 31, 52), Color.rgb(54, 74, 112), 14f, density)
        }
        for (row in 0 until 2) {
            val rowView = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(this@DeckBuildView, 8f)
                }
            }
            for (colIdx in 0 until 3) {
                val slot = row * 3 + colIdx
                val item = selectedDeck.getOrNull(slot)?.let { supportById[it] }
                val holder = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                val iv = ImageView(context).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(this@DeckBuildView, 78f), dp(this@DeckBuildView, 78f))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    if (item != null) setImageBitmap(AssetBitmaps.load(context, item.icon))
                }
                holder.addView(iv)
                holder.addView(tv(item?.short ?: "空位", 11f, if (item != null) Color.rgb(215, 225, 245) else Color.rgb(110, 130, 160)).apply {
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(0, dp(this@DeckBuildView, 3f), 0, 0)
                })
                if (item != null) holder.addView(tv("${item.rarityLabel} · ${item.type}", 10f, Color.rgb(255, 205, 120)).apply { gravity = Gravity.CENTER })
                rowView.addView(holder)
            }
            gridCard.addView(rowView)
        }
        col.addView(gridCard)

        col.addView(action("编辑支援卡编成（${supportList.size} 张全解锁）", Color.rgb(46, 62, 96), Color.rgb(190, 225, 255), Color.rgb(110, 150, 220)) { onEditDeck() }.apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(this@DeckBuildView, 12f)
            }
        })
        col.addView(action("返回大厅", Color.rgb(40, 48, 72), Color.WHITE, Color.rgb(92, 112, 152)) { onExit() }.apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(this@DeckBuildView, 8f)
            }
        })

        addView(scroll)
    }
}
