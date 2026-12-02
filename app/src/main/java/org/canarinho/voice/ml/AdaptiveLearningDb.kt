package org.canarinho.voice.ml

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Local, privacy-first SQLite database backing Canarinho's on-device adaptive ML engine.
 *
 * - Stores ONLY compact text patterns, personal vocabulary frequencies, and numeric performance profiles.
 * - Never stores audio recordings or raw biometrics.
 * - Automatically prioritizes frequently used items via LFU + exponential time-decay and prunes
 *   low-priority rows whenever approaching the user's configured maximum database size.
 */
class AdaptiveLearningDb(
    context: Context,
    dbName: String = DEFAULT_DB_NAME
) : SQLiteOpenHelper(context.applicationContext, dbName, null, DB_VERSION) {

    private val appContext = context.applicationContext
    private val actualDbName = dbName

    data class CorrectionEntry(
        val normSource: String,
        val langCode: String,
        val targetText: String,
        val isPhraseRule: Boolean,
        val hitCount: Int,
        val confidence: Float,
        val lastUsedMs: Long,
        val priorityScore: Double
    )

    data class PerfProfile(
        val profileKey: String,
        val modelType: String,
        val langCode: String,
        val threadCount: Int,
        val sampleCount: Int,
        val avgRtf: Float,
        val avgWhisperMs: Float,
        val avgRefinerMs: Float,
        val llmNoOpCount: Int,
        val llmSkipCount: Int,
        val totalMsSaved: Long,
        val lastUsedMs: Long
    )

    data class DbStats(
        val dbSizeBytes: Long,
        val correctionsCount: Int,
        val vocabularyCount: Int,
        val profilesCount: Int,
        val totalSamples: Int,
        val totalLlmSkips: Int,
        val totalMsSaved: Long
    )

    data class ImportSummary(
        val correctionsImported: Int,
        val vocabularyImported: Int,
        val profilesImported: Int
    )

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_CORRECTIONS (
                norm_source TEXT NOT NULL,
                lang_code TEXT NOT NULL,
                target_text TEXT NOT NULL,
                is_phrase_rule INTEGER NOT NULL DEFAULT 0,
                hit_count INTEGER NOT NULL DEFAULT 1,
                confidence REAL NOT NULL DEFAULT 0.9,
                last_used_ms INTEGER NOT NULL,
                priority_score REAL NOT NULL DEFAULT 1.0,
                PRIMARY KEY (norm_source, lang_code, is_phrase_rule)
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_corr_priority ON $TABLE_CORRECTIONS (priority_score ASC, last_used_ms ASC)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_corr_lang_rule ON $TABLE_CORRECTIONS (lang_code, is_phrase_rule, hit_count DESC)"
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_VOCABULARY (
                word_norm TEXT NOT NULL,
                lang_code TEXT NOT NULL,
                canonical_form TEXT NOT NULL,
                hit_count INTEGER NOT NULL DEFAULT 1,
                last_used_ms INTEGER NOT NULL,
                priority_score REAL NOT NULL DEFAULT 1.0,
                PRIMARY KEY (word_norm, lang_code)
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_vocab_priority ON $TABLE_VOCABULARY (priority_score ASC, last_used_ms ASC)"
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_PROFILES (
                profile_key TEXT PRIMARY KEY,
                model_type TEXT NOT NULL,
                lang_code TEXT NOT NULL,
                thread_count INTEGER NOT NULL,
                sample_count INTEGER NOT NULL DEFAULT 0,
                avg_rtf REAL NOT NULL DEFAULT 0.30,
                avg_whisper_ms REAL NOT NULL DEFAULT 0,
                avg_refiner_ms REAL NOT NULL DEFAULT 0,
                llm_noop_count INTEGER NOT NULL DEFAULT 0,
                llm_skip_count INTEGER NOT NULL DEFAULT 0,
                total_ms_saved INTEGER NOT NULL DEFAULT 0,
                last_used_ms INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        onCreate(db)
    }

    @Synchronized
    fun findExactCorrection(normSource: String, langCode: String): CorrectionEntry? {
        if (normSource.isBlank()) return null
        val db = readableDatabase
        db.rawQuery(
            """
            SELECT norm_source, lang_code, target_text, is_phrase_rule, hit_count, confidence, last_used_ms, priority_score
            FROM $TABLE_CORRECTIONS
            WHERE norm_source = ? AND lang_code = ? AND is_phrase_rule = 0
            LIMIT 1
            """.trimIndent(),
            arrayOf(normSource, langCode)
        ).use { c ->
            if (!c.moveToFirst()) return null
            return CorrectionEntry(
                normSource = c.getString(0),
                langCode = c.getString(1),
                targetText = c.getString(2),
                isPhraseRule = c.getInt(3) == 1,
                hitCount = c.getInt(4),
                confidence = c.getFloat(5),
                lastUsedMs = c.getLong(6),
                priorityScore = c.getDouble(7)
            )
        }
    }

    @Synchronized
    fun findPhraseRules(langCode: String, minHits: Int = 2, limit: Int = 400): List<CorrectionEntry> {
        val db = readableDatabase
        val list = ArrayList<CorrectionEntry>()
        db.rawQuery(
            """
            SELECT norm_source, lang_code, target_text, is_phrase_rule, hit_count, confidence, last_used_ms, priority_score
            FROM $TABLE_CORRECTIONS
            WHERE lang_code = ? AND is_phrase_rule = 1 AND hit_count >= ?
            ORDER BY priority_score DESC, hit_count DESC
            LIMIT ?
            """.trimIndent(),
            arrayOf(langCode, minHits.toString(), limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    CorrectionEntry(
                        normSource = c.getString(0),
                        langCode = c.getString(1),
                        targetText = c.getString(2),
                        isPhraseRule = true,
                        hitCount = c.getInt(4),
                        confidence = c.getFloat(5),
                        lastUsedMs = c.getLong(6),
                        priorityScore = c.getDouble(7)
                    )
                )
            }
        }
        return list
    }

    @Synchronized
    fun upsertCorrection(
        normSource: String,
        langCode: String,
        targetText: String,
        isPhraseRule: Boolean,
        confidence: Float = 0.92f,
        nowMs: Long = System.currentTimeMillis()
    ) {
        if (normSource.isBlank() || targetText.isBlank()) return
        val db = writableDatabase
        val ruleFlag = if (isPhraseRule) 1 else 0
        var existingHits = 0
        var existingConf = confidence
        db.rawQuery(
            "SELECT hit_count, confidence FROM $TABLE_CORRECTIONS WHERE norm_source = ? AND lang_code = ? AND is_phrase_rule = ?",
            arrayOf(normSource, langCode, ruleFlag.toString())
        ).use { c ->
            if (c.moveToFirst()) {
                existingHits = c.getInt(0)
                existingConf = c.getFloat(1)
            }
        }

        val newHits = existingHits + 1
        val newConf = ((existingConf * 0.7f) + (confidence * 0.3f)).coerceIn(0.5f, 1.0f)
        val priority = AdaptiveScoring.computePriority(newHits, ageDays = 0.0, confidence = newConf)

        val cv = ContentValues().apply {
            put("norm_source", normSource)
            put("lang_code", langCode)
            put("target_text", targetText)
            put("is_phrase_rule", ruleFlag)
            put("hit_count", newHits)
            put("confidence", newConf)
            put("last_used_ms", nowMs)
            put("priority_score", priority)
        }
        db.insertWithOnConflict(TABLE_CORRECTIONS, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    @Synchronized
    fun recordVocabularyWords(
        words: List<String>,
        langCode: String,
        nowMs: Long = System.currentTimeMillis()
    ) {
        if (words.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            val counts = words.groupingBy { AdaptiveScoring.normalizeKey(it) to it }.eachCount()
            for ((keyPair, addHits) in counts) {
                val (norm, canonical) = keyPair
                if (norm.length < 2) continue
                var prevHits = 0
                db.rawQuery(
                    "SELECT hit_count FROM $TABLE_VOCABULARY WHERE word_norm = ? AND lang_code = ?",
                    arrayOf(norm, langCode)
                ).use { c ->
                    if (c.moveToFirst()) prevHits = c.getInt(0)
                }
                val newHits = prevHits + addHits
                val priority = AdaptiveScoring.computePriority(newHits, ageDays = 0.0, confidence = 1.0f)
                val cv = ContentValues().apply {
                    put("word_norm", norm)
                    put("lang_code", langCode)
                    put("canonical_form", canonical)
                    put("hit_count", newHits)
                    put("last_used_ms", nowMs)
                    put("priority_score", priority)
                }
                db.insertWithOnConflict(TABLE_VOCABULARY, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun computeKnownVocabRatio(words: List<String>, langCode: String): Float {
        if (words.isEmpty()) return 0f
        val distinct = words.map { AdaptiveScoring.normalizeKey(it) }.filter { it.length >= 2 }.distinct()
        if (distinct.isEmpty()) return 0f

        val db = readableDatabase
        var known = 0
        for (w in distinct) {
            db.rawQuery(
                "SELECT hit_count FROM $TABLE_VOCABULARY WHERE word_norm = ? AND lang_code = ? AND hit_count >= 2 LIMIT 1",
                arrayOf(w, langCode)
            ).use { c ->
                if (c.moveToFirst()) known++
            }
        }
        return known.toFloat() / distinct.size.toFloat()
    }

    @Synchronized
    fun getProfiles(modelType: String, langCode: String): List<PerfProfile> {
        val db = readableDatabase
        val out = ArrayList<PerfProfile>()
        db.rawQuery(
            """
            SELECT profile_key, model_type, lang_code, thread_count, sample_count,
                   avg_rtf, avg_whisper_ms, avg_refiner_ms, llm_noop_count, llm_skip_count,
                   total_ms_saved, last_used_ms
            FROM $TABLE_PROFILES
            WHERE model_type = ? AND lang_code = ?
            """.trimIndent(),
            arrayOf(modelType, langCode)
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    PerfProfile(
                        profileKey = c.getString(0),
                        modelType = c.getString(1),
                        langCode = c.getString(2),
                        threadCount = c.getInt(3),
                        sampleCount = c.getInt(4),
                        avgRtf = c.getFloat(5),
                        avgWhisperMs = c.getFloat(6),
                        avgRefinerMs = c.getFloat(7),
                        llmNoOpCount = c.getInt(8),
                        llmSkipCount = c.getInt(9),
                        totalMsSaved = c.getLong(10),
                        lastUsedMs = c.getLong(11)
                    )
                )
            }
        }
        return out
    }

    @Synchronized
    fun recordPerfObservation(
        modelType: String,
        langCode: String,
        threadCount: Int,
        whisperMs: Long,
        refinerMs: Long,
        audioDurationSec: Float,
        llmSkipped: Boolean,
        llmNoOp: Boolean,
        estimatedMsSaved: Long,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val db = writableDatabase
        val key = "$modelType|$langCode|t$threadCount"
        val observedRtf = if (audioDurationSec > 0.1f) {
            ((whisperMs / 1000f) / audioDurationSec).coerceIn(0.05f, 3.0f)
        } else {
            0.30f
        }

        var prevCount = 0
        var prevRtf = observedRtf
        var prevWhisper = whisperMs.toFloat()
        var prevRefiner = refinerMs.toFloat()
        var prevNoOp = 0
        var prevSkips = 0
        var prevSaved = 0L

        db.rawQuery(
            """
            SELECT sample_count, avg_rtf, avg_whisper_ms, avg_refiner_ms,
                   llm_noop_count, llm_skip_count, total_ms_saved
            FROM $TABLE_PROFILES WHERE profile_key = ?
            """.trimIndent(),
            arrayOf(key)
        ).use { c ->
            if (c.moveToFirst()) {
                prevCount = c.getInt(0)
                prevRtf = c.getFloat(1)
                prevWhisper = c.getFloat(2)
                prevRefiner = c.getFloat(3)
                prevNoOp = c.getInt(4)
                prevSkips = c.getInt(5)
                prevSaved = c.getLong(6)
            }
        }

        val newCount = prevCount + 1
        // Exponential moving average so adaptation reacts quickly to thermal or OS changes
        val alpha = if (prevCount < 5) 1f / newCount else 0.25f
        val newRtf = prevRtf * (1f - alpha) + observedRtf * alpha
        val newWhisper = prevWhisper * (1f - alpha) + whisperMs.toFloat() * alpha
        val newRefiner = if (!llmSkipped && refinerMs > 0L) {
            if (prevRefiner <= 1f) refinerMs.toFloat() else prevRefiner * (1f - alpha) + refinerMs.toFloat() * alpha
        } else {
            prevRefiner
        }

        val cv = ContentValues().apply {
            put("profile_key", key)
            put("model_type", modelType)
            put("lang_code", langCode)
            put("thread_count", threadCount)
            put("sample_count", newCount)
            put("avg_rtf", newRtf)
            put("avg_whisper_ms", newWhisper)
            put("avg_refiner_ms", newRefiner)
            put("llm_noop_count", prevNoOp + if (llmNoOp) 1 else 0)
            put("llm_skip_count", prevSkips + if (llmSkipped) 1 else 0)
            put("total_ms_saved", prevSaved + estimatedMsSaved.coerceAtLeast(0L))
            put("last_used_ms", nowMs)
        }
        db.insertWithOnConflict(TABLE_PROFILES, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    @Synchronized
    fun getDatabaseSizeBytes(): Long {
        val dbFile: File = appContext.getDatabasePath(actualDbName)
        var size = if (dbFile.exists()) dbFile.length() else 0L
        val wal = File(dbFile.path + "-wal")
        if (wal.exists()) size += wal.length()
        return size
    }

    @Synchronized
    fun getStats(): DbStats {
        val db = readableDatabase
        val corrCount = querySingleLong(db, "SELECT COUNT(*) FROM $TABLE_CORRECTIONS").toInt()
        val vocabCount = querySingleLong(db, "SELECT COUNT(*) FROM $TABLE_VOCABULARY").toInt()
        val profCount = querySingleLong(db, "SELECT COUNT(*) FROM $TABLE_PROFILES").toInt()
        val totalSamples = querySingleLong(db, "SELECT COALESCE(SUM(sample_count), 0) FROM $TABLE_PROFILES").toInt()
        val totalSkips = querySingleLong(db, "SELECT COALESCE(SUM(llm_skip_count), 0) FROM $TABLE_PROFILES").toInt()
        val totalSaved = querySingleLong(db, "SELECT COALESCE(SUM(total_ms_saved), 0) FROM $TABLE_PROFILES")

        return DbStats(
            dbSizeBytes = getDatabaseSizeBytes(),
            correctionsCount = corrCount,
            vocabularyCount = vocabCount,
            profilesCount = profCount,
            totalSamples = totalSamples,
            totalLlmSkips = totalSkips,
            totalMsSaved = totalSaved
        )
    }

    /**
     * Recomputes time-decayed LFU priorities and prunes lowest-priority rows whenever row budgets
     * or disk size exceed the configured maximum limit, then runs VACUUM to reclaim storage.
     */
    @Synchronized
    fun enforceStorageLimit(
        maxSizeMb: Int,
        maxCorrectionsOverride: Int? = null,
        maxVocabOverride: Int? = null,
        nowMs: Long = System.currentTimeMillis()
    ): Int {
        val clampedMb = maxSizeMb.coerceIn(1, 100)
        val maxBytes = clampedMb.toLong() * 1024L * 1024L
        val maxCorrRows = maxCorrectionsOverride ?: (clampedMb * 1200)
        val maxVocabRows = maxVocabOverride ?: (clampedMb * 2500)

        val db = writableDatabase
        val corrCount = querySingleLong(db, "SELECT COUNT(*) FROM $TABLE_CORRECTIONS").toInt()
        val vocabCount = querySingleLong(db, "SELECT COUNT(*) FROM $TABLE_VOCABULARY").toInt()
        val currentBytes = getDatabaseSizeBytes()

        val overRowBudget = corrCount > maxCorrRows || vocabCount > maxVocabRows
        val overByteBudget = currentBytes > (maxBytes * 85L / 100L)
        if (!overRowBudget && !overByteBudget) return 0

        recalculatePriorities(db, nowMs)

        var deletedTotal = 0
        db.beginTransaction()
        try {
            if (corrCount > maxCorrRows || overByteBudget) {
                val targetKeep = if (overByteBudget) {
                    (corrCount * 75 / 100).coerceAtMost(maxCorrRows)
                } else {
                    (maxCorrRows * 80 / 100).coerceAtLeast(1)
                }
                val toDelete = (corrCount - targetKeep).coerceAtLeast(0)
                if (toDelete > 0) {
                    db.execSQL(
                        """
                        DELETE FROM $TABLE_CORRECTIONS
                        WHERE rowid IN (
                            SELECT rowid FROM $TABLE_CORRECTIONS
                            ORDER BY priority_score ASC, last_used_ms ASC
                            LIMIT $toDelete
                        )
                        """.trimIndent()
                    )
                    deletedTotal += toDelete
                }
            }

            if (vocabCount > maxVocabRows || overByteBudget) {
                val targetKeep = if (overByteBudget) {
                    (vocabCount * 75 / 100).coerceAtMost(maxVocabRows)
                } else {
                    (maxVocabRows * 80 / 100).coerceAtLeast(1)
                }
                val toDelete = (vocabCount - targetKeep).coerceAtLeast(0)
                if (toDelete > 0) {
                    db.execSQL(
                        """
                        DELETE FROM $TABLE_VOCABULARY
                        WHERE rowid IN (
                            SELECT rowid FROM $TABLE_VOCABULARY
                            ORDER BY priority_score ASC, last_used_ms ASC
                            LIMIT $toDelete
                        )
                        """.trimIndent()
                    )
                    deletedTotal += toDelete
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }

        if (deletedTotal > 0) {
            try {
                db.execSQL("VACUUM")
            } catch (_: Exception) {
            }
        }
        return deletedTotal
    }

    private fun recalculatePriorities(db: SQLiteDatabase, nowMs: Long) {
        val msPerDay = 86_400_000.0
        db.beginTransaction()
        try {
            db.rawQuery(
                "SELECT rowid, hit_count, confidence, last_used_ms FROM $TABLE_CORRECTIONS",
                null
            ).use { c ->
                while (c.moveToNext()) {
                    val rowId = c.getLong(0)
                    val hits = c.getInt(1)
                    val conf = c.getFloat(2)
                    val lastMs = c.getLong(3)
                    val ageDays = ((nowMs - lastMs).coerceAtLeast(0L)) / msPerDay
                    val prio = AdaptiveScoring.computePriority(hits, ageDays, conf)
                    val cv = ContentValues().apply { put("priority_score", prio) }
                    db.update(TABLE_CORRECTIONS, cv, "rowid = ?", arrayOf(rowId.toString()))
                }
            }

            db.rawQuery(
                "SELECT rowid, hit_count, last_used_ms FROM $TABLE_VOCABULARY",
                null
            ).use { c ->
                while (c.moveToNext()) {
                    val rowId = c.getLong(0)
                    val hits = c.getInt(1)
                    val lastMs = c.getLong(2)
                    val ageDays = ((nowMs - lastMs).coerceAtLeast(0L)) / msPerDay
                    val prio = AdaptiveScoring.computePriority(hits, ageDays, 1.0f)
                    val cv = ContentValues().apply { put("priority_score", prio) }
                    db.update(TABLE_VOCABULARY, cv, "rowid = ?", arrayOf(rowId.toString()))
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun exportToJsonBytes(): ByteArray {
        val db = readableDatabase
        val root = JSONObject()
        root.put("schema_version", DB_VERSION)
        root.put("exported_at_ms", System.currentTimeMillis())

        val corrArr = JSONArray()
        db.rawQuery(
            "SELECT norm_source, lang_code, target_text, is_phrase_rule, hit_count, confidence, last_used_ms, priority_score FROM $TABLE_CORRECTIONS",
            null
        ).use { c ->
            while (c.moveToNext()) {
                corrArr.put(
                    JSONObject().apply {
                        put("s", c.getString(0))
                        put("l", c.getString(1))
                        put("t", c.getString(2))
                        put("r", c.getInt(3))
                        put("h", c.getInt(4))
                        put("c", c.getDouble(5))
                        put("u", c.getLong(6))
                        put("p", c.getDouble(7))
                    }
                )
            }
        }
        root.put("corrections", corrArr)

        val vocabArr = JSONArray()
        db.rawQuery(
            "SELECT word_norm, lang_code, canonical_form, hit_count, last_used_ms, priority_score FROM $TABLE_VOCABULARY",
            null
        ).use { c ->
            while (c.moveToNext()) {
                vocabArr.put(
                    JSONObject().apply {
                        put("w", c.getString(0))
                        put("l", c.getString(1))
                        put("f", c.getString(2))
                        put("h", c.getInt(3))
                        put("u", c.getLong(4))
                        put("p", c.getDouble(5))
                    }
                )
            }
        }
        root.put("vocabulary", vocabArr)

        val profArr = JSONArray()
        db.rawQuery(
            """
            SELECT profile_key, model_type, lang_code, thread_count, sample_count,
                   avg_rtf, avg_whisper_ms, avg_refiner_ms, llm_noop_count, llm_skip_count,
                   total_ms_saved, last_used_ms
            FROM $TABLE_PROFILES
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                profArr.put(
                    JSONObject().apply {
                        put("k", c.getString(0))
                        put("m", c.getString(1))
                        put("l", c.getString(2))
                        put("tc", c.getInt(3))
                        put("sc", c.getInt(4))
                        put("rtf", c.getDouble(5))
                        put("wm", c.getDouble(6))
                        put("rm", c.getDouble(7))
                        put("no", c.getInt(8))
                        put("sk", c.getInt(9))
                        put("sv", c.getLong(10))
                        put("u", c.getLong(11))
                    }
                )
            }
        }
        root.put("profiles", profArr)

        return root.toString().toByteArray(Charsets.UTF_8)
    }

    @Synchronized
    fun importFromJsonBytes(jsonBytes: ByteArray, maxSizeMb: Int): ImportSummary {
        val root = JSONObject(String(jsonBytes, Charsets.UTF_8))
        val corrArr = root.optJSONArray("corrections") ?: JSONArray()
        val vocabArr = root.optJSONArray("vocabulary") ?: JSONArray()
        val profArr = root.optJSONArray("profiles") ?: JSONArray()

        val db = writableDatabase
        var corrImported = 0
        var vocabImported = 0
        var profImported = 0

        db.beginTransaction()
        try {
            for (i in 0 until corrArr.length()) {
                val obj = corrArr.getJSONObject(i)
                val s = obj.optString("s")
                val l = obj.optString("l", "pt")
                val t = obj.optString("t")
                if (s.isBlank() || t.isBlank()) continue
                val cv = ContentValues().apply {
                    put("norm_source", s)
                    put("lang_code", l)
                    put("target_text", t)
                    put("is_phrase_rule", obj.optInt("r", 0))
                    put("hit_count", obj.optInt("h", 1).coerceAtLeast(1))
                    put("confidence", obj.optDouble("c", 0.9))
                    put("last_used_ms", obj.optLong("u", System.currentTimeMillis()))
                    put("priority_score", obj.optDouble("p", 1.0))
                }
                db.insertWithOnConflict(TABLE_CORRECTIONS, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                corrImported++
            }

            for (i in 0 until vocabArr.length()) {
                val obj = vocabArr.getJSONObject(i)
                val w = obj.optString("w")
                val l = obj.optString("l", "pt")
                val f = obj.optString("f")
                if (w.isBlank() || f.isBlank()) continue
                val cv = ContentValues().apply {
                    put("word_norm", w)
                    put("lang_code", l)
                    put("canonical_form", f)
                    put("hit_count", obj.optInt("h", 1).coerceAtLeast(1))
                    put("last_used_ms", obj.optLong("u", System.currentTimeMillis()))
                    put("priority_score", obj.optDouble("p", 1.0))
                }
                db.insertWithOnConflict(TABLE_VOCABULARY, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                vocabImported++
            }

            for (i in 0 until profArr.length()) {
                val obj = profArr.getJSONObject(i)
                val k = obj.optString("k")
                if (k.isBlank()) continue
                val cv = ContentValues().apply {
                    put("profile_key", k)
                    put("model_type", obj.optString("m", "turbo"))
                    put("lang_code", obj.optString("l", "pt"))
                    put("thread_count", obj.optInt("tc", 4))
                    put("sample_count", obj.optInt("sc", 1))
                    put("avg_rtf", obj.optDouble("rtf", 0.30))
                    put("avg_whisper_ms", obj.optDouble("wm", 0.0))
                    put("avg_refiner_ms", obj.optDouble("rm", 0.0))
                    put("llm_noop_count", obj.optInt("no", 0))
                    put("llm_skip_count", obj.optInt("sk", 0))
                    put("total_ms_saved", obj.optLong("sv", 0L))
                    put("last_used_ms", obj.optLong("u", System.currentTimeMillis()))
                }
                db.insertWithOnConflict(TABLE_PROFILES, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                profImported++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }

        enforceStorageLimit(maxSizeMb)
        return ImportSummary(corrImported, vocabImported, profImported)
    }

    @Synchronized
    fun clearAll() {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete(TABLE_CORRECTIONS, null, null)
            db.delete(TABLE_VOCABULARY, null, null)
            db.delete(TABLE_PROFILES, null, null)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        try {
            db.execSQL("VACUUM")
        } catch (_: Exception) {
        }
    }

    private fun querySingleLong(db: SQLiteDatabase, sql: String): Long {
        db.rawQuery(sql, null).use { c ->
            return if (c.moveToFirst()) c.getLong(0) else 0L
        }
    }

    companion object {
        const val DEFAULT_DB_NAME = "canarinho_adaptive_ml.db"
        private const val DB_VERSION = 1

        const val TABLE_CORRECTIONS = "learned_corrections"
        const val TABLE_VOCABULARY = "learned_vocabulary"
        const val TABLE_PROFILES = "perf_profiles"
    }
}
