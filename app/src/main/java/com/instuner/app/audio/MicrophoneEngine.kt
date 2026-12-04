package com.instuner.app.audio

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.instuner.app.detection.PitchResult
import com.instuner.app.detection.YinDetector
import com.instuner.app.detection.MedianSmoother
import kotlinx.coroutines.*
import kotlin.math.min

class MicrophoneEngine(private val onPitch: (PitchResult?) -> Unit, private val onError: (String) -> Unit) {
    private var record: AudioRecord? = null
    private var job: Job? = null
    fun start() {
        if (job != null) return
        val sampleRate = 48000
        val size = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(4096)
        try {
            record = AudioRecord(MediaRecorder.AudioSource.UNPROCESSED, sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size * 2)
            if (record?.state != AudioRecord.STATE_INITIALIZED) throw IllegalStateException("Microphone is busy or unavailable")
            record!!.startRecording()
            job = CoroutineScope(Dispatchers.Default).launch {
                val detector = YinDetector(sampleRate); val smoother = MedianSmoother(); val buffer = ShortArray(4096); val samples = FloatArray(8192); var used = 0
                while (isActive) {
                    val read = record?.read(buffer, 0, buffer.size) ?: 0
                    if (read > 0) { for (i in 0 until read) samples[used + i] = buffer[i] / 32768f; used += read
                        if (used >= 8192) { onPitch(smoother.add(detector.detect(samples))); samples.copyInto(samples, 0, 4096, 8192); used = 4096 }
                    }
                }
            }
        } catch (e: Exception) { stop(); onError(e.message ?: "Unable to open microphone") }
    }
    fun stop() { job?.cancel(); job = null; try { record?.stop() } catch (_: Exception) {}; record?.release(); record = null }
}
