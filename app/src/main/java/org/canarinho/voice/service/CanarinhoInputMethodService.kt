package org.canarinho.voice.service

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.canarinho.voice.MainActivity
import org.canarinho.voice.R
import org.canarinho.voice.ai.CanarinhoEngineManager
import org.canarinho.voice.audio.PcmAudioRecorder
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

class CanarinhoInputMethodService : InputMethodService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val recorder = PcmAudioRecorder()

    private var isRecording = false
    private var isProcessing = false
    private var pendingAutoRecord = false
    private var hasAutoStartedForView = false
    private var eqFeedJob: Job? = null

    private var txtStatus: TextView? = null
    private var txtHint: TextView? = null
    private var eqView: EqualizerView? = null
    private var btnRecord: ImageButton? = null
    private var btnCancel: TextView? = null
    private var btnAutoReturn: TextView? = null
    private var progressBar: ProcessingProgressView? = null
    private var langChips: Map<String, TextView> = emptyMap()

    private fun loc(): Context = AppLocaleManager.localizedContext(this)

    private val reloadReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                CanarinhoEngineManager.ACTION_RELOAD_ENGINE -> {
                    syncLanguageChips()
                    syncAutoReturnButton()
                    ensureEngineLoaded(forceReload = true)
                }
                CanarinhoEngineManager.ACTION_UPDATE_UI -> {
                    syncAutoReturnButton()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        val filter = IntentFilter().apply {
            addAction(CanarinhoEngineManager.ACTION_RELOAD_ENGINE)
            addAction(CanarinhoEngineManager.ACTION_UPDATE_UI)
        }
        ContextCompat.registerReceiver(this, reloadReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        ensureEngineLoaded(forceReload = false)
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onCreateInputView(): View {
        val root = LayoutInflater.from(loc()).inflate(R.layout.ime_canarinho, null)
        val baseBottom = root.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, baseBottom + nav.bottom)
            insets
        }

        txtStatus = root.findViewById(R.id.txt_ime_status)
        txtHint = root.findViewById(R.id.txt_ime_hint)
        eqView = root.findViewById<EqualizerView>(R.id.ime_equalizer).apply {
            setBarCount(13)
            useDelicateSpectrumGradient()
        }
        btnRecord = root.findViewById(R.id.btn_ime_record)
        btnCancel = root.findViewById(R.id.btn_ime_cancel)
        btnAutoReturn = root.findViewById(R.id.btn_ime_auto_return)
        progressBar = root.findViewById(R.id.ime_progress)

        langChips = mapOf(
            "pt" to root.findViewById(R.id.chip_lang_pt),
            "en" to root.findViewById(R.id.chip_lang_en),
            "es" to root.findViewById(R.id.chip_lang_es),
            "auto" to root.findViewById(R.id.chip_lang_auto)
        )

        langChips.forEach { (code, chip) ->
            chip.setOnClickListener {
                if (isProcessing) return@setOnClickListener
                selectLanguage(code)
            }
        }

        btnRecord?.setOnClickListener { toggleRecording() }

        btnCancel?.setOnClickListener {
            if (isRecording) {
                cancelRecordingSilently()
                vibrate(18)
                if (isAutoReturnEnabled()) {
                    trySwitchToPreviousKeyboardOnly()
                } else {
                    txtHint?.text = loc().getString(R.string.ime_hint_cancelled)
                }
            }
        }

        btnAutoReturn?.setOnClickListener {
            val prefs = getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
            val newVal = !isAutoReturnEnabled()
            prefs.edit().putBoolean(KEY_AUTO_RETURN, newVal).apply()
            syncAutoReturnButton()
            vibrate(15)
            Toast.makeText(
                this,
                loc().getString(if (newVal) R.string.ime_toast_auto_return_on else R.string.ime_toast_auto_return_off),
                Toast.LENGTH_SHORT
            ).show()
        }

        root.findViewById<View>(R.id.btn_ime_switch).setOnClickListener {
            if (isRecording) cancelRecordingSilently()
            switchKeyboard(allowPickerFallback = true)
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
        syncAutoReturnButton()
        ensureEngineLoaded(forceReload = false)
        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        syncLanguageChips()
        syncAutoReturnButton()

        if (!restarting) {
            hasAutoStartedForView = false
        }

        if (isRecording || isProcessing) return

        val shouldAutoRecord = isAutoRecordEnabled() && !hasAutoStartedForView
        if (!CanarinhoEngineManager.isReady()) {
            pendingAutoRecord = shouldAutoRecord
            ensureEngineLoaded(forceReload = false)
        } else if (shouldAutoRecord) {
            hasAutoStartedForView = true
            tryStartRecording(fromAutoStart = true)
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        pendingAutoRecord = false
        hasAutoStartedForView = false
        if (isRecording) {
            cancelRecordingSilently()
        }
    }

    private fun isAutoRecordEnabled(): Boolean {
        return getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_AUTO_RECORD, true)
    }

    private fun isAutoReturnEnabled(): Boolean {
        return getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_AUTO_RETURN, true)
    }

    private fun syncAutoReturnButton() {
        val enabled = isAutoReturnEnabled()
        btnAutoReturn?.setBackgroundResource(
            if (enabled) R.drawable.bg_ime_chip_active else R.drawable.bg_ime_action_btn
        )
        btnAutoReturn?.setTextColor(
            if (enabled) Color.WHITE else Color.parseColor("#8D93AA")
        )
    }

    private fun selectLanguage(code: String) {
        val prefs = getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getString("language_code", "pt") == code) return
        val wasRecording = isRecording
        if (wasRecording) {
            cancelRecordingSilently()
        }
        prefs.edit().putString("language_code", code).apply()
        vibrate(20)
        syncLanguageChips()
        pendingAutoRecord = wasRecording || isAutoRecordEnabled()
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
        val localized = loc()
        txtStatus?.text = localized.getString(R.string.ime_status_loading)
        serviceScope.launch {
            when (val result = CanarinhoEngineManager.getOrLoad(this@CanarinhoInputMethodService, forceReload)) {
                is CanarinhoEngineManager.LoadResult.Ready -> {
                    txtStatus?.text = localized.getString(
                        R.string.ime_status_ready,
                        result.modelType.uppercase(),
                        result.languageCode.uppercase()
                    )
                    if (pendingAutoRecord && isInputViewShown && !isRecording && !isProcessing) {
                        pendingAutoRecord = false
                        hasAutoStartedForView = true
                        tryStartRecording(fromAutoStart = true)
                    } else if (!isRecording && !isProcessing) {
                        txtHint?.text = localized.getString(R.string.ime_hint_tap_to_dictate)
                    }
                }
                is CanarinhoEngineManager.LoadResult.MissingModel -> {
                    pendingAutoRecord = false
                    txtStatus?.text = localized.getString(R.string.ime_status_missing_model, result.modelType.uppercase())
                    txtHint?.text = localized.getString(R.string.ime_hint_open_to_download)
                }
                is CanarinhoEngineManager.LoadResult.Error -> {
                    pendingAutoRecord = false
                    txtStatus?.text = localized.getString(R.string.ime_status_load_error)
                    txtHint?.text = result.message
                }
            }
        }
    }

    private fun toggleRecording() {
        if (isProcessing) return
        if (!isRecording) {
            tryStartRecording(fromAutoStart = false)
        } else {
            vibrate(25)
            stopRecordingAndCommit()
        }
    }

    private fun tryStartRecording(fromAutoStart: Boolean) {
        val localized = loc()
        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            if (!fromAutoStart) {
                Toast.makeText(this, localized.getString(R.string.pill_toast_mic_required), Toast.LENGTH_SHORT).show()
                val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(intent)
            } else {
                txtHint?.text = localized.getString(R.string.ime_hint_allow_mic)
            }
            return
        }

        if (!CanarinhoEngineManager.isReady()) {
            if (!fromAutoStart) {
                Toast.makeText(this, localized.getString(R.string.ime_toast_download_in_app), Toast.LENGTH_SHORT).show()
            }
            pendingAutoRecord = true
            ensureEngineLoaded(forceReload = false)
            return
        }

        vibrate(20)
        startRecording()
    }

    private fun startRecording() {
        isRecording = true
        btnRecord?.setBackgroundResource(R.drawable.bg_ime_record_active)
        btnRecord?.setImageResource(R.drawable.ic_stop_square)
        btnCancel?.visibility = View.VISIBLE
        txtHint?.text = loc().getString(R.string.ime_hint_listening)

        eqView?.let { eq ->
            eq.useDelicateSpectrumGradient()
            eq.startAnimation()
        }

        recorder.start(
            scope = serviceScope,
            context = this,
            preferBuiltinMic = CanarinhoEngineManager.isPreferBuiltinMicEnabled(this)
        )

        eqFeedJob?.cancel()
        eqFeedJob = serviceScope.launch {
            while (isRecording) {
                eqView?.updateSpectrum(recorder.spectrumBands)
                delay(16)
            }
        }
    }

    private fun stopRecordingAndCommit() {
        val localized = loc()
        isRecording = false
        isProcessing = true
        eqFeedJob?.cancel()

        eqView?.stopAnimation()
        btnCancel?.visibility = View.INVISIBLE
        btnRecord?.visibility = View.INVISIBLE
        progressBar?.visibility = View.VISIBLE
        progressBar?.startProgress()
        txtHint?.text = localized.getString(R.string.ime_hint_transcribing, 0)

        val targetPkg = currentInputEditorInfo?.packageName ?: ""

        serviceScope.launch {
            try {
                val samples = recorder.stopAndGetFloatSamples()
                val finalText = CanarinhoEngineManager.transcribe(
                    context = this@CanarinhoInputMethodService,
                    samples = samples,
                    targetPackageName = targetPkg
                ) { pct ->
                    serviceScope.launch(Dispatchers.Main) {
                        progressBar?.setProgress(pct)
                        txtHint?.text = localized.getString(R.string.ime_hint_transcribing, pct)
                    }
                }
                if (finalText.isNotBlank()) {
                    progressBar?.setProgress(100)
                    val committed = commitTranscribedText(finalText)
                    copyToClipboard(finalText)
                    vibrate(25)
                    txtHint?.text = localized.getString(
                        if (committed) R.string.ime_hint_inserted_copied else R.string.ime_hint_copied_only
                    )
                    if (committed && isAutoReturnEnabled()) {
                        delay(120)
                        trySwitchToPreviousKeyboardOnly()
                    }
                } else {
                    txtHint?.text = localized.getString(R.string.ime_hint_no_speech)
                }
            } catch (e: Exception) {
                txtHint?.text = localized.getString(R.string.ime_hint_error)
            } finally {
                isProcessing = false
                progressBar?.stopProgress()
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
        btnCancel?.visibility = View.INVISIBLE
        btnRecord?.setBackgroundResource(R.drawable.bg_ime_record_idle)
        btnRecord?.setImageResource(android.R.drawable.ic_btn_speak_now)
        recorder.forceStop()
    }

    private fun commitTranscribedText(text: String): Boolean {
        if (text.isBlank()) return false
        val ic = currentInputConnection
        if (ic == null) {
            Log.w("CanarinhoIME", "commitTranscribedText: currentInputConnection == null")
            return false
        }
        val before = ic.getTextBeforeCursor(1, 0)?.toString() ?: ""
        val prefix = if (before.isNotEmpty() && !before.endsWith(" ") && !before.endsWith("\n")) " " else ""
        val ok = ic.commitText(prefix + text, 1)
        Log.i("CanarinhoIME", "commitTranscribedText: ok=$ok, len=${text.length}, pkg=${currentInputEditorInfo?.packageName}")
        return ok
    }

    private fun copyToClipboard(text: String) {
        try {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Canarinho", text))
        } catch (_: Exception) {
        }
    }

    private fun trySwitchToPreviousKeyboardOnly(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                switchToPreviousInputMethod()
            } catch (_: Exception) {
                false
            }
        } else {
            false
        }
    }

    private fun switchKeyboard(allowPickerFallback: Boolean) {
        val switched = trySwitchToPreviousKeyboardOnly()
        if (!switched && allowPickerFallback) {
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
        const val KEY_AUTO_RECORD = "ime_auto_record"
        const val KEY_AUTO_RETURN = "ime_auto_return"

        @Volatile
        private var activeInstance: CanarinhoInputMethodService? = null

        fun tryCommitText(text: String): Boolean {
            val service = activeInstance ?: return false
            return service.commitTranscribedText(text)
        }
    }
}
