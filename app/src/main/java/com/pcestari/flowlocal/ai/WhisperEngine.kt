package com.pcestari.flowlocal.ai

import android.content.Context
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import java.io.File
import kotlin.math.abs

class WhisperEngine(
    modelDir: String,
    numThreads: Int = 6,
    languageCode: String = "pt"
) {
    constructor(
        context: Context,
        modelType: String,
        numThreads: Int = 6,
        languageCode: String = "pt"
    ) : this(
        modelDir = getModelDir(context, modelType).absolutePath,
        numThreads = numThreads,
        languageCode = languageCode
    )

    private val recognizer: OfflineRecognizer

    init {
        val whisperConfig = OfflineWhisperModelConfig(
            encoder = "$modelDir/$FILE_ENCODER",
            decoder = "$modelDir/$FILE_DECODER",
            language = if (languageCode == "auto") "" else languageCode,
            task = "transcribe",
            tailPaddings = 300
        )
        val modelConfig = OfflineModelConfig(
            whisper = whisperConfig,
            tokens = "$modelDir/$FILE_TOKENS",
            numThreads = numThreads,
            debug = false,
            provider = "cpu"
        )
        val config = OfflineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80),
            modelConfig = modelConfig,
            decodingMethod = "greedy_search"
        )
        recognizer = OfflineRecognizer(config = config)
    }

    private fun trimSilence(samples: FloatArray, threshold: Float = 0.015f): FloatArray {
        var start = 0
        while (start < samples.size && abs(samples[start]) < threshold) start++
        var end = samples.size - 1
        while (end > start && abs(samples[end]) < threshold) end--

        val safeStart = (start - 2400).coerceAtLeast(0)
        val safeEnd = (end + 2400).coerceAtMost(samples.size - 1)
        return if (safeEnd > safeStart) samples.copyOfRange(safeStart, safeEnd + 1) else samples
    }

    fun transcribe(samples: FloatArray): String {
        if (samples.isEmpty()) return ""
        val trimmed = trimSilence(samples)
        val stream = recognizer.createStream()
        stream.acceptWaveform(trimmed, sampleRate = 16000)
        recognizer.decode(stream)
        val result = recognizer.getResult(stream)
        stream.release()
        return result.text.trim()
    }

    fun release() {
        recognizer.release()
    }

    companion object {
        const val FILE_ENCODER = "encoder.int8.onnx"
        const val FILE_DECODER = "decoder.int8.onnx"
        const val FILE_TOKENS = "tokens.txt"

        fun getModelsRootDir(context: Context): File {
            return context.getExternalFilesDir("models") ?: File(context.filesDir, "models")
        }

        fun getModelDir(context: Context, modelType: String): File {
            return File(getModelsRootDir(context), modelType)
        }

        fun isModelInstalled(context: Context, modelType: String): Boolean {
            val dir = getModelDir(context, modelType)
            val encoder = File(dir, FILE_ENCODER)
            val decoder = File(dir, FILE_DECODER)
            val tokens = File(dir, FILE_TOKENS)
            return encoder.exists() && encoder.length() > 0L &&
                decoder.exists() && decoder.length() > 0L &&
                tokens.exists() && tokens.length() > 0L
        }

        fun resolveModelDir(context: Context, modelType: String): File? {
            return if (isModelInstalled(context, modelType)) getModelDir(context, modelType) else null
        }
    }
}
