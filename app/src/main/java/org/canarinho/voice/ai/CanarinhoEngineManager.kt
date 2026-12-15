package org.canarinho.voice.ai

import android.content.Context
import android.os.Process
import android.util.Log
import org.canarinho.voice.audio.DictationHistoryStore
import org.canarinho.voice.ml.AdaptiveAccelerator
import org.canarinho.voice.util.HardwareProfiler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.abs

object CanarinhoEngineManager {
    private const val TAG = "CanarinhoEngine"
    const val PREFS_NAME = "canarinho_prefs"
    const val ACTION_RELOAD_ENGINE = "org.canarinho.voice.RELOAD_ENGINE"
    const val ACTION_UPDATE_UI = "org.canarinho.voice.UPDATE_UI"
    const val ACTION_PILL_STATE_CHANGED = "org.canarinho.voice.PILL_STATE_CHANGED"
    const val ACTION_LAST_TRANSCRIPT_UPDATED = "org.canarinho.voice.LAST_TRANSCRIPT_UPDATED"
    const val KEY_LAST_TRANSCRIPT = "last_transcript"
    const val KEY_LAST_MODEL_USED = "last_model_used"
    const val KEY_AI_REFINER_ENABLED = "ai_refiner_enabled"
    const val KEY_REFINER_VARIANT = "refiner_variant"
    const val KEY_CUSTOM_CONTEXT = "custom_context"
    const val KEY_AUTO_START_ON_BOOT = "auto_start_on_boot"
    const val KEY_SCREEN_READER_ENABLED = "screen_reader_enabled"
    const val KEY_PREFER_BUILTIN_MIC = "prefer_builtin_mic"

    fun isPreferBuiltinMicEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_PREFER_BUILTIN_MIC, false)

    fun setPreferBuiltinMicEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_PREFER_BUILTIN_MIC, enabled)
            .apply()
    }

    fun isScreenReaderEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_SCREEN_READER_ENABLED, false)

    fun setScreenReaderEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SCREEN_READER_ENABLED, enabled)
            .apply()
    }

    const val MODEL_SMALL = "small"
    const val MODEL_TURBO = "turbo"
    const val MODEL_PARAKEET = "parakeet"
    const val MODEL_AUTO = "auto"

    private sealed class SttBackend {
        data class Whisper(val engine: WhisperEngine) : SttBackend()
        data class Parakeet(val engine: ParakeetEngine) : SttBackend()

        fun transcribe(samples: FloatArray, onProgress: ((Int) -> Unit)? = null): String = when (this) {
            is Whisper -> engine.transcribe(samples, onProgress)
            is Parakeet -> engine.transcribe(samples, onProgress)
        }
    }

    data class TranscriptionResult(
        val text: String,
        val modelUsed: String,
        val durationSec: Float
    )

    sealed class LoadResult {
        data class Ready(
            val modelType: String,
            val languageCode: String,
            val threads: Int
        ) : LoadResult()

        data class MissingModel(val modelType: String) : LoadResult()
        data class Error(val message: String) : LoadResult()
    }

    private val mutex = Mutex()
    @Volatile private var smallEngine: WhisperEngine? = null
    @Volatile private var turboEngine: WhisperEngine? = null
    @Volatile private var parakeetEngine: ParakeetEngine? = null
    @Volatile private var refinerEngine: TextRefinerEngine? = null
    @Volatile private var loadedMode: String? = null
    @Volatile private var loadedLanguageCode: String? = null
    @Volatile private var loadedThreads: Int = 0

    fun isReady(): Boolean = smallEngine != null || turboEngine != null || parakeetEngine != null

    suspend fun getOrLoad(context: Context, forceReload: Boolean = false): LoadResult {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val hw = HardwareProfiler.analyze(appContext)
        val requestedMode = prefs.getString("model_type", hw.recommendedModel) ?: hw.recommendedModel
        val langCode = prefs.getString("language_code", "pt") ?: "pt"
        val customContext = prefs.getString(KEY_CUSTOM_CONTEXT, "") ?: ""
        val aiRefinerEnabled = prefs.getBoolean(KEY_AI_REFINER_ENABLED, true)
        val refinerVariant = prefs.getString(KEY_REFINER_VARIANT, TextRefinerEngine.REFINER_QWEN_05B)
            ?: TextRefinerEngine.REFINER_QWEN_05B

        val targetModelForThreads = when (requestedMode) {
            MODEL_SMALL -> MODEL_SMALL
            MODEL_PARAKEET -> MODEL_PARAKEET
            else -> MODEL_TURBO
        }
        val chosenThreads = AdaptiveAccelerator.recommendThreads(
            context = appContext,
            modelType = targetModelForThreads,
            langCode = langCode,
            cpuCores = hw.cpuCores,
            defaultThreads = hw.optimalThreads
        )

        return mutex.withLock {
            val hasSmall = WhisperEngine.isModelInstalled(appContext, MODEL_SMALL)
            val hasTurbo = WhisperEngine.isModelInstalled(appContext, MODEL_TURBO)
            val hasParakeet = ParakeetEngine.isModelInstalled(appContext)
            val desiredHotwordsSig = ParakeetEngine.normalizeHotwordsForSignature(customContext)
            val parakeetHotwordsMatch = requestedMode != MODEL_PARAKEET ||
                (parakeetEngine != null && parakeetEngine?.hotwordsSignature == desiredHotwordsSig)

            val desiredRefinerPath = if (aiRefinerEnabled) {
                TextRefinerEngine.resolveInstalledModelFile(appContext, refinerVariant)?.absolutePath ?: ""
            } else {
                ""
            }
            val refinerMatches = (refinerEngine != null && refinerEngine?.loadedModelPath == desiredRefinerPath)

            if (!forceReload &&
                loadedMode == requestedMode &&
                loadedLanguageCode == langCode &&
                isReady() &&
                parakeetHotwordsMatch &&
                refinerMatches
            ) {
                return@withLock LoadResult.Ready(requestedMode, langCode, loadedThreads)
            }

            if (forceReload || loadedLanguageCode != langCode || loadedThreads != chosenThreads || !parakeetHotwordsMatch) {
                releaseWhisperEngines()
            }

            withContext(Dispatchers.IO) {
                try {
                    val smallRtf = AdaptiveAccelerator.getLearnedRtf(appContext, MODEL_SMALL, langCode, 0.16f)
                    val turboRtf = AdaptiveAccelerator.getLearnedRtf(appContext, MODEL_TURBO, langCode, 0.34f)
                    val parakeetRtf = AdaptiveAccelerator.getLearnedRtf(appContext, MODEL_PARAKEET, langCode, 0.14f)

                    when (requestedMode) {
                        MODEL_PARAKEET -> {
                            if (!hasParakeet) return@withContext LoadResult.MissingModel(MODEL_PARAKEET)
                            smallEngine?.release()
                            smallEngine = null
                            turboEngine?.release()
                            turboEngine = null
                            if (parakeetEngine == null) {
                                parakeetEngine = ParakeetEngine(
                                    context = appContext,
                                    numThreads = chosenThreads,
                                    initialRtf = parakeetRtf,
                                    hotwordsText = customContext
                                )
                            }
                        }
                        MODEL_SMALL -> {
                            if (!hasSmall) return@withContext LoadResult.MissingModel(MODEL_SMALL)
                            turboEngine?.release()
                            turboEngine = null
                            parakeetEngine?.release()
                            parakeetEngine = null
                            if (smallEngine == null) {
                                smallEngine = WhisperEngine(appContext, MODEL_SMALL, chosenThreads, langCode, smallRtf)
                            }
                        }
                        MODEL_TURBO -> {
                            if (!hasTurbo) return@withContext LoadResult.MissingModel(MODEL_TURBO)
                            smallEngine?.release()
                            smallEngine = null
                            parakeetEngine?.release()
                            parakeetEngine = null
                            if (turboEngine == null) {
                                turboEngine = WhisperEngine(appContext, MODEL_TURBO, chosenThreads, langCode, turboRtf)
                            }
                        }
                        else -> {
                            if (!hasSmall && !hasTurbo && !hasParakeet) {
                                return@withContext LoadResult.MissingModel(MODEL_AUTO)
                            }
                            parakeetEngine?.release()
                            parakeetEngine = null
                            val canKeepBothInRam = hw.ramGb >= 8
                            if (hasSmall && smallEngine == null && (canKeepBothInRam || !hasTurbo)) {
                                smallEngine = WhisperEngine(appContext, MODEL_SMALL, chosenThreads, langCode, smallRtf)
                            }
                            if (hasTurbo && turboEngine == null && (canKeepBothInRam || !hasSmall)) {
                                turboEngine = WhisperEngine(appContext, MODEL_TURBO, chosenThreads, langCode, turboRtf)
                            }
                            if (!hasSmall && !hasTurbo && hasParakeet) {
                                parakeetEngine = ParakeetEngine(appContext, chosenThreads, parakeetRtf, customContext)
                            }
                        }
                    }

                    loadedMode = requestedMode
                    loadedLanguageCode = langCode
                    loadedThreads = chosenThreads

                    if (!refinerMatches || forceReload) {
                        refinerEngine?.release()
                        refinerEngine = TextRefinerEngine(appContext, desiredRefinerPath)
                    }

                    LoadResult.Ready(requestedMode, langCode, chosenThreads)
                } catch (e: Exception) {
                    Log.e(TAG, "Erro ao inicializar WhisperEngine", e)
                    LoadResult.Error(e.message ?: "Erro desconhecido ao carregar modelo")
                }
            }
        }
    }

    /**
     * In hybrid Auto mode, routes only very short, single-burst utterances (<= 3.5s) to Small,
     * preferring Turbo for everything longer or multi-clause to keep accuracy high.
     */
    private fun shouldUseComplexModel(samples: FloatArray): Boolean {
        val durationSec = samples.size / 16000f
        if (durationSec > 3.5f) return true

        val frameSize = 1600 // 100ms
        var speechFrames = 0
        var silenceRun = 0
        var bursts = 0
        var inSpeech = false

        var pos = 0
        while (pos + frameSize <= samples.size) {
            var peak = 0f
            for (i in pos until pos + frameSize) {
                val a = abs(samples[i])
                if (a > peak) peak = a
            }
            if (peak > 0.015f) {
                speechFrames++
                if (!inSpeech) {
                    bursts++
                    inSpeech = true
                }
                silenceRun = 0
            } else {
                silenceRun++
                if (silenceRun >= 4) {
                    inSpeech = false
                }
            }
            pos += frameSize
        }
        val activeSpeechSec = speechFrames * 0.1f
        return activeSpeechSec > 2.6f || bursts >= 2
    }

    private suspend fun pickEngineForAudio(
        context: Context,
        samples: FloatArray,
        overrideModelType: String? = null
    ): Pair<SttBackend, String>? {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val hw = HardwareProfiler.analyze(appContext)
        val mode = overrideModelType ?: (prefs.getString("model_type", hw.recommendedModel) ?: hw.recommendedModel)
        val langCode = prefs.getString("language_code", "pt") ?: "pt"
        val customContext = prefs.getString(KEY_CUSTOM_CONTEXT, "") ?: ""

        if (overrideModelType == null && (!isReady() || loadedMode != mode || loadedLanguageCode != langCode)) {
            if (getOrLoad(appContext, forceReload = false) !is LoadResult.Ready) {
                return null
            }
        }

        val activeThreads = loadedThreads.coerceAtLeast(hw.optimalThreads).coerceAtLeast(2)

        return mutex.withLock {
            when (mode) {
                MODEL_PARAKEET -> {
                    if (parakeetEngine == null && ParakeetEngine.isModelInstalled(appContext)) {
                        withContext(Dispatchers.IO) {
                            val rtf = AdaptiveAccelerator.getLearnedRtf(appContext, MODEL_PARAKEET, langCode, 0.14f)
                            parakeetEngine = ParakeetEngine(appContext, activeThreads, rtf, customContext)
                        }
                    }
                    parakeetEngine?.let { SttBackend.Parakeet(it) to MODEL_PARAKEET }
                }
                MODEL_SMALL -> {
                    if (smallEngine == null && WhisperEngine.isModelInstalled(appContext, MODEL_SMALL)) {
                        withContext(Dispatchers.IO) {
                            val rtf = AdaptiveAccelerator.getLearnedRtf(appContext, MODEL_SMALL, langCode, 0.16f)
                            smallEngine = WhisperEngine(appContext, MODEL_SMALL, activeThreads, langCode, rtf)
                        }
                    }
                    smallEngine?.let { SttBackend.Whisper(it) to MODEL_SMALL }
                }
                MODEL_TURBO -> {
                    if (turboEngine == null && WhisperEngine.isModelInstalled(appContext, MODEL_TURBO)) {
                        withContext(Dispatchers.IO) {
                            val rtf = AdaptiveAccelerator.getLearnedRtf(appContext, MODEL_TURBO, langCode, 0.34f)
                            turboEngine = WhisperEngine(appContext, MODEL_TURBO, activeThreads, langCode, rtf)
                        }
                    }
                    turboEngine?.let { SttBackend.Whisper(it) to MODEL_TURBO }
                }
                else -> {
                    val wantTurbo = shouldUseComplexModel(samples)
                    val hasSmall = WhisperEngine.isModelInstalled(appContext, MODEL_SMALL)
                    val hasTurbo = WhisperEngine.isModelInstalled(appContext, MODEL_TURBO)
                    val hasParakeet = ParakeetEngine.isModelInstalled(appContext)
                    val targetModel = when {
                        wantTurbo && hasTurbo -> MODEL_TURBO
                        !wantTurbo && hasSmall -> MODEL_SMALL
                        hasTurbo -> MODEL_TURBO
                        hasSmall -> MODEL_SMALL
                        hasParakeet -> MODEL_PARAKEET
                        else -> return@withLock null
                    }

                    if (targetModel == MODEL_TURBO && turboEngine == null) {
                        withContext(Dispatchers.IO) {
                            if (hw.ramGb < 8) {
                                smallEngine?.release()
                                smallEngine = null
                            }
                            val rtf = AdaptiveAccelerator.getLearnedRtf(appContext, MODEL_TURBO, langCode, 0.34f)
                            turboEngine = WhisperEngine(appContext, MODEL_TURBO, activeThreads, langCode, rtf)
                        }
                    } else if (targetModel == MODEL_SMALL && smallEngine == null) {
                        withContext(Dispatchers.IO) {
                            if (hw.ramGb < 8) {
                                turboEngine?.release()
                                turboEngine = null
                            }
                            val rtf = AdaptiveAccelerator.getLearnedRtf(appContext, MODEL_SMALL, langCode, 0.16f)
                            smallEngine = WhisperEngine(appContext, MODEL_SMALL, activeThreads, langCode, rtf)
                        }
                    } else if (targetModel == MODEL_PARAKEET && parakeetEngine == null) {
                        withContext(Dispatchers.IO) {
                            val rtf = AdaptiveAccelerator.getLearnedRtf(appContext, MODEL_PARAKEET, langCode, 0.14f)
                            parakeetEngine = ParakeetEngine(appContext, activeThreads, rtf, customContext)
                        }
                    }

                    when (targetModel) {
                        MODEL_TURBO -> turboEngine?.let { SttBackend.Whisper(it) to MODEL_TURBO }
                        MODEL_PARAKEET -> parakeetEngine?.let { SttBackend.Parakeet(it) to MODEL_PARAKEET }
                        else -> smallEngine?.let { SttBackend.Whisper(it) to MODEL_SMALL }
                    }
                }
            }
        }
    }

    suspend fun transcribeDetailed(
        context: Context,
        samples: FloatArray,
        targetPackageName: String = "",
        overrideModelType: String? = null,
        saveToHistory: Boolean = true,
        onProgress: ((Int) -> Unit)? = null
    ): TranscriptionResult {
        onProgress?.invoke(2)
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val aiRefinerEnabled = prefs.getBoolean(KEY_AI_REFINER_ENABLED, true)
        val customContext = prefs.getString(KEY_CUSTOM_CONTEXT, "") ?: ""
        val langCode = prefs.getString("language_code", "pt") ?: "pt"
        val durationSec = samples.size / 16000f

        val picked = pickEngineForAudio(appContext, samples, overrideModelType)
            ?: return TranscriptionResult("", "", durationSec)
        val (engine, baseModelUsed) = picked
        val activeThreads = loadedThreads.coerceAtLeast(2)

        val refiner = refinerEngine
        val llmAvailable = aiRefinerEnabled && refiner?.isLlmLoaded == true
        val whisperMaxPct = if (llmAvailable) 76 else 95

        return withContext(Dispatchers.Default) {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            try {
                val whisperStartNs = System.nanoTime()
                val rawText = engine.transcribe(samples) { pct ->
                    val scaled = 2 + ((pct / 100f) * (whisperMaxPct - 2)).toInt()
                    onProgress?.invoke(scaled.coerceIn(2, whisperMaxPct))
                }
                val whisperMs = ((System.nanoTime() - whisperStartNs) / 1_000_000L).coerceAtLeast(1L)

                if (rawText.isBlank()) {
                    onProgress?.invoke(100)
                    return@withContext TranscriptionResult("", baseModelUsed, durationSec)
                }

                val cleanedInput = TextRefinerEngine.applyLightweightCleanup(rawText)
                val fastResult = AdaptiveAccelerator.tryFastRefine(
                    context = appContext,
                    cleanedText = cleanedInput,
                    langCode = langCode,
                    modelType = baseModelUsed,
                    hasCustomContext = customContext.isNotBlank()
                )

                var llmSkipped = false
                var refinerMs = 0L
                val finalText: String

                if (llmAvailable && fastResult.shouldSkipLlm) {
                    // Adaptive ML fast-path: skip slow Qwen 2.5 pass (< 2 ms!)
                    llmSkipped = true
                    finalText = fastResult.text
                    Log.i(
                        TAG,
                        "Adaptive ML fast-path hit (exact=${fastResult.exactHit}, rules=${fastResult.rulesApplied}, saved~${fastResult.estimatedSavedMs}ms)"
                    )
                } else if (llmAvailable && refiner != null) {
                    onProgress?.invoke(whisperMaxPct + 2)
                    val refStartNs = System.nanoTime()
                    finalText = refiner.refine(
                        rawTranscript = fastResult.text,
                        targetPackageName = targetPackageName,
                        customContext = customContext,
                        useLlm = true,
                        languageCode = langCode
                    ) { refinerFrac ->
                        val pct = whisperMaxPct + 2 + ((99 - (whisperMaxPct + 2)) * refinerFrac).toInt()
                        onProgress?.invoke(pct.coerceIn(whisperMaxPct + 2, 99))
                    }
                    refinerMs = ((System.nanoTime() - refStartNs) / 1_000_000L).coerceAtLeast(1L)
                } else {
                    finalText = fastResult.text
                }

                // Persist observation to local SQLite DB (only if adaptive ML toggle is ON)
                try {
                    AdaptiveAccelerator.recordObservation(
                        context = appContext,
                        modelType = baseModelUsed,
                        langCode = langCode,
                        threadCount = activeThreads,
                        whisperMs = whisperMs,
                        refinerMs = refinerMs,
                        audioDurationSec = durationSec,
                        cleanedInput = cleanedInput,
                        finalOutput = finalText,
                        llmSkipped = llmSkipped,
                        estimatedSavedMs = if (llmSkipped) fastResult.estimatedSavedMs else 0L
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "Non-fatal adaptive ML record error: ${e.message}")
                }

                onProgress?.invoke(100)
                val badge = when {
                    llmSkipped && finalText.isNotBlank() -> "$baseModelUsed+ml"
                    llmAvailable && finalText.isNotBlank() -> "$baseModelUsed+ia"
                    else -> baseModelUsed
                }
                if (saveToHistory && finalText.isNotBlank()) {
                    try {
                        DictationHistoryStore.saveEntry(
                            context = appContext,
                            rawText = rawText,
                            finalText = finalText,
                            modelUsed = badge,
                            durationSec = durationSec,
                            samples = samples
                        )
                    } catch (e: Exception) {
                        Log.w(TAG, "Non-fatal history save error: ${e.message}")
                    }
                }
                TranscriptionResult(
                    text = finalText,
                    modelUsed = badge,
                    durationSec = durationSec
                )
            } finally {
                Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT)
            }
        }
    }

    suspend fun retranscribeHistoryEntry(
        context: Context,
        entryId: String,
        overrideModelType: String,
        onProgress: ((Int) -> Unit)? = null
    ): TranscriptionResult? {
        val appContext = context.applicationContext
        val samples = withContext(Dispatchers.IO) {
            DictationHistoryStore.loadAudioSamples(appContext, entryId)
        } ?: return null

        val result = transcribeDetailed(
            context = appContext,
            samples = samples,
            onProgress = onProgress,
            overrideModelType = overrideModelType,
            saveToHistory = false
        )
        if (result.text.isNotBlank()) {
            withContext(Dispatchers.IO) {
                DictationHistoryStore.updateEntryResult(
                    context = appContext,
                    entryId = entryId,
                    newRawText = result.text,
                    newFinalText = result.text,
                    newModelUsed = result.modelUsed
                )
            }
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LAST_TRANSCRIPT, result.text)
                .putString(KEY_LAST_MODEL_USED, result.modelUsed)
                .apply()
        }
        return result
    }

    suspend fun transcribe(
        context: Context,
        samples: FloatArray,
        targetPackageName: String = "",
        onProgress: ((Int) -> Unit)? = null
    ): String {
        return transcribeDetailed(
            context = context,
            samples = samples,
            targetPackageName = targetPackageName,
            onProgress = onProgress
        ).text
    }

    private fun releaseWhisperEngines() {
        smallEngine?.release()
        smallEngine = null
        turboEngine?.release()
        turboEngine = null
        parakeetEngine?.release()
        parakeetEngine = null
    }
}
