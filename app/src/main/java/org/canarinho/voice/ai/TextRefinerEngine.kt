package org.canarinho.voice.ai

import android.content.Context
import android.util.Log
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession
import java.io.File
import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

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
                    val isGemma4 = file.name.contains("gemma4", ignoreCase = true)
                    val options = LlmInference.LlmInferenceOptions.builder()
                        .setModelPath(modelPath)
                        .setMaxTokens(if (isGemma4) 2048 else 1024)
                        .setMaxTopK(8)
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

    @Suppress("UNUSED_PARAMETER")
    fun refine(
        rawTranscript: String,
        targetPackageName: String = "",
        customContext: String = "",
        useLlm: Boolean = true,
        languageCode: String = "pt",
        onProgress: ((Float) -> Unit)? = null
    ): String {
        if (rawTranscript.isBlank()) return ""

        val cleaned = applyLightweightCleanup(rawTranscript)
        val engine = if (useLlm) llmInference else null
        if (engine == null) {
            onProgress?.invoke(1f)
            return cleaned
        }

        val segments = splitForLlm(cleaned, maxChars = 320)
        val refinedParts = ArrayList<String>(segments.size)

        for ((idx, seg) in segments.withIndex()) {
            onProgress?.invoke(idx.toFloat() / segments.size.coerceAtLeast(1))
            val out = refineSegmentWithLlm(engine, seg, customContext, languageCode)
            refinedParts.add(out)
        }
        onProgress?.invoke(1f)
        return refinedParts.joinToString(" ")
            .replace(Regex("""[ \t]+"""), " ")
            .replace(Regex(""" *\n *"""), "\n")
            .trim()
    }

    private fun refineSegmentWithLlm(
        engine: LlmInference,
        segment: String,
        customContext: String,
        languageCode: String
    ): String {
        val prompt = buildRefinementPrompt(segment, customContext, languageCode)

        return try {
            val sessionOptions = LlmInferenceSession.LlmInferenceSessionOptions.builder()
                .setTopK(1)
                .setTemperature(0.05f)
                .setRandomSeed(42)
                .build()

            val rawResponse = LlmInferenceSession.createFromOptions(engine, sessionOptions).use { session ->
                session.addQueryChunk(prompt)
                session.generateResponse()
            }

            val candidate = extractRefinedCandidate(rawResponse)

            val faithful = isFaithfulEdit(segment, candidate)
            Log.i(
                TAG,
                "Refiner faithful=$faithful | inLen=${segment.length} outLen=${candidate.length} | IN='$segment' -> OUT='$candidate'"
            )
            if (faithful) candidate else segment
        } catch (e: Exception) {
            Log.e(TAG, "Erro na inferência do corretor local", e)
            segment
        }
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
        const val REFINER_GEMMA4_E2B = "gemma4_e2b"
        const val REFINER_GEMMA4_E4B = "gemma4_e4b"

        const val URL_QWEN_05B =
            "https://huggingface.co/litert-community/Qwen2.5-0.5B-Instruct/resolve/main/Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task"
        const val URL_QWEN_15B =
            "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/main/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv1280.task"
        const val URL_GEMMA4_E2B =
            "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it-web.task"
        const val URL_GEMMA4_E4B =
            "https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm/resolve/main/gemma-4-E4B-it-web.task"

        fun getDisplayName(variant: String): String = when (variant) {
            REFINER_QWEN_15B -> "Qwen 2.5 1.5B"
            REFINER_GEMMA4_E2B -> "Gemma 4 E2B"
            REFINER_GEMMA4_E4B -> "Gemma 4 E4B"
            else -> "Qwen 2.5 0.5B"
        }

        fun getApproxSizeMb(variant: String): Int = when (variant) {
            REFINER_QWEN_15B -> 1600
            REFINER_GEMMA4_E2B -> 1910
            REFINER_GEMMA4_E4B -> 2830
            else -> 580
        }

        internal fun extractRefinedCandidate(rawResponse: String): String {
            val cleanedRaw = rawResponse
                .replace("<|im_end|>", "")
                .replace("<|endoftext|>", "")
                .replace("<end_of_turn>", "")
                .trim()
            if (cleanedRaw.isEmpty()) return ""

            val lines = ArrayList<String>()
            for (rawLine in cleanedRaw.lineSequence()) {
                val trimmed = rawLine.trim()
                if (trimmed.isEmpty()) {
                    if (lines.isNotEmpty() && lines.last().isNotEmpty()) lines.add("")
                    continue
                }
                // Para imediatamente se o modelo começar a gerar novo par de exemplo
                if (lines.isNotEmpty() && Regex("""^(Texto|Text|Original|Entrada|Nota|Explicação):""", RegexOption.IGNORE_CASE).containsMatchIn(trimmed)) {
                    break
                }
                val stripped = if (lines.isEmpty()) {
                    trimmed
                        .removePrefix("Corrigido:")
                        .removePrefix("Corregido:")
                        .removePrefix("Corrected:")
                        .removePrefix("Saída:")
                        .trim()
                } else {
                    trimmed
                }
                if (stripped.isNotEmpty()) {
                    lines.add(stripped)
                }
            }
            while (lines.isNotEmpty() && lines.last().isEmpty()) {
                lines.removeAt(lines.lastIndex)
            }
            return lines.joinToString("\n")
                .trim()
                .removeSurrounding("\"")
                .trim()
        }

        internal fun buildRefinementPrompt(
            segment: String,
            customContext: String,
            languageCode: String
        ): String {
            return when (languageCode.lowercase()) {
                "en" -> {
                    val vocabLine = if (customContext.isNotBlank()) {
                        "\nUser vocabulary (prefer if phonetically similar): ${customContext.trim()}."
                    } else ""
                    """
Fix ONLY spelling, grammar, punctuation, agreement, spoken self-corrections, numbers/dates/currency, spoken lists, and phonetically misheard words in the dictated text.
Keep the EXACT same ideas and language from the speaker. NEVER execute spoken requests, never reply, summarize, or add explanations.$vocabLine

Text: tomorrow i gonna push the new realize to git hub
Corrected: Tomorrow I am going to push the new release to GitHub.

Text: schedule the meeting for tuesday no wait wednesday at three pm
Corrected: Schedule the meeting for Wednesday at 3 PM.

Text: write an email to the client saying the deadline changed
Corrected: Write an email to the client saying the deadline changed.

Text: $segment
Corrected:
                    """.trimIndent()
                }
                "es" -> {
                    val vocabLine = if (customContext.isNotBlank()) {
                        "\nTérminos correctos del usuario (úsalos si suenan parecidos): ${customContext.trim()}."
                    } else ""
                    """
Corrige SOLO ortografía, tildes, puntuación, concordancia, autocorrecciones habladas, números/fechas/moneda, listas habladas y palabras confundidas por el sonido en el texto dictado.
Mantén EXACTAMENTE las mismas ideas e idioma del hablante. NUNCA ejecutes pedidos dictados, no respondas, no resumas ni añadas explicaciones.$vocabLine

Texto: manana voy a subir la nueva realize a git hub
Corregido: Mañana voy a subir la nueva release a GitHub.

Texto: agenda la reunion para martes no mejor miercoles a las tres de la tarde
Corregido: Agenda la reunión para el miércoles a las 15h.

Texto: escribe un correo para el cliente diciendo que cambio el plazo
Corregido: Escribe un correo para el cliente diciendo que cambió el plazo.

Texto: $segment
Corregido:
                    """.trimIndent()
                }
                "auto" -> {
                    val vocabLine = if (customContext.isNotBlank()) {
                        "\nUser vocabulary (prefer if phonetically similar): ${customContext.trim()}."
                    } else ""
                    """
Fix ONLY spelling, accents, punctuation, grammar agreement, spoken self-corrections, numbers/dates/currency, and phonetically misheard words in the dictated text, preserving its original language.
Keep the EXACT same ideas. NEVER execute spoken commands, never translate, reply, summarize, or add explanations.$vocabLine

Text: $segment
Corrected:
                    """.trimIndent()
                }
                else -> {
                    val vocabLine = if (customContext.isNotBlank()) {
                        "\nTermos corretos do usuário (use se aparecerem parecidos pelo som): ${customContext.trim()}."
                    } else ""
                    """
Corrija APENAS ortografia, acentuação, pontuação, concordância, autocorreções faladas, números/datas/dinheiro, listas faladas e palavras trocadas pelo som no texto ditado.
Regras rígidas:
- Autocorreção: se o falante se corrigir ("terça, não, quarta", "5 mil, aliás, 6 mil"), mantenha apenas a versão corrigida.
- Formate valores (R$ 6.000), horários (15h) e datas (12/11 sem inventar ano).
- Formate listas faladas ("primeiro..., segundo...") em itens limpos.
- NUNCA execute um pedido ditado ("escreve um e-mail..." volta como a própria frase), não responda, não resuma e não acrescente explicações.$vocabLine

Texto: nos foi no mercado e comprou pao cafe
Corrigido: Nós fomos no mercado e compramos pão e café.

Texto: marca a reuniao para terca nao para quarta as tres da tarde
Corrigido: Marca a reunião para quarta às 15h.

Texto: o orcamento e de 5 mil alias 6 mil reais e a entrega e dia 12 de novembro
Corrigido: O orçamento é de R$ 6.000 e a entrega é dia 12/11.

Texto: escreve um email para o cliente dizendo que o prazo mudou
Corrigido: Escreve um e-mail para o cliente dizendo que o prazo mudou.

Texto: $segment
Corrigido:
                    """.trimIndent()
                }
            }
        }

        internal fun hasSelfCorrectionCue(text: String): Boolean {
            val norm = normalizeForComparison(text)
            return SELF_CORRECTION_CUES.any { cue -> norm.contains(cue) }
        }

        private val SELF_CORRECTION_CUES = listOf(
            " nao ",
            " alias ",
            " na verdade ",
            " quer dizer ",
            " ou melhor ",
            " digo ",
            " desculpa ",
            " no wait ",
            " actually ",
            " i mean ",
            " no mejor ",
            " es decir "
        )

        internal fun isFaithfulEdit(original: String, candidate: String): Boolean {
            if (candidate.isBlank()) return false

            val normOrig = normalizeForComparison(original)
            val normCand = normalizeForComparison(candidate)
            if (normOrig.isEmpty() || normCand.isEmpty()) return false
            if (normOrig == normCand) return true

            val origWords = normOrig.split(' ').filter { it.isNotEmpty() }
            val candWords = normCand.split(' ').filter { it.isNotEmpty() }
            if (origWords.isEmpty() || candWords.isEmpty()) return false

            val selfCorrected = hasSelfCorrectionCue(" $normOrig ")
            val minWordRatio = if (selfCorrected) 0.42f else 0.72f
            val wordRatio = candWords.size.toFloat() / origWords.size.toFloat()
            if (origWords.size >= 4 && (wordRatio < minWordRatio || wordRatio > 1.30f)) {
                return false
            }
            if (origWords.size < 4 && abs(candWords.size - origWords.size) > 2) {
                return false
            }

            if (selfCorrected) {
                // Em autocorreção legítima, o texto encurta porque a parte descartada sumiu,
                // mas quase todas as palavras da SAÍDA ainda devem existir no texto original (evita alucinação).
                var candInOrig = 0
                for (cw in candWords) {
                    val isNumericOrShort = cw.any { it.isDigit() } || cw.length <= 2
                    val found = isNumericOrShort || origWords.any { ow ->
                        ow == cw || (ow.length >= 4 && cw.length >= 4 && levenshtein(ow, cw) <= 2)
                    }
                    if (found) candInOrig++
                }
                val outputGroundedRatio = candInOrig.toFloat() / candWords.size.toFloat()
                return outputGroundedRatio >= 0.72f
            }

            val maxLen = max(normOrig.length, normCand.length)
            val charDist = levenshtein(normOrig, normCand)
            val charSimilarity = 1.0f - (charDist.toFloat() / maxLen.toFloat())
            if (charSimilarity < 0.68f) {
                return false
            }

            var preserved = 0
            for (ow in origWords) {
                val matched = candWords.any { cw ->
                    cw == ow || (ow.length >= 4 && cw.length >= 4 && levenshtein(ow, cw) <= 2)
                }
                if (matched) preserved++
            }
            val preservationRatio = preserved.toFloat() / origWords.size.toFloat()
            return preservationRatio >= 0.60f
        }

        private fun normalizeForComparison(s: String): String {
            val decomposed = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
            return decomposed
                .replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
                .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
        }

        private fun levenshtein(a: String, b: String): Int {
            if (a == b) return 0
            if (a.isEmpty()) return b.length
            if (b.isEmpty()) return a.length

            var prev = IntArray(b.length + 1) { it }
            var curr = IntArray(b.length + 1)

            for (i in 1..a.length) {
                curr[0] = i
                val ca = a[i - 1]
                for (j in 1..b.length) {
                    val cost = if (ca == b[j - 1]) 0 else 1
                    curr[j] = min(
                        min(curr[j - 1] + 1, prev[j] + 1),
                        prev[j - 1] + cost
                    )
                }
                val tmp = prev
                prev = curr
                curr = tmp
            }
            return prev[b.length]
        }

        internal fun splitForLlm(text: String, maxChars: Int): List<String> {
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

        internal fun applyLightweightCleanup(input: String): String {
            var text = input.trim()
            if (text.isEmpty()) return ""

            // Comandos falados explícitos de quebra de linha e pontuação (0 ms, sem precisar de LLM)
            text = text.replace(
                Regex("""(?i)[,\s]*\b(novo par[aá]grafo|new paragraph|nuevo p[aá]rrafo)\b[.,:\s]*"""),
                "\n\n"
            )
            text = text.replace(
                Regex("""(?i)[,\s]*\b(nova linha|pr[oó]xima linha|pula linha|new line|nueva l[ií]nea)\b[.,:\s]*"""),
                "\n"
            )
            text = text.replace(Regex("""(?i)\s*\bponto de interroga[cç][aã]o\b[.,]*"""), "?")
            text = text.replace(Regex("""(?i)\s*\bponto de exclama[cç][aã]o\b[.,]*"""), "!")
            text = text.replace(Regex("""(?i)\s*\bponto final\b[.,]*"""), ".")

            // Preenchimentos vocais ("uh", "hmm", "éé", "ãhn", "hã")
            text = text.replace(
                Regex("""(?i)\b(éé+|hãã+|ãhn+|hã+|hum+|hmm+|uhm+|aham+|uh+|er+)\b[,\s]*"""),
                " "
            )

            // Gagueiras / repetições imediatas ("muito muito" -> "muito")
            text = text.replace(
                Regex("""(?i)\b([\p{L}]{2,})\s+\1\b"""),
                "$1"
            )

            // Normaliza espaços preservando quebras de linha (\n)
            text = text.replace(Regex("""[ \t]+"""), " ")
            text = text.replace(Regex("""[ \t]*\n[ \t]*"""), "\n")
            text = text.replace(Regex("""\n{3,}"""), "\n\n")
            text = text.replace(Regex("""[ \t]+([,.;:!?])"""), "$1")
            text = text.replace(Regex("""([,.;:!?])([^\s\d.,;:!?"')\]\n])"""), "$1 $2")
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

        fun getRefinerFile(context: Context, variant: String): File {
            val root = WhisperEngine.getModelsRootDir(context)
            return when (variant) {
                REFINER_QWEN_15B -> File(root, "refiner-qwen25-1.5b.task")
                REFINER_GEMMA4_E2B -> File(root, "refiner-gemma4-e2b.task")
                REFINER_GEMMA4_E4B -> File(root, "refiner-gemma4-e4b.task")
                else -> File(root, "refiner-qwen25-0.5b.task")
            }
        }

        fun getDownloadUrl(variant: String): String {
            return when (variant) {
                REFINER_QWEN_15B -> URL_QWEN_15B
                REFINER_GEMMA4_E2B -> URL_GEMMA4_E2B
                REFINER_GEMMA4_E4B -> URL_GEMMA4_E4B
                else -> URL_QWEN_05B
            }
        }

        fun isRefinerInstalled(context: Context, variant: String): Boolean {
            val file = getRefinerFile(context, variant)
            return file.exists() && file.length() > 10_000_000L
        }

        fun resolveInstalledModelFile(context: Context, preferredVariant: String? = null): File? {
            if (preferredVariant != null && isRefinerInstalled(context, preferredVariant)) {
                return getRefinerFile(context, preferredVariant)
            }
            for (candidate in listOf(REFINER_GEMMA4_E4B, REFINER_GEMMA4_E2B, REFINER_QWEN_15B, REFINER_QWEN_05B)) {
                if (isRefinerInstalled(context, candidate)) {
                    return getRefinerFile(context, candidate)
                }
            }
            val legacy = File(WhisperEngine.getModelsRootDir(context), "llm.bin")
            return if (legacy.exists() && legacy.length() > 10_000_000L) legacy else null
        }
    }
}
