package com.macrophage.barspeed.model

/**
 * WHICH live counter a sensor-counted set runs.
 *
 * [CountingPolicy] answers who counts -- the sensor, the lifter, the metronome
 * or nobody. This answers the question that only has an answer once the first
 * of those wins: which of the rep detectors in `:core:dsp` the arriving
 * samples are fed to. They are different detectors, not two tunings of one, and
 * a set is fed to exactly one.
 *
 * A type rather than a branch in `RecordViewModel` so that changing the answer
 * is ONE ROW of a `when` with a test on it, visible in a diff and pinned in
 * `LiveCounterPolicyTest`. The alternative -- an `if` at the construction site
 * in `:app` -- is a decision no test on the CI path can reach, which is what
 * `CountingPolicy`'s own KDoc records about the `manualSet` boolean it
 * replaced.
 */
enum class LiveCounter {
    /**
     * `LiveRepCaller`: `RepSegmenter`'s pairing rule, run over the causal
     * velocity `StreamingSetTracker` publishes.
     *
     * The counter every sensor-counted set used from #286 until issue #301, and
     * the counter nothing selects now.
     * It counts a rep from the VELOCITY, so it inherits everything the live
     * integrator does: the ZUPT anchor it may never find, and
     * `DspConfig.maxRunDisplacementM`, which refuses a run it cannot bound.
     * On field-43's three deadlifts that cost ten of fifteen reps.
     */
    SEGMENTER,

    /**
     * `DriveImpulseCounter`: an upward acceleration impulse followed by
     * braking, with no velocity in it at all.
     *
     * Chosen for issue #301 because no integrator, no anchor and no
     * displacement cap can reach it, so the three mechanisms that lost
     * field-43's reps cannot. What it costs instead is measured, not guessed:
     * it under-counts a GRIND (it missed the two slowest pulls of field-43's
     * 102 kg set), and on stack and machine captures its sensor-frame
     * thresholds are applied through a pulley ratio and it collapses --
     * `DriveImpulseCandidateTest`'s corpus row is where both are pinned.
     *
     * The counter every sensor-counted set used from #301 until issue #305 --
     * v0.1.54's. Since the owner's 2026-12-04 session it counts an explosive
     * pull off the floor and nothing else. On field-44 it called
     * nothing at 111 and 120 kg, which is what #305 replaced it for.
     */
    DRIVE_IMPULSE,

    /**
     * `CycleRepCounter`: a drive measured by the velocity it GAINS, met by its
     * brake, and called only once the bar is back at the floor -- a contact, a
     * fall, a stillness or the next drive, at least `DspConfig.cycleMinCycleS`
     * after the drive ends and after enough descent. A contact sooner rejects
     * the attempt and nothing is spoken for it, and so does a fall on a lift
     * that starts with its concentric; on an eccentric-first lift a fall
     * sooner than that rejects nothing (#335), which took field-46's back
     * squats from 5, 1, 2, 1 and 5 to 6, 4, 5, 5 and 5 replayed.
     *
     * Issue #305's design round, measured on the eight deadlift sets the
     * corpus holds (field-43 sets 4-6, field-44 sets 1-5): 35 of 36 completed
     * reps with one phantom, field-44 set 5's failed pull not called, where
     * [DRIVE_IMPULSE] counts 28 and nothing at 111 and 120 kg. It speaks as the
     * bar lands rather than at the brake -- median 1.16 s after the batch
     * window ends -- and on a light soft landing a rep late.
     * `ClosingRuleCandidateTest` pins the counts; it prints the median lag and
     * asserts it nowhere.
     */
    CYCLE,

    /**
     * `LockoutRepCounter`: an eccentric, then a concentric, called at the
     * concentric's end -- the lockout -- off a leaky velocity with its bias
     * taken off. A concentric with no eccentric before it, the unrack, is
     * never a rep, and nothing waits for a floor.
     *
     * Built for the owner's first v0.2.2 session (2026-11-06), where the
     * full-cycle rule counted the walk-out as rep 1, called every rep while
     * the next was under way and the last as the bar was racked, and dropped
     * two of five reps on the empty bar. `LockoutRepCounter`'s KDoc carries
     * the mechanism and what it was measured on.
     */
    LOCKOUT,
}

/**
 * The counter a set of a given [RepCounter] feeds, or null where no live
 * counter runs at all.
 *
 * ## Null is not a third counter
 *
 * A set the lifter counts, a set the metronome counts and a timed set feed no
 * live rep detector, and that is an ABSENCE rather than a quiet detector: a
 * counter armed on such a set would call reps nobody hears and would leave a
 * count behind for the next set to read. `RecordViewModel`'s `SensorRepCounter`
 * treats null as DISARM for exactly that reason.
 */
object LiveCounterPolicy {
    /**
     * The live detector for a set counted by [counter].
     *
     * ## The design round's recommendation, issue #305
     *
     * A sensor-counted set counts FULL CYCLES. On 2026-09-25 the owner wrote
     * *"Orchestrate the next design round and continue to release."*, was told
     * the round's recommendation would be implemented unless redirected, and
     * did not redirect; the round recommended (b), the full cycle. The owner's
     * counting rules it was measured against: *"The sensor should count the
     * reps."*, and a pull that fails is not a rep -- *"if you can't do it, it's
     * failed."*
     *
     * The evidence, on the eight deadlift sets the corpus holds (field-43 sets
     * 4-6, field-44 sets 1-5): [LiveCounter.CYCLE] counts 35 of 36 completed
     * reps with one phantom -- field-43 set 6's set-up pull -- and does not
     * call field-44 set 5's failed pull; [LiveCounter.DRIVE_IMPULSE] counted
     * 28 with no phantom and nothing at 111 or 120 kg (`ClosingRuleCandidateTest`,
     * `CycleLiveCountFieldTest`). What it costs: the number comes as the bar
     * lands, median 1.16 s after the batch window ends against -0.27 s; on a
     * light soft landing it can come a rep late; field-43 set 6's rep 4 is
     * still missed; and a failed pull held and lowered past
     * `DspConfig.cycleMinCycleS` may be called, which nothing measures.
     *
     * ## The owner's decision, 2026-09-17, issue #301 -- the row this replaced
     *
     * *"Go with C."* From then until #305 a sensor-counted set counted on
     * impulse. The evidence it was taken on: 13 of field-43's 15 deadlift reps
     * called with no phantom, against 5 of 15 with one phantom from
     * [LiveCounter.SEGMENTER], and the touch-and-go set going from one call to
     * five where no re-tuned ZUPT band could reach it at all.
     *
     * ## The other three rows are unchanged, and they are NOT a barbell gate
     *
     * A counter that is not the sensor's arms no live detector, so this row
     * cannot reach a tempo-guided set, a set the lifter counts or a timed one.
     * What it does NOT do is hold the full-cycle rule to barbell work.
     * [CountingPolicy.counterFor] gates on the prescribed tempo, on whether the
     * set is measured in seconds and on the exercise kind; it never reads
     * `travelRatio` or `sensorOnStack`, and a tempo is OPTIONAL on a
     * rep-prescribed set -- `docs/schemas/plan.schema.json` requires `reps` or
     * `duration_s` on a set and forbids a tempo only on the timed one. So a leg
     * curl, a pulldown or a single-leg press whose sets say `reps: 10` with no
     * tempo, recorded with an IMU connected, is [RepCounter.SENSOR] and counts
     * on the full-cycle rule TODAY -- and so does an EXPLOSIVE lift that is
     * not an explosive pull ([explosivePull], below), with a tempo or without
     * one; an explosive pull counts on [LiveCounter.DRIVE_IMPULSE]. This row does not have to widen for that to happen.
     *
     * What holds the corpus's machine captures away from this counter is their
     * TEMPO and nothing structural: every stack or machine capture the candidate
     * corpus scores carries a `-cues.csv` of metronome stroke words, so a
     * cadence ran on it and [RepCounter.METRONOME] counted it. The only
     * non-deadlift evidence for the full-cycle rule is those tempo'd captures
     * replayed through it: 9, 11, 9 and 6 calls on four leg curls of 10, 12,
     * 12 and 12, where the drive-impulse rule called 2, 0, 0 and 1, and one
     * phantom call on each of two rope dead hangs where nothing is lifted
     * (`ClosingRuleCandidateTest`).
     *
     * An UNTEMPO'D machine set is unmeasured rather than known-bad, which is the
     * exposure this row leaves open. The three committed cable captures with no
     * tempo code -- `field-cablerow-static-8rep`,
     * `field-facepull-static-12rep`, `field-pallof-static-12rep` -- carry no cue
     * track and no rep marks, so nothing scores them and nothing here says what
     * this counter would call on one. Whether the gate should NARROW, counting
     * on the sensor only where the geometry is a barbell's, is an owner decision
     * and is tracked as issue #303 rather than settled in this KDoc.
     *
     * ## What SEGMENTER and DRIVE_IMPULSE are now
     *
     * Nothing selects [LiveCounter.SEGMENTER]; it is kept rather than deleted,
     * stated so it is not read as oversight, and `LiveRepCallCorpusTest`
     * re-derives what it did. [LiveCounter.DRIVE_IMPULSE] is selected again
     * since the owner's 2026-12-04 session, for an explosive pull alone --
     * see [explosivePull].
     *
     * ## [squat]
     *
     * [ExerciseDef.isSquat], carried as `LiftDirection.squat` in `:core:dsp`.
     * A squat runs [LiveCounter.LOCKOUT] since the owner's 2026-11-06
     * session, where the full-cycle rule called his walk-out as rep 1, every
     * squat a rep late and the last on the rack, and dropped two of five reps
     * on the empty bar. An explosive pull runs [LiveCounter.DRIVE_IMPULSE]
     * ([explosivePull], below); every other lift runs [LiveCounter.CYCLE],
     * which every paragraph above is about.
     *
     * THE OWNER CHOSE SQUATS ONLY over every lowering-first lift
     * (2026-11-06). The lockout rule was fitted on his back squat alone, and
     * on the bench press and Romanian deadlift captures held it misses 12
     * reps against the full-cycle rule's 6 (`LockoutCorpusTest`).
     *
     * ## [explosivePull]
     *
     * [ExerciseDef.isExplosivePull], carried as `LiftDirection.explosivePull`:
     * an explosive lift that starts with its concentric -- clean, snatch, a
     * clean pull -- on free weight: not stack-mounted, pulley-ratioed or
     * horizontal. It runs [LiveCounter.DRIVE_IMPULSE].
     *
     * WHY. On the owner's 2026-12-04 clean pulls (five sets of three at 43 to
     * 70 kg, explosive, no tempo) the full-cycle rule called NOTHING, so the
     * live screen stayed blank. Each pull throws the bar: within 0.3 s of
     * the drive's end the accelerometer magnitude falls under
     * `DspConfig.cycleFallG`, and on a concentric-first lift that FALL drops
     * the drive before it can arm -- the failed-pull guard reading a ballistic
     * float as a missed grip. Replayed on the bar's analysed unit,
     * [LiveCounter.DRIVE_IMPULSE] calls 3, 3, 2, 3 and 3 there, each
     * 0.1 to 0.3 s after the drive ends. The owner lifted three a set (his
     * word, 2026-12-04), so it missed one pull of set 3: on the analysed
     * unit that pull's drive held 0.05 s and peaked at 1.8 m/s^2, short of
     * `DspConfig.driveMinPhaseS` and `DspConfig.drivePeakAccelMps2`, where
     * the other unit read 0.13 s and 8.1 m/s^2 and, replayed alone, called all
     * three on that set.
     *
     * What it costs is [LiveCounter.DRIVE_IMPULSE]'s own record: it misses a
     * grind, and nothing refuses a failed pull by time. Neither is the shape
     * of an explosive pull, and the full-cycle rule's alternative here was
     * zero. No other explosive lift is measured; the clean, the snatch and
     * the kettlebell forms reach this row by their declared first phase.
     * An explosive lift that starts with its dip or backswing -- push press,
     * kettlebell swing -- keeps [LiveCounter.CYCLE], whose FALL rule does not
     * apply to an eccentric-first lift (#335).
     *
     * From v0.2.4 the detector runs on both units of a two-unit bar where the
     * lift declares no mount, and a rep either unit calls is counted once --
     * [countsBothUnits], whose KDoc has the replay. The 3, 3, 2, 3 and 3
     * above is the analysed unit alone, which is what v0.2.3 counted.
     */
    fun counterFor(counter: RepCounter, squat: Boolean, explosivePull: Boolean = false): LiveCounter? = when (counter) {
        RepCounter.SENSOR -> when {
            squat -> LiveCounter.LOCKOUT
            explosivePull -> LiveCounter.DRIVE_IMPULSE
            else -> LiveCounter.CYCLE
        }
        RepCounter.MANUAL, RepCounter.METRONOME, RepCounter.NOBODY -> null
    }

    /**
     * Whether [choice] runs on BOTH units of a two-unit bar rather than on the
     * one stream the live readout is fed: true for [LiveCounter.DRIVE_IMPULSE]
     * -- an explosive pull -- where the lift declares no mount a unit could
     * differ in, and false everywhere else.
     *
     * WHY (owner, 2026-12-06: the counter "should count from BOTH sensors").
     * On the owner's 2026-12-04 clean pulls, three a set by his count, the
     * analysed unit alone read 3, 3, 2, 3 and 3 and the other unit alone 3, 3,
     * 3, 2 and 1, the other unit's set-5 stream ending 3.7 s into the set.
     * Counting a rep when either unit calls it, each pull once, reads 3 on all
     * five (`CleanPullFieldTest`).
     *
     * [mountSpecific] is `LiftDirection.mountSpecific`: an inversion, a stack
     * mount or a pulley ratio. Both units are read under the one declared
     * geometry, which is only right where nothing in it is a property of one
     * unit's mounting; it is the same gate under which the live feed carries
     * on on the partner unit at a switch (`LiveFallbackPolicy.atSwitch`).
     * Every other lift and counter is unchanged: one stream, the armed unit's
     * or the partner's after a switch.
     *
     * [barbellPull] is `ExerciseDef.isBarbellPull`: false for a kettlebell or
     * dumbbell explosive pull, which counts from one stream as in v0.2.3
     * (owner, 2026-12-06: "Hold, turn it off for kettlebells").
     */
    fun countsBothUnits(choice: LiveCounter?, mountSpecific: Boolean, barbellPull: Boolean): Boolean =
        choice == LiveCounter.DRIVE_IMPULSE && !mountSpecific && barbellPull
}
