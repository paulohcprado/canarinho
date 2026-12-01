package com.pcestari.flowlocal

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.switchmaterial.SwitchMaterial
import com.pcestari.flowlocal.ai.CanarinhoEngineManager
import com.pcestari.flowlocal.ai.TextRefinerEngine
import com.pcestari.flowlocal.ai.WhisperEngine
import com.pcestari.flowlocal.service.FloatingPillService
import com.pcestari.flowlocal.util.HardwareProfiler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : AppCompatActivity() {

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var isDownloading = false
    private var isDownloadingRefiner = false
    private var pendingStartPill = false
    private var updatingSwitchProgrammatically = false

    private lateinit var bottomNav: BottomNavigationView
    private lateinit var scrollHome: ScrollView
    private lateinit var scrollModels: ScrollView
    private lateinit var scrollHelp: ScrollView
    private lateinit var scrollAbout: ScrollView

    private lateinit var switchFloatingPill: SwitchMaterial
    private lateinit var switchAutoStartBoot: SwitchMaterial
    private lateinit var switchAiRefiner: SwitchMaterial
    private lateinit var txtPillStatus: TextView
    private lateinit var txtHomeSummary: TextView
    private lateinit var txtLastTranscriptHeader: TextView
    private lateinit var txtLastTranscript: TextView
    private lateinit var btnCopyLast: Button
    private lateinit var btnSendLast: Button
    private lateinit var btnPermMic: Button
    private lateinit var btnPermOverlay: Button
    private lateinit var spinnerLang: Spinner
    private lateinit var rbSmall: RadioButton
    private lateinit var rbTurbo: RadioButton
    private lateinit var rbAuto: RadioButton
    private lateinit var btnDownload: Button
    private lateinit var txtStatus: TextView
    private lateinit var rbRefiner05b: RadioButton
    private lateinit var rbRefiner15b: RadioButton
    private lateinit var btnDownloadRefiner: Button
    private lateinit var txtRefinerStatus: TextView

    private val languages = listOf(
        "Português (Rápido / Fixo)" to "pt",
        "Inglês / English (Rápido / Fixo)" to "en",
        "Espanhol / Español (Rápido / Fixo)" to "es",
        "Automático (Detecta idioma falado)" to "auto"
    )

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                CanarinhoEngineManager.ACTION_PILL_STATE_CHANGED -> {
                    refreshPillSwitchUi()
                    refreshHomeSummary()
                }
                CanarinhoEngineManager.ACTION_LAST_TRANSCRIPT_UPDATED -> refreshLastTranscriptUi()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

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
        showTab(R.id.nav_home)

        val prefs = getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
        val hw = HardwareProfiler.analyze(this)

        val versionName = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "0.11-alpha"
        } catch (_: Exception) {
            "0.11-alpha"
        }
        findViewById<TextView>(R.id.txt_app_title).text = "Canarinho v$versionName"
        findViewById<TextView>(R.id.txt_about_version).text = "Versão $versionName • Licença MIT • Código Aberto"
        findViewById<TextView>(R.id.txt_hw_info).text =
            "Chip: ${hw.socName} • ${hw.cpuCores} núcleos • ${hw.ramGb} GB RAM (${hw.optimalThreads} threads)"

        // Aba Início
        switchFloatingPill = findViewById(R.id.switch_floating_pill)
        switchAutoStartBoot = findViewById(R.id.switch_auto_start_boot)
        txtPillStatus = findViewById(R.id.txt_pill_status)
        txtHomeSummary = findViewById(R.id.txt_home_summary)
        txtLastTranscriptHeader = findViewById(R.id.txt_last_transcript_header)
        txtLastTranscript = findViewById(R.id.txt_last_transcript)
        btnCopyLast = findViewById(R.id.btn_copy_last)
        btnSendLast = findViewById(R.id.btn_send_last)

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
                Toast.makeText(this, "Texto copiado para a área de transferência!", Toast.LENGTH_SHORT).show()
            }
        }

        btnSendLast.setOnClickListener {
            val text = getSavedLastTranscript()
            if (text.isNotBlank()) {
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                startActivity(Intent.createChooser(sendIntent, "Enviar transcrição"))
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
                Toast.makeText(this, "Botão flutuante já está ativo na tela!", Toast.LENGTH_SHORT).show()
            }
        }

        rbSmall = findViewById(R.id.rb_small)
        rbTurbo = findViewById(R.id.rb_turbo)
        rbAuto = findViewById(R.id.rb_auto)
        btnDownload = findViewById(R.id.btn_download_model)
        val progressDownload = findViewById<ProgressBar>(R.id.progress_download)
        txtStatus = findViewById(R.id.txt_model_status)

        val savedModel = prefs.getString("model_type", hw.recommendedModel) ?: hw.recommendedModel
        when (savedModel) {
            CanarinhoEngineManager.MODEL_SMALL -> rbSmall.isChecked = true
            CanarinhoEngineManager.MODEL_AUTO -> rbAuto.isChecked = true
            else -> rbTurbo.isChecked = true
        }

        refreshModelStatus()

        findViewById<RadioGroup>(R.id.radio_model).setOnCheckedChangeListener { _, checkedId ->
            val selected = when (checkedId) {
                R.id.rb_small -> CanarinhoEngineManager.MODEL_SMALL
                R.id.rb_auto -> CanarinhoEngineManager.MODEL_AUTO
                else -> CanarinhoEngineManager.MODEL_TURBO
            }
            prefs.edit().putString("model_type", selected).apply()
            refreshModelStatus()
            refreshHomeSummary()
            val ready = when (selected) {
                CanarinhoEngineManager.MODEL_AUTO ->
                    WhisperEngine.isModelInstalled(this, CanarinhoEngineManager.MODEL_SMALL) ||
                        WhisperEngine.isModelInstalled(this, CanarinhoEngineManager.MODEL_TURBO)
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
            downloadModelsList(modelsToDownload, btnDownload, progressDownload, txtStatus) {
                refreshModelStatus()
                refreshHomeSummary()
                sendBroadcast(Intent(CanarinhoEngineManager.ACTION_RELOAD_ENGINE).setPackage(packageName))
            }
        }

        // Corretor Contextual Offline (Qwen 2.5 via MediaPipe)
        switchAiRefiner = findViewById(R.id.switch_ai_refiner)
        rbRefiner05b = findViewById(R.id.rb_refiner_05b)
        rbRefiner15b = findViewById(R.id.rb_refiner_15b)
        btnDownloadRefiner = findViewById(R.id.btn_download_refiner)
        val progressRefiner = findViewById<ProgressBar>(R.id.progress_refiner_download)
        txtRefinerStatus = findViewById(R.id.txt_refiner_status)
        val editCustomContext = findViewById<EditText>(R.id.edit_custom_context)

        switchAiRefiner.isChecked = prefs.getBoolean(CanarinhoEngineManager.KEY_AI_REFINER_ENABLED, true)
        val savedRefinerVariant = prefs.getString(
            CanarinhoEngineManager.KEY_REFINER_VARIANT,
            if (hw.ramGb >= 10) TextRefinerEngine.REFINER_QWEN_15B else TextRefinerEngine.REFINER_QWEN_05B
        ) ?: TextRefinerEngine.REFINER_QWEN_05B
        if (savedRefinerVariant == TextRefinerEngine.REFINER_QWEN_15B) {
            rbRefiner15b.isChecked = true
        } else {
            rbRefiner05b.isChecked = true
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
            val variant = if (checkedId == R.id.rb_refiner_15b) {
                TextRefinerEngine.REFINER_QWEN_15B
            } else {
                TextRefinerEngine.REFINER_QWEN_05B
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
            val variant = if (rbRefiner15b.isChecked) {
                TextRefinerEngine.REFINER_QWEN_15B
            } else {
                TextRefinerEngine.REFINER_QWEN_05B
            }
            downloadRefinerModel(variant, btnDownloadRefiner, progressRefiner, txtRefinerStatus) {
                prefs.edit()
                    .putString(CanarinhoEngineManager.KEY_REFINER_VARIANT, variant)
                    .putBoolean(CanarinhoEngineManager.KEY_AI_REFINER_ENABLED, true)
                    .apply()
                switchAiRefiner.isChecked = true
                refreshRefinerStatus()
                refreshHomeSummary()
                sendBroadcast(Intent(CanarinhoEngineManager.ACTION_RELOAD_ENGINE).setPackage(packageName))
            }
        }

        refreshRefinerStatus()

        // Idioma
        spinnerLang = findViewById(R.id.spinner_language)
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, languages.map { it.first })
        spinnerLang.adapter = adapter
        syncLanguageSpinner(prefs.getString("language_code", "pt") ?: "pt")

        spinnerLang.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val code = languages[position].second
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
        txtSize.text = "Tamanho do botão: ${savedSize} dp"

        seekSize.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                val dp = 36 + progress
                txtSize.text = "Tamanho do botão: ${dp} dp"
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
        txtAlpha.text = "Opacidade: ${savedAlpha}%"

        seekAlpha.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                val pct = 20 + progress
                txtAlpha.text = "Opacidade: ${pct}%"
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(stateReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(stateReceiver, filter)
        }
    }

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
            Toast.makeText(this, "Não foi possível abrir o navegador.", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionStatus()
        refreshModelStatus()
        refreshRefinerStatus()
        refreshLastTranscriptUi()
        refreshHomeSummary()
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
        val micStatus = if (hasMicPermission()) "Microfone ✓" else "Microfone pendente"
        val overlayStatus = if (Settings.canDrawOverlays(this)) "Sobreposição ✓" else "Sobreposição pendente"
        val modelMode = when {
            rbSmall.isChecked -> "Whisper Small"
            rbAuto.isChecked -> "Modo Híbrido (Small + Turbo)"
            else -> "Whisper Turbo"
        }
        val refinerInstalled = TextRefinerEngine.resolveInstalledModelFile(this) != null
        val aiStatus = when {
            !switchAiRefiner.isChecked -> "Corretor IA desligado"
            refinerInstalled -> "Corretor IA local ✓"
            else -> "Limpeza leve ativa"
        }
        txtHomeSummary.text = "$micStatus • $overlayStatus\nMotor: $modelMode • $aiStatus"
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
            "Última Transcrição • ${modelUsed.uppercase()}"
        } else {
            "Última Transcrição"
        }
        txtLastTranscript.text = if (hasText) {
            text
        } else {
            "Toque no botão flutuante para gravar. O texto transcrito ficará disponível aqui e na sua área de transferência."
        }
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
            Toast.makeText(
                this,
                "Conceda permissão de sobreposição para exibir o botão flutuante.",
                Toast.LENGTH_LONG
            ).show()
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
        txtPillStatus.text = if (active) {
            "Ativo na tela • copia para a área de transferência e exibe o atalho 'Enviar'. Segure a pílula por 1s ou toque no bloco das Configurações Rápidas para ocultar."
        } else {
            "Oculto • ative aqui ou pelo bloco 'Pílula Canarinho' nas Configurações Rápidas quando quiser ditar."
        }
    }

    private fun refreshPermissionStatus() {
        btnPermMic.text = if (hasMicPermission()) "Microfone Permitido ✓" else "Permitir Microfone"
        val hasOverlay = Settings.canDrawOverlays(this)
        btnPermOverlay.text = if (hasOverlay) {
            "Sobreposição Permitida ✓ (Botão Flutuante)"
        } else {
            "Permitir Sobreposição (Botão Flutuante)"
        }
    }

    private fun syncLanguageSpinner(langCode: String) {
        val idx = languages.indexOfFirst { it.second == langCode }.coerceAtLeast(0)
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
                    txtStatus.text = "Status: Modo Híbrido completo ($smallTag • $turboTag)!\nComandos curtos usam Small; frases longas/complexas usam Turbo."
                    btnDownload.text = "Modelos Small + Turbo Instalados (Rebaixar)"
                }
                hasSmall || hasTurbo -> {
                    val missing = if (!hasSmall) "SMALL (~240 MB)" else "TURBO (~800 MB)"
                    txtStatus.text = "Status: Modo Híbrido parcial ($smallTag • $turboTag). Baixe o $missing para alternância completa."
                    btnDownload.text = "Baixar Modelo Faltante ($missing)"
                }
                else -> {
                    txtStatus.text = "Status: Nenhum modelo instalado. Toque acima para baixar Small + Turbo."
                    btnDownload.text = "Baixar Modelos Small + Turbo"
                }
            }
            return
        }

        val selected = if (rbSmall.isChecked) CanarinhoEngineManager.MODEL_SMALL else CanarinhoEngineManager.MODEL_TURBO
        val installed = WhisperEngine.isModelInstalled(this, selected)
        val modelDir = WhisperEngine.getModelDir(this, selected)
        if (installed) {
            txtStatus.text = "Status: Modelo ${selected.uppercase()} instalado e ativo!\nPasta: ${modelDir.absolutePath}"
            btnDownload.text = "Modelo ${selected.uppercase()} Já Instalado (Rebaixar)"
        } else {
            txtStatus.text = "Status: Modelo ${selected.uppercase()} não encontrado. Toque acima para baixar (sem permissão de armazenamento)."
            btnDownload.text = "Baixar Modelo ${selected.uppercase()}"
        }
    }

    private fun refreshRefinerStatus() {
        if (isDownloadingRefiner) return
        val variant = if (rbRefiner15b.isChecked) {
            TextRefinerEngine.REFINER_QWEN_15B
        } else {
            TextRefinerEngine.REFINER_QWEN_05B
        }
        val label = if (variant == TextRefinerEngine.REFINER_QWEN_15B) "Qwen 2.5 1.5B" else "Qwen 2.5 0.5B"
        val installed = TextRefinerEngine.isRefinerInstalled(this, variant)
        if (installed) {
            val activeText = if (switchAiRefiner.isChecked) "ativo!" else "instalado (desligado acima)."
            txtRefinerStatus.text = "Status: Corretor IA $label $activeText"
            btnDownloadRefiner.text = "$label Já Instalado (Rebaixar)"
        } else {
            txtRefinerStatus.text = "Status: Corretor IA $label não instalado (usando apenas limpeza básica)."
            btnDownloadRefiner.text = "Baixar $label Offline"
        }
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
        val label = if (variant == TextRefinerEngine.REFINER_QWEN_15B) "Qwen 2.5 1.5B" else "Qwen 2.5 0.5B"

        uiScope.launch(Dispatchers.IO) {
            try {
                val tmpFile = File(outFile.parentFile, "${outFile.name}.tmp")
                withContext(Dispatchers.Main) {
                    status.text = "Baixando $label (0%)..."
                }
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 20000
                    readTimeout = 45000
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
                                    val mbDone = downloaded / (1024 * 1024)
                                    val mbTotal = total / (1024 * 1024)
                                    withContext(Dispatchers.Main) {
                                        bar.progress = pct
                                        status.text = "Baixando $label: $pct% ($mbDone / $mbTotal MB)..."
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
                withContext(Dispatchers.Main) {
                    isDownloadingRefiner = false
                    btn.isEnabled = true
                    bar.visibility = View.GONE
                    status.text = "Erro ao baixar corretor IA: ${e.message}."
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
            try {
                for ((idx, item) in allFiles.withIndex()) {
                    val (label, urlStr, outFile) = item
                    val tmpFile = File(outFile.parentFile, "${outFile.name}.tmp")
                    withContext(Dispatchers.Main) {
                        bar.progress = 0
                        status.text = "Baixando $label • arquivo ${idx + 1}/${allFiles.size} (${outFile.name})..."
                    }
                    val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = true
                        connectTimeout = 15000
                        readTimeout = 30000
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
                }
                withContext(Dispatchers.Main) {
                    isDownloading = false
                    btn.isEnabled = true
                    bar.visibility = View.GONE
                    onComplete()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    isDownloading = false
                    btn.isEnabled = true
                    bar.visibility = View.GONE
                    status.text = "Erro ao baixar: ${e.message}. Verifique sua conexão com a internet."
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            unregisterReceiver(stateReceiver)
        } catch (_: Exception) {
        }
        uiScope.cancel()
    }

    companion object {
        private const val GITHUB_REPO_URL = "https://github.com/paulohcprado/canarinho"
        private const val GITHUB_ISSUES_URL = "https://github.com/paulohcprado/canarinho/issues"
        private const val GITHUB_NEW_ISSUE_URL = "https://github.com/paulohcprado/canarinho/issues/new/choose"
        private const val GITHUB_PULLS_URL = "https://github.com/paulohcprado/canarinho/pulls"
        private const val GITHUB_WIKI_URL = "https://github.com/paulohcprado/canarinho/wiki"
    }
}
