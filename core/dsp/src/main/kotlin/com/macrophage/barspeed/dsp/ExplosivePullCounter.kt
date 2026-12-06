package com.macrophage.barspeed.dsp

import com.macrophage.barspeed.model.ImuSample
import kotlin.math.abs

/**
 * The rule that keeps one pull seen by two units from being counted twice.
 *
 * A call from one unit COUNTS unless the OTHER unit made a call that counted
 * within [windowMs] of it, by arrival stamp, and that call has not already
 * been paired. A call that does not count is the second unit's view of a rep
 * already counted, and it uses that rep up: each counted call pairs with at
 * most one call of the other unit. A unit's own calls are never paired with
 * each other, so two calls from one unit always count twice -- what the unit
 * alone would have counted.
 *
 * The comparison is on the absolute difference because the two units arrive
 * through two collectors, and nothing orders one unit's frame against the
 * other's when their stamps are close.
 */
internal class CoincidenceGate(private val windowMs: Long) {
    /** Per unit, the arrival stamp of its last counted call not yet paired; null when none. */
    private val unpaired = arrayOfNulls<Long>(UNITS)

    /** Unit [unit] called at arrival stamp [atMs]: true when that is a new rep. */
    fun admit(unit: Int, atMs: Long): Boolean {
        val other = UNITS - 1 - unit
        val partner = unpaired[other]
        if (partner != null && abs(atMs - partner) <= windowMs) {
            unpaired[other] = null
            return false
        }
        unpaired[unit] = atMs
        return true
    }

    private companion object {
        const val UNITS = 2
    }
}

/**
 * The live rep count of an explosive pull from BOTH units on the bar (owner,
 * 2026-12-06: the counter "should count from BOTH sensors").
 *
 * Each unit runs its own [StreamingSetTracker] and its own
 * [DriveImpulseCounter] over its own frames, and a rep is counted when EITHER
 * unit calls one, through [CoincidenceGate] so that the same pull called by
 * both is counted once. A count, not an average: each unit's call is the
 * same yes-or-no decision [DriveImpulseCounter] makes on one unit, and the
 * union of the two is taken.
 *
 * ## Why
 *
 * On the owner's 2026-12-04 clean pulls -- five sets of three by his hand
 * count -- neither unit alone was right on every set, and they were wrong on
 * different sets. `CleanPullFieldTest` replays the enrolled capture and pins
 * each unit's count and this class's.
 *
 * ## What it costs
 *
 * A call EITHER unit makes is counted, so a spurious call on either unit is a
 * spurious rep: the union inherits both units' over-counts as well as
 * curing their misses. Nothing in the 2026-12-04 capture shows a spurious
 * call on either unit, and nothing here defends against one.
 *
 * Two genuine reps whose calls on different units land within [windowMs] of
 * each other are counted once. A clean pull is not repeated that fast: on
 * the 2026-12-04 capture the closest two calls of one unit were 2.636 s
 * apart, and the two units' calls on one pull at most 53 ms apart.
 *
 * The gate compares ARRIVAL stamps, so a pull is counted twice when one
 * unit's frames reach the phone far enough behind the other's that its call
 * lands outside the window. On the 2026-12-04 capture, replayed with every
 * partner frame stamped later by a fixed lag, the count is 3 on every set up
 * to 950 ms of lag, 4, 3, 3, 3 and 3 at 960 ms, and 6, 6, 5, 5 and 4 at
 * 1100 ms: the pair gap the window absorbs is the 53 ms measured plus that
 * lag. What lag a real link adds between two units has been measured on this
 * one session only.
 *
 * ## The geometry
 *
 * Both units are read under the ONE declared [direction]. That is right only
 * where the declaration names no mount a unit could differ in, so the caller
 * builds this only where `LiftDirection.mountSpecific` is false --
 * `LiveRepCounters.bothUnits` is that gate.
 *
 * ## The peak figures
 *
 * [meter] is fed the same frames through the same trackers, and is told of
 * each counted call here, at the counted call's arrival stamp, so the peak
 * figures are made at exactly the reps this counts and no others.
 */
class ExplosivePullCounter(
    direction: LiftDirection,
    massKg: Double?,
    private val config: DspConfig = DspConfig(),
    windowMs: Long = COINCIDENCE_MS,
) {
    private val driveSign = direction.sensorToLifter * direction.concentricSign
    private val trackers = List(UNITS) { StreamingSetTracker.forLift(direction, config) }
    private val counters = List(UNITS) { DriveImpulseCounter(direction, config) }
    private val gate = CoincidenceGate(windowMs)

    /** The peak figures for the reps this counts; see the class KDoc. */
    val meter = ExplosivePeakMeter(direction, massKg, config)

    /** What this has counted: the reps either unit called, each pull once. */
    var called: Int = 0
        private set

    private val unitCalls = IntArray(UNITS)

    /** What each unit's own counter has called, paired calls included; index 0 the armed unit. */
    val calledByUnit: List<Int>
        get() = unitCalls.toList()

    /**
     * What one frame did. [call] is a [RepCall.Speak] carrying the new count
     * where a rep was counted, and [RepCall.Hold] otherwise; [runs] is the
     * drive runs of the unit whose frame it was, which is the unit whose
     * drive [RepCall.Speak.drive] names; [peaksChanged] is [ExplosivePeakMeter.feed]'s
     * answer, true when a figure may have changed.
     */
    data class Fed(
        val call: RepCall,
        val runs: List<StreamingSetTracker.DriveRun>,
        val peaksChanged: Boolean,
    )

    /**
     * One frame of unit [unit] (0 the armed unit, 1 the other). Where
     * [counts] is false the frame reaches the trackers and the meter and no
     * counter, so nothing is counted: the caller's switch for a set whose
     * sensor voice does not run.
     */
    fun feed(unit: Int, sample: ImuSample, counts: Boolean = true): Fed {
        val tracker = trackers[unit]
        val live = tracker.feed(sample)
        val peaksChanged = meter.feedFrame(unit, sample.timestampMs, live.elapsedS, live.accelMps2 * driveSign)
        val call = if (counts) count(unit, live, sample.timestampMs) else RepCall.Hold
        return Fed(call, tracker.recentDriveRuns, peaksChanged)
    }

    private fun count(unit: Int, live: LiveSetState, timestampMs: Long): RepCall {
        val own = counters[unit].feed(live, timestampMs) as? RepCall.Speak ?: return RepCall.Hold
        unitCalls[unit]++
        if (!gate.admit(unit, own.atTimestampMs)) return RepCall.Hold
        called++
        meter.onCall(called, own.atTimestampMs)
        return RepCall.Speak(called, own.atTimestampMs, own.drive)
    }

    companion object {
        /**
         * How far apart, by arrival stamp, two units' calls may be and still be
         * one pull, ms. The widest gap measured between the units' calls on
         * one pull of the 2026-12-04 capture was 53 ms and the closest two
         * calls of one unit 2.636 s apart; chosen against that one session,
         * not derived.
         */
        const val COINCIDENCE_MS = 1_000L

        private const val UNITS = 2
    }
}
