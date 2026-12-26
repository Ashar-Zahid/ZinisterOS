package os.zinister.engine.gl

import android.content.Context
import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.util.AttributeSet
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import os.zinister.spatial.metrics.FrameStats
import os.zinister.spatial.metrics.FrameStatsWindow
import kotlin.math.max

/**
 * SurfaceView plus render thread for the Diagnostics Lab.
 *
 * The view always renders a live preview scene. [runVrSuite] runs three timed scenes:
 * mono quad, split stereo viewports, and stereo with 60% per-eye offscreen targets
 * plus a lens pass. Frame timing is measured on the render thread.
 */
class DiagGlView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : SurfaceView(context, attrs), SurfaceHolder.Callback {

    data class GlInfo(
        val glVersion: String,
        val glslVersion: String,
        val renderer: String,
        val vendor: String,
        val eglVendor: String,
        val eglVersion: String,
        val maxTextureSize: Int,
        val extensions: List<String>,
        val contextVersion: Int,
    )

    data class SceneResult(
        val scene: String,
        val frames: Int,
        val fps: Double,
        val avgMs: Double,
        val p95Ms: Double,
        val maxMs: Double,
        val delayedFrames: Int,
        val delayedPercent: Double,
        val viewport: String,
    )

    interface Listener {
        fun onGlInfo(info: GlInfo)
        fun onLiveStats(stats: FrameStats, sceneName: String)
        fun onVrSuiteFinished(results: List<SceneResult>, eyeNote: String, error: String?)
        fun onGlError(message: String)
        fun onScreenshot(bitmap: Bitmap?)
    }

    var listener: Listener? = null

    /** Frame time above which a frame counts as delayed. The app sets this from the real refresh rate. */
    var delayedThresholdMs: Double = 25.0

    @Volatile
    private var renderThread: RenderThread? = null

    init {
        holder.addCallback(this)
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        startRender(holder.surface)
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        renderThread?.post { it.resize(width, height) }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        stopRender()
    }

    override fun onDetachedFromWindow() {
        stopRender()
        super.onDetachedFromWindow()
    }

    fun runVrSuite() {
        val thread = renderThread
        if (thread == null) {
            post { listener?.onVrSuiteFinished(emptyList(), "", "GL surface is not ready yet.") }
            return
        }
        thread.post { it.runSuite() }
    }

    fun captureFrame() {
        val thread = renderThread
        if (thread == null) {
            post { listener?.onScreenshot(null) }
            return
        }
        thread.post { it.capture() }
    }

    private fun startRender(surface: Surface) {
        stopRender()
        val thread = RenderThread(surface)
        renderThread = thread
        thread.start()
        val initialWidth = width
        val initialHeight = height
        thread.post { it.setup(initialWidth, initialHeight) }
    }

    private fun stopRender() {
        val thread = renderThread ?: return
        renderThread = null
        try {
            thread.post { it.shutdown() }
            thread.quitSafely()
            thread.join(800)
        } catch (_: Throwable) {
            // The thread may already be gone. Nothing else to release.
        }
    }

    private inner class RenderThread(private val surface: Surface) : HandlerThread("zinister-gl") {
        private val handler: Handler by lazy { Handler(looper) }

        private var egl: EglCore? = null
        private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
        private var renderer: DiagRenderer? = null
        private var width = 0
        private var height = 0
        private var scene = RenderScene.PREVIEW
        private var testWindow = FrameStatsWindow(4096, delayedThresholdMs)
        private val liveWindow = FrameStatsWindow(150, delayedThresholdMs)
        private var sceneStartNs = 0L
        private var suiteQueue: List<RenderScene> = emptyList()
        private var suiteIndex = 0
        private var suiteResults = ArrayList<SceneResult>()
        private var suiteRunning = false
        private var lastLivePostNs = 0L
        private var stopped = false
        private var choreographer: Choreographer? = null
        private var frameCallback: Choreographer.FrameCallback? = null
        private var startTimeNs = 0L

        fun post(block: (RenderThread) -> Unit) {
            handler.post { block(this) }
        }

        private fun postOnUi(block: () -> Unit) {
            this@DiagGlView.post(block)
        }

        fun resize(w: Int, h: Int) {
            width = w
            height = h
        }

        fun setup(initialWidth: Int, initialHeight: Int) {
            if (stopped) return
            if (initialWidth > 0 && initialHeight > 0) {
                width = initialWidth
                height = initialHeight
            }
            try {
                val core = EglCore()
                if (!core.initialize()) {
                    fail("EGL initialize failed")
                    return
                }
                val win = core.createWindowSurface(surface)
                if (win == null) {
                    core.release()
                    fail("EGL window surface creation failed")
                    return
                }
                egl = core
                eglSurface = win
                core.makeCurrent(win)
                val r = DiagRenderer()
                val error = r.init()
                if (error != null) {
                    fail("Renderer init failed: $error")
                    return
                }
                renderer = r
                startTimeNs = System.nanoTime()
                val maxTexture = IntArray(1)
                GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, maxTexture, 0)
                val info = GlInfo(
                    glVersion = GLES20.glGetString(GLES20.GL_VERSION) ?: "unknown",
                    glslVersion = GLES20.glGetString(GLES20.GL_SHADING_LANGUAGE_VERSION) ?: "unknown",
                    renderer = GLES20.glGetString(GLES20.GL_RENDERER) ?: "unknown",
                    vendor = GLES20.glGetString(GLES20.GL_VENDOR) ?: "unknown",
                    eglVendor = core.queryString(EGL14.EGL_VENDOR),
                    eglVersion = core.queryString(EGL14.EGL_VERSION),
                    maxTextureSize = maxTexture[0],
                    extensions = (GLES20.glGetString(GLES20.GL_EXTENSIONS) ?: "")
                        .split(Regex("\\s+"))
                        .filter { it.isNotBlank() },
                    contextVersion = core.clientVersion,
                )
                postOnUi { listener?.onGlInfo(info) }
                val choreographerInstance = Choreographer.getInstance()
                choreographer = choreographerInstance
                val callback = object : Choreographer.FrameCallback {
                    override fun doFrame(frameTimeNanos: Long) {
                        if (stopped) return
                        onFrame(frameTimeNanos)
                        choreographerInstance.postFrameCallback(this)
                    }
                }
                frameCallback = callback
                choreographerInstance.postFrameCallback(callback)
            } catch (t: Throwable) {
                fail("GL setup error: ${t.javaClass.simpleName}: ${t.message}")
            }
        }

        private fun onFrame(frameTimeNanos: Long) {
            val r = renderer ?: return
            val w = width
            val h = height
            if (w <= 0 || h <= 0) return
            val now = System.nanoTime()
            val sceneToDraw = scene
            liveWindow.addFrame(frameTimeNanos)
            if (suiteRunning) testWindow.addFrame(frameTimeNanos)
            val timeSeconds = (now - startTimeNs) / 1_000_000_000f
            try {
                r.draw(sceneToDraw, w, h, timeSeconds)
                egl?.swapBuffers(eglSurface)
            } catch (t: Throwable) {
                fail("Draw error: ${t.javaClass.simpleName}: ${t.message}")
                return
            }
            if (suiteRunning && now - sceneStartNs >= sceneDurationNs()) {
                finishCurrentScene(now)
            }
            if (now - lastLivePostNs >= 250_000_000L) {
                lastLivePostNs = now
                val stats = liveWindow.snapshot()
                postOnUi { listener?.onLiveStats(stats, scene.title) }
            }
        }

        fun runSuite() {
            if (renderer == null) {
                postOnUi { listener?.onVrSuiteFinished(emptyList(), "", "GL surface is not ready yet.") }
                return
            }
            suiteResults = ArrayList()
            suiteIndex = 0
            suiteQueue = listOf(RenderScene.MONO_QUAD, RenderScene.STEREO_SPLIT, RenderScene.STEREO_LENS)
            suiteRunning = true
            startScene(suiteQueue[0], System.nanoTime())
        }

        private fun startScene(next: RenderScene, now: Long) {
            scene = next
            testWindow = FrameStatsWindow(4096, delayedThresholdMs)
            sceneStartNs = now
        }

        private fun finishCurrentScene(now: Long) {
            val stats = testWindow.snapshot()
            suiteResults.add(
                SceneResult(
                    scene = scene.title,
                    frames = stats.frames,
                    fps = stats.fps,
                    avgMs = stats.avgMs,
                    p95Ms = stats.p95Ms,
                    maxMs = stats.maxMs,
                    delayedFrames = stats.delayedFrames,
                    delayedPercent = stats.delayedPercent,
                    viewport = viewportText(scene, width, height),
                )
            )
            suiteIndex++
            if (suiteIndex < suiteQueue.size) {
                startScene(suiteQueue[suiteIndex], now)
            } else {
                suiteRunning = false
                scene = RenderScene.PREVIEW
                val eyeW = max(64, ((width / 2) * 0.6f).toInt())
                val eyeH = max(64, (height * 0.6f).toInt())
                val fboState = if (renderer?.fboOk == true) {
                    "offscreen targets complete"
                } else {
                    "offscreen targets unavailable; stereo lens scene fell back to split stereo"
                }
                val note = "Per eye ${width / 2}×$height px. 60% targets ${eyeW}×$eyeH px per eye; $fboState."
                val results = suiteResults.toList()
                postOnUi { listener?.onVrSuiteFinished(results, note, null) }
            }
        }

        private fun viewportText(scene: RenderScene, w: Int, h: Int): String = when (scene) {
            RenderScene.MONO_QUAD -> "${w}×$h full window"
            RenderScene.STEREO_SPLIT -> "${w / 2}×$h per eye (two independent viewports)"
            RenderScene.STEREO_LENS -> {
                val eyeW = max(64, ((w / 2) * 0.6f).toInt())
                val eyeH = max(64, (h * 0.6f).toInt())
                "${w / 2}×$h per eye from ${eyeW}×$eyeH targets (60%) + lens pass"
            }
            RenderScene.PREVIEW -> "${w}×$h preview"
        }

        fun capture() {
            val r = renderer
            if (r == null || width <= 0 || height <= 0) {
                postOnUi { listener?.onScreenshot(null) }
                return
            }
            val bitmap = try {
                r.capturePreview(width, height, (System.nanoTime() - startTimeNs) / 1_000_000_000f)
            } catch (_: Throwable) {
                null
            }
            postOnUi { listener?.onScreenshot(bitmap) }
        }

        fun shutdown() {
            stopped = true
            frameCallback?.let { choreographer?.removeFrameCallback(it) }
            try {
                renderer?.release()
            } catch (_: Throwable) {
                // Context may already be lost.
            }
            renderer = null
            egl?.let { core ->
                core.releaseSurface(eglSurface)
                core.makeNothingCurrent()
                core.release()
            }
            egl = null
            eglSurface = EGL14.EGL_NO_SURFACE
        }

        private fun fail(message: String) {
            val wasRunning = suiteRunning
            suiteRunning = false
            postOnUi {
                listener?.onGlError(message)
                if (wasRunning) listener?.onVrSuiteFinished(emptyList(), "", message)
            }
        }

        private fun sceneDurationNs(): Long = 10_000_000_000L
    }
}
