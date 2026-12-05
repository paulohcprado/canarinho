package org.canarinho.voice.reader

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import org.canarinho.voice.R
import org.canarinho.voice.util.AppLocaleManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs

/**
 * 100% Offline Screen Reader & Read-Aloud Service:
 * - One-frame MediaProjection capture strictly in volatile RAM (respects FLAG_SECURE)
 * - Bundled offline OCR (ML Kit Latin) with automatic slicing for long scrolling screenshots
 * - Continuous queue-based native offline TTS with Play/Pause, speed (1.0x-2.0x), and "+ Next screen"
 */
class ScreenReaderService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var windowManager: WindowManager
    private lateinit var ttsReader: OfflineTtsReader

    private var mediaProjection: MediaProjection? = null
    private var projectionCallback: MediaProjection.Callback? = null

    private var playerView: View? = null
    private var playerParams: WindowManager.LayoutParams? = null
    private var txtStatus: TextView? = null
    private var txtPreview: TextView? = null
    private var btnPlayPause: TextView? = null
    private var btnSpeed: TextView? = null

    private fun loc(): Context = AppLocaleManager.localizedContext(this)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        ttsReader = OfflineTtsReader(this) { state ->
            updatePlayerUi(state)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: return START_NOT_STICKY
        when (action) {
            ACTION_STOP -> {
                releaseMediaProjection()
                ttsReader.stop()
                hidePlayerOverlay()
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_CAPTURE_WITH_PROJECTION -> {
                startForegroundWithType(useMediaProjectionType = true)
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
                val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }
                val appendMode = intent.getBooleanExtra(EXTRA_APPEND_MODE, false)
                if (resultData == null) {
                    Toast.makeText(this, loc().getString(R.string.reader_toast_capture_failed), Toast.LENGTH_SHORT).show()
                    if (!hasActiveReadingSession()) stopSelf()
                    return START_NOT_STICKY
                }
                initProjectionAndCapture(resultCode, resultData, appendMode)
            }

            ACTION_CAPTURE_CONTINUATION -> {
                if (mediaProjection != null) {
                    startForegroundWithType(useMediaProjectionType = true)
                    captureSingleFrame(appendMode = true)
                } else {
                    // Projection expired or Android 14/15 single-use token -> request fresh consent cleanly
                    launchCapturePermission(appendMode = true)
                }
            }

            ACTION_OCR_AND_READ -> {
                startForegroundWithType(useMediaProjectionType = mediaProjection != null)
                val appendMode = intent.getBooleanExtra(EXTRA_APPEND_MODE, false)
                processBufferedBitmap(appendMode)
            }

            ACTION_READ_TEXT -> {
                startForegroundWithType(useMediaProjectionType = false)
                val text = intent.getStringExtra(EXTRA_TEXT).orEmpty().trim()
                if (text.isBlank()) {
                    Toast.makeText(this, loc().getString(R.string.reader_toast_no_text), Toast.LENGTH_SHORT).show()
                    if (!hasActiveReadingSession()) stopSelf()
                } else {
                    showPlayerOverlay()
                    ttsReader.startFresh(text)
                }
            }

            ACTION_READ_IMAGE_URI -> {
                startForegroundWithType(useMediaProjectionType = false)
                val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_IMAGE_URI, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_IMAGE_URI)
                }
                if (uri == null) {
                    Toast.makeText(this, loc().getString(R.string.reader_toast_no_text), Toast.LENGTH_SHORT).show()
                    if (!hasActiveReadingSession()) stopSelf()
                } else {
                    processSharedImageUri(uri)
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun hasActiveReadingSession(): Boolean = ttsReader.getFullText().isNotBlank()

    private fun startForegroundWithType(useMediaProjectionType: Boolean) {
        try {
            val localized = loc()
            val nm = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                localized.getString(R.string.reader_notification_channel),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)

            val stopIntent = Intent(this, ScreenReaderService::class.java).apply {
                action = ACTION_STOP
            }
            val stopPending = PendingIntent.getService(
                this,
                21,
                stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_tile_canarinho)
                .setContentTitle(localized.getString(R.string.reader_notification_title))
                .setContentText(localized.getString(R.string.reader_notification_text))
                .setOngoing(true)
                .setSilent(true)
                .addAction(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    localized.getString(R.string.reader_btn_stop),
                    stopPending
                )
                .build()

            val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                if (useMediaProjectionType) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                } else {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                }
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start ScreenReaderService foreground", e)
        }
    }

    private fun initProjectionAndCapture(resultCode: Int, resultData: Intent, appendMode: Boolean) {
        releaseMediaProjection()
        try {
            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = mpm.getMediaProjection(resultCode, resultData)
            if (projection == null) {
                Toast.makeText(this, loc().getString(R.string.reader_toast_capture_failed), Toast.LENGTH_SHORT).show()
                return
            }
            val cb = object : MediaProjection.Callback() {
                override fun onStop() {
                    mainHandler.post {
                        mediaProjection = null
                        projectionCallback = null
                    }
                }
            }
            projection.registerCallback(cb, mainHandler)
            mediaProjection = projection
            projectionCallback = cb
            captureSingleFrame(appendMode)
        } catch (e: Exception) {
            Log.e(TAG, "MediaProjection setup failed", e)
            Toast.makeText(this, loc().getString(R.string.reader_toast_capture_failed), Toast.LENGTH_SHORT).show()
        }
    }

    private fun captureSingleFrame(appendMode: Boolean) {
        val projection = mediaProjection
        if (projection == null) {
            launchCapturePermission(appendMode)
            return
        }

        serviceScope.launch {
            val wasPlayerVisible = playerView?.visibility == View.VISIBLE
            playerView?.visibility = View.INVISIBLE
            // Brief settle delay so system consent dialog or mini-player disappears before frame capture
            delay(320)

            val captured = withContext(Dispatchers.Default) {
                grabOneBitmapFromProjection(projection)
            }

            if (wasPlayerVisible) {
                playerView?.visibility = View.VISIBLE
            }

            if (captured == null) {
                // On Android 14/15 single-capture policy, second createVirtualDisplay may require fresh consent
                releaseMediaProjection()
                if (appendMode) {
                    launchCapturePermission(appendMode = true)
                } else {
                    Toast.makeText(
                        this@ScreenReaderService,
                        loc().getString(R.string.reader_toast_capture_failed),
                        Toast.LENGTH_SHORT
                    ).show()
                }
                return@launch
            }

            TransientFrameBuffer.store(captured)
            val selectIntent = Intent(this@ScreenReaderService, RegionSelectActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(EXTRA_APPEND_MODE, appendMode)
            }
            startActivity(selectIntent)
        }
    }

    private fun grabOneBitmapFromProjection(projection: MediaProjection): Bitmap? {
        val metrics = resources.displayMetrics
        val width = metrics.widthPixels.coerceAtLeast(1)
        val height = metrics.heightPixels.coerceAtLeast(1)
        val density = metrics.densityDpi

        var imageReader: ImageReader? = null
        var virtualDisplay: VirtualDisplay? = null
        return try {
            imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            virtualDisplay = projection.createVirtualDisplay(
                "CanarinhoOneShotCapture",
                width,
                height,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader.surface,
                null,
                mainHandler
            )

            // Poll briefly for the first rendered frame (max ~1.2s)
            var frameBitmap: Bitmap? = null
            for (attempt in 0 until 24) {
                val image = imageReader.acquireLatestImage()
                if (image != null) {
                    try {
                        val plane = image.planes[0]
                        val buffer = plane.buffer
                        val pixelStride = plane.pixelStride
                        val rowStride = plane.rowStride
                        val rowPadding = rowStride - pixelStride * width
                        val rawBmp = Bitmap.createBitmap(
                            width + rowPadding / pixelStride,
                            height,
                            Bitmap.Config.ARGB_8888
                        )
                        rawBmp.copyPixelsFromBuffer(buffer)
                        frameBitmap = if (rawBmp.width > width) {
                            val trimmed = Bitmap.createBitmap(rawBmp, 0, 0, width, height)
                            rawBmp.recycle()
                            trimmed
                        } else {
                            rawBmp
                        }
                    } finally {
                        image.close()
                    }
                    break
                }
                Thread.sleep(50)
            }
            frameBitmap
        } catch (e: Exception) {
            Log.e(TAG, "grabOneBitmapFromProjection error", e)
            null
        } finally {
            try {
                virtualDisplay?.release()
            } catch (_: Exception) {
            }
            try {
                imageReader?.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun processBufferedBitmap(appendMode: Boolean) {
        val bitmap = TransientFrameBuffer.peek()
        if (bitmap == null) {
            Toast.makeText(this, loc().getString(R.string.reader_toast_no_text), Toast.LENGTH_SHORT).show()
            return
        }

        showPlayerOverlay()
        txtStatus?.text = loc().getString(R.string.reader_status_extracting)

        serviceScope.launch {
            val extracted = try {
                ScreenOcrEngine.recognizeBitmap(bitmap)
            } catch (e: Exception) {
                Log.e(TAG, "Offline OCR failed", e)
                ""
            } finally {
                // Privacy by Design: wipe volatile screenshot from RAM immediately after OCR
                TransientFrameBuffer.clear()
            }

            if (extracted.isBlank()) {
                Toast.makeText(this@ScreenReaderService, loc().getString(R.string.reader_toast_no_text), Toast.LENGTH_SHORT).show()
                if (!hasActiveReadingSession()) {
                    hidePlayerOverlay()
                    stopSelf()
                }
                return@launch
            }

            if (appendMode && hasActiveReadingSession()) {
                val added = ttsReader.appendContinuation(extracted)
                val msgRes = if (added) R.string.reader_toast_continuation_added else R.string.reader_toast_continuation_duplicate
                Toast.makeText(this@ScreenReaderService, loc().getString(msgRes), Toast.LENGTH_SHORT).show()
            } else {
                ttsReader.startFresh(extracted)
            }
        }
    }

    private fun processSharedImageUri(uri: Uri) {
        showPlayerOverlay()
        txtStatus?.text = loc().getString(R.string.reader_status_extracting)

        serviceScope.launch {
            val extracted = try {
                ScreenOcrEngine.recognizeImageUri(this@ScreenReaderService, uri)
            } catch (e: Exception) {
                Log.e(TAG, "Shared image OCR failed", e)
                ""
            }

            if (extracted.isBlank()) {
                Toast.makeText(this@ScreenReaderService, loc().getString(R.string.reader_toast_no_text), Toast.LENGTH_SHORT).show()
                if (!hasActiveReadingSession()) {
                    hidePlayerOverlay()
                    stopSelf()
                }
                return@launch
            }
            ttsReader.startFresh(extracted)
        }
    }

    private fun launchCapturePermission(appendMode: Boolean) {
        val intent = Intent(this, ScreenCapturePermissionActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(EXTRA_APPEND_MODE, appendMode)
        }
        startActivity(intent)
    }

    private fun showPlayerOverlay() {
        if (playerView != null) {
            playerView?.visibility = View.VISIBLE
            return
        }
        if (!Settings.canDrawOverlays(this)) return

        val localized = loc()
        try {
            val view = LayoutInflater.from(localized).inflate(R.layout.overlay_reader_player, null)
            txtStatus = view.findViewById(R.id.txt_reader_status)
            txtPreview = view.findViewById(R.id.txt_reader_preview)
            btnPlayPause = view.findViewById(R.id.btn_reader_play_pause)
            btnSpeed = view.findViewById(R.id.btn_reader_speed)

            btnPlayPause?.setOnClickListener { ttsReader.togglePlayPause() }
            btnSpeed?.setOnClickListener { ttsReader.cycleSpeed() }
            view.findViewById<View>(R.id.btn_reader_next_screen).setOnClickListener {
                val nextIntent = Intent(this, ScreenReaderService::class.java).apply {
                    action = ACTION_CAPTURE_CONTINUATION
                }
                startService(nextIntent)
            }
            view.findViewById<View>(R.id.btn_reader_copy).setOnClickListener {
                val text = ttsReader.getFullText()
                if (text.isNotBlank()) {
                    val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cb.setPrimaryClip(ClipData.newPlainText("Canarinho Reader", text))
                    Toast.makeText(this, loc().getString(R.string.toast_copied_clipboard), Toast.LENGTH_SHORT).show()
                }
            }
            view.findViewById<View>(R.id.btn_reader_close).setOnClickListener {
                releaseMediaProjection()
                ttsReader.stop()
                hidePlayerOverlay()
                stopSelf()
            }

            val topMarginPx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                64f,
                resources.displayMetrics
            ).toInt()

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                x = 0
                y = topMarginPx
            }

            enableVerticalDrag(view, params)
            windowManager.addView(view, params)
            playerView = view
            playerParams = params
        } catch (e: Exception) {
            Log.e(TAG, "Failed to show reader player overlay", e)
        }
    }

    private fun enableVerticalDrag(view: View, params: WindowManager.LayoutParams) {
        var initY = 0
        var touchY = 0f
        var dragging = false
        view.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initY = params.y
                    touchY = event.rawY
                    dragging = false
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = event.rawY - touchY
                    if (!dragging && abs(dy) > 16f) dragging = true
                    if (dragging) {
                        params.y = (initY + dy.toInt()).coerceAtLeast(24)
                        try {
                            windowManager.updateViewLayout(v, params)
                        } catch (_: Exception) {
                        }
                        true
                    } else {
                        false
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (dragging) {
                        v.performClick()
                        true
                    } else {
                        false
                    }
                }
                else -> false
            }
        }
    }

    private fun updatePlayerUi(state: OfflineTtsReader.State) {
        val localized = loc()
        val shownIndex = (state.currentIndex + 1).coerceAtMost(state.totalChunks.coerceAtLeast(1))
        val statusText = when {
            state.totalChunks == 0 -> localized.getString(R.string.reader_status_reading_default)
            state.isPlaying -> localized.getString(R.string.reader_status_playing, shownIndex, state.totalChunks)
            state.isPaused -> localized.getString(R.string.reader_status_paused, shownIndex, state.totalChunks)
            else -> localized.getString(R.string.reader_status_finished, state.totalChunks)
        }
        txtStatus?.text = statusText
        txtPreview?.text = state.currentPreview
        btnPlayPause?.text = localized.getString(
            if (state.isPlaying) R.string.reader_btn_pause else R.string.reader_btn_play
        )
        btnSpeed?.text = String.format(Locale.US, "%.2gx", state.speed)
    }

    private fun hidePlayerOverlay() {
        playerView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
            playerView = null
            playerParams = null
        }
    }

    private fun releaseMediaProjection() {
        try {
            projectionCallback?.let { mediaProjection?.unregisterCallback(it) }
        } catch (_: Exception) {
        }
        try {
            mediaProjection?.stop()
        } catch (_: Exception) {
        }
        mediaProjection = null
        projectionCallback = null
    }

    override fun onDestroy() {
        super.onDestroy()
        TransientFrameBuffer.clear()
        releaseMediaProjection()
        hidePlayerOverlay()
        ttsReader.release()
        serviceScope.cancel()
    }

    companion object {
        private const val TAG = "ScreenReaderService"
        private const val CHANNEL_ID = "canarinho_reader_channel"
        private const val NOTIFICATION_ID = 1102

        const val ACTION_CAPTURE_WITH_PROJECTION = "org.canarinho.voice.READER_CAPTURE_PROJECTION"
        const val ACTION_CAPTURE_CONTINUATION = "org.canarinho.voice.READER_CAPTURE_CONTINUATION"
        const val ACTION_OCR_AND_READ = "org.canarinho.voice.READER_OCR_AND_READ"
        const val ACTION_READ_TEXT = "org.canarinho.voice.READER_READ_TEXT"
        const val ACTION_READ_IMAGE_URI = "org.canarinho.voice.READER_READ_IMAGE_URI"
        const val ACTION_STOP = "org.canarinho.voice.READER_STOP"

        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
        const val EXTRA_APPEND_MODE = "extra_append_mode"
        const val EXTRA_TEXT = "extra_text"
        const val EXTRA_IMAGE_URI = "extra_image_uri"
    }
}
