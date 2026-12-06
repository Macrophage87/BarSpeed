package com.macrophage.barspeed.dsp

import com.macrophage.barspeed.model.ExerciseDef
import com.macrophage.barspeed.model.StartPhase
import kotlin.math.abs

internal enum class RunType { UP, DOWN, STILL }

/** The plane a movement travels in; see `PlanExerciseDef.plane`. */
enum class MovementPlane { VERTICAL, HORIZONTAL }

internal data class Run(val type: RunType, val startIdx: Int, val endIdx: Int)

/**
 * How a lift moves, as two independent facts the plan declares (see
 * `PlanExerciseDef.start` / `.concentric`):
 *
 * - [startsWith] — which PHASE comes first (eccentric for a squat, concentric
 *   for a press off the rack).
 * - [concentricUp] — which DIRECTION the drive moves (up for almost everything,
 *   down for leg curls and pulldowns).
 *
 * Both are needed: they decide which run type opens a rep, which velocity sign
 * counts as the drive, and whether the pause between phases is at the top or
 * the bottom.
 */
data class LiftDirection(
    val startsWith: StartPhase = StartPhase.ECCENTRIC,
    val concentricUp: Boolean = true,
    /** Sensor moves opposite to the lifter's load (cable stack) — see [ExerciseDef.sensorInverted]. */
    val sensorInverted: Boolean = false,
    /** Lifter-side travel per unit of sensor travel. */
    val travelRatio: Double = 1.0,
    /**
     * The plane the LIFTER moves in — vertical by default, horizontal for
     * seated rows and chest-press machines. Note this is not necessarily the
     * plane the SENSOR moves in: see [sensorOnStack].
     */
    val plane: MovementPlane = MovementPlane.VERTICAL,
    /**
     * True when the sensor rides a cable weight stack. The stack travels
     * VERTICALLY however the lifter moves, so a seated row measured off the
     * stack is a vertical measurement of a horizontal exercise.
     */
    val sensorOnStack: Boolean = false,
    /**
     * The lift is a squat, [ExerciseDef.isSquat]. Not geometry: it is read
     * only by `LiveRepCounters.forCounted`, to choose the live rep counter,
     * and nothing that measures a rep looks at it.
     */
    val squat: Boolean = false,
    /**
     * The lift is an explosive pull off the floor, [ExerciseDef.isExplosivePull].
     * Not geometry either: read only by `LiveRepCounters.forCounted`, as
     * [squat] is.
     */
    val explosivePull: Boolean = false,
    /**
     * The explosive pull is a barbell's, [ExerciseDef.isBarbellPull]. Read
     * only by [LiveRepCounters]: false runs the drive-impulse counter as
     * v0.2.3 did, on one stream with no landing rule.
     */
    val barbellPull: Boolean = false,
) {
    /**
     * The plane to actually measure in. A stack-mounted sensor moves up and
     * down no matter what the lifter is doing, so it is measured vertically
     * and mapped back through [sensorToLifter]; only a sensor travelling WITH
     * a horizontal load is measured horizontally.
     */
    val measuredPlane: MovementPlane
        get() = if (sensorOnStack) MovementPlane.VERTICAL else plane

    /**
     * Horizontal work has no "up": the axis is oriented so the drive is
     * positive, so the drive-direction sign is always +1 there.
     */
    val driveIsPositive: Boolean get() = plane == MovementPlane.HORIZONTAL || concentricUp

    /**
     * Multiplier that maps measured sensor-space vertical motion into the
     * lifter's frame: flipped when the sensor rides the other end of a cable,
     * and scaled when the pulley does not move 1:1.
     */
    val sensorToLifter: Double get() = (if (sensorInverted) -1.0 else 1.0) * travelRatio

    /**
     * True when this geometry describes where ONE UNIT is mounted rather than
     * the lift itself, so it does not transfer to a second unit (#247).
     *
     * The three terms are the ones that would be different for a unit clipped
     * somewhere else on the same machine. [sensorInverted] says this unit
     * moves opposite to the load, [sensorOnStack] says it rides the stack and
     * therefore travels vertically whatever the lifter does, and
     * [travelRatio] scales its travel against the lifter's. [startsWith],
     * [concentricUp] and [plane] are NOT here: which phase opens a rep, which
     * way the lifter drives and which plane the lifter works in are facts
     * about the exercise, and clipping a unit somewhere else does not change
     * any of them.
     *
     * IT IS A PROPERTY OF THE DECLARATION, NOT A READING OF THE HARDWARE.
     * Nothing in this repository records where any unit was mounted; this
     * says only that the declaration names a mount, so a stream from some
     * OTHER unit cannot be assumed to be described by it.
     *
     * FALSE SAYS NOTHING ABOUT A SECOND UNIT. All three terms are read off
     * the declaration the ARMED unit's set carried, so false says that
     * declaration names no mount -- never that a partner unit shares the
     * mount, and never that the partner has none. The mirrored case is
     * real: a cable set declared from the lifter's END is mount-free by these
     * terms, so a fallback onto a partner clipped to the STACK passes THIS
     * gate, and read under the lifter's geometry it publishes the same
     * swapped concentric and eccentric that `FallbackMountGeometryTest`
     * measures in the other direction. Refusing on `analysedUnitFellBack`
     * alone would close it and would also refuse every ordinary two-unit
     * fallback. Since #279 `SetAnalyzer.analyze` closes it where the
     * partner's roll reads ON_STACK, with a MEASUREMENT instead -- the
     * fallen-back unit's own `StackRollSignature` -- because no per-unit
     * mount is on the record; this property is
     * unchanged and still answers only what the declaration names.
     *
     * `travelRatio != 1.0` is an exact comparison against the type default on
     * purpose. The value is whatever a plan declared or the app seeded, never
     * a measurement, so there is no tolerance to carry.
     */
    val mountSpecific: Boolean get() = sensorOnStack || mountSpecificBesidesStack

    /**
     * The mount terms OTHER than the stack: [sensorInverted] and
     * [travelRatio]. Issue #280.
     *
     * Split out of [mountSpecific] -- which is now `sensorOnStack ||` this, the
     * same expression -- because exactly one of the three terms can be
     * MEASURED. `StackRollSignature` reads a stream's roll and answers "this
     * unit rode the load" or "it did not"; nothing anywhere reads whether a
     * unit moved opposite to the load or through a pulley that does not travel
     * 1:1. So a caller holding a measurement for the stack term and none for
     * the other two has to ask about them separately, and this is the half a
     * measurement CANNOT settle.
     *
     * No built-in exercise carries `sensorInverted` or a ratio, so a plan is
     * the only thing that makes this true -- but not only by declaring one of
     * them. Since #317 a plan that resolves a set onto the stack with its drive
     * going down in the vertical plane, and omits `sensorInverted`, resolves
     * it true (`SetGeometryPolicy.stackInversion`), so this is true on a
     * pushdown, pulldown or leg curl whose plan named no inversion. The
     * sentence that stood here -- "True only where a PLAN declared one of
     * them" -- is deleted. Since #323 the analysis at the end of a set whose
     * stack mount came from the stack table keeps that inversion only where
     * the analysed unit's own roll says it rode the stack
     * (`SetGeometryPolicy.analysedUnder`), so there this is true only on such
     * a unit; under a plan that wrote `sensorOnStack` true it stands whatever
     * the roll (plan 1.14, #327). The live tracker, built before any roll
     * exists, reads the rule as resolved on either. The sentence that stood here -- "still not a
     * measurement ... nothing reads a stream to answer it" -- is deleted.
     *
     * `travelRatio != 1.0` is an exact comparison against the type default,
     * for [mountSpecific]'s reason: the value is declared or seeded, never
     * measured, so there is no tolerance to carry.
     */
    val mountSpecificBesidesStack: Boolean get() = sensorInverted || travelRatio != 1.0

    /**
     * This declaration as it applies to a unit MEASURED to be [onStack] or not
     * (#280).
     *
     * The stack term is replaced by what was measured and nothing else moves.
     * A named function rather than a `copy` at the call site because the call
     * site is `RecordViewModel`, where no test on the CI path can reach it, and
     * because the result is only usable under a condition this function cannot
     * check: [mountSpecificBesidesStack] must be false, or what comes back
     * still carries a mount term nothing measured.
     * `LiveFallbackPolicy` is what checks it, and `LiftDirectionTest` pins both
     * halves.
     *
     * IT IS NOT A MEASUREMENT AND MAKES NONE. `onStack` is the caller's, from
     * `StackRollSignature`, which reads a STREAM's roll and observes no magnet,
     * no stack and no lifter.
     */
    fun forMeasuredMount(onStack: Boolean): LiftDirection =
        if (onStack == sensorOnStack) this else copy(sensorOnStack = onStack)

    /** True when every rep opens with a downward movement. */
    val startsAtTop: Boolean get() = (startsWith == StartPhase.ECCENTRIC) == concentricUp

    /** +1 when the drive moves up, -1 when it moves down; multiplies world-vertical velocity. */
    val concentricSign: Double get() = if (driveIsPositive) 1.0 else -1.0

    internal val concentricRun: RunType get() = if (driveIsPositive) RunType.UP else RunType.DOWN

    internal val eccentricRun: RunType get() = if (driveIsPositive) RunType.DOWN else RunType.UP
}

/** The two declared direction properties of an exercise, as the DSP consumes them. */
fun ExerciseDef.liftDirection(): LiftDirection = LiftDirection(
    startsWith = startsWith,
    concentricUp = concentricUp,
    sensorInverted = sensorInverted,
    travelRatio = travelRatio,
    plane = if (horizontal) MovementPlane.HORIZONTAL else MovementPlane.VERTICAL,
    sensorOnStack = sensorOnStack,
    squat = isSquat,
    explosivePull = isExplosivePull,
    barbellPull = isBarbellPull,
)

/** One segmented rep, expressed as index spans into the [VelocitySeries]. */
data class RepSpan(
    val eccStartIdx: Int,
    val eccEndIdx: Int,
    val conStartIdx: Int,
    val conEndIdx: Int,
    /**
     * Stillness between this rep's two movement phases -- the turnaround, and
     * the only stationary interval the rep's own phase boundaries contain.
     *
     * Null when the rep was counted on the drive alone: there is no second
     * phase, so there is no interval between two of them. Never 0.0, which
     * would read as a turnaround the lifter took no time over.
     */
    val turnaroundPauseS: Double?,
    /**
     * False when no eccentric run was detectable and the rep was counted on the
     * drive alone — the eccentric span is then a placeholder and its duration
     * and velocity must be reported as unknown, never as zero.
     */
    val hasEccentric: Boolean = true,
)

/**
 * Rep segmentation via run classification: each sample is moving-up, moving-down,
 * or still (velocity dead-band); movement runs that are too short or too slow are
 * merged into stillness; qualifying down+up (or up+down) pairs form reps.
 *
 * KNOWN LIMITATION: phase boundaries land where |v| crosses the dead-band, and
 * a slow phase ramps through that band slowly, so reported phase seconds run
 * short on slow tempo work and should not be read as the athlete's timing.
 * HOW MUCH is not established. This note used to say the clip grows with the
 * prescribed duration, "measured at 0.37 / 0.91 / 1.36 s lost on 2 / 3 / 4 s
 * eccentrics in field data"; issue #47 could not reproduce that from any
 * committed capture. At `1613288` it measured an implied clip of 0.207 s and
 * 0.905 s on two 3 s captures and 0.397-0.700 s on two 2 s ones -- as much
 * spread within one prescribed duration as between them -- and the corpus
 * holds no 4 s capture. Synthetic sets, where duration is set by
 * construction, do clip more on longer phases (#47's grid: 0.030 s at 1 s to
 * 0.828 s at 5 s), but a synthetic pause is a true still period and a
 * loaded turnaround is not. Relayed from #47, not re-measured here. #47's
 * own diagnosis -- a 0.43 s eccentric read off a lowering of about 5 s,
 * which at this tree reads null concentric-first and 2.46 s eccentric-first
 * (FieldDataRegressionTest) -- also names a failure mode other than
 * dead-band clipping, so this note is not the only way a phase reads short.
 */
object RepSegmenter {
    /** [segmentDetailed]'s result: the spans, and the census of how they were arrived at. */
    data class Segmentation(val spans: List<RepSpan>, val census: SegmentationCensus)

    fun segment(
        series: VelocitySeries,
        direction: LiftDirection = LiftDirection(),
        config: DspConfig = DspConfig(),
    ): List<RepSpan> = segmentDetailed(series, direction, config).spans

    fun segment(series: VelocitySeries, startsWith: StartPhase, config: DspConfig = DspConfig()): List<RepSpan> =
        segment(series, LiftDirection(startsWith), config)

    /**
     * [segment], plus the counts a caller needs to say why the span list came
     * back empty. Issue #138.
     *
     * This is the only implementation; [segment] delegates to it and discards
     * the census. There is deliberately no second walk over the series, so the
     * counts describe the run that produced the spans rather than a
     * reconstruction of it.
     */
    fun segmentDetailed(
        series: VelocitySeries,
        direction: LiftDirection = LiftDirection(),
        config: DspConfig = DspConfig(),
    ): Segmentation {
        // The limits are converted into the frame this series is actually in
        // before any of them is applied. `SetAnalyzer.analyze` hands the
        // segmenter a series already multiplied by `sensorToLifter`, and
        // DspConfig's limits are sensor-frame numbers; applying them
        // unconverted let a declared pulley ratio decide the rep count.
        // Issue #70.
        val thresholds = RunThresholds.forSeriesMappedToLifter(config, direction)
        val classified = classifyRunsDetailed(series, thresholds)
        val paired = pairRuns(classified.runs, classified.beforeDemotion, series, direction, thresholds)
        return Segmentation(
            paired.spans,
            SegmentationCensus(
                movementRuns = classified.movementRuns,
                overDisplacementCap = classified.overDisplacementCap,
                belowStartThreshold = classified.belowStartThreshold,
                shorterThanMinPhase = classified.shorterThanMinPhase,
                qualifyingRuns = classified.runs.count { it.type != RunType.STILL },
                pairsBelowMinRom = paired.pairsBelowMinRom,
                spans = paired.spans.size,
            ),
        )
    }

    /** [classifyRunsDetailed]'s result. */
    internal data class ClassifiedRuns(
        val runs: List<Run>,
        val movementRuns: Int,
        val overDisplacementCap: Int,
        val belowStartThreshold: Int,
        val shorterThanMinPhase: Int,
        /**
         * The movement runs as the dead band alone cut them, BEFORE any
         * demotion -- every contiguous stretch of samples outside
         * [RunThresholds.pauseBandMps], STILL stretches excluded.
         *
         * [runs] is what survived the peak, duration and displacement gates;
         * this is what was there to survive them. [pairEccentricFirst] reads
         * it to ask whether a lowering HAPPENED, which is a different question
         * from whether the lowering qualified as a phase, and only this list
         * can answer it: a demoted run is indistinguishable from stillness in
         * [runs].
         */
        val beforeDemotion: List<Run>,
    )

    internal fun classifyRuns(series: VelocitySeries, thresholds: RunThresholds): List<Run> =
        classifyRunsDetailed(series, thresholds).runs

    internal fun classifyRunsDetailed(series: VelocitySeries, thresholds: RunThresholds): ClassifiedRuns {
        val v = series.velocityMps
        val n = series.size
        val rawTypes =
            IntArray(n) {
                when {
                    v[it] > thresholds.pauseBandMps -> 1
                    v[it] < -thresholds.pauseBandMps -> -1
                    else -> 0
                }
            }
        // Collect contiguous runs.
        val runs = mutableListOf<Run>()
        var start = 0
        for (i in 1..n) {
            if (i == n || rawTypes[i] != rawTypes[start]) {
                val type =
                    when (rawTypes[start]) {
                        1 -> RunType.UP
                        -1 -> RunType.DOWN
                        else -> RunType.STILL
                    }
                runs += Run(type, start, i - 1)
                start = i
            }
        }
        // Demote movement runs that never exceed the start threshold, are too
        // brief, or displace implausibly far (unanchored drift, not a lift).
        //
        // The three counts below are taken WHILE this runs, for #138's
        // diagnosis, and are independent: a run failing two terms is counted
        // under both, because the demotion is one three-way `||` and nothing
        // here attributes it to a single cause. They change no verdict.
        var movementRuns = 0
        var overDisplacementCap = 0
        var belowStartThreshold = 0
        var shorterThanMinPhase = 0
        val demoted =
            runs.map { run ->
                if (run.type == RunType.STILL) {
                    run
                } else {
                    movementRuns++
                    val duration = series.timeS[run.endIdx] - series.timeS[run.startIdx]
                    val peak = (run.startIdx..run.endIdx).maxOf { abs(v[it]) }
                    val disp = displacement(series, run.startIdx, run.endIdx)
                    if (peak < thresholds.startThresholdMps) belowStartThreshold++
                    if (duration < thresholds.minPhaseS) shorterThanMinPhase++
                    if (disp > thresholds.maxRunDisplacementM) overDisplacementCap++
                    if (peak < thresholds.startThresholdMps || duration < thresholds.minPhaseS ||
                        disp > thresholds.maxRunDisplacementM
                    ) {
                        run.copy(type = RunType.STILL)
                    } else {
                        run
                    }
                }
            }
        // Merge adjacent STILL runs.
        val merged = mutableListOf<Run>()
        for (run in demoted) {
            val last = merged.lastOrNull()
            if (last != null && last.type == RunType.STILL && run.type == RunType.STILL) {
                merged[merged.size - 1] = last.copy(endIdx = run.endIdx)
            } else {
                merged += run
            }
        }
        return ClassifiedRuns(
            merged,
            movementRuns,
            overDisplacementCap,
            belowStartThreshold,
            shorterThanMinPhase,
            runs.filter { it.type != RunType.STILL },
        )
    }

    /** [pairRuns]'s result: the spans, and how many pairs the [RunThresholds.minRomM] floor discarded. */
    private data class Paired(val spans: List<RepSpan>, val pairsBelowMinRom: Int)

    private fun pairRuns(
        runs: List<Run>,
        beforeDemotion: List<Run>,
        series: VelocitySeries,
        direction: LiftDirection,
        thresholds: RunThresholds,
    ): Paired = if (direction.startsWith == StartPhase.ECCENTRIC) {
        pairEccentricFirst(runs, beforeDemotion, series, direction, thresholds)
    } else {
        pairConcentricFirst(runs, series, direction, thresholds)
    }

    /**
     * Ecc-first lifts: a rep is a qualifying eccentric+concentric pair, or a
     * drive whose lowering was MEASURED but never qualified as a phase.
     *
     * The pair requirement is what kills walkout and re-rack bumps, and it is
     * kept. What it also killed was a whole class of real rep, and the shape
     * that produces one is MEASURED, not reasoned. On all four captures this
     * fallback moves, the lowering QUALIFIED as a phase and was consumed by a
     * pair whose DRIVE fell under [RunThresholds.minRomM] -- 0.096, 0.046,
     * 0.025 and 0.064 m against a 0.10 m floor. The run the lifter's real
     * drive is in comes AFTER that fragment, and its lowering is already
     * spent, so there is nothing left to pair it with. The rep was then
     * deleted, with no marker, while the SAME rep under [pairConcentricFirst]
     * is published on the drive alone. Which of the two happened was decided
     * by nothing but the phase the plan declared the set opens with.
     *
     * A lowering DEMOTED for failing [RunThresholds.startThresholdMps]
     * outright reaches this branch by the same route, and NO COMMITTED
     * CAPTURE SHOWS THAT SHAPE. An earlier draft of this note gave it as the
     * mechanism, and named a prescribed 3 s or 4 s lowering as where it bites,
     * on the strength of this object's KNOWN LIMITATION note measuring
     * dead-band clipping grow with the prescribed duration. That clipping is
     * real and it is not what fires here; the claim is withdrawn rather than
     * softened. `SlowEccentricFallbackTest` constructs BOTH shapes, and says
     * which of the two the corpus holds.
     *
     * The fallback closes that asymmetry without inheriting the phantom that
     * comes with it. A drive alone is a rep only when the lifter demonstrably
     * lowered first: [loweredSince] asks the PRE-DEMOTION runs whether an
     * eccentric-sign stretch since the last counted rep travelled at least
     * [RunThresholds.minRomM] and no further than
     * [RunThresholds.maxRunDisplacementM]. The three zero-truth captures resolve exactly
     * what they resolved before, which `BatchCueCoverageTest` pins -- a
     * measurement over three captures, and not a statement about what drift
     * or a hand on a rack does in general.
     *
     * NO NEW CONSTANT. The gate reuses `minRomM`, `maxRunDisplacementM` and
     * the dead band; there is nothing here fitted to this corpus.
     *
     * Measured over the TWENTY-TWO cue-tracked captures the corpus holds at
     * this commit -- the twenty at
     * 2f7efa5f7cbcafec9c1ffcb34afda43ef01d09f9 plus the two this branch adds
     * at "Re-measure the mount gap on the first session holding both mounts":
     * marks matched 165 -> 168 of
     * 190, empty 25 -> 22, and doubled and stray BOTH unchanged at 14 and 22
     * -- every one of the three added spans lands in a window that was empty.
     * Both sides measured by the same scoring code in two worktrees, one at
     * that SHA with these captures dropped onto its classpath and no code from
     * this branch, one here. The three windows are on
     * field-bench-3010-6rep-s37-set05, field-rdl-3010-10rep-s36-set05 and
     * field-backsquat-4011-6rep-s36-set01. This note read "the twenty
     * cue-tracked captures ... 147 -> 150 of 170, empty 23 -> 20, doubled and
     * stray unchanged at 12 and 19"; that corpus is two captures smaller than
     * this one and the figures are re-measured rather than adjusted. See
     * `BatchCueCoverageTest`.
     *
     * ONE OF THE FOUR CLOSES A REAL MISS AND THREE OVERSHOOT. The bench set
     * goes 4 published against 6 counted by hand to 5 against 6; the Romanian
     * deadlift set 5 goes 10 against 10 to 11 against 10, the back squat 8
     * against 6 to 9 against 6, and field-rdl-3010-10rep-s36-set04 also goes
     * 10 against 10 to 11 against 10. Set 4 is the fourth and it is OUTSIDE
     * the scored corpus -- it is in `BatchCueCoverageTest`'s `notScored`,
     * having no committed cue track -- so it fills no window and is pinned in
     * `BlankAnalysisTest` as an unadjudicated cost instead. This note said
     * THREE and TWO; both are corrected here.
     *
     * SIX captures move in all, measured over the whole resource directory
     * rather than over the cue-tracked subset: three inside the scored corpus
     * (bench s37 set05 4 -> 5, rdl s36 set05 10 -> 11, back squat s36 set01
     * 8 -> 9) and three outside it (rdl s36 set04 10 -> 11,
     * field-rdl-wrapping-s36-set05 10 -> 11, and
     * field-inclinepress-3010-12rep-s38-set02 11 -> 13 against 12 counted by
     * hand). Both sides measured by the same scratch harness in two
     * worktrees -- one at 40e27afa2b01d6f8006ed5b39c85a96eaf2a70e8 with this
     * branch's two IMU captures and their cue tracks dropped onto its
     * classpath and no code from this branch, one here -- run as
     * `./gradlew -PjvmOnly :core:dsp:test --tests
     * com.macrophage.barspeed.dsp.ZzFixRoundTest --rerun-tasks`. The harness
     * is scratch and is not committed. A matched window is not a correct rep
     * count and this fallback does not claim to fix the count.
     *
     * The corpus exercises this FIRING and none of its guards -- no committed
     * capture has an orphan drive under the floor or a lowering between
     * `minRomM` and half of it. On the third guard the note used to say "the
     * largest is 1.809 m against a 2.0 m cap"; that is DELETED. Measured over
     * all forty-two committed captures at this commit, the largest movement
     * run of any kind is 1.982 m, on field-ohp-100hz-bursty, against the same
     * 2.0 m cap -- an upper bound over every run rather than over licensing
     * runs alone, so the guard is still unfired and the margin is 0.018 m and
     * not 0.191 m. `SlowEccentricFallbackTest` builds the cases that do fire
     * it, one threshold deciding each, because a guard nothing can fail reads
     * as coverage.
     */
    private fun pairEccentricFirst(
        runs: List<Run>,
        beforeDemotion: List<Run>,
        series: VelocitySeries,
        direction: LiftDirection,
        thresholds: RunThresholds,
    ): Paired {
        val reps = mutableListOf<RepSpan>()
        var belowMinRom = 0
        var lastCountedEndIdx = 0
        var i = 0
        while (i < runs.size) {
            val first = runs[i]
            if (first.type == direction.concentricRun) {
                // A drive with no eccentric run ahead of it to pair with.
                if (loweredSince(beforeDemotion, series, direction, thresholds, lastCountedEndIdx, first.startIdx)) {
                    if (displacement(series, first.startIdx, first.endIdx) >= thresholds.minRomM) {
                        // The eccentric span is a placeholder and hasEccentric
                        // says so: its duration is unknown, never zero.
                        reps += RepSpan(
                            first.endIdx,
                            first.endIdx,
                            first.startIdx,
                            first.endIdx,
                            turnaroundPauseS = null,
                            hasEccentric = false,
                        )
                        lastCountedEndIdx = first.endIdx
                    }
                }
                i++
                continue
            }
            if (first.type != direction.eccentricRun) {
                i++
                continue
            }
            // Find the matching drive, allowing one STILL run between.
            var j = i + 1
            while (j < runs.size && runs[j].type == RunType.STILL) j++
            if (j >= runs.size || runs[j].type != direction.concentricRun) {
                i++
                continue
            }
            val second = runs[j]
            val turnaroundPauseS = series.timeS[second.startIdx] - series.timeS[first.endIdx]
            if (displacement(series, second.startIdx, second.endIdx) >= thresholds.minRomM) {
                reps += RepSpan(
                    first.startIdx,
                    first.endIdx,
                    second.startIdx,
                    second.endIdx,
                    turnaroundPauseS,
                )
                lastCountedEndIdx = second.endIdx
            } else {
                belowMinRom++
            }
            i = j + 1
        }
        return Paired(reps, belowMinRom)
    }

    /**
     * Did the load come back down between [fromIdx] and [toIdx]?
     *
     * Answered against the runs the dead band cut BEFORE the phase gates ran,
     * because the question is whether the lowering happened at all -- a run
     * demoted for being too slow or too brief has already been erased from the
     * classified list, and that erasure is exactly the case this asks about.
     *
     * TWO of the three demotion reasons are readmitted here and the third is
     * not. Too slow and too brief are readmitted, because a lowering can be
     * both and still be a lowering. Over
     * [RunThresholds.maxRunDisplacementM] is not: that gate's only job is to
     * say the run is unanchored integration drift rather than a lift, and a
     * run it rejected cannot be evidence that the lifter lowered anything.
     * Travel alone will not catch it -- the further the integrator drifts the
     * further past [RunThresholds.minRomM] the run travels -- so the cap has
     * to be asked for by name.
     *
     * The lower bar is [RunThresholds.minRomM] of travel: the same floor a
     * rep's drive must clear, applied to the return. It is deliberately a
     * DISTANCE and not a speed, because a slow eccentric is slow by
     * prescription and fast only by accident.
     *
     * The window is inclusive at the cap, matching `classifyRunsDetailed`,
     * which demotes on a strict `disp > maxRunDisplacementM`: a run sitting
     * exactly on the cap was never called drift and is not called drift here.
     *
     * CORPUS-NEUTRAL when it was added. The sentence that stood here --
     * "the largest travel of any run licensing a drive anywhere in the
     * committed corpus is 1.809 m, on `field-backsquat-4011-6rep-s36-set01`,
     * against a 2.0 m cap" -- is DELETED, as `pairEccentricFirst`'s KDoc
     * deleted its twin for being mis-scoped. It is replaced by the bound that
     * is actually pinned: the largest movement run of ANY kind over all
     * forty-two committed captures is 1.982 m, asserted by
     * `LiveCapCalibrationTest` and `LiveDisplacementCapTest`, so no run of any
     * kind reaches the 2.0 m cap and the margin is 0.018 m. That is an upper
     * bound over every run rather than over licensing runs alone; the
     * licensing subset is not separately measured and no figure is claimed
     * for it here.
     *
     * `pairsBelowMinRom` is NOT incremented for a drive this rejects. That
     * census counts pairs the floor discarded and a drive with no eccentric is
     * not a pair.
     */
    private fun loweredSince(
        beforeDemotion: List<Run>,
        series: VelocitySeries,
        direction: LiftDirection,
        thresholds: RunThresholds,
        fromIdx: Int,
        toIdx: Int,
    ): Boolean = beforeDemotion.any { run ->
        val travel = displacement(series, run.startIdx, run.endIdx)
        run.type == direction.eccentricRun && run.startIdx >= fromIdx && run.endIdx <= toIdx &&
            travel >= thresholds.minRomM && travel <= thresholds.maxRunDisplacementM
    }

    /**
     * Con-first lifts (press, deadlift, leg curl): the DRIVE alone makes the rep
     * — a slow controlled return often never exceeds the run threshold, and
     * requiring a paired return would then drop the whole rep. A following
     * eccentric run, when seen, supplies the eccentric metrics; otherwise the
     * rep is flagged [RepSpan.hasEccentric] = false so the export can say
     * "unknown" rather than invent a zero.
     */
    private fun pairConcentricFirst(
        runs: List<Run>,
        series: VelocitySeries,
        direction: LiftDirection,
        thresholds: RunThresholds,
    ): Paired {
        val reps = mutableListOf<RepSpan>()
        var belowMinRom = 0
        var i = 0
        while (i < runs.size) {
            val con = runs[i]
            if (con.type != direction.concentricRun) {
                i++
                continue
            }
            if (displacement(series, con.startIdx, con.endIdx) < thresholds.minRomM) {
                belowMinRom++
                i++
                continue
            }
            var j = i + 1
            while (j < runs.size && runs[j].type == RunType.STILL) j++
            if (j < runs.size && runs[j].type == direction.eccentricRun) {
                val ecc = runs[j]
                val turnaroundPauseS = series.timeS[ecc.startIdx] - series.timeS[con.endIdx]
                reps += RepSpan(ecc.startIdx, ecc.endIdx, con.startIdx, con.endIdx, turnaroundPauseS)
                i = j + 1
            } else {
                // No detectable return — count the drive; the eccentric is
                // unknown, and so is any turnaround: a turnaround is between
                // two phases and only one of them resolved.
                reps += RepSpan(
                    con.endIdx,
                    con.endIdx,
                    con.startIdx,
                    con.endIdx,
                    turnaroundPauseS = null,
                    hasEccentric = false,
                )
                i = j
            }
        }
        return Paired(reps, belowMinRom)
    }

    internal fun displacement(series: VelocitySeries, startIdx: Int, endIdx: Int): Double {
        var d = 0.0
        for (i in startIdx + 1..endIdx) {
            d += abs(series.velocityMps[i]) * (series.timeS[i] - series.timeS[i - 1])
        }
        return d
    }
}
