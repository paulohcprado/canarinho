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
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

class EqualizerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val idlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4A5068")
        style = Paint.Style.FILL
    }
    private val rect = RectF()

    private var barCount = 7
    private var prof = FloatArray(7)
    private var spd1 = FloatArray(7)
    private var spd2 = FloatArray(7)
    private var off1 = FloatArray(7)
    private var off2 = FloatArray(7)
    private var barLevels = FloatArray(7)

    private var customColor: Int? = null
    private var isListening = false

    @Volatile var targetAmplitude = 0.08f
    private var smoothAmp = 0.08f
    private var t = 0f

    init {
        rebuildProfiles(barCount)
    }

    // Synchronized to Choreographer VSync (60 FPS) via ValueAnimator
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1000L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            t += 0.085f
            val clampedTarget = targetAmplitude.coerceIn(0.05f, 1.0f)
            val alpha = if (clampedTarget > smoothAmp) 0.22f else 0.11f
            smoothAmp += (clampedTarget - smoothAmp) * alpha

            // Gentle continuous breathing floor so user clearly sees it is listening
            val breath = 0.16f + 0.07f * (sin(t * 0.65f) * 0.5f + 0.5f)
            val energy = (breath + smoothAmp * 0.78f).coerceIn(0.14f, 1.0f)

            for (i in 0 until barCount) {
                val w1 = sin(t * spd1[i] + off1[i]) * 0.5f + 0.5f
                val w2 = sin(t * spd2[i] + off2[i]) * 0.5f + 0.5f
                val organicWave = 0.34f + 0.44f * w1 + 0.22f * w2
                val targetLevel = (energy * prof[i] * organicWave).coerceIn(0.08f, 1.0f)
                val barSmooth = if (targetLevel > barLevels[i]) 0.26f else 0.14f
                barLevels[i] += (targetLevel - barLevels[i]) * barSmooth
            }
            invalidate()
        }
    }

    private fun rebuildProfiles(count: Int) {
        val center = (count - 1) / 2f
        prof = FloatArray(count) { i ->
            val normDist = if (center > 0f) abs(i - center) / center else 0f
            // Smooth Gaussian bell envelope for a delicate natural spectrum silhouette
            (exp(-normDist * normDist * 1.45f)).coerceIn(0.28f, 1.0f)
        }
        spd1 = FloatArray(count) { i -> 0.85f + ((i * 29) % 7) * 0.08f }
        spd2 = FloatArray(count) { i -> 1.45f + ((i * 41) % 9) * 0.07f }
        off1 = FloatArray(count) { i -> i * 0.85f }
        off2 = FloatArray(count) { i -> i * 1.65f + 1.2f }
        barLevels = FloatArray(count) { 0.12f }
    }

    fun setBarCount(count: Int) {
        val safeCount = count.coerceIn(5, 17)
        if (safeCount == barCount) return
        barCount = safeCount
        rebuildProfiles(safeCount)
        invalidate()
    }

    fun setBarColor(color: Int) {
        customColor = color
        barPaint.shader = null
        barPaint.color = color
        invalidate()
    }

    fun useDelicateSpectrumGradient() {
        customColor = null
        updateGradient(width.toFloat(), height.toFloat())
        invalidate()
    }

    fun startAnimation() {
        isListening = true
        if (!anim.isRunning) anim.start()
    }

    fun stopAnimation() {
        isListening = false
        anim.cancel()
        targetAmplitude = 0.08f
        smoothAmp = 0.08f
        for (i in barLevels.indices) barLevels[i] = 0.10f
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (customColor == null) {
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

        val density = resources.displayMetrics.density
        val usableW = w * if (barCount > 9) 0.76f else 0.70f
        // Delicate slender capsules with generous spacing
        val maxStroke = if (barCount > 9) 2.6f * density else 2.2f * density
        val bw = ((usableW / (barCount * 2.35f)).coerceAtMost(maxStroke)).coerceAtLeast(1.6f * density)
        val gap = if (barCount > 1) ((usableW - barCount * bw) / (barCount - 1)).coerceAtMost(bw * 2.4f) else 0f
        val totalW = barCount * bw + (barCount - 1) * gap
        val sx = (w - totalW) / 2f
        val cy = h / 2f

        val activePaint = if (isListening) barPaint else idlePaint
        val minBarH = (bw * 1.45f).coerceAtLeast(h * 0.09f)
        val maxBarH = h * 0.68f

        for (i in 0 until barCount) {
            val level = if (isListening) barLevels[i] else 0.04f * prof[i]
            val bh = (minBarH + (maxBarH - minBarH) * level).coerceIn(minBarH, maxBarH)
            if (isListening) {
                activePaint.alpha = (165 + (90 * level).toInt()).coerceIn(165, 255)
            } else {
                activePaint.alpha = 140
            }
            val l = sx + i * (bw + gap)
            val top = cy - bh / 2f
            rect.set(l, top, l + bw, top + bh)
            c.drawRoundRect(rect, bw / 2f, bw / 2f, activePaint)
        }
    }
}
