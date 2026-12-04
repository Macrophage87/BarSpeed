package com.macrophage.barspeed.dsp

import com.macrophage.barspeed.model.ImuSample
import com.macrophage.barspeed.model.PhaseCoverage
import com.macrophage.barspeed.model.RepAnalysisPolicy
import com.macrophage.barspeed.model.SensorCapturePolicy
import com.macrophage.barspeed.model.StackMountSignal
import com.macrophage.barspeed.model.StartPhase
import com.macrophage.barspeed.model.Tempo
import com.macrophage.barspeed.model.TempoScoreLabel
import com.macrophage.barspeed.model.VoiceCue
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.sqrt

/** Metrics for one segmented rep. Durations in seconds, velocities in m/s. */
@Serializable
data class RepAnalysis(
    val index: Int,
    /**
     * Eccentric seconds, or null when no eccentric was measurable (the rep was
     * counted on the drive alone). Never report an unmeasured phase as 0.
     */
    val eccS: Double?,
    /**
     * Seconds between the end of this rep's first detected movement phase and
     * the start of its second, at the BOTTOM turnaround -- the segmenter's
     * gap, not a measured dwell (#92, see `repMetrics`) -- and null when this
     * rep has no bottom turnaround inside it to measure.
     *
     * On a lift that starts at the top, the bottom is between the two phases
     * and this carries it. On a lift that starts at the bottom, the bottom is
     * the rep's own BOUNDARY: the stillness there runs on until the next drive
     * begins and holds the lifter's rest, so there is no in-rep figure and this
     * is null rather than a number measured over the wrong interval. It is also
     * null on a rep counted from the drive alone, which resolved one phase and
     * so has no turnaround at all. Issue #93: it used to carry the interval to
     * the next drive, which reached 22.73 s on a leg press.
     */
    val bottomPauseS: Double?,
    val conS: Double,
    /**
     * Seconds still at the TOP turnaround, on the same rule as [bottomPauseS]:
     * the segmenter's gap between the two phases, not a measured dwell (#92).
     */
    val topPauseS: Double?,
    /** Mean drive velocity, positive in the direction the drive moves. */
    val meanConVelMps: Double,
    val peakConVelMps: Double,
    /** Mean eccentric velocity, negative (opposite the drive); null when unmeasured. */
    val meanEccVelMps: Double?,
    val peakEccVelMps: Double?,
    val romM: Double,
    val peakPowerW: Double?,
    /**
     * Average power over the concentric (drive) phase, watts. Null where the
     * rep analysis's `effectiveLoad` is null: no load, a load of 0, a drive
     * that goes down, or a sign-inverted sensor. Nothing here reads whether a
     * set is bodyweight: `:app` analyses a bodyweight set with
     * `SetLoadPolicy.totalKg`, body weight plus the added load, so it gets a
     * figure on the same terms as any other set (#221).
     */
    val meanConPowerW: Double? = null,
    /**
     * Samples inside THIS REP'S OWN SPAN whose acceleration magnitude is above
     * [AccelArtefact.BOUND_G] -- readings a lifted implement cannot produce.
     * Both phases and the turnaround between them, in whichever order the lift
     * takes them: the SPAN and NOT the drive window, because the drive window is
     * where a peak is TAKEN and not where the velocity it is read off was
     * DECIDED. The field is [AccelArtefact.countIn] over
     * [AccelArtefact.spanOf]. Issues #290 and #255.
     *
     * Null and 0 are different facts, the doctrine
     * [SetAnalysis.refusedDetections] already carries: 0 means the window was
     * counted and carried none, null means this rep was analysed before the
     * count existed and nothing ever asked. A stored analysis cannot recover
     * the difference from anything else it holds, and a defaulted 0 would read
     * as a clean window on every set ever recorded.
     *
     * A POSITIVE COUNT DISQUALIFIES THIS REP FROM THE SET'S PEAK FIGURES and,
     * from #306, from the pair `velocityLoss_pct` is taken over; it changes
     * nothing about the rep's own row. [peakConVelMps] and [peakPowerW] are
     * still what this rep's window measured; [AccelArtefact.isPeakEligible] is
     * what keeps them out of the set's published figures, and this count is
     * what tells a reader of the per-rep row why.
     */
    val artefactSamples: Int? = null,
    /**
     * Samples above [AccelArtefact.BOUND_G] in the GUARD BAND before this rep's
     * span: the [AccelArtefact.GUARD_BAND_S] seconds that end where the span
     * begins, the span itself excluded -- [AccelArtefact.guardBandBefore]. Issue
     * #306.
     *
     * [artefactSamples] counts what lies INSIDE the span. This counts what lies
     * just before it, because a floor contact rings for a measured interval
     * after it, and ringing that reaches into the span can enter the velocity
     * a peak is read off without putting a sample above the bound inside the
     * span: field-44 set 4 rep 3's span opens 0.03 s after a 21.4 g sample
     * and carries 0 artefact samples. The band may reach into the previous rep's span, so one
     * sample can be counted here and in that rep's [artefactSamples].
     *
     * A positive count disqualifies this rep from the set's peak figures and
     * the `velocityLoss_pct` pair exactly as [artefactSamples] does, through
     * [AccelArtefact.isPeakEligible], and changes nothing about its own row.
     *
     * Null and 0 are different facts, on [artefactSamples]'s doctrine: null
     * means the rep was analysed before the band existed, and a null rep is
     * KEPT.
     */
    val guardArtefactSamples: Int? = null,
    /**
     * Whether the analysis can BOUND this rep's displacement: whether the ZUPT
     * pass pinned the velocity integral to zero at both ends of this rep's own
     * span, with no other rep sharing the interval AND with every interval the
     * span crosses closed by an anchor `VelocityEstimator.anchorAcceptable`
     * approved. [RomBound] holds the rule and its derivation; issue #291.
     *
     * FALSE DOES NOT MEAN [romM] IS WRONG and true does not mean it is right.
     * The bound is on what the drift correction was licensed to remove, never on
     * the residual an uncorrected bias leaves. False says one of two things and
     * does not distinguish them: one interval's whole drift budget was spent
     * across several reps, or an interval this rep crosses was closed by an
     * anchor taken on starvation, which caps nothing. Either way this rep's
     * travel rests on nothing the analysis can state a limit for.
     *
     * Null and false are different facts, the doctrine [artefactSamples]
     * already carries: null means this rep was analysed before the question was
     * asked, and a stored analysis cannot recover the answer from anything else
     * it holds. [RomBound.boundedReps] KEEPS a null rep, so no archived set
     * loses a figure it has always published.
     */
    val romBounded: Boolean? = null,
    /**
     * The ARRIVAL stamp of the sample this rep's drive began on, on the same
     * epoch-ms clock as the set's cue track and rep marks (#246).
     *
     * The sample's own stamp and not a time off the reconstructed clock the
     * velocity series runs on, for the reason `SetAnalyzer.analyze` reads its
     * set-end bound off the same sample: the series is index-parallel to the
     * sample list, so this is exact and owes nothing to the clock skew a
     * dropout introduces.
     *
     * It is the one fact that ties a stored rep to a moment of the set. Every
     * other field here is a duration, a speed or a distance, so until this
     * existed a stored rep list could be compared with the set's counted reps
     * only by length -- which is what `repMetricsComplete` was, and why errors
     * that cancel published true.
     *
     * Null on every rep analysed before this field existed, and a stored
     * analysis cannot recover it from anything else it holds: absence, read as
     * "no instant was stored", never as an instant of zero.
     */
    val driveStartedAtMs: Long? = null,
)

@Serializable
data class PhaseComplianceResult(
    val phase: String,
    val prescribedS: Double?,
    /**
     * Mean of the reps that RESOLVED this phase, or null when none did -- which
     * is every rep of the set for the pause at the end the rep boundary falls
     * on (see [RepAnalysis.bottomPauseS]). A zero here would read as a phase
     * the lifter passed through instantly.
     */
    val actualMeanS: Double?,
    /**
     * The signed deviation from [prescribedS] furthest from zero among the
     * reps that resolved this phase, or null when none did (#66 (a)). Taken
     * from 0 when [prescribedS] is null, so for an unprescribed phase this is
     * the longest actual. A zero
     * here would read as a phase timed exactly on target. A row stored
     * before this was nullable carries 0.0 for such a phase; where that row
     * also stores a null [actualMeanS], the null marks the phase as
     * unmeasured. Stored rows are not rewritten.
     */
    val worstDeviationS: Double?,
    val repsWithinTolerance: Int,
    val repsEvaluated: Int,
    /**
     * False for pauses -- reported, but deliberately not scored --
     * and false for a prescribed movement phase that no rep resolved, because a
     * phase with nothing behind it cannot be graded. This is the flag the export
     * turns into `scoredPhases`, the coach's only statement of what the set's
     * ratio actually covers.
     */
    val scored: Boolean = true,
)

@Serializable
data class TempoComplianceResult(
    val prescribed: Tempo,
    val toleranceS: Double,
    val phases: List<PhaseComplianceResult>,
    /**
     * Reps within tolerance on every scored (movement) phase THAT REP
     * RESOLVED. A phase the sensor never measured is not held against the
     * lifter, so this is not a uniform bar across reps: a drive-only rep
     * clears an easier one than a rep that resolved both. [phases] carries
     * the per-phase counts, and [PhaseComplianceResult.scored] says which
     * phases the set could be graded on at all.
     */
    val repsFullyCompliant: Int,
    /** Reps that resolved at least one scored phase. Reps that resolved none are excluded, not failed. */
    val repsEvaluated: Int,
    /** Prescribed eccentric:concentric contrast — the ratio the block trains. */
    val prescribedEccConRatio: Double? = null,
    /**
     * Measured eccentric:concentric contrast, in the same units as the
     * prescribed one.
     *
     * Taken over the reps that resolved BOTH phases. A rep counted on the
     * drive alone contributes to neither mean, so this need not cover every
     * rep of the set; [actualEccConRatioReps] says how many it did cover. The
     * clause that stood here said nothing published beside it says so, and is
     * DELETED rather than reworded (#88). Null when no rep resolved an
     * eccentric at all, which is a different fact from a low ratio and must
     * stay distinguishable from one.
     */
    val actualEccConRatio: Double? = null,
    /**
     * How many reps [actualEccConRatio] was taken over: the reps that resolved
     * an eccentric, each paired with its own concentric (#88).
     *
     * Counted in the same pass and from the same population as the ratio, and
     * frozen with it into the stored analysis, so it describes the rule the
     * stored ratio was actually taken by -- a count re-derived later from the
     * stored reps would describe whatever rule is current. NOT [repsEvaluated],
     * which counts reps that resolved ANY scored phase.
     *
     * Null exactly where the ratio is null, and on every result stored before
     * this field existed: absent, never 0.
     */
    val actualEccConRatioReps: Int? = null,
) {
    /**
     * Seconds the ECCENTRIC of this set was graded against.
     *
     * [phases] is built from [TempoSchedule], so this is that resolution frozen
     * at analysis time rather than a second reading of the digits. A screen
     * showing a set that has already been recorded should read it here rather
     * than resolve the prescription again: the history screen has no geometry
     * of its own to resolve it with, and a screen that re-derived the answer
     * could print a target line the compliance ratio beside it was not graded
     * against.
     *
     * Null when the eccentric stroke is explosive. That is a real state and not
     * a zero -- a stroke with no prescribed duration has no target line to draw.
     */
    val eccentricPrescribedS: Double?
        get() = phases.firstOrNull { it.phase == PHASE_ECCENTRIC }?.prescribedS

    /**
     * The phases this grade can state a per-phase count for: the scored
     * MOVEMENT phases ([TempoScoreLabel.MOVEMENT_PHASES]) that at least one rep resolved,
     * in [phases] order. This is the list the export publishes as
     * `tempoCompliance.byPhase` (#66 (c), export 1.26).
     *
     * Asked of the stored flags rather than read from [PhaseComplianceResult.scored]
     * alone, because a stored analysis keeps the flags of the build that wrote
     * it. A result written before v0.1.31 carries no `scored` key, so every
     * phase -- the pauses included -- decodes as scored; a result written by
     * v0.1.31 to v0.1.35 marks a prescribed movement phase scored even when no
     * rep resolved it, with [PhaseComplianceResult.repsEvaluated] 0.
     * Neither is listed: the first is a pause, which byPhase never carries
     * even where that build graded it, and the second has no count behind it.
     *
     * The counts are copied, never re-counted: on a result written before
     * v0.1.31 a prescribed movement phase's [PhaseComplianceResult.repsEvaluated] is every
     * rep of the set, because that build's reps carried a duration for every
     * phase and it graded each rep on all of them.
     */
    fun tallyPhases(): List<PhaseComplianceResult> = phases.filter {
        it.scored && it.phase in TempoScoreLabel.MOVEMENT_PHASES && it.repsEvaluated > 0
    }

    companion object {
        /** The phase name [SetAnalyzer.complianceFor] writes, and the export publishes, for the eccentric. */
        const val PHASE_ECCENTRIC = "eccentric"
    }
}

/** Targets carried over from the active plan for this set, if any. */
@Serializable
data class SetTargets(
    val plannedReps: Int? = null,
    /**
     * Reps the lifter or the voice guide actually counted. The segmenter is a
     * separate opinion and a worse one — telling someone they did 2 of 10 leg
     * curls because the sensor only resolved 2 is the app calling its own
     * measurement error the athlete's shortfall.
     */
    val countedReps: Int? = null,
    val tempo: Tempo? = null,
    /**
     * Whether a CADENCE RAN on this set -- `LeadInPolicy.prepCase == CUED`,
     * the same question that decides whether `RecordViewModel` builds a
     * `GuidedCadenceRunner` at all.
     *
     * NOT [tempo] `!= null`, and the difference is the reason this field
     * exists rather than the tempo being read. A tempo is not a cadence: an
     * untimed EXPLOSIVE lift carrying a tempo string is judged on peak
     * velocity and is paced by nothing, which is why
     * `RepsSourcePolicy.guideCounted` in `:core:model` asks the kind as well
     * as the tempo before publishing `metronome`.
     *
     * Read by [SetEnd.of], which needs it because the cadence's terminal
     * `Done` and the rep-count milestone's `Done` are one string in the cue
     * track (#285). FALSE by default, which keeps every detection: a caller
     * that does not say loses no figure.
     */
    val cadenceGuided: Boolean = false,
    val toleranceS: Double = 0.5,
    val targetMeanConcentricVelocityMps: Double? = null,
    val velocityLossStopPct: Double? = null,
)

@Serializable
data class SetAnalysis(
    val reps: List<RepAnalysis>,
    val sampleRateHz: Double,
    /**
     * Best rep to LAST rep, percent. Null whenever there is no such figure.
     * [VelocityLoss] is what names which absence a set is in.
     */
    val velocityLossPct: Double?,
    val tempoCompliance: TempoComplianceResult?,
    /** Rule-based coaching notes; empty means "on target". */
    val verdicts: List<String>,
    /**
     * Detections whose drive began after the set's own end cue, or null when
     * nothing on the record said when the set ended. See [SetEnd].
     *
     * Null and 0 are different facts and must stay distinguishable: 0 means a
     * cue bounded this set and nothing came after it, null means no cue did.
     * A reader of a stored analysis cannot recover the difference from
     * anything else the row carries.
     */
    val detectionsAfterSetEndCue: Int? = null,
    /**
     * Why [reps] is empty, or null when it is not. Issue #138.
     *
     * A healthy stream can resolve nothing, and until this existed the
     * analysis said so only by omission -- a set whose integrator ran away was
     * byte-identical to a manual set recorded with no sensor. [NoRepsReason]
     * carries what that type claims and, as importantly, what it does not:
     * this is null the moment ONE rep survives, so it says nothing at all
     * about a set that resolved 1 of 10.
     *
     * Null on every set analysed before this field existed, and permanently
     * so. It is computed once, when the set is analysed, and frozen into the
     * stored analysis beside [tempoCompliance]; nothing re-runs the segmenter
     * at export time, so an old blank set stays blank and unexplained.
     */
    val noRepsReason: NoRepsReason? = null,
    /**
     * Detections [RepRefusal] refused as not reps of this set, or null when no
     * bound could be derived from the set to judge them against. Issue #125.
     *
     * Null and 0 are different facts, on the same doctrine as
     * [detectionsAfterSetEndCue]: 0 means a bound ran and refused nothing,
     * null means the set had too few detections for one to be derived. A
     * reader cannot recover the difference from [reps] alone -- a four-rep set
     * and a three-rep set both look like sets that resolved a few reps.
     *
     * A refused detection is COUNTED, never silently dropped, and the set's
     * raw IMU stream is persisted untouched, so anything refused here can be
     * re-derived from the archive under any other rule.
     */
    val refusedDetections: Int? = null,
    /**
     * Why, or null when nothing was refused or nothing could be. Drawn from
     * [RepRefusal.REASONS], mirrored by
     * `SessionExport.VALID_REFUSED_DETECTION_REASONS`.
     */
    val refusedDetectionReason: String? = null,
    /**
     * Detections whose drive finished before the set's work began, or null when
     * nothing on the record says when that was. See [WorkStart]. Issue #245.
     *
     * Null and 0 are different facts, the doctrine
     * [detectionsAfterSetEndCue] and [refusedDetections] already carry: 0 means
     * an instant bounded this set's head and nothing came before it, null means
     * the set has no such instant -- an ad-hoc set that ran no prep, a set ended
     * while its prep was still running, or any set recorded before the instant
     * was stored at all (#216). A reader cannot recover the difference from
     * anything else the row carries.
     *
     * A SEPARATE KEY FROM [refusedDetections] RATHER THAN A SECOND WORD UNDER
     * IT, and the reason is the null. [refusedDetections] is null when the set
     * held too few detections for a range bound to be derived from; this is
     * null when the set has no work-start instant. A set can be in one state
     * and not the other -- three detections and a known instant is an ordinary
     * heavy triple -- so one nullable count cannot carry both without making
     * one of the two facts unsayable, and `refusedDetectionReason` is a single
     * word that could not name both rules at once either.
     *
     * Counted over the detections the set's own terminal cue KEPT, not over
     * every span the segmenter resolved: a detection the cue already excluded
     * is not one this bound removed. The two populations cannot overlap in
     * practice -- work begins before the set is called over -- so this is a
     * statement about what the number means rather than a correction to it.
     */
    val detectionsBeforeWorkStart: Int? = null,
    /**
     * Samples in the whole analysed stream whose acceleration magnitude is
     * above [AccelArtefact.BOUND_G], or null when the set was analysed before
     * the count existed. Issues #290 and #255.
     *
     * Null and 0 are different facts, on the doctrine [refusedDetections]
     * states: 0 means the stream was counted and carried none, null means
     * nothing counted it. Every set recorded before this shipped is
     * permanently null -- the count is frozen into the stored analysis when the
     * set is analysed and nothing re-runs the estimator at export time.
     *
     * OVER THE STREAM, NOT OVER THE REPS. It includes samples between
     * detections and samples the set-end and work-start bounds excluded, so it
     * is not the sum of the per-rep counts and must not be read as one: it
     * answers "how much of this capture could the sensor not have measured",
     * which is a question about the link. [RepAnalysis.artefactSamples] is what
     * says which reps it reached.
     */
    val artefactSamples: Int? = null,
    /**
     * Whether the LIVE tracker that ran on this set stayed within its
     * displacement bound for the whole set --
     * [StreamingSetTracker.publishedCountTrusted] -- or null where no live tracker
     * covered the set (#302).
     *
     * NOT COMPUTED HERE. Nothing in [SetAnalyzer] sets it and nothing in it
     * reads it: this is a fact about the in-set integrator, which the batch
     * pass never runs, carried in this class only because `analysisJson` is
     * the stored blob a set row already has. `SessionRepository.recordSet`
     * writes it from `CompletedSet.liveCountTrusted`, so a column and a
     * database version are not spent on one boolean.
     *
     * Null on every set recorded before it existed, permanently: the row is
     * written once and nothing re-runs the live tracker at export time.
     */
    val liveCountTrusted: Boolean? = null,
    /**
     * The live peak figures an explosive pull showed and said, one per rep
     * that had one -- `ExplosivePeakMeter.recorded` as the set ended -- or
     * null on every other set and on any set recorded before they were
     * stored.
     *
     * NOT COMPUTED HERE, for [liveCountTrusted]'s reason and by the same
     * route: `SessionRepository.recordSet` writes it from
     * `CompletedSet.livePeaks`. It is a second measurement, made a different
     * way over the live streams, of the reps the LIVE count called -- which
     * need not be the reps [reps] describes -- kept so the two can be
     * compared, and nothing here reconciles them.
     */
    val livePeaks: List<LivePeak>? = null,
)

/** Full batch analysis of one recorded set. */
object SetAnalyzer {
    /**
     * [cues] is the set's own voice-cue track, which says when the app stopped
     * prescribing. Empty for a set that was not guided, and for every caller
     * that has no track to offer; [SetEnd] is where what that means is written
     * down. It is read together with [SetTargets.cadenceGuided], because one of
     * the terminal words, `Done`, is also the rep-count milestone a lifter
     * counting their own set hears at the planned count (#285).
     *
     * [workStartedAtMs] is `PrepWindow.workStartedAtMs`, the instant the set's
     * prep ended, or null for a set that has none. [WorkStart] is where what
     * that means is written down. It is the head-of-stream companion of
     * [cues]: one says when the work began, the other when it was called over.
     *
     * [analysedUnitFellBack] is `RecordedSensors.analysedFellBack`: true when
     * [samples] came from a unit the set did not arm, because the armed one
     * could not stand for the set: too few frames to run on, or since #242
     * and #287 a short span or a still stream beside a partner that moved
     * (`SensorCapturePolicy.analysable`). It exists because [direction] is the
     * EXERCISE's declaration and, on a cable machine, describes where the
     * ARMED unit was mounted -- see [LiftDirection.mountSpecific]. Issue #247.
     *
     * TRUE AND MOUNT-SPECIFIC IS REFUSED, not adjusted. See
     * [NoRepsReason.MOUNT_NOT_DECLARED] for why the tempting adjustment --
     * assume the partner is on the lifter's side and drop the inversion -- is
     * not made: one field session recorded two exercises under the same
     * declaration with different second-unit mounts, so the adjustment is a
     * coin flip and half its outcomes publish an inverted record silently.
     *
     * EVEN WHERE THE ROLL SAYS THE UNIT RODE THE STACK, and that is a
     * decision, not an oversight (#318, kept by the owner's default for
     * 0.2.0). [analysedSignal] can say the unit the analysis fell back to read
     * [StackMountSignal.ON_STACK], and on a declaration whose ONLY mount term
     * is `sensorOnStack` it would then be tempting to read it under the
     * declaration. It is not done, for three reasons: the signature is a
     * fitted bound that a unit lying still reads as readily as one on a stack
     * (`StackRollSignature`'s own KDoc), so it is at most consistent with the
     * stack term, and says nothing about the inversion or the ratio; the
     * inversion that rides with a drive-down stack
     * declaration is exactly the term no stream can measure
     * ([LiftDirection.mountSpecificBesidesStack]); and the narrowing was
     * argued from archived captures only, with no field set having hit the
     * refusal since v0.1.54. The cost is stated: a stack-declared set whose
     * armed unit dropped frames publishes no figures even where its partner
     * could have been read. Its capture is archived either way.
     * `FallbackMountGeometryTest` pins the refusal under all three signals.
     *
     * FALSE IS EVERY ORDINARY SET, single-sensor ones included, and nothing
     * about them changes. So is a dual set whose armed unit delivered: the
     * declaration describes the unit the figures came from, which is what it
     * has always meant.
     *
     * [analysedSignal] is `ArmedCapture.analysedSignal`: what the ANALYSED
     * stream's own roll says about riding the load, from `StackRollSignature`
     * in this module. [StackMountSignal.UNMEASURED] where nothing asked, which
     * is every caller that passes nothing.
     *
     * TRUE, MOUNT-FREE AND [StackMountSignal.ON_STACK] IS REFUSED TOO (#279),
     * the mirror of the case above. A declaration naming no mount says the
     * ARMED unit was at the lifter's end, and says nothing about the partner;
     * a partner whose own roll reads as riding a load that does not roll may
     * be on the stack, where a drive-down cable lift moves it opposite to the
     * lifter and the same swapped record is published. The signature cannot
     * tell a stack from a sled or from a unit lying still, so a fallback onto
     * a sled-mounted partner -- a leg press -- or onto a stack partner on a
     * cable whose stack moves with the handle -- a low-pulley curl -- is
     * refused with it. Neither publishes a swap; either would be read at a
     * travel ratio and in a plane nobody declared for that unit. That is the
     * rule's cost, chosen over publishing a swap nobody can see. Over the
     * committed corpus every barbell stream -- 53, pinned by
     * `StackMountFieldTest` -- reads [StackMountSignal.NOT_ON_STACK], so a
     * barbell fallback is analysed as before; so is any fallback whose
     * partner nothing measured.
     */
    fun analyze(
        samples: List<ImuSample>,
        direction: LiftDirection = LiftDirection(),
        loadKg: Double? = null,
        targets: SetTargets = SetTargets(),
        config: DspConfig = DspConfig(),
        cues: List<VoiceCue> = emptyList(),
        workStartedAtMs: Long? = null,
        analysedUnitFellBack: Boolean = false,
        analysedSignal: StackMountSignal = StackMountSignal.UNMEASURED,
    ): SetAnalysis {
        val raw = VelocityEstimator.estimate(samples, config, direction.measuredPlane)
        // The analysis moved onto a unit the set did not arm, and [direction]
        // describes where the ARMED unit was mounted. Nothing on the record
        // says where this one is, and reading it under the other unit's mount
        // swaps the concentric and the eccentric outright at a rep count that
        // need not move with it -- identical on the synthetic negation pair, 13
        // under the declared stack geometry against 18 under the lifter-side
        // one on field-38 set 14's partner. FallbackMountGeometryTest measures
        // both. Issue #247.
        //
        // AFTER the estimator and before anything geometric. The sample rate
        // is a property of the timestamps and owes nothing to the mount, so it
        // is measured and published: SessionRepository.recordSet writes it into
        // RawStreamEntity.sampleRateHz, and a placeholder 0.0 there would leave
        // the archive publishing "sampleRate_hz": 0.0 over a capture that has a
        // rate. Everything below this line reads `direction`.
        //
        // And the mirror (#279): a declaration naming NO mount describes the
        // lifter's end, so a fallback onto a unit whose own roll reads as
        // riding a load may be reading a stack the declaration does not
        // describe. ON_STACK only -- a partner that moved, or that nothing
        // measured, is not evidence of a mount and is analysed as before.
        if (analysedUnitFellBack &&
            (direction.mountSpecific || analysedSignal == StackMountSignal.ON_STACK)
        ) {
            return SetAnalysis(
                reps = emptyList(),
                sampleRateHz = raw.sampleRateHz,
                velocityLossPct = null,
                tempoCompliance = null,
                verdicts = listOf(MOUNT_NOT_DECLARED_VERDICT),
                noRepsReason = NoRepsReason.MOUNT_NOT_DECLARED,
                // The stream was still read, so the count is still a fact
                // about it, and this return publishes it for the reason
                // sampleRateHz above is published here: it is a property of
                // the samples and owes nothing to the mount (#290).
                artefactSamples = AccelArtefact.count(samples),
            )
        }
        val series = orient(raw, direction, config).mappedToLifter(direction.sensorToLifter)
        val segmentation = RepSegmenter.segmentDetailed(series, direction, config)
        val spans = segmentation.spans
        // The sample's OWN arrival stamp, not a time off the reconstructed
        // clock the series runs on: the series is built index-parallel to the
        // sample list, so this is exact, and comparing it against a cue costs
        // none of the skew CueTrack.MAX_SKEW_MS measures.
        val driveStartMs = spans.map { samples[it.conStartIdx].timestampMs }
        // WHICH terminal word may cut this list depends on whether a CADENCE
        // ran, which is why the prescription is asked and not just the track.
        // `Done` is spoken by the metronome as a call to stop lifting AND by
        // the rep-count milestone at the planned count on a set the lifter
        // counts by tapping, and the two are one string in the cue track. A
        // lifter who taps past the prescription did those reps (#285).
        val setEnd = SetEnd.of(cues, cadenceGuided = targets.cadenceGuided)
        // Bounded HERE, before any figure is derived from the list: velocity
        // loss, tempo compliance, the verdicts and everything the export
        // recomputes later all read this one list, so a rule applied at any of
        // those would have to be applied at all of them.
        //
        // Segmentation runs over the WHOLE stream and is not re-run on a
        // truncated one. Cutting the samples at the cue instead rebuilds the
        // time base from what is left, which moves reps that were never in
        // question. Measured on session 31's 13 sets, which are not committed
        // here: 9 of the 13 moved and one set of four reps was reduced to
        // none. Issue #125 records that as the reason this is not a
        // truncation.
        //
        // Spans arrive in drive order, so this removes a suffix and no
        // retained rep is renumbered. No pause figure depends on the
        // exclusion: the only pause published is the turnaround between a
        // rep's own two phases, which is bounded by that rep and cannot reach
        // an excluded movement.
        val withinCue = spans.filterIndexed { idx, _ -> setEnd.startedWithinSet(driveStartMs[idx]) }
        // The head-of-stream bound's own instant, read off the sample the drive
        // ENDED on for the reason driveStartMs is read off the sample the drive
        // began on: the series is index-parallel to the sample list, so this is
        // exact and costs none of the skew CueTrack.MAX_SKEW_MS measures.
        // Counted over `withinCue` rather than over every span: a detection the
        // terminal cue already excluded is not one this bound removed.
        // Issue #245.
        val workStart = WorkStart.of(workStartedAtMs)
        val detectionsBeforeWorkStart =
            workStart.detectionsBefore(withinCue.map { samples[it.conEndIdx].timestampMs })
        // Bounded at BOTH ends here, before any figure is derived, for the
        // reason stated above the cue bound: everything below reads one list.
        // The head bound removes a PREFIX where the cue bound removes a
        // suffix, so retained detections are renumbered by repMetrics'
        // mapIndexed -- unlike the cue bound, and like RepRefusal.kept.
        //
        // BEFORE RepRefusal, for the reason the cue bound is before it: a
        // detection this excluded is not in the population a range bound
        // should be derived from, and a countdown phantom left in would raise
        // the median the real reps are judged against. Issue #245.
        val within = withinCue.filter { workStart.withinSet(samples[it.conEndIdx].timestampMs) }
        // Found ONCE over the whole stream, before any figure is derived, and
        // read per detection by [repMetrics]. These are indices into `samples`,
        // and the series is index-parallel to `samples`, so a span's own
        // indices address them exactly -- the same property `driveStartMs`
        // above relies on. Issues #290 and #255.
        val artefacts = AccelArtefact.indices(samples)
        // Each rep carries the arrival stamp its drive began on (#246), read
        // off the sample for the reason `driveStartMs` above is.
        val detected =
            within.mapIndexed { idx, span ->
                repMetrics(idx, span, series, direction, loadKg, config, artefacts, spans)
                    .copy(driveStartedAtMs = samples[span.conStartIdx].timestampMs)
            }
        // Refused HERE, for the reason the cue bound is applied where it is:
        // everything below reads one list, so a rule applied at any consumer
        // would have to be applied at all of them.
        //
        // AFTER the cue bound and not before it. A detection the cue already
        // excluded is not in the population a bound should be derived from --
        // including it would let a post-set-end phantom raise the median the
        // surviving reps are judged against, which is the defect this rule
        // exists for helping to hide itself. Issue #125.
        //
        // It needs the METRICS, not the spans, because it judges on range,
        // which nothing has computed until repMetrics has run. That is why
        // this is a second pass over a built list rather than a filter beside
        // the cue bound's.
        val reps = RepRefusal.kept(detected)
        val velocityLoss = velocityLossPct(reps)
        val tempoCompliance =
            targets.tempo?.let { complianceFor(it, targets.toleranceS, reps, direction) }
        val verdicts = CoachingRules.verdicts(reps, velocityLoss, tempoCompliance, targets)
        // Why the list above is empty, when it is. Issue #138: a healthy
        // stream can segment to nothing, and until this the analysis said so
        // only by omission -- indistinguishable from a set nobody measured.
        //
        // Taken from the census the segmentation pass ABOVE produced, not from
        // a second one: the counts describe the run that produced these very
        // spans. `withinCue` rather than `spans` is the second argument because
        // the cue bound has already been applied by then, and a set whose
        // detections were all excluded by its own end cue is a different fact
        // from one the segmenter could not resolve.
        //
        // Null the moment one rep survives, which is [NoRepsReason.of]'s own
        // first test rather than a condition repeated here.
        //
        // `within` and not `reps`, which differ once [RepRefusal] has run.
        // The refusal cannot empty a set: it needs four detections before it
        // derives a bound at all, and at least half of any list lies at or
        // below its own median, so a detection at or under the median can
        // never exceed 4.5x it. There is therefore no set whose list this
        // emptied and which would need a word for that, and none is minted.
        //
        // Both bounds are handed in separately (#245): a set emptied by the
        // head bound must not be reported as one its end cue emptied, which is
        // the opposite claim, and `NoRepsReason.of` is where the two are told
        // apart.
        val noRepsReason = NoRepsReason.of(segmentation.census, withinCue.size, within.size)
        return SetAnalysis(
            reps,
            series.sampleRateHz,
            velocityLoss,
            tempoCompliance,
            verdicts,
            setEnd.detectionsAfter(driveStartMs),
            noRepsReason,
            RepRefusal.refusedCount(detected),
            RepRefusal.reason(detected),
            detectionsBeforeWorkStart,
            // Over the WHOLE analysed stream, not over the retained reps: a
            // reader asking "how much of this capture could not have been
            // measured" is asking about the stream, and an artefact between
            // reps is still evidence about the link. The per-rep counts say
            // which reps it reached. Issues #290 and #255.
            artefactSamples = artefacts.size,
        )
    }

    /** Takes no cue track, so a set analysed through this is never bounded -- see [SetEnd]. */
    fun analyze(
        samples: List<ImuSample>,
        startsWith: StartPhase,
        loadKg: Double? = null,
        targets: SetTargets = SetTargets(),
        config: DspConfig = DspConfig(),
    ): SetAnalysis = analyze(samples, LiftDirection(startsWith), loadKg, targets, config)

    /**
     * The horizontal principal axis comes out of the covariance with an
     * arbitrary sign — nothing in a yaw-free frame says which end of a seated
     * row is "forward". Orient it from what the lift declares instead: the
     * first real movement of the set is the first phase, so if it points the
     * wrong way, flip the axis. Vertical work needs none of this: up is up.
     *
     * **THIS IS THE ONLY DIRECTION DECISION IN THE DSP TAKEN FROM MEASURED
     * DATA.** Every other direction fact — `driveIsPositive`, `startsAtTop`,
     * `concentricSign`, `concentricRun`, `eccentricRun` — is a pure function of
     * declared inputs, and `concentricUp` is never inferred (issue 96). So the
     * fragile-signal class has exactly one member and it is this function.
     * Searching for a second one has been done; there is not one.
     *
     * It WAS fragile because any pre-rep movement decided it: a 3 cm settle
     * before the first rep inverted the whole set, with the rep count
     * unchanged and the published velocities positive and plausible -- they
     * described the wrong stroke, and the eccentric and concentric swapped
     * outright. Issue 28.
     *
     * So the deciding run must also have TRAVELLED at least
     * [DspConfig.minRomM]: the first movement run that is a rep's worth of
     * displacement, not merely the first one above the speed and duration
     * gates. That is the floor the pairing stage already uses to call a run a
     * phase, at the value it already holds, in the SENSOR's frame like the
     * rest of [RunThresholds.sensorFrame] -- no new constant, and nothing
     * fitted to the synthetic sets that are the only evidence this path has
     * (no committed capture reaches it; `HorizontalAxisOrientationTest` says
     * why). A set in which no run travels that far is returned unflipped,
     * the answer this function already gave when no run existed. Before the
     * gate such a set was flipped whenever its first sub-floor run pointed
     * the unexpected way, so its orientation does change. No rep figure
     * depends on it: both pairing paths in [RepSegmenter] require a drive of
     * at least `minRomM`, flipping a series changes no run's travel, and so
     * such a set pairs no rep either way. What can differ is which way its
     * sub-floor runs are counted in the segmentation census.
     *
     * WHAT THE GATE DOES NOT DO. A settle of a rep's worth still decides the
     * axis -- a 12 cm movement the other way is a phase by every rule here,
     * and `HorizontalAxisOrientationTest` pins that it still inverts the set.
     * Nothing declared tells a 12 cm settle from a 12 cm rep, so no absolute
     * floor can; a set-relative test was not tried, because its fraction
     * could only be fitted to synthetic samples. Whether a real
     * lifter's settle on a handle-mounted horizontal machine stays under
     * 0.10 m is `[Field]`: it needs a capture with the sensor on the handle,
     * which the corpus does not hold.
     */
    private fun orient(series: VelocitySeries, direction: LiftDirection, config: DspConfig): VelocitySeries {
        if (direction.measuredPlane != MovementPlane.HORIZONTAL) return series
        val thresholds = RunThresholds.sensorFrame(config)
        val firstMove =
            RepSegmenter.classifyRuns(series, thresholds)
                .firstOrNull {
                    it.type != RunType.STILL &&
                        RepSegmenter.displacement(series, it.startIdx, it.endIdx) >= thresholds.minRomM
                } ?: return series
        val expected =
            if (direction.startsWith == StartPhase.CONCENTRIC) direction.concentricRun else direction.eccentricRun
        return if (firstMove.type == expected) series else series.mappedToLifter(-1.0)
    }

    private fun repMetrics(
        index: Int,
        span: RepSpan,
        series: VelocitySeries,
        direction: LiftDirection,
        loadKg: Double?,
        config: DspConfig,
        artefacts: List<Int>,
        allSpans: List<RepSpan>,
    ): RepAnalysis {
        // Sign so that the drive always reads positive, whichever way it moves:
        // a leg curl's concentric goes down, and reporting it as -0.4 m/s would
        // make every downstream comparison and every power figure backwards.
        val sign = direction.concentricSign
        val v = series.velocityMps
        val conDur = series.timeS[span.conEndIdx] - series.timeS[span.conStartIdx]
        val conRange = span.conStartIdx..span.conEndIdx
        val meanCon = conRange.map { v[it] * sign }.average()
        val peakCon = conRange.maxOf { v[it] * sign }
        val eccRange = span.eccStartIdx..span.eccEndIdx
        val eccDur = if (span.hasEccentric) series.timeS[span.eccEndIdx] - series.timeS[span.eccStartIdx] else null
        val meanEcc = if (span.hasEccentric) eccRange.map { v[it] * sign }.average() else null
        val peakEcc = if (span.hasEccentric) eccRange.minOf { v[it] * sign } else null
        val rom = RepSegmenter.displacement(series, span.conStartIdx, span.conEndIdx)
        // Bar power P = m(g + a)v over the drive, with m the declared load and
        // a, v the series' motion divided back to the frame that load is in
        // (below). The gate decides WHETHER that product is published, and it
        // is kept as it stands -- kept by the owner's default for 0.2.0 on
        // issue #116. Each clause
        // was re-examined against the frame handling #26 corrected, and each
        // excludes a figure this formula would get WRONG, not one it would get
        // right; PowerGateTest pins all three.
        //
        // - `loadKg > 0`: no declared mass, no product. Absent stays absent;
        //   a 0 here would be a figure for a load nobody named.
        // - `concentricUp`: the formula is the work done raising m against g,
        //   so it needs the drive to move the series UP. Where the drive moves
        //   down the series' drive velocity is negative, so m(g + a)v is
        //   negative wherever g + a is positive: a product with no reading as
        //   the lifter's output.
        //   That holds on a stack-mounted pushdown, pulldown or leg curl too.
        //   There the stack DOES rise on the drive, and by #26's conservation
        //   argument m(g + a_stack)v_stack would be the lifter's output -- but
        //   this series is mapped into the lifter's frame by `sensorToLifter`,
        //   so a and v are the handle's, moving opposite to the stack. Reading
        //   power there needs the product taken in the stack's own frame, which
        //   is a different formula and a published-figure change, not a
        //   narrower gate; it is not made here.
        // - `!sensorInverted`: the load moves OPPOSITE to the series. With the
        //   drive up, that is a load being LOWERED as the lifter drives -- an
        //   assisted machine's counterweight is the shape -- so m(g + a)v
        //   multiplies the mass of one body by the motion of another, the
        //   pair #26 exists to stop. #26 does not repair it: it divides a and
        //   v back by travelRatio, which is positive, so the inversion
        //   `sensorToLifter` applied is not undone and the product still reads
        //   the handle's direction against the stack's mass.
        //
        // What the gate does NOT exclude, stated so it is not mistaken for
        // coverage: a stack mount that moves WITH the drive (sensorOnStack and
        // not inverted -- a low pulley) and any travelRatio both pass, and on
        // the conservation argument below both publish the lifter's output
        // measured at the stack. Nor does it read the PLANE: a horizontal
        // declaration with a drive-up flag passes, and the product is then
        // m(g + a)v over horizontal motion, which equals the stack's power
        // through a 1:1 cable and is not otherwise derived. Pulley friction
        // is unmeasured and left as the known understatement stated below.
        val effectiveLoad = loadKg?.takeIf { it > 0 && direction.concentricUp && !direction.sensorInverted }
        // The series was mapped into the LIFTER's frame at analyze(), scaling
        // both velocity and acceleration by travelRatio. loadKg was not: it is
        // the mass on the stack. Multiplying them would combine the handle's
        // motion with the stack's mass — two different bodies — and would give
        // r*(m*g*v) + r^2*(m*a*v), inflating a 2:1 pulley's peak from 482 W to
        // 1056 W. Issue 26.
        //
        // So divide the motion back to the frame the mass is in. Power is
        // conserved across an ideal pulley — a 2:1 halves the force and doubles
        // the travel — so this is the lifter's output measured at the stack,
        // not a stack-only quantity. Exact, and a no-op at ratio 1.0.
        //
        // It ignores pulley friction, which means it slightly UNDERSTATES what
        // the lifter produced. That is left as a known bias rather than
        // corrected by an unmeasured constant, which would replace it with an
        // invented one.
        val conPower = effectiveLoad?.let { load ->
            val ratio = direction.travelRatio
            conRange.map { i ->
                load * (config.gravityMps2 + series.accelMps2[i] / ratio) * (v[i] / ratio)
            }
        }
        val peakPower = conPower?.max()
        val meanConPower = conPower?.average()
        // A pause is the stillness the rep's own phase boundaries CONTAIN, so
        // there is exactly one per rep: the turnaround between its two phases.
        // It sits at the bottom when the rep opened with the down stroke and at
        // the top when it opened with the up stroke, and the OTHER end is the
        // rep's boundary rather than an interval inside it -- what happens
        // there belongs to the next rep's approach and to rest, and the
        // segmenter cannot separate the two. Publishing it as a pause is what
        // issue #93 measured at 22.73 s.
        //
        // IT IS THE GAP BETWEEN THE REP'S TWO DETECTED MOVEMENT RUNS, NOT A
        // MEASURED DWELL, AND NOT THE LOAD COMING OFF (#92). It is the time
        // the segmenter found THIS STREAM still between the two phases -- the
        // motion of what the sensor rode, not the force on the limb -- so it
        // says nothing about whether the load came off at the turnaround.
        // Nothing in this pipeline assumes a turnaround unloads: the
        // segmenter pairs a movement run with the next opposite one across
        // whatever still runs lie between, and on a reversal with no dwell
        // that is only the dead-band crossing, so it publishes a pause near
        // zero rather than missing the boundary (TurnaroundPauseTest, which
        // bounds that zero-dwell figure only at 0.15 s or under). The
        // converse does not hold: a figure near zero does not show the
        // reversal was dwell-free. On session 29 the owner's estimator,
        // independent of segmentation, put turnaround dwell at 0.10-0.14 s on
        // leg press, single-leg press and seated leg curl alike (0.13 s on the
        // leg curl, n=33), where this field's session-29 medians, under the
        // build of that day, which predates 1.16's one-turnaround rule, were 1.18 s
        // (single-leg press), 0.16 s (leg press) and 0.04 s (leg curl) --
        // #92's table: over on the presses, under on the leg curl -- so it
        // neither tracks nor bounds the dwell.
        //
        // Measured at 9eaae8a2 by a scratch run over the committed captures
        // with SetAnalyzer's own defaults, NOT committed and NOT pinned: every
        // median is under 0.1 s -- 0.04-0.05 s on the four field-legcurl-1030
        // captures and 0.07-0.08 s on the three leg-press ones; the leg curl
        // reads lower, on four captures against three, but nothing like the
        // 40x spread #92 was filed on, and nothing a "load stays on" rule
        // could key on. So no declared "load stays on" property is added: a
        // declaration with nothing measured for it to change would be
        // consumed by a rule nobody can check. Whether a pause under the
        // segmenter's resolution should be published at all is put to the
        // owner, not decided here.
        val bottomPause = if (direction.startsAtTop) span.turnaroundPauseS else null
        val topPause = if (direction.startsAtTop) null else span.turnaroundPauseS
        return RepAnalysis(
            index = index,
            eccS = eccDur?.let { round2(it) },
            bottomPauseS = bottomPause?.let { round2(it) },
            conS = round2(conDur),
            topPauseS = topPause?.let { round2(it) },
            meanConVelMps = round3(meanCon),
            peakConVelMps = round3(peakCon),
            meanEccVelMps = meanEcc?.let { round3(it) },
            peakEccVelMps = peakEcc?.let { round3(it) },
            romM = round3(rom),
            peakPowerW = peakPower?.let { round1(it) },
            meanConPowerW = meanConPower?.let { round1(it) },
            // Samples above [AccelArtefact.BOUND_G] inside THIS rep's own span
            // -- both phases and the turnaround between them, in whichever
            // order the lift takes them. A positive count is what
            // [AccelArtefact.peakEligible] reads to keep this rep out of the
            // SET's published peaks (#290, #255).
            //
            // CONTAINMENT, which is narrower than the extent an artefact's
            // residue actually reaches. [AccelArtefact.corruptedSpan] derives
            // that extent and its KDoc says why it is not what ships;
            // `ArtefactRuleAlternativesTest` prices withholding on it instead,
            // and `ArtefactPeakWithholdingTest` names the five published
            // figures containment leaves standing.
            artefactSamples = AccelArtefact.countIn(artefacts, AccelArtefact.spanOf(span)),
            // The same count over the guard band that ENDS where this span
            // begins (#306): a contact's ringing reaches into the span without
            // a sample above the bound inside it. On the reconstructed clock,
            // which is the one GUARD_BAND_S was measured on.
            guardArtefactSamples = AccelArtefact.countIn(artefacts, AccelArtefact.guardBandBefore(span, series.timeS)),
            // Whether the ZUPT pass bounded this rep's displacement (#291).
            // Read against EVERY segmented span, not the bounded list this
            // detection came from: a detection some later bound excluded still
            // sat inside the inter-anchor interval and still spent its drift
            // budget. [RomBound] is the one statement of the rule.
            //
            // WITH THE ROUTE each anchor was accepted through. Only an anchor
            // `VelocityEstimator.anchorAcceptable` approved caps what the drift
            // correction erases over the interval ending at it; an anchor the
            // starvation escape took caps nothing. Passing the anchor list
            // without the record asks a question about a limit that may not
            // exist -- on this corpus it admitted three spans and every one of
            // them sat in an interval that erased between 1.0180 m and 5.0198 m
            // against a 0.10 m cap (`AnchorRouteTest`).
            romBounded = RomBound.bounded(span, allSpans, series.anchorIndices, series.anchorCapped),
        )
    }

    /**
     * Velocity loss at the point of set termination: best rep → LAST rep, the
     * definition velocity-based training uses. A best-to-worst drawdown would
     * report any single fumbled rep mid-set as the set's fatigue, which inverts
     * the metric against perceived effort.
     */
    fun velocityLossPct(reps: List<RepAnalysis>): Double? = VelocityLoss.of(reps).pctOrNull

    /**
     * Tempo compliance over the two MOVEMENT phases only.
     *
     * Pauses are reported but never scored: telling a genuine pause apart from a
     * very slow movement needs displacement, and displacement is the least
     * trustworthy thing this pipeline produces. Scoring them turned every set
     * into a failure regardless of how the lifter actually moved.
     */
    fun complianceFor(
        tempo: Tempo,
        toleranceS: Double,
        reps: List<RepAnalysis>,
        direction: LiftDirection = LiftDirection(),
    ): TempoComplianceResult {
        val schedule = TempoSchedule.of(tempo, direction)
        data class PhaseDef(
            val name: String,
            val prescribed: Double?,
            val scored: Boolean,
            val actual: (RepAnalysis) -> Double?,
        )

        val defs =
            listOf(
                PhaseDef(TempoComplianceResult.PHASE_ECCENTRIC, schedule.eccentricS, scored = true) { it.eccS },
                PhaseDef("bottomPause", tempo.bottomPauseS, scored = false) { it.bottomPauseS },
                PhaseDef("concentric", schedule.concentricS, scored = true) { it.conS },
                PhaseDef("topPause", tempo.topPauseS, scored = false) { it.topPauseS },
            )
        val phaseResults =
            defs.map { def ->
                val actuals = reps.mapNotNull(def.actual)
                val scorable = def.scored && def.prescribed != null
                val deviations = actuals.map { it - (def.prescribed ?: 0.0) }
                PhaseComplianceResult(
                    phase = def.name,
                    prescribedS = def.prescribed,
                    actualMeanS = if (actuals.isEmpty()) null else round2(actuals.average()),
                    worstDeviationS = deviations.maxByOrNull { abs(it) }?.let { round2(it) },
                    repsWithinTolerance =
                    if (scorable) actuals.count { abs(it - def.prescribed!!) <= toleranceS } else 0,
                    repsEvaluated = if (scorable) actuals.size else 0,
                    scored = scorable && actuals.isNotEmpty(),
                )
            }
        val scoredDefs = defs.filter { it.scored && it.prescribed != null }
        // A rep is gradeable once at least one scored phase resolved for it.
        // A rep that resolved none is an absence, not a failure; counting it
        // as one is what graded a set of on-tempo drives as 0 of N.
        val gradeable = reps.filter { rep -> scoredDefs.any { def -> def.actual(rep) != null } }
        val eccConRatio = pairedEccConRatio(reps)
        val fullyCompliant =
            gradeable.count { rep ->
                scoredDefs.all { def ->
                    val actual = def.actual(rep)
                    actual == null || abs(actual - def.prescribed!!) <= toleranceS
                }
            }
        return TempoComplianceResult(
            prescribed = tempo,
            toleranceS = toleranceS,
            phases = phaseResults,
            repsFullyCompliant = fullyCompliant,
            repsEvaluated = gradeable.size,
            prescribedEccConRatio = ratioOf(schedule.eccentricS, schedule.concentricS),
            actualEccConRatio = eccConRatio,
            // The reps the ratio above was taken over, from the same
            // population, and only where there is a ratio to qualify (#88).
            actualEccConRatioReps = eccConRatio?.let { pairedReps(reps).size },
        )
    }

    /**
     * The reps the ecc:con ratio pairs: those that resolved an eccentric.
     * One statement of the population, read by the ratio and by its count, so
     * the two cannot describe different reps (#88).
     */
    private fun pairedReps(reps: List<RepAnalysis>): List<RepAnalysis> = reps.filter { it.eccS != null }

    /**
     * The set's measured ecc:con contrast, over the reps that resolved both
     * phases.
     *
     * Both means must be taken over the SAME reps. Dividing the mean of the
     * eccentrics that resolved by the mean of every rep's concentric produces
     * a number describing no rep that happened, and the error is not
     * one-signed: it depends on whether the reps that resolved an eccentric
     * also had slower-than-average drives. On the committed captures it ran
     * from a 36% overstatement to a 33% understatement. Issue #46.
     */
    private fun pairedEccConRatio(reps: List<RepAnalysis>): Double? {
        val paired = pairedReps(reps)
        if (paired.isEmpty()) return null
        return ratioOf(paired.mapNotNull { it.eccS }.average(), paired.map { it.conS }.average())
    }

    /**
     * Ecc:con contrast — the thing a tempo block actually trains. Report it,
     * but do not read it as a corrected compliance score: it says what the
     * contrast was, not whether the prescription was met.
     *
     * An earlier version of this comment claimed a measured multiplicative
     * bias — "a 2x spread in prescribed ratios came back as a 1.26x spread in
     * measured ones on field data". Retracted. Nothing here derives it, and it
     * cannot be derived here even in principle: the measured ratio does not
     * depend on the prescription at all, so checking that claim needs field
     * sets recorded to different prescribed tempos, and no committed capture
     * carries the tempo it was performed to.
     */
    private fun ratioOf(ecc: Double?, con: Double?): Double? {
        if (ecc == null || con == null || con <= 0.0) return null
        return round2(ecc / con)
    }

    /**
     * How far the reps of one set disagree with each other about range of
     * motion, as a percentage of the mean, or null when the set cannot say.
     *
     * A machine has ONE travel and a lifter range of motion varies a little,
     * so a large spread is a statement about the measurement rather than about
     * the lifter. Published beside meanRom_m so a consumer can see how much the
     * mean is worth; see issue 74, of which it is the readable half.
     *
     * OVER THE REPS THE ANALYSIS CAN BOUND, from issue #291 --
     * [RomBound.boundedReps], which keeps a rep whose answer is null. A
     * deviation taken over displacements nothing bounds is a claim about the
     * integrator rather than about the lifter.
     *
     * NULL below [RomBound.MIN_BOUNDED_REPS] of them, never 0.0 and never
     * 100.0. Dispersion over a single rep is undefined, and rendering an
     * undefined figure as a number is the defect this repo keeps re-learning.
     * On the committed field corpus NO capture has two bounded reps, so this
     * returns null on every one of them; `RomBoundCorpusTest` carries that
     * column and `RomWithholdingDifferentialTest` pins the eleven results.
     *
     * Population rather than sample deviation: the reps of the set ARE the
     * population, and there is no wider one being estimated.
     *
     * WHAT IT CANNOT TELL YOU. It cannot separate a segmenter that mismeasured
     * a good set from a lifter whose range genuinely varied, and no capture in
     * this corpus can settle that -- the only machine here with an
     * independently known travel is the leg curl rail. A large value says the
     * derived channels rest on displacements that disagree; it does not say
     * which rep is wrong. Narrowing the population does not change that: a
     * bounded rep is one whose travel the drift correction spent its whole
     * licensed budget on, not one whose distance is right.
     */
    fun romSpreadPct(reps: List<RepAnalysis>): Double? {
        // Over the reps whose displacement the analysis can BOUND, never over
        // every rep (#291). A dispersion is a claim about the lifter's range, and
        // a deviation taken over figures nothing bounds is a claim about the
        // integrator: field-42 set 7 published 98.1 % over six bench reps
        // performed to a 3010 count, from a rep reading 1.592 m on a lift that
        // travels about 0.45 m. RomBound is the one statement of which reps
        // qualify and of why; this function holds no second copy of the rule.
        val bounded = RomBound.boundedReps(reps)
        if (bounded.size < RomBound.MIN_BOUNDED_REPS) return null
        val roms = bounded.map { it.romM }
        val mean = roms.average()
        if (mean <= 0.0) return null
        val variance = roms.sumOf { (it - mean) * (it - mean) } / roms.size
        return round1(sqrt(variance) / mean * 100.0)
    }

    /**
     * What a set kept off the segmenter by [RepAnalysisPolicy.segmentsReps]
     * records: a carry prescribed in reps (#63). No reps, no figures, and
     * [RepAnalysisPolicy.WITHHELD_NOTE] in their place; the stream itself is
     * written with the row as usual.
     *
     * Built here rather than in `:app` so that what such a set records is
     * test-gated: `RecordViewModel` decides WHICH sets reach it, through the
     * policy, and calls this for the analysis.
     *
     * It names [NoRepsReason.CARRY_NOT_SEGMENTED] when the stream could have
     * been segmented -- [SensorCapturePolicy.MIN_ANALYSABLE_FRAMES] or more
     * samples -- and nothing when it could not, which is what a set with no
     * stream records: the word says which gate emptied the rep list, and on
     * too short a stream the carry gate is not the one that did.
     *
     * @param sampleCount how many samples the set's analysed stream holds.
     */
    fun withheldCarry(sampleCount: Int): SetAnalysis {
        require(sampleCount >= 0) { "a stream cannot hold $sampleCount samples" }
        return SetAnalysis(
            reps = emptyList(),
            sampleRateHz = 0.0,
            velocityLossPct = null,
            tempoCompliance = null,
            verdicts = listOf(RepAnalysisPolicy.WITHHELD_NOTE),
            noRepsReason =
            NoRepsReason.CARRY_NOT_SEGMENTED.takeIf { sampleCount >= SensorCapturePolicy.MIN_ANALYSABLE_FRAMES },
        )
    }

    private fun round1(x: Double) = Math.round(x * 10.0) / 10.0

    private fun round2(x: Double) = Math.round(x * 100.0) / 100.0

    private fun round3(x: Double) = Math.round(x * 1000.0) / 1000.0

    /**
     * The verdict published on a set refused for
     * [NoRepsReason.MOUNT_NOT_DECLARED].
     *
     * It states what the app DID -- moved the analysis, found no declaration
     * for the unit it moved to -- and claims nothing about a battery, a link
     * or a mounting it cannot see.
     *
     * "WHAT THE REST SCREEN SAYS" OPENED THIS KDOC AND IS DELETED. The rest
     * screen does not say it. `LastSetDetail.RepQualityCard` is that screen's
     * only reader of `verdicts`, and on a set that is not timed it returns at
     * `if (analysis.reps.isEmpty()) return` before reaching any of the three
     * charts that render them -- so a set refused here draws a "Last set"
     * card and then nothing. The lifter is left with a blank set and no
     * reason during the one window in which the set can still be corrected.
     * That is #138's defect on a new population and it is UNFIXED; this
     * commit's body names it as a remainder rather than assuming it away.
     *
     * WHERE THE VERDICT DOES ARRIVE. `SessionRepository.recordSet` serialises
     * the whole [SetAnalysis] into `SetRecordEntity.analysisJson`, and
     * `SessionDetailScreen` decodes it and draws `verdicts.forEach` OUTSIDE
     * its `reps.isNotEmpty()` block, so the history screen shows the line.
     * NOT the JSON export: `verdicts` is not a key of any exported object --
     * `Exporters.kt` never reads the field. What the export carries for this
     * set is `summary.noRepsReason`, the machine-readable half.
     *
     * All of that is read from source. Nothing in this repository has
     * rendered either screen on a device.
     */
    const val MOUNT_NOT_DECLARED_VERDICT =
        "No speed figures for this set: the main sensor didn't record it fully, and the " +
            "other one's mounting isn't known. The rep count still stands."
}

/** Deterministic rule-based coaching verdicts shown on the rest screen. */
object CoachingRules {
    fun verdicts(
        reps: List<RepAnalysis>,
        velocityLossPct: Double?,
        tempoCompliance: TempoComplianceResult?,
        targets: SetTargets,
    ): List<String> {
        val out = mutableListOf<String>()
        if (reps.isEmpty()) {
            out += "No reps detected in the sensor data. Check the sensor is switched on and clipped on firmly."
            return out
        }
        if (targets.countedReps != null && targets.countedReps != reps.size) {
            out += "Sensor resolved ${reps.size} of ${targets.countedReps} reps — " +
                "per-rep velocity and tempo below cover only those."
        }
        val counted = targets.countedReps ?: reps.size
        targets.plannedReps?.let { planned ->
            if (counted < planned) out += "Completed $counted of $planned planned reps."
            if (counted > planned) out += "Completed $counted reps, ${counted - planned} over plan."
        }
        targets.targetMeanConcentricVelocityMps?.let { target ->
            val mean = reps.map { it.meanConVelMps }.average()
            if (mean < target - 0.05) {
                out += "Bar speed low: mean concentric ${fmt(mean)} m/s vs target ${fmt(target)} m/s — " +
                    "consider reducing load."
            }
        }
        targets.velocityLossStopPct?.let { stop ->
            val best = reps.maxOf { it.meanConVelMps }
            val firstOver =
                reps.firstOrNull { best > 0 && (best - it.meanConVelMps) / best * 100.0 > stop }
            if (firstOver != null && firstOver.index < reps.size - 1) {
                out += "Velocity-loss stop ($stop%) was reached at rep ${firstOver.index + 1}; " +
                    "later reps exceeded the plan."
            }
        }
        // WRITTEN ON EVERY SET, WITHHELD ON SOME (#261).
        //
        // This rule fires on the figure alone and goes on doing so: the
        // sentence is frozen into the set's analysisJson at record time, so a
        // regime test here would leave every set already in the archive
        // reading exactly the same. The suppression is the reader's, in
        // CoachingVerdictPolicy (:core:model), which withholds this line -- and
        // only this line -- on a set VelocityLossRegime calls CONTROLLED. Its
        // FATIGUE_PREFIX is pinned against the text below by
        // CoachingVerdictPolicyContractTest in this module, so editing the
        // sentence without moving the constant fails a test rather than
        // silently unwiring the suppression -- measured by a mutation run
        // recorded in this branch's tip commit body, not asserted here.
        velocityLossPct?.let { loss ->
            if (loss > 35.0 && targets.velocityLossStopPct == null) {
                out += "High velocity loss ($loss%) — significant fatigue this set."
            }
        }
        tempoCompliance?.phases?.forEach { phase ->
            val worst = phase.worstDeviationS
            val missed = phase.repsEvaluated > 0 && phase.repsWithinTolerance < phase.repsEvaluated
            if (phase.scored && missed && worst != null) {
                val direction = if (worst < 0) "fast" else "slow"
                out += "Tempo (${phase.phase}): ${tempoRatio(phase, reps.size)}; " +
                    "worst was ${fmt(abs(worst))} s too $direction " +
                    "(target ${fmt(phase.prescribedS ?: 0.0)} s)."
            }
        }
        return out
    }

    /**
     * The "x/y reps on tempo" half of a tempo verdict line (#328).
     *
     * y is the phase's `repsEvaluated`: the reps that RESOLVED the phase, the
     * others having been dropped before anything was compared. So whenever
     * any rep of the analysis went unmeasured, the ratio is scoped to the
     * measured reps and the gap is stated, counted by [PhaseCoverage] over
     * every rep of the analysis -- the same rule, and the same
     * [of][PhaseCoverage.of], as the eccentric caption [eccentricTempoInsight]
     * that the rest screen draws on the same card (#89). Reps the lifter
     * counted and the sensor never segmented are not in that count; they are
     * the "Sensor resolved x of y reps" line's, written above in [verdicts].
     *
     * A fully measured phase keeps the x/y form byte for byte, because on
     * such a phase it is already a statement about every rep. NOT
     * RETROACTIVE: the verdicts are frozen into a set's analysisJson when it
     * is recorded, so a set recorded before this change keeps the line it was
     * written with. "Not measured" says nothing about what the lifter did on
     * that rep -- only that nothing measured the phase.
     */
    private fun tempoRatio(phase: PhaseComplianceResult, repCount: Int): String {
        val coverage = PhaseCoverage(measured = phase.repsEvaluated, of = repCount)
        val within = phase.repsWithinTolerance
        val measured = phase.repsEvaluated
        val clause = coverage.notMeasuredClause
        return if (clause == null) {
            "$within/$measured reps on tempo"
        } else {
            "$within of $measured measured ${if (measured == 1) "rep" else "reps"} on tempo · $clause"
        }
    }

    /**
     * The one-line caption under the rest screen's eccentric-time chart.
     *
     * Lifted verbatim out of `RecordScreen.EccTempoChart` so that it can be
     * tested at all: no test on the CI path renders a Compose chart, so while
     * this decision lived there nothing could execute it. It sits beside [verdicts] because
     * the same card renders both, two lines apart.
     *
     * The rep is named by its own [RepAnalysis.index], not by its position
     * among the reps that resolved an eccentric, and "Fatigue showing." means
     * the last rep PERFORMED rather than the last one measured. Those differ
     * exactly when the unmeasured reps are the late ones, which is the common
     * case: issue #33.
     */
    fun eccentricTempoInsight(reps: List<RepAnalysis>, targetEccS: Double, toleranceS: Double): String {
        // Carry each rep's own ordinal through the filter. Reps counted on the
        // drive alone are not charted and cannot be named, but they are still
        // reps, and the ones after them keep their place in the set.
        val measured = reps.mapNotNull { rep -> rep.eccS?.let { rep.index to it } }
        val lastRepIndex = reps.lastOrNull()?.index
        val worst = measured.maxByOrNull { abs(it.second - targetEccS) }
        return if (worst == null) {
            // Every rep was counted on the drive alone, so the chart above is
            // empty. Saying "All reps on tempo" here states that an unmeasured
            // phase was on tempo -- the same defect as the ratio, in words.
            // Say only what is known: this branch is also reached when NOTHING
            // was graded (an "X" up stroke leaves the eccentric as the only
            // scored phase), so it must not claim the drive was graded either.
            "Eccentric not measured this set."
        } else if (abs(worst.second - targetEccS) <= toleranceS) {
            // The worst MEASURED eccentric is in tolerance, which says nothing
            // about a rep whose eccentric nothing measured. So the sentence is
            // scoped to the measured reps whenever any went unmeasured, and
            // the gap is PhaseCoverage's count -- the rule the tempo chip's
            // note reads too (#89).
            val coverage = PhaseCoverage(measured = measured.size, of = reps.size)
            when {
                coverage.complete -> "All reps on tempo."
                measured.size == 1 -> "1 measured rep on tempo · ${coverage.notMeasuredClause}."
                else -> "All ${measured.size} measured reps on tempo · ${coverage.notMeasuredClause}."
            }
        } else {
            val delta = targetEccS - worst.second
            String.format(
                java.util.Locale.US,
                "Rep %d eccentric %.1f s — %.1f s too %s.%s",
                worst.first + 1,
                worst.second,
                abs(delta),
                if (delta > 0) "fast" else "slow",
                // The last rep of the set, not the last one measured. A rep
                // partway through a set says nothing about fatigue at the end
                // of it.
                if (delta > 0 && worst.first == lastRepIndex) " Fatigue showing." else "",
            )
        }
    }

    private fun fmt(x: Double) = String.format(java.util.Locale.US, "%.2f", x)
}
