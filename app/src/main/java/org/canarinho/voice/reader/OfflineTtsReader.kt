package org.canarinho.voice.reader

import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import org.canarinho.voice.ai.CanarinhoEngineManager
import org.canarinho.voice.util.AppLocaleManager
import java.util.Locale

/**
 * 100% Offline native Android Text-to-Speech queue reader with:
 * - Automatic preference for Google Speech Services (com.google.android.tts) high-quality
 *   offline neural voices over robotic legacy engines, with graceful fallback
 * - One-tap offline voice switcher persisted across sessions
 * - Pause / Resume from exact current sentence + live speed switching (1.0x .. 2.0x)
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
        val fullText: String,
        val voiceIndex: Int,
        val voiceCount: Int
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    @Volatile private var isReady = false

    private val chunks = ArrayList<String>()
    private val fullTextBuilder = StringBuilder()
    private var availableOfflineVoices: List<Voice> = emptyList()
    private var activeVoiceIndex: Int = 0
    private var currentIndex = 0
    private var isPlaying = false
    private var isPaused = false
    private var speed: Float = loadSavedSpeed()

    init {
        initEngine(preferGoogleEngine = isPackageInstalled(GOOGLE_TTS_PACKAGE))
    }

    private fun isPackageInstalled(pkg: String): Boolean {
        return try {
            context.packageManager.getPackageInfo(pkg, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    private fun initEngine(preferGoogleEngine: Boolean) {
        val listener = TextToSpeech.OnInitListener { status ->
            if (status == TextToSpeech.SUCCESS) {
                isReady = true
                configureBestOfflineVoice()
                tts?.setSpeechRate(speed)
                tts?.setPitch(NATURAL_PITCH)
                attachProgressListener()
                if (isPlaying && !isPaused && chunks.isNotEmpty()) {
                    mainHandler.post { speakCurrentChunk() }
                } else {
                    mainHandler.post { notifyState() }
                }
            } else if (preferGoogleEngine) {
                Log.w(TAG, "Google TTS init failed (status=$status), falling back to system default TTS")
                try {
                    tts?.shutdown()
                } catch (_: Exception) {
                }
                initEngine(preferGoogleEngine = false)
            }
        }
        tts = if (preferGoogleEngine) {
            TextToSpeech(context.applicationContext, listener, GOOGLE_TTS_PACKAGE)
        } else {
            TextToSpeech(context.applicationContext, listener)
        }
    }

    private fun attachProgressListener() {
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
    }

    private fun loadSavedSpeed(): Float {
        return context.getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
            .getFloat(KEY_TTS_SPEED, 1.05f)
            .coerceIn(0.8f, 2.2f)
    }

    private fun saveSpeed(rate: Float) {
        context.getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_TTS_SPEED, rate)
            .apply()
    }

    private fun getTargetLocale(): Locale {
        val prefs = context.getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
        val langPref = prefs.getString("language_code", null)
        val tag = when {
            langPref in listOf("pt", "en", "es") -> langPref!!
            else -> AppLocaleManager.getCurrentLocaleTag(context)
        }
        return when (tag) {
            "en" -> Locale.US
            "es" -> Locale("es", "ES")
            else -> Locale("pt", "BR")
        }
    }

    private fun configureBestOfflineVoice() {
        val engine = tts ?: return
        val targetLocale = getTargetLocale()
        val langPrefix = targetLocale.language.lowercase(Locale.ROOT)
        val countryPref = targetLocale.country.uppercase(Locale.ROOT)

        val res = engine.setLanguage(targetLocale)
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale.getDefault())
        }

        val allVoices = try {
            engine.voices?.toList().orEmpty()
        } catch (_: Exception) {
            emptyList()
        }

        // Privacy by Design: strictly OFFLINE voices only (never send screen text to cloud TTS!)
        val offlineMatching = allVoices
            .filter { v ->
                !v.isNetworkConnectionRequired &&
                    v.locale?.language?.lowercase(Locale.ROOT) == langPrefix &&
                    !(v.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) ?: false)
            }
            .sortedWith(
                compareByDescending<Voice> { it.locale?.country?.uppercase(Locale.ROOT) == countryPref }
                    .thenByDescending { it.quality }
                    .thenByDescending { scoreVoiceNaturalness(it.name) }
            )

        availableOfflineVoices = offlineMatching
        if (offlineMatching.isEmpty()) {
            activeVoiceIndex = 0
            return
        }

        val prefs = context.getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
        val savedVoiceName = prefs.getString("${KEY_TTS_VOICE_PREFIX}_$langPrefix", null)
        val savedIdx = if (savedVoiceName != null) {
            offlineMatching.indexOfFirst { it.name == savedVoiceName }
        } else {
            -1
        }
        activeVoiceIndex = if (savedIdx >= 0) savedIdx else 0
        val chosen = offlineMatching[activeVoiceIndex]
        try {
            engine.voice = chosen
            Log.i(TAG, "Selected offline voice: ${chosen.name} (quality=${chosen.quality}, total=${offlineMatching.size})")
        } catch (e: Exception) {
            Log.w(TAG, "Could not apply voice ${chosen.name}: ${e.message}")
        }
    }

    private fun scoreVoiceNaturalness(name: String): Int {
        val lower = name.lowercase(Locale.ROOT)
        var score = 0
        if (lower.contains("local")) score += 40
        if (lower.contains("neural") || lower.contains("wavenet")) score += 50
        // Google's newer local Brazilian Portuguese voices (pt-br-x-ptd/pte/afs/jfs-local)
        if (lower.contains("pt-br-x-")) score += 30
        if (lower.contains("en-us-x-")) score += 30
        if (lower.contains("es-es-x-") || lower.contains("es-us-x-")) score += 30
        if (lower.contains("network")) score -= 100
        if (lower.contains("compact") || lower.contains("low")) score -= 30
        return score
    }

    fun cycleVoice(): Pair<Int, Int> {
        val engine = tts ?: return (0 to 0)
        if (availableOfflineVoices.size <= 1) {
            return (1 to availableOfflineVoices.size)
        }
        activeVoiceIndex = (activeVoiceIndex + 1) % availableOfflineVoices.size
        val chosen = availableOfflineVoices[activeVoiceIndex]
        try {
            engine.voice = chosen
            val langPrefix = getTargetLocale().language.lowercase(Locale.ROOT)
            context.getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString("${KEY_TTS_VOICE_PREFIX}_$langPrefix", chosen.name)
                .apply()
        } catch (_: Exception) {
        }
        if (isPlaying && !isPaused) {
            speakCurrentChunk()
        }
        notifyState()
        return (activeVoiceIndex + 1) to availableOfflineVoices.size
    }

    fun startFresh(text: String) {
        val newChunks = ScreenTextMerger.splitIntoTtsChunks(text)
        if (newChunks.isEmpty()) return
        stopInternal()
        chunks.clear()
        chunks.addAll(newChunks)
        fullTextBuilder.clear()
        fullTextBuilder.append(ScreenTextMerger.reflowOcrParagraphs(text))
        currentIndex = 0
        isPlaying = true
        isPaused = false
        configureBestOfflineVoice()
        speakCurrentChunk()
        notifyState()
    }

    fun appendContinuation(nextRawText: String): Boolean {
        val existing = fullTextBuilder.toString()
        val addition = ScreenTextMerger.extractNewContinuation(existing, nextRawText)
        if (addition.isBlank()) return false

        val reflowedAddition = ScreenTextMerger.reflowOcrParagraphs(addition)
        val newChunks = ScreenTextMerger.splitIntoTtsChunks(reflowedAddition)
        if (newChunks.isEmpty()) return false

        val wasFinished = !isPlaying && !isPaused
        if (fullTextBuilder.isNotEmpty()) fullTextBuilder.append('\n')
        fullTextBuilder.append(reflowedAddition)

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
        engine.setPitch(NATURAL_PITCH)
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
                fullText = fullTextBuilder.toString(),
                voiceIndex = if (availableOfflineVoices.isNotEmpty()) activeVoiceIndex + 1 else 0,
                voiceCount = availableOfflineVoices.size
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
        private const val TAG = "OfflineTtsReader"
        private const val GOOGLE_TTS_PACKAGE = "com.google.android.tts"
        private const val KEY_TTS_SPEED = "reader_tts_speed"
        private const val KEY_TTS_VOICE_PREFIX = "reader_tts_voice"
        private const val NATURAL_PITCH = 0.98f
        private val SPEED_STEPS = listOf(1.0f, 1.15f, 1.3f, 1.5f, 1.75f, 2.0f)
    }
}
