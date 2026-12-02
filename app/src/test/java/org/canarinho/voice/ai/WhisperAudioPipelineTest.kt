package org.canarinho.voice.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class WhisperAudioPipelineTest {

    private fun generateTone(seconds: Float, freqHz: Double = 300.0, amp: Float = 0.25f): FloatArray {
        val n = (seconds * 16000).toInt()
        return FloatArray(n) { i ->
            (amp * sin(2.0 * Math.PI * freqHz * i / 16000.0)).toFloat()
        }
    }

    @Test
    fun splitSamplesIntoSmartChunks_shortAudioRemainsSingleChunk() {
        val audio = generateTone(12f)
        val chunks = WhisperEngine.splitSamplesIntoSmartChunks(audio)
        assertEquals(1, chunks.size)
        assertEquals(audio.size, chunks[0].size)
    }

    @Test
    fun splitSamplesIntoSmartChunks_longAudioSplitsAtQuietPauseUnder30Seconds() {
        // 20s speech + 1s silence + 20s speech + 1s silence + 12s speech = 54s
        val speech20 = generateTone(20f)
        val pause1 = FloatArray(16000) { 0f }
        val speech12 = generateTone(12f)
        val combined = speech20 + pause1 + speech20 + pause1 + speech12

        val chunks = WhisperEngine.splitSamplesIntoSmartChunks(combined)
        assertTrue("Long audio must split into multiple chunks", chunks.size >= 2)
        for (c in chunks) {
            assertTrue(
                "Every chunk must remain safely below Whisper's 30s ceiling",
                c.size <= 27 * 16000
            )
        }
    }

    @Test
    fun compressLongSilences_shrinksDeadPausesWhileKeepingSpeech() {
        val speech1 = generateTone(2.0f)
        val deadPause = FloatArray(16000 * 3) { 0.0005f } // 3 seconds of silence
        val speech2 = generateTone(2.0f)
        val raw = speech1 + deadPause + speech2

        val compact = WhisperEngine.compressLongSilences(raw, silenceThreshold = 0.008f)
        assertTrue("Compressed audio should be noticeably shorter", compact.size < raw.size - 16000)
        assertTrue("Speech energy must be preserved", compact.size > speech1.size + speech2.size)
    }

    @Test
    fun joinChunkTranscripts_deduplicatesOverlapWordCleanly() {
        val joined = WhisperEngine.joinChunkTranscripts(
            listOf(
                "Precisamos revisar o documento",
                "documento antes da reunião de amanhã.",
                "amanhã vamos enviar tudo."
            )
        )
        assertEquals("Precisamos revisar o documento antes da reunião de amanhã. vamos enviar tudo.", joined)
    }
}
