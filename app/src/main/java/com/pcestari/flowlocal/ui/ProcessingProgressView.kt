package com.pcestari.flowlocal.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.min
import kotlin.math.roundToInt

class ProcessingProgressView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#34384E")
        style = Paint.Style.STROKE
    }

    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFD54F")
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    private val arcRect = RectF()
    private var targetProgress = 0f
    private var displayProgress = 0f

    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1000L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            val diff = targetProgress - displayProgress
            if (kotlin.math.abs(diff) > 0.15f) {
                displayProgress += diff * 0.28f
                invalidate()
            } else if (displayProgress != targetProgress) {
                displayProgress = targetProgress
                invalidate()
            }
        }
    }

    fun startProgress() {
        targetProgress = 1f
        displayProgress = 0f
        if (!animator.isRunning) animator.start()
        invalidate()
    }

    fun setProgress(percent: Int) {
        val clamped = percent.coerceIn(0, 100).toFloat()
        if (clamped >= targetProgress || clamped == 0f) {
            targetProgress = clamped
        }
        if (!animator.isRunning && visibility == VISIBLE) {
            animator.start()
        }
        invalidate()
    }

    fun stopProgress() {
        animator.cancel()
        targetProgress = 0f
        displayProgress = 0f
        invalidate()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        animator.cancel()
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val size = min(w, h)
        val stroke = (size * 0.085f).coerceIn(2.2f * resources.displayMetrics.density, 4.2f * resources.displayMetrics.density)
        trackPaint.strokeWidth = stroke
        arcPaint.strokeWidth = stroke

        val pad = stroke / 2f + size * 0.10f
        val cx = w / 2f
        val cy = h / 2f
        val radius = (size / 2f) - pad
        if (radius <= 0f) return

        arcRect.set(cx - radius, cy - radius, cx + radius, cy + radius)
        c.drawOval(arcRect, trackPaint)

        val sweep = (displayProgress / 100f).coerceIn(0f, 1f) * 360f
        if (sweep > 0f) {
            c.drawArc(arcRect, -90f, sweep, false, arcPaint)
        }

        val pctInt = displayProgress.roundToInt().coerceIn(0, 100)
        val label = "$pctInt%"
        textPaint.textSize = (size * 0.25f).coerceIn(9.5f * resources.displayMetrics.scaledDensity, 16f * resources.displayMetrics.scaledDensity)
        val fm = textPaint.fontMetrics
        val textY = cy - (fm.ascent + fm.descent) / 2f
        c.drawText(label, cx, textY, textPaint)
    }
}
