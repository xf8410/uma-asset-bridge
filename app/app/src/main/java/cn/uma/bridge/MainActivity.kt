package cn.uma.bridge

import android.app.Activity
import android.content.res.AssetFileDescriptor
import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.opengl.GLES20
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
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
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Uma Bridge v0.21 — 原生 Android（Kotlin + GLES 3.0，自研渲染，无 Unity / 无 WebView）。
 *
 *  - 启动画面：官方 title_movie_02.usm（流密钥解密 → H.264 720×1600 24fps 33.37s，无音轨）
 *    + 官方标题 BGM snd_bgm_title_02（循环）；点屏可跳过
 *  - 登录/标题画面（独立一屏）：官方 KV（assets/ui/title_kv.jpg，1080×2260）+ TAP TO START，点屏进入主页
 *  - 主页：官方 home10001 3D 大厅（自研 UnityFS 资产离线烘焙：Mesh/Transform/Material/Texture2D
 *          → 自研 GLES3 管线渲染）+ 官方 UGUI 叠层（display_list quads，官方 ASTC 图集）
 *          + 官方「育成」按钮（官方 RectTransform 坐标）
 */
class MainActivity : Activity() {
    private lateinit var glView: GLSurfaceView
    private lateinit var renderer: UiRenderer
    private lateinit var hint: TextView
    private lateinit var root: FrameLayout
    private lateinit var movieView: TextureView
    private var movieSurface: Surface? = null
    private var moviePlayer: MediaPlayer? = null
    private var bgmPlayer: MediaPlayer? = null
    private var movieDone = false
    private var movieDisabled = false
    private var videoPaused = false
    private var bgmPaused = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val bootPrefs by lazy { getSharedPreferences("boot_guard", MODE_PRIVATE) }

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

        // v0.21 启动动画崩溃保护：同一版本内若上次在播放动画阶段异常死亡，本次直接显示静态标题页
        val prevState = bootPrefs.getInt(GUARD_KEY, 0)
        movieDisabled = prevState == 2
        if (prevState == 1) {
            bootPrefs.edit().putInt(GUARD_KEY, 2).apply()
            movieDisabled = true
            Toast.makeText(this, "上次启动画面播放异常，已跳过启动动画", Toast.LENGTH_LONG).show()
        } else if (!movieDisabled) {
            bootPrefs.edit().putInt(GUARD_KEY, 1).apply()
        }

        glView = GLSurfaceView(this)
        glView.setEGLContextClientVersion(3)
        glView.setEGLConfigChooser(8, 8, 8, 8, 24, 8)
        glView.preserveEGLContextOnPause = true
        renderer = UiRenderer(this, glView)
        glView.setRenderer(renderer)
        glView.setOnTouchListener { _, ev ->
            if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
                onTap(ev.x, ev.y)
                true
            } else true
        }
        // v0.21：启动动画播放期间不创建 GLSurfaceView 的 Surface（避免 TextureView + GLSurfaceView 两个 native Surface 同时存活）
        glView.visibility = View.GONE

        hint = TextView(this).apply {
            text = "TAP TO START"
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 22f
            gravity = Gravity.CENTER
            letterSpacing = 0.25f
            setShadowLayer(6f, 0f, 2f, 0xCC000000.toInt())
            visibility = View.GONE // 启动动画播放期间隐藏，播完/跳过后显示在标题 KV 上
        }

        // v0.21：启动画面 = 官方 title_movie_02.usm（流密钥解密 → H.264 720×1600 24fps 33.37s）
        // 由 TextureView + MediaPlayer 播放；播放结束 / 点屏跳过 / 失败 → 隐藏 TextureView 并显示 GL 静态标题 KV
        movieView = TextureView(this).apply {
            setBackgroundColor(Color.BLACK)
            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                    if (!movieDone && !movieDisabled) {
                        try { startMovie(st) } catch (t: Throwable) { finishMovie() }
                    }
                }
                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                    try { updateMovieTransform() } catch (_: Throwable) {}
                }
                override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                    releaseMoviePlayer()
                    return true
                }
                override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
            }
            setOnTouchListener { _, ev ->
                if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
                    skipMovie()
                    true
                } else true
            }
        }

        root = FrameLayout(this)
        root.addView(glView, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        root.addView(hint, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = (resources.displayMetrics.density * 96).toInt()
        })
        root.addView(movieView, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        hint.setOnApplyWindowInsetsListener { v, ins ->
            if (Build.VERSION.SDK_INT >= 30) {
                val i = ins.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                (v.layoutParams as FrameLayout.LayoutParams).bottomMargin = i.bottom + (resources.displayMetrics.density * 96).toInt()
                v.requestLayout()
            }
            ins
        }

        setContentView(root)
        if (movieDisabled) {
            movieDone = true
            showTitleScreen()
        }
    }

    private fun assetFd(path: String): AssetFileDescriptor = assets.openFd(path)

    /** 启动动画：官方标题 PV（无音轨），按 9:20 等比铺满屏幕（center-crop） */
    private fun startMovie(st: SurfaceTexture) {
        if (movieDone || movieDisabled || moviePlayer != null) return
        var mp: MediaPlayer? = null
        var surf: Surface? = null
        try {
            val p = MediaPlayer()
            mp = p
            assetFd("ui/title_movie.mp4").use { afd ->
                p.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            }
            // 必须持有 Surface 引用直到 MediaPlayer 释放
            surf = Surface(st)
            movieSurface = surf
            p.setSurface(surf)
            p.isLooping = false
            p.setOnVideoSizeChangedListener { _, _, _ ->
                mainHandler.post { try { updateMovieTransform() } catch (_: Throwable) {} }
            }
            p.setOnCompletionListener { finishMovie() }
            p.setOnErrorListener { _, _, _ -> finishMovie(); true }
            p.setOnPreparedListener { player ->
                try {
                    updateMovieTransform()
                    player.start()
                } catch (t: Throwable) {
                    finishMovie()
                }
            }
            moviePlayer = p
            p.prepareAsync()
        } catch (t: Throwable) {
            moviePlayer = null
            try { mp?.release() } catch (_: Throwable) {}
            try { surf?.release() } catch (_: Throwable) {}
            movieSurface = null
            finishMovie()
            return
        }
        startBgm()
    }

    /** 官方标题 BGM：snd_bgm_title_02.acb/awb（HCA 用同一流密钥解出 → OGG Vorbis，循环播放） */
    private fun startBgm() {
        if (bgmPlayer != null) return
        var mp: MediaPlayer? = null
        try {
            val p = MediaPlayer()
            mp = p
            assetFd("ui/title_bgm.ogg").use { afd ->
                p.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            }
            p.isLooping = true
            p.setOnPreparedListener { player ->
                try { player.start() } catch (_: Throwable) {}
            }
            p.setOnErrorListener { _, _, _ ->
                mainHandler.post { stopBgm() }
                true
            }
            bgmPlayer = p
            p.prepareAsync()
        } catch (t: Throwable) {
            try { mp?.release() } catch (_: Throwable) {}
            bgmPlayer = null
        }
    }

    private fun stopBgm() {
        val mp = bgmPlayer
        bgmPlayer = null
        if (mp != null) {
            try { mp.setOnPreparedListener(null) } catch (_: Throwable) {}
            try { mp.setOnErrorListener(null) } catch (_: Throwable) {}
            try { mp.stop() } catch (_: Throwable) {}
            try { mp.release() } catch (_: Throwable) {}
        }
        bgmPaused = false
    }

    private fun releaseMoviePlayer() {
        val mp = moviePlayer
        moviePlayer = null
        val surf = movieSurface
        movieSurface = null
        if (mp != null) {
            try { mp.setOnCompletionListener(null) } catch (_: Throwable) {}
            try { mp.setOnErrorListener(null) } catch (_: Throwable) {}
            try { mp.setOnPreparedListener(null) } catch (_: Throwable) {}
            try { mp.setOnVideoSizeChangedListener(null) } catch (_: Throwable) {}
            try { mp.stop() } catch (_: Throwable) {}
            try { mp.release() } catch (_: Throwable) {}
        }
        try { surf?.release() } catch (_: Throwable) {}
        videoPaused = false
    }

    /** TextureView center-crop：视频宽高比 720:1600，等比放大铺满屏幕并居中裁切 */
    private fun updateMovieTransform() {
        val vw = movieView.width
        val vh = movieView.height
        if (vw <= 0 || vh <= 0) return
        var mw = 720
        var mh = 1600
        val mp = moviePlayer
        if (mp != null) {
            try {
                val w0 = mp.videoWidth
                val h0 = mp.videoHeight
                if (w0 > 0 && h0 > 0) { mw = w0; mh = h0 }
            } catch (_: Throwable) {}
        }
        val sx = vw.toFloat() / mw
        val sy = vh.toFloat() / mh
        val s = max(sx, sy)
        val qx = s / sx
        val qy = s / sy
        val mat = Matrix()
        mat.setScale(qx, qy)
        mat.postTranslate((vw - vw * qx) * 0.5f, (vh - vh * qy) * 0.5f)
        movieView.setTransform(mat)
    }

    /** 显示静态标题页：隐藏视频层，再显示 GLSurfaceView（此时启动动画已释放，两个 Surface 不会同时存活） */
    private fun showTitleScreen() {
        try {
            movieView.visibility = View.GONE
            glView.visibility = View.VISIBLE
            hint.visibility = View.VISIBLE
        } catch (_: Throwable) {}
    }

    /** 启动动画结束（自然播完 / 点屏跳过 / 解码失败）：释放播放器并切到静态标题 KV + TAP TO START */
    private fun finishMovie() {
        if (movieDone) return
        movieDone = true
        try { bootPrefs.edit().putInt(GUARD_KEY, 0).apply() } catch (_: Throwable) {}
        // 不在 MediaPlayer 自身回调里同步 stop/release，统一抛回主线程下一拍处理
        mainHandler.post {
            releaseMoviePlayer()
            showTitleScreen()
        }
    }

    private fun skipMovie() {
        if (movieDone) return
        finishMovie()
    }

    override fun onResume() {
        super.onResume()
        try { glView.onResume() } catch (_: Throwable) {}
        if (!movieDone && !movieDisabled) {
            try { bootPrefs.edit().putInt(GUARD_KEY, 1).apply() } catch (_: Throwable) {}
        }
        if (videoPaused) {
            try { moviePlayer?.start() } catch (_: Throwable) {}
            videoPaused = false
        }
        if (bgmPaused) {
            try { bgmPlayer?.start() } catch (_: Throwable) {}
            bgmPaused = false
        }
    }

    override fun onPause() {
        super.onPause()
        try { glView.onPause() } catch (_: Throwable) {}
        try {
            if (moviePlayer?.isPlaying == true) {
                moviePlayer?.pause()
                videoPaused = true
            }
        } catch (_: Throwable) {}
        try {
            if (bgmPlayer?.isPlaying == true) {
                bgmPlayer?.pause()
                bgmPaused = true
            }
        } catch (_: Throwable) {}
    }

    override fun onStop() {
        super.onStop()
        // 正常切后台/锁屏不是崩溃：清除守卫标记，避免下次误跳过启动动画
        if (!movieDone) {
            try { bootPrefs.edit().putInt(GUARD_KEY, 0).apply() } catch (_: Throwable) {}
        }
    }

    override fun onDestroy() {
        try { mainHandler.removeCallbacksAndMessages(null) } catch (_: Throwable) {}
        releaseMoviePlayer()
        stopBgm()
        super.onDestroy()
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

    private fun onTap(x: Float, y: Float) {
        val w = glView.width.toFloat()
        val h = glView.height.toFloat()
        if (w <= 1f || h <= 1f) return

        // 登录画面（独立一屏）→ 点一下进入主页
        if (renderer.screen == 0) {
            renderer.screen = 1
            try { bootPrefs.edit().putInt(GUARD_KEY, 0).apply() } catch (_: Throwable) {}
            stopBgm()
            runOnUiThread { hint.visibility = View.GONE }
            return
        }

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

        // 官方「育成」按钮（日服 2.33.5 MyPageHomeTopUI.TrainingButtonRoot 442×240 → x 597..1039, y 1470..1710）
        // v0.10：竖屏改为底部锚定（距底 200 设计像素，给底栏留位），不再随 devY 漂移到楼梯上
        val hitTr = if (!landscape) {
            val dsx = (x - dx) / s
            val dBy = (h - botIn - y) / s
            dsx >= 590f && dsx <= 1080f && dBy >= 190f && dBy <= 450f
        } else {
            desX >= 590f && desX <= 1080f && desY >= 1440f && desY <= 1730f
        }
        if (hitTr) {
            Toast.makeText(this, "育成（下一步接入）", Toast.LENGTH_SHORT).show()
            return
        }
        // 底栏 5 槽（v0.12 底部锚定：距底 190 设计像素内）
        val by = if (!landscape) (h - botIn - y) / s else (topIn + 1920f * s + extra - y) / s
        if (by >= -10f && by <= 200f) {
            val sx = (x - dx) / s
            val names = arrayOf("编组强化", "故事", "主页面", "竞赛", "扭蛋")
            val centers = floatArrayOf(114f, 294f, 540f, 786f, 966f)
            var best = -1; var bd = 140f
            for (i in centers.indices) { val d = kotlin.math.abs(sx - centers[i]); if (d < bd) { bd = d; best = i } }
            Toast.makeText(this, if (best >= 0) "底栏：" + names[best] + "（v0.17 占位，下一步接页面）" else "底栏", Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        private const val GUARD_KEY = "movie_guard_v21"
    }
}

data class FooterQuad(
    val widget: String, val sprite: String,
    val cx: Float, val cy: Float, val w: Float, val h: Float,
    val rot: Float, val alpha: Float, val uvs: FloatArray
)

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

    // ---------- 2D (UI / 标题) ----------
    private var program = 0
    private var uProjLoc = -1
    private var uTexLoc = -1
    private var vbo = 0

    private var bgTex = 0          // 登录/标题：官方 KV（title_kv.jpg，1080×2260）
    private var kvW = 1080f
    private var kvH = 2260f
    private var dw = 1080f
    private var dh = 1920f
    private val atlasTex = HashMap<String, Int>()
    private val quads = ArrayList<UiQuad>()
    private var astcOk = true

    val galleries = ArrayList<Gallery>()
    private val galleryTex = HashMap<String, Int>()
    private var footerBadgeTex = 0
    private var footerFallbackTex = 0
    private var footerAtlasKey = ""
    private val footerQuads = ArrayList<FooterQuad>()
    var screen = 0                 // 0 = 登录画面（独立一屏），1 = 主页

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

    // ---------- 3D（官方 home10001 大厅，自研 GLES3 管线） ----------
    private var p3 = 0
    private var u3Mvp = -1
    private var u3Model = -1
    private var u3Tex = -1
    private var u3Color = -1
    private var u3Light = -1
    private var u3HasTex = -1

    private var sVertBuf = 0
    private var sIdxBuf = 0
    private var sVerts: FloatArray = FloatArray(0)
    private var sIdx: IntArray = IntArray(0)
    private var sNodes: ArrayList<SNode> = ArrayList()
    private var sMats: ArrayList<SMaterial> = ArrayList()
    private var sTexPaths: ArrayList<String> = ArrayList()
    private var sTexIds: IntArray = IntArray(0)
    private var vp3 = FloatArray(16)

    class SNode(var vc: Int, var ic: Int, var voff: Float, var ioff: Int, var mat: Int, var world: FloatArray)
    class SMaterial(var tex: Int, var r: Float, var g: Float, var b: Float, var a: Float, var kind: Int)

    private val s3VertSrc = """#version 300 es
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNrm;
layout(location = 2) in vec2 aUv;
uniform mat4 uMVP;
uniform mat4 uModel;
out vec3 vN;
out vec2 vUv;
void main() {
    vUv = aUv;
    vN = mat3(uModel) * aNrm;
    gl_Position = uMVP * vec4(aPos, 1.0);
}
"""

    private val s3FragSrc = """#version 300 es
precision mediump float;
uniform sampler2D uTex;
uniform vec4 uColor;
uniform float uHasTex;
uniform vec3 uLight;
in vec3 vN;
in vec2 vUv;
out vec4 oColor;
void main() {
    vec4 t = uHasTex > 0.5 ? texture(uTex, vec2(vUv.x, 1.0 - vUv.y)) : vec4(1.0);
    vec3 n = normalize(vN);
    float d = max(dot(n, normalize(uLight)), 0.0);
    float l = 0.78 + 0.22 * d;
    oColor = vec4(t.rgb * uColor.rgb * l, t.a * uColor.a);
}
"""

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.78f, 0.86f, 0.96f, 1f)
        val exts = GLES20.glGetString(GLES20.GL_EXTENSIONS) ?: ""
        val ver = GLES20.glGetString(GLES20.GL_VERSION) ?: ""
        astcOk = exts.contains("GL_KHR_texture_compression_astc_ldr") ||
            exts.contains("GL_OES_texture_compression_astc") ||
            ver.startsWith("OpenGL ES 3.2")
        atlasTex.clear()
        galleryTex.clear()
        initProgram()
        initSceneProgram()
        loadContent()
        loadScene()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        vw = width
        vh = height
        GLES20.glViewport(0, 0, width, height)
        // 相机：大厅中轴，眼 (0,6,-4.8) 看向前墙拱窗 (0,4.6,43)，FOV 57°（拉远+放宽：官方主页里二层楼梯只在两侧露边）
        val projM = perspective(57.0, vw.toDouble() / vh.toDouble(), 0.1, 1200.0)
        val viewM = lookAt(0.0, 6.0, -4.8, 0.0, 4.6, 43.0, 0.0, 1.0, 0.0)
        vp3 = mul4(projM, viewM)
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

    private fun initSceneProgram() {
        val vs = compile(GLES20.GL_VERTEX_SHADER, s3VertSrc)
        val fs = compile(GLES20.GL_FRAGMENT_SHADER, s3FragSrc)
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, vs)
        GLES20.glAttachShader(p, fs)
        GLES20.glLinkProgram(p)
        val ok = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) throw RuntimeException("scene program link failed: " + GLES20.glGetProgramInfoLog(p))
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        p3 = p
        u3Mvp = GLES20.glGetUniformLocation(p, "uMVP")
        u3Model = GLES20.glGetUniformLocation(p, "uModel")
        u3Tex = GLES20.glGetUniformLocation(p, "uTex")
        u3Color = GLES20.glGetUniformLocation(p, "uColor")
        u3Light = GLES20.glGetUniformLocation(p, "uLight")
        u3HasTex = GLES20.glGetUniformLocation(p, "uHasTex")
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

        // v0.20：标题 KV 使用裁掉顶部 118px 纯黑条后的官方内容区（1080×2260），按真实宽高比 cover 适配
        val kvOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        assets.open("ui/title_kv.jpg").use { BitmapFactory.decodeStream(it, null, kvOpts) }
        if (kvOpts.outWidth > 0 && kvOpts.outHeight > 0) {
            kvW = kvOpts.outWidth.toFloat()
            kvH = kvOpts.outHeight.toFloat()
        }
        bgTex = loadPng("ui/title_kv.jpg")

        if (astcOk) {
            val atl = root.optJSONObject("atlases")
            if (atl != null) {
                for (key in atl.keys()) {
                    val o = atl.getJSONObject(key)
                    val file = o.getString("file")
                    val w = o.getInt("width")
                    val h = o.getInt("height")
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

        // v0.17 官方底栏（footer_draw.json：官方 motion 求值出的精灵四角 UV + 槽位；交互仍为占位）
        footerQuads.clear()
        try {
            val fj = JSONObject(assets.open("ui/footer_draw.json").use { String(it.readBytes(), Charsets.UTF_8) })
            footerAtlasKey = fj.optJSONObject("atlas")?.optString("key") ?: ""
            val fa = fj.getJSONArray("quads")
            for (i in 0 until fa.length()) {
                val o = fa.getJSONObject(i)
                val u = o.getJSONArray("uvs")
                val uv = FloatArray(8)
                for (k in 0 until 8) uv[k] = u.getDouble(k).toFloat()
                footerQuads.add(
                    FooterQuad(
                        o.getString("widget"), o.getString("sprite"),
                        o.getDouble("cx").toFloat(), o.getDouble("cy").toFloat(),
                        o.getDouble("w").toFloat(), o.getDouble("h").toFloat(),
                        o.optDouble("rot", 0.0).toFloat(), o.optDouble("alpha", 1.0).toFloat(), uv
                    )
                )
            }
        } catch (e: Exception) {
            footerQuads.clear()
        }
        footerBadgeTex = loadPng("ui/footer_badge.png")
        // v0.18：底栏图集直接用官方 ASTC 无损解码的 PNG（部分设备/环境 6x6 ASTC 上传后采样为不透明黑）
        footerFallbackTex = loadPng("ui/footer_atlas.png")

        // 官方主页图集（育成按钮）—— 供叠层使用
        galleries.clear()
        try {
            val gt = assets.open("ui/gallery/index.json").use { String(it.readBytes(), Charsets.UTF_8) }
            val groot = JSONObject(gt)
            val garr = groot.getJSONArray("galleries")
            for (i in 0 until garr.length()) {
                val o = garr.getJSONObject(i)
                if (o.getString("id") != "home") continue
                val spArr = o.getJSONArray("sprites")
                val list = ArrayList<GSprite>(spArr.length())
                for (j in 0 until spArr.length()) {
                    val s = spArr.getJSONObject(j)
                    list.add(GSprite(s.getString("n"), s.getDouble("x").toFloat(), s.getDouble("y").toFloat(), s.getDouble("w").toFloat(), s.getDouble("h").toFloat()))
                }
                galleries.add(Gallery(o.getString("id"), o.getString("title"), o.getString("file"), o.getInt("w"), o.getInt("h"), o.optInt("block", 4), list))
            }
        } catch (e: Exception) {
            galleries.clear()
        }
    }

    private fun loadScene() {
        val txt = assets.open("ui/scene3d/scene.json").use { String(it.readBytes(), Charsets.UTF_8) }
        val root = JSONObject(txt)
        val meshes = root.getJSONArray("meshes")
        val nodes = root.getJSONArray("nodes")
        val mats = root.getJSONArray("materials")
        val texs = root.getJSONArray("textures")

        sTexPaths.clear(); sTexIds = IntArray(texs.length()) { -1 }
        for (i in 0 until texs.length()) sTexPaths.add("ui/scene3d/" + texs.getJSONObject(i).getString("png"))

        sMats.clear()
        for (i in 0 until mats.length()) {
            val m = mats.getJSONObject(i)
            val c = m.getJSONArray("color")
            val nm = m.getString("name").lowercase()
            // kind: -1 = mirror(跳过：占位假反射)  0 = sky(先画、不写深度)  1 = opaque  2 = alpha(混合)
            val kind = when {
                nm.contains("mirror") -> -1
                nm.contains("sky") -> 0
                nm.contains("alpha") -> 2
                else -> 1
            }
            sMats.add(SMaterial(m.optInt("tex", -1), c.getDouble(0).toFloat(), c.getDouble(1).toFloat(), c.getDouble(2).toFloat(), c.getDouble(3).toFloat(), kind))
        }

        // 顶点: 8 floats/顶点 (pos3 normal3 uv2)；索引: uint32
        val vb = assets.open("ui/scene3d/verts.bin").use { it.readBytes() }
        val ib = assets.open("ui/scene3d/idx.bin").use { it.readBytes() }
        sVerts = ByteBuffer.wrap(vb).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().let { fb ->
            FloatArray(fb.remaining()).also { fb.get(it) }
        }
        sIdx = ByteBuffer.wrap(ib).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().let { ibf ->
            IntArray(ibf.remaining()).also { ibf.get(it) }
        }

        sNodes.clear()
        val mVC = IntArray(meshes.length()); val mIC = IntArray(meshes.length()); val mVO = FloatArray(meshes.length()); val mIO = IntArray(meshes.length())
        for (i in 0 until meshes.length()) {
            val m = meshes.getJSONObject(i)
            mVC[i] = m.getInt("vc"); mIC[i] = m.getInt("ic"); mVO[i] = m.getDouble("voff").toFloat(); mIO[i] = m.getInt("ioff")
        }
        for (i in 0 until nodes.length()) {
            val n = nodes.getJSONObject(i)
            val mi = n.getInt("mesh")
            val mm = n.getJSONArray("mats")
            val mat = if (mm.length() > 0) mm.getInt(0) else -1
            val wa = n.getJSONArray("world")
            val w = FloatArray(16) { wa.getDouble(it).toFloat() }
            sNodes.add(SNode(mVC[mi], mIC[mi], mVO[mi], mIO[mi], mat, w))
        }

        val b = IntArray(2)
        GLES20.glGenBuffers(2, b, 0)
        sVertBuf = b[0]; sIdxBuf = b[1]
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, sVertBuf)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, sVerts.size * 4, ByteBuffer.allocateDirect(sVerts.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().also { it.put(sVerts); it.position(0) }, GLES20.GL_STATIC_DRAW)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, sIdxBuf)
        GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER, sIdx.size * 4, ByteBuffer.allocateDirect(sIdx.size * 4).order(ByteOrder.nativeOrder()).asIntBuffer().also { it.put(sIdx); it.position(0) }, GLES20.GL_STATIC_DRAW)
    }

    private fun sceneTex(i: Int): Int {
        if (i < 0 || i >= sTexIds.size) return 0
        if (sTexIds[i] < 0) sTexIds[i] = loadPng(sTexPaths[i])
        return sTexIds[i]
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
        GLES20.glDepthMask(true)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        if (program == 0) return

        if (screen == 0) {
            // ===== 登录画面（独立一屏）：官方 KV =====
            GLES20.glDisable(GLES20.GL_DEPTH_TEST)
            GLES20.glDisable(GLES20.GL_BLEND)
            GLES20.glUseProgram(program)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo)
            setProjection(vw.toFloat(), vh.toFloat())
            val w = vw.toFloat(); val h = vh.toFloat()
            val bgS = max(w / kvW, h / kvH)
            drawQuad(bgTex, (w - kvW * bgS) * 0.5f, (h - kvH * bgS) * 0.5f, kvW * bgS, kvH * bgS, 0f, 0f, 1f, 1f, 1f, 1f, 1f, 1f, 0f)
            return
        }

        // ===== 主页：官方 3D 大厅（自研 GLES3 管线） =====
        drawScene()

        // ===== 官方 UGUI 叠层 =====
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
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

        // v0.17 底栏：官方精灵 tx_uTex_fl_footer_btn00_0_C 图集 + 官方 motion/slices 求值的 32 个 quad
        // （编组强化/故事/主页面/竞赛/扭蛋，主页面为选中态；v0.16 手工 PIL footer.png 已移除）
        // 仅用 PNG 图集：footer_draw.json 的 uvs 已按 PNG 顶行 v=0 的采样约定给出
        val fAtlas = footerFallbackTex
        if (footerQuads.isNotEmpty() && fAtlas != 0) {
            val fbaseY = top + (if (!landscape) extra else 0f)
            for (q in footerQuads) {
                val tex = if (q.sprite == "utx_ico_badge_01") footerBadgeTex else fAtlas
                if (tex == 0) continue
                val srot = (-Math.toRadians(q.rot.toDouble())).toFloat()
                drawQuadUV(tex, dx + s * q.cx, fbaseY + s * q.cy, q.w * s, q.h * s, q.uvs, 1f, 1f, 1f, q.alpha, srot)
            }
        }
        // 官方「育成」按钮（画在底栏之上）
        if (astcOk && galleries.isNotEmpty()) {
            val hg = galleries[0]
            val htex = galleryTexture(hg)
            if (htex != 0) {
                val glow = findSprite(hg, "utx_eff_btn_traning_00")
                val main = findSprite(hg, "utx_btn_traning_00")
                // v0.10：竖屏底部锚定（bottom-right），距底 200 设计像素，右缘距边 41 设计像素
                val mainX = if (!landscape) w - 41f * s - 442f * s else dx + 597f * s
                val mainY = if (!landscape) h - bot - 200f * s - 240f * s else top + 1470f * s
                if (glow != null) {
                    drawQuad(htex, mainX - 17f * s, mainY - 12f * s, 476f * s, 264f * s,
                        glow.x / hg.w, 1f - glow.y / hg.h, (glow.x + glow.w) / hg.w, 1f - (glow.y + glow.h) / hg.h,
                        1f, 1f, 1f, 1f, 0f)
                }
                if (main != null) {
                    drawQuad(htex, mainX, mainY, 442f * s, 240f * s,
                        main.x / hg.w, 1f - main.y / hg.h, (main.x + main.w) / hg.w, 1f - (main.y + main.h) / hg.h,
                        1f, 1f, 1f, 1f, 0f)
                }
            }
        }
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

    private fun drawScene() {
        if (p3 == 0 || sNodes.isEmpty()) return
        GLES20.glUseProgram(p3)
        GLES20.glUniform3f(u3Light, 0.35f, 0.85f, 0.4f)
        GLES20.glUniform1i(u3Tex, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, sVertBuf)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, sIdxBuf)
        GLES20.glEnableVertexAttribArray(0)
        GLES20.glVertexAttribPointer(0, 3, GLES20.GL_FLOAT, false, 32, 0)
        GLES20.glEnableVertexAttribArray(1)
        GLES20.glVertexAttribPointer(1, 3, GLES20.GL_FLOAT, false, 32, 12)
        GLES20.glEnableVertexAttribArray(2)
        GLES20.glVertexAttribPointer(2, 2, GLES20.GL_FLOAT, false, 32, 24)
        GLES20.glDisable(GLES20.GL_CULL_FACE)

        // 1) 天空穹顶：最先画，关深度测试且不写深度（它是背景，且底盖与地板共面会 z-fight）
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthMask(false)
        GLES20.glDisable(GLES20.GL_BLEND)
        drawPass(0)

        // 2) 不透明几何：深度测试 + 写深度
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)
        drawPass(1)

        // 3) 半透明材质：混合，不写深度
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glDepthMask(false)
        drawPass(2)
        GLES20.glDepthMask(true)

        GLES20.glDisableVertexAttribArray(0)
        GLES20.glDisableVertexAttribArray(1)
        GLES20.glDisableVertexAttribArray(2)
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
    }

    private fun drawPass(kind: Int) {
        val mvp = FloatArray(16)
        for (n in sNodes) {
            val mat = if (n.mat in 0 until sMats.size) sMats[n.mat] else null
            val k = if (mat != null) mat.kind else 1
            if (k != kind) continue          // -1(mirror) 永远不会被画
            if (mat != null) {
                val t = sceneTex(mat.tex)
                GLES20.glUniform1f(u3HasTex, if (t != 0) 1f else 0f)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t)
                GLES20.glUniform4f(u3Color, mat.r, mat.g, mat.b, mat.a)
            } else {
                GLES20.glUniform1f(u3HasTex, 0f)
                GLES20.glUniform4f(u3Color, 0.62f, 0.56f, 0.5f, 1f)
            }
            mul4into(mvp, vp3, n.world)
            GLES20.glUniformMatrix4fv(u3Mvp, 1, false, mvp, 0)
            GLES20.glUniformMatrix4fv(u3Model, 1, false, n.world, 0)
            GLES30.glDrawElements(GLES20.GL_TRIANGLES, n.ic, GLES20.GL_UNSIGNED_INT, n.ioff * 4)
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

    /** v0.17：四角独立 UV 的 quad（支持图集内旋转存储的官方精灵；uv=[TLu,TLv,TRu,TRv,BRu,BRv,BLu,BLv]） */
    private fun drawQuadUV(
        tex: Int, cx: Float, cy: Float, w: Float, h: Float,
        uv: FloatArray, r: Float, g: Float, b: Float, a: Float, rotRad: Float
    ) {
        if (tex == 0) return
        val hw = w * 0.5f
        val hh = h * 0.5f
        val cs = cos(rotRad.toDouble()).toFloat()
        val sn = sin(rotRad.toDouble()).toFloat()
        vbuf.clear()
        putV(cx + (-hw) * cs - (-hh) * sn, cy + (-hw) * sn + (-hh) * cs, uv[0], uv[1], r, g, b, a)
        putV(cx + (hw) * cs - (-hh) * sn, cy + (hw) * sn + (-hh) * cs, uv[2], uv[3], r, g, b, a)
        putV(cx + (hw) * cs - (hh) * sn, cy + (hw) * sn + (hh) * cs, uv[4], uv[5], r, g, b, a)
        putV(cx + (-hw) * cs - (hh) * sn, cy + (-hw) * sn + (hh) * cs, uv[6], uv[7], r, g, b, a)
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

    // ---------- 矩阵（列主序 16 float） ----------
    private fun mul4(a: FloatArray, b: FloatArray): FloatArray {
        val c = FloatArray(16)
        mul4into(c, a, b)
        return c
    }

    private fun mul4into(c: FloatArray, a: FloatArray, b: FloatArray) {
        for (i in 0..3) {
            for (j in 0..3) {
                var s = 0f
                for (k in 0..3) s += a[k * 4 + j] * b[i * 4 + k]
                c[i * 4 + j] = s
            }
        }
    }

    private fun perspective(fovyDeg: Double, aspect: Double, near: Double, far: Double): FloatArray {
        val f = 1.0 / tan(Math.toRadians(fovyDeg) / 2.0)
        val m = FloatArray(16)
        m[0] = (f / aspect).toFloat()
        m[5] = f.toFloat()
        m[10] = ((far + near) / (near - far)).toFloat()
        m[11] = -1f
        m[14] = ((2 * far * near) / (near - far)).toFloat()
        return m
    }

    private fun lookAt(ex: Double, ey: Double, ez: Double, cx: Double, cy: Double, cz: Double, ux: Double, uy: Double, uz: Double): FloatArray {
        var fx = cx - ex; var fy = cy - ey; var fz = cz - ez
        val fl = sqrt(fx * fx + fy * fy + fz * fz); fx /= fl; fy /= fl; fz /= fl
        var sx = fy * uz - fz * uy; var sy = fz * ux - fx * uz; var sz = fx * uy - fy * ux
        val sl = sqrt(sx * sx + sy * sy + sz * sz); sx /= sl; sy /= sl; sz /= sl
        val ux2 = sy * fz - sz * fy; val uy2 = sz * fx - sx * fz; val uz2 = sx * fy - sy * fx
        val m = FloatArray(16)
        m[0] = sx.toFloat(); m[1] = ux2.toFloat(); m[2] = (-fx).toFloat(); m[3] = 0f
        m[4] = sy.toFloat(); m[5] = uy2.toFloat(); m[6] = (-fy).toFloat(); m[7] = 0f
        m[8] = sz.toFloat(); m[9] = uz2.toFloat(); m[10] = (-fz).toFloat(); m[11] = 0f
        m[12] = (-(sx * ex + sy * ey + sz * ez)).toFloat()
        m[13] = (-(ux2 * ex + uy2 * ey + uz2 * ez)).toFloat()
        m[14] = (fx * ex + fy * ey + fz * ez).toFloat()
        m[15] = 1f
        return m
    }
}