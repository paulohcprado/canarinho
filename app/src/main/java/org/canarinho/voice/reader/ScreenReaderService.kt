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
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 100% Offline Screen Reader & Read-Aloud Service:
 * - Continuously drains ImageReader frames on a lightweight HandlerThread so BufferQueue
 *   NEVER stalls on stale frames when the user scrolls to a new screen.
 * - Keeps MediaProjection alive only during an active reading session (zero repeat prompts)
 *   and releases it immediately when closed (Privacy by Design).
 * - Supports both manual "+ Next screen" (direct fresh capture without repetitive crop popup)
 *   and optional "Auto: ON" scroll-follow mode (detects scroll stop, masks mini-player,
 *   runs offline OCR in RAM, deduplicates overlap, and queues new paragraphs automatically —
 *   all with ZERO AccessibilityService).
 */
class ScreenReaderService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var windowManager: WindowManager
    private lateinit var ttsReader: OfflineTtsReader

    private var mediaProjection: MediaProjection? = null
    private var projectionCallback: MediaProjection.Callback? = null
    private var persistentImageReader: ImageReader? = null
    private var persistentVirtualDisplay: VirtualDisplay? = null
    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null
    private var captureWidth = 0
    private var captureHeight = 0

    private val captureLock = Any()
    private var pendingCaptureDeferred: CompletableDeferred<Bitmap?>? = null
    @Volatile private var captureReadyAfterMs: Long = 0L
    @Volatile private var isManualCapturing: Boolean = false
    @Volatile private var isOcrBusy: Boolean = false
    @Volatile private var isUserPaused: Boolean = false
    @Volatile private var autoFollowScroll: Boolean = true
    @Volatile private var lastAutoOcrCompletedMs: Long = 0L
    @Volatile private var lastOverlayNudgeMs: Long = 0L
    @Volatile private var savedCropLeftFrac: Float = 0f
    @Volatile private var savedCropRightFrac: Float = 1f
    private var lastAutoFingerprint: IntArray? = null
    private var nudgeToggleBit = false

    private var playerView: View? = null
    private var playerParams: WindowManager.LayoutParams? = null
    private var txtStatus: TextView? = null
    private var txtPreview: TextView? = null
    private var btnPlayPause: TextView? = null
    private var btnSpeed: TextView? = null
    private var btnVoice: TextView? = null
    private var btnAuto: TextView? = null

    private val autoScrollTriggerRunnable = Runnable {
        if (autoFollowScroll &&
            mediaProjection != null &&
            hasActiveReadingSession() &&
            !isUserPaused &&
            !isOcrBusy &&
            !isManualCapturing &&
            !isSelectingRegion
        ) {
            captureContinuationDirect(isAutoTrigger = true)
        }
    }

    private fun loc(): Context = AppLocaleManager.localizedContext(this)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        ttsReader = OfflineTtsReader(this) { state ->
            isUserPaused = state.isPaused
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
                val appendMode = intent.getBooleanExtra(EXTRA_APPEND_MODE, true)
                if (mediaProjection != null && persistentVirtualDisplay != null && persistentImageReader != null) {
                    startForegroundWithType(useMediaProjectionType = true)
                    if (appendMode && hasActiveReadingSession()) {
                        captureContinuationDirect(isAutoTrigger = false)
                    } else {
                        captureForRegionSelection(appendMode = appendMode)
                    }
                } else {
                    launchCapturePermission(appendMode = appendMode)
                }
            }

            ACTION_OCR_AND_READ -> {
                startForegroundWithType(useMediaProjectionType = mediaProjection != null)
                val appendMode = intent.getBooleanExtra(EXTRA_APPEND_MODE, false)
                savedCropLeftFrac = intent.getFloatExtra(EXTRA_CROP_LEFT_FRAC, 0f).coerceIn(0f, 0.9f)
                savedCropRightFrac = intent.getFloatExtra(EXTRA_CROP_RIGHT_FRAC, 1f).coerceIn(savedCropLeftFrac + 0.1f, 1f)
                processBufferedBitmap(appendMode)
            }

            ACTION_READ_TEXT -> {
                startForegroundWithType(useMediaProjectionType = mediaProjection != null)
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
                startForegroundWithType(useMediaProjectionType = mediaProjection != null)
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
                        releaseMediaProjectionInternal(stopProjection = false)
                    }
                }
            }
            projection.registerCallback(cb, mainHandler)

            val metrics = resources.displayMetrics
            captureWidth = metrics.widthPixels.coerceAtLeast(1)
            captureHeight = metrics.heightPixels.coerceAtLeast(1)
            val density = metrics.densityDpi

            val thread = HandlerThread("CanarinhoFrameDrain").apply { start() }
            val handler = Handler(thread.looper)
            val reader = ImageReader.newInstance(captureWidth, captureHeight, PixelFormat.RGBA_8888, 4)
            reader.setOnImageAvailableListener({ r -> onNewFrameAvailable(r) }, handler)

            val vDisplay = projection.createVirtualDisplay(
                "CanarinhoReaderDisplay",
                captureWidth,
                captureHeight,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                handler
            )

            mediaProjection = projection
            projectionCallback = cb
            captureThread = thread
            captureHandler = handler
            persistentImageReader = reader
            persistentVirtualDisplay = vDisplay
            hasActiveProjection = true
            autoFollowScroll = true
            lastAutoFingerprint = null
            refreshAutoButtonUi()

            if (appendMode && hasActiveReadingSession()) {
                captureContinuationDirect(isAutoTrigger = false)
            } else {
                captureForRegionSelection(appendMode = appendMode, initialDialogDelayMs = 340L)
            }
        } catch (e: Exception) {
            Log.e(TAG, "MediaProjection setup failed", e)
            releaseMediaProjection()
            Toast.makeText(this, loc().getString(R.string.reader_toast_capture_failed), Toast.LENGTH_SHORT).show()
        }
    }

    private fun onNewFrameAvailable(reader: ImageReader) {
        val image = try {
            reader.acquireLatestImage()
        } catch (_: Exception) {
            null
        } ?: return

        try {
            val now = SystemClock.elapsedRealtime()
            val targetDeferred: CompletableDeferred<Bitmap?>? = synchronized(captureLock) {
                if (pendingCaptureDeferred != null && now >= captureReadyAfterMs) {
                    val d = pendingCaptureDeferred
                    pendingCaptureDeferred = null
                    d
                } else {
                    null
                }
            }

            if (targetDeferred != null) {
                val bmp = try {
                    imageToBitmap(image, captureWidth, captureHeight)
                } catch (e: Exception) {
                    Log.e(TAG, "imageToBitmap failed", e)
                    null
                }
                targetDeferred.complete(bmp)
                return
            }

            // Detect real user scroll activity while reading so Auto-Follow can trigger once scroll stops
            if (autoFollowScroll &&
                hasActiveReadingSession() &&
                !isUserPaused &&
                !isOcrBusy &&
                !isManualCapturing &&
                !isSelectingRegion &&
                (now - lastOverlayNudgeMs) > 600L &&
                (now - lastAutoOcrCompletedMs) > 1300L
            ) {
                mainHandler.removeCallbacks(autoScrollTriggerRunnable)
                mainHandler.postDelayed(autoScrollTriggerRunnable, AUTO_SCROLL_SETTLE_MS)
            }
        } finally {
            try {
                image.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun captureForRegionSelection(appendMode: Boolean, initialDialogDelayMs: Long = 160L) {
        if (mediaProjection == null || persistentVirtualDisplay == null || persistentImageReader == null) {
            launchCapturePermission(appendMode)
            return
        }
        if (isManualCapturing) return

        serviceScope.launch {
            isManualCapturing = true
            try {
                val captured = grabGuaranteedFreshBitmap(
                    hidePlayer = true,
                    waitBeforeCaptureMs = initialDialogDelayMs
                )
                if (captured == null) {
                    releaseMediaProjection()
                    launchCapturePermission(appendMode = appendMode)
                    return@launch
                }

                lastAutoFingerprint = computeFrameFingerprint(captured)
                TransientFrameBuffer.store(captured)
                isSelectingRegion = true
                val selectIntent = Intent(this@ScreenReaderService, RegionSelectActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    putExtra(EXTRA_APPEND_MODE, appendMode)
                }
                startActivity(selectIntent)
            } finally {
                isManualCapturing = false
            }
        }
    }

    private fun captureContinuationDirect(isAutoTrigger: Boolean) {
        if (mediaProjection == null || persistentVirtualDisplay == null || persistentImageReader == null) {
            if (!isAutoTrigger) launchCapturePermission(appendMode = true)
            return
        }
        if (isManualCapturing || isOcrBusy || isSelectingRegion) return

        serviceScope.launch {
            isManualCapturing = true
            isOcrBusy = true
            try {
                // Manual "+ Next screen" briefly hides the mini-player for a crisp clean frame;
                // Auto-follow masks the mini-player in RAM for 0% flicker.
                val rawFrame = grabGuaranteedFreshBitmap(
                    hidePlayer = !isAutoTrigger,
                    waitBeforeCaptureMs = if (isAutoTrigger) 60L else 180L
                )
                if (rawFrame == null) {
                    if (!isAutoTrigger) {
                        releaseMediaProjection()
                        launchCapturePermission(appendMode = true)
                    }
                    return@launch
                }

                val processedBmp = withContext(Dispatchers.Default) {
                    prepareContinuationBitmap(rawFrame, maskPlayerRect = isAutoTrigger)
                }
                if (processedBmp !== rawFrame) {
                    rawFrame.recycle()
                }

                val newFp = withContext(Dispatchers.Default) {
                    computeFrameFingerprint(processedBmp)
                }
                if (isAutoTrigger && lastAutoFingerprint != null && !hasSignificantVisualChange(lastAutoFingerprint!!, newFp)) {
                    processedBmp.recycle()
                    return@launch
                }

                val extracted = try {
                    ScreenOcrEngine.recognizeBitmap(processedBmp)
                } catch (e: Exception) {
                    Log.e(TAG, "Continuation OCR failed", e)
                    ""
                } finally {
                    processedBmp.recycle()
                }

                lastAutoFingerprint = newFp
                lastAutoOcrCompletedMs = SystemClock.elapsedRealtime()

                if (extracted.isBlank()) {
                    if (!isAutoTrigger) {
                        Toast.makeText(this@ScreenReaderService, loc().getString(R.string.reader_toast_no_text), Toast.LENGTH_SHORT).show()
                    }
                    return@launch
                }

                val added = ttsReader.appendContinuation(extracted)
                if (added) {
                    Toast.makeText(
                        this@ScreenReaderService,
                        loc().getString(R.string.reader_toast_continuation_added),
                        Toast.LENGTH_SHORT
                    ).show()
                } else if (!isAutoTrigger) {
                    Toast.makeText(
                        this@ScreenReaderService,
                        loc().getString(R.string.reader_toast_continuation_duplicate),
                        Toast.LENGTH_LONG
                    ).show()
                }
            } finally {
                isOcrBusy = false
                isManualCapturing = false
            }
        }
    }

    private suspend fun grabGuaranteedFreshBitmap(
        hidePlayer: Boolean,
        waitBeforeCaptureMs: Long
    ): Bitmap? {
        val wasPlayerVisible = playerView?.visibility == View.VISIBLE
        if (hidePlayer && wasPlayerVisible) {
            playerView?.visibility = View.INVISIBLE
        }

        val deferred = CompletableDeferred<Bitmap?>()
        synchronized(captureLock) {
            pendingCaptureDeferred?.cancel()
            pendingCaptureDeferred = deferred
            captureReadyAfterMs = SystemClock.elapsedRealtime() + waitBeforeCaptureMs
        }

        // Force SurfaceFlinger to composite a fresh live frame even if the underlying app is 100% static
        delay(waitBeforeCaptureMs)
        if (!deferred.isCompleted) {
            nudgeSurfaceFlingerForFrame()
        }

        var result = withTimeoutOrNull(700L) { deferred.await() }
        if (result == null && !deferred.isCompleted) {
            nudgeSurfaceFlingerForFrame(forceTempPixelView = true)
            result = withTimeoutOrNull(600L) { deferred.await() }
        }

        synchronized(captureLock) {
            if (pendingCaptureDeferred === deferred) {
                pendingCaptureDeferred = null
            }
        }

        if (hidePlayer && wasPlayerVisible) {
            playerView?.visibility = View.VISIBLE
        }
        return result
    }

    private fun nudgeSurfaceFlingerForFrame(forceTempPixelView: Boolean = false) {
        lastOverlayNudgeMs = SystemClock.elapsedRealtime()
        val pView = playerView
        val pParams = playerParams
        if (!forceTempPixelView && pView != null && pParams != null && pView.visibility == View.VISIBLE) {
            nudgeToggleBit = !nudgeToggleBit
            pParams.x = if (nudgeToggleBit) 1 else 0
            try {
                windowManager.updateViewLayout(pView, pParams)
            } catch (_: Exception) {
            }
            return
        }

        // Fallback: attach and remove an invisible 1x1 overlay pixel to force a display composite
        if (!Settings.canDrawOverlays(this)) return
        try {
            val dot = View(this)
            val lp = WindowManager.LayoutParams(
                1,
                1,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                alpha = 0.01f
            }
            windowManager.addView(dot, lp)
            mainHandler.postDelayed({
                try {
                    windowManager.removeView(dot)
                } catch (_: Exception) {
                }
            }, 90L)
        } catch (_: Exception) {
        }
    }

    private fun prepareContinuationBitmap(source: Bitmap, maskPlayerRect: Boolean): Bitmap {
        val w = source.width
        val h = source.height
        val mutable = if (source.isMutable) source else source.copy(Bitmap.Config.ARGB_8888, true)

        if (maskPlayerRect) {
            val pv = playerView
            if (pv != null && pv.visibility == View.VISIBLE && pv.width > 0 && pv.height > 0) {
                val loc = IntArray(2)
                pv.getLocationOnScreen(loc)
                val pad = 12f
                val paint = Paint().apply {
                    color = Color.BLACK
                    style = Paint.Style.FILL
                }
                Canvas(mutable).drawRect(
                    (loc[0] - pad).coerceAtLeast(0f),
                    (loc[1] - pad).coerceAtLeast(0f),
                    (loc[0] + pv.width + pad).coerceAtMost(w.toFloat()),
                    (loc[1] + pv.height + pad).coerceAtMost(h.toFloat()),
                    paint
                )
            }
        }

        // Crop out top status bar (~5%) and bottom system navigation bar (~6%) and respect saved horizontal area
        val left = (w * savedCropLeftFrac).roundToInt().coerceIn(0, w - 1)
        val right = (w * savedCropRightFrac).roundToInt().coerceIn(left + 16, w)
        val top = (h * 0.05f).roundToInt().coerceIn(0, h - 1)
        val bottom = (h * 0.93f).roundToInt().coerceIn(top + 16, h)
        val cw = right - left
        val ch = bottom - top
        if (cw < 32 || ch < 32) return mutable

        return try {
            val cropped = Bitmap.createBitmap(mutable, left, top, cw, ch)
            if (mutable !== source) mutable.recycle()
            cropped
        } catch (_: Exception) {
            mutable
        }
    }

    private fun imageToBitmap(image: android.media.Image, width: Int, height: Int): Bitmap {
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
        return if (rawBmp.width > width) {
            val trimmed = Bitmap.createBitmap(rawBmp, 0, 0, width, height)
            rawBmp.recycle()
            trimmed
        } else {
            rawBmp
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
            isOcrBusy = true
            val extracted = try {
                ScreenOcrEngine.recognizeBitmap(bitmap)
            } catch (e: Exception) {
                Log.e(TAG, "Offline OCR failed", e)
                ""
            } finally {
                TransientFrameBuffer.clear()
                isOcrBusy = false
            }

            lastAutoOcrCompletedMs = SystemClock.elapsedRealtime()

            if (extracted.isBlank()) {
                Toast.makeText(this@ScreenReaderService, loc().getString(R.string.reader_toast_no_text), Toast.LENGTH_SHORT).show()
                if (!hasActiveReadingSession()) {
                    hidePlayerOverlay()
                    releaseMediaProjection()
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
            isOcrBusy = true
            val extracted = try {
                ScreenOcrEngine.recognizeImageUri(this@ScreenReaderService, uri)
            } catch (e: Exception) {
                Log.e(TAG, "Shared image OCR failed", e)
                ""
            } finally {
                isOcrBusy = false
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

    private fun refreshAutoButtonUi() {
        val btn = btnAuto ?: return
        if (mediaProjection == null) {
            btn.visibility = View.GONE
            return
        }
        val localized = loc()
        btn.visibility = View.VISIBLE
        btn.text = localized.getString(
            if (autoFollowScroll) R.string.reader_btn_auto_on else R.string.reader_btn_auto_off
        )
        btn.setBackgroundResource(
            if (autoFollowScroll) R.drawable.bg_ime_chip_active else R.drawable.bg_ime_action_btn
        )
    }

    private fun showPlayerOverlay() {
        if (playerView != null) {
            playerView?.visibility = View.VISIBLE
            refreshAutoButtonUi()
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
            btnVoice = view.findViewById(R.id.btn_reader_voice)
            btnAuto = view.findViewById(R.id.btn_reader_auto)

            btnPlayPause?.setOnClickListener { ttsReader.togglePlayPause() }
            btnSpeed?.setOnClickListener { ttsReader.cycleSpeed() }
            btnVoice?.setOnClickListener {
                val (idx, total) = ttsReader.cycleVoice()
                if (total > 1) {
                    Toast.makeText(
                        this,
                        loc().getString(R.string.reader_toast_voice_switched, idx, total),
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    Toast.makeText(
                        this,
                        loc().getString(R.string.reader_toast_single_voice),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            btnAuto?.setOnClickListener {
                autoFollowScroll = !autoFollowScroll
                if (!autoFollowScroll) {
                    mainHandler.removeCallbacks(autoScrollTriggerRunnable)
                }
                refreshAutoButtonUi()
                Toast.makeText(
                    this,
                    loc().getString(if (autoFollowScroll) R.string.reader_toast_auto_on else R.string.reader_toast_auto_off),
                    Toast.LENGTH_SHORT
                ).show()
            }
            view.findViewById<View>(R.id.btn_reader_next_screen).setOnClickListener {
                val nextIntent = Intent(this, ScreenReaderService::class.java).apply {
                    action = ACTION_CAPTURE_CONTINUATION
                    putExtra(EXTRA_APPEND_MODE, true)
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
            refreshAutoButtonUi()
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
        if (state.voiceCount > 0) {
            btnVoice?.text = localized.getString(R.string.reader_btn_voice_num, state.voiceIndex)
        }
        refreshAutoButtonUi()
    }

    private fun hidePlayerOverlay() {
        playerView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
            playerView = null
            playerParams = null
            btnAuto = null
        }
    }

    private fun releaseMediaProjection() {
        releaseMediaProjectionInternal(stopProjection = true)
    }

    private fun releaseMediaProjectionInternal(stopProjection: Boolean) {
        hasActiveProjection = false
        mainHandler.removeCallbacks(autoScrollTriggerRunnable)
        synchronized(captureLock) {
            pendingCaptureDeferred?.complete(null)
            pendingCaptureDeferred = null
        }

        try {
            persistentImageReader?.setOnImageAvailableListener(null, null)
        } catch (_: Exception) {
        }
        try {
            persistentVirtualDisplay?.release()
        } catch (_: Exception) {
        }
        persistentVirtualDisplay = null

        try {
            persistentImageReader?.close()
        } catch (_: Exception) {
        }
        persistentImageReader = null

        try {
            captureThread?.quitSafely()
        } catch (_: Exception) {
        }
        captureThread = null
        captureHandler = null

        try {
            projectionCallback?.let { mediaProjection?.unregisterCallback(it) }
        } catch (_: Exception) {
        }
        if (stopProjection) {
            try {
                mediaProjection?.stop()
            } catch (_: Exception) {
            }
        }
        mediaProjection = null
        projectionCallback = null
        lastAutoFingerprint = null
        refreshAutoButtonUi()
    }

    override fun onDestroy() {
        super.onDestroy()
        isSelectingRegion = false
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
        private const val AUTO_SCROLL_SETTLE_MS = 850L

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
        const val EXTRA_CROP_LEFT_FRAC = "extra_crop_left_frac"
        const val EXTRA_CROP_RIGHT_FRAC = "extra_crop_right_frac"

        @Volatile
        var hasActiveProjection: Boolean = false
            private set

        @Volatile
        var isSelectingRegion: Boolean = false

        internal fun computeFrameFingerprint(bitmap: Bitmap): IntArray {
            val grid = 8
            val out = IntArray(grid * grid)
            val w = bitmap.width.coerceAtLeast(1)
            val h = bitmap.height.coerceAtLeast(1)
            var idx = 0
            for (gy in 0 until grid) {
                val py = ((gy + 0.5f) / grid * h).toInt().coerceIn(0, h - 1)
                for (gx in 0 until grid) {
                    val px = ((gx + 0.5f) / grid * w).toInt().coerceIn(0, w - 1)
                    val pixel = bitmap.getPixel(px, py)
                    val r = (pixel shr 16) and 0xFF
                    val g = (pixel shr 8) and 0xFF
                    val b = pixel and 0xFF
                    out[idx++] = (r * 30 + g * 59 + b * 11) / 100
                }
            }
            return out
        }

        internal fun hasSignificantVisualChange(prev: IntArray, next: IntArray): Boolean {
            if (prev.size != next.size || prev.isEmpty()) return true
            var changed = 0
            for (i in prev.indices) {
                if (abs(prev[i] - next[i]) >= 18) changed++
            }
            return (changed.toFloat() / prev.size.toFloat()) >= 0.10f
        }
    }
}
