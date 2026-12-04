package io.github.dovskyrick.abroll.engine

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

/** Tunables for the "Budgeted Sweep Scheduler". Defaults follow docs/ROADMAP.md §3. */
data class SchedulerConfig(
    val maxConcurrent: Int = 3,
    val hardMaxConcurrent: Int = 4,
    val maxWeight: Float = 4.0f,
    val fourBudgetFraction: Float = 0.05f,
    val targetMeanConcurrency: Float = 1.8f,
    val maxStretch: Float = 2.0f,
    val imageAbsMaxMs: Long = 8000,
    val imageMinMs: Long = 2500,
    val imageMaxMs: Long = 4000,
    val clipMaxMs: Long = 5000,
    val minDurationMs: Long = 1500,
    val fadeInMs: Long = 250,
    val fadeOutMs: Long = 200,
    val staggerMs: Long = 400,
    val exitSnapMs: Long = 400,
    val snapWindowFraction: Float = 0.4f,
    val jitterFraction: Float = 0.15f,
    val safeMargin: Float = 0.04f,
    val zoneGap: Float = 0.015f,
    val itemGap: Float = 0.01f,
    val gridSteps: Int = 13,
    val fitScales: List<Float> = listOf(1f, 0.85f, 0.7f, 0.55f),
)

data class ScheduleStats(
    val meanConcurrency: Float,
    val maxConcurrency: Int,
    val fractionAtFour: Float,
    val fractionAtMostTwo: Float,
)

data class ScheduleResult(
    val placements: List<Placement>,
    val skipped: List<String>,
    val stats: ScheduleStats,
)

/**
 * Turns (video length, audio peaks, B-roll assets, exclusion zone) into a list of timed, positioned
 * B-roll appearances. Pure function of its inputs + seed, so results are reproducible ("Re-roll" =
 * new seed).
 *
 * Steps: even slots → seeded jitter → beat snap → budgeted sweep (count, weight, 4-budget,
 * stagger, spatial) with conflict resolution: shrink → delay to a later beat/exit → trim → skip.
 */
class Scheduler(private val config: SchedulerConfig = SchedulerConfig()) {

    fun schedule(
        durationMs: Long,
        peaks: List<Long>,
        assets: List<Asset>,
        exclusion: NormRect,
        frameAspect: Float,
        seed: Long,
    ): ScheduleResult {
        val c = config
        if (assets.isEmpty() || durationMs < c.minDurationMs) {
            return ScheduleResult(emptyList(), assets.map { it.id }, stats(emptyList(), durationMs))
        }
        val rnd = Random(seed)
        val sortedPeaks = peaks.filter { it in 0..durationMs }.sorted()
        val order = assets.shuffled(rnd)
        val n = order.size
        val slot = durationMs.toDouble() / n

        // 1) Base durations, scaled down so that mean concurrency stays near the target.
        val base = order.map { baseDuration(it, rnd) }
        // Stretch (few assets) or shrink (many) towards the target mean concurrency, within limits:
        // images ≤ imageAbsMaxMs, clips never longer than the clip itself.
        val scale = (c.targetMeanConcurrency * durationMs / base.sum().toDouble()).coerceAtMost(c.maxStretch.toDouble())
        val durations = order.mapIndexed { k, a ->
            val cap = when (a.kind) {
                AssetKind.IMAGE -> c.imageAbsMaxMs
                AssetKind.VIDEO -> a.naturalDurationMs ?: c.clipMaxMs
            }
            (base[k] * scale).toLong().coerceIn(c.minDurationMs, max(c.minDurationMs, cap))
        }

        val placed = ArrayList<Placement>()
        val skipped = ArrayList<String>()
        val budgetAtFour = (c.fourBudgetFraction * durationMs).toLong()

        for (i in 0 until n) {
            val asset = order[i]
            val d0 = min(durations[i], durationMs)
            // 2) Even distribution: centre the element in its slot, plus seeded jitter.
            val jitter = (rnd.nextDouble() * 2 - 1) * c.jitterFraction * slot
            val ideal = ((i + 0.5) * slot - d0 / 2.0 + jitter).toLong()
                .coerceIn(0, max(0, durationMs - c.minDurationMs))
            // 3) Beat snap.
            val t0 = snapToPeak(ideal, sortedPeaks, (c.snapWindowFraction * slot).toLong())
                .coerceIn(0, max(0, durationMs - c.minDurationMs))
            val preferred = preferredSize(asset, rnd)

            val p = resolve(asset, t0, d0, preferred, slot, durationMs, sortedPeaks, placed, exclusion, frameAspect, budgetAtFour, rnd)
            if (p != null) placed.add(p) else skipped.add(asset.id)
        }
        placed.sortBy { it.startMs }
        return ScheduleResult(placed, skipped, stats(placed, durationMs))
    }

    private fun resolve(
        asset: Asset, t0: Long, d0: Long, preferred: SizeClass, slot: Double, total: Long,
        peaks: List<Long>, placed: List<Placement>, zone: NormRect, frameAspect: Float,
        budgetAtFour: Long, rnd: Random,
    ): Placement? {
        val c = config
        // Candidate starts: the snapped start, then later beats / exits of active elements (delay).
        val maxDelay = (slot * 1.5).toLong().coerceAtLeast(c.minDurationMs)
        val starts = sortedSetOf(t0)
        peaks.filter { it > t0 && it <= t0 + maxDelay }.forEach { starts.add(it) }
        placed.filter { it.endMs in (t0 + 1)..(t0 + maxDelay) }.forEach { starts.add(snapForward(it.endMs, peaks, c.exitSnapMs)) }
        val durs = listOf(d0, (d0 * 0.75).toLong(), c.minDurationMs).map { max(c.minDurationMs, it) }.distinct()

        for (t in starts) {
            if (t + c.minDurationMs > total) continue
            if (placed.any { abs(it.startMs - t) < c.staggerMs }) continue
            var size: SizeClass? = preferred
            while (size != null) {                                  // shrink
                for (d in durs) {                                   // trim
                    val end = min(total, snapForward(t + d, peaks, c.exitSnapMs))
                    if (end - t < c.minDurationMs) continue
                    if (!fitsBudget(t, end, size, placed, budgetAtFour)) continue
                    val rect = findRect(asset, size, t, end, placed, zone, frameAspect, rnd) ?: continue
                    return Placement(asset.id, t, end, rect, size, c.fadeInMs, c.fadeOutMs)
                }
                size = size.smaller()
            }
        }
        return null
    }

    /** Sweep over the interval [s, e): check count, weight and the time-at-four budget. */
    private fun fitsBudget(s: Long, e: Long, size: SizeClass, placed: List<Placement>, budgetAtFour: Long): Boolean {
        val c = config
        val overlapping = placed.filter { it.overlaps(s, e) }
        if (overlapping.isEmpty()) return true
        val cuts = sortedSetOf(s, e)
        overlapping.forEach { cuts.add(it.startMs.coerceIn(s, e)); cuts.add(it.endMs.coerceIn(s, e)) }
        val pts = cuts.toList()
        var newFourTime = 0L
        for (k in 0 until pts.size - 1) {
            val a = pts[k]; val b = pts[k + 1]
            if (b <= a) continue
            val active = overlapping.filter { it.startMs < b && a < it.endMs }
            val count = active.size + 1
            val weight = active.sumOf { it.size.weight.toDouble() } + size.weight
            when {
                count <= c.maxConcurrent -> if (weight > c.maxWeight + 1e-6) return false
                count <= c.hardMaxConcurrent -> {
                    if (size != SizeClass.S || active.any { it.size != SizeClass.S }) return false
                    newFourTime += b - a
                }
                else -> return false
            }
        }
        if (newFourTime == 0L) return true
        return timeAtFour(placed) + newFourTime <= budgetAtFour
    }

    /**
     * Find a rectangle outside the exclusion zone that does not touch any time-overlapping element.
     * The rectangle's shape may differ from the asset's (up to 2×): the renderer centre-crops to fill it.
     */
    private fun findRect(
        asset: Asset, size: SizeClass, s: Long, e: Long, placed: List<Placement>,
        zone: NormRect, frameAspect: Float, rnd: Random,
    ): NormRect? {
        // Prefer the natural shape; then mild centre-crop; then smaller; strong crop only as a last resort.
        val r = asset.aspect
        for ((i, k) in config.fitScales.withIndex()) {
            val aspects = if (i == config.fitScales.lastIndex) listOf(r, r * 0.7f, r / 0.7f, r * 0.5f, r / 0.5f) else listOf(r, r * 0.7f, r / 0.7f)
            for (a in aspects) findRectAt(a, size, k, s, e, placed, zone, frameAspect, rnd)?.let { return it }
        }
        return null
    }

    private fun findRectAt(
        aspect: Float, size: SizeClass, scale: Float, s: Long, e: Long, placed: List<Placement>,
        zone: NormRect, frameAspect: Float, rnd: Random,
    ): NormRect? {
        val c = config
        val (bw, bh) = boxSize(aspect, size, frameAspect)
        val w = bw * scale; val h = bh * scale
        val minX = c.safeMargin; val maxX = 1f - c.safeMargin - w
        val minY = c.safeMargin; val maxY = 1f - c.safeMargin - h
        if (maxX < minX || maxY < minY) return null
        val others = placed.filter { it.overlaps(s, e) }.map { it.rect }
        var best: NormRect? = null
        var bestScore = Double.NEGATIVE_INFINITY
        val steps = c.gridSteps
        for (ix in 0 until steps) for (iy in 0 until steps) {
            val x = minX + (maxX - minX) * ix / (steps - 1)
            val y = minY + (maxY - minY) * iy / (steps - 1)
            val r = NormRect(x, y, x + w, y + h)
            if (r.intersects(zone, c.zoneGap)) continue
            if (others.any { r.intersects(it, c.itemGap) }) continue
            // Prefer being far from active elements (and, a little, from the subject) + variety.
            val dOthers = others.minOfOrNull { dist(r, it) } ?: 1.0
            val score = dOthers + 0.25 * dist(r, zone) + rnd.nextDouble() * 0.15
            if (score > bestScore) { bestScore = score; best = r }
        }
        return best
    }

    private fun boxSize(assetAspect: Float, size: SizeClass, frameAspect: Float): Pair<Float, Float> {
        // Pixel area a·W·H with pixel aspect r: h_px = sqrt(a·W·H / r) → normalized h = sqrt(a·F / r).
        val r = assetAspect.coerceIn(0.2f, 5f)
        val f = frameAspect.coerceIn(0.2f, 5f)
        var h = sqrt(size.areaFraction * f / r)
        var w = size.areaFraction / h
        val maxSide = 1f - 2 * config.safeMargin
        val k = min(1f, min(maxSide / w, maxSide / h))
        w *= k; h *= k
        return w to h
    }

    private fun dist(a: NormRect, b: NormRect) =
        hypot((a.centerX - b.centerX).toDouble(), (a.centerY - b.centerY).toDouble())

    private fun baseDuration(a: Asset, rnd: Random): Long = when (a.kind) {
        AssetKind.IMAGE -> config.imageMinMs + (rnd.nextDouble() * (config.imageMaxMs - config.imageMinMs)).toLong()
        AssetKind.VIDEO -> min(a.naturalDurationMs ?: config.clipMaxMs, config.clipMaxMs)
    }

    private fun preferredSize(a: Asset, rnd: Random): SizeClass {
        val x = rnd.nextDouble()
        return when (a.kind) {
            AssetKind.IMAGE -> if (x < 0.35) SizeClass.S else if (x < 0.8) SizeClass.M else SizeClass.L
            AssetKind.VIDEO -> if (x < 0.15) SizeClass.S else if (x < 0.65) SizeClass.M else SizeClass.L
        }
    }

    companion object {
        /** Nearest peak to [t] within ±[window], or [t] if none. */
        fun snapToPeak(t: Long, peaks: List<Long>, window: Long): Long {
            if (peaks.isEmpty()) return t
            var idx = peaks.binarySearch(t)
            if (idx >= 0) return t
            idx = -idx - 1
            val cands = listOfNotNull(peaks.getOrNull(idx - 1), peaks.getOrNull(idx))
            val best = cands.minByOrNull { abs(it - t) } ?: return t
            return if (abs(best - t) <= window) best else t
        }

        /** First peak in [t, t + window], or [t]. */
        fun snapForward(t: Long, peaks: List<Long>, window: Long): Long {
            var idx = peaks.binarySearch(t)
            if (idx >= 0) return t
            idx = -idx - 1
            val p = peaks.getOrNull(idx) ?: return t
            return if (p - t <= window) p else t
        }

        fun timeAtFour(placed: List<Placement>): Long =
            concurrencyProfile(placed).filter { it.count >= 4 }.sumOf { it.endMs - it.startMs }

        fun stats(placed: List<Placement>, durationMs: Long): ScheduleStats {
            if (durationMs <= 0) return ScheduleStats(0f, 0, 0f, 1f)
            val prof = concurrencyProfile(placed)
            val covered = prof.sumOf { (it.endMs - it.startMs) * it.count }
            val atFour = prof.filter { it.count >= 4 }.sumOf { it.endMs - it.startMs }
            val overTwo = prof.filter { it.count > 2 }.sumOf { it.endMs - it.startMs }
            return ScheduleStats(
                meanConcurrency = covered.toFloat() / durationMs,
                maxConcurrency = prof.maxOfOrNull { it.count } ?: 0,
                fractionAtFour = atFour.toFloat() / durationMs,
                fractionAtMostTwo = 1f - overTwo.toFloat() / durationMs,
            )
        }

        /** Piecewise-constant concurrency: segments where the number of visible elements is constant (>0). */
        fun concurrencyProfile(placed: List<Placement>): List<Segment> {
            val events = ArrayList<Pair<Long, Int>>()
            placed.forEach { events.add(it.startMs to 1); events.add(it.endMs to -1) }
            events.sortWith(compareBy({ it.first }, { it.second }))
            val out = ArrayList<Segment>()
            var count = 0
            var prev = 0L
            for ((t, delta) in events) {
                if (t > prev && count > 0) out.add(Segment(prev, t, count))
                count += delta
                prev = t
            }
            return out
        }
    }

    data class Segment(val startMs: Long, val endMs: Long, val count: Int)
}
