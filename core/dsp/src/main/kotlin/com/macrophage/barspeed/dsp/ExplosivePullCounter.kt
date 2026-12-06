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
 * curing their misses. On the 2026-12-06 capture each unit called the bar
 * landing on the mat after some pulls, and both together read 4, 5, 4, 5
 * and 5 against three a set; [DriveImpulseCounter]'s landing rule removes
 * those, and both read 3 on every set of both captures. Nothing here
 * defends against any other spurious call.
 *
 * Two genuine reps whose calls on different units land within [windowMs] of
 * each other are counted once. No touch-and-go set has been recorded; on the
 * 2026-12-04 and 2026-12-06 captures the closest two calls of one unit were
 * 2.579 s apart.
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
 * A unit whose frames stop for more than [GAP_CHECK_MS] has its frames after
 * the gap held, and weighed: where they make up the gap at the unit's own
 * rate, within [LATE_TOLERANCE_MS], they were late and are fed on as they
 * are; where [LOST_AFTER_MS] after they resume they have not, frames were
 * lost. Then the unit's tracker is fed stamps moved back by the time lost,
 * so its reconstructed clock does not stretch over the gap, its run in
 * progress is dropped from [meter], and its calls are dropped for
 * [HOLD_AFTER_LOST_MS] after the frames resume. The count so far, the gate
 * and the other unit carry on. Nothing in a frame tells late from lost
 * (`sample_idx` is the app's own index), so this is the rule's guess from
 * the stamps.
 *
 * What it costs, replayed on the two enrolled captures only, with frames
 * cut or held back by the replay rather than by a link: with 0.5, 1.5 or
 * 3 s cut from either unit at every 0.5 s, on 2026-12-04 7 of 935 cuts
 * count more than the uncut set and 75 fewer, where with no gap weighed 50
 * count more and 43 fewer; on 2026-12-06 5 of 1274 count more and none
 * fewer, where with no gap weighed 66 count more. Before the landing rule
 * the 2026-12-04 figures with no gap weighed were 85 and 38, and
 * 300b4cb6's restart on every gap counted none more and 128 fewer. Frames
 * held back 350, 500 or 1000 ms and delivered together count as with no
 * gap weighed on every placement tried.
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
 * of each unit's own call on a rep too, the paired one included. Each
 * unit's run is looked for around its own call; a unit that has not called
 * yet, while it still may, is given its run ending within
 * [ExplosivePeakMeter.PAIR_RUN_MS] of the calling unit's, and once it can no
 * longer pair, none. The figure at the call is what the voice says; where
 * one unit's frames are late it can be the other unit's alone, or average
 * in a wrong run (`CleanPullFieldTest` names three at 700 ms of lag). On the
 * 2026-12-04 capture the figures a set records are the same at every lag
 * `CleanPullFieldTest` tries, from 700 ms one way to 900 ms the
 * other.
 */
class ExplosivePullCounter(
    direction: LiftDirection,
    massKg: Double?,
    private val config: DspConfig = DspConfig(),
    windowMs: Long = COINCIDENCE_MS,
    private val gapCheckMs: Long = GAP_CHECK_MS,
) {
    private val driveSign = direction.sensorToLifter * direction.concentricSign
    private val trackers = List(UNITS) { StreamingSetTracker.forLift(direction, config) }
    private val counters = List(UNITS) { DriveImpulseCounter(direction, config) }
    private val gate = CoincidenceGate(windowMs)

    /** A unit's arrival gap being weighed: frames after it are held until they are judged late or lost. */
    private class GapCheck(val fromMs: Long, val resumedMs: Long, val intervalMs: Double) {
        val held = mutableListOf<ImuSample>()
    }

    private val checks = arrayOfNulls<GapCheck>(UNITS)
    private val lastArrivalMs = arrayOfNulls<Long>(UNITS)

    /** Per unit, how far its tracker's stamps run behind arrival, ms: the time judged lost so far. */
    private val clockShiftMs = LongArray(UNITS)

    /** Per unit, the first and last stamps its tracker was fed, frames fed, and how many shared the first. */
    private val firstFedMs = arrayOfNulls<Long>(UNITS)
    private val lastFedMs = LongArray(UNITS)
    private val fedFrames = IntArray(UNITS)
    private val framesAtFirst = IntArray(UNITS)

    /** Per unit, the arrival stamp before which its calls are dropped, after a gap judged lost. */
    private val holdCallsUntilMs = LongArray(UNITS) { Long.MIN_VALUE }
    private val lostGaps = IntArray(UNITS)

    /** How many of each unit's arrival gaps were judged lost frames; index 0 the armed unit. */
    val lostGapsByUnit: List<Int>
        get() = lostGaps.toList()

    /** The peak figures for the reps this counts; see the class KDoc. */
    val meter = ExplosivePeakMeter(direction, massKg, config).also { it.pairWindowMs = windowMs }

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
        lastArrivalMs[unit] = sample.timestampMs
        if (checks[unit] == null && last != null && sample.timestampMs - last > gapCheckMs) {
            checks[unit] = GapCheck(last, sample.timestampMs, intervalMs(unit))
        }
        val check = checks[unit] ?: return process(unit, sample, counts)
        check.held += sample
        val missingMs = (sample.timestampMs - check.fromMs) - check.held.size * check.intervalMs
        val late = missingMs <= LATE_TOLERANCE_MS
        if (!late && sample.timestampMs - check.resumedMs < LOST_AFTER_MS) {
            return Fed(RepCall.Hold, trackers[unit].recentDriveRuns, false)
        }
        checks[unit] = null
        if (!late) {
            clockShiftMs[unit] += missingMs.toLong()
            holdCallsUntilMs[unit] = check.resumedMs + HOLD_AFTER_LOST_MS
            meter.dropRunInProgress(unit)
            lostGaps[unit]++
        }
        var changed = false
        var speak: Fed? = null
        var lastFed: Fed? = null
        for (held in check.held) {
            val fed = process(unit, held, counts)
            changed = changed || fed.peaksChanged
            if (fed.call is RepCall.Speak) speak = fed
            lastFed = fed
        }
        return (speak ?: checkNotNull(lastFed)).copy(peaksChanged = changed)
    }

    /**
     * The unit's frame interval, ms: the span of the stamps its tracker was
     * fed over the frames that arrived after the first stamp, which holds
     * for frames that arrive in bursts sharing a stamp. Until a second of
     * stamps has been fed, the 100 Hz the tracker starts from.
     */
    private fun intervalMs(unit: Int): Double {
        val first = firstFedMs[unit] ?: return NOMINAL_INTERVAL_MS
        val after = fedFrames[unit] - framesAtFirst[unit]
        return if (lastFedMs[unit] - first >= RATE_SPAN_MS && after > 0) {
            (lastFedMs[unit] - first).toDouble() / after
        } else {
            NOMINAL_INTERVAL_MS
        }
    }

    private fun process(unit: Int, sample: ImuSample, counts: Boolean): Fed {
        val shift = clockShiftMs[unit]
        val stampMs = sample.timestampMs - shift
        if (firstFedMs[unit] == null) firstFedMs[unit] = stampMs
        if (stampMs == firstFedMs[unit]) framesAtFirst[unit]++
        lastFedMs[unit] = stampMs
        fedFrames[unit]++
        val tracker = trackers[unit]
        val live = tracker.feed(if (shift == 0L) sample else sample.copy(timestampMs = stampMs))
        val peaksChanged = meter.feedFrame(unit, sample.timestampMs, live.elapsedS, live.accelMps2 * driveSign)
        val call = if (counts) count(unit, live, sample.timestampMs) else RepCall.Hold
        return Fed(call, tracker.recentDriveRuns, peaksChanged)
    }

    private fun count(unit: Int, live: LiveSetState, timestampMs: Long): RepCall {
        val own = counters[unit].feed(live, timestampMs) as? RepCall.Speak ?: return RepCall.Hold
        if (timestampMs < holdCallsUntilMs[unit]) return RepCall.Hold
        unitCalls[unit]++
        val pairedRep = gate.admit(unit, own.atTimestampMs, called + 1)
        val driveFromMs = own.drive?.let { timestampMs - ((live.elapsedS - it.startS) * MS_PER_S).toLong() }
        if (pairedRep != null) {
            meter.onUnitCall(pairedRep, unit, own.atTimestampMs, driveFromMs)
            return RepCall.Hold
        }
        called++
        meter.onCall(called, own.atTimestampMs)
        meter.onUnitCall(called, unit, own.atTimestampMs, driveFromMs)
        return RepCall.Speak(called, own.atTimestampMs, own.drive)
    }

    companion object {
        /**
         * How far apart, by arrival stamp, two units' calls may be and still be
         * one pull, ms. The widest gap measured between the units' calls on
         * one pull of the 2026-12-04 capture was 53 ms, and the closest two
         * calls of one unit on it and on 2026-12-06 2.579 s apart; chosen
         * against the 2026-12-04 session, not derived.
         */
        const val COINCIDENCE_MS = 1_000L

        /**
         * An arrival gap longer than this on one unit is weighed as late or
         * lost frames, ms. The 2026-12-04 capture's longest gap between one
         * unit's consecutive frames inside a set was 91 ms; chosen against
         * that one session, not derived.
         */
        const val GAP_CHECK_MS = 300L

        /** Frames after a gap that make up all but this much of it at the unit's rate were late, not lost; ms. */
        internal const val LATE_TOLERANCE_MS = 100L

        /** How long after frames resume a gap not yet made up is judged lost, ms. */
        internal const val LOST_AFTER_MS = 250L

        /** How long after frames resume, past a gap judged lost, that unit's calls are dropped, ms. */
        internal const val HOLD_AFTER_LOST_MS = 1_000L

        private const val NOMINAL_INTERVAL_MS = 10.0
        private const val MS_PER_S = 1_000.0
        private const val RATE_SPAN_MS = 1_000L

        private const val UNITS = 2
    }
}
