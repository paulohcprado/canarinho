package org.canarinho.voice.reader

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import org.canarinho.voice.R
import org.canarinho.voice.util.AppLocaleManager

/**
 * Translucent trampoline that requests one-time Android system MediaProjection consent.
 * On Android 14+, defaults directly to capturing the entire display so the user approves
 * once per reading session instead of navigating single-app menus.
 * Respects FLAG_SECURE automatically (banking apps / sensitive password screens remain protected).
 */
class ScreenCapturePermissionActivity : AppCompatActivity() {

    private var appendMode = false

    private val captureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val serviceIntent = Intent(this, ScreenReaderService::class.java).apply {
                action = ScreenReaderService.ACTION_CAPTURE_WITH_PROJECTION
                putExtra(ScreenReaderService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(ScreenReaderService.EXTRA_RESULT_DATA, result.data)
                putExtra(ScreenReaderService.EXTRA_APPEND_MODE, appendMode)
            }
            ContextCompat.startForegroundService(this, serviceIntent)
        } else {
            Toast.makeText(this, getString(R.string.reader_toast_permission_denied), Toast.LENGTH_SHORT).show()
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppLocaleManager.applySavedLocale(this)
        super.onCreate(savedInstanceState)
        appendMode = intent.getBooleanExtra(ScreenReaderService.EXTRA_APPEND_MODE, false)

        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val captureIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        } else {
            mpm.createScreenCaptureIntent()
        }
        captureLauncher.launch(captureIntent)
    }
}
