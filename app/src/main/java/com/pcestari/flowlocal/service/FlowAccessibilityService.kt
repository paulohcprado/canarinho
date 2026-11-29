package com.pcestari.flowlocal.service

import android.accessibilityservice.AccessibilityService
import android.content.*
import android.graphics.PixelFormat
import android.os.Build
import android.os.Process
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import android.util.TypedValue
import android.view.*
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.Toast
import com.pcestari.flowlocal.R
import com.pcestari.flowlocal.ai.TextRefinerEngine
import com.pcestari.flowlocal.ai.WhisperEngine
import com.pcestari.flowlocal.audio.PcmAudioRecorder
import com.pcestari.flowlocal.ui.EqualizerView
import com.pcestari.flowlocal.util.HardwareProfiler
import kotlinx.coroutines.*
import java.io.File

class FlowAccessibilityService : AccessibilityService() {
    private lateinit var windowManager: WindowManager
    private var overlayView: View? = null
    private var overlayParams: WindowManager.LayoutParams? = null
    private var activeInputNode: AccessibilityNodeInfo? = null
    private var currentPackageName: String = ""
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val recorder = PcmAudioRecorder()
    @Volatile private var whisperEngine: WhisperEngine? = null
    private var refinerEngine: TextRefinerEngine? = null
    private var isRecording = false
    private var eqFeedJob: Job? = null

    private val prefsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                "com.pcestari.flowlocal.UPDATE_UI" -> applySavedAppearance()
                "com.pcestari.flowlocal.RELOAD_ENGINE" -> loadWhisperModel(showToast = true)
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val filter = IntentFilter().apply {
            addAction("com.pcestari.flowlocal.UPDATE_UI")
            addAction("com.pcestari.flowlocal.RELOAD_ENGINE")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(prefsReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(prefsReceiver, filter)
        }

        loadWhisperModel(showToast = true)
    }

    private fun resolveModelDirectory(modelType: String): String? {
        val candidates = if (modelType == "small") {
            listOf(
                "/sdcard/Canarinho/models/small",
                "/sdcard/FlowLocal/models/small"
            )
        } else {
            listOf(
                "/sdcard/Canarinho/models/turbo",
                "/sdcard/FlowLocal/models/whisper"
            )
        }
        return candidates.firstOrNull { dir ->
            File("$dir/encoder.int8.onnx").exists() &&
            File("$dir/decoder.int8.onnx").exists() &&
            File("$dir/tokens.txt").exists()
        }
    }

    private fun loadWhisperModel(showToast: Boolean) {
        serviceScope.launch(Dispatchers.IO) {
            val prefs = getSharedPreferences("flow_prefs", Context.MODE_PRIVATE)
            val hw = HardwareProfiler.analyze(this@FlowAccessibilityService)
            val modelType = prefs.getString("model_type", hw.recommendedModel) ?: "turbo"
            val langCode = prefs.getString("language_code", "pt") ?: "pt"

            val dir = resolveModelDirectory(modelType)
            if (dir != null) {
                try {
                    val engine = WhisperEngine(
                        modelDir = dir,
                        numThreads = hw.optimalThreads,
                        languageCode = langCode
                    )
                    whisperEngine = engine
                    if (refinerEngine == null) {
                        refinerEngine = TextRefinerEngine(this@FlowAccessibilityService, "/sdcard/Canarinho/models/llm.bin")
                    }
                    if (showToast) {
                        withContext(Dispatchers.Main) {
                            Toast.makeText(
                                this@FlowAccessibilityService,
                                "Canarinho pronto (${modelType.uppercase()} • ${langCode.uppercase()} • ${hw.optimalThreads} threads)",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                } catch (e: Exception) {
                    Log.e("CanarinhoService", "Erro ao iniciar modelo", e)
                }
            } else if (showToast) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        this@FlowAccessibilityService,
                        "Abra o app Canarinho para baixar o modelo ${modelType.uppercase()}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: ""
        if (pkg.isNotEmpty() && pkg != packageName) currentPackageName = pkg
        if (pkg.contains("inputmethod") || pkg.contains("honeyboard") || pkg.contains("gboard")) return

        val focusedNode = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        val sourceNode = event.source
        val editableTarget = when {
            focusedNode != null && focusedNode.isEditable -> focusedNode
            sourceNode != null && sourceNode.isEditable -> sourceNode
            else -> null
        }

        if (editableTarget != null) {
            activeInputNode = editableTarget
            showOverlay()
        } else if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && !isRecording) {
            hideOverlay()
        }
    }

    private fun vibrate() {
        val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(35, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    private fun applySavedAppearance() {
        val view = overlayView ?: return
        val params = overlayParams ?: return
        val prefs = getSharedPreferences("flow_prefs", Context.MODE_PRIVATE)
        val sizeDp = prefs.getInt("pill_size_dp", 56)
        val alphaPct = prefs.getInt("pill_alpha_pct", 90)

        val sizePx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, sizeDp.toFloat(), resources.displayMetrics).toInt()
        params.width = sizePx
        params.height = sizePx
        view.alpha = (alphaPct / 100f).coerceIn(0.2f, 1.0f)

        try {
            windowManager.updateViewLayout(view, params)
        } catch (_: Exception) {}
    }

    private fun showOverlay() {
        if (overlayView != null) {
            applySavedAppearance()
            return
        }
        try {
            overlayView = LayoutInflater.from(this).inflate(R.layout.overlay_mic_pill, null)
            val prefs = getSharedPreferences("flow_prefs", Context.MODE_PRIVATE)
            val sizeDp = prefs.getInt("pill_size_dp", 56)
            val alphaPct = prefs.getInt("pill_alpha_pct", 90)
            val sizePx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, sizeDp.toFloat(), resources.displayMetrics).toInt()

            overlayParams = WindowManager.LayoutParams(
                sizePx,
                sizePx,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.CENTER_VERTICAL or Gravity.END
                x = 24
                y = 80
            }
            overlayView!!.alpha = (alphaPct / 100f).coerceIn(0.2f, 1.0f)

            val btnMic = overlayView!!.findViewById<ImageButton>(R.id.btn_mic)
            val eqView = overlayView!!.findViewById<EqualizerView>(R.id.equalizer_view)
            val progress = overlayView!!.findViewById<ProgressBar>(R.id.progress_processing)

            setupDragAndClick(overlayView!!, overlayParams!!) { toggleRecording(btnMic, eqView, progress) }
            windowManager.addView(overlayView, overlayParams)
        } catch (e: Exception) {
            Log.e("CanarinhoService", "Falha overlay", e)
        }
    }

    private fun toggleRecording(btnMic: ImageButton, eqView: EqualizerView, progress: ProgressBar) {
        val whisper = whisperEngine
        if (whisper == null) {
            Toast.makeText(this, "Modelo não carregado. Abra o app Canarinho.", Toast.LENGTH_SHORT).show()
            return
        }
        vibrate()
        if (!isRecording) {
            isRecording = true
            btnMic.visibility = View.GONE
            eqView.visibility = View.VISIBLE
            eqView.startAnimation()
            recorder.start(serviceScope)

            eqFeedJob?.cancel()
            eqFeedJob = serviceScope.launch {
                while (isRecording) {
                    eqView.targetAmplitude = recorder.currentAmplitude
                    delay(16)
                }
            }
        } else {
            isRecording = false
            eqFeedJob?.cancel()
            eqView.stopAnimation()
            eqView.visibility = View.GONE
            progress.visibility = View.VISIBLE

            serviceScope.launch {
                val finalText = withContext(Dispatchers.Default) {
                    Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
                    try {
                        val samples = recorder.stopAndGetFloatSamples()
                        val rawText = whisper.transcribe(samples)
                        refinerEngine?.refine(rawText, currentPackageName) ?: rawText
                    } finally {
                        Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT)
                    }
                }
                injectTextIntoFocusedNode(finalText)
                progress.visibility = View.GONE
                btnMic.visibility = View.VISIBLE
            }
        }
    }

    private fun injectTextIntoFocusedNode(text: String) {
        if (text.isBlank()) return
        val node = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: activeInputNode ?: return
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val previousClip = clipboard.primaryClip
        val existingText = node.text?.toString() ?: ""
        val prefix = if (existingText.isNotEmpty() && !existingText.endsWith(" ") && !existingText.endsWith("\n")) " " else ""
        clipboard.setPrimaryClip(ClipData.newPlainText("Canarinho", prefix + text))
        node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        serviceScope.launch {
            delay(300)
            if (previousClip != null) clipboard.setPrimaryClip(previousClip)
        }
    }

    private fun setupDragAndClick(container: View, params: WindowManager.LayoutParams, onClick: () -> Unit) {
        var initialX = 0; var initialY = 0; var initialTouchX = 0f; var initialTouchY = 0f
        val listener = View.OnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> { initialX = params.x; initialY = params.y; initialTouchX = event.rawX; initialTouchY = event.rawY; true }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initialX - (event.rawX - initialTouchX).toInt()
                    params.y = initialY + (event.rawY - initialTouchY).toInt()
                    windowManager.updateViewLayout(container, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (Math.abs(event.rawX - initialTouchX) <= 14 && Math.abs(event.rawY - initialTouchY) <= 14) onClick()
                    true
                }
                else -> false
            }
        }
        container.setOnTouchListener(listener)
        container.findViewById<View>(R.id.btn_mic).setOnTouchListener(listener)
        container.findViewById<View>(R.id.equalizer_view).setOnTouchListener(listener)
    }

    private fun hideOverlay() {
        eqFeedJob?.cancel()
        overlayView?.let { try { windowManager.removeView(it) } catch (_: Exception) {}; overlayView = null }
    }

    override fun onInterrupt() = hideOverlay()
    override fun onDestroy() {
        super.onDestroy()
        try { unregisterReceiver(prefsReceiver) } catch (_: Exception) {}
        serviceScope.cancel()
        hideOverlay()
    }
}
