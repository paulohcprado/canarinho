package com.pcestari.flowlocal.ai

import android.content.Context
import android.os.Process
import android.util.Log
import com.pcestari.flowlocal.util.HardwareProfiler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

object CanarinhoEngineManager {
    private const val TAG = "CanarinhoEngine"
    const val PREFS_NAME = "flow_prefs"
    const val ACTION_RELOAD_ENGINE = "com.pcestari.flowlocal.RELOAD_ENGINE"
    const val ACTION_UPDATE_UI = "com.pcestari.flowlocal.UPDATE_UI"
    const val ACTION_PILL_STATE_CHANGED = "com.pcestari.flowlocal.PILL_STATE_CHANGED"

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
    @Volatile private var whisperEngine: WhisperEngine? = null
    @Volatile private var refinerEngine: TextRefinerEngine? = null
    @Volatile private var loadedModelType: String? = null
    @Volatile private var loadedLanguageCode: String? = null
    @Volatile private var loadedThreads: Int = 0

    fun isReady(): Boolean = whisperEngine != null

    suspend fun getOrLoad(context: Context, forceReload: Boolean = false): LoadResult {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val hw = HardwareProfiler.analyze(appContext)
        val modelType = prefs.getString("model_type", hw.recommendedModel) ?: hw.recommendedModel
        val langCode = prefs.getString("language_code", "pt") ?: "pt"

        return mutex.withLock {
            if (!forceReload &&
                whisperEngine != null &&
                loadedModelType == modelType &&
                loadedLanguageCode == langCode
            ) {
                return@withLock LoadResult.Ready(modelType, langCode, loadedThreads)
            }

            if (!WhisperEngine.isModelInstalled(appContext, modelType)) {
                whisperEngine?.release()
                whisperEngine = null
                loadedModelType = null
                loadedLanguageCode = null
                return@withLock LoadResult.MissingModel(modelType)
            }

            withContext(Dispatchers.IO) {
                try {
                    whisperEngine?.release()
                    whisperEngine = null

                    val engine = WhisperEngine(
                        context = appContext,
                        modelType = modelType,
                        numThreads = hw.optimalThreads,
                        languageCode = langCode
                    )
                    whisperEngine = engine
                    loadedModelType = modelType
                    loadedLanguageCode = langCode
                    loadedThreads = hw.optimalThreads

                    if (refinerEngine == null) {
                        refinerEngine = TextRefinerEngine(appContext)
                    }

                    LoadResult.Ready(modelType, langCode, hw.optimalThreads)
                } catch (e: Exception) {
                    Log.e(TAG, "Erro ao inicializar WhisperEngine", e)
                    LoadResult.Error(e.message ?: "Erro desconhecido ao carregar modelo")
                }
            }
        }
    }

    suspend fun transcribe(
        context: Context,
        samples: FloatArray,
        targetPackageName: String = ""
    ): String {
        val engine = whisperEngine ?: run {
            when (getOrLoad(context, forceReload = false)) {
                is LoadResult.Ready -> whisperEngine
                else -> null
            }
        } ?: return ""

        return withContext(Dispatchers.Default) {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            try {
                val rawText = engine.transcribe(samples)
                if (rawText.isBlank()) {
                    ""
                } else {
                    refinerEngine?.refine(rawText, targetPackageName) ?: rawText
                }
            } finally {
                Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT)
            }
        }
    }
}
