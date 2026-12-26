package os.zinister.engine.gl

import android.graphics.Bitmap
import android.opengl.GLES20
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

internal enum class RenderScene(val title: String) {
    PREVIEW("Preview"),
    MONO_QUAD("Mono quad"),
    STEREO_SPLIT("Stereo split"),
    STEREO_LENS("Stereo + lens"),
}

/**
 * Small GLES 2.0-compatible renderer for the Diagnostics Lab.
 * It draws one animated quad, two independent eye viewports, and a stereo
 * path with 60% per-eye offscreen targets plus a barrel-distortion lens pass.
 */
internal class DiagRenderer {
    var fboOk: Boolean = false
        private set

    private var program = 0
    private var aPos = 0
    private var uMvp = 0
    private var uTime = 0
    private var uUseTex = 0
    private var uDistort = 0
    private var uColorA = 0
    private var uColorB = 0
    private var uTex = 0

    private val quad: FloatBuffer = ByteBuffer.allocateDirect(4 * 2 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
            position(0)
        }
    private val mvp = FloatArray(16)
    private val texIds = IntArray(2)
    private val fboIds = IntArray(1)
    private val bufferIds = IntArray(1)
    private var fboW = 0
    private var fboH = 0

    private val colorLeftA = floatArrayOf(0.08f, 0.24f, 0.46f, 1f)
    private val colorLeftB = floatArrayOf(0.38f, 0.74f, 1.0f, 1f)
    private val colorRightA = floatArrayOf(0.18f, 0.14f, 0.46f, 1f)
    private val colorRightB = floatArrayOf(0.70f, 0.56f, 1.0f, 1f)

    private val vertexShader = """
        attribute vec2 aPos;
        uniform mat4 uMvp;
        varying vec2 vUv;
        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = uMvp * vec4(aPos, 0.0, 1.0);
        }
    """.trimIndent()

    private val fragmentShader = """
        precision mediump float;
        varying vec2 vUv;
        uniform float uTime;
        uniform float uUseTex;
        uniform float uDistort;
        uniform vec4 uColorA;
        uniform vec4 uColorB;
        uniform sampler2D uTex;
        void main() {
            if (uUseTex > 0.5) {
                vec2 c = vUv - 0.5;
                float r2 = dot(c, c);
                vec2 uv = 0.5 + c * (1.0 + uDistort * r2);
                gl_FragColor = texture2D(uTex, uv);
            } else {
                float band = 0.5 + 0.5 * sin(uTime * 1.6 + vUv.x * 9.0);
                float vignette = 1.0 - 0.35 * dot(vUv - 0.5, vUv - 0.5);
                vec3 col = mix(uColorA.rgb, uColorB.rgb, clamp(vUv.y * 0.75 + band * 0.25, 0.0, 1.0));
                col *= vignette;
                gl_FragColor = vec4(col, 1.0);
            }
        }
    """.trimIndent()

    /** Compiles the program and creates GL objects. Returns an error message, or null on success. */
    fun init(): String? {
        val vs = compile(GLES20.GL_VERTEX_SHADER, vertexShader)
        val fs = compile(GLES20.GL_FRAGMENT_SHADER, fragmentShader)
        if (vs == 0 || fs == 0) return "Shader compile failed"
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, vs)
        GLES20.glAttachShader(p, fs)
        GLES20.glLinkProgram(p)
        val status = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, status, 0)
        val log = if (status[0] == 0) GLES20.glGetProgramInfoLog(p) else ""
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        if (status[0] == 0) {
            GLES20.glDeleteProgram(p)
            return "Program link failed: $log"
        }
        program = p
        aPos = GLES20.glGetAttribLocation(program, "aPos")
        uMvp = GLES20.glGetUniformLocation(program, "uMvp")
        uTime = GLES20.glGetUniformLocation(program, "uTime")
        uUseTex = GLES20.glGetUniformLocation(program, "uUseTex")
        uDistort = GLES20.glGetUniformLocation(program, "uDistort")
        uColorA = GLES20.glGetUniformLocation(program, "uColorA")
        uColorB = GLES20.glGetUniformLocation(program, "uColorB")
        uTex = GLES20.glGetUniformLocation(program, "uTex")
        GLES20.glGenBuffers(1, bufferIds, 0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, bufferIds[0])
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, 8 * 4, quad, GLES20.GL_STATIC_DRAW)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        GLES20.glGenTextures(2, texIds, 0)
        GLES20.glGenFramebuffers(1, fboIds, 0)
        return null
    }

    private fun compile(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    fun draw(scene: RenderScene, viewportW: Int, viewportH: Int, timeSeconds: Float) {
        if (program == 0 || viewportW <= 0 || viewportH <= 0) return
        when (scene) {
            RenderScene.PREVIEW, RenderScene.MONO_QUAD -> drawMono(viewportW, viewportH, timeSeconds, scene)
            RenderScene.STEREO_SPLIT -> drawStereo(viewportW, viewportH, timeSeconds)
            RenderScene.STEREO_LENS -> if (ensureTargets(viewportW, viewportH)) {
                drawStereoLens(viewportW, viewportH, timeSeconds)
            } else {
                drawStereo(viewportW, viewportH, timeSeconds)
            }
        }
    }

    private fun beginFrame() {
        GLES20.glUseProgram(program)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, bufferIds[0])
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 0, 0)
        GLES20.glUniform1i(uTex, 0)
        GLES20.glUniform1f(uUseTex, 0f)
        GLES20.glUniform1f(uDistort, 0f)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
    }

    private fun endFrame() {
        GLES20.glDisableVertexAttribArray(aPos)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    }

    private fun drawColoredQuad(
        cx: Float,
        cy: Float,
        scale: Float,
        colorA: FloatArray,
        colorB: FloatArray,
        time: Float,
    ) {
        Matrix.setIdentityM(mvp, 0)
        Matrix.translateM(mvp, 0, cx, cy, 0f)
        Matrix.scaleM(mvp, 0, scale, scale, 1f)
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
        GLES20.glUniform1f(uTime, time)
        GLES20.glUniform1f(uUseTex, 0f)
        GLES20.glUniform1f(uDistort, 0f)
        GLES20.glUniform4fv(uColorA, 1, colorA, 0)
        GLES20.glUniform4fv(uColorB, 1, colorB, 0)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun drawMono(w: Int, h: Int, time: Float, scene: RenderScene) {
        GLES20.glViewport(0, 0, w, h)
        GLES20.glClearColor(0.02f, 0.035f, 0.06f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        beginFrame()
        val a = if (scene == RenderScene.PREVIEW) colorLeftA else floatArrayOf(0.10f, 0.32f, 0.55f, 1f)
        drawColoredQuad(0f, 0f, 0.68f, a, colorLeftB, time)
        endFrame()
    }

    private fun drawStereo(w: Int, h: Int, time: Float) {
        GLES20.glViewport(0, 0, w, h)
        GLES20.glClearColor(0.02f, 0.035f, 0.06f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        beginFrame()
        val leftWidth = w / 2
        val rightWidth = w - leftWidth
        // Left eye viewport, content shifted left.
        GLES20.glViewport(0, 0, leftWidth, h)
        drawColoredQuad(-0.16f, 0f, 0.44f, colorLeftA, colorLeftB, time)
        // Right eye viewport, independent draw with content shifted right.
        GLES20.glViewport(leftWidth, 0, rightWidth, h)
        drawColoredQuad(0.16f, 0f, 0.44f, colorRightA, colorRightB, time)
        endFrame()
    }

    private fun ensureTargets(w: Int, h: Int): Boolean {
        val eyeW = ((w / 2) * 0.6f).toInt().coerceAtLeast(64)
        val eyeH = (h * 0.6f).toInt().coerceAtLeast(64)
        if (fboW == eyeW && fboH == eyeH && fboOk) return true
        fboW = eyeW
        fboH = eyeH
        for (i in 0..1) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texIds[i])
            GLES20.glTexImage2D(
                GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, eyeW, eyeH, 0,
                GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null,
            )
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboIds[0])
        GLES20.glFramebufferTexture2D(
            GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0,
            GLES20.GL_TEXTURE_2D, texIds[0], 0,
        )
        val status = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        fboOk = status == GLES20.GL_FRAMEBUFFER_COMPLETE
        return fboOk
    }

    private fun drawStereoLens(w: Int, h: Int, time: Float) {
        // 1. Render each eye into its own 60%-scale offscreen target.
        for (eye in 0..1) {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboIds[0])
            GLES20.glFramebufferTexture2D(
                GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0,
                GLES20.GL_TEXTURE_2D, texIds[eye], 0,
            )
            GLES20.glViewport(0, 0, fboW, fboH)
            GLES20.glClearColor(0.02f, 0.035f, 0.06f, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            beginFrame()
            if (eye == 0) {
                drawColoredQuad(-0.16f, 0f, 0.5f, colorLeftA, colorLeftB, time)
            } else {
                drawColoredQuad(0.16f, 0f, 0.5f, colorRightA, colorRightB, time)
            }
            endFrame()
        }
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)

        // 2. Lens pass: sample both eye textures into the full-size eye viewports.
        GLES20.glViewport(0, 0, w, h)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        beginFrame()
        Matrix.setIdentityM(mvp, 0)
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
        GLES20.glUniform1f(uUseTex, 1f)
        GLES20.glUniform1f(uDistort, 0.22f)
        GLES20.glUniform1f(uTime, time)
        val leftWidth = w / 2
        val rightWidth = w - leftWidth
        for (eye in 0..1) {
            if (eye == 0) {
                GLES20.glViewport(0, 0, leftWidth, h)
            } else {
                GLES20.glViewport(leftWidth, 0, rightWidth, h)
            }
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texIds[eye])
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        GLES20.glUniform1f(uUseTex, 0f)
        endFrame()
    }

    /** Renders the preview scene into an offscreen target and returns it as a bitmap. Call on the GL thread. */
    fun capturePreview(viewW: Int, viewH: Int, timeSeconds: Float): Bitmap? {
        if (program == 0 || viewW <= 0 || viewH <= 0) return null
        val w = viewW.coerceAtMost(1024)
        val h = viewH.coerceAtMost(1024)
        val tex = IntArray(1)
        val fbo = IntArray(1)
        GLES20.glGenTextures(1, tex, 0)
        GLES20.glGenFramebuffers(1, fbo, 0)
        try {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex[0])
            GLES20.glTexImage2D(
                GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0,
                GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null,
            )
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST)
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo[0])
            GLES20.glFramebufferTexture2D(
                GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0,
                GLES20.GL_TEXTURE_2D, tex[0], 0,
            )
            if (GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) != GLES20.GL_FRAMEBUFFER_COMPLETE) {
                return null
            }
            drawMono(w, h, timeSeconds, RenderScene.PREVIEW)
            val buffer = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
            GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buffer)
            buffer.position(0)
            val row = ByteArray(w * 4)
            val pixels = IntArray(w * h)
            for (y in 0 until h) {
                buffer.get(row)
                val base = (h - 1 - y) * w
                for (x in 0 until w) {
                    val i = x * 4
                    val r = row[i].toInt() and 0xFF
                    val g = row[i + 1].toInt() and 0xFF
                    val b = row[i + 2].toInt() and 0xFF
                    pixels[base + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
            return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        } finally {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
            GLES20.glDeleteFramebuffers(1, fbo, 0)
            GLES20.glDeleteTextures(1, tex, 0)
        }
    }

    fun release() {
        if (program != 0) GLES20.glDeleteProgram(program)
        program = 0
        if (bufferIds[0] != 0) GLES20.glDeleteBuffers(1, bufferIds, 0)
        if (texIds[0] != 0) GLES20.glDeleteTextures(2, texIds, 0)
        if (fboIds[0] != 0) GLES20.glDeleteFramebuffers(1, fboIds, 0)
    }
}
