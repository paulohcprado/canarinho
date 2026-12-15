package org.canarinho.voice.ai

import org.canarinho.voice.audio.DictationHistoryStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ParakeetAndHistoryTest {

    @Test
    fun parakeetHotwords_formatsDeduplicatesAndFiltersTerms() {
        val formatted = ParakeetEngine.formatHotwordsFileContent(
            "Canarinho, GitHub; Chatwoot, canarinho, a, pull   request\nwebhook"
        )
        val lines = formatted.lines()
        assertEquals(listOf("Canarinho", "GitHub", "Chatwoot", "pull request", "webhook"), lines)
    }

    @Test
    fun dictationHistory_savesAudioProtectsStarredItemsAndUpdatesRetranscription() {
        val tempRoot = File(System.getProperty("java.io.tmpdir"), "canarinho-hist-test-${System.nanoTime()}")
        tempRoot.mkdirs()
        try {
            val samples = FloatArray(1600) { i -> ((i % 100) / 100f) - 0.5f }
            val first = DictationHistoryStore.saveEntryToDir(
                rootDir = tempRoot,
                rawText = "texto bruto um",
                finalText = "Texto final um.",
                modelUsed = "small",
                durationSec = 1.5f,
                samples = samples,
                maxEntries = 2
            )
            assertTrue(first.hasAudio)

            // Favorita o primeiro item para que ele NÃO seja removido pela rotação
            assertTrue(DictationHistoryStore.toggleStarInDir(tempRoot, first.id))

            val second = DictationHistoryStore.saveEntryToDir(
                rootDir = tempRoot,
                rawText = "texto dois",
                finalText = "Texto dois.",
                modelUsed = "small",
                durationSec = 1.0f,
                samples = samples,
                maxEntries = 2
            )
            val third = DictationHistoryStore.saveEntryToDir(
                rootDir = tempRoot,
                rawText = "texto tres",
                finalText = "Texto três.",
                modelUsed = "parakeet",
                durationSec = 2.0f,
                samples = samples,
                maxEntries = 2
            )

            val list = DictationHistoryStore.listEntriesFromDir(tempRoot)
            assertEquals(2, list.size)
            assertTrue(list.any { it.id == first.id && it.starred })
            assertTrue(list.any { it.id == third.id })
            assertFalse(list.any { it.id == second.id })

            // Confere leitura fiel do PCM16 salvo para retranscrição
            val reloaded = DictationHistoryStore.loadAudioSamplesFromDir(tempRoot, first.id)
            assertNotNull(reloaded)
            assertEquals(samples.size, reloaded!!.size)
            assertTrue(abs(reloaded[50] - samples[50]) < 0.002f)

            // Atualiza resultado após retranscrição com outro modelo
            DictationHistoryStore.updateEntryResultInDir(
                rootDir = tempRoot,
                entryId = first.id,
                newRawText = "Texto final um corrigido.",
                newFinalText = "Texto final um corrigido.",
                newModelUsed = "parakeet+ia"
            )
            val updated = DictationHistoryStore.listEntriesFromDir(tempRoot).first { it.id == first.id }
            assertEquals("parakeet+ia", updated.modelUsed)
            assertEquals("Texto final um corrigido.", updated.finalText)

            DictationHistoryStore.clearAllInDir(tempRoot)
            assertTrue(DictationHistoryStore.listEntriesFromDir(tempRoot).isEmpty())
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}
