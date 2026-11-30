package com.pcestari.flowlocal.audio
import android.annotation.SuppressLint
import android.media.*
import kotlinx.coroutines.*
import kotlin.math.*
class PcmAudioRecorder {
    private var audioRecord: AudioRecord? = null
    private var recordingJob: Job? = null
    private val pcmBuffer = ArrayList<Short>()
    @Volatile var currentAmplitude: Float = 0f
    @SuppressLint("MissingPermission")
    fun start(scope: CoroutineScope) {
        val sr = 16000
        val minBuf = AudioRecord.getMinBufferSize(sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        audioRecord = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf * 2)
        synchronized(pcmBuffer) { pcmBuffer.clear() }
        currentAmplitude = 0f
        audioRecord?.startRecording()
        recordingJob = scope.launch(Dispatchers.IO) {
            val buf = ShortArray(minBuf / 4)
            while (isActive && audioRecord?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                val read = audioRecord?.read(buf, 0, buf.size) ?: 0
                if (read > 0) {
                    var maxV = 0
                    synchronized(pcmBuffer) {
                        for (i in 0 until read) {
                            val s = buf[i]; pcmBuffer.add(s)
                            val a = abs(s.toInt()); if (a > maxV) maxV = a
                        }
                    }
                    currentAmplitude = (maxV / 4500f).coerceIn(0f, 1f).pow(0.65f).coerceIn(0.08f, 1f)
                }
            }
        }
    }
    suspend fun stopAndGetFloatSamples(): FloatArray {
        recordingJob?.cancelAndJoin()
        try { audioRecord?.stop(); audioRecord?.release() } catch (_: Exception) {}
        audioRecord = null; currentAmplitude = 0f
        return synchronized(pcmBuffer) { FloatArray(pcmBuffer.size) { i -> pcmBuffer[i] / 32768.0f } }
    }

    fun forceStop() {
        recordingJob?.cancel()
        recordingJob = null
        try { audioRecord?.stop(); audioRecord?.release() } catch (_: Exception) {}
        audioRecord = null
        currentAmplitude = 0f
    }
}
