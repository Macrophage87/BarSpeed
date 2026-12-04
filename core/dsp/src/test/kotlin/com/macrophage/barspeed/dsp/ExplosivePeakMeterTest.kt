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
    }

    private companion object {
        const val G = 9.80665
    }

    @Test
    fun `the in-set lines say the spread, or that one sensor saw the rep`() {
        val both = ExplosivePeak(2.36, 4.2, 1145.4, 3.6, units = 2)
        assertEquals("±4% · 2.36 m/s ±4%", ExplosivePeakText.repLine(both))
        val one = ExplosivePeak(1.2, null, 885.0, null, units = 1)
        assertEquals("one sensor · 1.20 m/s", ExplosivePeakText.repLine(one))
        val noMass = ExplosivePeak(2.0, 6.0, null, null, units = 2)
        assertEquals("±6%", ExplosivePeakText.repLine(noMass))
        assertEquals("Avg of 3: 1145 W ±4% · 2.36 m/s ±4%", ExplosivePeakText.averageLine(both, 3))
        assertEquals("Avg of 2: 2.00 m/s ±6%", ExplosivePeakText.averageLine(noMass, 2))
    }
}
