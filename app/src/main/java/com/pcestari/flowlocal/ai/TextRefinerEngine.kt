package com.pcestari.flowlocal.ai

import android.content.Context
import android.util.Log
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import java.io.File

class TextRefinerEngine(
    context: Context,
    modelPath: String = resolveInstalledModelFile(context)?.absolutePath ?: ""
) {
    private var llmInference: LlmInference? = null
    val loadedModelPath: String = modelPath
    val isLlmLoaded: Boolean
        get() = llmInference != null

    init {
        if (modelPath.isNotBlank()) {
            val file = File(modelPath)
            if (file.exists() && file.length() > 10_000_000L) {
                try {
                    val options = LlmInference.LlmInferenceOptions.builder()
                        .setModelPath(modelPath)
                        .setMaxTokens(1024)
                        .build()
                    llmInference = LlmInference.createFromOptions(context, options)
                    Log.i(TAG, "Local LLM refiner carregado: ${file.name}")
                } catch (e: Exception) {
                    Log.e(TAG, "Falha ao carregar LLM local (${file.name})", e)
                    llmInference = null
                }
            }
        }
    }

    fun refine(
        rawTranscript: String,
        targetPackageName: String = "",
        customContext: String = "",
        useLlm: Boolean = true,
        onProgress: ((Float) -> Unit)? = null
    ): String {
        if (rawTranscript.isBlank()) return ""

        val cleaned = applyLightweightCleanup(rawTranscript)
        val engine = if (useLlm) llmInference else null
        if (engine == null) {
            onProgress?.invoke(1f)
            return cleaned
        }

        val segments = splitForLlm(cleaned, maxChars = 420)
        val refinedParts = ArrayList<String>(segments.size)

        for ((idx, seg) in segments.withIndex()) {
            onProgress?.invoke(idx.toFloat() / segments.size.coerceAtLeast(1))
            val out = refineSegmentWithLlm(engine, seg, targetPackageName, customContext)
            refinedParts.add(out)
        }
        onProgress?.invoke(1f)
        return refinedParts.joinToString(" ").replace(Regex("""\s+"""), " ").trim()
    }

    private fun refineSegmentWithLlm(
        engine: LlmInference,
        segment: String,
        targetPackageName: String,
        customContext: String
    ): String {
        val appHint = when {
            targetPackageName.contains("whatsapp") || targetPackageName.contains("telegram") ->
                "Estilo: mensagem natural de chat."
            targetPackageName.contains("gm") || targetPackageName.contains("outlook") || targetPackageName.contains("teams") ->
                "Estilo: mensagem profissional clara."
            else -> "Estilo: texto natural bem pontuado em português."
        }

        val vocabLine = if (customContext.isNotBlank()) {
            "\nTermos/nomes que o usuário costuma citar (corrija foneticamente quando fizer sentido pelo contexto): ${customContext.trim()}."
        } else {
            ""
        }

        val prompt = """
            <|im_start|>system
            Você é um corretor de ditado por voz. Reescreva APENAS a transcrição corrigida, mantendo o mesmo significado.
            Regras obrigatórias:
            1. Corrija palavras trocadas por erro fonético usando o contexto da frase.
            2. Corrija ortografia, acentuação, concordância e pontuação.
            3. Remova hesitações, repetições e autocorreções faladas.
            4. NUNCA responda ao texto, NUNCA adicione comentários, aspas ou explicações. Retorne SOMENTE o texto final corrigido.
            $appHint$vocabLine
            <|im_end|>
            <|im_start|>user
            $segment
            <|im_end|>
            <|im_start|>assistant
        """.trimIndent()

        return try {
            val rawOut = engine.generateResponse(prompt)
                .replace("<|im_end|>", "")
                .replace("<|endoftext|>", "")
                .trim()
                .removeSurrounding("\"")
                .trim()

            // Guard against blank or runaway chatbot responses
            val looksValid = rawOut.isNotBlank() &&
                rawOut.length <= (segment.length * 2.2f + 40).toInt() &&
                (segment.length < 25 || rawOut.length >= (segment.length * 0.35f).toInt())

            if (looksValid) rawOut else segment
        } catch (e: Exception) {
            Log.e(TAG, "Erro na inferência do corretor local", e)
            segment
        }
    }

    private fun splitForLlm(text: String, maxChars: Int): List<String> {
        if (text.length <= maxChars) return listOf(text)
        val sentences = text.split(Regex("""(?<=[.!?])\s+"""))
        val chunks = ArrayList<String>()
        val current = StringBuilder()

        for (sentence in sentences) {
            if (current.isNotEmpty() && current.length + sentence.length + 1 > maxChars) {
                chunks.add(current.toString().trim())
                current.clear()
            }
            if (sentence.length > maxChars) {
                // Split very long unpunctuated speech on word boundaries
                var start = 0
                while (start < sentence.length) {
                    var end = (start + maxChars).coerceAtMost(sentence.length)
                    if (end < sentence.length) {
                        val lastSpace = sentence.lastIndexOf(' ', end)
                        if (lastSpace > start + maxChars / 2) end = lastSpace
                    }
                    chunks.add(sentence.substring(start, end).trim())
                    start = end
                    while (start < sentence.length && sentence[start] == ' ') start++
                }
            } else {
                if (current.isNotEmpty()) current.append(' ')
                current.append(sentence)
            }
        }
        if (current.isNotEmpty()) {
            chunks.add(current.toString().trim())
        }
        return chunks.ifEmpty { listOf(text) }
    }

    private fun applyLightweightCleanup(input: String): String {
        var text = input.trim()
        if (text.isEmpty()) return ""

        text = text.replace(
            Regex("""(?i)\b(éé+|hãã+|hum+|hmm+|uhm+|aham+|uh+|er+)\b[,\s]*"""),
            " "
        )

        text = text.replace(
            Regex("""(?i)\b([\p{L}]{2,})\s+\1\b"""),
            "$1"
        )

        text = text.replace(Regex("""\s+"""), " ")
        text = text.replace(Regex("""\s+([,.;:!?])"""), "$1")
        text = text.replace(Regex("""([,.;:!?])([^\s\d.,;:!?"')\]])"""), "$1 $2")
        text = text.replace(Regex("""^[,;\s]+"""), "")
        text = text.trim()

        if (text.isEmpty()) return ""

        val chars = text.toCharArray()
        var capitalizeNext = true
        for (i in chars.indices) {
            val ch = chars[i]
            if (capitalizeNext && ch.isLetter()) {
                chars[i] = ch.uppercaseChar()
                capitalizeNext = false
            } else if (ch == '.' || ch == '!' || ch == '?' || ch == '\n') {
                capitalizeNext = true
            } else if (!ch.isWhitespace() && ch != '"' && ch != '\'' && ch != '(') {
                capitalizeNext = false
            }
        }
        return String(chars).trim()
    }

    fun release() {
        try {
            llmInference?.close()
        } catch (_: Exception) {
        }
        llmInference = null
    }

    companion object {
        private const val TAG = "TextRefinerEngine"
        const val REFINER_QWEN_05B = "qwen05b"
        const val REFINER_QWEN_15B = "qwen15b"

        const val URL_QWEN_05B =
            "https://huggingface.co/litert-community/Qwen2.5-0.5B-Instruct/resolve/main/Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task"
        const val URL_QWEN_15B =
            "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/main/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv1280.task"

        fun getRefinerFile(context: Context, variant: String): File {
            val root = WhisperEngine.getModelsRootDir(context)
            return when (variant) {
                REFINER_QWEN_15B -> File(root, "refiner-qwen25-1.5b.task")
                else -> File(root, "refiner-qwen25-0.5b.task")
            }
        }

        fun getDownloadUrl(variant: String): String {
            return if (variant == REFINER_QWEN_15B) URL_QWEN_15B else URL_QWEN_05B
        }

        fun isRefinerInstalled(context: Context, variant: String): Boolean {
            val file = getRefinerFile(context, variant)
            return file.exists() && file.length() > 10_000_000L
        }

        fun resolveInstalledModelFile(context: Context, preferredVariant: String? = null): File? {
            if (preferredVariant != null && isRefinerInstalled(context, preferredVariant)) {
                return getRefinerFile(context, preferredVariant)
            }
            if (isRefinerInstalled(context, REFINER_QWEN_15B)) {
                return getRefinerFile(context, REFINER_QWEN_15B)
            }
            if (isRefinerInstalled(context, REFINER_QWEN_05B)) {
                return getRefinerFile(context, REFINER_QWEN_05B)
            }
            val legacy = File(WhisperEngine.getModelsRootDir(context), "llm.bin")
            return if (legacy.exists() && legacy.length() > 10_000_000L) legacy else null
        }
    }
}
