package com.macrophage.barspeed.dsp

import com.macrophage.barspeed.model.StartPhase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * [ExplosivePeakMeter] on drawn drive-frame frames, 100 Hz, arrival stamp
 * equal to the clock in ms. A pull is 0.2 s at a constant drive acceleration
 * from rest, so its peak velocity is `a * 0.2` and its peak power
 * `m * (g + a) * a * 0.2`, both at the drive's last frame.
 */
class ExplosivePeakMeterTest {
    private val direction = LiftDirection(startsWith = StartPhase.CONCENTRIC)

    /** Unit [unit]'s frames: rest to 1.0 s, a 0.2-s drive at [accel], flight at -g to [untilS]. */
    private fun ExplosivePeakMeter.pull(unit: Int, accel: Double, fromS: Double = 0.0, untilS: Double = 1.5) {
        var n = Math.round(fromS * 100).toInt()
        while (n < Math.round(untilS * 100)) {
            val t = n / 100.0
            val a = when {
                t < fromS + 1.0 - 1e-9 -> 0.0
                t < fromS + 1.2 - 1e-9 -> accel
                else -> -G
            }
            feedFrame(unit, n * 10L, t, a)
            n++
        }
    }

    private fun assertNear(expected: Double, actual: Double?, what: String) {
        val value = assertNotNull(actual, "$what is null")
        assertEquals(expected, value, 1e-6 * maxOf(1.0, expected), what)
    }

    @Test
    fun `two units give the mean and half their difference as a percent of it`() {
        val meter = ExplosivePeakMeter(direction, massKg = 50.0)
        meter.pull(0, accel = 10.0)
        meter.pull(1, accel = 11.0)
        meter.onCall(1, atMs = 1_300L)
        val rep = assertNotNull(meter.figures.single())
        assertNear(2.1, rep.velocityMps, "mean peak velocity")
        assertNear(0.1 / 2.1 * 100.0, rep.velocitySpreadPct, "velocity spread")
        val p0 = 50.0 * (G + 10.0) * 2.0
        val p1 = 50.0 * (G + 11.0) * 2.2
        assertNear((p0 + p1) / 2.0, rep.powerW, "mean peak power")
        assertNear((p1 - p0) / 2.0 / ((p0 + p1) / 2.0) * 100.0, rep.powerSpreadPct, "power spread")
        assertEquals(2, rep.units)
    }

    @Test
    fun `one unit gives its own figure and no spread`() {
        val meter = ExplosivePeakMeter(direction, massKg = 50.0)
        meter.pull(0, accel = 10.0)
        meter.onCall(1, atMs = 1_300L)
        val rep = assertNotNull(meter.figures.single())
        assertNear(2.0, rep.velocityMps, "peak velocity")
        assertNull(rep.velocitySpreadPct, "a spread with nothing to compare")
        assertNull(rep.powerSpreadPct, "a power spread with nothing to compare")
        assertEquals(1, rep.units)
    }

    @Test
    fun `no bar mass gives velocity and no power`() {
        val meter = ExplosivePeakMeter(direction, massKg = null)
        meter.pull(0, accel = 10.0)
        meter.pull(1, accel = 10.0)
        meter.onCall(1, atMs = 1_300L)
        val rep = assertNotNull(meter.figures.single())
        assertNear(2.0, rep.velocityMps, "peak velocity")
        assertNull(rep.powerW, "power without a mass")
    }

    /** The catch after the call is a positive run too, and is not the rep's. */
    @Test
    fun `a run ending after the call's slack is not the rep's`() {
        val meter = ExplosivePeakMeter(direction, massKg = 50.0)
        meter.pull(0, accel = 10.0, untilS = 1.6)
        var n = 160
        while (n < 200) {
            meter.feedFrame(0, n * 10L, n / 100.0, 8.0)
            n++
        }
        meter.feedFrame(0, 2_000L, 2.0, -1.0)
        meter.onCall(1, atMs = 1_300L)
        assertNear(2.0, meter.figures.single()?.velocityMps, "the pull's peak, not the catch's")
    }

    /** Frames of unit 0 from [fromS], each segment a duration and an acceleration, 10 ms apart. */
    private fun ExplosivePeakMeter.draw(vararg segments: Pair<Double, Double>, fromS: Double = 0.0) {
        var n = Math.round(fromS * 100).toInt()
        for ((durationS, accel) in segments) {
            repeat(Math.round(durationS * 100).toInt()) {
                feedFrame(0, n * 10L, n / 100.0, accel)
                n++
            }
        }
    }

    /**
     * A clean's double pull: the first pull, a short dip at the transition,
     * the second pull, then the flight. The dip closes the first run, so the
     * figure is the second pull's gain alone, 2.4, where the bar's peak was
     * about 4.1 -- the under-statement the class KDoc names, pinned so a
     * change to it is a decision and not an accident.
     */
    @Test
    fun `a dip between the first and second pull shows the faster pull's gain alone`() {
        val meter = ExplosivePeakMeter(direction, massKg = 50.0)
        meter.draw(1.0 to 0.0, 0.3 to 6.0, 0.05 to -2.0, 0.2 to 12.0, 0.3 to -G)
        meter.onCall(1, atMs = 1_700L)
        assertNear(2.4, meter.figures.single()?.velocityMps, "the second pull's gain")
    }

    /** A `+1 REP` tap is a rep with no figure, and the average is over the reps that have one. */
    @Test
    fun `the average is over the reps with a figure`() {
        val meter = ExplosivePeakMeter(direction, massKg = 50.0)
        meter.pull(0, accel = 10.0)
        meter.onCall(1, atMs = 1_300L)
        meter.onCorrection()
        meter.pull(0, accel = 5.0, fromS = 2.0, untilS = 3.5)
        meter.onCall(2, atMs = 3_300L)
        val figures = meter.figures
        assertEquals(3, figures.size, "one entry per rep")
        assertNull(figures[1], "the tapped rep")
        assertNear(1.0, figures[2]?.velocityMps, "the second pull")
        assertNear(1.5, meter.average?.velocityMps, "average peak velocity")
        val p = (50.0 * (G + 10.0) * 2.0 + 50.0 * (G + 5.0) * 1.0) / 2.0
        assertNear(p, meter.average?.powerW, "average peak power")
    }

    @Test
    fun `a rebuild drops the sensor's bars and keeps the taps`() {
        val meter = ExplosivePeakMeter(direction, massKg = 50.0)
        meter.pull(0, accel = 10.0)
        meter.onCall(1, atMs = 1_300L)
        meter.onCorrection()
        meter.onRebuild()
        assertEquals(listOf<ExplosivePeak?>(null), meter.figures, "the tap's empty bar only")
        assertNull(meter.average, "no figure left to average")
        meter.pull(0, accel = 5.0, fromS = 2.0, untilS = 3.5)
        meter.onCall(1, atMs = 3_300L)
        assertEquals(2, meter.figures.size, "the rebuilt counter's first call is a new bar after the tap")
        assertNear(1.0, meter.figures[1]?.velocityMps, "the pull after the rebuild")
    }

    /** A run an earlier rep took is not taken again, though it is faster and inside the lookback. */
    @Test
    fun `a second call close behind the first gets its own run`() {
        val meter = ExplosivePeakMeter(direction, massKg = 50.0)
        meter.pull(0, accel = 10.0, untilS = 1.3)
        meter.onCall(1, atMs = 1_300L)
        meter.pull(0, accel = 5.0, fromS = 1.3, untilS = 2.8)
        meter.onCall(2, atMs = 2_600L)
        assertNear(2.0, meter.figures[0]?.velocityMps, "the first pull")
        assertNear(1.0, meter.figures[1]?.velocityMps, "the second pull, not the first again")
    }

    @Test
    fun `a run that ended more than the lookback before the call is not the rep's`() {
        val meter = ExplosivePeakMeter(direction, massKg = 50.0)
        meter.pull(0, accel = 10.0)
        meter.pull(0, accel = 5.0, fromS = 1.5, untilS = 3.0)
        meter.onCall(1, atMs = 2_800L)
        assertNear(1.0, meter.figures.single()?.velocityMps, "the pull 0.1 s before the call, not the one 1.6 s before")
    }

    /** The other unit's run counts when it closes up to [ExplosivePeakMeter.SLACK_MS] after the call. */
    @Test
    fun `the other unit's run is the rep's within the slack after the call and not past it`() {
        fun unitsWithOtherFrom(fromS: Double): Int {
            val meter = ExplosivePeakMeter(direction, massKg = 50.0)
            meter.pull(0, accel = 10.0)
            meter.pull(1, accel = 10.0, fromS = fromS)
            meter.onCall(1, atMs = 1_200L)
            return assertNotNull(meter.figures.single()).units
        }
        assertEquals(2, unitsWithOtherFrom(0.1), "closed 100 ms after the call")
        assertEquals(1, unitsWithOtherFrom(0.2), "closed 200 ms after the call")
    }

    /** [ExplosivePeakMeter.feed]'s answer is what tells the screen a figure may have filled in. */
    @Test
    fun `feed says a figure may have changed only when a kept run closes while reps exist`() {
        val meter = ExplosivePeakMeter(direction, massKg = 50.0)
        fun frames(fromN: Int, vararg segments: Pair<Int, Double>): List<Boolean> {
            var n = fromN
            return segments.flatMap { (count, accel) ->
                List(count) { meter.feedFrame(0, n * 10L, n / 100.0, accel).also { n++ } }
            }
        }
        assertEquals(false, frames(0, 100 to 0.0, 20 to 10.0, 10 to -G).any { it }, "no rep yet")
        meter.onCall(1, atMs = 1_200L)
        val kept = frames(130, 20 to 10.0, 10 to -G)
        assertEquals(listOf(20), kept.withIndex().filter { it.value }.map { it.index }, "the closing frame only")
        assertEquals(false, frames(160, 10 to 0.5, 10 to -G).any { it }, "a 0.05 m/s run is jitter and not kept")
    }

    /** The record keeps each rep's place in the count, so a tap leaves a gap rather than renumbering. */
    @Test
    fun `the record numbers each rep by its place in the count`() {
        val meter = ExplosivePeakMeter(direction, massKg = 50.0)
        meter.pull(0, accel = 10.0)
        meter.onCall(1, atMs = 1_300L)
        meter.onCorrection()
        meter.pull(0, accel = 5.0, fromS = 2.0, untilS = 3.5)
        meter.onCall(2, atMs = 3_300L)
        val record = meter.recorded()
        assertEquals(listOf(1, 3), record.map { it.rep }, "the tapped rep has no entry and rep 3 keeps its place")
        assertNear(1.0, record[1].velocityMps, "the second pull")
        assertEquals(1, record[1].units)
    }

    @Test
    fun `the spoken power is rounded to 10 W, and nothing is said without one`() {
        assertEquals("1150 watts", ExplosivePeakText.spoken(ExplosivePeak(2.36, 4.2, 1145.4, 3.6, units = 2)))
        assertEquals("880 watts", ExplosivePeakText.spoken(ExplosivePeak(1.2, null, 884.9, null, units = 1)))
        assertNull(ExplosivePeakText.spoken(ExplosivePeak(2.0, 6.0, null, null, units = 2)), "no bar load")
        assertNull(ExplosivePeakText.spoken(null), "no figure")
    }

    private companion object {
        const val G = 9.80665
    }

    @Test
    fun `the in-set lines say the spread, or that one sensor saw the rep`() {
        val both = ExplosivePeak(2.36, 4.2, 1145.4, 3.6, units = 2)
        assertEquals("W ±4% · 2.36 m/s ±4%", ExplosivePeakText.repLine(both))
        val one = ExplosivePeak(1.2, null, 885.0, null, units = 1)
        assertEquals("one sensor · 1.20 m/s", ExplosivePeakText.repLine(one))
        val noMass = ExplosivePeak(2.0, 6.0, null, null, units = 2)
        assertEquals("m/s ±6%", ExplosivePeakText.repLine(noMass))
        assertEquals("Avg of 3: 1145 W ±4% · 2.36 m/s ±4%", ExplosivePeakText.averageLine(both, 3))
        assertEquals("Avg of 2: 2.00 m/s ±6%", ExplosivePeakText.averageLine(noMass, 2))
    }
}
