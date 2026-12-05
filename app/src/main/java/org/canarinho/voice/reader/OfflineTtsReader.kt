package org.canarinho.voice.reader

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import org.canarinho.voice.ai.CanarinhoEngineManager
import org.canarinho.voice.util.AppLocaleManager
import java.util.Locale

/**
 * 100% Offline native Android Text-to-Speech queue reader with:
 * - Pause / Resume from exact current sentence
 * - Live speech rate switching (1.0x .. 2.0x)
 * - Seamless mid-playback queue appending (+ Next screen continuation)
 */
class OfflineTtsReader(
    private val context: Context,
    private val onStateChanged: (State) -> Unit
) {
    data class State(
        val isPlaying: Boolean,
        val isPaused: Boolean,
        val currentIndex: Int,
        val totalChunks: Int,
        val speed: Float,
        val currentPreview: String,
        val fullText: String
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    @Volatile private var isReady = false

    private val chunks = ArrayList<String>()
    private val fullTextBuilder = StringBuilder()
    private var currentIndex = 0
    private var isPlaying = false
    private var isPaused = false
    private var speed: Float = loadSavedSpeed()

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                isReady = true
                applyBestLocale()
                tts?.setSpeechRate(speed)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        mainHandler.post { notifyState() }
                    }

                    override fun onDone(utteranceId: String?) {
                        mainHandler.post {
                            if (!isPlaying || isPaused) return@post
                            if (currentIndex + 1 < chunks.size) {
                                currentIndex++
                                speakCurrentChunk()
                            } else {
                                isPlaying = false
                                isPaused = false
                                notifyState()
                            }
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        mainHandler.post {
                            isPlaying = false
                            isPaused = false
                            notifyState()
                        }
                    }
                })
                if (isPlaying && !isPaused && chunks.isNotEmpty()) {
                    mainHandler.post { speakCurrentChunk() }
                }
            }
        }
    }

    private fun loadSavedSpeed(): Float {
        return context.getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
            .getFloat(KEY_TTS_SPEED, 1.0f)
            .coerceIn(0.8f, 2.2f)
    }

    private fun saveSpeed(rate: Float) {
        context.getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_TTS_SPEED, rate)
            .apply()
    }

    private fun applyBestLocale() {
        val engine = tts ?: return
        val prefs = context.getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
        val langPref = prefs.getString("language_code", null)
        val tag = when {
            langPref in listOf("pt", "en", "es") -> langPref!!
            else -> AppLocaleManager.getCurrentLocaleTag(context)
        }
        val preferred = when (tag) {
            "en" -> Locale.US
            "es" -> Locale("es", "ES")
            else -> Locale("pt", "BR")
        }
        val res = engine.setLanguage(preferred)
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale.getDefault())
        }
    }

    fun startFresh(text: String) {
        val newChunks = ScreenTextMerger.splitIntoTtsChunks(text)
        if (newChunks.isEmpty()) return
        stopInternal()
        chunks.clear()
        chunks.addAll(newChunks)
        fullTextBuilder.clear()
        fullTextBuilder.append(text.trim())
        currentIndex = 0
        isPlaying = true
        isPaused = false
        applyBestLocale()
        speakCurrentChunk()
        notifyState()
    }

    /**
     * Appends scrolled continuation text deduplicating overlap without interrupting active speech.
     * Returns true if new text was added, false if everything was already read.
     */
    fun appendContinuation(nextRawText: String): Boolean {
        val existing = fullTextBuilder.toString()
        val addition = ScreenTextMerger.extractNewContinuation(existing, nextRawText)
        if (addition.isBlank()) return false

        val newChunks = ScreenTextMerger.splitIntoTtsChunks(addition)
        if (newChunks.isEmpty()) return false

        val wasFinished = !isPlaying && !isPaused
        if (fullTextBuilder.isNotEmpty()) fullTextBuilder.append('\n')
        fullTextBuilder.append(addition)

        val insertStart = chunks.size
        chunks.addAll(newChunks)

        if (wasFinished) {
            currentIndex = insertStart
            isPlaying = true
            isPaused = false
            speakCurrentChunk()
        }
        notifyState()
        return true
    }

    fun togglePlayPause() {
        if (chunks.isEmpty()) return
        if (isPlaying && !isPaused) {
            isPaused = true
            isPlaying = false
            tts?.stop()
            notifyState()
        } else {
            if (currentIndex >= chunks.size) currentIndex = 0
            isPaused = false
            isPlaying = true
            speakCurrentChunk()
            notifyState()
        }
    }

    fun cycleSpeed(): Float {
        val idx = SPEED_STEPS.indexOfFirst { kotlin.math.abs(it - speed) < 0.05f }
        val nextSpeed = SPEED_STEPS[(idx + 1) % SPEED_STEPS.size]
        speed = nextSpeed
        saveSpeed(nextSpeed)
        tts?.setSpeechRate(nextSpeed)
        if (isPlaying && !isPaused) {
            // Restart current sentence smoothly at new speed
            speakCurrentChunk()
        }
        notifyState()
        return nextSpeed
    }

    fun getFullText(): String = fullTextBuilder.toString()

    fun stop() {
        stopInternal()
        chunks.clear()
        fullTextBuilder.clear()
        currentIndex = 0
        notifyState()
    }

    private fun stopInternal() {
        isPlaying = false
        isPaused = false
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
    }

    private fun speakCurrentChunk() {
        if (!isReady || currentIndex !in chunks.indices) return
        val engine = tts ?: return
        engine.setSpeechRate(speed)
        engine.speak(chunks[currentIndex], TextToSpeech.QUEUE_FLUSH, null, "canarinho_tts_$currentIndex")
    }

    private fun notifyState() {
        val preview = chunks.getOrNull(currentIndex) ?: fullTextBuilder.toString().take(80)
        onStateChanged(
            State(
                isPlaying = isPlaying,
                isPaused = isPaused,
                currentIndex = currentIndex,
                totalChunks = chunks.size,
                speed = speed,
                currentPreview = preview,
                fullText = fullTextBuilder.toString()
            )
        )
    }

    fun release() {
        stopInternal()
        try {
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
        isReady = false
    }

    companion object {
        private const val KEY_TTS_SPEED = "reader_tts_speed"
        private val SPEED_STEPS = listOf(1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
    }
}
