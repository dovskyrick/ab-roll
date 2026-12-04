package io.github.dovskyrick.abroll.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertTrue

class PeakDetectorTest {
    private val sr = 44_100

    /** Background hum + speech-like noise with percussive hits at [hitsMs]. */
    private fun synth(durationMs: Long, hitsMs: List<Long>, rnd: Random): FloatArray {
        val n = (durationMs * sr / 1000).toInt()
        val x = FloatArray(n) { (0.02 * sin(2 * PI * 120 * it / sr) + 0.01 * (rnd.nextDouble() * 2 - 1)).toFloat() }
        for (h in hitsMs) {
            val s0 = (h * sr / 1000).toInt()
            for (k in 0 until (0.12 * sr).toInt()) {
                val i = s0 + k; if (i >= n) break
                x[i] += (0.7 * exp(-k / (0.025 * sr)) * (rnd.nextDouble() * 2 - 1)).toFloat()
            }
        }
        return x
    }

    @Test
    fun findsPercussiveHits() {
        val rnd = Random(4)
        val hits = ArrayList<Long>(); var t = 500L
        while (t < 20_000) { hits.add(t); t += 400 + rnd.nextLong(600) }
        val audio = synth(20_000, hits, rnd)
        val det = PeakDetector(sr)
        // Feed in odd-sized chunks, as a decoder would.
        var i = 0
        while (i < audio.size) { val c = minOf(3001, audio.size - i); det.feed(audio.copyOfRange(i, i + c)); i += c }
        val found = det.finish()
        val tol = 40L
        val hit = hits.count { h -> found.any { abs(it - h) <= tol } }
        val falsePos = found.count { f -> hits.none { abs(it - f) <= tol } }
        println("hits=${hits.size} found=${found.size} matched=$hit falsePos=$falsePos")
        assertTrue(hit >= hits.size * 0.9, "recall $hit/${hits.size}")
        assertTrue(falsePos <= hits.size * 0.1, "false positives $falsePos")
    }

    @Test
    fun silenceHasNoPeaks() {
        val det = PeakDetector(sr)
        det.feed(FloatArray(sr * 5))
        assertTrue(det.finish().isEmpty())
    }

    @Test
    fun respectsMinimumGap() {
        val rnd = Random(9)
        val hits = (0 until 100).map { 300L + it * 100 } // 10 hits per second
        val det = PeakDetector(sr)
        det.feed(synth(10_500, hits, rnd))
        val found = det.finish()
        assertTrue(found.zipWithNext().all { (a, b) -> b - a >= 240 }, "gaps $found")
    }
}
