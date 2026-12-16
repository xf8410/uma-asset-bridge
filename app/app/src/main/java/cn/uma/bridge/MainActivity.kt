package cn.uma.bridge

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import kotlin.math.abs
import kotlin.math.min

class MainActivity : Activity() {
    private lateinit var gameView: GameView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 28) {
            val lp = window.attributes
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            window.attributes = lp
        }
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        gameView = GameView(this)
        setContentView(gameView)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        gameView.invalidate()
    }
}

private class Layout {
    var w = 0f
    var h = 0f
    var land = false
    val hud = RectF()
    val rank = RectF()
    val tp = RectF()
    val rp = RectF()
    val menu = RectF()
    val coins = RectF()
    val content = RectF()
    val leftCol = RectF()
    val eventLogo = RectF()
    val char = RectF()
    val dialog = RectF()
    val rightCol = RectF()
    val banner = RectF()
    val grow = RectF()
    val rounds = ArrayList<RectF>()
    val nav = RectF()
    val ribbon = RectF()
    val cards = ArrayList<RectF>()
    val back = RectF()
    val confirm = RectF()
    val gacha = ArrayList<RectF>()
    val grid = ArrayList<RectF>()
}

class GameView(context: Context) : View(context) {

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val font: Typeface = Typeface.createFromAsset(context.assets, "fonts/dynamic01.otf")

    private var insetTop = 0
    private var insetBottom = 0
    private var insetLeft = 0
    private var insetRight = 0
    private var page = 2
    private var downX = 0f
    private var downY = 0f
    private var hits: List<Pair<RectF, () -> Unit>> = emptyList()

    private val tabLabels = arrayOf("編組強化", "故事", "主頁面", "競賽", "轉蛋")
    private val tabColors = intArrayOf(
        Color.parseColor("#FF7FB2"), Color.parseColor("#FFA63D"), Color.parseColor("#3FA9F5"),
        Color.parseColor("#4CCB6B"), Color.parseColor("#C46BFF")
    )

    init {
        setOnApplyWindowInsetsListener { _, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                insetLeft = i.left; insetTop = i.top; insetRight = i.right; insetBottom = i.bottom
            } else {
                @Suppress("DEPRECATION")
                insetLeft = insets.systemWindowInsetLeft
                @Suppress("DEPRECATION")
                insetTop = insets.systemWindowInsetTop
                @Suppress("DEPRECATION")
                insetRight = insets.systemWindowInsetRight
                @Suppress("DEPRECATION")
                insetBottom = insets.systemWindowInsetBottom
            }
            invalidate()
            insets
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        requestApplyInsets()
    }

    // ---------------------------------------------------------------- layout

    private fun computeLayout(): Layout {
        val L = Layout()
        val w = width.toFloat()
        val h = height.toFloat()
        L.w = w; L.h = h; L.land = w > h
        val top = insetTop.toFloat()
        if (!L.land) {
            // portrait: anchors from docs/05-ui-spec.md (1080 x 2258 reference)
            val hh = h * 0.083f
            L.hud.set(0f, top, w, top + hh)
            val nh = h * 0.104f
            val nb = h - insetBottom
            L.nav.set(0f, nb - nh, w, nb)
            L.content.set(0f, L.hud.bottom, w, L.nav.top)
            set(L.rank, 0.005f, 0.02f, 0.245f, 1.00f, L.hud)
            set(L.tp, 0.21f, 0.10f, 0.565f, 0.62f, L.hud)
            set(L.rp, 0.55f, 0.10f, 0.875f, 0.62f, L.hud)
            set(L.menu, 0.83f, 0.08f, 0.985f, 0.80f, L.hud)
            set(L.coins, 0.22f, 0.66f, 0.72f, 0.96f, L.hud)
            cset(L.leftCol, 0.011f, 0.000f, 0.190f, 0.195f, L.content)
            cset(L.eventLogo, 0.555f, 0.000f, 0.935f, 0.200f, L.content)
            cset(L.char, 0.190f, 0.105f, 0.840f, 0.535f, L.content)
            cset(L.dialog, 0.097f, 0.549f, 0.639f, 0.663f, L.content)
            cset(L.rightCol, 0.845f, 0.565f, 0.985f, 0.808f, L.content)
            cset(L.banner, 0.032f, 0.789f, 0.430f, 0.860f, L.content)
            cset(L.grow, 0.593f, 0.882f, 0.930f, 0.979f, L.content)
            L.rounds.clear()
            for (i in 0 until 4) {
                val x0 = 0.03f + i * 0.147f
                L.rounds.add(cset(RectF(), x0, 0.893f, x0 + 0.14f, 0.975f, L.content))
            }
            // sub page slots
            L.ribbon.set(0f, L.content.top, w * 0.45f, L.content.top + maxOf(L.content.height() * 0.06f, 56f * w / 1080f))
            L.cards.clear()
            val cols = floatArrayOf(0.09f, 0.48f, 0.52f, 0.91f)
            L.cards.add(cset(RectF(), cols[0], 0.68f, cols[1], 0.815f, L.content))
            L.cards.add(cset(RectF(), cols[2], 0.68f, cols[3], 0.815f, L.content))
            L.cards.add(cset(RectF(), cols[0], 0.835f, cols[1], 0.965f, L.content))
            L.cards.add(cset(RectF(), cols[2], 0.835f, cols[3], 0.965f, L.content))
            L.grid.clear()
            val cw = 0.94f * w / 5f
            for (r in 0 until 3) for (c in 0 until 5) {
                val x0 = 0.03f * w + c * cw
                val y0 = L.content.top + L.content.height() * (0.40f + r * 0.17f)
                L.grid.add(RectF(x0, y0, x0 + cw - 6f, y0 + L.content.height() * 0.155f))
            }
            cset(L.back, 0.02f, 0.88f, 0.19f, 0.96f, L.content)
            cset(L.confirm, 0.32f, 0.875f, 0.70f, 0.965f, L.content)
            L.gacha.clear()
            L.gacha.add(cset(RectF(), 0.05f, 0.62f, 0.36f, 0.82f, L.content))
            L.gacha.add(cset(RectF(), 0.37f, 0.62f, 0.67f, 0.82f, L.content))
            L.gacha.add(cset(RectF(), 0.68f, 0.62f, 0.97f, 0.82f, L.content))
        } else {
            // landscape: short side = height reference
            val hh = h * 0.105f
            L.hud.set(0f, top, w, top + hh)
            val nh = h * 0.105f
            val nb = h - insetBottom
            L.nav.set(0f, nb - nh, w, nb)
            L.content.set(0f, L.hud.bottom, w, L.nav.top)
            set(L.rank, 0.004f, 0.02f, 0.135f, 1.00f, L.hud)
            set(L.tp, 0.115f, 0.10f, 0.30f, 0.62f, L.hud)
            set(L.rp, 0.29f, 0.10f, 0.455f, 0.62f, L.hud)
            set(L.menu, 0.88f, 0.08f, 0.995f, 0.84f, L.hud)
            set(L.coins, 0.12f, 0.66f, 0.375f, 0.98f, L.hud)
            cset(L.leftCol, 0.010f, 0.01f, 0.105f, 0.42f, L.content)
            cset(L.eventLogo, 0.735f, 0.01f, 0.965f, 0.30f, L.content)
            cset(L.char, 0.24f, 0.03f, 0.70f, 0.90f, L.content)
            cset(L.dialog, 0.045f, 0.56f, 0.375f, 0.78f, L.content)
            cset(L.rightCol, 0.915f, 0.02f, 0.990f, 0.50f, L.content)
            cset(L.banner, 0.035f, 0.82f, 0.225f, 0.97f, L.content)
            cset(L.grow, 0.715f, 0.76f, 0.920f, 0.97f, L.content)
            L.rounds.clear()
            for (i in 0 until 4) {
                val x0 = 0.245f + i * 0.062f
                L.rounds.add(cset(RectF(), x0, 0.82f, x0 + 0.058f, 0.97f, L.content))
            }
            L.ribbon.set(0f, L.content.top, w * 0.30f, L.content.top + L.content.height() * 0.14f)
            L.cards.clear()
            L.cards.add(cset(RectF(), 0.10f, 0.26f, 0.45f, 0.59f, L.content))
            L.cards.add(cset(RectF(), 0.50f, 0.26f, 0.85f, 0.59f, L.content))
            L.cards.add(cset(RectF(), 0.10f, 0.63f, 0.45f, 0.96f, L.content))
            L.cards.add(cset(RectF(), 0.50f, 0.63f, 0.85f, 0.96f, L.content))
            L.grid.clear()
            val cw = 0.94f * w / 5f
            for (r in 0 until 2) for (c in 0 until 5) {
                val x0 = 0.03f * w + c * cw
                val y0 = L.content.top + L.content.height() * (0.30f + r * 0.33f)
                L.grid.add(RectF(x0, y0, x0 + cw - 8f, y0 + L.content.height() * 0.30f))
            }
            cset(L.back, 0.02f, 0.74f, 0.10f, 0.95f, L.content)
            cset(L.confirm, 0.20f, 0.80f, 0.42f, 0.95f, L.content)
            L.gacha.clear()
            L.gacha.add(cset(RectF(), 0.10f, 0.66f, 0.32f, 0.90f, L.content))
            L.gacha.add(cset(RectF(), 0.36f, 0.66f, 0.56f, 0.90f, L.content))
            L.gacha.add(cset(RectF(), 0.60f, 0.66f, 0.80f, 0.90f, L.content))
        }
        return L
    }

    private fun set(out: RectF, fx0: Float, fy0: Float, fx1: Float, fy1: Float, base: RectF): RectF {
        out.set(base.left + fx0 * base.width(), base.top + fy0 * base.height(),
            base.left + fx1 * base.width(), base.top + fy1 * base.height())
        return out
    }

    private fun cset(out: RectF, fx0: Float, fy0: Float, fx1: Float, fy1: Float, base: RectF): RectF =
        set(out, fx0, fy0, fx1, fy1, base)

    // ---------------------------------------------------------------- draw api

    private fun rr(c: Canvas, r: RectF, rad: Float, color: Int) {
        fill.shader = null; fill.style = Paint.Style.FILL; fill.color = color
        c.drawRoundRect(r, rad, rad, fill)
    }

    private fun gradRR(c: Canvas, r: RectF, rad: Float, c0: Int, c1: Int, vertical: Boolean = false) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = if (vertical)
            LinearGradient(r.left, r.top, r.left, r.bottom, c0, c1, Shader.TileMode.CLAMP)
        else
            LinearGradient(r.left, r.top, r.right, r.bottom, c0, c1, Shader.TileMode.CLAMP)
        c.drawRoundRect(r, rad, rad, p)
    }

    private fun oval(c: Canvas, cx: Float, cy: Float, rx: Float, ry: Float, color: Int) {
        fill.shader = null; fill.style = Paint.Style.FILL; fill.color = color
        c.drawOval(RectF(cx - rx, cy - ry, cx + rx, cy + ry), fill)
    }

    private fun ring(c: Canvas, cx: Float, cy: Float, rx: Float, ry: Float, color: Int, sw: Float) {
        line.shader = null; line.style = Paint.Style.STROKE; line.color = color; line.strokeWidth = sw
        c.drawOval(RectF(cx - rx, cy - ry, cx + rx, cy + ry), line)
    }

    private fun ctext(c: Canvas, s: String, cx: Float, cy: Float, size: Float, color: Int, bold: Boolean = false) {
        textP.typeface = font
        textP.isFakeBoldText = bold
        textP.textSize = size
        textP.color = color
        textP.textAlign = Paint.Align.CENTER
        val fm = textP.fontMetrics
        c.drawText(s, cx, cy - (fm.ascent + fm.descent) / 2f, textP)
    }

    private fun ltext(c: Canvas, s: String, x: Float, cy: Float, size: Float, color: Int, bold: Boolean = false) {
        textP.typeface = font
        textP.isFakeBoldText = bold
        textP.textSize = size
        textP.color = color
        textP.textAlign = Paint.Align.LEFT
        val fm = textP.fontMetrics
        c.drawText(s, x, cy - (fm.ascent + fm.descent) / 2f, textP)
    }

    private fun rtext(c: Canvas, s: String, x: Float, cy: Float, size: Float, color: Int, bold: Boolean = false) {
        textP.typeface = font
        textP.isFakeBoldText = bold
        textP.textSize = size
        textP.color = color
        textP.textAlign = Paint.Align.RIGHT
        val fm = textP.fontMetrics
        c.drawText(s, x, cy - (fm.ascent + fm.descent) / 2f, textP)
    }

    private fun plusBtn(c: Canvas, cx: Float, cy: Float, r: Float) {
        oval(c, cx, cy, r, r, Color.parseColor("#7CCF3A"))
        oval(c, cx, cy, r * 0.78f, r * 0.78f, Color.parseColor("#8FE04A"))
        line.shader = null; line.style = Paint.Style.STROKE; line.color = Color.WHITE; line.strokeWidth = r * 0.24f
        c.drawLine(cx - r * 0.42f, cy, cx + r * 0.42f, cy, line)
        c.drawLine(cx, cy - r * 0.42f, cx, cy + r * 0.42f, line)
    }

    // ---------------------------------------------------------------- onDraw

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width == 0 || height == 0) return
        val L = computeLayout()
        val actions = ArrayList<Pair<RectF, () -> Unit>>()
        drawBackground(canvas, L)
        drawHud(canvas, L, actions)
        if (page == 2) drawHome(canvas, L, actions) else drawSub(canvas, L, actions)
        drawNav(canvas, L, actions)
        hits = actions
    }

    private fun drawBackground(c: Canvas, L: Layout) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(
            0f, 0f, 0f, L.h,
            intArrayOf(Color.parseColor("#A6D6F2"), Color.parseColor("#D9EEFA"), Color.parseColor("#F6FBFF")),
            null, Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, L.w, L.h, p)
        oval(c, L.w * 0.5f, L.h * 1.02f, L.w * 0.9f, L.h * 0.42f, Color.parseColor("#CBEBDA"))
        oval(c, L.w * 0.25f, L.h * 0.92f, L.w * 0.35f, L.h * 0.14f, Color.parseColor("#E4F6E8"))
        line.shader = null; line.style = Paint.Style.STROKE; line.color = Color.argb(110, 255, 255, 255)
        line.strokeWidth = L.w * 0.012f
        c.drawArc(RectF(-L.w * 0.35f, L.h * 0.62f, L.w * 1.35f, L.h * 1.32f), 200f, 140f, false, line)
        c.drawArc(RectF(-L.w * 0.15f, L.h * 0.72f, L.w * 1.15f, L.h * 1.24f), 200f, 140f, false, line)
    }

    private fun drawHud(c: Canvas, L: Layout, actions: MutableList<Pair<RectF, () -> Unit>>) {
        val hh = L.hud.height()
        val u = hh / 188f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, L.hud.top, 0f, L.hud.bottom, Color.argb(120, 24, 45, 75), Color.argb(0, 24, 45, 75), Shader.TileMode.CLAMP)
        c.drawRect(L.hud, p)

        // team rank
        gradRR(c, L.rank, 18f * u, Color.parseColor("#7B5CFF"), Color.parseColor("#FF6FA5"))
        ctext(c, "TEAM RANK", L.rank.centerX(), L.rank.top + 24f * u, 16f * u, Color.WHITE, bold = true)
        ctext(c, "UE1", L.rank.centerX(), L.rank.centerY() + 4f * u, 56f * u, Color.WHITE, bold = true)
        ctext(c, "450667", L.rank.centerX(), L.rank.bottom - 22f * u, 22f * u, Color.WHITE, bold = true)

        // TP
        rr(c, L.tp, 24f * u, Color.argb(238, 255, 255, 255))
        ltext(c, "TP", L.tp.left + 14f * u, L.tp.top + 30f * u, 22f * u, Color.parseColor("#E08A00"), bold = true)
        ltext(c, "100/100", L.tp.left + 52f * u, L.tp.top + 30f * u, 22f * u, Color.parseColor("#3A3450"), bold = true)
        val bar = RectF(L.tp.left + 14f * u, L.tp.top + 46f * u, L.tp.right - 62f * u, L.tp.bottom - 14f * u)
        rr(c, bar, bar.height() / 2f, Color.parseColor("#FFE2A8"))
        gradRR(c, bar, bar.height() / 2f, Color.parseColor("#FFC13B"), Color.parseColor("#FF8A00"))
        plusBtn(c, L.tp.right - 30f * u, L.tp.centerY() + 8f * u, 24f * u)

        // RP
        rr(c, L.rp, 24f * u, Color.argb(238, 255, 255, 255))
        ltext(c, "RP", L.rp.left + 14f * u, L.rp.top + 30f * u, 22f * u, Color.parseColor("#1F8FE0"), bold = true)
        ltext(c, "5/5", L.rp.left + 52f * u, L.rp.top + 30f * u, 22f * u, Color.parseColor("#3A3450"), bold = true)
        val dotY = L.rp.bottom - 28f * u
        val dr = 13f * u
        val dotStart = L.rp.left + 22f * u
        for (i in 0 until 5) {
            val dx = dotStart + i * (L.rp.width() - 120f * u) / 4f
            oval(c, dx, dotY, dr, dr, Color.parseColor("#3FA9F5"))
            oval(c, dx, dotY, dr * 0.55f, dr * 0.55f, Color.parseColor("#BFE6FF"))
        }
        plusBtn(c, L.rp.right - 30f * u, L.rp.centerY() + 8f * u, 24f * u)

        // menu
        gradRR(c, L.menu, 22f * u, Color.parseColor("#9BE04A"), Color.parseColor("#4FB800"))
        ctext(c, "選單", L.menu.centerX(), L.menu.centerY(), 30f * u, Color.WHITE, bold = true)
        oval(c, L.menu.right - 4f * u, L.menu.top + 6f * u, 17f * u, 17f * u, Color.parseColor("#FF4D6D"))
        ctext(c, "!", L.menu.right - 4f * u, L.menu.top + 6f * u, 24f * u, Color.WHITE, bold = true)

        // coins row
        rr(c, L.coins, L.coins.height() / 2f, Color.argb(235, 255, 255, 255))
        val cy = L.coins.centerY()
        val r = L.coins.height() * 0.30f
        oval(c, L.coins.left + r * 1.2f, cy, r, r, Color.parseColor("#FFC53D"))
        oval(c, L.coins.left + r * 1.2f, cy, r * 0.62f, r * 0.62f, Color.parseColor("#FFE589"))
        ltext(c, "122,634,750", L.coins.left + r * 2.4f, cy, 30f * u, Color.parseColor("#34304A"), bold = true)
        val cx2 = L.coins.left + L.coins.width() * 0.62f
        oval(c, cx2, cy, r, r, Color.parseColor("#FF8A3D"))
        oval(c, cx2, cy, r * 0.5f, r * 0.5f, Color.parseColor("#76C043"))
        ltext(c, "530", cx2 + r * 1.3f, cy, 30f * u, Color.parseColor("#34304A"), bold = true)
        plusBtn(c, L.coins.right - r * 1.1f, cy, r * 0.95f)

        actions.add(Pair(RectF(L.menu)) { page = 2 })
    }

    private fun drawHome(c: Canvas, L: Layout, actions: MutableList<Pair<RectF, () -> Unit>>) {
        // left column
        val lc = L.leftCol
        val lcx = lc.left + lc.width() * 0.46f
        val lcy = lc.top + lc.height() * 0.23f
        val lr = lc.width() * 0.36f
        oval(c, lcx, lcy, lr, lr, Color.argb(230, 255, 255, 255))
        ring(c, lcx, lcy, lr, lr, Color.parseColor("#6E5BAA"), lr * 0.10f)
        // tiny horse head glyph
        val hp = Path()
        hp.moveTo(lcx - lr * 0.45f, lcy - lr * 0.35f); hp.lineTo(lcx - lr * 0.30f, lcy - lr * 0.75f); hp.lineTo(lcx - lr * 0.10f, lcy - lr * 0.40f); hp.close()
        hp.moveTo(lcx + lr * 0.10f, lcy - lr * 0.40f); hp.lineTo(lcx + lr * 0.30f, lcy - lr * 0.75f); hp.lineTo(lcx + lr * 0.45f, lcy - lr * 0.35f); hp.close()
        fill.shader = null; fill.style = Paint.Style.FILL; fill.color = Color.parseColor("#6E5BAA")
        c.drawPath(hp, fill)
        oval(c, lcx, lcy + lr * 0.05f, lr * 0.45f, lr * 0.42f, Color.parseColor("#6E5BAA"))
        // CHECK ribbon
        val cb = RectF(lc.left, lc.top + lc.height() * 0.52f, lc.right, lc.top + lc.height() * 0.86f)
        rr(c, cb, 14f * lc.width() / 190f, Color.argb(235, 255, 255, 255))
        ctext(c, "活動舉辦中", cb.centerX(), cb.top + cb.height() * 0.32f, cb.height() * 0.28f, Color.parseColor("#E0612A"), bold = true)
        val cr = RectF(cb.left + cb.width() * 0.06f, cb.bottom - cb.height() * 0.36f, cb.right - cb.width() * 0.06f, cb.bottom)
        gradRR(c, cr, cr.height() / 2f, Color.parseColor("#FF8A3D"), Color.parseColor("#E23B3B"))
        ctext(c, "CHECK!", cr.centerX(), cr.centerY(), cr.height() * 0.62f, Color.WHITE, bold = true)

        // event logo (top-right)
        val el = L.eventLogo
        gradRR(c, RectF(el.left, el.top + el.height() * 0.12f, el.right, el.top + el.height() * 0.62f),
            20f * el.height() / 200f, Color.parseColor("#FFE066"), Color.parseColor("#FF9A2E"))
        ctext(c, "聖英リーグ", el.centerX(), el.top + el.height() * 0.37f, el.height() * 0.26f, Color.parseColor("#B3241F"), bold = true)
        ctext(c, "イベント開催中", el.centerX(), el.top + el.height() * 0.78f, el.height() * 0.17f, Color.parseColor("#E0482A"), bold = true)

        // central character mascot
        val ch = L.char
        val cx = ch.centerX()
        val cy = ch.centerY()
        val r = min(ch.width(), ch.height()) * 0.24f
        val glow = Paint(Paint.ANTI_ALIAS_FLAG)
        glow.shader = RadialGradient(cx, cy, r * 2.6f, Color.argb(150, 255, 255, 255), Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r * 2.6f, glow)
        // body
        rr(c, RectF(cx - r * 1.15f, cy + r * 0.55f, cx + r * 1.15f, cy + r * 2.9f), r * 0.6f, Color.parseColor("#5B4B8A"))
        // ears
        val ears = Path()
        ears.moveTo(cx - r * 0.85f, cy - r * 0.55f); ears.lineTo(cx - r * 0.70f, cy - r * 1.55f); ears.lineTo(cx - r * 0.20f, cy - r * 0.85f); ears.close()
        ears.moveTo(cx + r * 0.20f, cy - r * 0.85f); ears.lineTo(cx + r * 0.70f, cy - r * 1.55f); ears.lineTo(cx + r * 0.85f, cy - r * 0.55f); ears.close()
        fill.shader = null; fill.style = Paint.Style.FILL; fill.color = Color.parseColor("#8A5A44")
        c.drawPath(ears, fill)
        // head + hair
        oval(c, cx, cy, r * 0.95f, r * 0.95f, Color.parseColor("#FFE3D0"))
        oval(c, cx - r * 0.1f, cy - r * 0.52f, r * 0.82f, r * 0.46f, Color.parseColor("#7A4E3A"))
        // eyes
        oval(c, cx - r * 0.36f, cy + r * 0.02f, r * 0.13f, r * 0.18f, Color.parseColor("#4A2F5E"))
        oval(c, cx + r * 0.36f, cy + r * 0.02f, r * 0.13f, r * 0.18f, Color.parseColor("#4A2F5E"))
        oval(c, cx - r * 0.32f, cy - r * 0.04f, r * 0.05f, r * 0.06f, Color.WHITE)
        oval(c, cx + r * 0.40f, cy - r * 0.04f, r * 0.05f, r * 0.06f, Color.WHITE)
        // smile
        ring(c, cx, cy + r * 0.30f, r * 0.22f, r * 0.16f, Color.parseColor("#C05B6B"), r * 0.07f)

        // dialogue
        val dg = L.dialog
        rr(c, dg, dg.height() * 0.16f, Color.argb(235, 255, 255, 255))
        val fs = min(dg.height() * 0.26f, dg.width() * 0.075f)
        ltext(c, "トレーナー、おはよう。", dg.left + dg.width() * 0.06f, dg.top + dg.height() * 0.28f, fs, Color.parseColor("#4A3F55"), bold = true)
        ltext(c, "今日も一緒に頑張ろう！", dg.left + dg.width() * 0.06f, dg.top + dg.height() * 0.66f, fs, Color.parseColor("#4A3F55"), bold = true)

        // right column 4 icons
        val rc = L.rightCol
        val n = 4
        val cellH = rc.height() / n
        val side = min(rc.width(), cellH * 0.86f)
        val colors = intArrayOf(0xFF4A78D0.toInt(), 0xFFE0506E.toInt(), 0xFFE09A2E.toInt(), 0xFFD24C9A.toInt())
        for (i in 0 until n) {
            val bx = RectF(rc.left + (rc.width() - side) / 2f, rc.top + i * cellH + (cellH - side) / 2f,
                rc.left + (rc.width() - side) / 2f + side, rc.top + i * cellH + (cellH - side) / 2f + side)
            rr(c, bx, side * 0.26f, Color.argb(238, 255, 255, 255))
            val col = colors[i]
            when (i) {
                0 -> { // book
                    rr(c, RectF(bx.left + side * 0.26f, bx.top + side * 0.18f, bx.right - side * 0.24f, bx.bottom - side * 0.18f), side * 0.06f, col)
                    rr(c, RectF(bx.left + side * 0.26f, bx.top + side * 0.18f, bx.left + side * 0.34f, bx.bottom - side * 0.18f), side * 0.03f, Color.argb(160, 255, 255, 255))
                }
                1 -> { // mail
                    rr(c, RectF(bx.left + side * 0.16f, bx.top + side * 0.26f, bx.right - side * 0.16f, bx.bottom - side * 0.24f), side * 0.08f, col)
                    line.shader = null; line.style = Paint.Style.STROKE; line.color = Color.WHITE; line.strokeWidth = side * 0.06f
                    c.drawLine(bx.left + side * 0.20f, bx.top + side * 0.32f, bx.centerX(), bx.centerY() + side * 0.02f, line)
                    c.drawLine(bx.centerX(), bx.centerY() + side * 0.02f, bx.right - side * 0.20f, bx.top + side * 0.32f, line)
                }
                2 -> { // clipboard
                    rr(c, RectF(bx.left + side * 0.24f, bx.top + side * 0.20f, bx.right - side * 0.24f, bx.bottom - side * 0.14f), side * 0.08f, col)
                    rr(c, RectF(bx.centerX() - side * 0.10f, bx.top + side * 0.14f, bx.centerX() + side * 0.10f, bx.top + side * 0.26f), side * 0.04f, Color.WHITE)
                }
                else -> { // gift
                    rr(c, RectF(bx.left + side * 0.18f, bx.top + side * 0.36f, bx.right - side * 0.18f, bx.bottom - side * 0.16f), side * 0.08f, col)
                    rr(c, RectF(bx.left + side * 0.26f, bx.top + side * 0.20f, bx.right - side * 0.26f, bx.top + side * 0.36f), side * 0.05f, col)
                    rr(c, RectF(bx.centerX() - side * 0.045f, bx.top + side * 0.20f, bx.centerX() + side * 0.045f, bx.bottom - side * 0.16f), side * 0.02f, Color.WHITE)
                }
            }
        }

        // event banner
        val bn = L.banner
        gradRR(c, bn, bn.height() * 0.22f, Color.parseColor("#FF8FB8"), Color.parseColor("#FFC46B"))
        ctext(c, "Pretty Derby 轉蛋", bn.centerX(), bn.top + bn.height() * 0.34f, bn.height() * 0.26f, Color.WHITE, bold = true)
        ctext(c, "開催中", bn.centerX(), bn.top + bn.height() * 0.70f, bn.height() * 0.26f, Color.parseColor("#FFF3B0"), bold = true)

        // round buttons x4
        val roundLabels = arrayOf("社團", "演唱會劇場", "商店", "全國巡演")
        val roundCols = intArrayOf(0xFFE0A43A.toInt(), 0xFF5BB9E8.toInt(), 0xFFE77CA8.toInt(), 0xFF9A7BE0.toInt())
        for (i in L.rounds.indices) {
            val cell = L.rounds[i]
            val rd = min(cell.width(), cell.height() * 0.62f) * 0.42f
            val ccx = cell.centerX()
            val ccy = cell.top + cell.height() * 0.36f
            oval(c, ccx, ccy, rd, rd, Color.WHITE)
            ring(c, ccx, ccy, rd * 0.92f, rd * 0.92f, roundCols[i % roundCols.size], rd * 0.14f)
            oval(c, ccx, ccy, rd * 0.45f, rd * 0.45f, roundCols[i % roundCols.size])
            ctext(c, roundLabels[i], ccx, cell.bottom - cell.height() * 0.10f, cell.height() * 0.20f, Color.parseColor("#34304A"), bold = true)
        }

        // grow button
        val gr = L.grow
        gradRR(c, gr, gr.height() * 0.20f, Color.parseColor("#8FE04A"), Color.parseColor("#3DAE1E"), vertical = true)
        ring(c, gr.centerX(), gr.centerY(), gr.width() * 0.5f, gr.height() * 0.5f, Color.argb(200, 255, 255, 255), gr.height() * 0.05f)
        ctext(c, "育成", gr.centerX(), gr.centerY() - gr.height() * 0.04f, gr.height() * 0.46f, Color.WHITE, bold = true)
        val rib = RectF(gr.centerX() - gr.width() * 0.30f, gr.top - gr.height() * 0.10f, gr.centerX() + gr.width() * 0.30f, gr.top + gr.height() * 0.22f)
        rr(c, rib, rib.height() / 2f, Color.parseColor("#FF9A2E"))
        ctext(c, "活動舉辦中", rib.centerX(), rib.centerY(), rib.height() * 0.62f, Color.WHITE, bold = true)
        actions.add(Pair(RectF(gr)) { page = 0 })
    }

    private fun drawSub(c: Canvas, L: Layout, actions: MutableList<Pair<RectF, () -> Unit>>) {
        val ribbon = L.ribbon
        val color = tabColors[page]
        gradRR(c, ribbon, ribbon.height() * 0.22f, color, Color.parseColor("#FFFFFF"))
        // re-draw as solid gradient (color -> slightly lighter)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(ribbon.left, ribbon.top, ribbon.right, ribbon.top, color, Color.argb(180, 255, 255, 255), Shader.TileMode.CLAMP)
        c.drawRoundRect(ribbon, ribbon.height() * 0.22f, ribbon.height() * 0.22f, p)
        oval(c, ribbon.left + ribbon.height() * 0.55f, ribbon.centerY(), ribbon.height() * 0.26f, ribbon.height() * 0.26f, Color.WHITE)
        ctext(c, "‹", ribbon.left + ribbon.height() * 0.55f, ribbon.centerY() - ribbon.height() * 0.04f, ribbon.height() * 0.5f, color, bold = true)
        ltext(c, tabLabels[page], ribbon.left + ribbon.height() * 1.0f, ribbon.centerY(), ribbon.height() * 0.46f, Color.WHITE, bold = true)
        actions.add(Pair(RectF(ribbon)) { page = 2 })

        if (page == 1 || page == 3) {
            val labels = if (page == 1) arrayOf("主線故事", "賽馬娘故事", "支線故事", "培育事件鑑賞室")
            else arrayOf("隊伍競技場", "競賽活動", "每日挑戰內容", "友誼賽")
            val cols = arrayOf(0xFF8CCBFF.toInt(), 0xFFFFB86B.toInt(), 0xFF9EE08A.toInt(), 0xFFD7B0FF.toInt())
            for (i in L.cards.indices) {
                val cd = L.cards[i]
                rr(c, cd, cd.height() * 0.14f, Color.argb(245, 255, 255, 255))
                ring(c, cd.centerX(), cd.centerY(), cd.width() * 0.5f, cd.height() * 0.5f, Color.argb(90, 60, 80, 120), cd.height() * 0.02f)
                val img = RectF(cd.left + cd.width() * 0.05f, cd.top + cd.height() * 0.07f, cd.right - cd.width() * 0.05f, cd.top + cd.height() * 0.68f)
                gradRR(c, img, cd.height() * 0.08f, cols[i % cols.size], Color.WHITE)
                ctext(c, labels[i], cd.centerX(), cd.top + cd.height() * 0.84f, cd.height() * 0.22f, Color.parseColor("#34304A"), bold = true)
                val nb = RectF(cd.left + cd.width() * 0.02f, cd.top + cd.height() * 0.02f, cd.left + cd.width() * 0.30f, cd.top + cd.height() * 0.22f)
                rr(c, nb, nb.height() / 2f, Color.parseColor("#FFD23F"))
                ctext(c, "NEW", nb.centerX(), nb.centerY(), nb.height() * 0.62f, Color.parseColor("#B34700"), bold = true)
            }
        } else if (page == 4) {
            // gacha banner
            val mid = RectF(L.content.left + L.content.width() * 0.06f, L.content.top + L.content.height() * 0.26f,
                L.content.right - L.content.width() * 0.06f, L.content.top + L.content.height() * 0.52f)
            gradRR(c, mid, mid.height() * 0.16f, Color.parseColor("#FF7FB2"), Color.parseColor("#7FD3FF"))
            ctext(c, "Pretty Derby 轉蛋", mid.centerX(), mid.centerY() - mid.height() * 0.12f, mid.height() * 0.26f, Color.WHITE, bold = true)
            ctext(c, "特選 ★3 育成賽馬娘", mid.centerX(), mid.centerY() + mid.height() * 0.22f, mid.height() * 0.18f, Color.parseColor("#FFF6C8"), bold = true)
            val gLabels = arrayOf("1日1次限定  50", "抽1次  150", "抽10次  1500")
            val gCols = arrayOf(Color.parseColor("#FFB03A"), Color.parseColor("#8FE04A"), Color.parseColor("#7BD83A"))
            for (i in L.gacha.indices) {
                val g = L.gacha[i]
                gradRR(c, g, g.height() * 0.20f, gCols[i], if (i == 0) Color.parseColor("#F08A1E") else Color.parseColor("#3DAE1E"))
                ctext(c, gLabels[i], g.centerX(), g.centerY(), g.height() * 0.22f, Color.WHITE, bold = true)
            }
        } else if (page == 0) {
            val heads = arrayOf("短距離", "一哩", "中距離", "長距離", "沙地")
            val cols = L.grid.size / (if (L.land) 2 else 3)
            if (cols > 0) {
                for (i in 0 until 5) {
                    val cell = L.grid[i]
                    val hr = RectF(cell.left, cell.top, cell.right, cell.top + cell.height() * 0.16f)
                    rr(c, hr, hr.height() * 0.3f, Color.parseColor("#5CC24A"))
                    ctext(c, heads.getOrElse(i) { "" }, hr.centerX(), hr.centerY(), hr.height() * 0.66f, Color.WHITE, bold = true)
                }
            }
            for (i in L.grid.indices) {
                val g = L.grid[i]
                val ccy = g.centerY() + g.height() * 0.07f
                val r = min(g.width(), g.height()) * 0.30f
                oval(c, g.centerX(), ccy, r, r, Color.argb(240, 255, 255, 255))
                ring(c, g.centerX(), ccy, r, r, Color.parseColor("#E0B24A"), r * 0.12f)
                oval(c, g.centerX(), ccy - r * 0.1f, r * 0.42f, r * 0.42f, Color.parseColor("#D9B8A8"))
            }
            rr(c, L.back, L.back.height() * 0.25f, Color.parseColor("#F4F4F8"))
            ctext(c, "返回", L.back.centerX(), L.back.centerY(), L.back.height() * 0.42f, Color.parseColor("#4A4560"), bold = true)
            actions.add(Pair(RectF(L.back)) { page = 2 })
            gradRR(c, L.confirm, L.confirm.height() * 0.25f, Color.parseColor("#9BE04A"), Color.parseColor("#4FB800"))
            ctext(c, "確定編組", L.confirm.centerX(), L.confirm.centerY(), L.confirm.height() * 0.42f, Color.WHITE, bold = true)
        }
    }

    private fun drawNav(c: Canvas, L: Layout, actions: MutableList<Pair<RectF, () -> Unit>>) {
        val nav = L.nav
        rr(c, nav, nav.height() * 0.14f, Color.argb(246, 255, 255, 255))
        val tabW = L.w / 5f
        for (i in 0 until 5) {
            val r = RectF(i * tabW, nav.top, (i + 1) * tabW, nav.bottom)
            val active = i == page
            if (active) {
                val hl = RectF(r.left + tabW * 0.04f, r.top + r.height() * 0.04f, r.right - tabW * 0.04f, r.bottom - r.height() * 0.08f)
                gradRR(c, hl, hl.height() * 0.16f, tabColors[i], Color.argb(190, 255, 255, 255))
            }
            val iconR = r.height() * 0.24f
            val icx = r.centerX()
            val icy = r.top + r.height() * 0.36f
            oval(c, icx, icy, iconR, iconR, tabColors[i])
            oval(c, icx, icy, iconR * 0.55f, iconR * 0.55f, Color.WHITE)
            ctext(c, tabLabels[i], r.centerX(), r.top + r.height() * 0.80f, r.height() * 0.22f,
                if (active) Color.WHITE else Color.parseColor("#3A3450"), bold = true)
            actions.add(Pair(RectF(r)) { page = i })
        }
    }

    // ---------------------------------------------------------------- touch

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> { downX = event.x; downY = event.y }
            MotionEvent.ACTION_UP -> {
                if (abs(event.x - downX) < 40f && abs(event.y - downY) < 40f) {
                    val hit = hits.lastOrNull { it.first.contains(event.x, event.y) }
                    if (hit != null) {
                        hit.second.invoke()
                        invalidate()
                    }
                    performClick()
                }
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        return super.performClick()
    }
}