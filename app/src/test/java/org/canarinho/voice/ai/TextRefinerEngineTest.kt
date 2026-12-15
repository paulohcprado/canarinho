package org.canarinho.voice.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextRefinerEngineTest {

    @Test
    fun isFaithfulEdit_acceptsMinorGrammarAndSpellingFixes() {
        assertTrue(
            TextRefinerEngine.isFaithfulEdit(
                original = "nos foi no mercado e comprou pao cafe",
                candidate = "Nós fomos no mercado e compramos pão e café."
            )
        )
    }

    @Test
    fun isFaithfulEdit_rejectsHallucinatedReplyOrSummary() {
        assertFalse(
            TextRefinerEngine.isFaithfulEdit(
                original = "preciso mandar um email amanha cedo sobre o relatorio",
                candidate = "Claro! Aqui está um modelo de e-mail profissional que você pode enviar amanhã cedo para sua equipe."
            )
        )
        assertFalse(
            TextRefinerEngine.isFaithfulEdit(
                original = "hoje a reuniao de arquitetura foi adiada para quinta de manha",
                candidate = "Reunião adiada."
            )
        )
    }

    @Test
    fun applyLightweightCleanup_removesFillersDuplicatesAndFixesCapitalization() {
        val cleaned = TextRefinerEngine.applyLightweightCleanup(
            "  hum, muito muito bom ,  vamos testar.  éé proximo passo  "
        )
        assertEquals("Muito bom, vamos testar. Proximo passo", cleaned)
    }

    @Test
    fun buildRefinementPrompt_adaptsToPtEnEsAndAuto() {
        val pt = TextRefinerEngine.buildRefinementPrompt("teste", "Canarinho", "pt")
        val en = TextRefinerEngine.buildRefinementPrompt("test", "Canarinho", "en")
        val es = TextRefinerEngine.buildRefinementPrompt("prueba", "Canarinho", "es")
        val auto = TextRefinerEngine.buildRefinementPrompt("bonjour", "", "auto")

        assertTrue(pt.contains("Corrija APENAS"))
        assertTrue(pt.contains("Canarinho"))
        assertTrue(pt.contains("Autocorreção"))
        assertTrue(en.contains("Fix ONLY spelling"))
        assertTrue(es.contains("Corrige SOLO ortografía"))
        assertTrue(auto.contains("preserving its original language"))
    }

    @Test
    fun isFaithfulEdit_acceptsLegitimateSpokenSelfCorrection() {
        assertTrue(
            TextRefinerEngine.isFaithfulEdit(
                original = "marca a reuniao com o pedro para terca nao para quarta as tres da tarde",
                candidate = "Marca a reunião com o Pedro para quarta às 15h."
            )
        )
        assertTrue(
            TextRefinerEngine.isFaithfulEdit(
                original = "o orcamento e de 5 mil alias 6 mil reais",
                candidate = "O orçamento é de R$ 6.000."
            )
        )
    }

    @Test
    fun isFaithfulEdit_stillRejectsHallucinationWithSelfCorrectionCue() {
        assertFalse(
            TextRefinerEngine.isFaithfulEdit(
                original = "escreve um email para o cliente nao esquece do prazo",
                candidate = "Prezado cliente, segue nossa proposta comercial atualizada para análise imediata."
            )
        )
    }

    @Test
    fun applyLightweightCleanup_handlesSpokenNewlinesAndPunctuation() {
        val cleaned = TextRefinerEngine.applyLightweightCleanup(
            "bom dia nova linha segue o relatorio ponto final novo paragrafo tudo bem ponto de interrogacao"
        )
        assertEquals("Bom dia\nSegue o relatorio.\n\nTudo bem?", cleaned)
    }

    @Test
    fun extractRefinedCandidate_preservesMultilineListsAndStopsAtNextExample() {
        val raw = "Corrigido: As tarefas são:\n- lavar o carro\n- pagar o boleto\nTexto: outro exemplo alucinado"
        val extracted = TextRefinerEngine.extractRefinedCandidate(raw)
        assertEquals("As tarefas são:\n- lavar o carro\n- pagar o boleto", extracted)
    }

    @Test
    fun gemma4Variants_exposeValidUrlsAndDisplayNames() {
        assertEquals("Gemma 4 E2B", TextRefinerEngine.getDisplayName(TextRefinerEngine.REFINER_GEMMA4_E2B))
        assertEquals("Gemma 4 E4B", TextRefinerEngine.getDisplayName(TextRefinerEngine.REFINER_GEMMA4_E4B))
        assertTrue(TextRefinerEngine.getDownloadUrl(TextRefinerEngine.REFINER_GEMMA4_E2B).contains("gemma-4-E2B"))
        assertTrue(TextRefinerEngine.getDownloadUrl(TextRefinerEngine.REFINER_GEMMA4_E4B).contains("gemma-4-E4B"))
    }
}
