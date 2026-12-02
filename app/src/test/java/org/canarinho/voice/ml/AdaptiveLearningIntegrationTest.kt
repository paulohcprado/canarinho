package org.canarinho.voice.ml

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.security.GeneralSecurityException

/**
 * Integration tests exercising the real SQLite AdaptiveLearningDb, AdaptiveAccelerator,
 * SharedPreferences toggles, LFU+Time-Decay storage-cap pruning, and AES-256-GCM backup/restore.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AdaptiveLearningIntegrationTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        AdaptiveAccelerator.resetForTesting()
        context = ApplicationProvider.getApplicationContext()
        AdaptiveAccelerator.setEnabled(context, true)
        AdaptiveAccelerator.setMaxDbMb(context, 5)
        AdaptiveAccelerator.clearLocalDatabase(context)
    }

    @After
    fun tearDown() {
        AdaptiveAccelerator.clearLocalDatabase(context)
        AdaptiveAccelerator.resetForTesting()
    }

    @Test
    fun endToEndLearning_transitionsFromFullLlmToFastPathAndTracksSavedTime() {
        val raw = "amanha eu vo subir a realize no guitrao"
        val refined = "Amanhã eu vou subir a release no GitHub."

        // Before learning: should not skip LLM
        val initial = AdaptiveAccelerator.tryFastRefine(
            context = context,
            cleanedText = raw,
            langCode = "pt",
            modelType = "turbo",
            hasCustomContext = false
        )
        assertFalse(initial.shouldSkipLlm)

        // Simulate 2 transcriptions refined by Qwen 2.5
        repeat(2) {
            AdaptiveAccelerator.recordObservation(
                context = context,
                modelType = "turbo",
                langCode = "pt",
                threadCount = 4,
                whisperMs = 620,
                refinerMs = 2100,
                audioDurationSec = 3.0f,
                cleanedInput = raw,
                finalOutput = refined,
                llmSkipped = false,
                estimatedSavedMs = 0
            )
        }

        // 3rd time: fast-path cache hit skips slow LLM (< 2 ms) and returns learned text
        val accelerated = AdaptiveAccelerator.tryFastRefine(
            context = context,
            cleanedText = raw,
            langCode = "pt",
            modelType = "turbo",
            hasCustomContext = false
        )
        assertTrue(accelerated.shouldSkipLlm)
        assertTrue(accelerated.exactHit)
        assertEquals(refined, accelerated.text)
        assertTrue(accelerated.estimatedSavedMs >= 1500L)

        // Record skipped execution and verify stats reflect acceleration
        AdaptiveAccelerator.recordObservation(
            context = context,
            modelType = "turbo",
            langCode = "pt",
            threadCount = 4,
            whisperMs = 590,
            refinerMs = 0,
            audioDurationSec = 3.0f,
            cleanedInput = raw,
            finalOutput = accelerated.text,
            llmSkipped = true,
            estimatedSavedMs = accelerated.estimatedSavedMs
        )

        val stats = AdaptiveAccelerator.getUiStats(context, "turbo", "pt")
        assertTrue(stats.enabled)
        assertTrue(stats.learnedPatterns >= 1)
        assertTrue(stats.learnedWords >= 4)
        assertEquals(1, stats.llmSkips)
        assertTrue(stats.totalMsSaved >= 1500L)
    }

    @Test
    fun storageCapPruning_preservesMostUsedItemsAndEvictsStaleRareEntries() {
        val db = AdaptiveAccelerator.getDb(context)
        val now = System.currentTimeMillis()
        val sixtyDaysAgo = now - (60L * 86_400_000L)

        // Insert 5 hot, frequently used items
        for (i in 1..5) {
            repeat(15) {
                db.upsertCorrection(
                    normSource = "frase frequente $i",
                    langCode = "pt",
                    targetText = "Frase frequente $i.",
                    isPhraseRule = false,
                    confidence = 0.95f,
                    nowMs = now
                )
            }
        }

        // Insert 25 stale one-off items from 60 days ago
        for (i in 1..25) {
            db.upsertCorrection(
                normSource = "frase rara antiga $i",
                langCode = "pt",
                targetText = "Frase rara antiga $i.",
                isPhraseRule = false,
                confidence = 0.85f,
                nowMs = sixtyDaysAgo
            )
        }

        assertEquals(30, db.getStats().correctionsCount)

        // Enforce tight row budget (max 10 rows -> prunes down to ~8 highest-priority rows)
        val deleted = db.enforceStorageLimit(
            maxSizeMb = 2,
            maxCorrectionsOverride = 10,
            nowMs = now
        )
        assertTrue("Expected low-priority stale rows to be pruned", deleted >= 20)
        assertTrue(db.getStats().correctionsCount <= 10)

        // All 5 hot frequent items MUST have survived pruning
        for (i in 1..5) {
            assertNotNull(
                "Hot frequent item $i must survive pruning",
                db.findExactCorrection("frase frequente $i", "pt")
            )
        }
        // At least some stale rare items must have been evicted
        val survivingStale = (1..25).count { db.findExactCorrection("frase rara antiga $it", "pt") != null }
        assertTrue("Stale rare entries should be evicted first", survivingStale <= 5)
    }

    @Test
    fun encryptedExportAndImport_restoresFullStateAndRejectsWrongPassword() {
        val raw = "bom dia equipe vamos alinhar"
        val refined = "Bom dia, equipe! Vamos alinhar."

        repeat(3) {
            AdaptiveAccelerator.recordObservation(
                context = context,
                modelType = "turbo",
                langCode = "pt",
                threadCount = 6,
                whisperMs = 500,
                refinerMs = 1800,
                audioDurationSec = 2.5f,
                cleanedInput = raw,
                finalOutput = refined,
                llmSkipped = false,
                estimatedSavedMs = 0
            )
        }

        val encryptedBytes = AdaptiveAccelerator.exportEncryptedBackup(context, "Canarinho@2026")
        assertTrue(encryptedBytes.size > 48)

        // Wipe local DB completely
        AdaptiveAccelerator.clearLocalDatabase(context)
        assertEquals(0, AdaptiveAccelerator.getDb(context).getStats().correctionsCount)
        assertNull(AdaptiveAccelerator.getDb(context).findExactCorrection(raw, "pt"))

        // Wrong password must fail cleanly
        var failedWithWrongPw = false
        try {
            AdaptiveAccelerator.importEncryptedBackup(context, encryptedBytes, "WrongPassword!")
        } catch (_: GeneralSecurityException) {
            failedWithWrongPw = true
        }
        assertTrue(failedWithWrongPw)
        assertEquals(0, AdaptiveAccelerator.getDb(context).getStats().correctionsCount)

        // Correct password restores everything cleanly
        val summary = AdaptiveAccelerator.importEncryptedBackup(context, encryptedBytes, "Canarinho@2026")
        assertTrue(summary.correctionsImported >= 1)
        assertTrue(summary.vocabularyImported >= 3)
        assertEquals(1, summary.profilesImported)

        val restored = AdaptiveAccelerator.getDb(context).findExactCorrection(raw, "pt")
        assertNotNull(restored)
        assertEquals(refined, restored?.targetText)
        assertEquals(3, restored?.hitCount)
    }

    @Test
    fun adaptiveToggleOff_disablesLearningAndFastPathWithoutErasingExistingDb() {
        val raw = "teste desligado"
        val refined = "Teste desligado."
        repeat(2) {
            AdaptiveAccelerator.recordObservation(
                context = context,
                modelType = "small",
                langCode = "pt",
                threadCount = 4,
                whisperMs = 300,
                refinerMs = 900,
                audioDurationSec = 1.5f,
                cleanedInput = raw,
                finalOutput = refined,
                llmSkipped = false,
                estimatedSavedMs = 0
            )
        }

        // Turn OFF adaptive ML
        AdaptiveAccelerator.setEnabled(context, false)

        val fastWhenOff = AdaptiveAccelerator.tryFastRefine(
            context = context,
            cleanedText = raw,
            langCode = "pt",
            modelType = "small",
            hasCustomContext = false
        )
        assertFalse(fastWhenOff.shouldSkipLlm)

        // Writing while OFF must be ignored
        val beforeCount = AdaptiveAccelerator.getDb(context).getStats().correctionsCount
        AdaptiveAccelerator.recordObservation(
            context = context,
            modelType = "small",
            langCode = "pt",
            threadCount = 4,
            whisperMs = 300,
            refinerMs = 900,
            audioDurationSec = 1.5f,
            cleanedInput = "frase nova enquanto desligado",
            finalOutput = "Frase nova enquanto desligado.",
            llmSkipped = false,
            estimatedSavedMs = 0
        )
        assertEquals(beforeCount, AdaptiveAccelerator.getDb(context).getStats().correctionsCount)
    }
}
