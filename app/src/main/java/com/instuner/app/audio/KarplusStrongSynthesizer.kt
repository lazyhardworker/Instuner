package com.instuner.app.audio

import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import java.util.Random

/** Pure Kotlin plucked-string renderer. It has no Android or audio-device dependencies. */
class KarplusStrongSynthesizer(private val sampleRate: Int = 44100) {
    fun render(midi: Int, a4: Float = 440f, instrument: String = "Guitar"): ShortArray {
        val frequency = a4 * 2.0.pow((midi - 69) / 12.0)
        val durationSeconds = if (instrument.equals("Ukulele", ignoreCase = true)) 2.2 else 2.7
        val count = (sampleRate * durationSeconds).toInt()
        val period = sampleRate / frequency
        val damping = if (instrument.equals("Ukulele", ignoreCase = true)) 0.72 else 0.84
        // The two-tap filter below has a low-frequency group delay equal to its
        // previous-sample coefficient. Subtract it from the fractional delay.
        val delay = max(2.0, period - damping)
        val buffer = DoubleArray(ceil(delay).toInt() + 3)
        val random = Random((midi * 7919L) + instrument.hashCode())
        for (i in buffer.indices) buffer[i] = random.nextDouble() * 2.0 - 1.0
        val output = DoubleArray(count)
        val feedback = exp(ln(0.001) / (sampleRate * durationSeconds))
        var write = 0
        var previous = 0.0
        for (i in output.indices) {
            val readPosition = write - delay
            val wrapped = ((readPosition % buffer.size) + buffer.size) % buffer.size
            val lower = wrapped.toInt()
            val fraction = wrapped - lower
            val delayed = buffer[lower] * (1.0 - fraction) + buffer[(lower + 1) % buffer.size] * fraction
            val filtered = (1.0 - damping) * delayed + damping * previous
            previous = filtered
            buffer[write] = filtered * feedback
            output[i] = filtered
            write = (write + 1) % buffer.size
        }
        var peak = 0.0
        for (sample in output) peak = max(peak, kotlin.math.abs(sample))
        val gain = if (peak == 0.0) 0.0 else 0.86 / peak
        return ShortArray(output.size) { i ->
            val fade = if (i > output.lastIndex - sampleRate / 40) (output.lastIndex - i).toDouble() / (sampleRate / 40.0) else 1.0
            (output[i] * gain * min(1.0, fade).coerceAtLeast(0.0) * Short.MAX_VALUE).toInt().toShort()
        }
    }
}
