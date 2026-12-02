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
                    val options = LlmInference.LlmInferenceOptions.builder()
                        .setModelPath(modelPath)
                        .setMaxTokens(1024)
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
        return refinedParts.joinToString(" ").replace(Regex("""\s+"""), " ").trim()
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

            // Take only the first coherent answer line before any accidental extra example/commentary
            val candidate = rawResponse
                .replace("<|im_end|>", "")
                .replace("<|endoftext|>", "")
                .lineSequence()
                .map { it.trim() }
                .firstOrNull { it.isNotEmpty() }
                ?.removePrefix("Corrigido:")
                ?.removePrefix("Corregido:")
                ?.removePrefix("Corrected:")
                ?.removePrefix("Saída:")
                ?.trim()
                ?.removeSurrounding("\"")
                ?.trim()
                ?: ""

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

        const val URL_QWEN_05B =
            "https://huggingface.co/litert-community/Qwen2.5-0.5B-Instruct/resolve/main/Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task"
        const val URL_QWEN_15B =
            "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/main/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv1280.task"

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
Fix ONLY spelling, grammar, punctuation, agreement, and phonetically misheard words in the dictated text.
Keep the EXACT same ideas, language, and words from the speaker. Do not reply, summarize, invent, or add explanations.$vocabLine

Text: tomorrow i gonna push the new realize to git hub
Corrected: Tomorrow I am going to push the new release to GitHub.

Text: we goes to the store and buyed bread coffee
Corrected: We went to the store and bought bread and coffee.

Text: $segment
Corrected:
                    """.trimIndent()
                }
                "es" -> {
                    val vocabLine = if (customContext.isNotBlank()) {
                        "\nTérminos correctos del usuario (úsalos si suenan parecidos): ${customContext.trim()}."
                    } else ""
                    """
Corrige SOLO ortografía, tildes, puntuación, concordancia y palabras confundidas por el sonido en el texto dictado.
Mantén EXACTAMENTE las mismas ideas, idioma y palabras del hablante. No respondas, no resumas, no inventes ni añadas explicaciones.$vocabLine

Texto: manana voy a subir la nueva realize a git hub
Corregido: Mañana voy a subir la nueva release a GitHub.

Texto: nosotros fue al mercado y compro pan cafe
Corregido: Nosotros fuimos al mercado y compramos pan y café.

Texto: $segment
Corregido:
                    """.trimIndent()
                }
                "auto" -> {
                    val vocabLine = if (customContext.isNotBlank()) {
                        "\nUser vocabulary (prefer if phonetically similar): ${customContext.trim()}."
                    } else ""
                    """
Fix ONLY spelling, accents, punctuation, grammar agreement, and phonetically misheard words in the dictated text, preserving its original language.
Keep the EXACT same ideas and words. Do not translate, reply, summarize, or add explanations.$vocabLine

Text: $segment
Corrected:
                    """.trimIndent()
                }
                else -> {
                    val vocabLine = if (customContext.isNotBlank()) {
                        "\nTermos corretos do usuário (use se aparecerem parecidos pelo som): ${customContext.trim()}."
                    } else ""
                    """
Corrija APENAS ortografia, acentuação, pontuação, concordância e palavras trocadas pelo som no texto ditado.
Mantenha EXATAMENTE as mesmas ideias e palavras do autor. Não responda, não resuma, não invente e não acrescente explicações.$vocabLine

Texto: nos foi no mercado e comprou pao cafe
Corrigido: Nós fomos no mercado e compramos pão e café.

Texto: amanha eu vo subir a realize nova no guitrão
Corrigido: Amanhã eu vou subir a release nova no GitHub.

Texto: $segment
Corrigido:
                    """.trimIndent()
                }
            }
        }

        internal fun isFaithfulEdit(original: String, candidate: String): Boolean {
            if (candidate.isBlank()) return false

            val normOrig = normalizeForComparison(original)
            val normCand = normalizeForComparison(candidate)
            if (normOrig.isEmpty() || normCand.isEmpty()) return false
            if (normOrig == normCand) return true

            val origWords = normOrig.split(' ').filter { it.isNotEmpty() }
            val candWords = normCand.split(' ').filter { it.isNotEmpty() }
            if (origWords.isEmpty() || candWords.isEmpty()) return false

            val wordRatio = candWords.size.toFloat() / origWords.size.toFloat()
            if (origWords.size >= 4 && (wordRatio < 0.72f || wordRatio > 1.30f)) {
                return false
            }
            if (origWords.size < 4 && abs(candWords.size - origWords.size) > 2) {
                return false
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
