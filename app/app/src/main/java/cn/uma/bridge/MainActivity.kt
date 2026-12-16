package cn.uma.bridge

import android.app.Activity
import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.graphics.Color
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Uma Bridge v0.3 — 原生 Android（Kotlin + GLES 3.0，无 WebView / 无 Unity / 非网页版）。
 *
 *  - 主页：官方大厅 UI 叠加层（display_list 87 quad，官方 ASTC 6×6 图集）
 *          + 官方「育成」按钮（home 图集 utx_btn_traning_00 / utx_eff_btn_traning_00）
 *  - 官方图集浏览器：7 组官方 UI 图集（4×4 ASTC，共 1041 个 sprite）
 *      编组强化 / 竞赛 / 故事 / 转蛋 / 主页 / 公共 / 大厅通用
 *    点底部官方导航栏切换（home→主页，其余 4 槽→对应图集）；左右点屏翻 sprite；
 *    点顶部标题条循环切换全部 7 组图集；主页点「育成」→ 主页图集。
 */
class MainActivity : Activity() {
    private lateinit var glView: GLSurfaceView
    private lateinit var renderer: UiRenderer
    private lateinit var topBar: TextView
    private lateinit var botBar: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 28) {
            val lp = window.attributes
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            window.attributes = lp
        }
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        glView = GLSurfaceView(this)
        glView.setEGLContextClientVersion(3)
        glView.preserveEGLContextOnPause = true
        renderer = UiRenderer(this, glView)
        glView.setRenderer(renderer)
        glView.setOnTouchListener { _, ev ->
            if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
                onTap(ev.x, ev.y)
                true
            } else true
        }

        topBar = TextView(this).apply {
            setTextColor(Color.WHITE)
            setBackgroundColor(0xDD0B1322.toInt())
            textSize = 15f
            gravity = Gravity.CENTER_VERTICAL
            setPadding(36, 28, 36, 28)
            visibility = View.GONE
            setOnClickListener {
                if (renderer.page == 1 && renderer.galleries.isNotEmpty()) {
                    renderer.galleryIdx = (renderer.galleryIdx + 1) % renderer.galleries.size
                    renderer.spriteIdx = 0
                    refreshBars()
                }
            }
        }
        botBar = TextView(this).apply {
            setTextColor(0xFFD6E4FF.toInt())
            setBackgroundColor(0xDD0B1322.toInt())
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(24, 18, 24, 18)
            visibility = View.GONE
        }

        val root = FrameLayout(this)
        root.addView(glView, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        root.addView(topBar, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP))
        val blp = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
        root.addView(botBar, blp)

        topBar.setOnApplyWindowInsetsListener { v, ins ->
            if (Build.VERSION.SDK_INT >= 30) {
                val i = ins.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(36, i.top + 28, 36, 28)
            } else {
                @Suppress("DEPRECATION")
                v.setPadding(36, ins.systemWindowInsetTop + 28, 36, 28)
            }
            ins
        }
        botBar.setOnApplyWindowInsetsListener { v, ins ->
            if (Build.VERSION.SDK_INT >= 30) {
                val i = ins.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(24, 18, 24, 18)
                _navInset = i.bottom
            } else {
                @Suppress("DEPRECATION")
                _navInset = ins.systemWindowInsetBottom
            }
            ins
        }

        setContentView(root)

        root.post {
            val lp = botBar.layoutParams as FrameLayout.LayoutParams
            val barH = (glView.height * 0.135f).toInt() + _navInset + 12
            lp.bottomMargin = barH
            botBar.layoutParams = lp
        }

        Toast.makeText(this, "点底部官方导航栏切换官方图集；主页点「育成」看主页图集", Toast.LENGTH_LONG).show()
    }

    private var _navInset = 0

    override fun onResume() {
        super.onResume()
        glView.onResume()
    }

    override fun onPause() {
        super.onPause()
        glView.onPause()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
    }

    private fun insets(): Pair<Int, Int> {
        val ins = glView.rootWindowInsets ?: return Pair(0, 0)
        return if (Build.VERSION.SDK_INT >= 30) {
            val i = ins.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            Pair(i.top, i.bottom)
        } else {
            @Suppress("DEPRECATION")
            Pair(ins.systemWindowInsetTop, ins.systemWindowInsetBottom)
        }
    }

    /** 点击分发：官方底栏 5 槽（主頁/編組/競賽/故事/轉蛋）→ 切换页面；图集页左右点屏翻页。 */
    private fun onTap(x: Float, y: Float) {
        val w = glView.width.toFloat()
        val h = glView.height.toFloat()
        if (w <= 1f || h <= 1f) return
        val ins = insets()
        val topIn = ins.first.toFloat()
        val botIn = ins.second.toFloat()
        val landscape = w > h
        val s: Float
        val dx: Float
        val extra: Float
        if (!landscape) {
            s = w / 1080f
            dx = 0f
            extra = max(0f, h - botIn - topIn - 1934f * s)
        } else {
            s = (h - topIn - botIn) / 1920f
            dx = (w - 1080f * s) * 0.5f
            extra = 0f
        }
        val desX = (x - dx) / s
        val desY = (y - topIn - extra) / s

        // 官方底栏（bottom-anchored）—— 槽位来自日服 APK 2.33.5 官方 Footer 预制体：
        // CharacterRoot -426 / StoryRoot -246 / MyPageRoot 0 / RaceRoot +246 / GachaRoot +426（中心 x=540）
        if (desX >= 0f && desX <= 1080f && desY >= 1640f && desY <= 1945f) {
            when {
                desX < 204f -> { // umamusume（編組）
                    val gi = renderer.galleryIndexById("teambuilding")
                    if (gi >= 0) { renderer.page = 1; renderer.galleryIdx = gi; renderer.spriteIdx = 0; refreshBars() }
                }
                desX < 384f -> { // story
                    val gi = renderer.galleryIndexById("story")
                    if (gi >= 0) { renderer.page = 1; renderer.galleryIdx = gi; renderer.spriteIdx = 0; refreshBars() }
                }
                desX < 696f -> { renderer.page = 0; refreshBars() } // MyPageRoot（主頁，居中）
                desX < 876f -> { // race
                    val gi = renderer.galleryIndexById("race")
                    if (gi >= 0) { renderer.page = 1; renderer.galleryIdx = gi; renderer.spriteIdx = 0; refreshBars() }
                }
                else -> { // gacha
                    val gi = renderer.galleryIndexById("gacha")
                    if (gi >= 0) { renderer.page = 1; renderer.galleryIdx = gi; renderer.spriteIdx = 0; refreshBars() }
                }
            }
            return
        }

        if (renderer.page == 0) {
            // 官方「育成」按钮：日服 APK 2.33.5 MyPageHomeTopUI.TrainingButtonTweenRoot anchor(0.5,0) pos(278,330) size(464,324)
            // → TrainingButtonRoot 442×240，中心 x=818、距底 330（1080×1920 设计坐标 x 597..1039, y 1470..1710）
            if (desX >= 590f && desX <= 1080f && desY >= 1440f && desY <= 1730f) {
                val gi = renderer.galleryIndexById("home")
                if (gi >= 0) {
                    renderer.page = 1
                    renderer.galleryIdx = gi
                    renderer.spriteIdx = 0
                    refreshBars()
                }
            }
            return
        }

        // 图集页：左 38% 上一个，其余下一个（循环）
        val g = renderer.galleries.getOrNull(renderer.galleryIdx) ?: return
        if (g.sprites.isEmpty()) return
        if (x < w * 0.38f) {
            renderer.spriteIdx = (renderer.spriteIdx - 1 + g.sprites.size) % g.sprites.size
        } else {
            renderer.spriteIdx = (renderer.spriteIdx + 1) % g.sprites.size
        }
        refreshBars()
    }

    fun refreshBars() {
        runOnUiThread {
            if (renderer.page == 0) {
                topBar.visibility = View.GONE
                botBar.visibility = View.GONE
                return@runOnUiThread
            }
            val g = renderer.galleries.getOrNull(renderer.galleryIdx)
            if (g == null || g.sprites.isEmpty()) {
                topBar.visibility = View.GONE
                botBar.visibility = View.GONE
                return@runOnUiThread
            }
            if (renderer.spriteIdx >= g.sprites.size) renderer.spriteIdx = 0
            topBar.visibility = View.VISIBLE
            botBar.visibility = View.VISIBLE
            topBar.text = "官方图集 · ${g.title}   ${renderer.spriteIdx + 1}/${g.sprites.size}   ▸ 点这里切换图集"
            val sp = g.sprites[renderer.spriteIdx]
            botBar.text = "${sp.name}   ${sp.w.toInt()}×${sp.h.toInt()}   ◂ 点屏翻页"
        }
    }
}

data class UiQuad(
    val atlas: String,
    val u0: Float, val v0: Float, val u1: Float, val v1: Float,
    val x: Float, val y: Float, val w: Float, val h: Float,
    val alpha: Float, val rot: Float
)

data class GSprite(val name: String, val x: Float, val y: Float, val w: Float, val h: Float)

class Gallery(
    val id: String, val title: String, val file: String,
    val w: Int, val h: Int, val block: Int,
    val sprites: ArrayList<GSprite>
)

class UiRenderer(private val host: MainActivity, private val view: GLSurfaceView) : GLSurfaceView.Renderer {

    private val assets = host.assets

    private var program = 0
    private var uProjLoc = -1
    private var uTexLoc = -1
    private var vbo = 0

    private var bgTex = 0
    private var dw = 1080f
    private var dh = 1920f
    private val atlasTex = HashMap<String, Int>()
    private val quads = ArrayList<UiQuad>()
    private var astcOk = true

    // 官方图集库（v0.3）
    val galleries = ArrayList<Gallery>()
    private val galleryTex = HashMap<String, Int>()
    var page = 0            // 0 = 主页（官方叠层），1 = 官方图集浏览
    var galleryIdx = 0
    var spriteIdx = 0

    private var vw = 1
    private var vh = 1

    private val vbuf: FloatBuffer = ByteBuffer.allocateDirect(4 * 8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val proj = FloatArray(16)

    private val vertSrc = """#version 300 es
layout(location = 0) in vec2 aPos;
layout(location = 1) in vec2 aUv;
layout(location = 2) in vec4 aColor;
uniform mat4 uProj;
out vec2 vUv;
out vec4 vColor;
void main() {
    vUv = aUv;
    vColor = aColor;
    gl_Position = uProj * vec4(aPos, 0.0, 1.0);
}
"""

    private val fragSrc = """#version 300 es
precision mediump float;
uniform sampler2D uTex;
in vec2 vUv;
in vec4 vColor;
out vec4 oColor;
void main() {
    oColor = texture(uTex, vUv) * vColor;
}
"""

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.045f, 0.065f, 0.11f, 1f)
        val exts = GLES20.glGetString(GLES20.GL_EXTENSIONS) ?: ""
        val ver = GLES20.glGetString(GLES20.GL_VERSION) ?: ""
        astcOk = exts.contains("GL_KHR_texture_compression_astc_ldr") ||
            exts.contains("GL_OES_texture_compression_astc") ||
            ver.startsWith("OpenGL ES 3.2")
        atlasTex.clear()
        galleryTex.clear()
        initProgram()
        loadContent()
        host.runOnUiThread { host.refreshBars() }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        vw = width
        vh = height
        GLES20.glViewport(0, 0, width, height)
    }

    private fun compile(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src)
        GLES20.glCompileShader(s)
        val ok = IntArray(1)
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) {
            val log = GLES20.glGetShaderInfoLog(s)
            GLES20.glDeleteShader(s)
            throw RuntimeException("shader compile failed: $log")
        }
        return s
    }

    private fun initProgram() {
        val vs = compile(GLES20.GL_VERTEX_SHADER, vertSrc)
        val fs = compile(GLES20.GL_FRAGMENT_SHADER, fragSrc)
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, vs)
        GLES20.glAttachShader(p, fs)
        GLES20.glLinkProgram(p)
        val ok = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) throw RuntimeException("program link failed: " + GLES20.glGetProgramInfoLog(p))
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        program = p
        uProjLoc = GLES20.glGetUniformLocation(p, "uProj")
        uTexLoc = GLES20.glGetUniformLocation(p, "uTex")
        val b = IntArray(1)
        GLES20.glGenBuffers(1, b, 0)
        vbo = b[0]
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, 128, null, GLES20.GL_DYNAMIC_DRAW)
    }

    private fun loadPng(path: String): Int {
        val bmp = assets.open(path).use { BitmapFactory.decodeStream(it) } ?: return 0
        val t = IntArray(1)
        GLES20.glGenTextures(1, t, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t[0])
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
        bmp.recycle()
        return t[0]
    }

    /** 官方 .astc = 裸 ASTC block 数据（无文件头），直接 glCompressedTexImage2D 上传。 */
    private fun loadAstc(path: String, w: Int, h: Int, glFormat: Int): Int {
        val bytes = assets.open(path).use { it.readBytes() }
        val bb = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
        bb.put(bytes)
        bb.position(0)
        val t = IntArray(1)
        GLES20.glGenTextures(1, t, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t[0])
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glCompressedTexImage2D(GLES20.GL_TEXTURE_2D, 0, glFormat, w, h, 0, bytes.size, bb)
        return t[0]
    }

    private fun loadContent() {
        val txt = assets.open("ui/display_list.json").use { String(it.readBytes(), Charsets.UTF_8) }
        val root = JSONObject(txt)
        dw = root.optDouble("width", 1080.0).toFloat()
        dh = root.optDouble("height", 1920.0).toFloat()

        val bgName = root.optString("background", "lobby_bg.png")
        bgTex = loadPng("ui/$bgName")

        if (astcOk) {
            val atl = root.optJSONObject("atlases")
            if (atl != null) {
                for (key in atl.keys()) {
                    val o = atl.getJSONObject(key)
                    val file = o.getString("file")
                    val w = o.getInt("width")
                    val h = o.getInt("height")
                    // v0.2 的 4 张官方图集均为 ASTC 6×6（0x93B2）
                    atlasTex[key] = loadAstc("ui/$file", w, h, 0x93B2)
                }
            }
        }

        quads.clear()
        val arr = root.getJSONArray("quads")
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val uv = o.getJSONArray("uv")
            quads.add(
                UiQuad(
                    o.getString("atlas"),
                    uv.getDouble(0).toFloat(), uv.getDouble(1).toFloat(),
                    uv.getDouble(2).toFloat(), uv.getDouble(3).toFloat(),
                    o.getDouble("x").toFloat(), o.getDouble("y").toFloat(),
                    o.getDouble("w").toFloat(), o.getDouble("h").toFloat(),
                    o.optDouble("alpha", 1.0).toFloat(), o.optDouble("rot", 0.0).toFloat()
                )
            )
        }

        // 官方图集库：ui/gallery/index.json（7 组官方 UI 图集，4×4 ASTC）
        galleries.clear()
        try {
            val gt = assets.open("ui/gallery/index.json").use { String(it.readBytes(), Charsets.UTF_8) }
            val groot = JSONObject(gt)
            val garr = groot.getJSONArray("galleries")
            for (i in 0 until garr.length()) {
                val o = garr.getJSONObject(i)
                val spArr = o.getJSONArray("sprites")
                val list = ArrayList<GSprite>(spArr.length())
                for (j in 0 until spArr.length()) {
                    val s = spArr.getJSONObject(j)
                    list.add(
                        GSprite(
                            s.getString("n"),
                            s.getDouble("x").toFloat(), s.getDouble("y").toFloat(),
                            s.getDouble("w").toFloat(), s.getDouble("h").toFloat()
                        )
                    )
                }
                galleries.add(
                    Gallery(
                        o.getString("id"), o.getString("title"), o.getString("file"),
                        o.getInt("w"), o.getInt("h"), o.optInt("block", 4), list
                    )
                )
            }
        } catch (e: Exception) {
            galleries.clear()
        }
    }

    fun galleryIndexById(id: String): Int {
        for (i in 0 until galleries.size) if (galleries[i].id == id) return i
        return -1
    }

    private fun galleryTexture(g: Gallery): Int {
        val cached = galleryTex[g.id]
        if (cached != null) return cached
        if (!astcOk) return 0
        val fmt = if (g.block == 4) 0x93B0 else 0x93B2
        val t = loadAstc("ui/${g.file}", g.w, g.h, fmt)
        galleryTex[g.id] = t
        return t
    }

    private fun findSprite(g: Gallery, name: String): GSprite? {
        for (sp in g.sprites) if (sp.name == name) return sp
        return null
    }

    private fun safeInsets(): Pair<Int, Int> {
        val ins = view.rootWindowInsets ?: return Pair(0, 0)
        return if (Build.VERSION.SDK_INT >= 30) {
            val i = ins.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            Pair(i.top, i.bottom)
        } else {
            @Suppress("DEPRECATION")
            Pair(ins.systemWindowInsetTop, ins.systemWindowInsetBottom)
        }
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        if (program == 0) return
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glUseProgram(program)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo)

        val w = vw.toFloat()
        val h = vh.toFloat()
        setProjection(w, h)

        val landscape = w > h
        val ins = safeInsets()
        val top = ins.first.toFloat()
        val bot = ins.second.toFloat()

        if (page == 0) {
            // ===== 主页：官方大厅 =====
            val bgS = max(w / dw, h / dh)
            drawQuad(bgTex, (w - dw * bgS) * 0.5f, (h - dh * bgS) * 0.5f, dw * bgS, dh * bgS,
                0f, 0f, 1f, 1f, 1f, 1f, 1f, 1f, 0f)

            val s: Float
            val dx: Float
            val extra: Float
            if (!landscape) {
                s = w / dw
                dx = 0f
                extra = max(0f, h - bot - top - 1934f * s)
            } else {
                s = (h - top - bot) / dh
                dx = (w - dw * s) * 0.5f
                extra = 0f
            }

            // 官方 UI 叠加层（display_list.json）
            //  - rot 单位是「度」→ 转弧度
            //  - 原始 ASTC 上传后 v=0 在纹理底部（Unity 约定），而 display_list 的 uv 是左上原点 → v 取 1-v
            //  - y≥1500 的底栏层跟屏幕底部对齐（bottom-anchored）：高屏时整体下移 extra
            if (astcOk && quads.isNotEmpty()) {
                for (q in quads) {
                    val tex = atlasTex[q.atlas] ?: continue
                    val shift = if (!landscape && q.y >= 1500f) extra else 0f
                    drawQuad(tex, dx + q.x * s, top + q.y * s + shift, q.w * s, q.h * s,
                        q.u0, 1f - q.v0, q.u1, 1f - q.v1,
                        1f, 1f, 1f, q.alpha, Math.toRadians(q.rot.toDouble()).toFloat())
                }
            }

            // 官方「育成」按钮（画在底栏之上）—— 日服 APK 2.33.5 MyPageHomeTopUI：
            //   TrainingButtonTweenRoot anchor(0.5,0) pos(278,330) size(464,324)
            //   TrainingButtonRoot anchor(0.5,0.5) size(442,240) → 设计坐标中心 (818,1590)，x 597..1039，y 1470..1710（bottom-anchored）
            //   美术：home 图集 utx_eff_btn_traning_00（外发光 476×264）+ utx_btn_traning_00（按钮本体 442×240）
            if (astcOk) {
                val hi = galleryIndexById("home")
                if (hi >= 0) {
                    val hg = galleries[hi]
                    val htex = galleryTexture(hg)
                    if (htex != 0) {
                        val shift = if (!landscape) extra else 0f
                        val glow = findSprite(hg, "utx_eff_btn_traning_00")
                        val main = findSprite(hg, "utx_btn_traning_00")
                        if (glow != null) {
                            drawQuad(htex, dx + 580f * s, top + 1458f * s + shift, 476f * s, 264f * s,
                                glow.x / hg.w, 1f - glow.y / hg.h, (glow.x + glow.w) / hg.w, 1f - (glow.y + glow.h) / hg.h,
                                1f, 1f, 1f, 1f, 0f)
                        }
                        if (main != null) {
                            drawQuad(htex, dx + 597f * s, top + 1470f * s + shift, 442f * s, 240f * s,
                                main.x / hg.w, 1f - main.y / hg.h, (main.x + main.w) / hg.w, 1f - (main.y + main.h) / hg.h,
                                1f, 1f, 1f, 1f, 0f)
                        }
                    }
                }
            }
        } else {
            // ===== 官方图集浏览 =====
            val s: Float
            val dx: Float
            val extra: Float
            if (!landscape) {
                s = w / dw
                dx = 0f
                extra = max(0f, h - bot - top - 1934f * s)
            } else {
                s = (h - top - bot) / dh
                dx = (w - dw * s) * 0.5f
                extra = 0f
            }

            val g = galleries.getOrNull(galleryIdx)
            if (g != null && g.sprites.isNotEmpty()) {
                if (spriteIdx >= g.sprites.size) spriteIdx = 0
                val tex = galleryTexture(g)
                if (tex != 0) {
                    val sp = g.sprites[spriteIdx]
                    val contentTop = top + (if (!landscape) 0.135f * h else 0.03f * h)
                    val contentBottom = h - bot - 300f * s - (if (!landscape) 0.05f * h else 0f)
                    val maxH = max(1f, contentBottom - contentTop)
                    val maxW = w * 0.86f
                    var sc = min(maxW / sp.w, maxH / sp.h)
                    sc = min(sc, 2.4f * max(1f, w / 1080f))
                    val sw = sp.w * sc
                    val sh = sp.h * sc
                    val left = (w - sw) * 0.5f
                    val topY = contentTop + (maxH - sh) * 0.5f
                    drawQuad(tex, left, topY, sw, sh,
                        sp.x / g.w, 1f - sp.y / g.h, (sp.x + sp.w) / g.w, 1f - (sp.y + sp.h) / g.h,
                        1f, 1f, 1f, 1f, 0f)
                }
            }

            // 图集页底部仍画官方导航栏（footer 那组 quad）
            if (astcOk && quads.isNotEmpty()) {
                for (q in quads) {
                    if (q.y < 1500f) continue
                    val tex = atlasTex[q.atlas] ?: continue
                    val shift = if (!landscape) extra else 0f
                    drawQuad(tex, dx + q.x * s, top + q.y * s + shift, q.w * s, q.h * s,
                        q.u0, 1f - q.v0, q.u1, 1f - q.v1,
                        1f, 1f, 1f, q.alpha, Math.toRadians(q.rot.toDouble()).toFloat())
                }
            }
        }
    }

    private fun setProjection(w: Float, h: Float) {
        java.util.Arrays.fill(proj, 0f)
        proj[0] = 2f / w
        proj[5] = -2f / h
        proj[10] = 1f
        proj[12] = -1f
        proj[13] = 1f
        proj[15] = 1f
        GLES20.glUniformMatrix4fv(uProjLoc, 1, false, proj, 0)
    }

    private fun drawQuad(
        tex: Int, x: Float, y: Float, w: Float, h: Float,
        u0: Float, v0: Float, u1: Float, v1: Float,
        r: Float, g: Float, b: Float, a: Float, rotRad: Float
    ) {
        if (tex == 0) return
        val cx = x + w * 0.5f
        val cy = y + h * 0.5f
        val hw = w * 0.5f
        val hh = h * 0.5f
        val cs = cos(rotRad.toDouble()).toFloat()
        val sn = sin(rotRad.toDouble()).toFloat()
        vbuf.clear()
        putV(cx + (-hw) * cs - (-hh) * sn, cy + (-hw) * sn + (-hh) * cs, u0, v0, r, g, b, a)
        putV(cx + (hw) * cs - (-hh) * sn, cy + (hw) * sn + (-hh) * cs, u1, v0, r, g, b, a)
        putV(cx + (hw) * cs - (hh) * sn, cy + (hw) * sn + (hh) * cs, u1, v1, r, g, b, a)
        putV(cx + (-hw) * cs - (hh) * sn, cy + (-hw) * sn + (hh) * cs, u0, v1, r, g, b, a)
        vbuf.position(0)

        GLES20.glBufferSubData(GLES20.GL_ARRAY_BUFFER, 0, 128, vbuf)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
        GLES20.glUniform1i(uTexLoc, 0)
        GLES20.glEnableVertexAttribArray(0)
        GLES20.glVertexAttribPointer(0, 2, GLES20.GL_FLOAT, false, 32, 0)
        GLES20.glEnableVertexAttribArray(1)
        GLES20.glVertexAttribPointer(1, 2, GLES20.GL_FLOAT, false, 32, 8)
        GLES20.glEnableVertexAttribArray(2)
        GLES20.glVertexAttribPointer(2, 4, GLES20.GL_FLOAT, false, 32, 16)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_FAN, 0, 4)
    }

    private fun putV(x: Float, y: Float, u: Float, v: Float, r: Float, g: Float, b: Float, a: Float) {
        vbuf.put(x).put(y).put(u).put(v).put(r).put(g).put(b).put(a)
    }
}