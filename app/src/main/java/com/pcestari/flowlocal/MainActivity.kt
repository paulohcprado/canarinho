package com.pcestari.flowlocal

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import com.pcestari.flowlocal.util.HardwareProfiler
import kotlinx.coroutines.*
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : AppCompatActivity() {

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var isDownloading = false

    private val languages = listOf(
        "Português (Rápido / Fixo)" to "pt",
        "Inglês / English (Rápido / Fixo)" to "en",
        "Espanhol / Español (Rápido / Fixo)" to "es",
        "Automático (Detecta idioma falado)" to "auto"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val prefs = getSharedPreferences("flow_prefs", Context.MODE_PRIVATE)
        val hw = HardwareProfiler.analyze(this)

        findViewById<TextView>(R.id.txt_hw_info).text =
            "Chip: ${hw.socName} • ${hw.cpuCores} núcleos • ${hw.ramGb} GB RAM (${hw.optimalThreads} threads)"

        findViewById<Button>(R.id.btn_perm_mic).setOnClickListener {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 100)
        }

        findViewById<Button>(R.id.btn_perm_files).setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                intent.data = Uri.parse("package:$packageName")
                startActivity(intent)
            }
        }

        findViewById<Button>(R.id.btn_perm_acc).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        // Seletor de Modelo (Small vs Turbo)
        val rbSmall = findViewById<RadioButton>(R.id.rb_small)
        val rbTurbo = findViewById<RadioButton>(R.id.rb_turbo)
        val btnDownload = findViewById<Button>(R.id.btn_download_model)
        val progressDownload = findViewById<ProgressBar>(R.id.progress_download)
        val txtStatus = findViewById<TextView>(R.id.txt_model_status)

        val savedModel = prefs.getString("model_type", hw.recommendedModel) ?: "turbo"
        if (savedModel == "small") rbSmall.isChecked = true else rbTurbo.isChecked = true

        fun refreshModelStatus() {
            val selected = if (rbSmall.isChecked) "small" else "turbo"
            val installed = isModelInstalled(selected)
            if (installed) {
                txtStatus.text = "Status: Modelo ${selected.uppercase()} instalado e ativo!"
                btnDownload.text = "Modelo ${selected.uppercase()} Já Instalado (Rebaixar)"
            } else {
                txtStatus.text = "Status: Modelo ${selected.uppercase()} não encontrado. Toque acima para baixar."
                btnDownload.text = "Baixar Modelo ${selected.uppercase()}"
            }
        }

        refreshModelStatus()

        findViewById<RadioGroup>(R.id.radio_model).setOnCheckedChangeListener { _, checkedId ->
            val selected = if (checkedId == R.id.rb_small) "small" else "turbo"
            prefs.edit().putString("model_type", selected).apply()
            refreshModelStatus()
            if (isModelInstalled(selected)) {
                sendBroadcast(Intent("com.pcestari.flowlocal.RELOAD_ENGINE").setPackage(packageName))
            }
        }

        btnDownload.setOnClickListener {
            if (isDownloading) return@setOnClickListener
            val selected = if (rbSmall.isChecked) "small" else "turbo"
            downloadModelFiles(selected, btnDownload, progressDownload, txtStatus) {
                refreshModelStatus()
                sendBroadcast(Intent("com.pcestari.flowlocal.RELOAD_ENGINE").setPackage(packageName))
            }
        }

        // Seletor de Idioma
        val spinnerLang = findViewById<Spinner>(R.id.spinner_language)
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, languages.map { it.first })
        spinnerLang.adapter = adapter

        val savedLang = prefs.getString("language_code", "pt") ?: "pt"
        val initialIdx = languages.indexOfFirst { it.second == savedLang }.coerceAtLeast(0)
        spinnerLang.setSelection(initialIdx, false)

        spinnerLang.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val code = languages[position].second
                if (prefs.getString("language_code", "pt") != code) {
                    prefs.edit().putString("language_code", code).apply()
                    sendBroadcast(Intent("com.pcestari.flowlocal.RELOAD_ENGINE").setPackage(packageName))
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        // Controles de Aparência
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
                sendBroadcast(Intent("com.pcestari.flowlocal.UPDATE_UI").setPackage(packageName))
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
                sendBroadcast(Intent("com.pcestari.flowlocal.UPDATE_UI").setPackage(packageName))
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
    }

    private fun isModelInstalled(modelType: String): Boolean {
        val dirs = if (modelType == "small") {
            listOf("/sdcard/Canarinho/models/small", "/sdcard/FlowLocal/models/small")
        } else {
            listOf("/sdcard/Canarinho/models/turbo", "/sdcard/FlowLocal/models/whisper")
        }
        return dirs.any { d ->
            File("$d/encoder.int8.onnx").exists() &&
            File("$d/decoder.int8.onnx").exists() &&
            File("$d/tokens.txt").exists()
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

        val targetDir = File("/sdcard/Canarinho/models/$modelType").apply { mkdirs() }
        val baseHf = if (modelType == "small") {
            "https://huggingface.co/csukuangfj/sherpa-onnx-whisper-small/resolve/main"
        } else {
            "https://huggingface.co/csukuangfj/sherpa-onnx-whisper-turbo/resolve/main"
        }
        val prefix = if (modelType == "small") "small" else "turbo"

        val files = listOf(
            "$baseHf/$prefix-tokens.txt" to File(targetDir, "tokens.txt"),
            "$baseHf/$prefix-encoder.int8.onnx" to File(targetDir, "encoder.int8.onnx"),
            "$baseHf/$prefix-decoder.int8.onnx" to File(targetDir, "decoder.int8.onnx")
        )

        uiScope.launch(Dispatchers.IO) {
            try {
                for ((idx, pair) in files.withIndex()) {
                    val (urlStr, outFile) = pair
                    withContext(Dispatchers.Main) {
                        status.text = "Baixando arquivo ${idx + 1}/3 (${outFile.name})..."
                    }
                    val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = true
                        connectTimeout = 15000
                        readTimeout = 30000
                    }
                    val total = conn.contentLength.toLong()
                    conn.inputStream.use { input ->
                        FileOutputStream(outFile).use { output ->
                            val buf = ByteArray(16384)
                            var downloaded = 0L
                            var read: Int
                            while (input.read(buf).also { read = it } != -1) {
                                output.write(buf, 0, read)
                                downloaded += read
                                if (total > 0) {
                                    val pct = ((downloaded * 100) / total).toInt()
                                    withContext(Dispatchers.Main) { bar.progress = pct }
                                }
                            }
                        }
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
                    status.text = "Erro ao baixar: ${e.message}. Verifique a internet e a permissão de armazenamento."
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        uiScope.cancel()
    }
}
