package com.pcestari.flowlocal.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator

class EqualizerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFD54F")
        style = Paint.Style.FILL
    }
    private val idlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4A5068")
        style = Paint.Style.FILL
    }
    private val rect = RectF()

    private var barCount = 7
    private var targetLevels = FloatArray(7)
    private var smoothLevels = FloatArray(7)

    private var customColor: Int? = null
    private var isListening = false

    @Volatile var targetAmplitude = 0f

    // Synchronized to Choreographer VSync (60 FPS) — strictly follows real microphone bands
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1000L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            var changed = false
            for (i in 0 until barCount) {
                val target = targetLevels[i]
                val current = smoothLevels[i]
                val rate = if (target > current) 0.48f else 0.20f
                val next = current + (target - current) * rate
                smoothLevels[i] = if (next < 0.005f && target == 0f) 0f else next
                if (smoothLevels[i] != current) changed = true
            }
            if (changed || isListening) {
                invalidate()
            }
        }
    }

    fun setBarCount(count: Int) {
        val safeCount = count.coerceIn(5, 17)
        if (safeCount == barCount) return
        barCount = safeCount
        targetLevels = FloatArray(safeCount)
        smoothLevels = FloatArray(safeCount)
        invalidate()
    }

    fun updateSpectrum(bands: FloatArray) {
        if (bands.isEmpty()) return
        val n = bands.size
        for (i in 0 until barCount) {
            val pos = if (barCount > 1) i.toFloat() * (n - 1) / (barCount - 1) else 0f
            val lo = pos.toInt().coerceIn(0, n - 1)
            val hi = (lo + 1).coerceIn(0, n - 1)
            val frac = pos - lo
            val value = bands[lo] * (1f - frac) + bands[hi] * frac
            targetLevels[i] = value.coerceIn(0f, 1f)
        }
    }

    fun setBarColor(color: Int) {
        customColor = color
        barPaint.shader = null
        barPaint.color = color
        invalidate()
    }

    fun useDelicateSpectrumGradient() {
        customColor = null
        if (width > 0 && height > 0) {
            updateGradient(width.toFloat(), height.toFloat())
        }
        invalidate()
    }

    fun startAnimation() {
        isListening = true
        if (!anim.isRunning) anim.start()
        invalidate()
    }

    fun stopAnimation() {
        isListening = false
        anim.cancel()
        targetAmplitude = 0f
        for (i in targetLevels.indices) {
            targetLevels[i] = 0f
            smoothLevels[i] = 0f
        }
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (customColor == null && w > 0 && h > 0) {
            updateGradient(w.toFloat(), h.toFloat())
        }
    }

    private fun updateGradient(w: Float, h: Float) {
        if (w <= 0f || h <= 0f) return
        barPaint.shader = LinearGradient(
            0f, 0f, w, 0f,
            intArrayOf(
                Color.parseColor("#FF9E80"),
                Color.parseColor("#FFD54F"),
                Color.parseColor("#FFE082"),
                Color.parseColor("#FFD54F"),
                Color.parseColor("#FF9E80")
            ),
            floatArrayOf(0f, 0.28f, 0.5f, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )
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

        if (customColor == null && barPaint.shader == null) {
            updateGradient(w, h)
        }

        val density = resources.displayMetrics.density
        val usableW = w * if (barCount > 9) 0.78f else 0.72f
        val maxStroke = if (barCount > 9) 2.5f * density else 2.3f * density
        val bw = ((usableW / (barCount * 2.25f)).coerceAtMost(maxStroke)).coerceAtLeast(1.7f * density)
        val gap = if (barCount > 1) ((usableW - barCount * bw) / (barCount - 1)).coerceAtMost(bw * 2.3f) else 0f
        val totalW = barCount * bw + (barCount - 1) * gap
        val sx = (w - totalW) / 2f
        val cy = h / 2f

        val activePaint = if (isListening) barPaint else idlePaint
        val restBarH = bw * 1.6f
        val maxBarH = h * 0.80f

        for (i in 0 until barCount) {
            val level = if (isListening) smoothLevels[i] else 0f
            val bh = (restBarH + (maxBarH - restBarH) * level).coerceIn(restBarH, maxBarH)
            if (isListening) {
                activePaint.alpha = (185 + (70 * level).toInt()).coerceIn(185, 255)
            } else {
                activePaint.alpha = 115
            }
            val l = sx + i * (bw + gap)
            val top = cy - bh / 2f
            rect.set(l, top, l + bw, top + bh)
            c.drawRoundRect(rect, bw / 2f, bw / 2f, activePaint)
        }
    }
}
