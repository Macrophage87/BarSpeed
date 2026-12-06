package com.macrophage.barspeed.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Which live rep detector a set feeds (#301).
 *
 * These were CHARACTERIZATION pins and then the DIFFERENTIAL: two rows below
 * assert that a sensor-counted set runs [LiveCounter.DRIVE_IMPULSE], and at
 * 72938caa0aae4095ac7eef6e71197283b00d8b43, where the policy still answered
 * [LiveCounter.SEGMENTER], both FAILED -- CI run 35297021878 holds that red and
 * is the only part of it CI ever reached, having aborted at `:core:model:test`
 * before `:core:dsp`'s two differential files and their six red rows ran --
 * LiveCountDifferentialTest (5 of its 6) and LiveRepCountersTest (1 of its 3).
 * The policy answered
 * DRIVE_IMPULSE from then until #305 and both rows were green. The retired
 * answer is kept in the words: SEGMENTER on a sensor-counted set is what #286
 * shipped and what field-43 measured at three, one and two calls for five
 * performed reps a set.
 *
 * #305 RE-BASELINED both rows to [LiveCounter.CYCLE], deliberately, in a
 * commit pushed alone so its red is a durable CI artifact; the policy's SENSOR
 * row moves in the commit after it. The answer it retires is kept in the words
 * too: DRIVE_IMPULSE on a sensor-counted set is what v0.1.54 shipped, and on
 * field-44 it called 5, 5, 5, 0 and 0 for 5, 5, 5, 4 and 2 completed reps.
 */
class LiveCounterPolicyTest {
    /**
     * Four counters, so a fifth cannot be added without a row here.
     *
     * [LiveCounterPolicy.counterFor]'s `when` is exhaustive over [RepCounter],
     * so a new member is a compile error there and not a silent default -- this
     * assertion is the reminder that the new member also needs a row in the
     * table below, which a compiler cannot ask for.
     */
    @Test
    fun `every counter a set can have has a row here`() {
        assertEquals(4, RepCounter.entries.size, "counters a set can be counted by")
    }

    /**
     * The answer this issue requires, counter by counter.
     *
     * The sensor runs [LiveCounter.CYCLE]. The other three run no live
     * detector at all, and null is that absence rather than a fourth quiet
     * counter -- unchanged by this issue, and asserted here so a change that
     * reached them could not pass.
     */
    @Test
    fun `a sensor-counted set runs the cycle counter and no other set runs one`() {
        assertEquals(
            listOf(LiveCounter.CYCLE, null, null, null),
            RepCounter.entries.map { LiveCounterPolicy.counterFor(it, squat = false) },
            "the live detector for SENSOR, MANUAL, METRONOME, NOBODY in that order",
        )
    }

    /**
     * The shape field-43's three deadlift sets were recorded as, end to end.
     *
     * A rep-based dynamic set, no prescribed tempo, not timed, an IMU
     * connected: `meta.json` for all three carries no `tempoPrescribed` key,
     * `kind: "dynamic"` and two sensors armed. Pinning that shape through both
     * policies is what stops the two from being changed apart. It is NOT a claim
     * that nothing else reaches [RepCounter.SENSOR] without a tempo: the gate
     * reads the tempo, the clock and the kind and never the geometry, so a
     * machine set prescribed in reps with no tempo reaches it too, and
     * `LiveCounterPolicy`'s KDoc carries what that costs.
     */
    @Test
    fun `the shape field-43 recorded reaches the sensor, and the sensor counts full cycles`() {
        val counter = CountingPolicy.counterFor(
            hasTempo = false,
            isTimed = false,
            kind = ExerciseKind.DYNAMIC,
            imuConnected = true,
        )
        assertEquals(RepCounter.SENSOR, counter, "who counts a straight-reps set with a sensor on")
        assertEquals(
            LiveCounter.CYCLE,
            LiveCounterPolicy.counterFor(counter, squat = false),
            "and which detector that counter runs",
        )
    }

    /**
     * A tempo'd set of the same exercise keeps no live counter at all.
     *
     * The metronome counts it, so whatever the choice above becomes, a guided
     * set cannot be moved by it. That is the whole reason the choice is scoped
     * to the counter rather than to the lift.
     */
    @Test
    fun `a tempo-guided set of the same lift runs no live counter`() {
        val counter = CountingPolicy.counterFor(
            hasTempo = true,
            isTimed = false,
            kind = ExerciseKind.DYNAMIC,
            imuConnected = true,
        )
        assertEquals(RepCounter.METRONOME, counter, "who counts a tempo'd set")
        assertNull(LiveCounterPolicy.counterFor(counter, squat = false), "the live detector a tempo'd set feeds")
    }

    /**
     * No set both runs a prep and arms a live rep counter, so the live count
     * has no head to bound (#256).
     *
     * `WorkStart` bounds the ANALYSED set at the head: a detection whose drive
     * ended before `PrepWindow.workStartedAtMs` is not a rep (#245). #256 asks
     * for the same bound on the number the lifter hears mid-set. That number
     * is the live counter's -- `LiveRepCounters.forCounted`, built from this
     * policy -- and not `StreamingSetTracker.repCount`, which since #301 is
     * drawn nowhere. So the bound would only ever act on a set that has BOTH
     * a work-start instant and a live counter, and this asserts there is no
     * such set, over every shape [CountingPolicy.counterFor] can be asked.
     *
     * Why there is none, read off the three policies rather than restated: a
     * work-start instant is written only on a [PrepCase.TIMED] or a
     * [PrepCase.CUED] prep (`RecordViewModel.startSetTimer` and the cadence's
     * `onWorkStarted`), a CUED set is counted by the [RepCounter.METRONOME]
     * and a timed one by [RepCounter.NOBODY], and neither of those arms a live
     * detector. On every set the sensor counts, the prep case is
     * [PrepCase.NONE], the instant is null and `WorkStart.of(null)` is
     * `Unknown` -- the batch path bounds nothing there either, so the live and
     * analysed counts agree at the head by construction rather than by a
     * second statement of the rule.
     *
     * THIS IS THE PIN THAT MAKES THAT SENTENCE CHECKED. A change that gives a
     * sensor-counted set a prep -- a countdown before a straight-reps set, say
     * -- reds here, and that change then owes the live counter the head bound
     * `WorkStart.withinSet` states, applied to each detector's drive end on the
     * arrival clock.
     */
    @Test
    fun `no set both runs a prep and arms a live counter`() {
        val both = mutableListOf<String>()
        for (hasTempo in listOf(false, true)) {
            for (isTimed in listOf(false, true)) {
                for (kind in ExerciseKind.entries) {
                    for (imuConnected in listOf(false, true)) {
                        val prep = LeadInPolicy.prepCase(hasTempo, isTimed, kind)
                        val counter = CountingPolicy.counterFor(hasTempo, isTimed, kind, imuConnected)
                        if (prep != PrepCase.NONE && LiveCounterPolicy.counterFor(counter, squat = false) != null) {
                            both += "tempo=$hasTempo timed=$isTimed $kind imu=$imuConnected: $prep, $counter"
                        }
                    }
                }
            }
        }
        assertEquals(emptyList(), both, "set shapes with a prep AND a live counter")
        // Not vacuous: both halves of the conjunction are reachable on their own.
        assertEquals(
            PrepCase.CUED,
            LeadInPolicy.prepCase(hasTempo = true, isTimed = false, kind = ExerciseKind.DYNAMIC),
            "a tempo'd dynamic set runs a prep",
        )
        assertEquals(
            LiveCounter.CYCLE,
            LiveCounterPolicy.counterFor(
                CountingPolicy.counterFor(
                    hasTempo = false,
                    isTimed = false,
                    kind = ExerciseKind.DYNAMIC,
                    imuConnected = true,
                ),
                squat = false,
            ),
            "a straight-reps dynamic set with a sensor arms a live counter",
        )
    }

    /**
     * A squat the sensor counts runs the lockout counter; every other lift,
     * the bench press and Romanian deadlift included, keeps the full-cycle
     * counter.
     *
     * The owner's first v0.2.2 session (2026-11-06): on his back squats the
     * full-cycle rule called the walk-out as rep 1 and every rep a rep late,
     * so the last call fell on the rack, and it dropped two of five reps on
     * the empty bar. He chose squats only, because on the bench and RDL
     * captures held the lockout rule does worse (`LockoutCorpusTest`).
     */
    @Test
    fun `only a squat runs the lockout counter`() {
        assertEquals(LiveCounter.LOCKOUT, LiveCounterPolicy.counterFor(RepCounter.SENSOR, squat = true))
        assertEquals(LiveCounter.CYCLE, LiveCounterPolicy.counterFor(RepCounter.SENSOR, squat = false))
        for (counter in RepCounter.entries - RepCounter.SENSOR) {
            assertNull(LiveCounterPolicy.counterFor(counter, squat = true), "$counter arms no live counter")
        }
    }

    /**
     * Which lifts are squats. The word in the id decides it, but only on a
     * rep-counted lift that lowers first: the squat clean and squat snatch
     * start with the pull, and the bench, RDL and deadlift never name it.
     */
    @Test
    fun `a squat is a lowering-first dynamic lift that names the word`() {
        val squats = listOf("back_squat", "front_squat", "box_squat", "goblet_squat", "overhead_squat", "split_squat")
        for (id in squats) {
            assertEquals(true, ExerciseDef.resolvedById(id).isSquat, id)
        }
        val others = listOf("bench_press", "romanian_deadlift", "deadlift", "squat_clean", "squat_snatch", "leg_press")
        for (id in others) {
            assertEquals(false, ExerciseDef.resolvedById(id).isSquat, id)
        }
    }

    /**
     * An explosive pull off the floor the sensor counts runs the drive-impulse
     * counter (owner's 2026-12-04 clean pulls, where the full-cycle rule called
     * nothing); a squat still runs the lockout counter and every other lift
     * the full-cycle one. No other counter arms a live detector either way.
     */
    @Test
    fun `an explosive pull runs the drive-impulse counter`() {
        assertEquals(
            LiveCounter.DRIVE_IMPULSE,
            LiveCounterPolicy.counterFor(RepCounter.SENSOR, squat = false, explosivePull = true),
        )
        assertEquals(
            LiveCounter.CYCLE,
            LiveCounterPolicy.counterFor(RepCounter.SENSOR, squat = false, explosivePull = false),
        )
        for (counter in RepCounter.entries - RepCounter.SENSOR) {
            assertNull(
                LiveCounterPolicy.counterFor(counter, squat = false, explosivePull = true),
                "$counter arms no live counter",
            )
        }
    }

    /**
     * Which lifts are explosive pulls: an explosive lift that starts with its
     * concentric. The push press and kettlebell swing start with their dip or
     * backswing and are not; the deadlift is not explosive.
     */
    @Test
    fun `an explosive pull is an explosive lift that starts with the pull`() {
        val pulls = listOf("clean", "power_clean", "snatch", "power_snatch", "kettlebell_clean", "kettlebell_snatch")
        for (id in pulls) {
            assertEquals(true, ExerciseDef.resolvedById(id).isExplosivePull, id)
        }
        val others = listOf("push_press", "kettlebell_swing", "deadlift", "back_squat", "bench_press")
        for (id in others) {
            assertEquals(false, ExerciseDef.resolvedById(id).isExplosivePull, id)
        }
        val declaredCleanPull = ExerciseDef(
            "clean_pull",
            "Clean Pull",
            StartPhase.CONCENTRIC,
            ExerciseKind.EXPLOSIVE,
        )
        assertEquals(true, declaredCleanPull.isExplosivePull, "a plan's clean pull declared explosive")
        assertEquals(
            false,
            declaredCleanPull.copy(sensorOnStack = true).isExplosivePull,
            "an explosive pull on a cable stack keeps the full-cycle counter",
        )
        assertEquals(false, declaredCleanPull.copy(travelRatio = 2.0).isExplosivePull, "a pulley ratio")
        assertEquals(false, declaredCleanPull.copy(horizontal = true).isExplosivePull, "a horizontal pull")
    }

    /**
     * A barbell's explosive pull is one whose id names no kettlebell or
     * dumbbell (owner, 2026-12-06: "Hold, turn it off for kettlebells").
     */
    @Test
    fun `a kettlebell or dumbbell explosive pull is not a barbell's`() {
        fun pull(id: String) = ExerciseDef(id, id, StartPhase.CONCENTRIC, ExerciseKind.EXPLOSIVE)
        for (id in listOf("clean", "power_clean", "snatch", "power_snatch")) {
            assertEquals(true, ExerciseDef.resolvedById(id).isBarbellPull, id)
        }
        assertEquals(true, pull("clean_pull").isBarbellPull, "a plan's clean pull")
        for (id in listOf("kettlebell_snatch", "kettlebell_clean")) {
            assertEquals(false, ExerciseDef.resolvedById(id).isBarbellPull, id)
        }
        for (id in listOf("kb_snatch", "kettlebells_clean", "dumbbell_snatch", "db_clean", "single_arm_db_snatch")) {
            assertEquals(false, pull(id).isBarbellPull, id)
        }
        assertEquals(true, pull("dbl_clean").isBarbellPull, "a whole token only: dbl is not db")
        for (id in listOf("push_press", "kettlebell_swing", "back_squat", "deadlift")) {
            assertEquals(false, ExerciseDef.resolvedById(id).isBarbellPull, "$id, not an explosive pull")
        }
    }

    /**
     * Only the drive-impulse counter -- an explosive pull -- runs on both
     * units, only where the lift declares no mount (owner, 2026-12-06), and
     * only on a barbell's pull: a kettlebell or dumbbell one counts from one
     * stream, as in v0.2.3 (owner, 2026-12-06). Every case as a literal.
     */
    @Test
    fun `only a barbell's explosive pull with no declared mount counts from both units`() {
        for (choice in LiveCounter.entries + listOf(null)) {
            for (mountSpecific in listOf(false, true)) {
                for (barbellPull in listOf(false, true)) {
                    assertEquals(
                        choice == LiveCounter.DRIVE_IMPULSE && !mountSpecific && barbellPull,
                        LiveCounterPolicy.countsBothUnits(choice, mountSpecific, barbellPull),
                        "$choice, mountSpecific=$mountSpecific, barbellPull=$barbellPull",
                    )
                }
            }
        }
        val drive = LiveCounter.DRIVE_IMPULSE
        assertEquals(true, LiveCounterPolicy.countsBothUnits(drive, mountSpecific = false, barbellPull = true))
        assertEquals(false, LiveCounterPolicy.countsBothUnits(drive, mountSpecific = false, barbellPull = false))
        assertEquals(false, LiveCounterPolicy.countsBothUnits(drive, mountSpecific = true, barbellPull = true))
        for (other in listOf(LiveCounter.CYCLE, LiveCounter.LOCKOUT, null)) {
            val both = LiveCounterPolicy.countsBothUnits(other, mountSpecific = false, barbellPull = true)
            assertEquals(false, both, "$other")
        }
    }
}
