package org.canarinho.voice

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.switchmaterial.SwitchMaterial
import org.canarinho.voice.ai.CanarinhoEngineManager
import org.canarinho.voice.ai.ParakeetEngine
import org.canarinho.voice.ai.TextRefinerEngine
import org.canarinho.voice.ai.WhisperEngine
import org.canarinho.voice.audio.DictationHistoryStore
import org.canarinho.voice.ml.AdaptiveAccelerator
import org.canarinho.voice.ml.AdaptiveCrypto
import org.canarinho.voice.reader.ScreenReaderService
import org.canarinho.voice.service.FloatingPillService
import org.canarinho.voice.util.AppLocaleManager
import org.canarinho.voice.util.HardwareProfiler
import org.canarinho.voice.util.NetworkGuard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : AppCompatActivity() {

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var isDownloading = false
    private var isDownloadingRefiner = false
    private var pendingStartPill = false
    private var updatingSwitchProgrammatically = false
    private var wifiCallback: ConnectivityManager.NetworkCallback? = null
    private var pendingExportPassword: String? = null

    private val exportDbLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val password = pendingExportPassword
        pendingExportPassword = null
        if (uri == null || password.isNullOrEmpty()) return@registerForActivityResult
        performEncryptedExport(uri, password)
    }

    private val importDbLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            showImportPasswordDialog(uri)
        }
    }

    private lateinit var bottomNav: BottomNavigationView
    private lateinit var scrollHome: ScrollView
    private lateinit var scrollModels: ScrollView
    private lateinit var scrollHelp: ScrollView
    private lateinit var scrollAbout: ScrollView

    private lateinit var btnChangeLanguage: Button
    private lateinit var btnChangeLanguageModels: Button
    private lateinit var cardWifiQueue: View
    private lateinit var txtWifiQueueBody: TextView
    private lateinit var btnCancelWifiQueue: Button

    private lateinit var switchFloatingPill: SwitchMaterial
    private lateinit var switchAutoStartBoot: SwitchMaterial
    private lateinit var switchAiRefiner: SwitchMaterial
    private lateinit var switchAdaptiveMl: SwitchMaterial
    private lateinit var txtAdaptiveStats: TextView
    private lateinit var spinnerAdaptiveMaxMb: Spinner
    private lateinit var switchScreenReader: SwitchMaterial
    private lateinit var txtScreenReaderStatus: TextView
    private lateinit var txtPillStatus: TextView
    private lateinit var txtHomeSummary: TextView
    private lateinit var txtLastTranscriptHeader: TextView
    private lateinit var txtLastTranscript: TextView
    private lateinit var btnCopyLast: Button
    private lateinit var btnSendLast: Button
    private lateinit var btnHistoryRetranscribe: Button
    private lateinit var btnPermMic: Button
    private lateinit var btnPermOverlay: Button
    private lateinit var switchPreferBuiltinMic: SwitchMaterial
    private lateinit var switchDictationHistory: SwitchMaterial
    private lateinit var spinnerLang: Spinner
    private lateinit var rbSmall: RadioButton
    private lateinit var rbTurbo: RadioButton
    private lateinit var rbParakeet: RadioButton
    private lateinit var rbAuto: RadioButton
    private lateinit var btnDownload: Button
    private lateinit var progressDownload: ProgressBar
    private lateinit var txtStatus: TextView
    private lateinit var rbRefiner05b: RadioButton
    private lateinit var rbRefiner15b: RadioButton
    private lateinit var rbRefinerGemma4E2b: RadioButton
    private lateinit var rbRefinerGemma4E4b: RadioButton
    private lateinit var btnDownloadRefiner: Button
    private lateinit var progressRefiner: ProgressBar
    private lateinit var txtRefinerStatus: TextView

    private lateinit var dictationLanguages: List<Pair<String, String>>

    private sealed class DownloadTarget {
        data class Whisper(val models: List<String>) : DownloadTarget()
        data class Refiner(val variant: String) : DownloadTarget()
    }

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                CanarinhoEngineManager.ACTION_PILL_STATE_CHANGED -> {
                    refreshPillSwitchUi()
                    refreshHomeSummary()
                }
                CanarinhoEngineManager.ACTION_LAST_TRANSCRIPT_UPDATED -> {
                    refreshLastTranscriptUi()
                    refreshAdaptiveStatsUi()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppLocaleManager.applySavedLocale(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        dictationLanguages = listOf(
            getString(R.string.dictation_lang_pt) to "pt",
            getString(R.string.dictation_lang_en) to "en",
            getString(R.string.dictation_lang_es) to "es",
            getString(R.string.dictation_lang_auto) to "auto"
        )

        scrollHome = findViewById(R.id.scroll_home)
        scrollModels = findViewById(R.id.scroll_models)
        scrollHelp = findViewById(R.id.scroll_help)
        scrollAbout = findViewById(R.id.scroll_about)
        bottomNav = findViewById(R.id.bottom_nav)

        val tabContainer = findViewById<View>(R.id.tab_content_container)
        ViewCompat.setOnApplyWindowInsetsListener(tabContainer) { view, windowInsets ->
            val sysBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(sysBars.left, sysBars.top, sysBars.right, ime.bottom)
            windowInsets
        }
        ViewCompat.setOnApplyWindowInsetsListener(bottomNav) { view, windowInsets ->
            val nav = windowInsets.getInsets(WindowInsetsCompat.Type.navigationBars())
            view.setPadding(0, 0, 0, nav.bottom)
            windowInsets
        }

        bottomNav.setOnItemSelectedListener { item ->
            showTab(item.itemId)
            true
        }
        val initialTab = savedInstanceState?.getInt(KEY_SELECTED_TAB, R.id.nav_home) ?: R.id.nav_home
        bottomNav.selectedItemId = initialTab
        showTab(initialTab)

        val prefs = getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
        val hw = HardwareProfiler.analyze(this)

        val versionName = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "0.11-alpha"
        } catch (_: Exception) {
            "0.11-alpha"
        }
        findViewById<TextView>(R.id.txt_app_title).text = getString(R.string.app_title_version, versionName)
        findViewById<TextView>(R.id.txt_about_version).text = getString(R.string.about_version_format, versionName)
        findViewById<TextView>(R.id.txt_hw_info).text = getString(
            R.string.hw_info_format,
            hw.socName,
            hw.cpuCores,
            hw.ramGb,
            hw.optimalThreads
        )

        // Botões de idioma (cabeçalho da tela inicial + aba Modelos)
        btnChangeLanguage = findViewById(R.id.btn_change_language)
        btnChangeLanguageModels = findViewById(R.id.btn_change_language_models)
        val currentLocaleTag = AppLocaleManager.getCurrentLocaleTag(this)
        btnChangeLanguage.text = getString(R.string.lang_btn_badge, AppLocaleManager.getShortBadge(currentLocaleTag))
        btnChangeLanguage.setOnClickListener { showLanguagePickerDialog(isFirstRun = false) }
        btnChangeLanguageModels.setOnClickListener { showLanguagePickerDialog(isFirstRun = false) }

        // Banner da fila Wi-Fi
        cardWifiQueue = findViewById(R.id.card_wifi_queue)
        txtWifiQueueBody = findViewById(R.id.txt_wifi_queue_body)
        btnCancelWifiQueue = findViewById(R.id.btn_cancel_wifi_queue)
        btnCancelWifiQueue.setOnClickListener {
            clearWifiQueue()
            Toast.makeText(this, getString(R.string.toast_wifi_queue_cancelled), Toast.LENGTH_SHORT).show()
        }

        // Aba Início
        switchFloatingPill = findViewById(R.id.switch_floating_pill)
        switchAutoStartBoot = findViewById(R.id.switch_auto_start_boot)
        txtPillStatus = findViewById(R.id.txt_pill_status)
        txtHomeSummary = findViewById(R.id.txt_home_summary)
        txtLastTranscriptHeader = findViewById(R.id.txt_last_transcript_header)
        txtLastTranscript = findViewById(R.id.txt_last_transcript)
        btnCopyLast = findViewById(R.id.btn_copy_last)
        btnSendLast = findViewById(R.id.btn_send_last)
        btnHistoryRetranscribe = findViewById(R.id.btn_history_retranscribe)
        btnHistoryRetranscribe.setOnClickListener { showDictationHistoryDialog() }

        switchAutoStartBoot.isChecked = prefs.getBoolean(CanarinhoEngineManager.KEY_AUTO_START_ON_BOOT, true)
        switchAutoStartBoot.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean(CanarinhoEngineManager.KEY_AUTO_START_ON_BOOT, isChecked).apply()
        }

        switchFloatingPill.setOnCheckedChangeListener { _, isChecked ->
            if (updatingSwitchProgrammatically) return@setOnCheckedChangeListener
            if (isChecked) {
                startFloatingPillWithChecks()
            } else {
                stopFloatingPill()
            }
        }

        findViewById<Button>(R.id.btn_go_models).setOnClickListener {
            bottomNav.selectedItemId = R.id.nav_models
        }

        btnCopyLast.setOnClickListener {
            val text = getSavedLastTranscript()
            if (text.isNotBlank()) {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Canarinho", text))
                Toast.makeText(this, getString(R.string.toast_copied_clipboard), Toast.LENGTH_SHORT).show()
            }
        }

        btnSendLast.setOnClickListener {
            val text = getSavedLastTranscript()
            if (text.isNotBlank()) {
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                startActivity(Intent.createChooser(sendIntent, getString(R.string.chooser_send_transcript)))
            }
        }

        // Aba Modelos & Configurações
        btnPermMic = findViewById(R.id.btn_perm_mic)
        btnPermOverlay = findViewById(R.id.btn_perm_overlay)

        btnPermMic.setOnClickListener {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 100)
        }

        btnPermOverlay.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                pendingStartPill = true
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            } else if (!FloatingPillService.isRunning) {
                startFloatingPillWithChecks()
            } else {
                Toast.makeText(this, getString(R.string.toast_pill_already_active), Toast.LENGTH_SHORT).show()
            }
        }

        // Microfone Anti-Bluetooth & Histórico Local
        switchPreferBuiltinMic = findViewById(R.id.switch_prefer_builtin_mic)
        switchDictationHistory = findViewById(R.id.switch_dictation_history)
        switchPreferBuiltinMic.isChecked = CanarinhoEngineManager.isPreferBuiltinMicEnabled(this)
        switchPreferBuiltinMic.setOnCheckedChangeListener { _, isChecked ->
            CanarinhoEngineManager.setPreferBuiltinMicEnabled(this, isChecked)
        }
        switchDictationHistory.isChecked = DictationHistoryStore.isEnabled(this)
        switchDictationHistory.setOnCheckedChangeListener { _, isChecked ->
            DictationHistoryStore.setEnabled(this, isChecked)
        }

        rbSmall = findViewById(R.id.rb_small)
        rbTurbo = findViewById(R.id.rb_turbo)
        rbParakeet = findViewById(R.id.rb_parakeet)
        rbAuto = findViewById(R.id.rb_auto)
        btnDownload = findViewById(R.id.btn_download_model)
        progressDownload = findViewById(R.id.progress_download)
        txtStatus = findViewById(R.id.txt_model_status)

        val savedModel = prefs.getString("model_type", hw.recommendedModel) ?: hw.recommendedModel
        when (savedModel) {
            CanarinhoEngineManager.MODEL_SMALL -> rbSmall.isChecked = true
            CanarinhoEngineManager.MODEL_PARAKEET -> rbParakeet.isChecked = true
            CanarinhoEngineManager.MODEL_AUTO -> rbAuto.isChecked = true
            else -> rbTurbo.isChecked = true
        }

        refreshModelStatus()

        findViewById<RadioGroup>(R.id.radio_model).setOnCheckedChangeListener { _, checkedId ->
            val selected = when (checkedId) {
                R.id.rb_small -> CanarinhoEngineManager.MODEL_SMALL
                R.id.rb_parakeet -> CanarinhoEngineManager.MODEL_PARAKEET
                R.id.rb_auto -> CanarinhoEngineManager.MODEL_AUTO
                else -> CanarinhoEngineManager.MODEL_TURBO
            }
            prefs.edit().putString("model_type", selected).apply()
            refreshModelStatus()
            refreshHomeSummary()
            val ready = when (selected) {
                CanarinhoEngineManager.MODEL_PARAKEET -> ParakeetEngine.isModelInstalled(this)
                CanarinhoEngineManager.MODEL_AUTO ->
                    WhisperEngine.isModelInstalled(this, CanarinhoEngineManager.MODEL_SMALL) ||
                        WhisperEngine.isModelInstalled(this, CanarinhoEngineManager.MODEL_TURBO) ||
                        ParakeetEngine.isModelInstalled(this)
                else -> WhisperEngine.isModelInstalled(this, selected)
            }
            if (ready) {
                sendBroadcast(Intent(CanarinhoEngineManager.ACTION_RELOAD_ENGINE).setPackage(packageName))
            }
        }

        btnDownload.setOnClickListener {
            if (isDownloading) return@setOnClickListener
            val modelsToDownload = when {
                rbSmall.isChecked -> listOf(CanarinhoEngineManager.MODEL_SMALL)
                rbTurbo.isChecked -> listOf(CanarinhoEngineManager.MODEL_TURBO)
                rbParakeet.isChecked -> listOf(CanarinhoEngineManager.MODEL_PARAKEET)
                else -> {
                    val missing = mutableListOf<String>()
                    if (!WhisperEngine.isModelInstalled(this, CanarinhoEngineManager.MODEL_SMALL)) {
                        missing.add(CanarinhoEngineManager.MODEL_SMALL)
                    }
                    if (!WhisperEngine.isModelInstalled(this, CanarinhoEngineManager.MODEL_TURBO)) {
                        missing.add(CanarinhoEngineManager.MODEL_TURBO)
                    }
                    missing.ifEmpty { listOf(CanarinhoEngineManager.MODEL_SMALL, CanarinhoEngineManager.MODEL_TURBO) }
                }
            }
            requestDownloadWithNetworkGuard(DownloadTarget.Whisper(modelsToDownload))
        }

        // Corretor Contextual Offline (Qwen 2.5 / Gemma 4 E2B-E4B via MediaPipe)
        switchAiRefiner = findViewById(R.id.switch_ai_refiner)
        rbRefiner05b = findViewById(R.id.rb_refiner_05b)
        rbRefiner15b = findViewById(R.id.rb_refiner_15b)
        rbRefinerGemma4E2b = findViewById(R.id.rb_refiner_gemma4_e2b)
        rbRefinerGemma4E4b = findViewById(R.id.rb_refiner_gemma4_e4b)
        btnDownloadRefiner = findViewById(R.id.btn_download_refiner)
        progressRefiner = findViewById(R.id.progress_refiner_download)
        txtRefinerStatus = findViewById(R.id.txt_refiner_status)
        val editCustomContext = findViewById<EditText>(R.id.edit_custom_context)

        switchAiRefiner.isChecked = prefs.getBoolean(CanarinhoEngineManager.KEY_AI_REFINER_ENABLED, true)
        val savedRefinerVariant = prefs.getString(
            CanarinhoEngineManager.KEY_REFINER_VARIANT,
            if (hw.ramGb >= 10) TextRefinerEngine.REFINER_QWEN_15B else TextRefinerEngine.REFINER_QWEN_05B
        ) ?: TextRefinerEngine.REFINER_QWEN_05B
        when (savedRefinerVariant) {
            TextRefinerEngine.REFINER_QWEN_15B -> rbRefiner15b.isChecked = true
            TextRefinerEngine.REFINER_GEMMA4_E2B -> rbRefinerGemma4E2b.isChecked = true
            TextRefinerEngine.REFINER_GEMMA4_E4B -> rbRefinerGemma4E4b.isChecked = true
            else -> rbRefiner05b.isChecked = true
        }

        editCustomContext.setText(prefs.getString(CanarinhoEngineManager.KEY_CUSTOM_CONTEXT, "") ?: "")
        editCustomContext.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                prefs.edit().putString(CanarinhoEngineManager.KEY_CUSTOM_CONTEXT, s?.toString() ?: "").apply()
            }
        })

        switchAiRefiner.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean(CanarinhoEngineManager.KEY_AI_REFINER_ENABLED, isChecked).apply()
            refreshRefinerStatus()
            refreshHomeSummary()
            sendBroadcast(Intent(CanarinhoEngineManager.ACTION_RELOAD_ENGINE).setPackage(packageName))
        }

        findViewById<RadioGroup>(R.id.radio_refiner).setOnCheckedChangeListener { _, checkedId ->
            val variant = when (checkedId) {
                R.id.rb_refiner_15b -> TextRefinerEngine.REFINER_QWEN_15B
                R.id.rb_refiner_gemma4_e2b -> TextRefinerEngine.REFINER_GEMMA4_E2B
                R.id.rb_refiner_gemma4_e4b -> TextRefinerEngine.REFINER_GEMMA4_E4B
                else -> TextRefinerEngine.REFINER_QWEN_05B
            }
            prefs.edit().putString(CanarinhoEngineManager.KEY_REFINER_VARIANT, variant).apply()
            refreshRefinerStatus()
            refreshHomeSummary()
            if (TextRefinerEngine.isRefinerInstalled(this, variant)) {
                sendBroadcast(Intent(CanarinhoEngineManager.ACTION_RELOAD_ENGINE).setPackage(packageName))
            }
        }

        btnDownloadRefiner.setOnClickListener {
            if (isDownloadingRefiner) return@setOnClickListener
            val variant = selectedRefinerVariant()
            requestDownloadWithNetworkGuard(DownloadTarget.Refiner(variant))
        }

        refreshRefinerStatus()

        // Aceleração por Aprendizado Local (ML Adaptativo)
        switchAdaptiveMl = findViewById(R.id.switch_adaptive_ml)
        txtAdaptiveStats = findViewById(R.id.txt_adaptive_stats)
        spinnerAdaptiveMaxMb = findViewById(R.id.spinner_adaptive_max_mb)

        switchAdaptiveMl.isChecked = AdaptiveAccelerator.isEnabled(this)
        switchAdaptiveMl.setOnCheckedChangeListener { _, isChecked ->
            AdaptiveAccelerator.setEnabled(this, isChecked)
            refreshAdaptiveStatsUi()
            sendBroadcast(Intent(CanarinhoEngineManager.ACTION_RELOAD_ENGINE).setPackage(packageName))
        }

        val maxMbOptions = AdaptiveAccelerator.ALLOWED_MAX_MB_OPTIONS
        val maxMbLabels = maxMbOptions.map { mb ->
            if (mb == AdaptiveAccelerator.DEFAULT_MAX_DB_MB) {
                getString(R.string.adaptive_ml_size_option_rec, mb)
            } else {
                getString(R.string.adaptive_ml_size_option, mb)
            }
        }
        spinnerAdaptiveMaxMb.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            maxMbLabels
        )
        val savedMaxMb = AdaptiveAccelerator.getMaxDbMb(this)
        val initialMaxIdx = maxMbOptions.indexOf(savedMaxMb).coerceAtLeast(0)
        spinnerAdaptiveMaxMb.setSelection(initialMaxIdx, false)
        spinnerAdaptiveMaxMb.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val chosenMb = maxMbOptions[position]
                if (AdaptiveAccelerator.getMaxDbMb(this@MainActivity) != chosenMb) {
                    uiScope.launch(Dispatchers.IO) {
                        AdaptiveAccelerator.setMaxDbMb(this@MainActivity, chosenMb)
                        withContext(Dispatchers.Main) { refreshAdaptiveStatsUi() }
                    }
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        findViewById<Button>(R.id.btn_adaptive_export).setOnClickListener {
            showExportPasswordDialog()
        }
        findViewById<Button>(R.id.btn_adaptive_import).setOnClickListener {
            importDbLauncher.launch(arrayOf("*/*"))
        }
        findViewById<Button>(R.id.btn_adaptive_clear).setOnClickListener {
            showClearAdaptiveDbDialog()
        }
        refreshAdaptiveStatsUi()

        // Leitor de Tela Offline (Opcional)
        switchScreenReader = findViewById(R.id.switch_screen_reader)
        txtScreenReaderStatus = findViewById(R.id.txt_screen_reader_status)
        val initialReaderEnabled = CanarinhoEngineManager.isScreenReaderEnabled(this)
        switchScreenReader.isChecked = initialReaderEnabled
        refreshScreenReaderStatusUi(initialReaderEnabled)
        switchScreenReader.setOnCheckedChangeListener { _, isChecked ->
            CanarinhoEngineManager.setScreenReaderEnabled(this, isChecked)
            refreshScreenReaderStatusUi(isChecked)
            if (!isChecked) {
                try {
                    stopService(Intent(this, ScreenReaderService::class.java))
                } catch (_: Exception) {
                }
            }
        }

        // Idioma do ditado
        spinnerLang = findViewById(R.id.spinner_language)
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, dictationLanguages.map { it.first })
        spinnerLang.adapter = adapter
        syncLanguageSpinner(prefs.getString("language_code", "pt") ?: "pt")

        spinnerLang.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val code = dictationLanguages[position].second
                if (prefs.getString("language_code", "pt") != code) {
                    prefs.edit().putString("language_code", code).apply()
                    sendBroadcast(Intent(CanarinhoEngineManager.ACTION_RELOAD_ENGINE).setPackage(packageName))
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        // Aparência da pílula
        val txtSize = findViewById<TextView>(R.id.txt_size_label)
        val seekSize = findViewById<SeekBar>(R.id.seek_size)
        val savedSize = prefs.getInt("pill_size_dp", 56)
        seekSize.progress = (savedSize - 36).coerceIn(0, 48)
        txtSize.text = getString(R.string.label_pill_size, savedSize)

        seekSize.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                val dp = 36 + progress
                txtSize.text = getString(R.string.label_pill_size, dp)
                prefs.edit().putInt("pill_size_dp", dp).apply()
                sendBroadcast(Intent(CanarinhoEngineManager.ACTION_UPDATE_UI).setPackage(packageName))
            }

            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        val txtAlpha = findViewById<TextView>(R.id.txt_alpha_label)
        val seekAlpha = findViewById<SeekBar>(R.id.seek_alpha)
        val savedAlpha = prefs.getInt("pill_alpha_pct", 90)
        seekAlpha.progress = (savedAlpha - 20).coerceIn(0, 80)
        txtAlpha.text = getString(R.string.label_pill_alpha, savedAlpha)

        seekAlpha.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                val pct = 20 + progress
                txtAlpha.text = getString(R.string.label_pill_alpha, pct)
                prefs.edit().putInt("pill_alpha_pct", pct).apply()
                sendBroadcast(Intent(CanarinhoEngineManager.ACTION_UPDATE_UI).setPackage(packageName))
            }

            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        // Aba Dúvidas & Suporte (links GitHub)
        findViewById<Button>(R.id.btn_support_issues).setOnClickListener {
            openExternalUrl(GITHUB_ISSUES_URL)
        }
        findViewById<Button>(R.id.btn_support_new_bug).setOnClickListener {
            openExternalUrl(GITHUB_NEW_ISSUE_URL)
        }
        findViewById<Button>(R.id.btn_support_wiki).setOnClickListener {
            openExternalUrl(GITHUB_WIKI_URL)
        }

        // Aba Sobre & Manifesto (links GitHub)
        findViewById<Button>(R.id.btn_about_github).setOnClickListener {
            openExternalUrl(GITHUB_REPO_URL)
        }
        findViewById<Button>(R.id.btn_about_contribute_issues).setOnClickListener {
            openExternalUrl(GITHUB_ISSUES_URL)
        }
        findViewById<Button>(R.id.btn_about_pulls).setOnClickListener {
            openExternalUrl(GITHUB_PULLS_URL)
        }

        val filter = IntentFilter().apply {
            addAction(CanarinhoEngineManager.ACTION_PILL_STATE_CHANGED)
            addAction(CanarinhoEngineManager.ACTION_LAST_TRANSCRIPT_UPDATED)
        }
        ContextCompat.registerReceiver(this, stateReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)

        // Primeiro uso: escolha obrigatória do idioma do app
        if (!AppLocaleManager.hasUserChosenLocale(this)) {
            showLanguagePickerDialog(isFirstRun = true)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::bottomNav.isInitialized) {
            outState.putInt(KEY_SELECTED_TAB, bottomNav.selectedItemId)
        }
    }

    private fun showLanguagePickerDialog(isFirstRun: Boolean) {
        val tags = listOf(
            AppLocaleManager.LANG_PT,
            AppLocaleManager.LANG_EN,
            AppLocaleManager.LANG_ES
        )
        val labels = arrayOf(
            getString(R.string.lang_option_pt),
            getString(R.string.lang_option_en),
            getString(R.string.lang_option_es)
        )
        val currentTag = AppLocaleManager.getCurrentLocaleTag(this)
        val checkedIdx = tags.indexOf(currentTag).coerceAtLeast(0)

        val builder = MaterialAlertDialogBuilder(this)
            .setTitle(
                if (isFirstRun) getString(R.string.lang_dialog_title_first_run)
                else getString(R.string.lang_dialog_title)
            )
            .setCancelable(!isFirstRun)

        if (isFirstRun) {
            builder.setItems(labels) { dialog, which ->
                val chosenTag = tags[which]
                dialog.dismiss()
                applyLanguageSelection(chosenTag, syncDictation = true)
            }
        } else {
            builder.setSingleChoiceItems(labels, checkedIdx) { dialog, which ->
                val chosenTag = tags[which]
                dialog.dismiss()
                if (chosenTag != currentTag) {
                    applyLanguageSelection(chosenTag, syncDictation = false)
                }
            }
            builder.setNegativeButton(getString(R.string.lang_cancel), null)
        }
        builder.show()
    }

    private fun applyLanguageSelection(tag: String, syncDictation: Boolean) {
        AppLocaleManager.selectLanguage(this, tag, syncDictationLanguage = syncDictation)
        btnChangeLanguage.text = getString(R.string.lang_btn_badge, AppLocaleManager.getShortBadge(tag))
        if (syncDictation) {
            syncLanguageSpinner(tag)
        }
        sendBroadcast(Intent(CanarinhoEngineManager.ACTION_UPDATE_UI).setPackage(packageName))
        if (syncDictation) {
            sendBroadcast(Intent(CanarinhoEngineManager.ACTION_RELOAD_ENGINE).setPackage(packageName))
        }
    }

    // ==================== PROTEÇÃO DE DADOS MÓVEIS (2x) + FILA WI-FI ====================

    private fun selectedRefinerVariant(): String = when {
        rbRefiner15b.isChecked -> TextRefinerEngine.REFINER_QWEN_15B
        rbRefinerGemma4E2b.isChecked -> TextRefinerEngine.REFINER_GEMMA4_E2B
        rbRefinerGemma4E4b.isChecked -> TextRefinerEngine.REFINER_GEMMA4_E4B
        else -> TextRefinerEngine.REFINER_QWEN_05B
    }

    private fun describeDownloadTarget(target: DownloadTarget): Pair<String, String> {
        return when (target) {
            is DownloadTarget.Whisper -> {
                val hasSmall = CanarinhoEngineManager.MODEL_SMALL in target.models
                val hasTurbo = CanarinhoEngineManager.MODEL_TURBO in target.models
                val hasParakeet = CanarinhoEngineManager.MODEL_PARAKEET in target.models
                when {
                    hasParakeet -> "Parakeet TDT 0.6B v3 INT8" to "~640 MB"
                    hasSmall && hasTurbo -> "Whisper Small + Turbo" to "~1.04 GB"
                    hasSmall -> "Whisper Small INT8" to "~240 MB"
                    else -> "Whisper Turbo INT8" to "~800 MB"
                }
            }
            is DownloadTarget.Refiner -> {
                val mb = TextRefinerEngine.getApproxSizeMb(target.variant)
                val sizeStr = if (mb >= 1000) String.format(java.util.Locale.getDefault(), "~%.1f GB", mb / 1000f) else "~$mb MB"
                TextRefinerEngine.getDisplayName(target.variant) to sizeStr
            }
        }
    }

    private fun requestDownloadWithNetworkGuard(target: DownloadTarget) {
        val (name, size) = describeDownloadTarget(target)
        when (NetworkGuard.getNetworkState(this)) {
            NetworkGuard.NetworkState.UNMETERED_WIFI -> {
                startDownloadTarget(target)
            }
            NetworkGuard.NetworkState.OFFLINE -> {
                MaterialAlertDialogBuilder(this)
                    .setTitle(getString(R.string.net_offline_title))
                    .setMessage(getString(R.string.net_offline_message, name, size))
                    .setPositiveButton(getString(R.string.net_btn_wait_wifi)) { _, _ ->
                        enqueueForWifi(target)
                    }
                    .setNegativeButton(getString(R.string.net_btn_close), null)
                    .show()
            }
            NetworkGuard.NetworkState.METERED_OR_CELLULAR -> {
                // Confirmação 1 de 2
                MaterialAlertDialogBuilder(this)
                    .setTitle(getString(R.string.net_mobile_title_step1))
                    .setMessage(getString(R.string.net_mobile_message_step1, name, size))
                    .setPositiveButton(getString(R.string.net_btn_wait_wifi)) { _, _ ->
                        enqueueForWifi(target)
                    }
                    .setNeutralButton(getString(R.string.net_btn_use_mobile_step1)) { _, _ ->
                        showSecondMobileDataConfirmation(target, name, size)
                    }
                    .setNegativeButton(getString(R.string.lang_cancel), null)
                    .show()
            }
        }
    }

    private fun showSecondMobileDataConfirmation(target: DownloadTarget, name: String, size: String) {
        // Confirmação 2 de 2 (dupla segurança contra consumo acidental de dados móveis)
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.net_mobile_title_step2))
            .setMessage(getString(R.string.net_mobile_message_step2, name, size))
            .setPositiveButton(getString(R.string.net_btn_confirm_mobile_step2)) { _, _ ->
                startDownloadTarget(target)
            }
            .setNeutralButton(getString(R.string.net_btn_wait_wifi)) { _, _ ->
                enqueueForWifi(target)
            }
            .setNegativeButton(getString(R.string.lang_cancel), null)
            .show()
    }

    private fun startDownloadTarget(target: DownloadTarget) {
        val prefs = getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
        when (target) {
            is DownloadTarget.Whisper -> {
                if (isDownloading) return
                downloadModelsList(target.models, btnDownload, progressDownload, txtStatus) {
                    refreshModelStatus()
                    refreshHomeSummary()
                    sendBroadcast(Intent(CanarinhoEngineManager.ACTION_RELOAD_ENGINE).setPackage(packageName))
                    tryProcessWifiQueueIfConnected()
                }
            }
            is DownloadTarget.Refiner -> {
                if (isDownloadingRefiner) return
                downloadRefinerModel(target.variant, btnDownloadRefiner, progressRefiner, txtRefinerStatus) {
                    prefs.edit()
                        .putString(CanarinhoEngineManager.KEY_REFINER_VARIANT, target.variant)
                        .putBoolean(CanarinhoEngineManager.KEY_AI_REFINER_ENABLED, true)
                        .apply()
                    switchAiRefiner.isChecked = true
                    refreshRefinerStatus()
                    refreshHomeSummary()
                    sendBroadcast(Intent(CanarinhoEngineManager.ACTION_RELOAD_ENGINE).setPackage(packageName))
                    tryProcessWifiQueueIfConnected()
                }
            }
        }
    }

    private fun enqueueForWifi(target: DownloadTarget) {
        val prefs = getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
        when (target) {
            is DownloadTarget.Whisper -> {
                prefs.edit().putString(KEY_WIFI_QUEUE_WHISPER, target.models.joinToString(",")).apply()
            }
            is DownloadTarget.Refiner -> {
                prefs.edit().putString(KEY_WIFI_QUEUE_REFINER, target.variant).apply()
            }
        }
        val (name, _) = describeDownloadTarget(target)
        Toast.makeText(this, getString(R.string.toast_wifi_queued, name), Toast.LENGTH_LONG).show()
        refreshWifiQueueUi()
        ensureWifiWatcherRegistered()
    }

    private fun clearWifiQueue() {
        getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_WIFI_QUEUE_WHISPER)
            .remove(KEY_WIFI_QUEUE_REFINER)
            .apply()
        unregisterWifiWatcher()
        refreshWifiQueueUi()
    }

    private fun hasPendingWifiQueue(): Boolean {
        val prefs = getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
        val w = prefs.getString(KEY_WIFI_QUEUE_WHISPER, "") ?: ""
        val r = prefs.getString(KEY_WIFI_QUEUE_REFINER, "") ?: ""
        return w.isNotBlank() || r.isNotBlank()
    }

    private fun refreshWifiQueueUi() {
        val prefs = getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
        val wStr = prefs.getString(KEY_WIFI_QUEUE_WHISPER, "") ?: ""
        val rStr = prefs.getString(KEY_WIFI_QUEUE_REFINER, "") ?: ""

        val names = mutableListOf<String>()
        var approxMb = 0
        if (wStr.isNotBlank()) {
            val models = wStr.split(",").filter { it.isNotBlank() }
            if (CanarinhoEngineManager.MODEL_SMALL in models) {
                names.add("Whisper Small")
                approxMb += 240
            }
            if (CanarinhoEngineManager.MODEL_TURBO in models) {
                names.add("Whisper Turbo")
                approxMb += 800
            }
            if (CanarinhoEngineManager.MODEL_PARAKEET in models) {
                names.add("Parakeet TDT 0.6B v3")
                approxMb += 640
            }
        }
        if (rStr.isNotBlank()) {
            names.add(TextRefinerEngine.getDisplayName(rStr))
            approxMb += TextRefinerEngine.getApproxSizeMb(rStr)
        }

        if (names.isEmpty()) {
            cardWifiQueue.visibility = View.GONE
        } else {
            val sizeLabel = if (approxMb >= 1000) {
                String.format(java.util.Locale.getDefault(), "~%.2f GB", approxMb / 1000f)
            } else {
                "~$approxMb MB"
            }
            txtWifiQueueBody.text = getString(
                R.string.wifi_queue_banner_body,
                names.joinToString(" + "),
                sizeLabel
            )
            cardWifiQueue.visibility = View.VISIBLE
        }
    }

    private fun ensureWifiWatcherRegistered() {
        if (!hasPendingWifiQueue()) {
            unregisterWifiWatcher()
            return
        }
        if (NetworkGuard.isUnmeteredWifiAvailable(this)) {
            tryProcessWifiQueueIfConnected()
            return
        }
        if (wifiCallback == null) {
            wifiCallback = NetworkGuard.registerUnmeteredWifiCallback(this) {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        tryProcessWifiQueueIfConnected()
                    }
                }
            }
        }
    }

    private fun unregisterWifiWatcher() {
        NetworkGuard.unregisterCallback(this, wifiCallback)
        wifiCallback = null
    }

    private fun tryProcessWifiQueueIfConnected() {
        if (!hasPendingWifiQueue()) {
            unregisterWifiWatcher()
            refreshWifiQueueUi()
            return
        }
        if (!NetworkGuard.isUnmeteredWifiAvailable(this)) {
            refreshWifiQueueUi()
            return
        }

        val prefs = getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
        val wStr = prefs.getString(KEY_WIFI_QUEUE_WHISPER, "") ?: ""
        val rStr = prefs.getString(KEY_WIFI_QUEUE_REFINER, "") ?: ""

        var startedAny = false
        if (wStr.isNotBlank() && !isDownloading) {
            val models = wStr.split(",").filter { it.isNotBlank() }
            prefs.edit().remove(KEY_WIFI_QUEUE_WHISPER).apply()
            if (models.isNotEmpty()) {
                startedAny = true
                startDownloadTarget(DownloadTarget.Whisper(models))
            }
        }
        if (rStr.isNotBlank() && !isDownloadingRefiner) {
            prefs.edit().remove(KEY_WIFI_QUEUE_REFINER).apply()
            startedAny = true
            startDownloadTarget(DownloadTarget.Refiner(rStr))
        }

        if (startedAny) {
            Toast.makeText(this, getString(R.string.toast_wifi_connected_starting), Toast.LENGTH_SHORT).show()
        }
        refreshWifiQueueUi()
        if (!hasPendingWifiQueue()) {
            unregisterWifiWatcher()
        }
    }

    private fun refreshScreenReaderStatusUi(enabled: Boolean = CanarinhoEngineManager.isScreenReaderEnabled(this)) {
        if (!::txtScreenReaderStatus.isInitialized) return
        txtScreenReaderStatus.text = getString(
            if (enabled) R.string.screen_reader_status_on else R.string.screen_reader_status_off
        )
    }

    private fun refreshAdaptiveStatsUi() {
        if (!::txtAdaptiveStats.isInitialized) return
        val prefs = getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
        val model = prefs.getString("model_type", CanarinhoEngineManager.MODEL_TURBO)
            ?: CanarinhoEngineManager.MODEL_TURBO
        val lang = prefs.getString("language_code", "pt") ?: "pt"

        uiScope.launch(Dispatchers.IO) {
            val stats = AdaptiveAccelerator.getUiStats(this@MainActivity, model, lang)
            val sizeLabel = if (stats.dbSizeBytes >= 1024L * 1024L) {
                String.format(java.util.Locale.getDefault(), "%.2f MB", stats.dbSizeBytes / (1024f * 1024f))
            } else {
                String.format(java.util.Locale.getDefault(), "%.1f KB", stats.dbSizeBytes / 1024f)
            }
            val savedSec = (stats.totalMsSaved / 1000L).toInt()
            withContext(Dispatchers.Main) {
                txtAdaptiveStats.text = if (stats.enabled) {
                    getString(
                        R.string.adaptive_ml_stats_active,
                        sizeLabel,
                        stats.maxDbMb,
                        stats.learnedPatterns,
                        stats.learnedWords,
                        stats.llmSkips,
                        savedSec
                    )
                } else {
                    getString(
                        R.string.adaptive_ml_stats_off,
                        sizeLabel,
                        stats.learnedPatterns
                    )
                }
            }
        }
    }

    private fun showExportPasswordDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 20, 48, 8)
        }
        val inputPw = EditText(this).apply {
            hint = getString(R.string.adaptive_password_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        }
        val inputConfirm = EditText(this).apply {
            hint = getString(R.string.adaptive_password_confirm_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        }
        container.addView(inputPw)
        container.addView(inputConfirm)

        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.adaptive_dialog_export_title))
            .setMessage(getString(R.string.adaptive_dialog_export_msg))
            .setView(container)
            .setPositiveButton(getString(R.string.adaptive_dialog_confirm)) { _, _ ->
                val pw = inputPw.text?.toString() ?: ""
                val confirm = inputConfirm.text?.toString() ?: ""
                when {
                    pw.length < AdaptiveCrypto.MIN_PASSWORD_LENGTH -> {
                        Toast.makeText(this, getString(R.string.adaptive_err_password_short), Toast.LENGTH_SHORT).show()
                    }
                    pw != confirm -> {
                        Toast.makeText(this, getString(R.string.adaptive_err_password_mismatch), Toast.LENGTH_SHORT).show()
                    }
                    else -> {
                        pendingExportPassword = pw
                        exportDbLauncher.launch("canarinho-ml-backup.canarinhodb")
                    }
                }
            }
            .setNegativeButton(getString(R.string.lang_cancel), null)
            .show()
    }

    private fun performEncryptedExport(uri: Uri, password: String) {
        uiScope.launch(Dispatchers.IO) {
            try {
                val encrypted = AdaptiveAccelerator.exportEncryptedBackup(this@MainActivity, password)
                contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(encrypted)
                    out.flush()
                } ?: throw IOException("OutputStream unavailable")
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        this@MainActivity,
                        getString(R.string.adaptive_toast_export_ok),
                        Toast.LENGTH_LONG
                    ).show()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        this@MainActivity,
                        getString(R.string.adaptive_toast_export_err, e.message ?: ""),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun showImportPasswordDialog(uri: Uri) {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 20, 48, 8)
        }
        val inputPw = EditText(this).apply {
            hint = getString(R.string.adaptive_password_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        }
        container.addView(inputPw)

        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.adaptive_dialog_import_title))
            .setMessage(getString(R.string.adaptive_dialog_import_msg))
            .setView(container)
            .setPositiveButton(getString(R.string.adaptive_dialog_confirm)) { _, _ ->
                val pw = inputPw.text?.toString() ?: ""
                if (pw.isEmpty()) {
                    Toast.makeText(this, getString(R.string.adaptive_err_password_short), Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                performEncryptedImport(uri, pw)
            }
            .setNegativeButton(getString(R.string.lang_cancel), null)
            .show()
    }

    private fun performEncryptedImport(uri: Uri, password: String) {
        uiScope.launch(Dispatchers.IO) {
            try {
                val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IOException("InputStream unavailable")
                val summary = AdaptiveAccelerator.importEncryptedBackup(this@MainActivity, bytes, password)
                withContext(Dispatchers.Main) {
                    refreshAdaptiveStatsUi()
                    sendBroadcast(Intent(CanarinhoEngineManager.ACTION_RELOAD_ENGINE).setPackage(packageName))
                    Toast.makeText(
                        this@MainActivity,
                        getString(
                            R.string.adaptive_toast_import_ok,
                            summary.correctionsImported,
                            summary.vocabularyImported,
                            summary.profilesImported
                        ),
                        Toast.LENGTH_LONG
                    ).show()
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        this@MainActivity,
                        getString(R.string.adaptive_toast_import_wrong_pw),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun showClearAdaptiveDbDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.adaptive_dialog_clear_title))
            .setMessage(getString(R.string.adaptive_dialog_clear_msg))
            .setPositiveButton(getString(R.string.adaptive_btn_clear_confirm)) { _, _ ->
                uiScope.launch(Dispatchers.IO) {
                    AdaptiveAccelerator.clearLocalDatabase(this@MainActivity)
                    withContext(Dispatchers.Main) {
                        refreshAdaptiveStatsUi()
                        Toast.makeText(
                            this@MainActivity,
                            getString(R.string.adaptive_toast_cleared),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
            .setNegativeButton(getString(R.string.lang_cancel), null)
            .show()
    }

    // ==================== NAVEGAÇÃO & UI ====================

    private fun showTab(itemId: Int) {
        scrollHome.visibility = if (itemId == R.id.nav_home) View.VISIBLE else View.GONE
        scrollModels.visibility = if (itemId == R.id.nav_models) View.VISIBLE else View.GONE
        scrollHelp.visibility = if (itemId == R.id.nav_help) View.VISIBLE else View.GONE
        scrollAbout.visibility = if (itemId == R.id.nav_about) View.VISIBLE else View.GONE
    }

    private fun openExternalUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            Toast.makeText(this, getString(R.string.toast_browser_error), Toast.LENGTH_SHORT).show()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionStatus()
        refreshModelStatus()
        refreshRefinerStatus()
        refreshAdaptiveStatsUi()
        refreshLastTranscriptUi()
        refreshHomeSummary()
        refreshWifiQueueUi()
        ensureWifiWatcherRegistered()

        val prefs = getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
        syncLanguageSpinner(prefs.getString("language_code", "pt") ?: "pt")

        val hasMic = hasMicPermission()
        val hasOverlay = Settings.canDrawOverlays(this)
        if (pendingStartPill && hasMic && hasOverlay && !FloatingPillService.isRunning) {
            pendingStartPill = false
            launchFloatingPillService()
        } else if (pendingStartPill && (!hasMic || !hasOverlay)) {
            pendingStartPill = false
        }

        refreshPillSwitchUi()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refreshPermissionStatus()
        refreshHomeSummary()
        if (requestCode == 100 && pendingStartPill && hasMicPermission()) {
            startFloatingPillWithChecks()
        } else {
            refreshPillSwitchUi()
        }
    }

    private fun refreshHomeSummary() {
        val micStatus = getString(if (hasMicPermission()) R.string.summary_mic_ok else R.string.summary_mic_pending)
        val overlayStatus = getString(
            if (Settings.canDrawOverlays(this)) R.string.summary_overlay_ok else R.string.summary_overlay_pending
        )
        val modelMode = when {
            rbSmall.isChecked -> getString(R.string.summary_mode_small)
            rbParakeet.isChecked -> getString(R.string.summary_mode_parakeet)
            rbAuto.isChecked -> getString(R.string.summary_mode_hybrid)
            else -> getString(R.string.summary_mode_turbo)
        }
        val refinerInstalled = TextRefinerEngine.resolveInstalledModelFile(this) != null
        val aiStatus = when {
            !switchAiRefiner.isChecked -> getString(R.string.summary_ai_off)
            refinerInstalled -> getString(R.string.summary_ai_on)
            else -> getString(R.string.summary_ai_light)
        }
        txtHomeSummary.text = getString(R.string.summary_format, micStatus, overlayStatus, modelMode, aiStatus)
    }

    private fun getSavedLastTranscript(): String {
        return getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
            .getString(CanarinhoEngineManager.KEY_LAST_TRANSCRIPT, "") ?: ""
    }

    private fun refreshLastTranscriptUi() {
        val prefs = getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
        val text = getSavedLastTranscript()
        val modelUsed = prefs.getString(CanarinhoEngineManager.KEY_LAST_MODEL_USED, "") ?: ""
        val hasText = text.isNotBlank()
        txtLastTranscriptHeader.text = if (hasText && modelUsed.isNotBlank()) {
            getString(R.string.last_transcript_header_model, modelUsed.uppercase())
        } else {
            getString(R.string.last_transcript_header)
        }
        txtLastTranscript.text = if (hasText) text else getString(R.string.last_transcript_empty)
        btnCopyLast.isEnabled = hasText
        btnSendLast.isEnabled = hasText
    }

    private fun hasMicPermission(): Boolean {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun startFloatingPillWithChecks() {
        if (!hasMicPermission()) {
            pendingStartPill = true
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 100)
            refreshPillSwitchUi()
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            pendingStartPill = true
            Toast.makeText(this, getString(R.string.toast_grant_overlay), Toast.LENGTH_LONG).show()
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
            refreshPillSwitchUi()
            return
        }
        pendingStartPill = false
        launchFloatingPillService()
    }

    private fun launchFloatingPillService() {
        val prefs = getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean("pill_enabled", true).apply()
        val intent = Intent(this, FloatingPillService::class.java)
        ContextCompat.startForegroundService(this, intent)
        refreshPillSwitchUi(forceChecked = true)
    }

    private fun stopFloatingPill() {
        pendingStartPill = false
        val prefs = getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean("pill_enabled", false).apply()
        stopService(Intent(this, FloatingPillService::class.java))
        refreshPillSwitchUi(forceChecked = false)
    }

    private fun refreshPillSwitchUi(forceChecked: Boolean? = null) {
        val active = forceChecked ?: FloatingPillService.isRunning
        updatingSwitchProgrammatically = true
        switchFloatingPill.isChecked = active
        updatingSwitchProgrammatically = false
        txtPillStatus.text = getString(if (active) R.string.pill_status_active else R.string.pill_status_hidden)
    }

    private fun refreshPermissionStatus() {
        btnPermMic.text = getString(
            if (hasMicPermission()) R.string.btn_perm_mic_granted else R.string.btn_perm_mic_request
        )
        val hasOverlay = Settings.canDrawOverlays(this)
        btnPermOverlay.text = getString(
            if (hasOverlay) R.string.btn_perm_overlay_granted else R.string.btn_perm_overlay_request
        )
    }

    private fun syncLanguageSpinner(langCode: String) {
        val idx = dictationLanguages.indexOfFirst { it.second == langCode }.coerceAtLeast(0)
        if (spinnerLang.selectedItemPosition != idx) {
            spinnerLang.setSelection(idx, false)
        }
    }

    private fun refreshModelStatus() {
        if (isDownloading) return
        if (rbAuto.isChecked) {
            val hasSmall = WhisperEngine.isModelInstalled(this, CanarinhoEngineManager.MODEL_SMALL)
            val hasTurbo = WhisperEngine.isModelInstalled(this, CanarinhoEngineManager.MODEL_TURBO)
            val smallTag = if (hasSmall) "Small ✓" else "Small ✗"
            val turboTag = if (hasTurbo) "Turbo ✓" else "Turbo ✗"
            when {
                hasSmall && hasTurbo -> {
                    txtStatus.text = getString(R.string.status_hybrid_complete, smallTag, turboTag)
                    btnDownload.text = getString(R.string.btn_hybrid_reinstall)
                }
                hasSmall || hasTurbo -> {
                    val missing = if (!hasSmall) "SMALL (~240 MB)" else "TURBO (~800 MB)"
                    txtStatus.text = getString(R.string.status_hybrid_partial, smallTag, turboTag, missing)
                    btnDownload.text = getString(R.string.btn_download_missing, missing)
                }
                else -> {
                    txtStatus.text = getString(R.string.status_no_models)
                    btnDownload.text = getString(R.string.btn_download_both)
                }
            }
            return
        }

        if (rbParakeet.isChecked) {
            val installed = ParakeetEngine.isModelInstalled(this)
            val modelDir = ParakeetEngine.getModelDir(this)
            if (installed) {
                txtStatus.text = getString(R.string.status_model_installed, "PARAKEET TDT v3", modelDir.absolutePath)
                btnDownload.text = getString(R.string.btn_model_reinstall, "PARAKEET TDT v3")
            } else {
                txtStatus.text = getString(R.string.status_model_missing, "PARAKEET TDT v3")
                btnDownload.text = getString(R.string.btn_download_single, "PARAKEET TDT v3")
            }
            return
        }

        val selected = if (rbSmall.isChecked) CanarinhoEngineManager.MODEL_SMALL else CanarinhoEngineManager.MODEL_TURBO
        val installed = WhisperEngine.isModelInstalled(this, selected)
        val modelDir = WhisperEngine.getModelDir(this, selected)
        if (installed) {
            txtStatus.text = getString(R.string.status_model_installed, selected.uppercase(), modelDir.absolutePath)
            btnDownload.text = getString(R.string.btn_model_reinstall, selected.uppercase())
        } else {
            txtStatus.text = getString(R.string.status_model_missing, selected.uppercase())
            btnDownload.text = getString(R.string.btn_download_single, selected.uppercase())
        }
    }

    private fun refreshRefinerStatus() {
        if (isDownloadingRefiner) return
        val variant = selectedRefinerVariant()
        val label = TextRefinerEngine.getDisplayName(variant)
        val installed = TextRefinerEngine.isRefinerInstalled(this, variant)
        if (installed) {
            val activeText = getString(
                if (switchAiRefiner.isChecked) R.string.refiner_active_suffix else R.string.refiner_disabled_suffix
            )
            txtRefinerStatus.text = getString(R.string.status_refiner_installed, label, activeText)
            btnDownloadRefiner.text = getString(R.string.btn_refiner_reinstall, label)
        } else {
            txtRefinerStatus.text = getString(R.string.status_refiner_missing, label)
            btnDownloadRefiner.text = getString(R.string.btn_download_refiner_named, label)
        }
    }

    // ==================== HISTÓRICO LOCAL & RE-TRANSCRIÇÃO ====================

    private fun showDictationHistoryDialog() {
        uiScope.launch(Dispatchers.IO) {
            val entries = DictationHistoryStore.listEntries(this@MainActivity)
            withContext(Dispatchers.Main) {
                if (entries.isEmpty()) {
                    MaterialAlertDialogBuilder(this@MainActivity)
                        .setTitle(getString(R.string.history_dialog_title))
                        .setMessage(getString(R.string.history_dialog_empty))
                        .setPositiveButton(android.R.string.ok, null)
                        .show()
                    return@withContext
                }

                val df = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.getDefault())
                val labels = entries.map { e ->
                    val star = if (e.starred) "★ " else ""
                    val preview = e.finalText.replace("\n", " ").take(64)
                    val audioTag = if (e.hasAudio) "🎙" else "📝"
                    "$star$audioTag [${df.format(java.util.Date(e.timestampMs))} · ${e.modelUsed.uppercase()}]\n$preview"
                }.toTypedArray()

                MaterialAlertDialogBuilder(this@MainActivity)
                    .setTitle(getString(R.string.history_dialog_title))
                    .setItems(labels) { _, which ->
                        showHistoryEntryActionsDialog(entries[which])
                    }
                    .setNeutralButton(getString(R.string.history_btn_clear)) { _, _ ->
                        uiScope.launch(Dispatchers.IO) {
                            DictationHistoryStore.clearAll(this@MainActivity)
                            withContext(Dispatchers.Main) {
                                Toast.makeText(
                                    this@MainActivity,
                                    getString(R.string.history_toast_cleared),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }
                    .setNegativeButton(getString(R.string.lang_cancel), null)
                    .show()
            }
        }
    }

    private fun showHistoryEntryActionsDialog(entry: DictationHistoryStore.Entry) {
        val actions = arrayOf(
            getString(R.string.history_action_copy),
            getString(if (entry.starred) R.string.history_action_unstar else R.string.history_action_star),
            getString(R.string.history_action_retranscribe)
        )
        MaterialAlertDialogBuilder(this)
            .setTitle("${entry.modelUsed.uppercase()} · ${String.format(java.util.Locale.getDefault(), "%.1fs", entry.durationSec)}")
            .setItems(actions) { _, idx ->
                when (idx) {
                    0 -> {
                        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("Canarinho", entry.finalText))
                        Toast.makeText(this, getString(R.string.toast_copied_clipboard), Toast.LENGTH_SHORT).show()
                    }
                    1 -> {
                        uiScope.launch(Dispatchers.IO) {
                            DictationHistoryStore.toggleStar(this@MainActivity, entry.id)
                            withContext(Dispatchers.Main) { showDictationHistoryDialog() }
                        }
                    }
                    2 -> {
                        if (!entry.hasAudio) {
                            Toast.makeText(this, getString(R.string.history_retranscribe_no_audio), Toast.LENGTH_SHORT).show()
                        } else {
                            showRetranscribeModelPicker(entry)
                        }
                    }
                }
            }
            .setNegativeButton(getString(R.string.lang_cancel), null)
            .show()
    }

    private fun showRetranscribeModelPicker(entry: DictationHistoryStore.Entry) {
        val available = mutableListOf<Pair<String, String>>()
        if (ParakeetEngine.isModelInstalled(this)) {
            available.add("Parakeet TDT 0.6B v3" to CanarinhoEngineManager.MODEL_PARAKEET)
        }
        if (WhisperEngine.isModelInstalled(this, CanarinhoEngineManager.MODEL_TURBO)) {
            available.add("Whisper Turbo" to CanarinhoEngineManager.MODEL_TURBO)
        }
        if (WhisperEngine.isModelInstalled(this, CanarinhoEngineManager.MODEL_SMALL)) {
            available.add("Whisper Small" to CanarinhoEngineManager.MODEL_SMALL)
        }
        if (available.isEmpty()) {
            Toast.makeText(this, getString(R.string.history_retranscribe_no_models), Toast.LENGTH_SHORT).show()
            return
        }

        val names = available.map { it.first }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.history_retranscribe_title))
            .setItems(names) { _, idx ->
                val (label, modelKey) = available[idx]
                Toast.makeText(this, getString(R.string.history_retranscribe_running, label), Toast.LENGTH_SHORT).show()
                uiScope.launch {
                    val res = CanarinhoEngineManager.retranscribeHistoryEntry(
                        context = this@MainActivity,
                        entryId = entry.id,
                        overrideModelType = modelKey
                    )
                    if (res != null && res.text.isNotBlank()) {
                        refreshLastTranscriptUi()
                        Toast.makeText(
                            this@MainActivity,
                            getString(R.string.history_retranscribe_done, label),
                            Toast.LENGTH_LONG
                        ).show()
                    } else {
                        Toast.makeText(
                            this@MainActivity,
                            getString(R.string.history_retranscribe_no_audio),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
            .setNegativeButton(getString(R.string.lang_cancel), null)
            .show()
    }

    private fun downloadRefinerModel(
        variant: String,
        btn: Button,
        bar: ProgressBar,
        status: TextView,
        onComplete: () -> Unit
    ) {
        isDownloadingRefiner = true
        btn.isEnabled = false
        bar.visibility = View.VISIBLE
        bar.progress = 0

        val outFile = TextRefinerEngine.getRefinerFile(this, variant).apply {
            parentFile?.mkdirs()
        }
        val urlStr = TextRefinerEngine.getDownloadUrl(variant)
        val label = TextRefinerEngine.getDisplayName(variant)

        uiScope.launch(Dispatchers.IO) {
            val tmpFile = File(outFile.parentFile, "${outFile.name}.tmp")
            try {
                withContext(Dispatchers.Main) {
                    status.text = getString(R.string.download_refiner_start, label)
                }
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 20000
                    readTimeout = 45000
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw IOException("HTTP $code")
                }
                val total = conn.contentLengthLong
                var lastPct = -1
                conn.inputStream.use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        val buf = ByteArray(32768)
                        var downloaded = 0L
                        var read: Int
                        while (input.read(buf).also { read = it } != -1) {
                            output.write(buf, 0, read)
                            downloaded += read
                            if (total > 0L) {
                                val pct = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    val mbDone = (downloaded / (1024 * 1024)).toInt()
                                    val mbTotal = (total / (1024 * 1024)).toInt()
                                    withContext(Dispatchers.Main) {
                                        bar.progress = pct
                                        status.text = getString(
                                            R.string.download_refiner_progress,
                                            label,
                                            pct,
                                            mbDone,
                                            mbTotal
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (outFile.exists()) outFile.delete()
                if (!tmpFile.renameTo(outFile)) {
                    tmpFile.copyTo(outFile, overwrite = true)
                    tmpFile.delete()
                }
                withContext(Dispatchers.Main) {
                    isDownloadingRefiner = false
                    btn.isEnabled = true
                    bar.visibility = View.GONE
                    onComplete()
                }
            } catch (e: Exception) {
                if (tmpFile.exists()) tmpFile.delete()
                withContext(Dispatchers.Main) {
                    isDownloadingRefiner = false
                    btn.isEnabled = true
                    bar.visibility = View.GONE
                    status.text = getString(R.string.download_refiner_error, e.message ?: "")
                }
            }
        }
    }

    private fun downloadModelsList(
        models: List<String>,
        btn: Button,
        bar: ProgressBar,
        status: TextView,
        onComplete: () -> Unit
    ) {
        isDownloading = true
        btn.isEnabled = false
        bar.visibility = View.VISIBLE
        bar.progress = 0

        val allFiles = mutableListOf<Triple<String, String, File>>()
        for (modelType in models) {
            if (modelType == CanarinhoEngineManager.MODEL_PARAKEET) {
                val targetDir = ParakeetEngine.getModelDir(this).apply { mkdirs() }
                val baseHf = ParakeetEngine.HF_BASE_URL
                allFiles.add(Triple("PARAKEET", "$baseHf/${ParakeetEngine.FILE_TOKENS}", File(targetDir, ParakeetEngine.FILE_TOKENS)))
                allFiles.add(Triple("PARAKEET", "$baseHf/${ParakeetEngine.FILE_BPE_VOCAB}", File(targetDir, ParakeetEngine.FILE_BPE_VOCAB)))
                allFiles.add(Triple("PARAKEET", "$baseHf/${ParakeetEngine.FILE_DECODER}", File(targetDir, ParakeetEngine.FILE_DECODER)))
                allFiles.add(Triple("PARAKEET", "$baseHf/${ParakeetEngine.FILE_JOINER}", File(targetDir, ParakeetEngine.FILE_JOINER)))
                allFiles.add(Triple("PARAKEET", "$baseHf/${ParakeetEngine.FILE_ENCODER}", File(targetDir, ParakeetEngine.FILE_ENCODER)))
                continue
            }
            val targetDir = WhisperEngine.getModelDir(this, modelType).apply { mkdirs() }
            val baseHf = if (modelType == CanarinhoEngineManager.MODEL_SMALL) {
                "https://huggingface.co/csukuangfj/sherpa-onnx-whisper-small/resolve/main"
            } else {
                "https://huggingface.co/csukuangfj/sherpa-onnx-whisper-turbo/resolve/main"
            }
            val prefix = if (modelType == CanarinhoEngineManager.MODEL_SMALL) "small" else "turbo"
            allFiles.add(Triple(modelType.uppercase(), "$baseHf/$prefix-tokens.txt", File(targetDir, WhisperEngine.FILE_TOKENS)))
            allFiles.add(Triple(modelType.uppercase(), "$baseHf/$prefix-encoder.int8.onnx", File(targetDir, WhisperEngine.FILE_ENCODER)))
            allFiles.add(Triple(modelType.uppercase(), "$baseHf/$prefix-decoder.int8.onnx", File(targetDir, WhisperEngine.FILE_DECODER)))
        }

        uiScope.launch(Dispatchers.IO) {
            var currentTmp: File? = null
            try {
                for ((idx, item) in allFiles.withIndex()) {
                    val (label, urlStr, outFile) = item
                    val tmpFile = File(outFile.parentFile, "${outFile.name}.tmp")
                    currentTmp = tmpFile
                    withContext(Dispatchers.Main) {
                        bar.progress = 0
                        status.text = getString(
                            R.string.download_whisper_progress,
                            label,
                            idx + 1,
                            allFiles.size,
                            outFile.name
                        )
                    }
                    val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = true
                        connectTimeout = 15000
                        readTimeout = 30000
                    }
                    val code = conn.responseCode
                    if (code !in 200..299) {
                        throw IOException("HTTP $code")
                    }
                    val total = conn.contentLengthLong
                    conn.inputStream.use { input ->
                        FileOutputStream(tmpFile).use { output ->
                            val buf = ByteArray(16384)
                            var downloaded = 0L
                            var read: Int
                            while (input.read(buf).also { read = it } != -1) {
                                output.write(buf, 0, read)
                                downloaded += read
                                if (total > 0L) {
                                    val pct = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                                    withContext(Dispatchers.Main) { bar.progress = pct }
                                }
                            }
                        }
                    }
                    if (outFile.exists()) outFile.delete()
                    if (!tmpFile.renameTo(outFile)) {
                        tmpFile.copyTo(outFile, overwrite = true)
                        tmpFile.delete()
                    }
                    currentTmp = null
                }
                withContext(Dispatchers.Main) {
                    isDownloading = false
                    btn.isEnabled = true
                    bar.visibility = View.GONE
                    onComplete()
                }
            } catch (e: Exception) {
                currentTmp?.let { if (it.exists()) it.delete() }
                withContext(Dispatchers.Main) {
                    isDownloading = false
                    btn.isEnabled = true
                    bar.visibility = View.GONE
                    status.text = getString(R.string.download_error, e.message ?: "")
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterWifiWatcher()
        try {
            unregisterReceiver(stateReceiver)
        } catch (_: Exception) {
        }
        uiScope.cancel()
    }

    companion object {
        private const val KEY_SELECTED_TAB = "selected_tab"
        private const val KEY_WIFI_QUEUE_WHISPER = "wifi_queue_whisper_models"
        private const val KEY_WIFI_QUEUE_REFINER = "wifi_queue_refiner_variant"

        private const val GITHUB_REPO_URL = "https://github.com/paulohcprado/canarinho"
        private const val GITHUB_ISSUES_URL = "https://github.com/paulohcprado/canarinho/issues"
        private const val GITHUB_NEW_ISSUE_URL = "https://github.com/paulohcprado/canarinho/issues/new/choose"
        private const val GITHUB_PULLS_URL = "https://github.com/paulohcprado/canarinho/pulls"
        private const val GITHUB_WIKI_URL = "https://github.com/paulohcprado/canarinho/wiki"
    }
}
