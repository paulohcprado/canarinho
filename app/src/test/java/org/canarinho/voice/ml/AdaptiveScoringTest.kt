package org.canarinho.voice.ml

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveScoringTest {

    @Test
    fun computePriority_favorsHighFrequencyAndRecency() {
        val hotRecent = AdaptiveScoring.computePriority(hitCount = 25, ageDays = 1.0, confidence = 0.95f)
        val coldRecent = AdaptiveScoring.computePriority(hitCount = 1, ageDays = 1.0, confidence = 0.95f)
        val hotStale = AdaptiveScoring.computePriority(hitCount = 25, ageDays = 45.0, confidence = 0.95f)
        val coldStale = AdaptiveScoring.computePriority(hitCount = 1, ageDays = 45.0, confidence = 0.95f)

        assertTrue(hotRecent > coldRecent)
        assertTrue(hotRecent > hotStale)
        assertTrue(hotStale > coldRecent)
        assertTrue(coldRecent > coldStale)
    }

    @Test
    fun selectOptimalThreads_exploresWarmupThenPicksFastestArm() {
        // Warm-up: 4 threads has 0 observations -> should explore 4 first
        val warmupChoice = AdaptiveScoring.selectOptimalThreads(
            cpuCores = 8,
            defaultThreads = 8,
            observedArms = listOf(
                AdaptiveScoring.ThreadArmStat(threadCount = 8, sampleCount = 5, avgRtf = 0.45f)
            )
        )
        assertEquals(4, warmupChoice)

        // Post-warmup: 4 threads is clearly fastest (lowest RTF) on big.LITTLE topology
        val tunedChoice = AdaptiveScoring.selectOptimalThreads(
            cpuCores = 8,
            defaultThreads = 8,
            observedArms = listOf(
                AdaptiveScoring.ThreadArmStat(threadCount = 4, sampleCount = 10, avgRtf = 0.19f),
                AdaptiveScoring.ThreadArmStat(threadCount = 6, sampleCount = 10, avgRtf = 0.27f),
                AdaptiveScoring.ThreadArmStat(threadCount = 8, sampleCount = 10, avgRtf = 0.42f)
            )
        )
        assertEquals(4, tunedChoice)
    }

    @Test
    fun shouldSkipLlmRefiner_respectsSafetyBoundaries() {
        // Exact cache hit always skips LLM
        assertTrue(
            AdaptiveScoring.shouldSkipLlmRefiner(
                cleanedText = "Bom dia, tudo bem?",
                exactCacheHit = true,
                phraseRulesApplied = 0,
                knownVocabRatio = 0.1f,
                historicalNoOpRate = 0f,
                historicalSamples = 0,
                hasCustomContext = true
            )
        )

        // Clean familiar utterance with high historical no-op rate skips LLM
        assertTrue(
            AdaptiveScoring.shouldSkipLlmRefiner(
                cleanedText = "Vamos revisar o projeto hoje.",
                exactCacheHit = false,
                phraseRulesApplied = 0,
                knownVocabRatio = 0.85f,
                historicalNoOpRate = 0.80f,
                historicalSamples = 12,
                hasCustomContext = false
            )
        )

        // Unfamiliar vocabulary on long sentence must NOT skip LLM
        assertFalse(
            AdaptiveScoring.shouldSkipLlmRefiner(
                cleanedText = "Esta frase longa possui termos tecnicos novos e complexos que ainda nao apareceram na base local de vocabulario do usuario para validacao gramatical detalhada e precisa.",
                exactCacheHit = false,
                phraseRulesApplied = 0,
                knownVocabRatio = 0.20f,
                historicalNoOpRate = 0.80f,
                historicalSamples = 20,
                hasCustomContext = false
            )
        )
    }

    @Test
    fun extractWordCorrectionPairs_extractsPhoneticFixesWithoutTrivialCapitalization() {
        val pairs = AdaptiveScoring.extractWordCorrectionPairs(
            rawCleaned = "amanha vamos publicar no guitrao a nova realize",
            refined = "Amanhã vamos publicar no GitHub a nova release"
        )
        val map = pairs.toMap()
        assertEquals("GitHub", map["guitrao"])
        assertEquals("release", map["realize"])
        assertEquals("Amanhã", map["amanha"])
        assertFalse(map.containsKey("vamos"))
    }
}
