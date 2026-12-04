package io.github.dovskyrick.abroll.engine

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class SchedulerTest {
    private val zone = NormRect.DEFAULT_SUBJECT
    private val scheduler = Scheduler()

    private fun assets(n: Int, rnd: Random) = List(n) {
        if (rnd.nextDouble() < 0.7) Asset("img$it", AssetKind.IMAGE, aspect = listOf(0.75f, 1f, 1.5f, 1.78f).random(rnd))
        else Asset("vid$it", AssetKind.VIDEO, aspect = listOf(0.56f, 1.78f).random(rnd), naturalDurationMs = 2000L + rnd.nextLong(8000))
    }

    private fun peaks(durationMs: Long, rnd: Random): List<Long> {
        val out = ArrayList<Long>(); var t = 200L
        while (t < durationMs) { out.add(t); t += 300 + rnd.nextLong(700) }
        return out
    }

    private fun checkInvariants(r: ScheduleResult, durationMs: Long, z: NormRect) {
        val cfg = SchedulerConfig()
        for (p in r.placements) {
            assertTrue(p.startMs >= 0 && p.endMs <= durationMs && p.endMs > p.startMs, "bounds $p")
            assertTrue(p.durationMs >= cfg.minDurationMs, "every element stays long enough to read: $p")
            assertTrue(p.rect.left >= 0f && p.rect.top >= 0f && p.rect.right <= 1.0001f && p.rect.bottom <= 1.0001f, "inside frame $p")
            assertTrue(!p.rect.intersects(z), "outside exclusion zone $p")
        }
        for ((i, a) in r.placements.withIndex()) for (b in r.placements.drop(i + 1)) {
            if (a.overlaps(b.startMs, b.endMs)) assertTrue(!a.rect.intersects(b.rect), "no overlap on screen: $a / $b")
            assertTrue(kotlin.math.abs(a.startMs - b.startMs) >= cfg.staggerMs, "staggered entrances")
        }
        for (seg in Scheduler.concurrencyProfile(r.placements)) {
            assertTrue(seg.count <= 4, "never more than 4")
            if (seg.count == 4) {
                val active = r.placements.filter { it.overlaps(seg.startMs, seg.endMs) }
                assertTrue(active.all { it.size == SizeClass.S }, "4 at once only when all are small")
            }
            if (seg.count <= 3) {
                val w = r.placements.filter { it.overlaps(seg.startMs, seg.endMs) }.sumOf { it.size.weight.toDouble() }
                assertTrue(w <= cfg.maxWeight + 1e-6, "weight budget")
            }
        }
        assertTrue(r.stats.fractionAtFour <= 0.05f + 1e-4, "≤5% of time at 4: ${r.stats}")
    }

    @Test
    fun invariantsHoldAcrossManyRandomProjects() {
        val rnd = Random(1)
        var worstSkip = 0f
        var reasonable = 0; var reasonableSkips = 0f
        repeat(300) {
            val duration = 10_000L + rnd.nextLong(170_000)
            val n = 1 + rnd.nextInt(40)
            val z = NormRect(0.2f + rnd.nextFloat() * 0.2f, 0.05f + rnd.nextFloat() * 0.2f, 0.6f + rnd.nextFloat() * 0.2f, 0.8f + rnd.nextFloat() * 0.2f)
            val aspect = if (rnd.nextBoolean()) 16f / 9f else 9f / 16f
            val r = scheduler.schedule(duration, peaks(duration, rnd), assets(n, rnd), z, aspect, rnd.nextLong())
            checkInvariants(r, duration, z)
            assertEquals(n, r.placements.size + r.skipped.size)
            worstSkip = maxOf(worstSkip, r.skipped.size.toFloat() / n)
            if (n * 3000L <= duration) { reasonable++; reasonableSkips += r.skipped.size.toFloat() / n }
            if (it == 299) println("worst skip ratio: $worstSkip; mean skip in reasonable projects: ${reasonableSkips / reasonable} over $reasonable")
        }
    }

    @Test
    fun reasonableProjectsRarelySkip() {
        // "Reasonable" = at least 3 s of video per asset. Then almost everything must be placed.
        val rnd = Random(21)
        var total = 0; var skipped = 0
        repeat(200) {
            val duration = 20_000L + rnd.nextLong(160_000)
            val n = 1 + rnd.nextInt((duration / 3000).toInt())
            val z = NormRect(0.25f + rnd.nextFloat() * 0.1f, 0.1f + rnd.nextFloat() * 0.1f, 0.65f + rnd.nextFloat() * 0.1f, 0.9f + rnd.nextFloat() * 0.1f)
            val aspect = if (rnd.nextBoolean()) 16f / 9f else 9f / 16f
            val r = scheduler.schedule(duration, peaks(duration, rnd), assets(n, rnd), z, aspect, rnd.nextLong())
            total += n; skipped += r.skipped.size
        }
        println("reasonable projects: skipped $skipped of $total")
        assertTrue(skipped <= total * 0.05, "skipped $skipped of $total")
    }

    @Test
    fun typicalProjectIsCalmAndPlacesEverything() {
        val rnd = Random(7)
        val duration = 60_000L
        val r = scheduler.schedule(duration, peaks(duration, rnd), assets(12, rnd), zone, 16f / 9f, 42)
        println("typical 60s/12 assets: ${r.stats}")
        r.placements.forEach { println("  ${it.assetId} ${it.startMs}-${it.endMs} ${it.size} ${it.rect}") }
        assertTrue(r.skipped.isEmpty(), "skipped ${r.skipped}")
        assertTrue(r.stats.maxConcurrency <= 3, "${r.stats}")
        assertTrue(r.stats.fractionAtMostTwo >= 0.8f, "mostly 1–2 on screen: ${r.stats}")
    }

    @Test
    fun entrancesLandOnBeats() {
        val rnd = Random(3)
        val duration = 45_000L
        val pk = peaks(duration, rnd)
        val r = scheduler.schedule(duration, pk, assets(10, rnd), zone, 16f / 9f, 5)
        val onBeat = r.placements.count { it.startMs in pk }
        assertTrue(onBeat >= r.placements.size * 0.9, "on beat $onBeat / ${r.placements.size}")
    }

    @Test
    fun distributionIsEven() {
        val rnd = Random(11)
        val duration = 120_000L
        val r = scheduler.schedule(duration, peaks(duration, rnd), assets(12, rnd), zone, 16f / 9f, 9)
        // Every quarter of the video gets some B-roll.
        for (q in 0 until 4) {
            val s = q * duration / 4; val e = s + duration / 4
            assertTrue(r.placements.any { it.overlaps(s, e) }, "quarter $q empty")
        }
    }

    @Test
    fun deterministicPerSeedAndRerollChangesResult() {
        val rnd = Random(5)
        val a = assets(8, rnd); val pk = peaks(30_000, rnd)
        val r1 = scheduler.schedule(30_000, pk, a, zone, 16f / 9f, 1)
        val r2 = scheduler.schedule(30_000, pk, a, zone, 16f / 9f, 1)
        val r3 = scheduler.schedule(30_000, pk, a, zone, 16f / 9f, 2)
        assertEquals(r1, r2)
        assertNotEquals(r1.placements, r3.placements)
    }

    @Test
    fun worksWithoutPeaks() {
        val rnd = Random(2)
        val r = scheduler.schedule(20_000, emptyList(), assets(5, rnd), zone, 16f / 9f, 3)
        checkInvariants(r, 20_000, zone)
        assertEquals(5, r.placements.size)
    }

    @Test
    fun snapHelpers() {
        val pk = listOf(1000L, 2000L, 3000L)
        assertEquals(2000L, Scheduler.snapToPeak(2300, pk, 500))
        assertEquals(2600L, Scheduler.snapToPeak(2600, pk, 300))
        assertEquals(3000L, Scheduler.snapForward(2700, pk, 400))
        assertEquals(2500L, Scheduler.snapForward(2500, pk, 400))
    }
}
