package com.macrophage.barspeed.dsp

import com.macrophage.barspeed.model.LiveCounter
import com.macrophage.barspeed.model.LiveCounterPolicy
import com.macrophage.barspeed.model.RepCounter

/**
 * What a live rep counter is, from the caller's side: one published sample in, a
 * [RepCall] out.
 *
 * Four implementations -- [LiveRepCaller], [DriveImpulseCounter],
 * [CycleRepCounter] and [LockoutRepCounter]. The interface exists so `:app` can hold a counter without
 * knowing which one it holds; WHICH one is `LiveCounterPolicy`'s decision, in
 * `:core:model` where a test runs on it.
 */
interface LiveRepCounter {
    /**
     * One live sample: the running total to speak, or [RepCall.Hold].
     *
     * Every implementation takes the tracker's own published state rather than
     * a raw `ImuSample`, so none runs a second integrator over the stream, and
     * each takes the ARRIVAL stamp separately because [LiveSetState] carries the
     * reconstructed clock and a cue has to be written on the arrival one.
     */
    fun feed(live: LiveSetState, timestampMs: Long): RepCall
}

/** Builds the live counter a set runs. */
object LiveRepCounters {
    /** The counter named by [choice]. */
    fun of(
        choice: LiveCounter,
        direction: LiftDirection = LiftDirection(),
        config: DspConfig = DspConfig(),
    ): LiveRepCounter = when (choice) {
        LiveCounter.SEGMENTER -> LiveRepCaller(direction, config)
        LiveCounter.DRIVE_IMPULSE -> DriveImpulseCounter(direction, config)
        LiveCounter.CYCLE -> CycleRepCounter(direction, config)
        LiveCounter.LOCKOUT -> LockoutRepCounter(direction, config)
    }

    /**
     * The counter for a set counted by [counter], or null where no live counter
     * runs on such a set at all.
     *
     * The ONE call `:app` makes. Null is a disarm and not a quiet counter --
     * `LiveCounterPolicy`'s KDoc says why -- so a caller that stores the result
     * has both decisions, which counter and whether there is one, from one pure
     * function instead of an `if` beside a `when`.
     */
    fun forCounted(counter: RepCounter, direction: LiftDirection, config: DspConfig = DspConfig()): LiveRepCounter? =
        LiveCounterPolicy.counterFor(counter, squat = direction.squat, explosivePull = direction.explosivePull)
            ?.let { of(it, direction, landingRuled(direction, config)) }

    /**
     * [config] with the drive-impulse counter's landing rule off where the
     * explosive pull is not a barbell's ([LiftDirection.barbellPull]): a
     * kettlebell or dumbbell snatch or clean counts as v0.2.3 counted it.
     */
    private fun landingRuled(direction: LiftDirection, config: DspConfig): DspConfig =
        if (direction.explosivePull && !direction.barbellPull) {
            config.copy(landingWindowS = NO_LANDING_RULE_S)
        } else {
            config
        }

    /** A negative [DspConfig.landingWindowS]: the landing rule off. */
    private const val NO_LANDING_RULE_S = -1.0

    /**
     * A set's live counters: [bothUnits] where the set counts from both
     * units, and otherwise [single], the one-stream counter -- never both,
     * since both would count every rep twice. Both null is a set no live
     * counter runs on.
     */
    data class ForSet(val single: LiveRepCounter?, val bothUnits: ExplosivePullCounter?)

    /** [bothUnits] first; [forCounted] only where it is null. The one call `SensorRepCounter.begin` makes. */
    fun forSet(
        counter: RepCounter,
        direction: LiftDirection,
        massKg: Double?,
        config: DspConfig = DspConfig(),
    ): ForSet {
        val both = bothUnits(counter, direction, massKg, config)
        return ForSet(if (both != null) null else forCounted(counter, direction, config), both)
    }

    /**
     * The two-unit counter for a set counted by [counter], or null where the
     * set counts from one stream through [forCounted].
     *
     * `LiveCounterPolicy.countsBothUnits` decides it: a barbell's explosive
     * pull that declares no mount a unit could differ in. [massKg] is the bar load the
     * peak meter inside it computes power from, null on a bodyweight lift. A
     * caller that builds this must not also feed a counter from [forCounted],
     * or every rep is counted twice.
     */
    fun bothUnits(
        counter: RepCounter,
        direction: LiftDirection,
        massKg: Double?,
        config: DspConfig = DspConfig(),
    ): ExplosivePullCounter? {
        val choice = LiveCounterPolicy.counterFor(
            counter,
            squat = direction.squat,
            explosivePull = direction.explosivePull,
        )
        return if (LiveCounterPolicy.countsBothUnits(choice, direction.mountSpecific, direction.barbellPull)) {
            ExplosivePullCounter(direction, massKg, config)
        } else {
            null
        }
    }
}
