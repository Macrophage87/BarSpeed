package com.macrophage.barspeed.dsp

import com.macrophage.barspeed.model.ImuSample
import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.math.abs

/**
 * One rep's live peak figures on an explosive pull, from every unit that saw
 * it: the MEAN across units, and how far they disagree as +/- percent of it.
 *
 * [velocitySpreadPct] and [powerSpreadPct] are half the units' difference over
 * their mean, x100, so "1000 W +/- 8 %" is two units reading 920 and 1080. Null
 * where only one unit saw the rep: there is nothing to compare it with, which
 * is not the same as agreement.
 */
data class ExplosivePeak(
    val velocityMps: Double,
    val velocitySpreadPct: Double?,
    /** Null where no bar mass was known; see [ExplosivePeakMeter]. */
    val powerW: Double?,
    val powerSpreadPct: Double?,
    /** How many units the figures come from: 1 or 2. */
    val units: Int,
)

/**
 * One rep's [ExplosivePeak] as the set ended, stored with the set so the export
 * can publish what the lifter saw as the set ended beside the batch analysis's
 * own per-rep figures (owner, 2026-12-04: "include the live power figures.
 * That way we can see how well they compare with post-hoc data"). The spoken
 * figure was read at the call and can differ where a unit's drive closed
 * after it; the cue row holds what was said.
 *
 * [rep] is the rep's 1-based place in the set's count, taps included, so a
 * rep the lifter added with `+1 REP` -- which has no figure and is not stored
 * -- leaves a gap in the numbering rather than shifting the reps after it.
 * Stored inside `SetAnalysis` for `liveCountTrusted`'s reason: a column and
 * a database version are not spent on it.
 */
@Serializable
data class LivePeak(
    val rep: Int,
    val velocityMps: Double,
    val velocitySpreadPct: Double? = null,
    val powerW: Double? = null,
    val powerSpreadPct: Double? = null,
    val units: Int,
)

/**
 * Live peak velocity and peak power per rep on an explosive pull, from BOTH
 * units, shown on every rep even where they disagree (the owner's ruling,
 * 2026-12-04: "We should have those numbers even if off"). The disagreement
 * is shown beside each figure rather than used to withhold it.
 *
 * ## What it measures
 *
 * Each unit runs its own [StreamingSetTracker], only for the drive-frame
 * acceleration it publishes. A RUN is a stretch of frames whose acceleration
 * is above zero; its velocity is the integral over the run from zero, and the
 * fastest run's maximum is what is shown as PEAK VELOCITY. That is the
 * velocity GAINED over one positive run, which is the bar's peak velocity only
 * where the pull starts from rest and its acceleration never touches zero.
 * A frame at or below zero inside the pull -- a clean's transition between
 * first and second pull can be one -- closes the run and starts the next from
 * zero, so the figure is the faster pull's gain and UNDER-STATES the peak.
 * Integrating through the dip instead was tried on the owner's 2026-12-04
 * clean pulls, replayed: it changed most reps by under 0.1 m/s, raised the
 * units' disagreement on set 5 rep 1 from 3 % to 28 %, and moved one
 * single-unit rep (set 4 rep 2) from 1.12 to 2.29 m/s. No reference device
 * says which is right, so it was not taken. A pull that does not start from
 * rest -- touch-and-go, or a bar re-pulled on its way down -- is the opposite
 * case: where the acceleration stays above zero from the catch into the
 * drive, arresting the descent opens the same run the drive continues, so
 * the figure adds the speed the bar was lowered at and OVER-states. Nothing
 * here measures how often. PEAK POWER is the
 * maximum over the same run of `m * (g + a) * v` -- the force on the bar times
 * its speed -- with `m` the set's bar load. This is bar power: the lifter's own
 * body mass is not in it, and on a bodyweight lift the caller passes no mass.
 *
 * The integral is short and restarts at every run, so it does not carry the drift of the live integrator the
 * displacement cap guards. It is still uncorrected: on the owner's 2026-12-04
 * clean pulls, replayed, the two units on one bar disagreed by up to about
 * 1 m/s on single reps, which is what the spread is there to show. No figure
 * here has been compared with a reference device.
 *
 * ## Which run is a rep's
 *
 * A bar is made at each call of the live counter -- on an explosive pull that
 * declares no mount, each rep [ExplosivePullCounter] counts from either
 * unit, at the counted call's stamp -- at its ARRIVAL stamp, since
 * the two units' reconstructed clocks start at different frames. For each unit
 * it is the fastest positive run that ended within [LOOKBACK_MS] before the
 * call, or [SLACK_MS] after it -- the slack for the other unit's frames, which
 * arrive in bursts. The live counter calls at a brake, and on the owner's
 * 2026-12-04 clean pulls, replayed, that came 0.1 to 0.3 s after the drive,
 * so the drive's run had closed and the catch's had not. Runs already given to an earlier bar are not reused.
 *
 * Figures are worked out when read, so a bar whose second unit's run closes
 * after the call fills in once it does; [feed] says when that may have
 * happened.
 */
class ExplosivePeakMeter(
    direction: LiftDirection,
    private val massKg: Double?,
    config: DspConfig = DspConfig(),
) {
    private val gravity = config.gravityMps2

    /** Whether there is a bar mass to compute power from; false on a bodyweight lift. */
    val measuresPower: Boolean = massKg != null && massKg > 0.0

    private val driveSign = direction.sensorToLifter * direction.concentricSign
    private val units = List(UNIT_COUNT) { UnitMeter(StreamingSetTracker.forLift(direction, config)) }

    /**
     * One rep. [sensorRep] is its place among the sensor's calls, null on a
     * tap; [unitAtMs] is, per unit, the stamp of that unit's own call on this
     * rep where [onUnitCall] has said one. Where no unit's call has been said,
     * each unit's run is looked for around [atMs]; where any has, each unit
     * that called is looked for around its own call, and a unit that has not
     * called is given its run ending within [PAIR_RUN_MS] of a calling
     * unit's while its call may still pair ([pairWindowMs] after [atMs]),
     * and none after.
     */
    private class Bar(val atMs: Long?, val fromSensor: Boolean, val sensorRep: Int? = null) {
        val unitAtMs = arrayOfNulls<Long>(UNIT_COUNT)
    }

    private val bars = mutableListOf<Bar>()

    /**
     * How long after a counted call the other unit's call may still pair
     * with it, ms; set by the two-unit counter, 0 on one stream.
     */
    internal var pairWindowMs: Long = 0L
    private var latestMs = Long.MIN_VALUE
    private var sensorCalls = 0

    /** One entry per rep, in the order the count reached them; null where there is no figure. */
    val figures: List<ExplosivePeak?>
        get() {
            val claimed = Array(UNIT_COUNT) { Long.MIN_VALUE }
            return bars.map { bar -> bar.atMs?.let { figureAt(bar, it, claimed) } }
        }

    /**
     * The mean over the reps that have a figure, each field over the reps
     * carrying it, or null with none. The spreads are the reps' own spreads
     * averaged, not a spread of the reps against each other.
     * [ExplosivePeak.units] here is the most units any averaged rep had; no
     * reader uses it.
     */
    val average: ExplosivePeak?
        get() {
            val shown = figures.filterNotNull().ifEmpty { return null }
            val powers = shown.mapNotNull { it.powerW }
            return ExplosivePeak(
                velocityMps = shown.map { it.velocityMps }.average(),
                velocitySpreadPct = shown.mapNotNull { it.velocitySpreadPct }.ifEmpty { null }?.average(),
                powerW = powers.ifEmpty { null }?.average(),
                powerSpreadPct = shown.mapNotNull { it.powerSpreadPct }.ifEmpty { null }?.average(),
                units = shown.maxOf { it.units },
            )
        }

    /**
     * [figures] as they stand, for the set's record: one [LivePeak] per rep
     * that has a figure, numbered by its place in the count. Read as the set
     * ends, when every unit's run for the last rep has closed or never will.
     */
    fun recorded(): List<LivePeak> = figures.mapIndexedNotNull { i, peak ->
        peak?.let {
            LivePeak(i + 1, it.velocityMps, it.velocitySpreadPct, it.powerW, it.powerSpreadPct, it.units)
        }
    }

    /**
     * One frame from unit [unit] (0 the armed unit, 1 the other). True when a
     * run just closed while bars exist -- a figure may have changed.
     */
    fun feed(unit: Int, sample: ImuSample): Boolean {
        val live = units[unit].tracker.feed(sample)
        return feedFrame(unit, sample.timestampMs, live.elapsedS, live.accelMps2 * driveSign)
    }

    /**
     * [feed] past the tracker: one frame of unit [unit]'s DRIVE-frame
     * acceleration [driveAccelMps2] at reconstructed time [elapsedS] and arrival
     * stamp [timestampMs]. Internal so a test can draw frames.
     */
    internal fun feedFrame(unit: Int, timestampMs: Long, elapsedS: Double, driveAccelMps2: Double): Boolean {
        latestMs = maxOf(latestMs, timestampMs)
        return units[unit].feed(timestampMs, elapsedS, driveAccelMps2) && bars.isNotEmpty()
    }

    /** The live counter spoke the running total [count] at arrival stamp [atMs]. */
    fun onCall(count: Int, atMs: Long) {
        while (sensorCalls < count - 1) {
            bars += Bar(null, fromSensor = true)
            sensorCalls++
        }
        if (count <= sensorCalls) return
        bars += Bar(atMs, fromSensor = true, sensorRep = count)
        sensorCalls++
    }

    /**
     * Unit [unit]'s own call on the sensor's rep [rep], at arrival stamp
     * [atMs]: that unit's run for the rep is looked for around this stamp
     * rather than around the counted call's. `ExplosivePullCounter` says it
     * for both units' calls, the one that counted and the one paired with it.
     */
    internal fun onUnitCall(rep: Int, unit: Int, atMs: Long) {
        bars.lastOrNull { it.sensorRep == rep }?.unitAtMs?.set(unit, atMs)
    }

    /** Unit [unit]'s frames were judged lost: its run in progress is dropped; runs already closed are kept. */
    internal fun dropRunInProgress(unit: Int) {
        units[unit].restart()
    }

    /** One `+1 REP` tap: a rep with no figure. */
    fun onCorrection() {
        bars += Bar(null, fromSensor = false)
    }

    /** The live counter was rebuilt and restarts at 0; the taps are kept, as `LiveRepFigures` keeps them. */
    fun onRebuild() {
        bars.removeAll { it.fromSensor }
        sensorCalls = 0
    }

    private fun figureAt(bar: Bar, barAtMs: Long, claimed: Array<Long>): ExplosivePeak? {
        fun pick(i: Int, fromMs: Long, toMs: Long): Run? = units[i].runs
            .filter { it.endMs > claimed[i] && it.endMs > fromMs && it.endMs <= toMs }
            .maxByOrNull { it.peakMps }
            ?.also { claimed[i] = it.endMs }
        val ownCalls = bar.unitAtMs.any { it != null }
        val chosen = units.indices.map { i ->
            val own = bar.unitAtMs[i]
            when {
                own != null -> pick(i, own - LOOKBACK_MS, own + SLACK_MS)
                !ownCalls -> pick(i, barAtMs - LOOKBACK_MS, barAtMs + SLACK_MS)
                else -> null
            }
        }.toMutableList()
        val anchorMs = chosen.firstNotNullOfOrNull { it?.endMs }
        if (anchorMs != null && latestMs - barAtMs <= pairWindowMs) {
            units.indices.filter { bar.unitAtMs[it] == null && ownCalls }.forEach { i ->
                chosen[i] = pick(i, anchorMs - PAIR_RUN_MS - 1, anchorMs + PAIR_RUN_MS)
            }
        }
        val runs = chosen.filterNotNull()
        if (runs.isEmpty()) return null
        val powers = runs.mapNotNull { it.peakW }.takeIf { it.size == runs.size }
        return ExplosivePeak(
            velocityMps = runs.map { it.peakMps }.average(),
            velocitySpreadPct = spread(runs.map { it.peakMps }),
            powerW = powers?.average(),
            powerSpreadPct = powers?.let(::spread),
            units = runs.size,
        )
    }

    private inner class UnitMeter(val tracker: StreamingSetTracker) {
        val runs = ArrayDeque<Run>()
        private var prevS = Double.NaN
        private var v = 0.0
        private var peakMps = 0.0
        private var peakW = 0.0

        fun feed(timestampMs: Long, elapsedS: Double, a: Double): Boolean {
            val dt = if (prevS.isNaN()) 0.0 else elapsedS - prevS
            prevS = elapsedS
            if (a > 0.0) {
                v += a * dt
                peakMps = maxOf(peakMps, v)
                peakW = maxOf(peakW, (massKg ?: 0.0) * (gravity + a) * v)
                return false
            }
            if (v <= 0.0) return false
            val kept = peakMps >= MIN_RUN_MPS
            if (kept) runs.addLast(Run(timestampMs, peakMps, peakW.takeIf { massKg != null && massKg > 0.0 }))
            if (runs.size > RUN_RING) runs.removeFirst()
            v = 0.0
            peakMps = 0.0
            peakW = 0.0
            return kept
        }

        fun restart() {
            prevS = Double.NaN
            v = 0.0
            peakMps = 0.0
            peakW = 0.0
        }
    }

    private data class Run(val endMs: Long, val peakMps: Double, val peakW: Double?)

    companion object {
        /** How far before a call a unit's drive may have ended, ms. */
        const val LOOKBACK_MS = 1_500L

        /** How far after a call the other unit's drive may be seen to end, ms. */
        const val SLACK_MS = 150L

        /**
         * How far apart two units' runs on one pull may end and be averaged
         * before the second unit has called, ms. On the 2026-12-04 capture
         * the runs the recorded figures average ended at most 160 ms apart,
         * and the spoken figure is pinned to hold within 100 ms of lag
         * between the units; chosen against that one session, not derived.
         */
        const val PAIR_RUN_MS = 260L

        /** A positive run reaching less than this is jitter, not a pull, and is not kept; m/s. */
        const val MIN_RUN_MPS = 0.2

        private const val UNIT_COUNT = 2
        private const val RUN_RING = 256

        private fun spread(values: List<Double>): Double? {
            if (values.size < 2) return null
            val mean = values.average()
            if (mean <= 0.0) return null
            return (values.max() - values.min()) / 2.0 / abs(mean) * 100.0
        }
    }
}

/**
 * The in-set words for [ExplosivePeak]: written here, where a test can read
 * them, rather than in the composable that draws them.
 */
object ExplosivePeakText {
    /**
     * The line under the headline. With a power figure the headline is the
     * power, so this is its spread, labelled `W`, and the velocity with its
     * own; without one the headline is the velocity and this is its spread
     * alone, labelled `m/s`. "one sensor" in place of a spread where only one
     * unit saw the rep.
     */
    fun repLine(peak: ExplosivePeak): String {
        val velocity = "${mps(peak.velocityMps)} m/s${pct(peak.velocitySpreadPct)}"
        return when {
            peak.powerW != null -> "${labelled("W", peak.powerSpreadPct)} · $velocity"
            else -> labelled("m/s", peak.velocitySpreadPct)
        }
    }

    private fun labelled(unit: String, spread: Double?) =
        spread?.let { "$unit ${String.format(Locale.US, "±%.0f%%", it)}" } ?: "one sensor"

    /** The average over [reps] reps: power first where there is one. */
    fun averageLine(average: ExplosivePeak, reps: Int): String {
        val velocity = "${mps(average.velocityMps)} m/s${pct(average.velocitySpreadPct)}"
        val power = average.powerW?.let { "${String.format(Locale.US, "%.0f", it)} W${pct(average.powerSpreadPct)} · " }
        return "Avg of $reps: ${power.orEmpty()}$velocity"
    }

    private fun mps(v: Double) = String.format(Locale.US, "%.2f", v)

    private fun pct(spread: Double?) = spread?.let { String.format(Locale.US, " ±%.0f%%", it) }.orEmpty()

    /**
     * What is said after a rep's call: its peak power rounded to the nearest
     * 10 W, as `"1150 watts"`, or null where the rep has no power figure --
     * no figure yet, a bodyweight lift, or a `+1 REP` tap. The word is spoken
     * and written to the cue track as one row, so the row is never a bare
     * number and cannot be read as a rep count or a tempo digit. One figure,
     * no spread: the lifter hears the mean and reads the spread on screen.
     */
    fun spoken(peak: ExplosivePeak?): String? {
        val watts = peak?.powerW ?: return null
        return "${Math.round(watts / SPOKEN_STEP_W) * SPOKEN_STEP_W} watts"
    }

    private const val SPOKEN_STEP_W = 10L
}
