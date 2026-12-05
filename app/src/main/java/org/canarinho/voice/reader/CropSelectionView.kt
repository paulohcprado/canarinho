package org.canarinho.voice.reader

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Interactive golden rectangular crop selector overlaid on top of the frozen screen frame.
 */
class CropSelectionView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val scrimPaint = Paint().apply {
        color = Color.argb(135, 10, 12, 20)
        style = Paint.Style.FILL
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFD54F")
        style = Paint.Style.STROKE
        strokeWidth = 6f
    }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFC107")
        style = Paint.Style.FILL
    }

    private var startX = 0f
    private var startY = 0f
    private val selection = RectF()
    private var hasUserSelection = false

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (!hasUserSelection && w > 0 && h > 0) {
            // Default centered helpful frame so user sees immediately what can be adjusted
            selection.set(w * 0.08f, h * 0.22f, w * 0.92f, h * 0.72f)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x.coerceIn(0f, width.toFloat())
        val y = event.y.coerceIn(0f, height.toFloat())
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                startX = x
                startY = y
                selection.set(x, y, x, y)
                hasUserSelection = true
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                selection.set(min(startX, x), min(startY, y), max(startX, x), max(startY, y))
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (abs(selection.width()) < 48f || abs(selection.height()) < 48f) {
                    // Accidental tiny tap resets to generous default box
                    selection.set(width * 0.08f, height * 0.22f, width * 0.92f, height * 0.72f)
                }
                performClick()
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // Draw dimmed scrim around the selected cutout
        canvas.drawRect(0f, 0f, w, selection.top, scrimPaint)
        canvas.drawRect(0f, selection.bottom, w, h, scrimPaint)
        canvas.drawRect(0f, selection.top, selection.left, selection.bottom, scrimPaint)
        canvas.drawRect(selection.right, selection.top, w, selection.bottom, scrimPaint)

        // Golden frame & corner dots
        canvas.drawRect(selection, borderPaint)
        val r = 11f
        canvas.drawCircle(selection.left, selection.top, r, handlePaint)
        canvas.drawCircle(selection.right, selection.top, r, handlePaint)
        canvas.drawCircle(selection.left, selection.bottom, r, handlePaint)
        canvas.drawCircle(selection.right, selection.bottom, r, handlePaint)
    }

    fun getSelectionRect(): RectF = RectF(selection)
}
