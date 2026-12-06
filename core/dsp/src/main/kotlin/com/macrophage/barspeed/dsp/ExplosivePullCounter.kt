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
    private class Unpaired(val atMs: Long, val rep: Int)

    /** Per unit, its last counted call not yet paired, and the rep it counted; null when none. */
    private val unpaired = arrayOfNulls<Unpaired>(UNITS)

    /**
     * Unit [unit] called at arrival stamp [atMs]. Null where that is a new
     * rep, which is then counted as [rep]; otherwise the rep the other unit's
     * call counted, which this call is the second view of.
     */
    fun admit(unit: Int, atMs: Long, rep: Int = 0): Int? {
        val other = UNITS - 1 - unit
        val partner = unpaired[other]
        if (partner != null && abs(atMs - partner.atMs) <= windowMs) {
            unpaired[other] = null
            return partner.rep
        }
        unpaired[unit] = Unpaired(atMs, rep)
        return null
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
 * each other are counted once. No touch-and-go set has been recorded; on the
 * 2026-12-04 capture the closest two calls of one unit were 2.636 s apart.
 * Where pulls come within 1 s, a pull only one unit called followed by a
 * pull only the other called is counted once.
 *
 * The gate compares ARRIVAL stamps, so a pull is counted twice when one
 * unit's frames reach the phone far enough behind the other's that its call
 * lands outside the window. The pair gap the window absorbs is that lag plus
 * the most the late unit's call already trailed the other's: on this capture
 * role a (the partner) called up to 53 ms before role b and up to 41 ms
 * after it, so the count holds to 959 ms of partner lag and to 947 ms of
 * armed-unit lag; 1 ms past either, set 1 or set 3 reads 4. At 1100 ms of
 * lag either way it reads 6, 6, 5, 5 and 4. What lag a real link adds
 * between two units has been measured on this one session only.
 *
 * A unit whose frames stop for more than [GAP_RESTART_MS] is restarted when
 * they resume: a fresh tracker and counter, whose calls are dropped until its
 * tracker publishes a quiet frame. The count so far, the gate and the other
 * unit carry on. Without it the tracker's reconstructed clock stretches over
 * the gap; on the 2026-12-04 capture, with 0.5, 1.5 or 3 s cut from either
 * unit at every 0.5 s, 85 of 935 cuts counted more than the uncut set, and
 * none does with it. A rep only the cut unit called is lost with its frames.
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
 * figures are made at exactly the reps this counts and no others. It is told
 * of each unit's own call on a rep too, the paired one included, and a rep's
 * figure averages only the units that called it, each unit's run looked for
 * around its own call; on the 2026-12-04 capture the figures are the same at
 * every lag `CleanPullFieldTest` tries, from 700 ms one way to 900 ms the
 * other.
 */
class ExplosivePullCounter(
    direction: LiftDirection,
    massKg: Double?,
    private val config: DspConfig = DspConfig(),
    windowMs: Long = COINCIDENCE_MS,
    private val gapRestartMs: Long = GAP_RESTART_MS,
) {
    private val driveSign = direction.sensorToLifter * direction.concentricSign
    private val newTracker = { StreamingSetTracker.forLift(direction, config) }
    private val newCounter = { DriveImpulseCounter(direction, config) }
    private val trackers = MutableList(UNITS) { newTracker() }
    private val counters = MutableList(UNITS) { newCounter() }
    private val gate = CoincidenceGate(windowMs)
    private val lastArrivalMs = arrayOfNulls<Long>(UNITS)
    private val unitRestarts = IntArray(UNITS)

    /**
     * Per unit, true from a restart until that unit's tracker publishes a
     * quiet frame; its calls are dropped meanwhile.
     */
    private val settling = BooleanArray(UNITS)

    /** How many times each unit's tracker and counter were restarted after an arrival gap; index 0 the armed unit. */
    val restartsByUnit: List<Int>
        get() = unitRestarts.toList()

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
        val last = lastArrivalMs[unit]
        if (last != null && sample.timestampMs - last > gapRestartMs) restart(unit)
        lastArrivalMs[unit] = sample.timestampMs
        val tracker = trackers[unit]
        val live = tracker.feed(sample)
        val peaksChanged = meter.feedFrame(unit, sample.timestampMs, live.elapsedS, live.accelMps2 * driveSign)
        if (live.quiet == true) settling[unit] = false
        val call = if (counts) count(unit, live, sample.timestampMs) else RepCall.Hold
        return Fed(call, tracker.recentDriveRuns, peaksChanged)
    }

    /**
     * Unit [unit]'s stream stopped and resumed: a fresh tracker and counter
     * for it, and its partial run dropped from the meter. The count so far,
     * the gate and the other unit carry on.
     */
    private fun restart(unit: Int) {
        trackers[unit] = newTracker()
        counters[unit] = newCounter()
        meter.restartUnit(unit)
        unitRestarts[unit]++
        settling[unit] = true
    }

    private fun count(unit: Int, live: LiveSetState, timestampMs: Long): RepCall {
        val own = counters[unit].feed(live, timestampMs) as? RepCall.Speak ?: return RepCall.Hold
        if (settling[unit]) return RepCall.Hold
        unitCalls[unit]++
        val pairedRep = gate.admit(unit, own.atTimestampMs, called + 1)
        if (pairedRep != null) {
            meter.onUnitCall(pairedRep, unit, own.atTimestampMs)
            return RepCall.Hold
        }
        called++
        meter.onCall(called, own.atTimestampMs)
        meter.onUnitCall(called, unit, own.atTimestampMs)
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

        /**
         * An arrival gap longer than this on one unit restarts that unit's
         * tracker and counter, ms. The 2026-12-04 capture's longest gap
         * between one unit's consecutive frames inside a set was 91 ms;
         * chosen against that one session, not derived.
         */
        const val GAP_RESTART_MS = 300L

        private const val UNITS = 2
    }
}
