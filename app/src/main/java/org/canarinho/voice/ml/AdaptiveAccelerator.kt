package org.canarinho.voice.ml

import android.content.Context
import org.canarinho.voice.ai.CanarinhoEngineManager
import java.util.concurrent.atomic.AtomicInteger

/**
 * High-level facade coordinating Canarinho's on-device adaptive ML acceleration:
 * - Respects user ON/OFF toggle and Max DB Size MB setting
 * - Accelerates repeated/familiar speech via learned correction fast-path (< 2 ms)
 * - Auto-tunes CPU thread count via UCB1 Bandit for the exact phone's ARM topology
 * - Provides AES-256-GCM password-encrypted export & import of the local SQLite store
 */
object AdaptiveAccelerator {

    const val KEY_ADAPTIVE_ML_ENABLED = "adaptive_ml_enabled"
    const val KEY_ADAPTIVE_MAX_DB_MB = "adaptive_ml_max_db_mb"
    const val DEFAULT_MAX_DB_MB = 5
    val ALLOWED_MAX_MB_OPTIONS = listOf(2, 5, 10, 25, 50)

    @Volatile
    private var dbInstance: AdaptiveLearningDb? = null
    private val writesSincePrune = AtomicInteger(0)

    data class FastRefineResult(
        val text: String,
        val shouldSkipLlm: Boolean,
        val exactHit: Boolean,
        val rulesApplied: Int,
        val estimatedSavedMs: Long
    )

    data class UiStats(
        val enabled: Boolean,
        val maxDbMb: Int,
        val dbSizeBytes: Long,
        val learnedPatterns: Int,
        val learnedWords: Int,
        val llmSkips: Int,
        val totalMsSaved: Long,
        val bestThreads: Int?
    )

    fun getDb(context: Context): AdaptiveLearningDb {
        return dbInstance ?: synchronized(this) {
            dbInstance ?: AdaptiveLearningDb(context.applicationContext).also { dbInstance = it }
        }
    }

    fun isEnabled(context: Context): Boolean {
        return context.applicationContext
            .getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ADAPTIVE_ML_ENABLED, true)
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        context.applicationContext
            .getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ADAPTIVE_ML_ENABLED, enabled)
            .apply()
    }

    fun getMaxDbMb(context: Context): Int {
        val raw = context.applicationContext
            .getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_ADAPTIVE_MAX_DB_MB, DEFAULT_MAX_DB_MB)
        return raw.coerceIn(1, 100)
    }

    fun setMaxDbMb(context: Context, maxMb: Int) {
        val clamped = maxMb.coerceIn(1, 100)
        context.applicationContext
            .getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_ADAPTIVE_MAX_DB_MB, clamped)
            .apply()
        getDb(context).enforceStorageLimit(clamped)
    }

    fun recommendThreads(
        context: Context,
        modelType: String,
        langCode: String,
        cpuCores: Int,
        defaultThreads: Int
    ): Int {
        if (!isEnabled(context)) return defaultThreads
        val profiles = getDb(context).getProfiles(modelType, langCode)
        val arms = profiles.map {
            AdaptiveScoring.ThreadArmStat(
                threadCount = it.threadCount,
                sampleCount = it.sampleCount,
                avgRtf = it.avgRtf
            )
        }
        return AdaptiveScoring.selectOptimalThreads(cpuCores, defaultThreads, arms)
    }

    fun getLearnedRtf(
        context: Context,
        modelType: String,
        langCode: String,
        defaultRtf: Float
    ): Float {
        if (!isEnabled(context)) return defaultRtf
        val profiles = getDb(context).getProfiles(modelType, langCode)
        if (profiles.isEmpty()) return defaultRtf
        val weightedSum = profiles.sumOf { (it.avgRtf * it.sampleCount).toDouble() }
        val total = profiles.sumOf { it.sampleCount }.coerceAtLeast(1)
        return (weightedSum / total).toFloat().coerceIn(0.08f, 1.8f)
    }

    fun tryFastRefine(
        context: Context,
        cleanedText: String,
        langCode: String,
        modelType: String,
        hasCustomContext: Boolean
    ): FastRefineResult {
        if (!isEnabled(context) || cleanedText.isBlank()) {
            return FastRefineResult(cleanedText, shouldSkipLlm = false, exactHit = false, rulesApplied = 0, estimatedSavedMs = 0L)
        }

        val db = getDb(context)
        val profiles = db.getProfiles(modelType, langCode)
        val totalSamples = profiles.sumOf { it.sampleCount }
        val totalNoOp = profiles.sumOf { it.llmNoOpCount }
        val noOpRate = if (totalSamples > 0) totalNoOp.toFloat() / totalSamples.toFloat() else 0f
        val avgRefinerMs = profiles
            .filter { it.avgRefinerMs > 100f }
            .map { it.avgRefinerMs }
            .average()
            .takeIf { !it.isNaN() }?.toLong() ?: 1600L

        // 1. Exact learned correction cache lookup (< 1 ms)
        val normKey = AdaptiveScoring.normalizeKey(cleanedText)
        val exact = db.findExactCorrection(normKey, langCode)
        if (exact != null && exact.hitCount >= 2 && exact.confidence >= 0.85f) {
            return FastRefineResult(
                text = exact.targetText,
                shouldSkipLlm = true,
                exactHit = true,
                rulesApplied = 1,
                estimatedSavedMs = avgRefinerMs
            )
        }

        // 2. High-frequency learned word/phrase substitutions
        val phraseRules = db.findPhraseRules(langCode, minHits = 2, limit = 250)
        var working = cleanedText
        var applied = 0
        if (phraseRules.isNotEmpty()) {
            val ruleMap = phraseRules.associate { it.normSource to it.targetText }
            val tokens = working.split(Regex("""\s+"""))
            val rebuilt = tokens.map { token ->
                val leading = token.takeWhile { !it.isLetterOrDigit() }
                val trailing = token.takeLastWhile { !it.isLetterOrDigit() }
                val core = token.removePrefix(leading).removeSuffix(trailing)
                val normCore = AdaptiveScoring.normalizeKey(core)
                val replacement = ruleMap[normCore]
                if (replacement != null && replacement != core) {
                    applied++
                    leading + replacement + trailing
                } else {
                    token
                }
            }
            if (applied > 0) {
                working = rebuilt.joinToString(" ")
            }
        }

        // 3. Learned clean-speech skip classifier
        val vocabWords = AdaptiveScoring.tokenizeWords(working)
        val knownVocabRatio = db.computeKnownVocabRatio(vocabWords, langCode)
        val canSkip = AdaptiveScoring.shouldSkipLlmRefiner(
            cleanedText = working,
            exactCacheHit = false,
            phraseRulesApplied = applied,
            knownVocabRatio = knownVocabRatio,
            historicalNoOpRate = noOpRate,
            historicalSamples = totalSamples,
            hasCustomContext = hasCustomContext
        )

        return FastRefineResult(
            text = working,
            shouldSkipLlm = canSkip,
            exactHit = false,
            rulesApplied = applied,
            estimatedSavedMs = if (canSkip) avgRefinerMs else 0L
        )
    }

    fun recordObservation(
        context: Context,
        modelType: String,
        langCode: String,
        threadCount: Int,
        whisperMs: Long,
        refinerMs: Long,
        audioDurationSec: Float,
        cleanedInput: String,
        finalOutput: String,
        llmSkipped: Boolean,
        estimatedSavedMs: Long
    ) {
        if (!isEnabled(context)) return
        val db = getDb(context)

        val normIn = AdaptiveScoring.normalizeKey(cleanedInput)
        val normOut = AdaptiveScoring.normalizeKey(finalOutput)
        val llmNoOp = !llmSkipped && normIn == normOut

        db.recordPerfObservation(
            modelType = modelType,
            langCode = langCode,
            threadCount = threadCount,
            whisperMs = whisperMs,
            refinerMs = refinerMs,
            audioDurationSec = audioDurationSec,
            llmSkipped = llmSkipped,
            llmNoOp = llmNoOp,
            estimatedMsSaved = estimatedSavedMs
        )

        if (finalOutput.isNotBlank()) {
            // Learn full utterance pattern (bounded length so DB stays compact and high-signal)
            if (normIn.isNotBlank() && cleanedInput.length <= 220 && finalOutput.length <= 240) {
                db.upsertCorrection(
                    normSource = normIn,
                    langCode = langCode,
                    targetText = finalOutput,
                    isPhraseRule = false,
                    confidence = if (llmSkipped) 0.95f else 0.92f
                )
            }

            // Extract word-level phonetic replacements if LLM refined the text
            if (!llmSkipped && cleanedInput != finalOutput) {
                val wordPairs = AdaptiveScoring.extractWordCorrectionPairs(cleanedInput, finalOutput)
                for ((srcNorm, targetWord) in wordPairs) {
                    db.upsertCorrection(
                        normSource = srcNorm,
                        langCode = langCode,
                        targetText = targetWord,
                        isPhraseRule = true,
                        confidence = 0.90f
                    )
                }
            }

            // Record personal vocabulary frequencies
            val words = finalOutput
                .split(Regex("""\s+"""))
                .map { it.trim(',', '.', ';', ':', '!', '?', '"', '\'', '(', ')') }
                .filter { it.length >= 2 }
            db.recordVocabularyWords(words, langCode)
        }

        // Periodically enforce configured max DB size (every 10 observations)
        if (writesSincePrune.incrementAndGet() % 10 == 0) {
            db.enforceStorageLimit(getMaxDbMb(context))
        }
    }

    fun getUiStats(context: Context, modelType: String, langCode: String): UiStats {
        val db = getDb(context)
        val stats = db.getStats()
        val profiles = db.getProfiles(modelType, langCode)
        val bestThread = profiles
            .filter { it.sampleCount >= 2 }
            .minByOrNull { it.avgRtf }
            ?.threadCount
        return UiStats(
            enabled = isEnabled(context),
            maxDbMb = getMaxDbMb(context),
            dbSizeBytes = stats.dbSizeBytes,
            learnedPatterns = stats.correctionsCount,
            learnedWords = stats.vocabularyCount,
            llmSkips = stats.totalLlmSkips,
            totalMsSaved = stats.totalMsSaved,
            bestThreads = bestThread
        )
    }

    fun exportEncryptedBackup(context: Context, password: String): ByteArray {
        val plain = getDb(context).exportToJsonBytes()
        return AdaptiveCrypto.encrypt(plain, password)
    }

    fun importEncryptedBackup(
        context: Context,
        encryptedBytes: ByteArray,
        password: String
    ): AdaptiveLearningDb.ImportSummary {
        val plain = AdaptiveCrypto.decrypt(encryptedBytes, password)
        return getDb(context).importFromJsonBytes(plain, getMaxDbMb(context))
    }

    fun clearLocalDatabase(context: Context) {
        getDb(context).clearAll()
    }

    internal fun resetForTesting() {
        synchronized(this) {
            try {
                dbInstance?.close()
            } catch (_: Exception) {
            }
            dbInstance = null
            writesSincePrune.set(0)
        }
    }
}
