package org.canarinho.voice.reader

import android.graphics.Bitmap

/**
 * Strictly volatile in-RAM holder for a single captured screen frame during area selection.
 * Privacy by Design: frames are NEVER written to disk and are recycled/cleared immediately
 * after cropping or cancellation.
 */
object TransientFrameBuffer {
    @Volatile
    private var currentBitmap: Bitmap? = null

    @Synchronized
    fun store(bitmap: Bitmap) {
        val prev = currentBitmap
        currentBitmap = bitmap
        if (prev != null && prev !== bitmap && !prev.isRecycled) {
            prev.recycle()
        }
    }

    @Synchronized
    fun peek(): Bitmap? {
        val bmp = currentBitmap
        return if (bmp != null && !bmp.isRecycled) bmp else null
    }

    @Synchronized
    fun clear() {
        val prev = currentBitmap
        currentBitmap = null
        if (prev != null && !prev.isRecycled) {
            prev.recycle()
        }
    }
}
