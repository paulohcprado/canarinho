package org.canarinho.voice.reader

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import org.canarinho.voice.R
import org.canarinho.voice.util.AppLocaleManager

/**
 * Receives system-wide:
 * 1) Selected text via Android's PROCESS_TEXT menu ("Read with Canarinho")
 * 2) Shared plain text via ACTION_SEND
 * 3) Shared screenshots & Android native scrolling screenshots (image MIME types) via ACTION_SEND
 */
class ReadAloudReceiverActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        AppLocaleManager.applySavedLocale(this)
        super.onCreate(savedInstanceState)

        when (intent?.action) {
            Intent.ACTION_PROCESS_TEXT -> {
                val selected = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()?.trim()
                dispatchText(selected)
            }
            Intent.ACTION_SEND -> {
                val mime = intent.type.orEmpty()
                if (mime.startsWith("image/")) {
                    val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(Intent.EXTRA_STREAM)
                    }
                    dispatchImage(uri)
                } else {
                    val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
                    dispatchText(sharedText)
                }
            }
        }
        finish()
    }

    private fun dispatchText(text: String?) {
        if (text.isNullOrBlank()) {
            Toast.makeText(this, getString(R.string.reader_toast_no_text), Toast.LENGTH_SHORT).show()
            return
        }
        val serviceIntent = Intent(this, ScreenReaderService::class.java).apply {
            action = ScreenReaderService.ACTION_READ_TEXT
            putExtra(ScreenReaderService.EXTRA_TEXT, text)
        }
        ContextCompat.startForegroundService(this, serviceIntent)
    }

    private fun dispatchImage(uri: Uri?) {
        if (uri == null) {
            Toast.makeText(this, getString(R.string.reader_toast_no_text), Toast.LENGTH_SHORT).show()
            return
        }
        val serviceIntent = Intent(this, ScreenReaderService::class.java).apply {
            action = ScreenReaderService.ACTION_READ_IMAGE_URI
            putExtra(ScreenReaderService.EXTRA_IMAGE_URI, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            // Forward URI grant to our own service cleanly
            clipData = android.content.ClipData.newRawUri("image", uri)
        }
        ContextCompat.startForegroundService(this, serviceIntent)
    }
}
