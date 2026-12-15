package org.canarinho.voice.audio

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.UUID

/**
 * Histórico local e 100% offline dos últimos ditados (texto bruto + texto final + áudio PCM compacto),
 * permitindo ouvir/conferir e re-transcrever com outro modelo local (ex.: Small -> Parakeet ou Turbo).
 *
 * Privacidade: armazenado exclusivamente em context.filesDir (privado do app), nunca sincronizado,
 * com rotação automática (mantendo favoritos marcados com estrela) e limpeza total em 1 clique.
 */
object DictationHistoryStore {
    private const val TAG = "DictationHistory"
    private const val DIR_NAME = "dictation_history"
    private const val INDEX_FILE = "index.json"
    private const val PREFS_NAME = "canarinho_prefs"
    const val KEY_HISTORY_ENABLED = "dictation_history_enabled"
    const val KEY_HISTORY_LIMIT = "dictation_history_limit"
    const val DEFAULT_MAX_ENTRIES = 20
    private const val MAX_AUDIO_SAMPLES = 16000 * 180 // Máx. 3 min por entrada (~5.7 MB PCM16)

    data class Entry(
        val id: String,
        val timestampMs: Long,
        val rawText: String,
        val finalText: String,
        val modelUsed: String,
        val durationSec: Float,
        val starred: Boolean = false,
        val hasAudio: Boolean = false
    )

    private val lock = Any()

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_HISTORY_ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_HISTORY_ENABLED, enabled)
            .apply()
    }

    fun getMaxEntries(context: Context): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_HISTORY_LIMIT, DEFAULT_MAX_ENTRIES)
            .coerceIn(5, 200)

    internal fun getHistoryDir(rootDir: File): File = File(rootDir, DIR_NAME).apply { mkdirs() }

    private fun getHistoryDir(context: Context): File = getHistoryDir(context.filesDir)

    fun saveEntry(
        context: Context,
        rawText: String,
        finalText: String,
        modelUsed: String,
        durationSec: Float,
        samples: FloatArray?
    ): Entry? {
        if (!isEnabled(context)) return null
        return saveEntryToDir(
            rootDir = context.filesDir,
            rawText = rawText,
            finalText = finalText,
            modelUsed = modelUsed,
            durationSec = durationSec,
            samples = samples,
            maxEntries = getMaxEntries(context)
        )
    }

    internal fun saveEntryToDir(
        rootDir: File,
        rawText: String,
        finalText: String,
        modelUsed: String,
        durationSec: Float,
        samples: FloatArray?,
        maxEntries: Int = DEFAULT_MAX_ENTRIES
    ): Entry = synchronized(lock) {
        val dir = getHistoryDir(rootDir)
        val id = UUID.randomUUID().toString().replace("-", "").take(12)
        var savedAudio = false

        if (samples != null && samples.isNotEmpty() && samples.size <= MAX_AUDIO_SAMPLES) {
            try {
                writePcm16(File(dir, "$id.pcm"), samples)
                savedAudio = true
            } catch (e: Exception) {
                Log.w(TAG, "Falha ao gravar áudio do histórico: ${e.message}")
            }
        }

        val entry = Entry(
            id = id,
            timestampMs = System.currentTimeMillis(),
            rawText = rawText,
            finalText = finalText,
            modelUsed = modelUsed,
            durationSec = durationSec,
            starred = false,
            hasAudio = savedAudio
        )

        val entries = loadIndexUnlocked(dir).toMutableList()
        entries.add(0, entry)
        pruneUnlocked(dir, entries, maxEntries)
        writeIndexUnlocked(dir, entries)
        entry
    }

    fun listEntries(context: Context): List<Entry> = listEntriesFromDir(context.filesDir)

    internal fun listEntriesFromDir(rootDir: File): List<Entry> = synchronized(lock) {
        loadIndexUnlocked(getHistoryDir(rootDir))
    }

    fun loadAudioSamples(context: Context, entryId: String): FloatArray? =
        loadAudioSamplesFromDir(context.filesDir, entryId)

    internal fun loadAudioSamplesFromDir(rootDir: File, entryId: String): FloatArray? = synchronized(lock) {
        val file = File(getHistoryDir(rootDir), "$entryId.pcm")
        if (!file.exists() || file.length() <= 0L) return null
        return try {
            readPcm16(file)
        } catch (e: Exception) {
            Log.w(TAG, "Falha ao ler áudio do histórico ($entryId): ${e.message}")
            null
        }
    }

    fun toggleStar(context: Context, entryId: String): Boolean =
        toggleStarInDir(context.filesDir, entryId)

    internal fun toggleStarInDir(rootDir: File, entryId: String): Boolean = synchronized(lock) {
        val dir = getHistoryDir(rootDir)
        val entries = loadIndexUnlocked(dir).toMutableList()
        val idx = entries.indexOfFirst { it.id == entryId }
        if (idx < 0) return false
        val toggled = !entries[idx].starred
        entries[idx] = entries[idx].copy(starred = toggled)
        writeIndexUnlocked(dir, entries)
        toggled
    }

    fun updateEntryResult(
        context: Context,
        entryId: String,
        newRawText: String,
        newFinalText: String,
        newModelUsed: String
    ) = updateEntryResultInDir(context.filesDir, entryId, newRawText, newFinalText, newModelUsed)

    internal fun updateEntryResultInDir(
        rootDir: File,
        entryId: String,
        newRawText: String,
        newFinalText: String,
        newModelUsed: String
    ) = synchronized(lock) {
        val dir = getHistoryDir(rootDir)
        val entries = loadIndexUnlocked(dir).toMutableList()
        val idx = entries.indexOfFirst { it.id == entryId }
        if (idx >= 0) {
            entries[idx] = entries[idx].copy(
                rawText = newRawText,
                finalText = newFinalText,
                modelUsed = newModelUsed
            )
            writeIndexUnlocked(dir, entries)
        }
    }

    fun clearAll(context: Context) = clearAllInDir(context.filesDir)

    internal fun clearAllInDir(rootDir: File) = synchronized(lock) {
        val dir = getHistoryDir(rootDir)
        dir.listFiles()?.forEach { it.delete() }
    }

    private fun pruneUnlocked(dir: File, entries: MutableList<Entry>, maxEntries: Int) {
        val limit = maxEntries.coerceAtLeast(1)
        while (entries.size > limit) {
            // Remove a entrada mais antiga que NÃO esteja favoritada (★)
            val victimIdx = entries.indexOfLast { !it.starred }
            if (victimIdx < 0) break // Todas favoritadas — respeita escolha do usuário
            val victim = entries.removeAt(victimIdx)
            File(dir, "${victim.id}.pcm").delete()
        }
    }

    private fun loadIndexUnlocked(dir: File): List<Entry> {
        val file = File(dir, INDEX_FILE)
        if (!file.exists()) return emptyList()
        return try {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            val out = ArrayList<Entry>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val id = o.optString("id", "")
                if (id.isBlank()) continue
                val pcmExists = File(dir, "$id.pcm").exists()
                out.add(
                    Entry(
                        id = id,
                        timestampMs = o.optLong("timestampMs", 0L),
                        rawText = o.optString("rawText", ""),
                        finalText = o.optString("finalText", ""),
                        modelUsed = o.optString("modelUsed", ""),
                        durationSec = o.optDouble("durationSec", 0.0).toFloat(),
                        starred = o.optBoolean("starred", false),
                        hasAudio = pcmExists
                    )
                )
            }
            out
        } catch (e: Exception) {
            Log.w(TAG, "Falha ao ler index do histórico: ${e.message}")
            emptyList()
        }
    }

    private fun writeIndexUnlocked(dir: File, entries: List<Entry>) {
        val arr = JSONArray()
        for (e in entries) {
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("timestampMs", e.timestampMs)
                    put("rawText", e.rawText)
                    put("finalText", e.finalText)
                    put("modelUsed", e.modelUsed)
                    put("durationSec", e.durationSec.toDouble())
                    put("starred", e.starred)
                }
            )
        }
        val tmp = File(dir, "$INDEX_FILE.tmp")
        val target = File(dir, INDEX_FILE)
        tmp.writeText(arr.toString(), Charsets.UTF_8)
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }

    private fun writePcm16(file: File, samples: FloatArray) {
        DataOutputStream(file.outputStream().buffered()).use { out ->
            out.writeInt(samples.size)
            for (s in samples) {
                val clamped = (s.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                out.writeShort(clamped.toInt())
            }
        }
    }

    private fun readPcm16(file: File): FloatArray {
        DataInputStream(file.inputStream().buffered()).use { inp ->
            val len = inp.readInt().coerceIn(0, MAX_AUDIO_SAMPLES)
            val out = FloatArray(len)
            for (i in 0 until len) {
                out[i] = inp.readShort().toFloat() / 32768f
            }
            return out
        }
    }
}
