package com.instuner.app.detection

import kotlin.math.ln
import kotlin.math.pow

data class PitchResult(val frequency: Float, val confidence: Float)

class MedianSmoother(private val size: Int = 5) {
    private val values = ArrayDeque<Float>()
    fun add(value: PitchResult?): PitchResult? {
        if (value == null) return null
        values.addLast(value.frequency); if (values.size > size) values.removeFirst()
        val median = values.toList().sorted()[values.size / 2]
        return PitchResult(median, value.confidence)
    }
}

object PitchMath {
    fun frequencyToMidi(frequency: Float, a4: Float = 440f): Float = 69f + 12f * (ln(frequency / a4) / ln(2f))
    fun midiToFrequency(midi: Int, a4: Float = 440f): Float = a4 * 2f.pow((midi - 69) / 12f)
    fun nearestMidi(frequency: Float, a4: Float = 440f): Int = frequencyToMidi(frequency, a4).let { kotlin.math.round(it).toInt() }
    fun cents(frequency: Float, midi: Int, a4: Float = 440f): Float = 1200f * (ln(frequency / midiToFrequency(midi, a4)) / ln(2f))
    fun noteName(midi: Int): String = listOf("C", "C♯", "D", "D♯", "E", "F", "F♯", "G", "G♯", "A", "A♯", "B")[midi.mod(12)] + (midi / 12 - 1)
}

class YinDetector(private val sampleRate: Int, private val minHz: Float = 50f, private val maxHz: Float = 1200f) {
    fun detect(samples: FloatArray): PitchResult? {
        if (samples.isEmpty()) return null
        var energy = 0f
        for (s in samples) energy += s * s
        val rms = kotlin.math.sqrt(energy / samples.size)
        if (rms < 0.008f) return null
        val minLag = (sampleRate / maxHz).toInt().coerceAtLeast(2)
        val maxLag = (sampleRate / minHz).toInt().coerceAtMost(samples.size / 2 - 1)
        if (maxLag <= minLag) return null
        val diff = FloatArray(maxLag + 1)
        val cmnd = FloatArray(maxLag + 1)
        var running = 0f
        for (lag in 1..maxLag) {
            var d = 0f
            for (i in 0 until samples.size - lag) { val delta = samples[i] - samples[i + lag]; d += delta * delta }
            diff[lag] = d
            // YIN's cumulative mean normalized difference uses the sum of
            // difference values, not a sum weighted by 1 / lag.
            running += d
            cmnd[lag] = if (running == 0f) 1f else diff[lag] * lag / running
        }
        val threshold = 0.18f
        var tau = -1
        for (lag in minLag..maxLag) if (cmnd[lag] < threshold && (lag == minLag || cmnd[lag] <= cmnd[lag - 1])) { tau = lag; break }
        if (tau < 0) {
            tau = (minLag..maxLag).minByOrNull { cmnd[it] } ?: return null
            if (cmnd[tau] > 0.35f) return null
        }
        while (tau + 1 <= maxLag && cmnd[tau + 1] < cmnd[tau]) tau++
        val better = if (tau > minLag && tau < maxLag) {
            val a = cmnd[tau - 1]; val b = cmnd[tau]; val c = cmnd[tau + 1]
            val denominator = a - 2f * b + c
            tau + if (kotlin.math.abs(denominator) > 0.0001f) 0.5f * (a - c) / denominator else 0f
        } else tau.toFloat()
        return PitchResult(sampleRate / better, (1f - cmnd[tau]).coerceIn(0f, 1f))
    }
}
