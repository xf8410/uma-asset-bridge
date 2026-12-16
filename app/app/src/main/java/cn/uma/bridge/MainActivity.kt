package cn.uma.bridge

import android.app.Activity
import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.os.Build
import android.os.Bundle
import android.view.WindowInsets
import android.view.WindowManager
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

class MainActivity : Activity() {
    private lateinit var glView: GLSurfaceView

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
        glView.setRenderer(UiRenderer(this, glView))
        setContentView(glView)
    }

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
}

private data class UiQuad(
    val atlas: String,
    val u0: Float, val v0: Float, val u1: Float, val v1: Float,
    val x: Float, val y: Float, val w: Float, val h: Float,
    val alpha: Float, val rot: Float
)

/**
 * 官方 UI 叠加层（原生 GLES，无 WebView）：
 *  assets/ui/display_list.json（1080×1920 设计坐标）里的 quads → 直接采样官方 ASTC 图集；
 *  背景 = 官方 lobby_bg.png。
 *  竖屏：宽适配 1080，顶栏贴安全区顶，底部按钮贴安全区底。
 *  横屏：整体按高度适配居中，背景 cover 铺满（横屏专属官方图集后续再接入）。
 */
private class UiRenderer(private val activity: Activity, private val view: GLSurfaceView) : GLSurfaceView.Renderer {

    private val assets = activity.assets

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
        GLES20.glClearColor(0.06f, 0.07f, 0.10f, 1f)
        val exts = GLES20.glGetString(GLES20.GL_EXTENSIONS) ?: ""
        val ver = GLES20.glGetString(GLES20.GL_VERSION) ?: ""
        astcOk = exts.contains("GL_KHR_texture_compression_astc_ldr") ||
            exts.contains("GL_OES_texture_compression_astc") ||
            ver.startsWith("OpenGL ES 3.2")
        initProgram()
        loadContent()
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

    /** 官方 .astc = 裸 ASTC 6×6 block 数据（无文件头），直接 glCompressedTexImage2D 上传。 */
    private fun loadAstc(path: String, w: Int, h: Int): Int {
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
        val GL_COMPRESSED_RGBA_ASTC_6x6_KHR = 0x93B2
        GLES20.glCompressedTexImage2D(GLES20.GL_TEXTURE_2D, 0, GL_COMPRESSED_RGBA_ASTC_6x6_KHR, w, h, 0, bytes.size, bb)
        return t[0]
    }

    private fun loadContent() {
        val txt = assets.open("ui/display_list.json").use { String(it.readBytes(), Charsets.UTF_8) }
        val root = JSONObject(txt)
        dw = root.optDouble("width", 1080.0).toFloat()
        dh = root.optDouble("height", 1920.0).toFloat()

        val bgName = root.optString("background", "lobby_bg.png")
        bgTex = loadPng("ui/$bgName")

        atlasTex.clear()
        if (astcOk) {
            val atl = root.optJSONObject("atlases")
            if (atl != null) {
                for (key in atl.keys()) {
                    val o = atl.getJSONObject(key)
                    val file = o.getString("file")
                    val w = o.getInt("width")
                    val h = o.getInt("height")
                    atlasTex[key] = loadAstc("ui/$file", w, h)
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

        // background: cover
        val bgS = max(w / dw, h / dh)
        drawQuad(bgTex, (w - dw * bgS) * 0.5f, (h - dh * bgS) * 0.5f, dw * bgS, dh * bgS,
            0f, 0f, 1f, 1f, 1f, 1f, 1f, 1f, 0f)

        // official UI overlay
        if (astcOk && quads.isNotEmpty()) {
            val landscape = w > h
            val ins = safeInsets()
            val top = ins.first.toFloat()
            val bot = ins.second.toFloat()
            if (!landscape) {
                val s = w / dw
                val bottomAnchor = 1934f
                val extra = max(0f, h - bot - top - bottomAnchor * s)
                for (q in quads) {
                    val tex = atlasTex[q.atlas] ?: continue
                    val shift = if (q.y + q.h * 0.5f > 1650f) extra else 0f
                    drawQuad(tex, top + q.x * s, top + q.y * s + shift, q.w * s, q.h * s,
                        q.u0, q.v0, q.u1, q.v1, 1f, 1f, 1f, q.alpha, q.rot)
                }
            } else {
                val s = (h - top - bot) / dh
                val dx = (w - dw * s) * 0.5f
                for (q in quads) {
                    val tex = atlasTex[q.atlas] ?: continue
                    drawQuad(tex, dx + q.x * s, top + q.y * s, q.w * s, q.h * s,
                        q.u0, q.v0, q.u1, q.v1, 1f, 1f, 1f, q.alpha, q.rot)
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
        r: Float, g: Float, b: Float, a: Float, rot: Float
    ) {
        if (tex == 0) return
        val cx = x + w * 0.5f
        val cy = y + h * 0.5f
        val hw = w * 0.5f
        val hh = h * 0.5f
        val cs = cos(rot.toDouble()).toFloat()
        val sn = sin(rot.toDouble()).toFloat()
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