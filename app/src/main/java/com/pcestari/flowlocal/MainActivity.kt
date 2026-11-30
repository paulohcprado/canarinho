package com.pcestari.flowlocal

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.material.switchmaterial.SwitchMaterial
import com.pcestari.flowlocal.ai.CanarinhoEngineManager
import com.pcestari.flowlocal.ai.WhisperEngine
import com.pcestari.flowlocal.service.CanarinhoInputMethodService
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
    private var pendingStartPill = false
    private var updatingSwitchProgrammatically = false

    private lateinit var switchFloatingPill: SwitchMaterial
    private lateinit var switchAutoRecord: SwitchMaterial
    private lateinit var switchAutoReturn: SwitchMaterial
    private lateinit var txtPillStatus: TextView
    private lateinit var btnPermMic: Button
    private lateinit var btnEnableIme: Button
    private lateinit var btnPermOverlay: Button
    private lateinit var spinnerLang: Spinner
    private lateinit var rbSmall: RadioButton
    private lateinit var rbTurbo: RadioButton
    private lateinit var btnDownload: Button
    private lateinit var txtStatus: TextView

    private val languages = listOf(
        "Português (Rápido / Fixo)" to "pt",
        "Inglês / English (Rápido / Fixo)" to "en",
        "Espanhol / Español (Rápido / Fixo)" to "es",
        "Automático (Detecta idioma falado)" to "auto"
    )

    private val pillStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == CanarinhoEngineManager.ACTION_PILL_STATE_CHANGED) {
                refreshPillSwitchUi()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val prefs = getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
        val hw = HardwareProfiler.analyze(this)

        val versionName = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "0.11-alpha"
        } catch (_: Exception) {
            "0.11-alpha"
        }
        findViewById<TextView>(R.id.txt_app_title).text = "Canarinho v$versionName"

        findViewById<TextView>(R.id.txt_hw_info).text =
            "Chip: ${hw.socName} • ${hw.cpuCores} núcleos • ${hw.ramGb} GB RAM (${hw.optimalThreads} threads)"

        switchFloatingPill = findViewById(R.id.switch_floating_pill)
        switchAutoRecord = findViewById(R.id.switch_auto_record)
        switchAutoReturn = findViewById(R.id.switch_auto_return)
        txtPillStatus = findViewById(R.id.txt_pill_status)

        switchAutoRecord.isChecked = prefs.getBoolean(CanarinhoInputMethodService.KEY_AUTO_RECORD, true)
        switchAutoReturn.isChecked = prefs.getBoolean(CanarinhoInputMethodService.KEY_AUTO_RETURN, true)

        switchAutoRecord.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean(CanarinhoInputMethodService.KEY_AUTO_RECORD, isChecked).apply()
        }

        switchAutoReturn.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean(CanarinhoInputMethodService.KEY_AUTO_RETURN, isChecked).apply()
            sendBroadcast(Intent(CanarinhoEngineManager.ACTION_UPDATE_UI).setPackage(packageName))
        }
        btnPermMic = findViewById(R.id.btn_perm_mic)
        btnEnableIme = findViewById(R.id.btn_enable_ime)
        val btnSelectIme = findViewById<Button>(R.id.btn_select_ime)
        btnPermOverlay = findViewById(R.id.btn_perm_overlay)

        switchFloatingPill.setOnCheckedChangeListener { _, isChecked ->
            if (updatingSwitchProgrammatically) return@setOnCheckedChangeListener
            if (isChecked) {
                startFloatingPillWithChecks()
            } else {
                stopFloatingPill()
            }
        }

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
                Toast.makeText(
                    this,
                    "Botão flutuante já está ativo na tela!",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        btnEnableIme.setOnClickListener {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }

        btnSelectIme.setOnClickListener {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        }

        // Seletor de Modelo (Small vs Turbo)
        rbSmall = findViewById(R.id.rb_small)
        rbTurbo = findViewById(R.id.rb_turbo)
        btnDownload = findViewById(R.id.btn_download_model)
        val progressDownload = findViewById<ProgressBar>(R.id.progress_download)
        txtStatus = findViewById(R.id.txt_model_status)

        val savedModel = prefs.getString("model_type", hw.recommendedModel) ?: hw.recommendedModel
        if (savedModel == "small") rbSmall.isChecked = true else rbTurbo.isChecked = true

        refreshModelStatus()

        findViewById<RadioGroup>(R.id.radio_model).setOnCheckedChangeListener { _, checkedId ->
            val selected = if (checkedId == R.id.rb_small) "small" else "turbo"
            prefs.edit().putString("model_type", selected).apply()
            refreshModelStatus()
            if (WhisperEngine.isModelInstalled(this, selected)) {
                sendBroadcast(Intent(CanarinhoEngineManager.ACTION_RELOAD_ENGINE).setPackage(packageName))
            }
        }

        btnDownload.setOnClickListener {
            if (isDownloading) return@setOnClickListener
            val selected = if (rbSmall.isChecked) "small" else "turbo"
            downloadModelFiles(selected, btnDownload, progressDownload, txtStatus) {
                refreshModelStatus()
                sendBroadcast(Intent(CanarinhoEngineManager.ACTION_RELOAD_ENGINE).setPackage(packageName))
            }
        }

        // Seletor de Idioma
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

        // Controles de Aparência da Pílula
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

        val filter = IntentFilter(CanarinhoEngineManager.ACTION_PILL_STATE_CHANGED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(pillStateReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(pillStateReceiver, filter)
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionStatus()
        refreshModelStatus()
        val prefs = getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
        syncLanguageSpinner(prefs.getString("language_code", "pt") ?: "pt")
        switchAutoRecord.isChecked = prefs.getBoolean(CanarinhoInputMethodService.KEY_AUTO_RECORD, true)
        switchAutoReturn.isChecked = prefs.getBoolean(CanarinhoInputMethodService.KEY_AUTO_RETURN, true)

        val hasMic = hasMicPermission()
        val hasOverlay = Settings.canDrawOverlays(this)
        val shouldAutoStart = pendingStartPill ||
            (!prefs.contains("pill_enabled") && hasMic && hasOverlay) ||
            (prefs.getBoolean("pill_enabled", false) && hasMic && hasOverlay)

        if (shouldAutoStart && !FloatingPillService.isRunning && hasMic && hasOverlay) {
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
        if (requestCode == 100 && pendingStartPill && hasMicPermission()) {
            startFloatingPillWithChecks()
        } else {
            refreshPillSwitchUi()
        }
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
            "Ativo na tela • funciona com qualquer teclado padrão (sem acessibilidade, seguro para bancos)."
        } else {
            "Desativado • ative aqui ou pelo bloco 'Pílula Canarinho' nas Configurações Rápidas."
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

        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val imeEnabled = imm.enabledInputMethodList.any { it.packageName == packageName }
        btnEnableIme.text = if (imeEnabled) {
            "Teclado de Voz Canarinho Ativado ✓"
        } else {
            "Ativar Teclado de Voz Canarinho (Opcional)"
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
        val selected = if (rbSmall.isChecked) "small" else "turbo"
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

    private fun downloadModelFiles(
        modelType: String,
        btn: Button,
        bar: ProgressBar,
        status: TextView,
        onComplete: () -> Unit
    ) {
        isDownloading = true
        btn.isEnabled = false
        bar.visibility = View.VISIBLE
        bar.progress = 0

        val targetDir = WhisperEngine.getModelDir(this, modelType).apply { mkdirs() }
        val baseHf = if (modelType == "small") {
            "https://huggingface.co/csukuangfj/sherpa-onnx-whisper-small/resolve/main"
        } else {
            "https://huggingface.co/csukuangfj/sherpa-onnx-whisper-turbo/resolve/main"
        }
        val prefix = if (modelType == "small") "small" else "turbo"

        val files = listOf(
            "$baseHf/$prefix-tokens.txt" to File(targetDir, WhisperEngine.FILE_TOKENS),
            "$baseHf/$prefix-encoder.int8.onnx" to File(targetDir, WhisperEngine.FILE_ENCODER),
            "$baseHf/$prefix-decoder.int8.onnx" to File(targetDir, WhisperEngine.FILE_DECODER)
        )

        uiScope.launch(Dispatchers.IO) {
            try {
                for ((idx, pair) in files.withIndex()) {
                    val (urlStr, outFile) = pair
                    val tmpFile = File(targetDir, "${outFile.name}.tmp")
                    withContext(Dispatchers.Main) {
                        bar.progress = 0
                        status.text = "Baixando arquivo ${idx + 1}/3 (${outFile.name})..."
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
            unregisterReceiver(pillStateReceiver)
        } catch (_: Exception) {
        }
        uiScope.cancel()
    }
}
