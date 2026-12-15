package org.canarinho.voice.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.service.quicksettings.TileService
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import org.canarinho.voice.R
import org.canarinho.voice.ai.CanarinhoEngineManager
import org.canarinho.voice.audio.PcmAudioRecorder
import org.canarinho.voice.reader.ScreenCapturePermissionActivity
import org.canarinho.voice.reader.ScreenReaderService
import org.canarinho.voice.ui.EqualizerView
import org.canarinho.voice.ui.ProcessingProgressView
import org.canarinho.voice.util.AppLocaleManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

class FloatingPillService : Service() {

    private lateinit var windowManager: WindowManager
    private var overlayView: View? = null
    private var overlayParams: WindowManager.LayoutParams? = null

    private var resultChipView: View? = null
    private var resultChipDismissJob: Job? = null
    private var dismissZoneView: View? = null

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val recorder = PcmAudioRecorder()
    private var isRecording = false
    private var isProcessing = false
    private var eqFeedJob: Job? = null
    private var longPressJob: Job? = null

    private fun loc(): Context = AppLocaleManager.localizedContext(this)

    private val prefsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                CanarinhoEngineManager.ACTION_UPDATE_UI -> {
                    applySavedAppearance()
                    startForegroundSafely()
                }
                CanarinhoEngineManager.ACTION_RELOAD_ENGINE -> loadModel(showToast = true)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        val filter = IntentFilter().apply {
            addAction(CanarinhoEngineManager.ACTION_UPDATE_UI)
            addAction(CanarinhoEngineManager.ACTION_RELOAD_ENGINE)
        }
        ContextCompat.registerReceiver(this, prefsReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean("pill_enabled", false)
                .apply()
            stopSelf()
            return START_NOT_STICKY
        }

        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, loc().getString(R.string.pill_toast_overlay_required), Toast.LENGTH_SHORT).show()
            stopSelf()
            return START_NOT_STICKY
        }

        startForegroundSafely()
        isRunning = true
        getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean("pill_enabled", true)
            .apply()
        notifyStateChanged()

        showOverlay()
        loadModel(showToast = false)

        return START_NOT_STICKY
    }

    private fun startForegroundSafely() {
        try {
            val localized = loc()
            val channelId = NOTIFICATION_CHANNEL_ID
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = getSystemService(NotificationManager::class.java)
                val channel = NotificationChannel(
                    channelId,
                    localized.getString(R.string.pill_notification_channel),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }

            val stopIntent = Intent(this, FloatingPillService::class.java).apply {
                action = ACTION_STOP
            }
            val stopPendingIntent = PendingIntent.getService(
                this,
                0,
                stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification: Notification = NotificationCompat.Builder(this, channelId)
                .setSmallIcon(R.drawable.ic_tile_canarinho)
                .setContentTitle(localized.getString(R.string.pill_notification_title))
                .setContentText(localized.getString(R.string.pill_notification_text))
                .setOngoing(true)
                .setSilent(true)
                .setContentIntent(stopPendingIntent)
                .build()

            val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && hasMic) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
        } catch (e: Exception) {
            Log.e(TAG, "Falha ao iniciar foreground service", e)
        }
    }

    private fun loadModel(showToast: Boolean) {
        serviceScope.launch {
            when (val res = CanarinhoEngineManager.getOrLoad(this@FloatingPillService, forceReload = showToast)) {
                is CanarinhoEngineManager.LoadResult.Ready -> {
                    if (showToast) {
                        Toast.makeText(
                            this@FloatingPillService,
                            loc().getString(
                                R.string.pill_toast_ready,
                                res.modelType.uppercase(),
                                res.languageCode.uppercase()
                            ),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
                is CanarinhoEngineManager.LoadResult.MissingModel -> {
                    Toast.makeText(
                        this@FloatingPillService,
                        loc().getString(R.string.pill_toast_missing_model, res.modelType.uppercase()),
                        Toast.LENGTH_LONG
                    ).show()
                }
                is CanarinhoEngineManager.LoadResult.Error -> {
                    Toast.makeText(
                        this@FloatingPillService,
                        loc().getString(R.string.pill_toast_load_error, res.message),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun applySavedAppearance() {
        val view = overlayView ?: return
        val params = overlayParams ?: return
        val prefs = getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
        val sizeDp = prefs.getInt("pill_size_dp", 56)
        val alphaPct = prefs.getInt("pill_alpha_pct", 90)

        val sizePx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            sizeDp.toFloat(),
            resources.displayMetrics
        ).toInt()
        params.width = sizePx
        params.height = sizePx
        view.alpha = (alphaPct / 100f).coerceIn(0.2f, 1.0f)

        try {
            windowManager.updateViewLayout(view, params)
        } catch (_: Exception) {
        }
    }

    private fun showOverlay() {
        if (overlayView != null) {
            applySavedAppearance()
            return
        }
        try {
            val view = LayoutInflater.from(loc()).inflate(R.layout.overlay_mic_pill, null)
            val prefs = getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
            val sizeDp = prefs.getInt("pill_size_dp", 56)
            val alphaPct = prefs.getInt("pill_alpha_pct", 90)
            val sizePx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                sizeDp.toFloat(),
                resources.displayMetrics
            ).toInt()

            val params = WindowManager.LayoutParams(
                sizePx,
                sizePx,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.CENTER_VERTICAL or Gravity.END
                x = 24
                y = 80
                softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    fitInsetsTypes = 0
                }
            }
            view.alpha = (alphaPct / 100f).coerceIn(0.2f, 1.0f)

            val btnMic = view.findViewById<ImageView>(R.id.btn_mic)
            val eqView = view.findViewById<EqualizerView>(R.id.equalizer_view).apply {
                setBarCount(7)
                useDelicateSpectrumGradient()
            }
            val progress = view.findViewById<ProcessingProgressView>(R.id.progress_processing)

            setupDragClickAndLongPress(
                container = view,
                params = params,
                onClick = { toggleRecording(view, btnMic, eqView, progress) },
                onLongPress = { launchScreenReaderCapture() },
                onDragDismiss = { dismissPillFromDrag() }
            )

            windowManager.addView(view, params)
            overlayView = view
            overlayParams = params
            Log.i(TAG, "Floating pill shown successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to show floating pill", e)
            stopSelf()
        }
    }

    private fun launchScreenReaderCapture() {
        if (isRecording || isProcessing) return
        if (!CanarinhoEngineManager.isScreenReaderEnabled(this)) return
        vibrate(30)
        hideResultChip()
        if (ScreenReaderService.hasActiveProjection) {
            val reuseIntent = Intent(this, ScreenReaderService::class.java).apply {
                action = ScreenReaderService.ACTION_CAPTURE_CONTINUATION
                putExtra(ScreenReaderService.EXTRA_APPEND_MODE, false)
            }
            startService(reuseIntent)
        } else {
            val intent = Intent(this, ScreenCapturePermissionActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        }
    }

    private fun dismissPillFromDrag() {
        if (isRecording || isProcessing) return
        vibrate(35)
        getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean("pill_enabled", false)
            .apply()
        Toast.makeText(
            this,
            loc().getString(R.string.pill_toast_hidden),
            Toast.LENGTH_SHORT
        ).show()
        stopSelf()
    }

    private fun showDismissZone() {
        if (dismissZoneView != null) return
        try {
            val view = LayoutInflater.from(loc()).inflate(R.layout.overlay_dismiss_zone, null)
            val sizePx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                64f,
                resources.displayMetrics
            ).toInt()
            val bottomMarginPx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                56f,
                resources.displayMetrics
            ).toInt()
            val params = WindowManager.LayoutParams(
                sizePx,
                sizePx,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                y = bottomMarginPx
            }
            windowManager.addView(view, params)
            dismissZoneView = view
        } catch (_: Exception) {
        }
    }

    private fun hideDismissZone() {
        dismissZoneView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
            dismissZoneView = null
        }
    }

    private fun isOverDismissZone(rawX: Float, rawY: Float): Boolean {
        val dm = resources.displayMetrics
        val centerX = dm.widthPixels / 2f
        val bottomMarginPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 88f, dm)
        val centerY = dm.heightPixels - bottomMarginPx
        val radiusPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 68f, dm)
        val dx = rawX - centerX
        val dy = rawY - centerY
        return (dx * dx + dy * dy) <= (radiusPx * radiusPx)
    }

    private fun toggleRecording(
        pillRoot: View,
        btnMic: ImageView,
        eqView: EqualizerView,
        progress: ProcessingProgressView
    ) {
        if (isProcessing) return

        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            Toast.makeText(this, loc().getString(R.string.pill_toast_mic_required), Toast.LENGTH_SHORT).show()
            return
        }

        if (!CanarinhoEngineManager.isReady()) {
            Toast.makeText(this, loc().getString(R.string.pill_toast_model_not_loaded), Toast.LENGTH_SHORT).show()
            loadModel(showToast = false)
            return
        }

        vibrate(25)
        if (!isRecording) {
            hideResultChip()
            isRecording = true
            pillRoot.setBackgroundResource(R.drawable.bg_pill_listening)
            btnMic.visibility = View.GONE
            eqView.visibility = View.VISIBLE
            eqView.startAnimation()
            recorder.start(
                scope = serviceScope,
                context = this,
                preferBuiltinMic = CanarinhoEngineManager.isPreferBuiltinMicEnabled(this)
            )

            eqFeedJob?.cancel()
            eqFeedJob = serviceScope.launch {
                while (isRecording) {
                    eqView.updateSpectrum(recorder.spectrumBands)
                    delay(16)
                }
            }
        } else {
            isRecording = false
            isProcessing = true
            eqFeedJob?.cancel()
            eqView.stopAnimation()
            eqView.visibility = View.GONE
            pillRoot.setBackgroundResource(R.drawable.bg_pill)
            progress.visibility = View.VISIBLE
            progress.startProgress()

            serviceScope.launch {
                try {
                    val samples = recorder.stopAndGetFloatSamples()
                    val result = CanarinhoEngineManager.transcribeDetailed(
                        context = this@FloatingPillService,
                        samples = samples,
                        targetPackageName = ""
                    ) { pct ->
                        serviceScope.launch(Dispatchers.Main) {
                            progress.setProgress(pct)
                        }
                    }
                    if (result.text.isNotBlank()) {
                        progress.setProgress(100)
                        delay(180)
                    }
                    handleTranscribedText(result.text, result.modelUsed)
                } catch (e: Exception) {
                    Toast.makeText(
                        this@FloatingPillService,
                        loc().getString(R.string.pill_toast_transcribe_error, e.message ?: ""),
                        Toast.LENGTH_SHORT
                    ).show()
                } finally {
                    isProcessing = false
                    progress.stopProgress()
                    progress.visibility = View.GONE
                    btnMic.visibility = View.VISIBLE
                }
            }
        }
    }

    private fun handleTranscribedText(text: String, modelUsed: String) {
        if (text.isBlank()) {
            Toast.makeText(this, loc().getString(R.string.pill_toast_no_speech), Toast.LENGTH_SHORT).show()
            return
        }
        copyOnlyToClipboard(text)
        getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(CanarinhoEngineManager.KEY_LAST_TRANSCRIPT, text)
            .putString(CanarinhoEngineManager.KEY_LAST_MODEL_USED, modelUsed)
            .apply()
        try {
            sendBroadcast(
                Intent(CanarinhoEngineManager.ACTION_LAST_TRANSCRIPT_UPDATED).setPackage(packageName)
            )
        } catch (_: Exception) {
        }
        vibrate(25)
        showResultChip(text, modelUsed)
    }

    private fun copyOnlyToClipboard(text: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Canarinho", text))
    }

    private fun shareText(text: String) {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(sendIntent, loc().getString(R.string.chooser_send_transcript)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(chooser)
    }

    private fun showResultChip(text: String, modelUsed: String) {
        hideResultChip()
        val localized = loc()
        try {
            val chip = LayoutInflater.from(localized).inflate(R.layout.overlay_transcript_chip, null)
            val badge = if (modelUsed.isNotBlank()) " • ${modelUsed.uppercase()}" else ""
            chip.findViewById<TextView>(R.id.txt_chip_title).text =
                localized.getString(R.string.chip_title_copied, badge)
            chip.findViewById<TextView>(R.id.txt_chip_preview).text = text

            chip.findViewById<View>(R.id.btn_chip_close).setOnClickListener {
                hideResultChip()
            }
            chip.findViewById<View>(R.id.btn_chip_copy).setOnClickListener {
                copyOnlyToClipboard(text)
                vibrate(18)
                Toast.makeText(this, localized.getString(R.string.chip_toast_copied_again), Toast.LENGTH_SHORT).show()
                hideResultChip()
            }
            chip.findViewById<View>(R.id.btn_chip_send).setOnClickListener {
                hideResultChip()
                shareText(text)
            }

            val marginTopPx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                84f,
                resources.displayMetrics
            ).toInt()

            val chipParams = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = marginTopPx
                softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    fitInsetsTypes = 0
                }
            }

            windowManager.addView(chip, chipParams)
            resultChipView = chip

            resultChipDismissJob = serviceScope.launch {
                delay(6500)
                hideResultChip()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to display transcript chip", e)
            val preview = if (text.length > 48) text.take(48) + "…" else text
            Toast.makeText(this, localized.getString(R.string.chip_toast_copied_preview, preview), Toast.LENGTH_SHORT).show()
        }
    }

    private fun hideResultChip() {
        resultChipDismissJob?.cancel()
        resultChipDismissJob = null
        resultChipView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
            resultChipView = null
        }
    }

    private fun setupDragClickAndLongPress(
        container: View,
        params: WindowManager.LayoutParams,
        onClick: () -> Unit,
        onLongPress: () -> Unit,
        onDragDismiss: () -> Unit
    ) {
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var isDragging = false
        var longPressTriggered = false
        var hoveringDismiss = false

        val listener = View.OnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    isDragging = false
                    longPressTriggered = false
                    hoveringDismiss = false

                    longPressJob?.cancel()
                    val screenReaderEnabled = CanarinhoEngineManager.isScreenReaderEnabled(this)
                    longPressJob = serviceScope.launch {
                        if (screenReaderEnabled) {
                            delay(650)
                            if (!isDragging) {
                                longPressTriggered = true
                                onLongPress()
                            }
                        } else {
                            delay(300)
                            if (!isDragging && !isRecording && !isProcessing) {
                                vibrate(18)
                                showDismissZone()
                            }
                        }
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - initialTouchX
                    val dy = event.rawY - initialTouchY
                    if (!isDragging && (abs(dx) > 14f || abs(dy) > 14f)) {
                        isDragging = true
                        longPressJob?.cancel()
                        if (!isRecording && !isProcessing) {
                            showDismissZone()
                        }
                    }
                    if (isDragging && !longPressTriggered) {
                        params.x = initialX - dx.toInt()
                        params.y = initialY + dy.toInt()
                        try {
                            windowManager.updateViewLayout(container, params)
                        } catch (_: Exception) {
                        }
                        if (!isRecording && !isProcessing) {
                            val nowHover = isOverDismissZone(event.rawX, event.rawY)
                            if (nowHover != hoveringDismiss) {
                                hoveringDismiss = nowHover
                                dismissZoneView?.setBackgroundResource(
                                    if (nowHover) R.drawable.bg_dismiss_zone_active else R.drawable.bg_dismiss_zone
                                )
                                if (nowHover) vibrate(15)
                            }
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    longPressJob?.cancel()
                    hideDismissZone()
                    if (event.action == MotionEvent.ACTION_UP && isDragging && hoveringDismiss) {
                        onDragDismiss()
                    } else if (event.action == MotionEvent.ACTION_UP && !isDragging && !longPressTriggered) {
                        onClick()
                    }
                    true
                }
                else -> false
            }
        }
        container.setOnTouchListener(listener)
    }

    private fun vibrate(ms: Long) {
        try {
            @Suppress("DEPRECATION")
            val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
            }
        } catch (_: Exception) {
        }
    }

    private fun hideOverlay() {
        longPressJob?.cancel()
        eqFeedJob?.cancel()
        hideResultChip()
        hideDismissZone()
        overlayView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
            overlayView = null
        }
    }

    private fun notifyStateChanged() {
        try {
            TileService.requestListeningState(
                this,
                ComponentName(this, CanarinhoTileService::class.java)
            )
        } catch (_: Exception) {
        }
        try {
            sendBroadcast(Intent(CanarinhoEngineManager.ACTION_PILL_STATE_CHANGED).setPackage(packageName))
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        notifyStateChanged()
        try {
            unregisterReceiver(prefsReceiver)
        } catch (_: Exception) {
        }
        recorder.forceStop()
        hideOverlay()
        serviceScope.cancel()
    }

    companion object {
        private const val TAG = "FloatingPillService"
        private const val NOTIFICATION_CHANNEL_ID = "canarinho_pill_channel"
        private const val NOTIFICATION_ID = 1101
        const val ACTION_STOP = "org.canarinho.voice.STOP_PILL"

        @Volatile
        var isRunning: Boolean = false
            private set
    }
}
