package io.github.dovskyrick.abroll.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Streaming audio onset / peak detector.
 *
 * Feed mono PCM samples in [-1, 1] with [feed] (any chunk size), then call [finish] to get the
 * beat / volume-spike timestamps in milliseconds. Memory use is tiny: only the onset envelope
 * (about 86 floats per second of audio) is kept, never the raw audio.
 *
 * Onset strength = log-compressed spectral flux + rectified RMS-energy rise, both normalized.
 * Peaks = local maxima above an adaptive (moving-average) threshold with a minimum spacing.
 */
class PeakDetector(
    private val sampleRate: Int,
    private val frameSize: Int = 1024,
    private val hopSize: Int = 512,
    private val minGapMs: Long = 250,
    private val thresholdWindowMs: Long = 500,
    private val delta: Float = 0.08f,
    private val floor: Float = 0.12f,
) {
    private val fft = Fft(frameSize)
    private val window = FloatArray(frameSize) { (0.5 - 0.5 * cos(2 * PI * it / frameSize)).toFloat() }
    private val ring = FloatArray(frameSize)
    private var filled = 0
    private var sinceHop = 0
    private val re = FloatArray(frameSize)
    private val im = FloatArray(frameSize)
    private var prevMag = FloatArray(frameSize / 2 + 1)
    private var curMag = FloatArray(frameSize / 2 + 1)
    private var prevRms = 0f
    private var frames = 0

    private val flux = FloatList()
    private val energyRise = FloatList()

    fun feed(samples: FloatArray, count: Int = samples.size) {
        for (i in 0 until count) {
            // Shift-free ring: keep the newest frameSize samples, ring[filled % frameSize].
            ring[filled % frameSize] = samples[i]
            filled++
            sinceHop++
            if (filled >= frameSize && sinceHop >= hopSize) {
                sinceHop = 0
                analyzeFrame()
            }
        }
    }

    private fun analyzeFrame() {
        val start = filled % frameSize // oldest sample position
        var sumSq = 0f
        for (k in 0 until frameSize) {
            val s = ring[(start + k) % frameSize]
            sumSq += s * s
            re[k] = s * window[k]
            im[k] = 0f
        }
        fft.transform(re, im)
        var f = 0f
        for (k in 0..frameSize / 2) {
            val m = ln(1f + 100f * sqrt(re[k] * re[k] + im[k] * im[k]))
            curMag[k] = m
            if (frames > 0) f += max(0f, m - prevMag[k])
        }
        val rms = sqrt(sumSq / frameSize)
        flux.add(f)
        energyRise.add(if (frames > 0) max(0f, rms - prevRms) else 0f)
        prevRms = rms
        val t = prevMag; prevMag = curMag; curMag = t
        frames++
    }

    /** Onset envelope (normalized 0..1), one value per hop. Useful for drawing a debug waveform. */
    fun envelope(): FloatArray {
        val n = flux.size
        val a = normalize(flux.toArray())
        val b = normalize(energyRise.toArray())
        return FloatArray(n) { (0.7f * a[it] + 0.3f * b[it]) }
    }

    /** Returns peak timestamps in milliseconds, ascending. */
    fun finish(): List<Long> {
        val env = envelope()
        val n = env.size
        if (n < 3) return emptyList()
        val hopMs = hopSize * 1000.0 / sampleRate
        val offsetMs = frameSize / 2 * 1000.0 / sampleRate // a frame "happens" around its centre
        val halfWin = max(1, (thresholdWindowMs / hopMs / 2).toInt())
        val localRadius = max(1, (50 / hopMs).toInt())
        val minGapFrames = max(1, (minGapMs / hopMs).toInt())

        // Prefix sums for O(1) moving average.
        val prefix = DoubleArray(n + 1)
        for (i in 0 until n) prefix[i + 1] = prefix[i] + env[i]

        val peaks = ArrayList<Long>()
        var last = -minGapFrames
        for (i in 1 until n - 1) {
            val v = env[i]
            if (v < floor) continue
            var isMax = true
            for (k in max(0, i - localRadius)..minOf(n - 1, i + localRadius)) {
                if (env[k] > v || (env[k] == v && k < i)) { isMax = false; break }
            }
            if (!isMax) continue
            val lo = max(0, i - halfWin); val hi = minOf(n, i + halfWin + 1)
            val mean = (prefix[hi] - prefix[lo]) / (hi - lo)
            if (v < mean + delta) continue
            if (i - last < minGapFrames) continue
            last = i
            peaks.add(((i - 1) * hopMs + offsetMs).toLong().coerceAtLeast(0))
        }
        return peaks
    }

    private fun normalize(x: FloatArray): FloatArray {
        if (x.isEmpty()) return x
        // Robust max: 99th percentile, so one huge spike does not flatten everything else.
        val sorted = x.sortedArray()
        val ref = sorted[((sorted.size - 1) * 0.99).toInt()].takeIf { it > 1e-9f } ?: sorted.last()
        if (ref <= 1e-9f) return FloatArray(x.size)
        return FloatArray(x.size) { (x[it] / ref).coerceAtMost(1f) }
    }
}

/** Growable float list without boxing. */
internal class FloatList {
    private var data = FloatArray(1024)
    var size = 0; private set
    fun add(v: Float) {
        if (size == data.size) data = data.copyOf(size * 2)
        data[size++] = v
    }
    fun toArray(): FloatArray = data.copyOf(size)
}
