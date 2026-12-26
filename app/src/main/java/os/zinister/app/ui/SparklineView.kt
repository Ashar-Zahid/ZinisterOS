package os.zinister.app.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.ceil

/** Lightweight live FPS chart. Keeps the last 80 samples in memory. */
class SparklineView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private val samples = ArrayDeque<Float>()
    private val maxSamples = 80
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Palette.GRID
        strokeWidth = context.dp(1).toFloat()
        style = Paint.Style.STROKE
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Palette.ACCENT
        strokeWidth = context.dp(2).toFloat()
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Palette.MUTED
        textSize = context.dp(9).toFloat()
    }

    fun addSample(fps: Float) {
        if (!fps.isFinite() || fps <= 0f) return
        samples.addLast(fps)
        if (samples.size > maxSamples) samples.removeFirst()
        invalidate()
    }

    fun clear() {
        samples.clear()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val top = context.dp(8).toFloat()
        val bottom = h - context.dp(6).toFloat()
        val plotH = bottom - top
        for (i in 0..3) {
            val y = top + plotH * i / 3f
            canvas.drawLine(0f, y, w, y, gridPaint)
        }
        val peak = samples.maxOrNull() ?: 60f
        val ceiling = ceil(maxOf(60f, peak * 1.15f) / 30f) * 30f
        labelPaint.textSize = context.dp(9).toFloat()
        canvas.drawText("${ceiling.toInt()} fps", context.dp(5).toFloat(), top + context.dp(10).toFloat(), labelPaint)
        if (samples.size < 2) return
        val path = Path()
        val fill = Path()
        val step = w / (maxSamples - 1)
        val startX = w - step * (samples.size - 1)
        samples.forEachIndexed { index, value ->
            val x = startX + step * index
            val y = bottom - (value / ceiling).coerceIn(0f, 1f) * plotH
            if (index == 0) {
                path.moveTo(x, y)
                fill.moveTo(x, bottom)
                fill.lineTo(x, y)
            } else {
                path.lineTo(x, y)
                fill.lineTo(x, y)
            }
        }
        fill.lineTo(w, bottom)
        fill.close()
        fillPaint.shader = LinearGradient(
            0f, top, 0f, bottom,
            0x557BD7FF, 0x007BD7FF,
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(fill, fillPaint)
        canvas.drawPath(path, linePaint)
    }
}
