package com.instuner.app.detection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import java.util.Random

class PitchMathTest {
    @Test fun a4_roundTrips() { assertEquals(440f, PitchMath.midiToFrequency(69), .01f); assertEquals(69, PitchMath.nearestMidi(440f)) }
    @Test fun detector_handles_harmonics_and_noise() {
        val rate = 48000; val hz = 110f; val data = FloatArray(8192) { i ->
            val noise = Random(42L + i).nextGaussian() * 0.04
            (0.5 * sin(2 * PI * hz * i / rate) + 0.18 * sin(4 * PI * hz * i / rate) + noise).toFloat()
        }
        val result = YinDetector(rate).detect(data)!!
        assertTrue(result.frequency in 109.8f..110.2f)
        assertTrue(result.confidence > .7f)
    }
    @Test fun median_smoothing_rejects_one_jitter_sample() {
        val smoother = MedianSmoother(5)
        listOf(110f, 110.2f, 109.9f, 220f, 110.1f).forEach { smoother.add(PitchResult(it, .9f)) }
        assertEquals(110.1f, smoother.add(PitchResult(110f, .9f))!!.frequency, .2f)
    }
}
