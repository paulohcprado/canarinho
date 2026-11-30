package com.pcestari.flowlocal.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.sin

class EqualizerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF4B4B")
        style = Paint.Style.FILL
    }
    private val rect = RectF()

    private var barCount = 5
    private var prof = floatArrayOf(0.55f, 0.90f, 1.0f, 0.85f, 0.60f)
    private var spd = floatArrayOf(1.1f, 1.6f, 1.35f, 1.8f, 1.2f)
    private var off = floatArrayOf(0f, 1.4f, 2.7f, 4.1f, 5.3f)

    @Volatile var targetAmplitude = 0.1f
    private var smooth = 0.1f
    private var t = 0f

    // Synchronized to Choreographer VSync (60 FPS) via ValueAnimator
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1000L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            t += 0.18f
            val f = if (targetAmplitude > smooth) 0.45f else 0.20f
            smooth += (targetAmplitude - smooth) * f
            invalidate()
        }
    }

    fun setBarCount(count: Int) {
        val safeCount = count.coerceIn(3, 15)
        if (safeCount == barCount) return
        barCount = safeCount
        val center = (safeCount - 1) / 2f
        prof = FloatArray(safeCount) { i ->
            val dist = kotlin.math.abs(i - center) / center.coerceAtLeast(1f)
            (1.0f - dist * 0.48f).coerceIn(0.42f, 1.0f)
        }
        spd = FloatArray(safeCount) { i -> 1.05f + ((i * 37) % 10) * 0.09f }
        off = FloatArray(safeCount) { i -> i * 1.15f }
        invalidate()
    }

    fun setBarColor(color: Int) {
        paint.color = color
        invalidate()
    }

    fun startAnimation() {
        if (!anim.isRunning) anim.start()
    }

    fun stopAnimation() {
        anim.cancel()
        targetAmplitude = 0.08f
        smooth = 0.08f
        invalidate()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        anim.cancel()
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val totalWidthRatio = if (barCount > 5) 0.84f else 0.66f
        val bw = ((w * totalWidthRatio) / (barCount * 1.65f)).coerceAtMost(h * 0.24f)
        val gap = bw * 0.65f
        val sx = (w - (barCount * bw + (barCount - 1) * gap)) / 2f
        val cy = h / 2f

        for (i in 0 until barCount) {
            val wave = if (anim.isRunning) sin(t * spd[i] + off[i]) * 0.35f + 0.65f else 0.25f
            val bh = (h * 0.14f + h * 0.74f * smooth * prof[i] * wave).coerceAtMost(h * 0.88f)
            val l = sx + i * (bw + gap)
            val top = cy - bh / 2f
            rect.set(l, top, l + bw, top + bh)
            c.drawRoundRect(rect, bw / 2f, bw / 2f, paint)
        }
    }
}
