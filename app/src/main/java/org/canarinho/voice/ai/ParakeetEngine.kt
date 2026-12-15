package org.canarinho.voice.ai

import android.content.Context
import android.util.Log
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

/**
 * Motor STT 100% local baseado em NVIDIA NeMo Parakeet TDT 0.6B v3 (INT8) via sherpa-onnx.
 *
 * Vantagens em PT-BR no Android:
 * - Arquitetura FastConformer-TDT (mais rápida em CPU ARM e menor erro em fala real PT-BR).
 * - Suporte nativo a hotwords (palavras personalizadas do usuário) no decodificador
 *   via modified_beam_search + bpe.vocab, corrigindo nomes próprios ANTES do LLM.
 */
class ParakeetEngine(
    modelDir: String,
    numThreads: Int = 6,
    private val defaultRtf: Float = 0.14f,
    hotwordsText: String = "",
    hotwordsCacheFile: File? = null
) {
    constructor(
        context: Context,
        numThreads: Int = 6,
        initialRtf: Float? = null,
        hotwordsText: String = ""
    ) : this(
        modelDir = getModelDir(context).absolutePath,
        numThreads = numThreads,
        defaultRtf = initialRtf ?: 0.14f,
        hotwordsText = hotwordsText,
        hotwordsCacheFile = File(context.cacheDir, "parakeet_hotwords.txt")
    )

    private val recognizer: OfflineRecognizer
    @Volatile private var calibratedRtf: Float = defaultRtf
    val hotwordsSignature: String = normalizeHotwordsForSignature(hotwordsText)

    init {
        val transducerConfig = OfflineTransducerModelConfig(
            encoder = "$modelDir/$FILE_ENCODER",
            decoder = "$modelDir/$FILE_DECODER",
            joiner = "$modelDir/$FILE_JOINER"
        )

        val formattedHotwords = formatHotwordsFileContent(hotwordsText)
        val bpeVocabFile = File(modelDir, FILE_BPE_VOCAB)
        val useHotwords = formattedHotwords.isNotBlank() &&
            bpeVocabFile.exists() &&
            bpeVocabFile.length() > 0L &&
            hotwordsCacheFile != null

        val hotwordsPath = if (useHotwords) {
            try {
                hotwordsCacheFile!!.writeText(formattedHotwords, Charsets.UTF_8)
                hotwordsCacheFile.absolutePath
            } catch (e: Exception) {
                Log.w(TAG, "Falha ao gravar arquivo de hotwords; seguindo sem hotwords", e)
                ""
            }
        } else {
            ""
        }

        val modelConfig = OfflineModelConfig(
            transducer = transducerConfig,
            tokens = "$modelDir/$FILE_TOKENS",
            numThreads = numThreads,
            debug = false,
            provider = "cpu",
            modelType = "nemo_transducer",
            modelingUnit = if (hotwordsPath.isNotEmpty()) "bpe" else "",
            bpeVocab = if (hotwordsPath.isNotEmpty()) bpeVocabFile.absolutePath else ""
        )

        val config = OfflineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
            modelConfig = modelConfig,
            decodingMethod = if (hotwordsPath.isNotEmpty()) "modified_beam_search" else "greedy_search",
            maxActivePaths = 4,
            hotwordsFile = hotwordsPath,
            hotwordsScore = 1.5f
        )

        recognizer = try {
            OfflineRecognizer(config = config)
        } catch (e: Exception) {
            if (hotwordsPath.isNotEmpty()) {
                Log.w(TAG, "Fallback para greedy_search sem hotwords no Parakeet: ${e.message}")
                val fallbackConfig = config.copy(
                    decodingMethod = "greedy_search",
                    hotwordsFile = "",
                    modelConfig = modelConfig.copy(modelingUnit = "", bpeVocab = "")
                )
                OfflineRecognizer(config = fallbackConfig)
            } else {
                throw e
            }
        }
    }

    private fun decodeSingleChunk(chunk: FloatArray): String {
        val stream = recognizer.createStream()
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

        val prepared = WhisperEngine.prepareAudioSamples(samples)
        if (prepared.size < 3200) return ""

        val chunks = WhisperEngine.splitSamplesIntoSmartChunks(prepared)
        val totalSamples = chunks.sumOf { it.size }.coerceAtLeast(1)
        val parts = ArrayList<String>(chunks.size)
        var processedSamples = 0

        Log.i(
            TAG,
            "Starting Parakeet TDT chunked decode: total=${prepared.size / 16000f}s in ${chunks.size} chunk(s)"
        )

        for ((index, chunk) in chunks.withIndex()) {
            val startPct = 5 + ((processedSamples.toFloat() / totalSamples) * 90f).toInt()
            val endPct = 5 + (((processedSamples + chunk.size).toFloat() / totalSamples) * 90f).toInt()
                .coerceAtLeast(startPct + 5)

            onProgress?.invoke(startPct.coerceIn(5, 95))

            val chunkSec = (chunk.size.toFloat() / SAMPLE_RATE).coerceAtLeast(1.0f)
            val estimatedMs = (chunkSec * calibratedRtf * 1000f).coerceIn(300f, 20000f)
            val startTimeNs = System.nanoTime()

            val ticker = if (onProgress != null) {
                CoroutineScope(Dispatchers.Default).launch {
                    val span = (endPct - startPct - 2).coerceAtLeast(1)
                    while (isActive) {
                        delay(70)
                        val elapsedMs = (System.nanoTime() - startTimeNs) / 1_000_000f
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

            val actualMs = ((System.nanoTime() - startTimeNs) / 1_000_000f).coerceAtLeast(50f)
            val observedRtf = (actualMs / 1000f) / chunkSec
            calibratedRtf = (calibratedRtf * 0.6f + observedRtf * 0.4f).coerceIn(0.04f, 1.5f)

            if (text.isNotBlank()) {
                parts.add(text)
            }
            processedSamples += chunk.size
            onProgress?.invoke(endPct.coerceIn(10, 96))

            Log.i(
                TAG,
                "Parakeet chunk ${index + 1}/${chunks.size} (${chunkSec}s) decoded in ${actualMs.toInt()}ms -> ${text.length} chars"
            )
        }

        return WhisperEngine.joinChunkTranscripts(parts)
    }

    fun release() {
        recognizer.release()
    }

    companion object {
        private const val TAG = "ParakeetEngine"
        private const val SAMPLE_RATE = 16000

        const val MODEL_DIR_NAME = "parakeet"
        const val FILE_ENCODER = "encoder.int8.onnx"
        const val FILE_DECODER = "decoder.int8.onnx"
        const val FILE_JOINER = "joiner.int8.onnx"
        const val FILE_TOKENS = "tokens.txt"
        const val FILE_BPE_VOCAB = "bpe.vocab"

        const val HF_BASE_URL =
            "https://huggingface.co/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8/resolve/main"

        fun getModelDir(context: Context): File {
            return File(WhisperEngine.getModelsRootDir(context), MODEL_DIR_NAME)
        }

        fun isModelInstalled(context: Context): Boolean {
            val dir = getModelDir(context)
            val encoder = File(dir, FILE_ENCODER)
            val decoder = File(dir, FILE_DECODER)
            val joiner = File(dir, FILE_JOINER)
            val tokens = File(dir, FILE_TOKENS)
            return encoder.exists() && encoder.length() > 0L &&
                decoder.exists() && decoder.length() > 0L &&
                joiner.exists() && joiner.length() > 0L &&
                tokens.exists() && tokens.length() > 0L
        }

        /**
         * Converte o campo livre de "Palavras Personalizadas" (separado por vírgula, ponto-e-vírgula ou quebra de linha)
         * no formato de arquivo hotwords esperado pelo sherpa-onnx (1 termo por linha, até 60 termos).
         */
        internal fun formatHotwordsFileContent(rawCustomContext: String): String {
            if (rawCustomContext.isBlank()) return ""
            val terms = rawCustomContext
                .split(',', ';', '\n')
                .map { it.trim().replace(Regex("""\s+"""), " ") }
                .filter { it.length >= 2 && it.length <= 48 }
                .distinctBy { it.lowercase() }
                .take(60)
            return terms.joinToString("\n")
        }

        internal fun normalizeHotwordsForSignature(rawCustomContext: String): String {
            return formatHotwordsFileContent(rawCustomContext).lowercase()
        }
    }
}
