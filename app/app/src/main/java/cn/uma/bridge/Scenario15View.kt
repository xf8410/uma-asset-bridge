package cn.uma.bridge

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import cn.uma.bridge.game.Scenario15Data
import cn.uma.bridge.game.Scenario15Engine
import java.util.Locale
import kotlin.math.min

/**
 * 剧本 15「朋、史解き ―午式駿大祭―」机制实装界面（原生自绘 View，无 WebView / 无 Unity）。
 * 作为覆盖层盖在 GLSurfaceView 上；返回大厅时移除即可。
 */
class Scenario15View(
    context: Context,
    private val data: Scenario15Data,
    private val onExit: () -> Unit,
    private val traineeName: String = "スペシャルウィーク",
    private val deckLabel: String = "默认全解锁 6 张",
    initialSeed: Long = System.currentTimeMillis(),
    private val deckEffects: List<cn.uma.bridge.game.SupportEffect> = emptyList(),
) : View(context) {

    private var engine = Scenario15Engine(data, initialSeed, traineeName, deckLabel, deckEffects)
    private val regions = ArrayList<Region>()
    private var scale = 1f
    private var offsetX = 0f
    private var offsetY = 0f
    private var insetTop = 0
    private var insetBottom = 0

    private class Region(val l: Float, val t: Float, val r: Float, val b: Float, val action: () -> Unit)
    private class ActionBtn(val title: String, val sub: String, val col: Int, val fn: () -> Unit)

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(11, 15, 27) }
    private val panelPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
        color = Color.rgb(52, 68, 102)
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    private val statColors = intArrayOf(
        Color.rgb(120, 200, 255), // 速
        Color.rgb(255, 150, 150), // 耐
        Color.rgb(255, 190, 110), // 力
        Color.rgb(255, 130, 200), // 根
        Color.rgb(150, 235, 170), // 智
    )

    init {
        setClickable(true)
        setOnApplyWindowInsetsListener { _, ins ->
            if (Build.VERSION.SDK_INT >= 30) {
                val i = ins.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                insetTop = i.top
                insetBottom = i.bottom
            } else {
                @Suppress("DEPRECATION")
                insetTop = ins.systemWindowInsetTop
                @Suppress("DEPRECATION")
                insetBottom = ins.systemWindowInsetBottom
            }
            invalidate()
            ins
        }
    }

    private fun text(s: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean = false, align: Paint.Align = Paint.Align.LEFT) {
        textPaint.textSize = size
        textPaint.color = color
        textPaint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        textPaint.textAlign = align
        drawText(s, x, y, textPaint)
    }

    private fun drawText(s: String, x: Float, y: Float, p: Paint) {
        canvasRef.drawText(s, x, y, p)
    }

    private lateinit var canvasRef: Canvas

    private fun box(l: Float, t: Float, r: Float, b: Float, fill: Int, stroke: Int = Color.rgb(52, 68, 102), radius: Float = 18f) {
        rect.set(l, t, r, b)
        panelPaint.color = fill
        canvasRef.drawRoundRect(rect, radius, radius, panelPaint)
        if (stroke != 0) {
            strokePaint.color = stroke
            canvasRef.drawRoundRect(rect, radius, radius, strokePaint)
        }
    }

    private fun region(l: Float, t: Float, r: Float, b: Float, action: () -> Unit) {
        regions.add(Region(l, t, r, b, action))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvasRef = canvas
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
        val w = width.toFloat()
        val contentH = (height - insetTop - insetBottom).toFloat()
        if (w <= 0f || contentH <= 0f) return
        val sc = min(w / 1080f, contentH / 1920f)
        scale = sc
        offsetX = (w - 1080f * sc) * 0.5f
        offsetY = insetTop + (contentH - 1920f * sc) * 0.5f
        regions.clear()
        canvas.save()
        canvas.translate(offsetX, offsetY)
        canvas.scale(sc, sc)
        drawContent()
        canvas.restore()
    }

    private fun drawContent() {
        val c = canvasRef
        val info = engine.turnInfo()
        // 背景装饰
        panelPaint.color = Color.rgb(28, 22, 42)
        c.drawRect(0f, 0f, 1080f, 130f, panelPaint)
        panelPaint.color = Color.rgb(255, 122, 184)
        c.drawRect(0f, 126f, 1080f, 132f, panelPaint)

        // 标题 + 返回
        text("剧本 15 · ${data.name}", 28f, 60f, 30f, Color.rgb(255, 224, 150), true)
        text("日服 2.33.5 master（${data.masterSha256.take(12)}…）· 机制实装", 28f, 100f, 21f, Color.rgb(180, 195, 220))
        box(862f, 22f, 1052f, 82f, Color.rgb(54, 44, 82), Color.rgb(255, 122, 184))
        text("返回大厅", 957f, 64f, 26f, Color.WHITE, true, Paint.Align.CENTER)
        region(862f, 22f, 1052f, 82f) { onExit() }

        // 状态面板
        box(20f, 142f, 1060f, 292f, Color.rgb(22, 30, 52))
        text("T${engine.turn}/78", 40f, 190f, 34f, Color.WHITE, true)
        text("第${info.year}年 ${info.month}月${if (info.half == 1) "前半" else "后半"}", 80f + 145f, 190f, 26f, Color.rgb(215, 225, 245))
        val phaseColor = when {
            engine.isCampTurn() -> Color.rgb(255, 170, 90)
            engine.isUraTurn() -> Color.rgb(255, 110, 140)
            engine.isCheckPointTurn() -> Color.rgb(120, 220, 255)
            else -> Color.rgb(100, 220, 165)
        }
        box(470f, 158f, 660f, 204f, Color.rgb(34, 46, 74), phaseColor)
        text(engine.phaseLabel(), 565f, 190f, 24f, phaseColor, true, Paint.Align.CENTER)

        // HP 条
        text("体力 ${engine.hp}/${engine.maxHp}", 690f, 190f, 24f, Color.WHITE, true)
        box(846f, 168f, 1036f, 188f, Color.rgb(40, 48, 68), 0, 10f)
        panelPaint.color = if (engine.hp < 30) Color.rgb(255, 95, 95) else Color.rgb(110, 225, 160)
        rect.set(846f, 168f, 846f + 190f * engine.hp / engine.maxHp, 188f)
        c.drawRoundRect(rect, 10f, 10f, panelPaint)

        // 五维
        for (i in 0 until 5) {
            val x = 40f + i * 204f
            box(x, 214f, x + 190f, 260f, Color.rgb(30, 40, 68), 0, 12f)
            text(engine.statName(i), x + 14f, 245f, 21f, statColors[i], true)
            text(engine.stats[i].toString(), x + 176f, 246f, 24f, Color.WHITE, true, Paint.Align.RIGHT)
        }
        // 其他资源行
        text("干劲${engine.motivationName()} SP${engine.skillPt} Lv${engine.trainingLevel()}(+${engine.trainLevelBonus}) 粉丝${engine.fans}", 40f, 282f, 18f, Color.rgb(190, 205, 230))
        text("得意${engine.permDeyilv} 友${engine.permFriendship}% 灵${engine.permHintRate}% 赛${engine.permRaceBonus}% 助${engine.assistSupportLeft} 转${engine.fusionStage}", 1040f, 282f, 16f, Color.rgb(155, 175, 210), false, Paint.Align.RIGHT)

        // 5 演目训练行
        var y = 312f
        val rowH = 150f
        for (i in 0 until 5) {
            val act = engine.acts[i]
            val def = data.acts[i]
            val p = engine.preview(i)
            val accent = statColors[i]
            box(20f, y, 1060f, y + rowH, Color.rgb(22, 30, 52))
            panelPaint.color = accent
            rect.set(20f, y + 12f, 27f, y + rowH - 12f)
            c.drawRoundRect(rect, 4f, 4f, panelPaint)

            // 左侧：演目 / 等级 / 槽 / 教诲
            text("#${i + 1} ${def.name}（${def.trainName}）", 44f, y + 38f, 20f, Color.WHITE, true)
            box(272f, y + 12f, 356f, y + 50f, Color.rgb(44, 36, 72), accent, 12f)
            text("Lv${act.level}", 314f, y + 41f, 22f, Color.rgb(255, 225, 150), true, Paint.Align.CENTER)
            // 演目槽 5 格
            for (g in 0 until data.baseGaugeMax) {
                val filled = g < act.gauge
                box(364f + g * 22f, y + 21f, 380f + g * 22f, y + 41f, if (filled) accent else Color.rgb(40, 48, 70), if (filled) accent else Color.rgb(80, 95, 125), 5f)
            }

            text("教诲：${engine.adviceName(p.adviceId)} Lv${act.level}", 44f, y + 82f, 19f, Color.rgb(255, 214, 130), true)
            box(350f, y + 56f, 456f, y + 92f, Color.rgb(44, 56, 88), Color.rgb(120, 160, 220), 10f)
            text("改派", 403f, y + 82f, 19f, Color.rgb(210, 228, 255), true, Paint.Align.CENTER)
            region(350f, y + 52f, 460f, y + 98f) { engine.cycleAdvice(i); invalidate() }
            text(p.advice.shortText().take(20), 44f, y + 122f, 17f, Color.rgb(155, 175, 205))

            // 右侧：训练按钮（整块可点）
            val btnFill = if (p.keiko) Color.rgb(58, 32, 58) else Color.rgb(31, 45, 74)
            val btnStroke = if (p.keiko) Color.rgb(255, 122, 184) else Color.rgb(92, 160, 235)
            box(500f, y + 10f, 1046f, y + rowH - 10f, btnFill, btnStroke, 14f)
            text("▶ ${p.label}", 518f, y + 44f, 23f, if (p.keiko) Color.rgb(255, 184, 218) else Color.rgb(150, 215, 255), true)
            text(String.format(Locale.US, "失败%.1f%% 成功%.1f%%", p.failRate, 100f - p.failRate), 1028f, y + 44f, 16f, if (p.failRate == 0f) Color.rgb(130, 235, 170) else Color.rgb(255, 160, 140), true, Paint.Align.RIGHT)
            val g = p.gains
            text("速+${g[0]} 耐+${g[1]} 力+${g[2]} 根+${g[3]} 智+${g[4]} SP+${p.spGain}", 518f, y + 80f, 19f, Color.WHITE, true)
            val hpStr = (if (p.hpDelta >= 0) "+" else "") + p.hpDelta
            text("体力$hpStr  ${p.note}".take(34), 518f, y + 110f, 16f, Color.rgb(175, 195, 220))
            region(500f, y + 10f, 1046f, y + rowH - 10f) {
                engine.train(i)
                invalidate()
            }
            y += rowH + 8f
        }

        // 底部动作行
        val ay = y + 10f
        val actions = listOf(
            ActionBtn("休息", "体力+20 · 最低槽+1", Color.rgb(80, 170, 230)) {
                engine.rest(); invalidate()
            },
            ActionBtn("外出", "体力+10 干劲+1 · 最低槽+1", Color.rgb(120, 210, 160)) {
                engine.outing(); invalidate()
            },
            ActionBtn("目标比赛", "槽+4分摊 · SP+15 粉丝+5000", Color.rgb(255, 180, 95)) {
                engine.race(); invalidate()
            },
            ActionBtn("必成：${if (engine.forceSuccess) "ON" else "OFF"}", "演示开关（不耗回合）", Color.rgb(190, 150, 255)) {
                engine.toggleForceSuccess(); invalidate()
            },
        )
        for (i in actions.indices) {
            val x = 20f + i * 262f
            val btn = actions[i]
            box(x, ay, x + 250f, ay + 84f, Color.rgb(24, 34, 58), btn.col, 14f)
            text(btn.title, x + 125f, ay + 38f, 25f, btn.col, true, Paint.Align.CENTER)
            text(btn.sub, x + 125f, ay + 66f, 15f, Color.rgb(175, 195, 220), false, Paint.Align.CENTER)
            region(x, ay, x + 250f, ay + 84f) { btn.fn() }
        }

        // 日志面板
        val logTop = ay + 96f
        val logBottom = 1880f
        box(20f, logTop, 1060f, logBottom, Color.rgb(16, 22, 40))
        text("机制日志（最近）", 40f, logTop + 34f, 22f, Color.rgb(255, 214, 130), true)
        val rawLogs = engine.recentLogs(30)
        val wrapped = ArrayList<String>()
        for (line in rawLogs) {
            var s = line
            while (s.length > 52) {
                wrapped.add(s.substring(0, 52))
                s = s.substring(52)
            }
            wrapped.add(s)
        }
        val show = if (wrapped.size > 11) wrapped.subList(wrapped.size - 11, wrapped.size) else wrapped
        var ly = logTop + 68f
        for (line in show) {
            text(line, 40f, ly, 19f, Color.rgb(205, 218, 238))
            ly += 37f
        }

        // 结束覆盖层
        if (engine.finished) {
            panelPaint.color = Color.argb(215, 0, 0, 0)
            c.drawRect(0f, 0f, 1080f, 1920f, panelPaint)
            box(110f, 520f, 970f, 1370f, Color.rgb(24, 32, 54), Color.rgb(255, 214, 130), 26f)
            val great = engine.isAllGreat()
            text("育成结束 · ${if (great) "大成功" else "成功"}", 540f, 610f, 44f, Color.rgb(255, 224, 150), true, Paint.Align.CENTER)
            text("三场发表会：${engine.checkPointStates().joinToString(" / ") { if (it == 1) "大成功" else if (it == 0) "成功" else "未到" }}", 540f, 668f, 25f, Color.rgb(195, 212, 238), false, Paint.Align.CENTER)
            for (i in 0 until 5) {
                text("${engine.statName(i)}  ${engine.stats[i]}", 260f + (i % 3) * 240f, 760f + (i / 3) * 60f, 28f, statColors[i], true)
            }
            text("SP ${engine.skillPt}   粉丝 ${engine.fans}   训练Lv ${engine.trainingLevel()}", 540f, 910f, 27f, Color.WHITE, true, Paint.Align.CENTER)
            text("演目：${(0 until 5).joinToString("  ") { "${data.acts[it].name} Lv${engine.acts[it].level}" }}", 540f, 968f, 20f, Color.rgb(190, 205, 230), false, Paint.Align.CENTER)
            box(200f, 1120f, 510f, 1220f, Color.rgb(52, 42, 78), Color.rgb(255, 122, 184), 18f)
            text("再来一局", 355f, 1182f, 30f, Color.WHITE, true, Paint.Align.CENTER)
            region(200f, 1120f, 510f, 1220f) {
                engine = Scenario15Engine(data, System.currentTimeMillis(), traineeName, deckLabel, deckEffects)
                invalidate()
            }
            box(570f, 1120f, 880f, 1220f, Color.rgb(32, 48, 76), Color.rgb(120, 180, 240), 18f)
            text("返回大厅", 725f, 1182f, 30f, Color.WHITE, true, Paint.Align.CENTER)
            region(570f, 1120f, 880f, 1220f) { onExit() }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            if (scale > 0f) {
                val dx = (event.x - offsetX) / scale
                val dy = (event.y - offsetY) / scale
                for (i in regions.indices.reversed()) {
                    val r = regions[i]
                    if (dx >= r.l && dx <= r.r && dy >= r.t && dy <= r.b) {
                        r.action()
                        return true
                    }
                }
            }
            return true
        }
        return super.onTouchEvent(event)
    }
}