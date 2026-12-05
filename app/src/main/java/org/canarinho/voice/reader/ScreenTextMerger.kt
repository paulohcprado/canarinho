package org.canarinho.voice.reader

import java.text.Normalizer
import kotlin.math.max
import kotlin.math.min

/**
 * Pure Kotlin utilities for stitching scrolled screen captures / long scrolling screenshots
 * without repeating already-read lines, and splitting long text into smooth TTS sentence chunks.
 */
object ScreenTextMerger {

    /**
     * Merges [nextText] onto [previousText], removing overlapping lines at the boundary
     * caused by manual scrolling (+ Next screen) or overlapping vertical slices of a long screenshot.
     *
     * Returns only the newly appended portion (trimmed) so it can be enqueued directly into TTS
     * without re-reading anything already spoken.
     */
    fun extractNewContinuation(previousText: String, nextText: String): String {
        val cleanNext = normalizeBlockWhitespace(nextText)
        if (cleanNext.isBlank()) return ""
        val cleanPrev = normalizeBlockWhitespace(previousText)
        if (cleanPrev.isBlank()) return cleanNext

        val prevLines = cleanPrev.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val nextLines = cleanNext.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (prevLines.isEmpty() || nextLines.isEmpty()) return cleanNext

        val maxOverlap = min(prevLines.size, nextLines.size).coerceAtMost(12)
        for (overlap in maxOverlap downTo 1) {
            var allMatch = true
            for (i in 0 until overlap) {
                val pLine = prevLines[prevLines.size - overlap + i]
                val nLine = nextLines[i]
                if (!linesAreSimilar(pLine, nLine)) {
                    allMatch = false
                    break
                }
            }
            if (allMatch) {
                val remaining = nextLines.drop(overlap)
                return remaining.joinToString("\n").trim()
            }
        }

        // Secondary check: if a top navigation header (1-2 lines) stayed fixed during scroll,
        // check if lines[1..] or lines[2..] match the tail of prevLines.
        for (skipTop in 1..2) {
            if (nextLines.size <= skipTop) break
            val shifted = nextLines.drop(skipTop)
            val shiftedMax = min(prevLines.size, shifted.size).coerceAtMost(10)
            for (overlap in shiftedMax downTo 2) {
                var allMatch = true
                for (i in 0 until overlap) {
                    if (!linesAreSimilar(prevLines[prevLines.size - overlap + i], shifted[i])) {
                        allMatch = false
                        break
                    }
                }
                if (allMatch) {
                    return shifted.drop(overlap).joinToString("\n").trim()
                }
            }
        }

        // Fallback: word-level suffix/prefix overlap (when OCR broke lines differently after scrolling)
        val prevWords = cleanPrev.split(Regex("""\s+""")).filter { it.isNotEmpty() }
        val nextWords = cleanNext.split(Regex("""\s+""")).filter { it.isNotEmpty() }
        val maxWordOverlap = min(prevWords.size, nextWords.size).coerceAtMost(24)
        for (overlap in maxWordOverlap downTo 4) {
            var matchCount = 0
            for (i in 0 until overlap) {
                val pw = normalizeForCompare(prevWords[prevWords.size - overlap + i])
                val nw = normalizeForCompare(nextWords[i])
                if (pw == nw) matchCount++
            }
            if (matchCount.toFloat() / overlap.toFloat() >= 0.85f) {
                return nextWords.drop(overlap).joinToString(" ").trim()
            }
        }

        return cleanNext
    }

    /**
     * Merges a sequence of OCR blocks (e.g., vertical slices of a scrolling screenshot)
     * into one clean deduplicated text.
     */
    fun mergeSequentialBlocks(blocks: List<String>): String {
        val acc = StringBuilder()
        for (block in blocks) {
            val cleaned = normalizeBlockWhitespace(block)
            if (cleaned.isBlank()) continue
            if (acc.isEmpty()) {
                acc.append(cleaned)
            } else {
                val addition = extractNewContinuation(acc.toString(), cleaned)
                if (addition.isNotBlank()) {
                    acc.append('\n').append(addition)
                }
            }
        }
        return acc.toString().trim()
    }

    /**
     * Reflows OCR line breaks into smooth natural paragraphs so TTS does not pause choppily
     * at visual screen line wraps while preserving real paragraph breaks, headings, and bullets.
     */
    fun reflowOcrParagraphs(text: String): String {
        val rawLines = text
            .replace(Regex("""\r\n?"""), "\n")
            .lines()
            .map { it.replace(Regex("""[ \t]+"""), " ").trim() }

        val result = StringBuilder()
        var currentPara = StringBuilder()

        fun flushPara() {
            if (currentPara.isNotEmpty()) {
                if (result.isNotEmpty()) result.append('\n')
                result.append(currentPara.toString().trim())
                currentPara = StringBuilder()
            }
        }

        for (line in rawLines) {
            if (line.isEmpty()) {
                flushPara()
                continue
            }
            val startsBullet = line.startsWith("•") ||
                line.startsWith("- ") ||
                line.startsWith("* ") ||
                Regex("""^\d+[.)]\s+""").containsMatchIn(line)

            if (startsBullet && currentPara.isNotEmpty()) {
                flushPara()
            }

            if (currentPara.isEmpty()) {
                currentPara.append(line)
            } else {
                val prev = currentPara.toString().trimEnd()
                val endsSentence = prev.isNotEmpty() && prev.last() in charArrayOf('.', '!', '?', ':', ';')
                val endsHyphen = prev.length >= 3 && prev.endsWith("-") && !prev.endsWith(" -")
                when {
                    endsHyphen -> {
                        currentPara.setLength(prev.length - 1)
                        currentPara.append(line)
                    }
                    endsSentence -> {
                        // Keep as sentence boundary within paragraph (single space so TTS uses natural comma/period rhythm)
                        currentPara.append(' ').append(line)
                    }
                    else -> {
                        currentPara.append(' ').append(line)
                    }
                }
            }
        }
        flushPara()
        return result.toString().trim()
    }

    /**
     * Splits text into natural TTS sentence chunks (<= [maxChars]) so Pause/Resume,
     * speed changes, and live progress indicators respond promptly without choppy line-wrap pauses.
     */
    fun splitIntoTtsChunks(text: String, maxChars: Int = 260): List<String> {
        val cleaned = reflowOcrParagraphs(text)
            .replace(Regex("""[ \t]+"""), " ")
            .replace(Regex("""\n{2,}"""), "\n")
            .trim()
        if (cleaned.isEmpty()) return emptyList()

        val rawUnits = cleaned
            .split(Regex("""(?<=[.!?])\s+|\n+"""))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val chunks = ArrayList<String>()
        val current = StringBuilder()

        for (unit in rawUnits) {
            if (unit.length > maxChars) {
                if (current.isNotEmpty()) {
                    chunks.add(current.toString().trim())
                    current.clear()
                }
                var start = 0
                while (start < unit.length) {
                    var end = (start + maxChars).coerceAtMost(unit.length)
                    if (end < unit.length) {
                        val space = unit.lastIndexOf(' ', end)
                        if (space > start + maxChars / 2) end = space
                    }
                    val part = unit.substring(start, end).trim()
                    if (part.isNotEmpty()) chunks.add(part)
                    start = end
                    while (start < unit.length && unit[start] == ' ') start++
                }
            } else if (current.isNotEmpty() && current.length + unit.length + 1 > maxChars) {
                chunks.add(current.toString().trim())
                current.clear()
                current.append(unit)
            } else {
                if (current.isNotEmpty()) current.append(' ')
                current.append(unit)
            }
        }
        if (current.isNotEmpty()) {
            chunks.add(current.toString().trim())
        }
        return chunks
    }

    internal fun linesAreSimilar(a: String, b: String): Boolean {
        val na = normalizeForCompare(a)
        val nb = normalizeForCompare(b)
        if (na.isEmpty() || nb.isEmpty()) return false
        if (na == nb) return true
        val maxLen = max(na.length, nb.length)
        if (maxLen < 18) return false
        val dist = levenshtein(na, nb)
        val sim = 1.0f - (dist.toFloat() / maxLen.toFloat())
        return sim >= 0.88f
    }

    private fun normalizeBlockWhitespace(s: String): String {
        return s.replace(Regex("""\r\n?"""), "\n")
            .lines()
            .map { it.replace(Regex("""[ \t]+"""), " ").trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    private fun normalizeForCompare(s: String): String {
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
                curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[b.length]
    }
}
