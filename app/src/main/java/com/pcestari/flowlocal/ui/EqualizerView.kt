package com.pcestari.flowlocal.ui
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.sin
class EqualizerView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FF4B4B"); style = Paint.Style.FILL }
    private val rect = RectF()
    private val prof = floatArrayOf(0.55f, 0.90f, 1.0f, 0.85f, 0.60f)
    private val spd = floatArrayOf(1.1f, 1.6f, 1.35f, 1.8f, 1.2f)
    private val off = floatArrayOf(0f, 1.4f, 2.7f, 4.1f, 5.3f)
    @Volatile var targetAmplitude = 0.1f
    private var smooth = 0.1f
    private var t = 0f
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1000L; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
        addUpdateListener {
            t += 0.18f
            val f = if (targetAmplitude > smooth) 0.45f else 0.20f
            smooth += (targetAmplitude - smooth) * f
            invalidate()
        }
    }
    fun startAnimation() { if (!anim.isRunning) anim.start() }
    fun stopAnimation() { anim.cancel(); targetAmplitude = 0.1f; smooth = 0.1f }
    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val bw = (w * 0.66f) / (5 * 1.65f); val gap = bw * 0.65f
        val sx = (w - (5 * bw + 4 * gap)) / 2f; val cy = h / 2f
        for (i in 0 until 5) {
            val wave = sin(t * spd[i] + off[i]) * 0.35f + 0.65f
            val bh = (h * 0.14f + h * 0.74f * smooth * prof[i] * wave).coerceAtMost(h * 0.88f)
            val l = sx + i * (bw + gap); val top = cy - bh / 2f
            rect.set(l, top, l + bw, top + bh)
            c.drawRoundRect(rect, bw / 2f, bw / 2f, paint)
        }
    }
}
