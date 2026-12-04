package com.macrophage.barspeed.dsp

import com.macrophage.barspeed.model.ExerciseDef
import com.macrophage.barspeed.model.ExerciseKind
import com.macrophage.barspeed.model.RepCounter
import com.macrophage.barspeed.model.StartPhase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Why an explosive pull off the floor is counted on impulse and not on the
 * full cycle: the owner's 2026-12-04 clean pulls, where the full-cycle
 * counter called nothing on any of five sets and the live screen stayed blank.
 *
 * Drawn frames, 100 Hz, in the drive frame, through the default [DspConfig]:
 * a THROWN pull -- a hard drive, then the bar in flight, its accelerometer
 * magnitude near zero and its linear acceleration minus g, then the catch and
 * the bar set down on the floor. That float is a FALL to the full-cycle
 * counter, and on a concentric-first lift a FALL that soon after the drive
 * drops the drive as a failed pull ([CycleRule.fallRejectsFor], #335).
 *
 * The capture itself is not committed; field data reaches the repository only
 * by a deliberate fixture enrolment. These frames are the shape it showed:
 * on every set the FALL followed the drive's end within 0.3 s.
 */
class ExplosivePullLiveCountTest {
    private val cleanPull = ExerciseDef("clean_pull", "Clean Pull", StartPhase.CONCENTRIC, ExerciseKind.EXPLOSIVE)

    /** Drawn frames, 10 ms apart, from t = 0. */
    private class Stream {
        private val frames = mutableListOf<LiveSetState>()

        /** Frames drawn so far; the next one's instant is `n * STEP_S`, with no summed rounding. */
        private var n = 0

        fun hold(untilS: Double, accel: Double, magnitudeG: Double = 1.0): Stream {
            while (n * STEP_S < untilS - 1e-9) {
                frames +=
                    LiveSetState(elapsedS = n * STEP_S, accelMps2 = accel, accMagnitudeG = magnitudeG, quiet = false)
                n++
            }
            return this
        }

        fun contact(): Stream {
            frames += LiveSetState(elapsedS = n * STEP_S, accelMps2 = 0.0, accMagnitudeG = 5.0, quiet = false)
            n++
            return this
        }

        /** Each call [counter] makes: the instant, and the drive it carries. */
        fun calls(counter: LiveRepCounter): List<Pair<Double, DriveWindow?>> = frames.mapNotNull { live ->
            (counter.feed(live, 0L) as? RepCall.Speak)?.let { Math.round(live.elapsedS * 100) / 100.0 to it.drive }
        }
    }

    /**
     * Three thrown pulls 3 s apart: a 0.4-s drive at 12 m/s^2, 0.4 s of flight
     * at minus g and 0.05 g, a 0.3-s catch at -6 m/s^2, then the bar held and
     * set down -- a floor contact 2.4 s after the drive ended, past
     * [DspConfig.cycleMinCycleS], so the contact cannot be what refuses it.
     */
    private fun threeThrownPulls(): Stream {
        val s = Stream().hold(1.0, 0.0)
        for (rep in 0 until 3) {
            val start = 1.0 + rep * 3.0
            s.hold(start + 0.4, 12.0).hold(start + 0.8, -G, magnitudeG = 0.05).hold(start + 1.1, -6.0)
                .hold(start + 2.8, 0.0).contact().hold(start + 3.0, 0.0)
        }
        return s
    }

    /**
     * The FALL is the mechanism: the full-cycle counter calls none, and the
     * same counter with the FALL rejection off ([CycleRule.fallRejectsFor]
     * false, as on an eccentric-first lift) calls all three, at the contact.
     */
    @Test
    fun `the full-cycle counter's FALL rejection drops every thrown pull`() {
        val direction = cleanPull.liftDirection()
        assertEquals(emptyList(), threeThrownPulls().calls(CycleRepCounter(direction)), "full-cycle calls")
        val noFall = CycleRepCounter(direction, CycleRule(DspConfig(), fallRejects = false))
        assertEquals(3, threeThrownPulls().calls(noFall).size, "calls with the FALL rejection off")
    }

    /**
     * The app's own construction: a sensor-counted clean pull arms the
     * drive-impulse counter, which calls each pull at its brake -- inside the
     * flight, before the bar is caught -- and carries the drive it closed, so the
     * in-set bar can be matched to it.
     */
    @Test
    fun `the app counts each thrown pull as the bar flies`() {
        val counter = assertNotNull(LiveRepCounters.forCounted(RepCounter.SENSOR, cleanPull.liftDirection()))
        assertTrue(counter is DriveImpulseCounter, "a clean pull arms ${counter.javaClass.simpleName}")
        val calls = threeThrownPulls().calls(counter)
        assertEquals(3, calls.size, "calls on three thrown pulls")
        calls.forEachIndexed { rep, (atS, _) ->
            val driveEndS = 1.4 + rep * 3.0
            assertTrue(atS > driveEndS && atS < driveEndS + 0.4, "rep ${rep + 1} called at $atS s, inside its flight")
        }
        assertEquals(
            listOf(DriveWindow(1.0, 1.39), DriveWindow(4.0, 4.39), DriveWindow(7.0, 7.39)),
            calls.map { it.second?.let { w -> DriveWindow(r2(w.startS), r2(w.endS)) } },
            "the drive each call closes",
        )
    }

    private fun r2(x: Double) = Math.round(x * 100) / 100.0

    private companion object {
        const val STEP_S = 0.01
        const val G = 9.80665
    }
}
