package org.canarinho.voice.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenTextMergerTest {

    @Test
    fun extractNewContinuation_removesExactOverlappingLinesAfterScroll() {
        val page1 = """
            Introdução ao Privacy by Design
            Primeiro parágrafo importante sobre dados locais.
            Segundo parágrafo que fica no rodapé da tela.
            Terceiro parágrafo parcialmente visível.
        """.trimIndent()

        val page2 = """
            Segundo parágrafo que fica no rodapé da tela.
            Terceiro parágrafo parcialmente visível.
            Quarto parágrafo novo após rolar a tela.
            Quinto parágrafo concluindo o artigo.
        """.trimIndent()

        val continuation = ScreenTextMerger.extractNewContinuation(page1, page2)
        assertEquals(
            "Quarto parágrafo novo após rolar a tela.\nQuinto parágrafo concluindo o artigo.",
            continuation
        )
    }

    @Test
    fun extractNewContinuation_handlesMinorOcrNoiseAndStickyTopHeader() {
        val page1 = """
            Notícias de Tecnologia
            O processamento local protege a privacidade do usuário.
            A arquitetura remove permissões invasivas desde o início.
        """.trimIndent()

        val page2 = """
            Notícias de Tecnologia
            O processamento local protege a privacidade do usuario
            A arquitetura remove permissoes invasivas desde o inicio.
            Novos modelos quantizados rodam em segundos no celular.
        """.trimIndent()

        val continuation = ScreenTextMerger.extractNewContinuation(page1, page2)
        assertEquals("Novos modelos quantizados rodam em segundos no celular.", continuation)
    }

    @Test
    fun extractNewContinuation_returnsEmptyWhenNothingNewScrolled() {
        val page = "Linha um completa.\nLinha dois completa."
        val continuation = ScreenTextMerger.extractNewContinuation(page, page)
        assertEquals("", continuation)
    }

    @Test
    fun mergeSequentialBlocks_stitchesLongScrollingScreenshotSlicesCleanly() {
        val slices = listOf(
            "Parágrafo A.\nParágrafo B.\nParágrafo C.",
            "Parágrafo B.\nParágrafo C.\nParágrafo D.\nParágrafo E.",
            "Parágrafo E.\nParágrafo F final."
        )
        val merged = ScreenTextMerger.mergeSequentialBlocks(slices)
        assertEquals(
            "Parágrafo A.\nParágrafo B.\nParágrafo C.\nParágrafo D.\nParágrafo E.\nParágrafo F final.",
            merged
        )
    }

    @Test
    fun splitIntoTtsChunks_keepsReadableBoundsWithoutMidWordSplits() {
        val longText = "Primeira frase clara sobre privacidade. Segunda frase detalhando o funcionamento offline do Canarinho no Android. " +
            "Terceira frase explicando que o áudio e as capturas ficam apenas em memória RAM temporária e são descartados imediatamente após o processamento."
        val chunks = ScreenTextMerger.splitIntoTtsChunks(longText, maxChars = 120)
        assertTrue(chunks.size >= 2)
        for (chunk in chunks) {
            assertTrue("Chunk exceeded maxChars: ${chunk.length}", chunk.length <= 120)
        }
    }

    @Test
    fun reflowOcrParagraphs_joinsMidSentenceLineWrapsAndFixesHyphenation() {
        val ocrRaw = """
            O Canarinho é um aplica-
            tivo 100% offline criado
            para proteger sua privacidade.

            • Primeiro item da lista
            • Segundo item da lista
        """.trimIndent()

        val reflowed = ScreenTextMerger.reflowOcrParagraphs(ocrRaw)
        assertEquals(
            "O Canarinho é um aplicativo 100% offline criado para proteger sua privacidade.\n• Primeiro item da lista\n• Segundo item da lista",
            reflowed
        )
    }

    @Test
    fun splitIntoTtsChunks_keepsWrappedSentenceTogetherForNaturalProsody() {
        val wrapped = "Esta é uma frase única\nque o OCR quebrou\nem três linhas visuais."
        val chunks = ScreenTextMerger.splitIntoTtsChunks(wrapped, maxChars = 260)
        assertEquals(1, chunks.size)
        assertEquals("Esta é uma frase única que o OCR quebrou em três linhas visuais.", chunks[0])
    }

    @Test
    fun hasSignificantVisualChange_ignoresTinyNoiseAndDetectsScroll() {
        val base = IntArray(64) { 120 }
        val tinyBlink = base.copyOf().apply {
            this[0] = 200
            this[1] = 200
        }
        assertFalse(ScreenReaderService.hasSignificantVisualChange(base, tinyBlink))

        val scrolled = base.copyOf().apply {
            for (i in 0 until 12) this[i] = 40
        }
        assertTrue(ScreenReaderService.hasSignificantVisualChange(base, scrolled))
    }
}
