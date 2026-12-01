package com.pcestari.flowlocal.ai

import android.content.Context
import android.util.Log
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt

class WhisperEngine(
    modelDir: String,
    numThreads: Int = 6,
    languageCode: String = "pt",
    private val defaultRtf: Float = 0.28f
) {
    constructor(
        context: Context,
        modelType: String,
        numThreads: Int = 6,
        languageCode: String = "pt"
    ) : this(
        modelDir = getModelDir(context, modelType).absolutePath,
        numThreads = numThreads,
        languageCode = languageCode,
        defaultRtf = if (modelType == "small") 0.16f else 0.34f
    )

    private val recognizer: OfflineRecognizer
    @Volatile private var calibratedRtf: Float = defaultRtf

    init {
        val whisperConfig = OfflineWhisperModelConfig(
            encoder = "$modelDir/$FILE_ENCODER",
            decoder = "$modelDir/$FILE_DECODER",
            language = if (languageCode == "auto") "" else languageCode,
            task = "transcribe",
            tailPaddings = 1000
        )
        val modelConfig = OfflineModelConfig(
            whisper = whisperConfig,
            tokens = "$modelDir/$FILE_TOKENS",
            numThreads = numThreads,
            debug = false,
            provider = "cpu"
        )
        val config = OfflineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
            modelConfig = modelConfig,
            decodingMethod = "greedy_search"
        )
        recognizer = OfflineRecognizer(config = config)
    }

    private fun prepareAudio(samples: FloatArray): FloatArray {
        var peak = 0f
        for (s in samples) {
            val a = abs(s)
            if (a > peak) peak = a
        }
        if (peak < 0.008f) return FloatArray(0)

        val threshold = (peak * 0.06f).coerceIn(0.006f, 0.015f)
        var start = 0
        while (start < samples.size && abs(samples[start]) < threshold) start++
        var end = samples.size - 1
        while (end > start && abs(samples[end]) < threshold) end--

        val safeStart = (start - 4800).coerceAtLeast(0)
        val safeEnd = (end + 6400).coerceAtMost(samples.size - 1)
        val trimmed = if (safeEnd > safeStart) {
            samples.copyOfRange(safeStart, safeEnd + 1)
        } else {
            samples
        }

        if (peak in 0.012f..0.28f) {
            val gain = (0.55f / peak).coerceAtMost(4.5f)
            val normalized = FloatArray(trimmed.size)
            for (i in trimmed.indices) {
                normalized[i] = (trimmed[i] * gain).coerceIn(-1f, 1f)
            }
            return normalized
        }
        return trimmed
    }

    /**
     * Splits long recordings (> 26s) at natural low-energy pauses so Whisper never hits its
     * 30-second encoder ceiling and never cuts words mid-syllable.
     */
    private fun splitIntoSmartChunks(samples: FloatArray): List<FloatArray> {
        if (samples.size <= MAX_CHUNK_SAMPLES) {
            return listOf(samples)
        }

        val chunks = ArrayList<FloatArray>()
        var cursor = 0
        val n = samples.size

        while (cursor < n) {
            val remaining = n - cursor
            if (remaining <= MAX_CHUNK_SAMPLES) {
                if (remaining >= MIN_CHUNK_SAMPLES) {
                    chunks.add(samples.copyOfRange(cursor, n))
                }
                break
            }

            // Search between 16s and 26s for the quietest 200ms pause to split cleanly
            val searchStart = (cursor + MIN_SPLIT_SAMPLES).coerceAtMost(n - 1)
            val searchEnd = (cursor + MAX_CHUNK_SAMPLES).coerceAtMost(n - 1)
            val splitPoint = findQuietestSplitPoint(samples, searchStart, searchEnd)

            // Include a tiny 100ms tail margin so the last word before the pause isn't clipped
            val chunkEnd = (splitPoint + 1600).coerceAtMost(n)
            chunks.add(samples.copyOfRange(cursor, chunkEnd))

            // Start next chunk slightly before the pause midpoint to preserve consonant onset
            val nextCursor = (splitPoint - 800).coerceAtLeast(cursor + MIN_SPLIT_SAMPLES)
            cursor = if (nextCursor >= n - MIN_CHUNK_SAMPLES) n else nextCursor
        }
        return chunks
    }

    private fun findQuietestSplitPoint(samples: FloatArray, start: Int, end: Int): Int {
        val window = 3200 // 200ms window
        val step = 800    // 50ms step
        if (end - start <= window) return end

        var bestCenter = end
        var bestRms = Double.MAX_VALUE

        var pos = start
        while (pos + window <= end) {
            var sumSq = 0.0
            for (i in pos until pos + window) {
                val s = samples[i].toDouble()
                sumSq += s * s
            }
            val rms = sqrt(sumSq / window)
            if (rms < bestRms) {
                bestRms = rms
                bestCenter = pos + window / 2
            }
            pos += step
        }
        return bestCenter
    }

    private fun decodeSingleChunk(chunk: FloatArray): String {
        val stream = recognizer.createStream()
        stream.setOption("max_tokens_per_second", "24")
        stream.acceptWaveform(chunk, sampleRate = SAMPLE_RATE)
        recognizer.decode(stream)
        val result = recognizer.getResult(stream)
        stream.release()
        return result.text.trim()
    }

    fun transcribe(
        samples: FloatArray,
        onProgress: ((Int) -> Unit)? = null
    ): String {
        if (samples.size < 4000) return ""
        onProgress?.invoke(3)

        val prepared = prepareAudio(samples)
        if (prepared.size < 3200) return ""

        val chunks = splitIntoSmartChunks(prepared)
        val totalSamples = chunks.sumOf { it.size }.coerceAtLeast(1)
        val parts = ArrayList<String>(chunks.size)
        var processedSamples = 0

        Log.i(
            "WhisperEngine",
            "Starting chunked decode: total=${prepared.size / 16000f}s in ${chunks.size} chunk(s)"
        )

        for ((index, chunk) in chunks.withIndex()) {
            val startPct = 5 + ((processedSamples.toFloat() / totalSamples) * 90f).toInt()
            val endPct = 5 + (((processedSamples + chunk.size).toFloat() / totalSamples) * 90f).toInt()
                .coerceAtLeast(startPct + 5)

            onProgress?.invoke(startPct.coerceIn(5, 95))

            val chunkSec = (chunk.size.toFloat() / SAMPLE_RATE).coerceAtLeast(1.0f)
            val estimatedMs = (chunkSec * calibratedRtf * 1000f).coerceIn(550f, 30000f)
            val startTimeNs = System.nanoTime()

            // Smooth sub-chunk progress estimator while native JNI decode runs
            val ticker = if (onProgress != null) {
                CoroutineScope(Dispatchers.Default).launch {
                    val span = (endPct - startPct - 2).coerceAtLeast(1)
                    while (isActive) {
                        delay(80)
                        val elapsedMs = (System.nanoTime() - startTimeNs) / 1_000_000f
                        // Asymptotic curve smoothly approaches endPct - 2 without stalling prematurely
                        val ratio = elapsedMs / (elapsedMs + estimatedMs * 0.45f)
                        val pct = (startPct + (span * ratio).toInt()).coerceIn(startPct, endPct - 1)
                        onProgress(pct)
                    }
                }
            } else {
                null
            }

            val text = try {
                decodeSingleChunk(chunk)
            } finally {
                ticker?.cancel()
            }

            val actualMs = ((System.nanoTime() - startTimeNs) / 1_000_000f).coerceAtLeast(100f)
            val observedRtf = (actualMs / 1000f) / chunkSec
            calibratedRtf = (calibratedRtf * 0.6f + observedRtf * 0.4f).coerceIn(0.08f, 1.8f)

            if (text.isNotBlank()) {
                parts.add(text)
            }
            processedSamples += chunk.size
            onProgress?.invoke(endPct.coerceIn(10, 96))

            Log.i(
                "WhisperEngine",
                "Chunk ${index + 1}/${chunks.size} (${chunkSec}s) decoded in ${actualMs.toInt()}ms -> ${text.length} chars"
            )
        }

        return joinChunksCleanly(parts)
    }

    private fun joinChunksCleanly(parts: List<String>): String {
        if (parts.isEmpty()) return ""
        if (parts.size == 1) return parts[0]

        val sb = StringBuilder(parts[0].trim())
        for (i in 1 until parts.size) {
            val next = parts[i].trim()
            if (next.isEmpty()) continue
            val currentText = sb.toString()
            val prevWords = currentText.split(Regex("\\s+"))
            val nextWords = next.split(Regex("\\s+"))

            // Deduplicate a single boundary word if the 100ms chunk overlap captured it twice
            val dropFirst = prevWords.isNotEmpty() &&
                nextWords.isNotEmpty() &&
                prevWords.last().lowercase().trimEnd('.', ',', ';', '!', '?') ==
                nextWords.first().lowercase().trimEnd('.', ',', ';', '!', '?')

            val appendPart = if (dropFirst) {
                nextWords.drop(1).joinToString(" ")
            } else {
                next
            }
            if (appendPart.isNotBlank()) {
                sb.append(' ').append(appendPart)
            }
        }
        return sb.toString().trim()
    }

    fun release() {
        recognizer.release()
    }

    companion object {
        private const val SAMPLE_RATE = 16000
        private const val MAX_CHUNK_SAMPLES = 26 * SAMPLE_RATE // 26s safely under Whisper's 30s limit
        private const val MIN_SPLIT_SAMPLES = 16 * SAMPLE_RATE // search natural pause in [16s..26s]
        private const val MIN_CHUNK_SAMPLES = SAMPLE_RATE / 4  // 0.25s minimum trailing chunk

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
