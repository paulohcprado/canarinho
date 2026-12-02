package org.canarinho.voice.ml

import java.text.Normalizer
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Pure, deterministic on-device ML scoring & decision algorithms:
 * - LFU + exponential time-decay priority scoring for bounded local DB pruning
 * - UCB1 Multi-Armed Bandit thread-count optimizer minimizing Real-Time Factor (RTF)
 * - Confidence-gated LLM fast-path classifier to skip slow LLM calls when safe
 */
object AdaptiveScoring {

    private const val HALF_LIFE_DAYS = 14.0
    private val DECAY_LAMBDA = ln(2.0) / HALF_LIFE_DAYS

    data class ThreadArmStat(
        val threadCount: Int,
        val sampleCount: Int,
        val avgRtf: Float
    )

    /**
     * Combines usage frequency (LFU) with exponential recency decay so frequently used
     * phrases and personal vocabulary always stay prioritized over one-off stale entries.
     */
    fun computePriority(
        hitCount: Int,
        ageDays: Double,
        confidence: Float = 1.0f
    ): Double {
        val safeHits = hitCount.coerceAtLeast(1).toDouble()
        val safeAge = ageDays.coerceAtLeast(0.0)
        val recencyWeight = exp(-DECAY_LAMBDA * safeAge)
        val freqTerm = safeHits * (0.25 + 0.75 * recencyWeight)
        return freqTerm + (confidence.coerceIn(0f, 1f) * 0.5)
    }

    /**
     * Generates safe candidate CPU thread counts for big.LITTLE ARM SoCs.
     */
    fun candidateThreadCounts(cpuCores: Int, defaultThreads: Int): List<Int> {
        val maxSafe = cpuCores.coerceIn(2, 8)
        val candidates = linkedSetOf<Int>()
        candidates.add(defaultThreads.coerceIn(2, maxSafe))
        if (maxSafe >= 6) {
            candidates.add(4)
            candidates.add(6)
        }
        if (maxSafe >= 8) {
            candidates.add(8)
        }
        if (maxSafe == 4) {
            candidates.add(2)
            candidates.add(4)
        }
        return candidates.sorted()
    }

    /**
     * UCB1 (Upper Confidence Bound) bandit minimizing Real-Time Factor (RTF = decode_ms / audio_ms).
     * Explores each candidate thread count at least twice, then locks onto the fastest topology
     * for the user's exact device with gentle ongoing exploration.
     */
    fun selectOptimalThreads(
        cpuCores: Int,
        defaultThreads: Int,
        observedArms: List<ThreadArmStat>
    ): Int {
        val candidates = candidateThreadCounts(cpuCores, defaultThreads)
        val byThread = observedArms.associateBy { it.threadCount }

        // Warm-up exploration: ensure each candidate has at least 2 observations
        for (t in candidates) {
            val stat = byThread[t]
            if (stat == null || stat.sampleCount < 2) {
                return t
            }
        }

        val totalSamples = candidates.sumOf { byThread[it]!!.sampleCount }.coerceAtLeast(1)
        var bestThread = defaultThreads.coerceIn(2, cpuCores.coerceIn(2, 8))
        var bestScore = Double.NEGATIVE_INFINITY

        for (t in candidates) {
            val stat = byThread[t]!!
            // Higher reward = lower RTF (faster transcription)
            val reward = 1.0 / stat.avgRtf.coerceIn(0.05f, 3.0f).toDouble()
            val explorationBonus = 0.25 * sqrt(ln(totalSamples.toDouble()) / stat.sampleCount.toDouble())
            val score = reward + explorationBonus
            if (score > bestScore) {
                bestScore = score
                bestThread = t
            }
        }
        return bestThread
    }

    /**
     * Determines whether we can safely bypass the heavy Qwen 2.5 LLM pass and return immediately
     * (< 2 ms instead of 1.5s–5s) without sacrificing transcription quality.
     */
    fun shouldSkipLlmRefiner(
        cleanedText: String,
        exactCacheHit: Boolean,
        phraseRulesApplied: Int,
        knownVocabRatio: Float,
        historicalNoOpRate: Float,
        historicalSamples: Int,
        hasCustomContext: Boolean
    ): Boolean {
        if (cleanedText.isBlank()) return true
        if (exactCacheHit) return true

        val words = tokenizeWords(cleanedText)
        if (words.isEmpty()) return true

        // Short/medium utterance where learned rules already fixed known patterns or speech is clean
        val hasCleanEnding = cleanedText.last() in charArrayOf('.', '!', '?')
        val reasonableLength = cleanedText.length <= 160 && words.size <= 26

        if (phraseRulesApplied > 0 && reasonableLength && knownVocabRatio >= 0.65f) {
            return true
        }

        // Learned online confidence: if Whisper + cleanup already yields unchanged output >= 72%
        // of the time on this model/language and >= 75% of words are in the user's known vocabulary
        if (!hasCustomContext &&
            reasonableLength &&
            hasCleanEnding &&
            historicalSamples >= 5 &&
            historicalNoOpRate >= 0.72f &&
            knownVocabRatio >= 0.75f
        ) {
            return true
        }

        // Ultra-short crisp command (<= 4 words) with well-known vocabulary
        if (words.size <= 4 &&
            historicalSamples >= 3 &&
            historicalNoOpRate >= 0.65f &&
            knownVocabRatio >= 0.80f
        ) {
            return true
        }

        return false
    }

    fun normalizeKey(text: String): String {
        val decomposed = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
            .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    fun tokenizeWords(text: String): List<String> {
        val norm = normalizeKey(text)
        if (norm.isEmpty()) return emptyList()
        return norm.split(' ').filter { it.length >= 2 }
    }

    /**
     * Extracts high-precision single-word phonetic correction pairs when Whisper and Qwen
     * produced aligned sentences of the same word length (e.g. "guitrão" -> "GitHub").
     */
    fun extractWordCorrectionPairs(rawCleaned: String, refined: String): List<Pair<String, String>> {
        val rawTokens = rawCleaned.trim().split(Regex("""\s+""")).filter { it.isNotEmpty() }
        val refTokens = refined.trim().split(Regex("""\s+""")).filter { it.isNotEmpty() }
        if (rawTokens.size != refTokens.size || rawTokens.isEmpty()) return emptyList()

        val pairs = ArrayList<Pair<String, String>>()
        for (i in rawTokens.indices) {
            val rawWord = rawTokens[i].trim(',', '.', ';', ':', '!', '?', '"', '\'', '(', ')')
            val refWord = refTokens[i].trim(',', '.', ';', ':', '!', '?', '"', '\'', '(', ')')
            if (rawWord.length < 3 || refWord.length < 2) continue
            val rawKey = normalizeKey(rawWord)
            val refKey = normalizeKey(refWord)
            if (rawKey.isEmpty() || refKey.isEmpty()) continue
            if (rawWord != refWord && (rawKey != refKey || refWord.any { it.isUpperCase() } || refWord != rawWord.lowercase())) {
                // Avoid trivial sentence-start capitalization rules on common lowercase words
                if (i == 0 && rawWord.equals(refWord, ignoreCase = true) && refWord.drop(1) == refWord.drop(1).lowercase()) {
                    continue
                }
                pairs.add(rawKey to refWord)
            }
        }
        return pairs
    }
}
