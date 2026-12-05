package org.canarinho.voice.reader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * 100% On-Device / Offline OCR using bundled Google ML Kit Latin Text Recognition.
 * Supports both cropped screen selections and tall Android native scrolling screenshots
 * (automatically sliced into overlapping vertical strips to preserve crisp text resolution).
 */
object ScreenOcrEngine {

    private const val SLICE_MAX_HEIGHT = 1800
    private const val SLICE_OVERLAP = 220

    suspend fun recognizeBitmap(bitmap: Bitmap): String = withContext(Dispatchers.Default) {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return@withContext ""

        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            if (bitmap.height <= SLICE_MAX_HEIGHT + 400) {
                return@withContext recognizeSingle(recognizer, bitmap)
            }

            // Long scrolling screenshot: slice into overlapping vertical strips so small text stays crisp
            val blocks = ArrayList<String>()
            var y = 0
            while (y < bitmap.height) {
                val sliceHeight = (bitmap.height - y).coerceAtMost(SLICE_MAX_HEIGHT)
                if (sliceHeight < 40) break
                val slice = Bitmap.createBitmap(bitmap, 0, y, bitmap.width, sliceHeight)
                try {
                    val text = recognizeSingle(recognizer, slice)
                    if (text.isNotBlank()) {
                        blocks.add(text)
                    }
                } finally {
                    if (!slice.isRecycled) slice.recycle()
                }
                if (y + sliceHeight >= bitmap.height) break
                y += (SLICE_MAX_HEIGHT - SLICE_OVERLAP).coerceAtLeast(400)
            }
            ScreenTextMerger.mergeSequentialBlocks(blocks)
        } finally {
            try {
                recognizer.close()
            } catch (_: Exception) {
            }
        }
    }

    suspend fun recognizeImageUri(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        }
        // Only downsample width if extremely wide (> 2200px), preserving tall scrolling height for slicing
        var sampleSize = 1
        while (opts.outWidth / sampleSize > 2200) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: return@withContext ""

        try {
            recognizeBitmap(bitmap)
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    private suspend fun recognizeSingle(
        recognizer: com.google.mlkit.vision.text.TextRecognizer,
        bitmap: Bitmap
    ): String = suspendCancellableCoroutine { cont ->
        val image = InputImage.fromBitmap(bitmap, 0)
        recognizer.process(image)
            .addOnSuccessListener { visionText ->
                if (!cont.isActive) return@addOnSuccessListener
                // Sort blocks top-to-bottom so multi-paragraph layouts read in natural reading order
                val ordered = visionText.textBlocks
                    .sortedWith(compareBy({ it.boundingBox?.top ?: 0 }, { it.boundingBox?.left ?: 0 }))
                    .joinToString("\n") { it.text.trim() }
                    .trim()
                cont.resume(ordered)
            }
            .addOnFailureListener { err ->
                if (cont.isActive) cont.resumeWithException(err)
            }
    }
}
