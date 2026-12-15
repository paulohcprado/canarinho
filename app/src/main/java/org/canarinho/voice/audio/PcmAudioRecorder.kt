package org.canarinho.voice.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

class PcmAudioRecorder {
    private var audioRecord: AudioRecord? = null
    private var recordingJob: Job? = null

    // Primitive ShortArray chunks avoid boxing overhead so 10+ minute recordings use minimal RAM
    private val pcmChunks = ArrayList<ShortArray>()
    private var totalSamples = 0

    @Volatile var currentAmplitude: Float = 0f
    @Volatile var spectrumBands: FloatArray = FloatArray(BAND_FREQS.size)

    private val goertzelCoeffs = DoubleArray(BAND_FREQS.size) { idx ->
        2.0 * cos(2.0 * PI * BAND_FREQS[idx] / SAMPLE_RATE.toDouble())
    }

    private val hannWindow = FloatArray(FRAME_SIZE) { i ->
        (0.5 - 0.5 * cos(2.0 * PI * i / (FRAME_SIZE - 1))).toFloat()
    }

    @SuppressLint("MissingPermission")
    fun start(
        scope: CoroutineScope,
        context: Context? = null,
        preferBuiltinMic: Boolean = false
    ) {
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(3200)

        val record = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBuf * 4
        )
        if (preferBuiltinMic && context != null) {
            try {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                val builtinMic = am?.getDevices(AudioManager.GET_DEVICES_INPUTS)
                    ?.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
                if (builtinMic != null) {
                    val ok = record.setPreferredDevice(builtinMic)
                    Log.i("PcmAudioRecorder", "Preferir microfone embutido (anti-Bluetooth): applied=$ok")
                }
            } catch (e: Exception) {
                Log.w("PcmAudioRecorder", "Não foi possível fixar microfone embutido: ${e.message}")
            }
        }
        audioRecord = record
        synchronized(pcmChunks) {
            pcmChunks.clear()
            totalSamples = 0
        }
        currentAmplitude = 0f
        spectrumBands = FloatArray(BAND_FREQS.size)

        audioRecord?.startRecording()
        recordingJob = scope.launch(Dispatchers.IO) {
            val buf = ShortArray(FRAME_SIZE)
            val windowed = FloatArray(FRAME_SIZE)
            var noiseFloor = 0.003f
            var speechPeak = 0.045f

            while (isActive && audioRecord?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                val read = audioRecord?.read(buf, 0, buf.size) ?: 0
                if (read > 0) {
                    val chunkCopy = buf.copyOf(read)
                    synchronized(pcmChunks) {
                        pcmChunks.add(chunkCopy)
                        totalSamples += read
                    }

                    var sumSq = 0.0
                    for (i in 0 until read) {
                        val f = chunkCopy[i] / 32768.0f
                        sumSq += f * f
                        windowed[i] = f * hannWindow[i]
                    }

                    val rms = sqrt(sumSq / read).toFloat()

                    // Adapt ambient room floor gently without gating out normal voice
                    if (rms < noiseFloor * 1.4f) {
                        noiseFloor = (noiseFloor * 0.94f + rms * 0.06f).coerceIn(0.0012f, 0.014f)
                    } else if (rms < noiseFloor * 2.2f) {
                        noiseFloor = (noiseFloor * 0.992f + rms * 0.008f).coerceIn(0.0012f, 0.014f)
                    }

                    val gate = (noiseFloor * 1.35f).coerceAtLeast(0.0035f)
                    if (rms <= gate) {
                        currentAmplitude = 0f
                        spectrumBands = FloatArray(BAND_FREQS.size)
                        speechPeak = (speechPeak * 0.99f).coerceAtLeast(0.035f)
                    } else {
                        val aboveGate = rms - gate
                        if (aboveGate > speechPeak) {
                            speechPeak = aboveGate
                        } else {
                            speechPeak = (speechPeak * 0.988f).coerceAtLeast(0.035f)
                        }

                        val gatedLevel = (aboveGate / speechPeak).coerceIn(0f, 1f).pow(0.65f)
                        currentAmplitude = gatedLevel

                        val bands = FloatArray(BAND_FREQS.size)
                        // Compensate Hann window 0.5 coherent gain (4.0 / N)
                        val invN = 4.0 / read
                        for (b in BAND_FREQS.indices) {
                            val coeff = goertzelCoeffs[b]
                            var s1 = 0.0
                            var s2 = 0.0
                            for (i in 0 until read) {
                                val s0 = windowed[i] + coeff * s1 - s2
                                s2 = s1
                                s1 = s0
                            }
                            val power = (s1 * s1 + s2 * s2 - coeff * s1 * s2).coerceAtLeast(0.0)
                            val mag = sqrt(power) * invN * BAND_GAINS[b]
                            // High sensitivity perceptual compression normalized to adaptive speech peak
                            val relMag = mag / speechPeak.coerceAtLeast(0.03f)
                            val norm = (ln(1.0 + relMag * 4.5) / ln(1.0 + 4.5 * 1.35)).toFloat()
                            bands[b] = (norm * (0.28f + 0.72f * gatedLevel)).coerceIn(0f, 1f)
                        }
                        spectrumBands = bands
                    }
                }
            }
        }
    }

    suspend fun stopAndGetFloatSamples(): FloatArray {
        recordingJob?.cancelAndJoin()
        try {
            audioRecord?.stop()
            audioRecord?.release()
        } catch (_: Exception) {
        }
        audioRecord = null
        currentAmplitude = 0f
        spectrumBands = FloatArray(BAND_FREQS.size)

        return synchronized(pcmChunks) {
            val out = FloatArray(totalSamples)
            var offset = 0
            for (chunk in pcmChunks) {
                for (i in chunk.indices) {
                    out[offset++] = chunk[i] / 32768.0f
                }
            }
            pcmChunks.clear()
            totalSamples = 0
            out
        }
    }

    fun forceStop() {
        recordingJob?.cancel()
        recordingJob = null
        try {
            audioRecord?.stop()
            audioRecord?.release()
        } catch (_: Exception) {
        }
        audioRecord = null
        currentAmplitude = 0f
        spectrumBands = FloatArray(BAND_FREQS.size)
        synchronized(pcmChunks) {
            pcmChunks.clear()
            totalSamples = 0
        }
    }

    companion object {
        private const val SAMPLE_RATE = 16000
        private const val FRAME_SIZE = 320
        private val BAND_FREQS = doubleArrayOf(160.0, 290.0, 500.0, 850.0, 1400.0, 2300.0, 3600.0)
        private val BAND_GAINS = doubleArrayOf(0.95, 1.0, 1.05, 1.25, 1.5, 1.85, 2.2)
    }
}
