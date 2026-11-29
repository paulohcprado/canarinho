package com.pcestari.flowlocal.ai

import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import kotlin.math.abs

class WhisperEngine(
    modelDir: String,
    numThreads: Int = 6,
    languageCode: String = "pt"
) {
    private val recognizer: OfflineRecognizer

    init {
        val whisperConfig = OfflineWhisperModelConfig(
            encoder = "$modelDir/encoder.int8.onnx",
            decoder = "$modelDir/decoder.int8.onnx",
            language = if (languageCode == "auto") "" else languageCode,
            task = "transcribe",
            tailPaddings = 300
        )
        val modelConfig = OfflineModelConfig(
            whisper = whisperConfig,
            tokens = "$modelDir/tokens.txt",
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
}
