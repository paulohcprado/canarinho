package org.canarinho.voice.reader

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.RectF
import android.os.Bundle
import android.widget.Button
import android.widget.ImageView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.canarinho.voice.R
import org.canarinho.voice.util.AppLocaleManager
import kotlin.math.roundToInt

/**
 * Displays the single in-RAM captured screen frame so the user can drag a golden rectangle
 * over the exact text to read aloud (or tap "Full Screen"). Immediately discards the frame
 * from RAM when done or cancelled.
 */
class RegionSelectActivity : AppCompatActivity() {

    private var handedOffToService = false
    private var appendMode = false

    override fun onCreate(savedInstanceState: Bundle?) {
        AppLocaleManager.applySavedLocale(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_region_select)

        appendMode = intent.getBooleanExtra(ScreenReaderService.EXTRA_APPEND_MODE, false)

        val bitmap = TransientFrameBuffer.peek()
        if (bitmap == null) {
            Toast.makeText(this, getString(R.string.reader_toast_capture_failed), Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val actionBar = findViewById<android.view.View>(R.id.bar_region_actions)
        ViewCompat.setOnApplyWindowInsetsListener(actionBar) { v, insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, 24 + nav.bottom)
            insets
        }

        val img = findViewById<ImageView>(R.id.img_captured_frame)
        val cropView = findViewById<CropSelectionView>(R.id.crop_selection_view)
        img.setImageBitmap(bitmap)

        findViewById<Button>(R.id.btn_region_cancel).setOnClickListener {
            TransientFrameBuffer.clear()
            finish()
        }

        findViewById<Button>(R.id.btn_region_full).setOnClickListener {
            handedOffToService = true
            dispatchOcrToService(cropLeftFrac = 0f, cropRightFrac = 1f)
            finish()
        }

        findViewById<Button>(R.id.btn_region_read_crop).setOnClickListener {
            val cropRect = cropBitmapToViewSelection(bitmap, img, cropView.getSelectionRect())
            if (cropRect != null) {
                val (cropped, leftFrac, rightFrac) = cropRect
                TransientFrameBuffer.store(cropped)
                handedOffToService = true
                dispatchOcrToService(cropLeftFrac = leftFrac, cropRightFrac = rightFrac)
            } else {
                handedOffToService = true
                dispatchOcrToService(cropLeftFrac = 0f, cropRightFrac = 1f)
            }
            finish()
        }
    }

    private fun cropBitmapToViewSelection(
        source: Bitmap,
        imageView: ImageView,
        viewSelection: RectF
    ): Triple<Bitmap, Float, Float>? {
        if (source.isRecycled || imageView.width <= 0 || imageView.height <= 0) return null
        val inverse = Matrix()
        if (!imageView.imageMatrix.invert(inverse)) return null

        val mapped = RectF(viewSelection)
        inverse.mapRect(mapped)

        val left = mapped.left.roundToInt().coerceIn(0, source.width - 1)
        val top = mapped.top.roundToInt().coerceIn(0, source.height - 1)
        val right = mapped.right.roundToInt().coerceIn(left + 1, source.width)
        val bottom = mapped.bottom.roundToInt().coerceIn(top + 1, source.height)
        val w = right - left
        val h = bottom - top
        if (w < 16 || h < 16) return null

        return try {
            val bmp = Bitmap.createBitmap(source, left, top, w, h)
            val leftFrac = (left.toFloat() / source.width.toFloat()).coerceIn(0f, 0.9f)
            val rightFrac = (right.toFloat() / source.width.toFloat()).coerceIn(leftFrac + 0.1f, 1f)
            Triple(bmp, leftFrac, rightFrac)
        } catch (_: Exception) {
            null
        }
    }

    private fun dispatchOcrToService(cropLeftFrac: Float, cropRightFrac: Float) {
        val serviceIntent = Intent(this, ScreenReaderService::class.java).apply {
            action = ScreenReaderService.ACTION_OCR_AND_READ
            putExtra(ScreenReaderService.EXTRA_APPEND_MODE, appendMode)
            putExtra(ScreenReaderService.EXTRA_CROP_LEFT_FRAC, cropLeftFrac)
            putExtra(ScreenReaderService.EXTRA_CROP_RIGHT_FRAC, cropRightFrac)
        }
        ContextCompat.startForegroundService(this, serviceIntent)
    }

    override fun onDestroy() {
        super.onDestroy()
        ScreenReaderService.isSelectingRegion = false
        if (!handedOffToService) {
            TransientFrameBuffer.clear()
        }
    }
}
