package com.pcestari.flowlocal.ai

import android.content.Context
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import java.io.File

class TextRefinerEngine(
    context: Context,
    modelPath: String = getDefaultModelFile(context).absolutePath
) {
    private var llmInference: LlmInference? = null

    init {
        val file = File(modelPath)
        if (file.exists() && file.length() > 0L) {
            val options = LlmInference.LlmInferenceOptions.builder()
                .setModelPath(modelPath)
                .setMaxTokens(1024)
                .build()
            llmInference = LlmInference.createFromOptions(context, options)
        }
    }

    fun refine(rawTranscript: String, targetPackageName: String): String {
        if (rawTranscript.isBlank()) return ""
        val engine = llmInference ?: return rawTranscript

        val contextHint = when {
            targetPackageName.contains("whatsapp") || targetPackageName.contains("telegram") ->
                "Contexto: Mensagem rápida de chat. Mantenha tom natural e direto."
            targetPackageName.contains("gm") || targetPackageName.contains("outlook") || targetPackageName.contains("teams") ->
                "Contexto: Comunicação corporativa/e-mail. Use pontuação formal e parágrafos claros."
            else -> "Contexto: Texto geral."
        }

        val prompt = """
            <|im_start|>system
            Você é um pós-processador de ditado por voz. Sua ÚNICA tarefa é limpar a transcrição bruta do usuário.
            Regras estritas:
            1. Remova vícios de linguagem e hesitações ("ééé", "tipo assim", "né", "hm", repetições).
            2. Corrija gramática, acentuação e pontuação.
            3. Se o usuário se autocorrigir na fala, mantenha apenas a correção final.
            4. NUNCA responda ao conteúdo, NUNCA adicione explicações. Retorne APENAS o texto final limpo.
            $contextHint
            <|im_end|>
            <|im_start|>user
            Transcrição: $rawTranscript
            <|im_end|>
            <|im_start|>assistant
        """.trimIndent()

        return engine.generateResponse(prompt).trim()
    }

    fun release() {
        try {
            llmInference?.close()
        } catch (_: Exception) {
        }
        llmInference = null
    }

    companion object {
        fun getDefaultModelFile(context: Context): File {
            return File(WhisperEngine.getModelsRootDir(context), "llm.bin")
        }
    }
}
