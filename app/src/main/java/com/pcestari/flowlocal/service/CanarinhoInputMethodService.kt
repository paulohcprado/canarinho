package com.pcestari.flowlocal.service

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.pcestari.flowlocal.MainActivity
import com.pcestari.flowlocal.R
import com.pcestari.flowlocal.ai.CanarinhoEngineManager
import com.pcestari.flowlocal.audio.PcmAudioRecorder
import com.pcestari.flowlocal.ui.EqualizerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class CanarinhoInputMethodService : InputMethodService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val recorder = PcmAudioRecorder()

    private var isRecording = false
    private var isProcessing = false
    private var eqFeedJob: Job? = null

    private var txtStatus: TextView? = null
    private var txtHint: TextView? = null
    private var eqView: EqualizerView? = null
    private var btnRecord: ImageButton? = null
    private var progressBar: ProgressBar? = null
    private var langChips: Map<String, TextView> = emptyMap()

    private val reloadReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == CanarinhoEngineManager.ACTION_RELOAD_ENGINE) {
                syncLanguageChips()
                ensureEngineLoaded(forceReload = true)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        val filter = IntentFilter(CanarinhoEngineManager.ACTION_RELOAD_ENGINE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(reloadReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(reloadReceiver, filter)
        }
        ensureEngineLoaded(forceReload = false)
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onCreateInputView(): View {
        val root = layoutInflater.inflate(R.layout.ime_canarinho, null)

        txtStatus = root.findViewById(R.id.txt_ime_status)
        txtHint = root.findViewById(R.id.txt_ime_hint)
        eqView = root.findViewById<EqualizerView>(R.id.ime_equalizer).apply {
            setBarCount(9)
            setBarColor(Color.parseColor("#4A5068"))
        }
        btnRecord = root.findViewById(R.id.btn_ime_record)
        progressBar = root.findViewById(R.id.ime_progress)

        langChips = mapOf(
            "pt" to root.findViewById(R.id.chip_lang_pt),
            "en" to root.findViewById(R.id.chip_lang_en),
            "es" to root.findViewById(R.id.chip_lang_es),
            "auto" to root.findViewById(R.id.chip_lang_auto)
        )

        langChips.forEach { (code, chip) ->
            chip.setOnClickListener {
                if (isRecording || isProcessing) return@setOnClickListener
                selectLanguage(code)
            }
        }

        btnRecord?.setOnClickListener { toggleRecording() }

        root.findViewById<View>(R.id.btn_ime_switch).setOnClickListener {
            switchKeyboard()
        }

        root.findViewById<View>(R.id.btn_ime_space).setOnClickListener {
            currentInputConnection?.commitText(" ", 1)
        }

        root.findViewById<View>(R.id.btn_ime_backspace).setOnClickListener {
            currentInputConnection?.deleteSurroundingText(1, 0)
        }

        root.findViewById<View>(R.id.btn_ime_enter).setOnClickListener {
            val handled = sendDefaultEditorAction(true)
            if (!handled) {
                currentInputConnection?.commitText("\n", 1)
            }
        }

        syncLanguageChips()
        ensureEngineLoaded(forceReload = false)
        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        syncLanguageChips()
        if (!CanarinhoEngineManager.isReady()) {
            ensureEngineLoaded(forceReload = false)
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        if (isRecording) {
            cancelRecordingSilently()
        }
    }

    private fun selectLanguage(code: String) {
        val prefs = getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getString("language_code", "pt") == code) return
        prefs.edit().putString("language_code", code).apply()
        vibrate(20)
        syncLanguageChips()
        sendBroadcast(Intent(CanarinhoEngineManager.ACTION_RELOAD_ENGINE).setPackage(packageName))
        ensureEngineLoaded(forceReload = true)
    }

    private fun syncLanguageChips() {
        val prefs = getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
        val current = prefs.getString("language_code", "pt") ?: "pt"
        langChips.forEach { (code, chip) ->
            val selected = code == current
            chip.setBackgroundResource(
                if (selected) R.drawable.bg_ime_chip_active else R.drawable.bg_ime_chip_inactive
            )
            chip.setTextColor(
                if (selected) Color.WHITE else Color.parseColor("#B8BED4")
            )
        }
    }

    private fun ensureEngineLoaded(forceReload: Boolean) {
        txtStatus?.text = "Carregando modelo..."
        serviceScope.launch {
            when (val result = CanarinhoEngineManager.getOrLoad(this@CanarinhoInputMethodService, forceReload)) {
                is CanarinhoEngineManager.LoadResult.Ready -> {
                    txtStatus?.text = "Pronto • ${result.modelType.uppercase()} (${result.languageCode.uppercase()})"
                    if (!isRecording && !isProcessing) {
                        txtHint?.text = "Toque para ditar"
                    }
                }
                is CanarinhoEngineManager.LoadResult.MissingModel -> {
                    txtStatus?.text = "Modelo ${result.modelType.uppercase()} não instalado"
                    txtHint?.text = "Abra o app Canarinho para baixar o modelo"
                }
                is CanarinhoEngineManager.LoadResult.Error -> {
                    txtStatus?.text = "Erro ao carregar modelo"
                    txtHint?.text = result.message
                }
            }
        }
    }

    private fun toggleRecording() {
        if (isProcessing) return

        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            Toast.makeText(this, "Permita o microfone no app Canarinho.", Toast.LENGTH_SHORT).show()
            val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
            return
        }

        if (!CanarinhoEngineManager.isReady()) {
            Toast.makeText(this, "Modelo não carregado. Baixe-o no app Canarinho.", Toast.LENGTH_SHORT).show()
            ensureEngineLoaded(forceReload = false)
            return
        }

        vibrate(35)
        if (!isRecording) {
            startRecording()
        } else {
            stopRecordingAndCommit()
        }
    }

    private fun startRecording() {
        isRecording = true
        btnRecord?.setBackgroundResource(R.drawable.bg_ime_record_active)
        btnRecord?.setImageResource(R.drawable.ic_stop_square)
        txtHint?.text = "Ouvindo... toque para parar"

        eqView?.let { eq ->
            eq.setBarColor(Color.parseColor("#FF4B4B"))
            eq.startAnimation()
        }

        recorder.start(serviceScope)

        eqFeedJob?.cancel()
        eqFeedJob = serviceScope.launch {
            while (isRecording) {
                eqView?.targetAmplitude = recorder.currentAmplitude
                delay(16)
            }
        }
    }

    private fun stopRecordingAndCommit() {
        isRecording = false
        isProcessing = true
        eqFeedJob?.cancel()

        eqView?.stopAnimation()
        eqView?.setBarColor(Color.parseColor("#4A5068"))
        btnRecord?.visibility = View.INVISIBLE
        progressBar?.visibility = View.VISIBLE
        txtHint?.text = "Transcrevendo offline..."

        val targetPkg = currentInputEditorInfo?.packageName ?: ""

        serviceScope.launch {
            try {
                val samples = recorder.stopAndGetFloatSamples()
                val finalText = CanarinhoEngineManager.transcribe(
                    context = this@CanarinhoInputMethodService,
                    samples = samples,
                    targetPackageName = targetPkg
                )
                commitTranscribedText(finalText)
                txtHint?.text = if (finalText.isBlank()) "Nenhuma fala detectada" else "Toque para ditar"
            } catch (e: Exception) {
                txtHint?.text = "Erro na transcrição"
            } finally {
                isProcessing = false
                progressBar?.visibility = View.GONE
                btnRecord?.visibility = View.VISIBLE
                btnRecord?.setBackgroundResource(R.drawable.bg_ime_record_idle)
                btnRecord?.setImageResource(android.R.drawable.ic_btn_speak_now)
            }
        }
    }

    private fun cancelRecordingSilently() {
        isRecording = false
        eqFeedJob?.cancel()
        eqView?.stopAnimation()
        eqView?.setBarColor(Color.parseColor("#4A5068"))
        btnRecord?.setBackgroundResource(R.drawable.bg_ime_record_idle)
        btnRecord?.setImageResource(android.R.drawable.ic_btn_speak_now)
        serviceScope.launch {
            try {
                recorder.stopAndGetFloatSamples()
            } catch (_: Exception) {
            }
        }
    }

    private fun commitTranscribedText(text: String): Boolean {
        if (text.isBlank()) return false
        val ic = currentInputConnection ?: return false
        val before = ic.getTextBeforeCursor(1, 0)?.toString() ?: ""
        val prefix = if (before.isNotEmpty() && !before.endsWith(" ") && !before.endsWith("\n")) " " else ""
        return ic.commitText(prefix + text, 1)
    }

    private fun switchKeyboard() {
        val switched = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                switchToPreviousInputMethod()
            } catch (_: Exception) {
                false
            }
        } else {
            false
        }
        if (!switched) {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        }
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

    override fun onDestroy() {
        super.onDestroy()
        if (activeInstance === this) activeInstance = null
        try {
            unregisterReceiver(reloadReceiver)
        } catch (_: Exception) {
        }
        eqFeedJob?.cancel()
        recorder.forceStop()
        serviceScope.cancel()
    }

    companion object {
        @Volatile
        private var activeInstance: CanarinhoInputMethodService? = null

        fun tryCommitText(text: String): Boolean {
            val service = activeInstance ?: return false
            if (!service.isInputViewShown) return false
            return service.commitTranscribedText(text)
        }
    }
}
