package com.instuner.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.pow

class KarplusStrongSynthesizerTest {
    private fun estimateFrequency(samples: ShortArray, sampleRate: Int): Float {
        val start = sampleRate / 20
        val end = samples.size / 3
        var bestLag = 0
        var best = Double.NEGATIVE_INFINITY
        for (lag in sampleRate / 500..sampleRate / 50) {
            var correlation = 0.0
            for (i in start until end) correlation += samples[i].toDouble() * samples[i + lag].toDouble()
            if (correlation > best) { best = correlation; bestLag = lag }
        }
        var refinedLag = bestLag.toDouble()
        if (bestLag > sampleRate / 500 && bestLag < sampleRate / 50) {
            fun correlation(lag: Int): Double {
                var value = 0.0
                for (i in start until end) value += samples[i].toDouble() * samples[i + lag].toDouble()
                return value
            }
            val left = correlation(bestLag - 1); val center = correlation(bestLag); val right = correlation(bestLag + 1)
            val denominator = left - 2.0 * center + right
            if (abs(denominator) > 1e-9) refinedLag += 0.5 * (left - right) / denominator
        }
        return sampleRate / refinedLag.toFloat()
    }

    @Test fun endpoints_are_within_two_cents() {
        val synth = KarplusStrongSynthesizer()
        for (midi in listOf(36, 48, 60, 69, 71)) {
            val expected = 440.0 * 2.0.pow((midi - 69) / 12.0)
            val actual = estimateFrequency(synth.render(midi), 44100)
            val cents = 1200.0 * kotlin.math.ln(actual / expected) / kotlin.math.ln(2.0)
            assertTrue("MIDI $midi: $actual Hz, $cents cents", abs(cents) < 2.0)
        }
    }

    @Test fun ukulele_is_shorter_and_output_is_normalized() {
        val synth = KarplusStrongSynthesizer()
        val guitar = synth.render(60, 440f, "Guitar")
        val ukulele = synth.render(60, 440f, "Ukulele")
        assertTrue(ukulele.size < guitar.size)
        assertTrue(guitar.maxOf { abs(it.toInt()) } in 20_000..28_200)
        assertEquals(0, guitar.last().toInt())
    }
}
