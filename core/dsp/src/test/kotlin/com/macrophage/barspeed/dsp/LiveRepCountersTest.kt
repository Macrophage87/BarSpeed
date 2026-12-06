package com.macrophage.barspeed.dsp

import com.macrophage.barspeed.model.CountingPolicy
import com.macrophage.barspeed.model.ExerciseDef
import com.macrophage.barspeed.model.ExerciseKind
import com.macrophage.barspeed.model.ImuSample
import com.macrophage.barspeed.model.LiveCounter
import com.macrophage.barspeed.model.RepCounter
import com.macrophage.barspeed.model.StartPhase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The seam that chooses a live rep counter, and the licence for having built it:
 * the counter a sensor-counted set gets through the factory speaks the same
 * numbers at the same instants as the one `:app` constructed directly (#301).
 *
 * Nothing here is a differential. Every assertion is what the shipped app does
 * at this commit; the counts are the ones `DeadliftLiveCountFieldTest` and
 * `LiveRepCallCorpusTest` already pin, read through the new construction path.
 * If the factory had changed one call on one capture, the extraction would be a
 * behaviour change wearing a refactor's commit message.
 */
class LiveRepCountersTest {
    private fun load(fixture: String): List<ImuSample> = LiveCountCandidates.load(fixture)

    /** Every call one counter makes over a whole stream, as (count, arrival ms). */
    private fun calls(counter: LiveRepCounter, fixture: String, direction: LiftDirection): List<Pair<Int, Long>> {
        val tracker = StreamingSetTracker.forLift(direction)
        val spoken = mutableListOf<Pair<Int, Long>>()
        for (sample in load(fixture)) {
            val call = counter.feed(tracker.feed(sample), sample.timestampMs)
            if (call is RepCall.Speak) spoken += call.count to call.atTimestampMs
        }
        return spoken
    }

    /**
     * ALL 63 committed captures, call for call and instant for instant.
     *
     * The whole corpus rather than a sample, because the thing being licensed is
     * that a construction path changed nothing -- and "nothing" is a claim about
     * every capture there is, not about the three this issue is named for. The
     * comparison is against a directly constructed `LiveRepCaller`, which is
     * literally the expression `:app` held before this commit.
     */
    @Test
    fun `the segmenter built by the factory is call-for-call the one app built directly`() {
        var callsSeen = 0
        for (capture in CandidateCorpus.ALL) {
            val throughFactory = calls(
                LiveRepCounters.of(LiveCounter.SEGMENTER, capture.direction),
                capture.fixture,
                capture.direction,
            )
            val direct = calls(LiveRepCaller(capture.direction), capture.fixture, capture.direction)
            assertEquals(direct, throughFactory, "${capture.fixture}: calls through the factory")
            callsSeen += direct.size
        }
        assertEquals(68, CandidateCorpus.ALL.size, "captures compared")
        // A floor under the comparison: an equality that compared two empty
        // lists 63 times would pass and say nothing. 210 is over ALL 63
        // captures and is NOT `DriveImpulseCandidateTest`'s 150, which is the
        // total over the 51 that carry a truth. It read 184 over the 54
        // captures committed before issue #278 added four base captures this
        // corpus did not already hold, and 198 over the 58 before issue #305
        // committed field-44's five deadlifts, which add 12 calls between them.
        // Issue #335 then committed field-46's five back squats, which add 9.
        assertEquals(219, callsSeen, "calls the segmenter makes across all 68 captures")
    }

    /**
     * The drive-impulse counter built by the factory is the one the design
     * round's tables are built on.
     *
     * `DriveImpulseCandidateTest` scores `DriveImpulseCandidate`, a harness
     * wrapper; this asserts the factory hands back a counter that speaks the
     * same number of times on the three captures the choice was made on. Without
     * it, "the factory can build the drive counter" would be a claim about a
     * constructor and not about a count.
     */
    @Test
    fun `the drive-impulse counter built by the factory counts what the design round measured`() {
        val fixtures = CandidateCorpus.DEADLIFT_WINDOWS.keys.sorted()
        assertEquals(
            listOf(5, 5, 3),
            fixtures.map { fixture ->
                val direction = CandidateCorpus.capture(fixture).direction
                calls(LiveRepCounters.of(LiveCounter.DRIVE_IMPULSE, direction), fixture, direction).size
            },
            "drive-impulse calls on field-43 set 4, set 5, set 6",
        )
    }

    /**
     * What `:app` asks for: a counter per [RepCounter], or none.
     *
     * The three non-sensor counters get null, which is the disarm
     * `SensorRepCounter.begin` reads -- the `if (sensorCounted)` that used to
     * stand at the call site, now one decision in `:core:model`.
     *
     * The SENSOR row is a differential, twice over. It asserted `is
     * LiveRepCaller` until #301, which is what #286 armed, and `is
     * DriveImpulseCounter` until #305, which is what v0.1.54 armed; it is red at
     * the commit that re-baselines it to `is CycleRepCounter` and green once
     * `LiveCounterPolicy`'s SENSOR row moves.
     */
    @Test
    fun `forCounted arms only a sensor-counted set, and arms it with the cycle counter`() {
        val direction = LiftDirection()
        assertTrue(
            LiveRepCounters.forCounted(RepCounter.SENSOR, direction) is CycleRepCounter,
            "the counter a sensor-counted set is armed with",
        )
        listOf(RepCounter.MANUAL, RepCounter.METRONOME, RepCounter.NOBODY).forEach { counter ->
            assertNull(LiveRepCounters.forCounted(counter, direction), "$counter arms no live counter")
        }
    }

    /**
     * A squat's own definition reaches the lockout counter, and a bench
     * press's and an RDL's -- lowering-first too -- keep the cycle counter.
     * An explosive pull off the floor reaches the drive-impulse counter
     * (2026-12-04); a dip-first explosive lift keeps the cycle counter.
     * Through `ExerciseDef.liftDirection`, which is how `RecordViewModel`
     * builds the direction it arms with (owner's choice, 2026-11-06).
     */
    @Test
    fun `a squat arms the lockout counter, an explosive pull the impulse counter, the rest the cycle counter`() {
        fun armed(id: String) =
            LiveRepCounters.forCounted(RepCounter.SENSOR, ExerciseDef.resolvedById(id).liftDirection())
        assertTrue(armed("back_squat") is LockoutRepCounter, "back squat")
        for (id in listOf("clean", "power_clean", "snatch", "power_snatch")) {
            assertTrue(armed(id) is DriveImpulseCounter, "$id, an explosive pull")
        }
        for (id in listOf("push_press", "kettlebell_swing")) {
            assertTrue(armed(id) is CycleRepCounter, "$id, explosive but dip-first")
        }
        assertTrue(armed("front_squat") is LockoutRepCounter, "front squat")
        for (id in listOf("bench_press", "romanian_deadlift", "deadlift", "overhead_press")) {
            assertTrue(armed(id) is CycleRepCounter, id)
        }
    }

    /**
     * Every capture NAMED with a tempo code arms NO live counter, whichever
     * counter `LiveCounterPolicy` gives a sensor-counted set (#305).
     *
     * A capture counts here when its fixture name carries a four-character
     * tempo code (`-3010-`, `-1120-`, `-30X0-` ...), which is how most of the
     * corpus names the prescription the session ran. That is a naming
     * convention read, not a field of the capture, and it is not every tempo'd
     * capture: `field-ohp-prepinflated-s37-set03` and `-set04` were tempo'd and
     * carry no code, so they are not counted here. Each is routed as a DYNAMIC
     * lift with a tempo and an IMU connected -- the shape their exports record
     * where one has been read (`LiveCountDifferentialTest`'s overhead-press row)
     * -- which the metronome counts. No fixture name marks an EXPLOSIVE lift,
     * the one tempo'd shape the sensor does count.
     *
     * A GUARD, green before and after a change to the SENSOR row: it reds only
     * if a change reaches the tempo'd rows, which is what "the tempo sets are
     * unchanged" means in #305's design.
     */
    @Test
    fun `no capture named with a tempo code arms a live counter`() {
        val tempoCode = Regex("-[0-9X]{4}-")
        val guided = CandidateCorpus.ALL.filter { tempoCode.containsMatchIn(it.fixture) }
        val counter = CountingPolicy.counterFor(
            hasTempo = true,
            isTimed = false,
            kind = ExerciseKind.DYNAMIC,
            imuConnected = true,
        )
        guided.forEach { capture ->
            assertNull(
                LiveRepCounters.forCounted(counter, capture.direction),
                "${capture.fixture} arms a counter",
            )
        }
        assertEquals(TEMPO_GUIDED_CAPTURES, guided.size, "tempo-coded captures: ${guided.map { it.fixture }}")
    }

    /**
     * Which sets count from both units (owner, 2026-12-06): a barbell's
     * explosive pull the sensor counts that declares no mount, and nothing
     * else; a kettlebell or dumbbell one keeps one stream, as in v0.2.3. A pull
     * declared inverted keeps one stream, because the partner's mounting is
     * not declared; every other lift keeps one stream; a set the sensor does
     * not count gets neither.
     */
    @Test
    fun `bothUnits arms only a barbell's explosive pull that declares no mount`() {
        fun both(direction: LiftDirection, counter: RepCounter = RepCounter.SENSOR) =
            LiveRepCounters.bothUnits(counter, direction, massKg = 60.0)
        for (id in listOf("clean", "power_clean", "snatch", "power_snatch")) {
            assertTrue(both(ExerciseDef.resolvedById(id).liftDirection()) != null, "$id, an explosive pull")
        }
        val cleanPull = ExerciseDef("clean_pull", "Clean Pull", StartPhase.CONCENTRIC, ExerciseKind.EXPLOSIVE)
        assertTrue(both(cleanPull.liftDirection()) != null, "a plan's clean pull")
        assertNull(both(cleanPull.copy(sensorInverted = true).liftDirection()), "a clean pull declared inverted")
        for (id in listOf("push_press", "kettlebell_swing", "back_squat", "deadlift", "bench_press")) {
            assertNull(both(ExerciseDef.resolvedById(id).liftDirection()), id)
        }
        for (lift in notBarbell()) {
            assertNull(both(lift.liftDirection()), "${lift.id}, not a barbell's pull")
        }
        for (counter in RepCounter.entries - RepCounter.SENSOR) {
            assertNull(both(cleanPull.liftDirection(), counter), "$counter")
        }
    }

    /**
     * A set never gets both a one-stream counter and the two-unit one, which
     * would count every rep twice: where [LiveRepCounters.bothUnits] arms,
     * `single` is null, and everywhere else `single` is
     * [LiveRepCounters.forCounted]'s answer.
     */
    @Test
    fun `forSet never arms the one-stream counter beside the two-unit one`() {
        val cleanPull = ExerciseDef("clean_pull", "Clean Pull", StartPhase.CONCENTRIC, ExerciseKind.EXPLOSIVE)
        val lifts = listOf("clean", "snatch", "push_press", "back_squat", "deadlift", "bench_press")
            .map { ExerciseDef.resolvedById(it) } + cleanPull + cleanPull.copy(sensorInverted = true) + notBarbell()
        for (lift in lifts) {
            for (counter in RepCounter.entries) {
                val direction = lift.liftDirection()
                val set = LiveRepCounters.forSet(counter, direction, massKg = 60.0)
                val both = LiveRepCounters.bothUnits(counter, direction, massKg = 60.0) != null
                assertEquals(both, set.bothUnits != null, "${lift.id} $counter bothUnits")
                if (both) {
                    assertNull(set.single, "${lift.id} $counter")
                } else {
                    val single = LiveRepCounters.forCounted(counter, direction)
                    assertEquals(single?.javaClass, set.single?.javaClass, "${lift.id} $counter single")
                }
            }
        }
        assertTrue(LiveRepCounters.forSet(RepCounter.SENSOR, cleanPull.liftDirection(), 60.0).bothUnits != null)
    }

    /** Explosive pulls that are not a barbell's: a kettlebell's or a dumbbell's, by id. */
    private fun notBarbell(): List<ExerciseDef> =
        listOf("kettlebell_snatch", "kettlebell_clean").map { ExerciseDef.resolvedById(it) } +
            listOf("dumbbell_snatch", "db_clean").map {
                ExerciseDef(it, it, StartPhase.CONCENTRIC, ExerciseKind.EXPLOSIVE)
            }

    /**
     * A kettlebell or dumbbell snatch or clean counts as v0.2.3 counted it:
     * one stream, the drive-impulse counter with no landing rule. On the
     * owner's 2026-12-06 clean pulls, the armed unit's stream replayed under a
     * kettlebell's or dumbbell's direction calls v0.2.3's own live count, 3,
     * 5, 4, 4 and 4, off the bar landing on the mat; the same stream through
     * a clean's one-stream counter calls 3 on every set. The geometry is the
     * same, so the difference is the landing rule.
     */
    @Test
    fun `a kettlebell or dumbbell pull counts one stream with no landing rule`() {
        val session = CleanPullCorpus.SESSIONS.single { it.dir == "2026-12-06" }
        fun replayed(counter: LiveRepCounter, direction: LiftDirection, set: Int): Int {
            val tracker = StreamingSetTracker.forLift(direction)
            return CleanPullCorpus.stream(session, set, session.armedRole)
                .count { counter.feed(tracker.feed(it), it.timestampMs) is RepCall.Speak }
        }
        for (lift in notBarbell()) {
            val direction = lift.liftDirection()
            val counts = session.sets.map { set ->
                val counters = LiveRepCounters.forSet(RepCounter.SENSOR, direction, massKg = 60.0)
                assertNull(counters.bothUnits, "${lift.id}: one stream")
                val counter = checkNotNull(counters.single) { "${lift.id}: a sensor-counted set arms a counter" }
                assertTrue(counter is DriveImpulseCounter, "${lift.id}: the drive-impulse counter")
                replayed(counter, direction, set.set)
            }
            assertEquals(listOf(3, 5, 4, 4, 4), counts, "${lift.id}: v0.2.3's liveReps")
        }
        assertEquals(listOf(3, 5, 4, 4, 4), session.sets.map { it.liveReps }, "v0.2.3's liveReps, as enrolled")
        val clean = ExerciseDef.resolvedById("clean").liftDirection()
        val counts = session.sets.map { set ->
            replayed(checkNotNull(LiveRepCounters.forCounted(RepCounter.SENSOR, clean)), clean, set.set)
        }
        assertEquals(List(5) { 3 }, counts, "a clean's one-stream counter: the landing rule runs")
    }

    private companion object {
        const val TEMPO_GUIDED_CAPTURES = 33
    }
}
