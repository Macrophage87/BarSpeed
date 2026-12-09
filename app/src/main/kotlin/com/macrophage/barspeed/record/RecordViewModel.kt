package com.macrophage.barspeed.record

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.macrophage.barspeed.LiftingApp
import com.macrophage.barspeed.RecordingHolds
import com.macrophage.barspeed.SettingsStore
import com.macrophage.barspeed.VoiceCounter
import com.macrophage.barspeed.ble.AutoConnectManager
import com.macrophage.barspeed.ble.DeviceRegistry
import com.macrophage.barspeed.ble.DeviceRole
import com.macrophage.barspeed.data.CompletedSet
import com.macrophage.barspeed.data.SessionOpening
import com.macrophage.barspeed.data.SessionRepository
import com.macrophage.barspeed.data.SetJournal
import com.macrophage.barspeed.data.SetJournalHeader
import com.macrophage.barspeed.data.SetJournalStore
import com.macrophage.barspeed.dsp.CadencePlan
import com.macrophage.barspeed.dsp.ExplosivePeak
import com.macrophage.barspeed.dsp.ExplosivePeakMeter
import com.macrophage.barspeed.dsp.ExplosivePeakText
import com.macrophage.barspeed.dsp.ExplosivePullCounter
import com.macrophage.barspeed.dsp.HoldRelease
import com.macrophage.barspeed.dsp.LiftDirection
import com.macrophage.barspeed.dsp.LivePeak
import com.macrophage.barspeed.dsp.LiveRepCounter
import com.macrophage.barspeed.dsp.LiveRepCounters
import com.macrophage.barspeed.dsp.LiveRepFigures
import com.macrophage.barspeed.dsp.LiveSetState
import com.macrophage.barspeed.dsp.RepCall
import com.macrophage.barspeed.dsp.RepFigure
import com.macrophage.barspeed.dsp.RestStart
import com.macrophage.barspeed.dsp.SetAnalysis
import com.macrophage.barspeed.dsp.SetAnalyzer
import com.macrophage.barspeed.dsp.SetEnd
import com.macrophage.barspeed.dsp.SetTargets
import com.macrophage.barspeed.dsp.SpokenCall
import com.macrophage.barspeed.dsp.StackRollSignature
import com.macrophage.barspeed.dsp.StreamingSetTracker
import com.macrophage.barspeed.dsp.TempoSchedule
import com.macrophage.barspeed.dsp.TimedSetVoice
import com.macrophage.barspeed.dsp.liftDirection
import com.macrophage.barspeed.hrm.Hrv
import com.macrophage.barspeed.hrm.RrIngest
import com.macrophage.barspeed.model.AbandonedSetPolicy
import com.macrophage.barspeed.model.AddSetControl
import com.macrophage.barspeed.model.AddSetSlotKey
import com.macrophage.barspeed.model.AnalysedGeometry
import com.macrophage.barspeed.model.ArmedCapture
import com.macrophage.barspeed.model.ArmedDelivery
import com.macrophage.barspeed.model.ArmedLinks
import com.macrophage.barspeed.model.ArmedSilencePolicy
import com.macrophage.barspeed.model.BodyWeightPromptPolicy
import com.macrophage.barspeed.model.ConnectionState
import com.macrophage.barspeed.model.CorrectedRatingRow
import com.macrophage.barspeed.model.CountAndRatingDraft
import com.macrophage.barspeed.model.CountingPolicy
import com.macrophage.barspeed.model.EffortAsk
import com.macrophage.barspeed.model.EffortScale
import com.macrophage.barspeed.model.ExerciseDef
import com.macrophage.barspeed.model.ExerciseKind
import com.macrophage.barspeed.model.ForegroundStartFailure
import com.macrophage.barspeed.model.HeldStatements
import com.macrophage.barspeed.model.HoldEndPolicy
import com.macrophage.barspeed.model.HoldEndSource
import com.macrophage.barspeed.model.HrSample
import com.macrophage.barspeed.model.Implement
import com.macrophage.barspeed.model.ImuSample
import com.macrophage.barspeed.model.JournalSetFacts
import com.macrophage.barspeed.model.LastRanSet
import com.macrophage.barspeed.model.LatestSession
import com.macrophage.barspeed.model.LeadInPolicy
import com.macrophage.barspeed.model.LiveCountReadout
import com.macrophage.barspeed.model.LiveFallback
import com.macrophage.barspeed.model.LiveFallbackPolicy
import com.macrophage.barspeed.model.LiveFeed
import com.macrophage.barspeed.model.LiveFeedPolicy
import com.macrophage.barspeed.model.NextSetCall
import com.macrophage.barspeed.model.NextSetInputs
import com.macrophage.barspeed.model.NextSetSlot
import com.macrophage.barspeed.model.NextSetStatements
import com.macrophage.barspeed.model.OffPlanHold
import com.macrophage.barspeed.model.Phase
import com.macrophage.barspeed.model.PlanSessionAutoOpen
import com.macrophage.barspeed.model.PlanSessionDef
import com.macrophage.barspeed.model.PrepCase
import com.macrophage.barspeed.model.PrepWindow
import com.macrophage.barspeed.model.PrepWindowPolicy
import com.macrophage.barspeed.model.PreviewSet
import com.macrophage.barspeed.model.ProgressionKind
import com.macrophage.barspeed.model.RecordedLift
import com.macrophage.barspeed.model.RecordedSensors
import com.macrophage.barspeed.model.RecordedTimeZone
import com.macrophage.barspeed.model.RecordingHold
import com.macrophage.barspeed.model.RecordingServicePolicy
import com.macrophage.barspeed.model.RemoveSetControl
import com.macrophage.barspeed.model.RemoveSetTarget
import com.macrophage.barspeed.model.RepAnalysisPolicy
import com.macrophage.barspeed.model.RepCountPolicy
import com.macrophage.barspeed.model.RepCounter
import com.macrophage.barspeed.model.RepTap
import com.macrophage.barspeed.model.ResolvedGeometry
import com.macrophage.barspeed.model.RestClockPolicy
import com.macrophage.barspeed.model.RestControl
import com.macrophage.barspeed.model.RestControlPolicy
import com.macrophage.barspeed.model.ResumeLanding
import com.macrophage.barspeed.model.SecondaryCapture
import com.macrophage.barspeed.model.SensorCapturePolicy
import com.macrophage.barspeed.model.SensorLossPolicy
import com.macrophage.barspeed.model.SensorLossWatch
import com.macrophage.barspeed.model.SensorRole
import com.macrophage.barspeed.model.SensorRoster
import com.macrophage.barspeed.model.SessionCloseState
import com.macrophage.barspeed.model.SessionResumePolicy
import com.macrophage.barspeed.model.SetCancelPolicy
import com.macrophage.barspeed.model.SetClockPolicy
import com.macrophage.barspeed.model.SetCompletionPolicy
import com.macrophage.barspeed.model.SetEndKind
import com.macrophage.barspeed.model.SetGeometryPolicy
import com.macrophage.barspeed.model.SetLimiter
import com.macrophage.barspeed.model.SetLoadPolicy
import com.macrophage.barspeed.model.SetRepsPolicy
import com.macrophage.barspeed.model.SetShortfallPolicy
import com.macrophage.barspeed.model.SetVoicePolicy
import com.macrophage.barspeed.model.SetWriteState
import com.macrophage.barspeed.model.SideChoicePolicy
import com.macrophage.barspeed.model.SkipSetControl
import com.macrophage.barspeed.model.SkipSetTarget
import com.macrophage.barspeed.model.SkippedSet
import com.macrophage.barspeed.model.StackMountSignal
import com.macrophage.barspeed.model.Stage
import com.macrophage.barspeed.model.StoredSet
import com.macrophage.barspeed.model.Tempo
import com.macrophage.barspeed.model.TempoAdjustPolicy
import com.macrophage.barspeed.model.TimedSetEndPolicy
import com.macrophage.barspeed.model.UnguidedSetCall
import com.macrophage.barspeed.model.UnwrittenClose
import com.macrophage.barspeed.model.VelocityLossRegime
import com.macrophage.barspeed.model.VoiceCue
import com.macrophage.barspeed.model.VoiceMilestonePolicy
import com.macrophage.barspeed.model.VoiceStatus
import com.macrophage.barspeed.model.WeightUnit
import com.macrophage.barspeed.model.armedCaptureOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId

/**
 * How the set felt, tapped at the moment the set ends. The effort grid IS the
 * end-set control — one tap finishes the set and logs the rating, rather than
 * ending the set and then asking on a separate screen.
 */
/**
 * What the lifter said about a set: a rung of the effort scale, or the failure
 * tile, and never both.
 *
 * No warm-up member since #187. Warm-up is a property of the set rather than a
 * rating of it, declared by the plan and carried on the slot -- the tile that
 * used to set it here stored `rpe = null` alongside it, which discarded the
 * effort of every warm-up set by construction.
 */
data class SetRating(val rpe: Int?, val failed: Boolean)

/** One planned set, flattened from the plan into an ordered queue. */
data class PlannedSlot(
    val exercise: ExerciseDef,
    /** [exercise]'s direction and sensor mounting, with where each value came from. */
    val geometry: ResolvedGeometry,
    val setIndexInExercise: Int,
    val setsInExercise: Int,
    val reps: Int?,
    /** Hold/carry seconds for timed sets (plank, farmer's walk); null for rep sets. */
    val durationS: Int? = null,
    /**
     * The rep count the PLAN declared for this set, frozen and never written
     * back to, the way [plannedLoadKg] is for load and [plannedTempo] for tempo.
     *
     * [reps] carries the lifter's edit once `advancedState` has baked it in;
     * this does not. Three things turn on the difference. It is what lets
     * [SetRepsPolicy.standingStatedReps] tell "the plan prescribes 10 / 8 / 6"
     * from "the lifter changed the count and it is still standing", which is
     * the whole of #174's trap. It is what the export publishes as
     * `plannedReps`, so a coach can see the deviation -- until now the export
     * published the edit and called it the plan (#157). And it is what the
     * rest screen's card strikes the changed count against, so a count
     * changed and changed back no longer reads as no change (#170 item 6).
     *
     * Null on a slot the plan declared no count for, and on a slot built
     * before this field existed -- nothing persists a PlannedSlot, so the
     * second case lives only inside one running session.
     */
    val plannedReps: Int? = null,
    /** The same for a hold or carry's seconds, frozen beside [durationS]. */
    val plannedDurationS: Int? = null,
    val loadKg: Double?,
    val plannedLoadKg: Double?,
    val tempo: String?,
    /**
     * The tempo the PLAN declared for this set, frozen and never written back
     * to, the way [plannedLoadKg] is for load.
     *
     * [tempo] carries the lifter's adjustment once `advancedState` has baked it
     * in; this does not, which is what lets
     * [TempoAdjustPolicy.standingAdjustedTempo] tell "the plan prescribes a
     * tempo change for the next set" from "the lifter changed the tempo and it
     * is still standing". Comparing two `tempo` fields would compare a value
     * against itself.
     *
     * Null on a slot the plan declared no tempo for, and on a slot built before
     * this field existed -- nothing persists a PlannedSlot, so the second case
     * lives only inside one running session.
     */
    val plannedTempo: String? = null,
    /** Unilateral sets: "left" or "right". */
    val side: String? = null,
    /**
     * The side the PLAN declared for this set, frozen and never written back
     * to, the way [plannedTempo] is for tempo and [plannedReps] for the count.
     *
     * [side] carries the lifter's choice once `advancedState` has baked it in;
     * this does not. It is what the export publishes as `plannedSide`, so a
     * coach can see that the lifter swapped arm order, and it is what the
     * rest-screen card strikes the changed side against. Until #215 there was
     * no second field at all and `side` was a copy of the prescription with
     * nowhere for a worked side to go -- issue #144.
     *
     * Null on a bilateral slot, on an APPENDED set -- prescribed by nothing,
     * so every frozen field on it is null -- and on a slot built before this
     * field existed; nothing persists a PlannedSlot, so the third case lives
     * only inside one running session.
     */
    val plannedSide: String? = null,
    /**
     * How many identical objects this exercise block is held with, as the plan
     * declared it. DISPLAY ONLY: [loadKg] and [plannedLoadKg] are the TOTAL
     * across all of them, and nothing divides either. See [ImplementLoad].
     */
    val implementCount: Int? = null,
    /**
     * What KIND of object this exercise's load sits on, as the plan declared
     * it -- barbell, dumbbell or other (#253).
     *
     * Not nullable and not inferred: an omitted declaration IS
     * [Implement.OTHER], resolved once at flatten time by
     * [Implement.ofPlan]. DISPLAY ONLY, like [implementCount] beside it -- it
     * decides the "Up next" card's second line and reaches nothing that is
     * stored, exported or summed.
     */
    val implement: Implement = Implement.OTHER,
    /**
     * The bar this exercise is loaded on, in kilograms, where the plan
     * declared one (`bar_lb` / `bar_kg`); null takes the unit's standard bar,
     * 45 lb or 20 kg.
     *
     * Kilograms because that is the canonical unit for every load in this app,
     * so a pound-authored bar and a kilogram-authored one are the same number
     * by the time anything reads them. DISPLAY ONLY: it is subtracted from
     * nothing that is recorded, and the load the set writes is the plan's
     * total, bar included, exactly as it was before this key existed.
     */
    val barKg: Double? = null,
    /**
     * The part of the plan's coaching cue shown with the set without the lifter
     * touching the phone: the exercise's `description` (or its older `notes`
     * when it declares no description), plus this set's own `note`. Built by
     * `PlanNoteDisplay.forSet`, which is where the precedence is pinned.
     */
    val exerciseNotes: String? = null,
    /**
     * The rest of that cue — the exercise's `additional_notes`, and its `notes`
     * when a `description` displaced them. Drawn only once the lifter expands
     * the note, so nothing that decides how the set is performed is in here.
     * Null when the plan wrote nothing beyond the visible line.
     */
    val exerciseNotesBehindTap: String? = null,
    val targetMeanConVelMps: Double? = null,
    val velocityLossStopPct: Double? = null,
    val restS: Int? = null,
    /**
     * Prep the plan declared for this exercise, in seconds; null when it
     * declared none. Resolved against the lifter's adjustment and the default by
     * [LeadInPolicy], never read raw.
     */
    val prepS: Int? = null,
    /**
     * What the plan declared for this set: the set's own `sensors` where it has
     * one, else the exercise block's, else null when neither declared anything
     * (#156).
     *
     * SINCE #198 NOTHING READS IT. Capture is decided by the hardware -- see
     * [SensorCapturePolicy.roster], which takes no count -- and there is no
     * lifter adjustment and no resolution left: `SettingsStore.sensorCounts`,
     * `setSensorCount` and `SENSOR_COUNT_KEY_PREFIX` are gone, and
     * `SensorCapturePolicy` no longer declares `resolve`, `planned` or `clamp`.
     * It is carried here only so a slot still states what its plan said, and it
     * decides nothing; a reader must not take its presence as evidence that a
     * count reaches the record flow.
     *
     * KEPT rather than deleted, and the reason is a pin rather than sentiment:
     * `AppendedSlotTest` asserts field by field which values an appended set
     * inherits, and `sensors` is one of them. Deleting the field deletes that
     * coverage of the append rule in a round whose whole subject is prose, so
     * the false KDoc is deleted instead and the field is labelled dead.
     * Retiring it is #198's remainder, not its fix.
     */
    val sensors: Int? = null,
    val isExerciseChange: Boolean = false,
    /**
     * The plan declared this set preparatory -- a ramp set, a warm-up (#187).
     *
     * Frozen from the plan at flatten time and never written back to: it is a
     * declaration about what the set is FOR, and nothing the lifter does
     * during the set changes that. It is not a rating and does not touch one;
     * a warm-up set is rated on the same scale as any other set, which is the
     * whole reason it stopped being a tile.
     *
     * False on an ad-hoc set and on a set the lifter appended, because
     * neither has a plan to have declared it and the app offers no control
     * that says so. That is a gap rather than a statement, and it is named in
     * the commit body rather than papered over with a default that would
     * claim the lifter said something.
     */
    val warmup: Boolean = false,
    /**
     * True when the LIFTER appended this slot to the exercise mid-session and
     * the plan did not prescribe it (#177).
     *
     * An appended slot carries NO prescription at all -- [plannedLoadKg],
     * [plannedReps], [plannedDurationS] and [plannedTempo] are all null on it,
     * and that is a statement rather than a gap. Its [loadKg], [reps],
     * [durationS] and [tempo] are what the lifter was standing on at the moment
     * they added it: the corrected load, not the plan's, which is the whole
     * point of the control. Three things read the difference. The change-set
     * dialog's captions must not claim a prescription that does not exist
     * (#175). The frozen declarations must stay frozen for the sets that DO
     * have one, so a descending 10 / 8 / 6 keeps descending (#157, #174). And
     * the set write carries this flag through to the export, where it is what
     * stops an appended set occupying a prescribed slot and corrupting the
     * adherence a coach reads.
     */
    val isAddedSet: Boolean = false,
    /**
     * Which dimension the post-set grid raises on this exercise, read from the
     * plan's `progression` key at flatten time (#214, schema 1.11).
     *
     * [ProgressionKind.WEIGHT] on a slot the plan said nothing about, which is
     * exactly what an omitted key means, so no session recorded before 1.11
     * behaves differently. It is carried on the SLOT rather than looked up
     * again at the rest screen because the exercise the grid is about is the
     * one that just finished, and by the time that screen draws
     * `currentExercise` is already the movement coming up -- the same reason
     * [SetFeedback] freezes its own copy of the exercise.
     *
     * An appended slot inherits it through the `copy` in `appendedState`: one
     * more set of an exercise progresses the way that exercise progresses.
     * An ad-hoc set has no slot at all and so is never offered the grid.
     */
    val progression: ProgressionKind = ProgressionKind.WEIGHT,
    /**
     * Whether [exercise]'s `sensorInverted` came from the stack inversion rule
     * alone -- `SetGeometryPolicy.stackRuleApplied`, read at flatten time
     * (#323). Carried on the slot because the plan declaration it is read
     * from is gone by the end of the set, and the end of the set is the only
     * place an analysed unit exists to check it against.
     *
     * False on a slot the plan built no rule into, which is what every slot
     * built before this field existed means. An appended slot inherits it
     * through the `copy` in `appendedState`, with the exercise it describes.
     */
    val stackRuleApplied: Boolean = false,
) {
    /**
     * Whether this slot is measured on the clock, which is a question about the
     * SET, not about the exercise. Agrees with [PlanSetDef.isTimed]
     * on PlanExerciseDef's sets, the same rule stated where the plan is parsed;
     * this used to add `|| exercise.isTimed` and so answered a different
     * question — what the movement usually is — with the result that a plan
     * prescribing reps of a hold got a stopwatch, a fabricated 60 s target from
     * the untouched duration field, no rep counter, and a rep count the lifter
     * could not correct afterwards.
     */
    val isTimed: Boolean get() = durationS != null
}

/**
 * This slot as the session preview reads it (#202).
 *
 * A PROJECTION, not a re-reading of the plan: every field is copied straight
 * off the slot the record flow is going to run, with no arithmetic and no
 * second consultation of `PlanSessionDef`. That is what stops the preview and
 * the first set's "Up next" card ever disagreeing -- they are the same queue,
 * and their text has one source: the card draws `SetCardValues.of` with the
 * plan's displaced figures struck, and `SessionPreviewPolicy.setLine` is that
 * same `of` rendered plain.
 *
 * It takes [loadKg], [reps], [durationS] and [tempo] -- the STANDING values --
 * rather than their frozen `planned*` twins, because the preview answers "what
 * am I about to lift", which is the question the record flow answers too.
 */
fun PlannedSlot.previewSet(): PreviewSet = PreviewSet(
    exerciseName = exercise.displayName,
    kind = exercise.kind,
    bodyweight = exercise.bodyweight,
    setIndexInExercise = setIndexInExercise,
    setsInExercise = setsInExercise,
    reps = reps,
    durationS = durationS,
    loadKg = loadKg,
    tempo = tempo,
    side = side,
    implementCount = implementCount,
    restS = restS,
    warmup = warmup,
    // Which dimension this exercise steps up on (#235), copied off the slot
    // like every other field here. ProgressionKind.ofPlan already resolved the
    // plan's key at flatten time, so this is the same value the post-set grid
    // will read -- one reading of the plan, two surfaces.
    progression = progression,
)

data class SetFeedback(
    val exerciseName: String,
    val loadKg: Double,
    /**
     * The ADDED load of the same set, which on body-weight work is a different
     * number from [loadKg]: that one is [SetLoadPolicy.totalKg], the lifter's
     * own mass included. Carried separately because it is the only one of the
     * two that may be divided across implements -- halving [loadKg] would
     * print "2 × 50 kg" for a 20 kg weighted dip at 80 kg body weight.
     */
    val addedKg: Double,
    /**
     * Whether the movement puts the lifter's own mass in the path -- the
     * exercise's `bodyweight` declaration, frozen with the rest of the write.
     *
     * Carried so the rest screen's load correction can apply the right rule
     * without asking the live queue, which has already moved on to the set
     * coming up by the time that row draws. It decides two things:
     * [addedKg] renders in #160's "BW + 10 kg" notation rather than as a bare
     * number, and a correction may take it below zero for band or machine
     * assistance.
     */
    val bodyweight: Boolean,
    /** The plan's declared implement count for the set just finished, if any. */
    val implementCount: Int?,
    /**
     * What kind of movement the set was, frozen with the rest of the write
     * (#237).
     *
     * Carried so the rest screen's record line can say "45s carry" for a
     * farmer's walk and "30s hold" for a plank -- the same two words the "Up
     * next" card uses, which is the whole point of the two reading as one
     * another. Nothing on this screen could tell the two apart before, and the
     * hold correction's "Held" label still cannot; that label is a near
     * neighbour of this change and is left alone rather than folded in.
     *
     * [explosive] is the SAME fact narrowed to one member and is deliberately
     * left standing rather than re-derived here: it has four call sites on this
     * screen and turning it into a computed property is a refactor #237 did not
     * ask for. That the two can drift is named, not fixed.
     */
    val kind: ExerciseKind,
    val analysis: SetAnalysis,
    /**
     * The count the row was WRITTEN with: the tally the app kept where it kept
     * one, and the DSP's own count where it did not (#237 round 2).
     *
     * Frozen here because NEITHER of the two fields the box read before can
     * still say it once the set is over. [repsOverride] is seeded with the
     * tally at set end -- see `restingState` -- so on a manual set it is not a
     * correction at all; and [analysis] carries an EMPTY rep list for a set no
     * sensor counted, so `analysis.reps.size` is 0. Striking one against the
     * other drew "0 reps" through on every guided and every sensorless set,
     * against a figure nobody had corrected.
     *
     * This is the left-hand operand of that pair, and it is EQUAL to
     * [repsOverride] until the lifter actually corrects the count -- which is
     * what makes an uncorrected set draw one figure rather than two.
     */
    val recordedReps: Int,
    val plannedReps: Int?,
    val tempo: String?,
    val actualDurationS: Int? = null,
    /**
     * Which of the four things that can end a hold decided [actualDurationS]
     * (#259), or null on a set that is not timed and on a set recorded before
     * database v19.
     *
     * The rest screen's duration correction reads it, and nothing else does:
     * `HoldEndPolicy.downStepsS` offers a larger down step wherever the walk
     * back to the phone is still inside the figure. It becomes
     * [HoldEndSource.CORRECTED] the moment the lifter restates the seconds,
     * which is the same word the row then holds.
     */
    val durationEndedBy: HoldEndSource? = null,
    val plannedDurationS: Int? = null,
    val side: String? = null,
    /** Olympic-lift style set: peak velocity is the headline metric. */
    val explosive: Boolean = false,
    /**
     * The SENSOR counted this set's reps (`SetEndKind.SENSOR_COUNTED`). Read by
     * the rest screen's effort question, which asks such a set when it arrives
     * unrated -- it was ended with END SET (UX review 2026-11-06, record-live F6).
     */
    val sensorCounted: Boolean = false,
    /**
     * Which question this set's velocity loss answers, and therefore which
     * figure the rest screen leads with (#250).
     *
     * Resolved once, from the geometry FROZEN on the pending write -- the same
     * object the row stores and the export later re-derives this word from --
     * rather than from live state or from the exercise definition as it stands
     * when the rest screen draws. `kind` and `explosive` beside it read the
     * pending write's ExerciseDef and could in principle disagree with the
     * resolved geometry; that they are two facts is named at `kind` already
     * and is not fixed here.
     *
     * Null where the regime is not decidable, and null draws the chips exactly
     * as they drew before this existed.
     */
    val velocityLossRegime: VelocityLossRegime? = null,
    /** Manually entered/corrected rep count; overrides the sensor count when set. */
    val repsOverride: Int? = null,
    /**
     * Seconds the lifter stated for a hold or a carry on the rest screen,
     * overriding what was recorded when the set ended (#168).
     *
     * Null is no correction, not zero seconds: a hold corrected DOWN to zero
     * is a different statement from one never corrected, and the display says
     * so.
     */
    val durationOverrideS: Int? = null,
    /**
     * The ADDED load the lifter stated for this set on the rest screen,
     * overriding what it was recorded with (#205).
     *
     * Null is no correction, not a zero load: a set corrected DOWN to an empty
     * bar is a different statement from one never corrected, and the row's own
     * label says which of the two it is showing.
     *
     * The ADDED load and never the total, for [addedKg]'s reason: the total is
     * derived from it by [SetLoadPolicy.correctedTotalKg] at the write, from
     * the body-weight term this set was actually recorded with.
     */
    val loadOverrideAddedKg: Double? = null,
    /**
     * Which scale this set was RATED on, frozen with everything else (#244).
     *
     * The rest screen re-opens the same grid to correct a rating, and it must
     * ask in the dimension the set was rated in rather than in whatever the
     * plan says now. Frozen for [bodyWeightKg]'s reason and a sharper one: a
     * plan is editable and deletable, so an exercise's `progression` can move
     * -- or the whole plan can be gone -- while the set that was rated under
     * it is still on the rest screen. This is the same value
     * `completedSetOf` writes into the row's `rpeScale`, resolved by TWO
     * calls to `EffortScale.askFor` on the same frozen [PendingSetWrite] --
     * one in `completedSetOf` and one here in `restingState` -- so they
     * cannot differ today, and nothing in this repository would catch it if
     * one call's arguments moved and the other's did not.
     */
    val rpeAsk: EffortAsk,
) {
    // Against [recordedReps] rather than the analysis, so this and the box's
    // struck pair read the same left-hand figure. Pinned by nothing: the ONE
    // construction site sets `recordedReps = p.manualReps ?: p.liveReps ?:
    // analysis.reps.size` and `repsOverride = p.manualReps`, so a null override
    // still means this reads [recordedReps]. The clause that stood here --
    // "a null override implies a null manualReps implies `recordedReps ==
    // analysis.reps.size`" -- is DELETED: since #286 a null override on a
    // sensor-counted set means recordedReps is the LIVE count, which is not the
    // analysis's and is the number the lifter heard.
    val effectiveReps: Int get() = repsOverride ?: recordedReps

    /** The added load this set stands at now, the correction ahead of the record. */
    val effectiveAddedKg: Double get() = loadOverrideAddedKg ?: addedKg

    /**
     * The body-weight-inclusive load this set stands at now.
     *
     * Computed by the same function the write uses, from the same pair, so
     * what the rest screen shows and what the row holds cannot disagree.
     */
    val effectiveLoadKg: Double get() = SetLoadPolicy.correctedTotalKg(loadKg, addedKg, effectiveAddedKg)

    /**
     * Seconds this set stands at now, the lifter's correction ahead of the
     * recorded figure. Null on a set that is not timed at all.
     */
    val effectiveDurationS: Int? get() = durationOverrideS ?: actualDurationS
}

/** One pick in the chooser SWITCH EXERCISE opens. */
data class ExerciseChoice(val exerciseId: String, val displayName: String, val setsLeft: Int)

/**
 * Everything the set-end write needs, frozen at the moment the set ended.
 *
 * The point of freezing it is the retry. Half of these are read from live UI
 * state and two are read from the clock, so recomputing them on a second
 * attempt would store a different set from the one the lifter finished:
 * [actualDurationS] and [endedAtMs] would both have moved, and [orderIdx] reads
 * a counter the successful write increments.
 *
 * The sample lists are the buffers copied out, not the buffers themselves, so
 * they survive this ViewModel being destroyed while the write is still running.
 */
private data class PendingSetWrite(
    val exercise: ExerciseDef,
    /** [exercise]'s direction and mounting, frozen with everything else. */
    val geometry: ResolvedGeometry,
    /**
     * `ArmedCapture.analysedSignal`: what the analysed unit's own roll said
     * about riding the load, frozen with the samples it was read from. Handed
     * to `SetAnalyzer.analyze`, which refuses a mount-free fallback onto a unit
     * it reads as [StackMountSignal.ON_STACK] (#279). Not stored.
     */
    val analysedSignal: StackMountSignal,
    val slot: PlannedSlot?,
    val isTimed: Boolean,
    val loadKg: Double,
    /** Paired with [loadKg] by [SetLoadPolicy.recordedPlannedLoadKg], same scale. */
    val plannedLoadKg: Double?,
    val addedKg: Double,
    /**
     * The body weight [loadKg] was computed with, frozen at the moment the set
     * ended, or null on a set with no body-weight term (#220).
     *
     * Frozen with everything else and never re-read: the app holds ONE body
     * weight and the lifter can change it between sets, so a figure read at
     * write time or at export time would be attributed to arithmetic it took
     * no part in.
     */
    val bodyWeightKg: Double?,
    /**
     * The rep count the PLAN prescribed, frozen from `PlannedSlot.plannedReps`
     * and never the lifter's edit. This is the figure the set is RECORDED
     * against and the one the export publishes as `plannedReps`; until #174 it
     * was the edit, so a coach reading the export could not see that the lifter
     * had deviated at all (#157).
     */
    val plannedReps: Int?,
    /**
     * The rep count the set was actually WORKING TO: the prescription unless
     * the lifter stated another, in which case theirs.
     *
     * Separate from [plannedReps] because the two answer different questions
     * and only one of them can be right per consumer. This one judges -- the
     * short-set derivation, the effort grid's gate, the guide's count, the
     * rest-screen feedback -- because a lifter who said "6 today" and did 6 did
     * not fail. [plannedReps] records, because what the plan asked for is not
     * changed by the lifter saying otherwise. Collapsing them is the defect
     * either way round.
     */
    val targetReps: Int?,
    val manualReps: Int?,
    /**
     * What the sensor's live detector counted during the set, or null where no
     * live counter ran (#286).
     *
     * `RepCountPolicy.recorded` produces this and [manualReps] together, and
     * both are non-null on exactly one shape of set: a sensor-counted one the
     * lifter corrected. `SetRecordEntity.liveReps` states what the column means
     * and what its null covers.
     */
    val liveReps: Int?,
    /**
     * The live tracker's latch as the set ended --
     * `StreamingSetTracker.publishedCountTrusted` -- or null where no tracker
     * covered the end (#302): none was fed a sample, or the readout was given
     * up at a withhold and the tracker dropped.
     *
     * Frozen here, at [RecordViewModel.endSet], with everything else, because
     * the next set's [RecordViewModel.beginSet] replaces the tracker and a
     * retried write must store the same answer. It describes the VELOCITY path
     * and not the count, and nothing on the lifter's screens reads it: it goes
     * to the row and from there to the export, and no further.
     */
    val liveCountTrusted: Boolean?,
    /**
     * An explosive pull's live peak figures as the set ended, one per rep that
     * had one, or null on every other set. Frozen at [RecordViewModel.endSet]
     * for [liveCountTrusted]'s reason: the next set replaces the meter.
     */
    val livePeaks: List<LivePeak>?,
    val side: String?,
    /**
     * The arm the PLAN prescribed, frozen beside [side] the way [plannedReps]
     * is frozen beside [targetReps]. Null on an ad-hoc set, which no plan
     * prescribed anything for.
     */
    val plannedSide: String?,
    val tempoText: String?,
    /** The hold seconds the PLAN prescribed, frozen. Recorded and exported. */
    val plannedDurationS: Int?,
    /** The hold seconds the set was working to. Judges, as [targetReps] does. */
    val targetDurationS: Int?,
    val actualDurationS: Int?,
    /**
     * Which of the four things that can end a hold decided [actualDurationS]
     * (#259), or null on a set that is not timed.
     *
     * Frozen with the seconds, from one `HoldEndPolicy` answer, so the row, the
     * export and the rest screen's correction control all read the same word.
     */
    val durationEndedBy: HoldEndSource?,
    /** The prep prescribed and the prep that played, frozen too. */
    val plannedPrepS: Int?,
    val prepS: Int?,
    /**
     * Where the prep was, or null where this set has no window to state
     * (#185).
     *
     * Built by `PrepWindowPolicy` and frozen here with everything else. The
     * seconds are already carried by [prepS]; this is the INTERVAL, on the
     * clock the raw samples are stamped with, which is what an analysis needs
     * to know which rows precede the set rather than how many of them there
     * were.
     */
    val prepWindow: PrepWindow?,
    /**
     * Whether this set's WORK PHASE began, frozen with everything else (#216).
     *
     * The companion of [prepWindow] and a different question: that one says
     * whether the prep INTERVAL can be stated, this says whether the work
     * happened at all. They differ on a set with no prep, where there is no
     * interval and the work began at the tap, and on a set whose two instants
     * inverted, where the window is refused and the work did begin.
     * `AbandonedSetPolicy.workBegan` owns the rule.
     */
    val workBegan: Boolean,
    val startedAtMs: Long,
    val endedAtMs: Long,
    /**
     * The instant the rest AFTER this set runs from, frozen with everything
     * else (#178).
     *
     * `RestClockPolicy.startedAtMs` owns the rule and is asked once, at the
     * freeze, because two readers now take this instant: the countdown the
     * lifter watches and the heart-rate window the archive publishes as the
     * next set's `rest_before_hrm`. Computing it twice is how those two come
     * to disagree, which is the defect #178 measured at 53.06 s.
     */
    val restStartedAtMs: Long,
    val orderIdx: Int,
    val samples: List<ImuSample>,
    val hrSamples: List<HrSample>,
    /** The rest window before this set, frozen with everything else. */
    val restHrSamples: List<HrSample>,
    val cues: List<VoiceCue>,
    /**
     * The instants a rep was counted this set, frozen with everything else
     * (#158) -- on a guided set the guide's per-cycle count, not an observed
     * rep (#294).
     *
     * Taken from the journal rather than from a buffer of this class's own,
     * because the journal is already the one writer every mark goes through:
     * `addManualRep` and the guided runner's `onRepCounted` both call
     * [SetJournal.appendRepMark] and nothing else records a mark. A second
     * accumulator here would be a second thing to remember at each of those
     * sites, and the artifact it fed -- the stored set -- would then be able
     * to disagree with the recovered capture about which reps happened.
     *
     * The cost is stated rather than hidden: when no journal could be opened,
     * the marks of that set are lost. That is the same window in which the
     * interrupted-set capture does not exist either, and before this the
     * marks were discarded on every set regardless.
     */
    val repMarks: List<Long>,
    /**
     * What this set was armed with, and the capture from the accelerometer
     * that is not analysed -- both frozen with everything else (#156).
     *
     * [samples] keeps its meaning: the ANALYSED stream. [secondary] is null on
     * every one-sensor set, and non-null when a role was armed and the
     * analysis was not pointed at it -- with an empty sample list where that
     * unit produced nothing, which is the state the repository turns into "no
     * row, and the declaration still names it", with its handful of rows
     * where it delivered too few frames to analyse (#209), and since #242 and
     * #287 with its whole capture where the analysis moved off it for a short
     * span or for never moving -- each archived like any other capture.
     */
    val sensors: RecordedSensors?,
    val secondary: SecondaryCapture?,
    val rating: SetRating?,
    val planName: String?,
    val planSessionName: String?,
    val targets: SetTargets,
)

/**
 * Which stream the live readout follows right now, from what has arrived so
 * far (#210).
 *
 * A free function taking what it needs rather than a member: detekt's
 * `LargeClass` counts [RecordViewModel]'s lines against a default of 600, and
 * this branch put it over -- `:app:detekt` is CI's first step. The three below say "for
 * [liveFeedOf]'s reason" and mean this paragraph; they used to name
 * `armedCaptureOf`, which since #212 lives in `:core:model` and no longer
 * carries it.
 *
 * THE LATCH. Once the readout has moved off the armed stream it stays moved,
 * for the whole set. That is [LiveFeedPolicy]'s rule and not this function's,
 * and it is carried across frames by RecordViewModel.liveFedBy, which this
 * takes as [fedBy] and whose next value is the answer's own role.
 *
 * BOTH COLLECTORS RUN ON viewModelScope, whose dispatcher is the main one, so
 * the two calls to this are serialised by the same thread that writes the
 * screen state. That is what makes the latch a plain field.
 *
 * The DECISION is [LiveFeedPolicy.liveFeed]'s, in `:core:model` where a test
 * runs on it. What is left here is the same lookup [armedCaptureOf] does --
 * roles as keys, frame counts as values -- so the live half and the set-end
 * half read one another's vocabulary rather than two spellings of it.
 *
 * COUNTS, NOT BUFFERS. [armedCaptureOf] hands the analysis a list of samples
 * and must therefore hold both; this decides nothing about what is recorded,
 * so it takes the sizes and cannot reach a sample at all.
 */
internal fun liveFeedOf(
    armed: RecordedSensors?,
    secondaryRole: SensorRole?,
    fedBy: SensorRole?,
    analysedFrames: Int,
    secondaryFrames: Int,
): LiveFeed {
    val framesByRole = buildMap {
        armed?.analysed?.let { put(it, analysedFrames) }
        secondaryRole?.let { put(it, secondaryFrames) }
    }
    return LiveFeedPolicy.liveFeed(
        armed = armed?.analysed,
        fedBy = fedBy,
        expected = armed?.expected.orEmpty(),
        framesByRole = framesByRole,
    )
}

/**
 * What the live readout does at the switch [liveFeedOf] just reported (#280).
 *
 * `RecordViewModel` built the live tracker once, at `beginSet`, from the
 * geometry declared for the ARMED unit, and [LiveFeedPolicy] could then move
 * the feed to the partner's stream with nothing re-deriving that geometry and
 * nothing refusing. So the lifter read reps counted off one unit's stream under
 * the other unit's mounting -- the live twin of the analysis `SetAnalyzer`
 * refuses after the fact (#247), and the reason the in-set screen counted while
 * the rest screen published nothing.
 *
 * A free function for [liveFeedOf]'s reason, and pinned by `LiveFallbackTest`.
 * The DECISION is [LiveFallbackPolicy.atSwitch]'s, in `:core:model` where a
 * test runs on it, and the measurement is `StackRollSignature`'s, in `:core:dsp`
 * with the rest of the signal processing. What is left here is the two things
 * only this module knows: which of the two buffers belongs to the role now
 * feeding, and that the working window is still OPEN.
 *
 * WHICH BUFFER IS THE WHOLE RISK IN THIS FUNCTION. Measuring one unit's roll
 * and handing the verdict to the other reverses the repair silently -- it would
 * rebuild the tracker under the mounting of the unit that stopped feeding,
 * which is the defect. [feed]'s role is compared against [secondaryRole], the
 * only role that is not the armed one, so the armed buffer is what a null or an
 * armed role selects.
 *
 * THE WINDOW IS OPEN, which is why [SetEnd.NotCued] is passed rather than
 * `SetEnd.of` over the cue track: the set has not been called over -- it is
 * still running -- so there is no terminal instant and none may be invented.
 *
 * NO WORK START, NO VERDICT, and this is the sharpest decision in the function.
 * `StackRollSignature`'s bound was fitted over thirty-six streams' WORKING
 * windows, whole ones -- cue-bounded on thirty-two of them and from the work
 * start on the other two. That type does say a capture with neither bound is
 * judged over "its whole capture", and that the looser window can only refuse a
 * stack candidate and never invent one; BOTH of those sentences are about a
 * COMPLETE capture and neither transfers to a partial one. Live, the capture so
 * far at a switch is tens of milliseconds:
 * [com.macrophage.barspeed.model.LiveFeedPolicy] moves the feed as soon as one
 * unit is [com.macrophage.barspeed.model.SensorCapturePolicy.MIN_ANALYSABLE_FRAMES]
 * frames ahead of an armed unit that is under it. A roll range taken over that
 * is a measurement of a set that has not started, every unit is still, and it
 * reads ON_STACK -- which would re-apply the very declaration this change
 * exists to stop re-applying. Applying a bound fitted on one interval to a
 * different one is the repo's *wrong pair* class, so the verdict is taken as
 * [StackMountSignal.UNMEASURED] wherever the set has no work start at all.
 *
 * WHAT THAT COSTS, stated rather than left to be discovered.
 * [workStartedAtMs] is written only on a TIMED prep and at a cadence's first
 * stroke, so it is null on every straight-reps set -- which is every set the
 * sensor COUNTS. So on the population issue #280 is about, the answer at a
 * switch is always `Withhold`, and `Rebuild` is reachable only on a set whose
 * prep ran and whose live tracker is feeding velocity rather than a count. That
 * is the conservative direction and it is the direction #247 already chose at
 * set end; a live signature with a window and a provenance of its own is a
 * narrower repair and is not attempted here.
 *
 * IT DECIDES NOTHING ABOUT WHAT IS RECORDED and reads no buffer it can write.
 * Both lists are handed over read-only and the answer changes neither.
 */
internal fun liveFallbackAt(
    feed: LiveFeed,
    declared: LiftDirection,
    secondaryRole: SensorRole?,
    analysedBuffer: List<ImuSample>,
    secondaryBuffer: List<ImuSample>,
    workStartedAtMs: Long?,
): LiveFallback {
    val feeding =
        if (secondaryRole != null && feed.role == secondaryRole) secondaryBuffer else analysedBuffer
    return LiveFallbackPolicy.atSwitch(
        switched = feed.switched,
        declaresStackMount = declared.sensorOnStack,
        declaresOtherMount = declared.mountSpecificBesidesStack,
        signal = liveStackSignal(feeding, workStartedAtMs),
    )
}

/**
 * The roll verdict for a stream mid-set, or [StackMountSignal.UNMEASURED] where
 * the set has no working window to take one over. See [liveFallbackAt].
 */
private fun liveStackSignal(feeding: List<ImuSample>, workStartedAtMs: Long?): StackMountSignal = when {
    workStartedAtMs == null -> StackMountSignal.UNMEASURED
    else -> StackRollSignature.of(feeding, workStartedAtMs, SetEnd.NotCued)
}

/**
 * Everything frozen onto a set that is ending: which buffer the DSP is pointed
 * at, what the row says about that choice (#207), and which armed links were
 * silent across the whole set with what the app could see of each (#213).
 *
 * A free function taking what it needs, for [liveFeedOf]'s reason:
 * [RecordViewModel] is the class detekt's `LargeClass` counts against a
 * default of 600, and this issue's two added lines put it over. So the two answers are composed
 * here rather than at the call site, which keeps that site the single
 * statement it already was.
 *
 * The buffers are copied HERE, which is the one place the freeze happens now
 * rather than at every call. The set's start and its end are what is passed
 * down, and a role reading as delivering while its buffer is empty is a
 * contradiction [armedCaptureOf] declines to publish rather than resolve. On a
 * set shorter than `ArmedSilencePolicy.SILENT_AFTER_MS` that reading can be
 * driven by a frame from before the set began, which is where the
 * contradiction comes from and why the declining direction is silence -- see
 * [armedCaptureOf].
 *
 * SINCE #278 IT ALSO ASKS WHICH UNIT RODE THE STACK. The four last parameters
 * are what that needs and all four are the SET's own, not a second reading of
 * anything: [exercise] carries the `sensorOnStack` the analysis will be run
 * under -- the same field `ExerciseDef.liftDirection()` reads, so the unit
 * chosen and the geometry it is scored under come from one declaration -- and
 * [prepWindow], [cues] and [cadenceGuided] are the two bounds of the working
 * window, `PrepWindow.workStartedAtMs` and `SetEnd.of` over the frozen cue
 * track. Composed HERE, outside the class, for the reason [liveFeedOf] states:
 * `RecordViewModel` is what detekt's `LargeClass` counts.
 *
 * THE SUPPLIER READS A BUFFER AND NOT A ROLE. Which role a buffer belongs to
 * is [armedCaptureOf]'s business and deliberately not this function's, so
 * nothing in `:app` can measure one unit's roll and attribute it to the other.
 *
 * A NULL [exercise] OR [prepWindow] IS A LOOSER QUESTION, in that order: no
 * declaration means the verdict never chooses the unit, though since #279 it is
 * still measured and acted on where the analysis fell back; no window means it
 * is taken over the whole capture, which can only refuse a stack candidate and
 * never invent one. Under #279 the looser window has a second consequence of
 * the same sign: it can only let a stack-clipped partner through to analysis
 * (under-refuse), never refuse a unit that moved.
 */
internal fun RecordState.captureAt(
    armed: RecordedSensors?,
    secondaryRole: SensorRole?,
    analysedBuffer: List<ImuSample>,
    secondaryBuffer: List<ImuSample>,
    startedAtMs: Long,
    endedAtMs: Long,
    exercise: ExerciseDef? = null,
    prepCase: PrepCase = PrepCase.NONE,
    workStartedAtMs: Long? = null,
    cues: List<VoiceCue> = emptyList(),
    cadenceGuided: Boolean = false,
): ArmedCapture = armedCaptureOf(
    armed,
    secondaryRole,
    analysedBuffer.toList(),
    secondaryBuffer.toList(),
    ArmedSilencePolicy.storedDeliveryByRole(
        analysed = armed?.analysed,
        secondary = secondaryRole,
        links = armedLinks(),
        setStartedAtMs = startedAtMs,
        setEndedAtMs = endedAtMs,
    ),
    ArmedSilencePolicy.storedSoleSilence(
        roster = roster,
        pairedImuAddresses = pairedImuAddresses,
        links = armedLinks(),
        setStartedAtMs = startedAtMs,
        setEndedAtMs = endedAtMs,
    ),
    declaresStackMount = exercise?.sensorOnStack == true,
    stackSignalOf = { samples ->
        StackRollSignature.of(
            samples,
            PrepWindowPolicy.of(prepCase, startedAtMs, workStartedAtMs)?.workStartedAtMs,
            SetEnd.of(cues, cadenceGuided),
        )
    },
)

/**
 * The definition a set's figures are computed under and the description its
 * row stores, once the ANALYSED unit's own stream has been read (#323).
 *
 * A free function for [liveFeedOf]'s reason: [RecordViewModel] is the class
 * detekt's `LargeClass` counts. The DECISION is
 * `SetGeometryPolicy.analysedUnder`'s, in `:core:model` where a test runs on
 * it; what is left here is handing it three things only this module holds --
 * the exercise the set ran, the slot it came from, and the capture
 * [captureAt] froze.
 *
 * The slot's own description when the set came from a plan, so what is stored
 * is what `flattenPlan` resolved, corrected only where the analysed stream
 * says so. An ad-hoc set has no plan to describe, so its geometry is the
 * built-in definition's, and no stack rule was applied to it to take back.
 *
 * WHAT THIS DOES NOT REACH: the live tracker and counter, built at `beginSet`
 * from the plan-time definition before any sample exists. On a sensor-counted
 * set the recorded rep count is the live count, so this corrects the analysed
 * figures and not that count.
 */
internal fun analysedAs(exercise: ExerciseDef, slot: PlannedSlot?, capture: ArmedCapture): AnalysedGeometry =
    SetGeometryPolicy.analysedUnder(
        used = exercise,
        geometry = slot?.geometry ?: SetGeometryPolicy.describe(exercise, null),
        stackRuleApplied = slot?.stackRuleApplied == true,
        analysedSignal = capture.analysedSignal,
    )

/**
 * The batch analysis of a set that captured enough frames to run on, from
 * everything frozen onto its pending write. A top-level function rather than
 * an expression inside `RecordViewModel.runSetWrite` for [liveFeedOf]'s
 * reason: `RecordViewModel` is the class detekt's `LargeClass` counts, and the
 * argument #279 added would have put it over. Moved unchanged otherwise; the
 * comments below are the call site's own.
 *
 * Compile- and lint-gated only: nothing on the CI path executes this
 * function. What it hands over is pinned where it is decided --
 * `FallbackMountGeometryTest` in `:core:dsp` and `FallbackSignalTest` in
 * `:core:model`.
 *
 * The set's own cue track is frozen into the pending write alongside the
 * samples. It carries the set's terminal cue -- Done where the guide called
 * the prescription through, Set ended where it did not -- which is the only
 * thing that says when the app stopped prescribing, and the stream runs on
 * past it with the sensor being handled, 4.3 to 13.7 s on the eleven sets of
 * session 32 that carry both a cue and a stream. See SetEnd.
 */
private fun analysedSetOf(p: PendingSetWrite): SetAnalysis = SetAnalyzer.analyze(
    p.samples,
    p.exercise.liftDirection(),
    p.loadKg,
    p.targets,
    cues = p.cues,
    // The instant the prep ended, so movement made
    // during the countdown is not a rep of the set
    // (#245). Already on the pending write, built by
    // PrepWindowPolicy, and null on every set that has
    // no window -- WorkStart is where that means
    // "bound nothing".
    workStartedAtMs = p.prepWindow?.workStartedAtMs,
    // Whether p.samples came off the unit this set
    // ARMED, which is what decides whether
    // p.exercise.liftDirection() describes them
    // (#247). SensorCapturePolicy.analysedStream moves
    // the analysis onto the partner when the armed
    // unit could not stand for the set -- too few
    // frames, or since #242 and #287 a short span or
    // a still stream beside a moving partner; the geometry it
    // is handed is the EXERCISE's and, on a cable
    // machine, belongs to the armed unit's mount.
    // Read off the same declaration the row and the
    // export publish, so the three cannot disagree
    // about whether the analysis moved.
    analysedUnitFellBack = p.sensors?.analysedFellBack == true,
    // The fallen-back unit's own roll, read off the
    // same buffer as p.samples by armedCaptureOf,
    // which is where it is measured on a fallback
    // whatever the declaration: a mount-free set
    // over a partner reading ON_STACK is refused
    // rather than read under the lifter's geometry
    // (#279). Compile- and lint-gated only here; the
    // decision is pinned in :core:dsp and :core:model.
    analysedSignal = p.analysedSignal,
)

/**
 * What `RecordViewModel.runSetWrite` stores as the set's analysis, from the
 * pending write alone. Moved out of that function unchanged -- the same four
 * branches in the same order -- for [analysedSetOf]'s reason: `RecordViewModel`
 * is the class detekt's `LargeClass` counts. Sensor data is analysed even on
 * manually-counted sets: the manual count overrides the rep COUNT, but
 * velocity and power still come from the bar sensor when it was recording.
 */
private fun setAnalysisOf(p: PendingSetWrite): SetAnalysis = when {
    p.isTimed -> SetAnalysis(
        emptyList(),
        0.0,
        null,
        null,
        // The working target, the same figure the rest
        // screen's hold verdict reads: "Held 30s -- full 30s
        // target" on a hold the lifter shortened to 30, not
        // "30s of 45s -- just short".
        timedVerdicts(p.actualDurationS, p.targetDurationS),
    )
    // A set measured on reps whose kind has no reps for the
    // segmenter to find (#63): its figures are withheld and its
    // stream is still written with the row.
    // RepAnalysisPolicyTest pins which shapes reach here.
    !RepAnalysisPolicy.segmentsReps(p.isTimed, p.exercise.kind) ->
        SetAnalyzer.withheldCarry(p.samples.size)
    p.samples.size >= SensorCapturePolicy.MIN_ANALYSABLE_FRAMES ->
        // See analysedSetOf: the set's own cue track, work start,
        // fallback flag and roll signal, all frozen on the write.
        analysedSetOf(p)
    p.manualReps != null ->
        SetAnalysis(emptyList(), 0.0, null, null, listOf("Reps counted manually — no bar sensor."))
    else -> SetAnalysis(emptyList(), 0.0, null, null, listOf("No sensor data recorded."))
}

/**
 * The four link fields THIS STATE is holding, as `:core:model` wants them.
 *
 * The one place they are bundled, so the two readings -- the card on READY and
 * the rest screen, asked at the moment they draw, and `endSet`, asked at the
 * moment the set ended -- cannot pair one link's state with the other's frame
 * instant in different ways. An extension rather than a member of
 * [RecordViewModel] for [liveFeedOf]'s reason: that class is the one detekt's
 * `LargeClass` counts.
 */
internal fun RecordState.armedLinks(): ArmedLinks =
    ArmedLinks(imuState, imuFrameAtMs, imuArmedAtMs, imuStateB, imuFrameAtMsB, imuArmedAtMsB)

/**
 * What the ONE armed link is doing on a set whose stream carries no role
 * (#224), or null when this set arms roles, arms nothing, or that link is
 * delivering.
 *
 * The role-keyed LIVE reading's sibling for the configuration this app is used
 * in most, and an extension rather than a member of [RecordViewModel] for
 * [liveFeedOf]'s reason. The DECISION is
 * [ArmedSilencePolicy.soleSilence]'s, in `:core:model` where a test runs on it,
 * including which sets it applies to; what is left here is handing it the one
 * link's state and frame instant, which are [imuState] and [imuFrameAtMs] --
 * the analysed link, and the only bar-sensor client still holding a device
 * when the roster names no second address -- `setSecondaryImuAddress(null)`
 * disconnects the second one and its loop then idles on the no-address
 * branch.
 *
 * THE CARD'S READING ONLY. `endSet` asks the same question through
 * `ArmedSilencePolicy.storedSoleSilence`, which takes the whole [armedLinks]
 * bundle and the set's two instants; this one is passed
 * `RecordState.imuArmedAtMs` while the card is drawing.
 *
 * IT IS WHEN THIS LINK WAS LAST DELIBERATELY POINTED SOMEWHERE, since #225
 * item 9. `AutoConnectManager` rewrites the analysed link's instant wherever
 * it re-points that link -- `pairAndConnect`, and the two drops in
 * `setPreferredAndConnect` and `forgetAndDrop` -- as it already did for the
 * second link. Before that only `imuArmedAtB` ever moved, so this was the
 * PROCESS's start instant, the grace floor was spent seconds into the
 * process, and a unit paired an hour in was accused while it was still
 * connecting. What is still not covered is stated in that property's own
 * KDoc: a `stop()`/`start()` pair writes neither instant, and `maintain` can
 * re-point a link on its own when the preferred address moves underneath it.
 *
 * IT READS THE LIVE ROSTER. Pairing a second unit MID-SET does NOT silence
 * this: `SensorRoster.isDual` is `secondary != null`, so an unlabelled second
 * unit, or one whose label collides with the first, leaves the roster
 * non-dual and the word is still stored -- beside the shortfall that says why
 * the app recorded one stream. What moves this answer to null is the roster
 * becoming DUAL, which is two paired units carrying two different labels.
 */
internal fun RecordState.soleSilenceOver(sinceMs: Long, nowMs: Long): ArmedDelivery? = ArmedSilencePolicy
    .soleSilence(
        roster = roster,
        pairedImuAddresses = pairedImuAddresses,
        state = imuState,
        lastFrameAtMs = imuFrameAtMs,
        armedAtMs = sinceMs,
        nowMs = nowMs,
    )

/**
 * The frozen set-write, in the shape the repository stores.
 *
 * A free function taking what it needs, rather than the inline construction
 * this replaces and for the same reason [sessionOpeningOf] is one: it keeps a
 * thirty-line argument list out of [RecordViewModel].
 * Nothing else about it moved: every argument is the same expression over the
 * same three inputs, all of them already frozen.
 *
 * [written] is passed rather than derived here. Its `failed` is the OR of the
 * lifter's own tap and the app's derivation, computed at the call site from
 * state this function cannot see, and re-deriving it from [p] alone would
 * silently drop the half the lifter stated; its `rpe` is what
 * `SetRatingTracker.onSetRecorded` says the row stores beside that verdict
 * (#313), not the rating [p] was frozen with.
 */
private fun completedSetOf(p: PendingSetWrite, analysis: SetAnalysis, written: CorrectedRatingRow) = CompletedSet(
    exerciseId = p.exercise.id,
    exerciseName = p.exercise.displayName,
    loadKg = p.loadKg,
    plannedLoadKg = p.plannedLoadKg,
    // The load the set RAN against (#157): the figure endSet resolved, off
    // the frozen write. It equals loadKg here; a rest-screen correction later
    // overwrites the row's loadKg and never this.
    workingLoadKg = p.loadKg,
    bodyWeightKg = p.bodyWeightKg,
    // WHICH QUESTION the lifter was shown, resolved from the FROZEN pair;
    // the tiles were worded by a DIFFERENT askFor call in RecordScreen,
    // off state.currentIsTimed/state.currentSlot -- they agree only
    // because endSet builds this pair from that same state in the same
    // action (#244).
    //
    // Not the raw declaration: the stored word is a capture-time fact
    // about what was asked, and a later change to how a declaration maps
    // onto a question must not restate what a past lifter saw.
    //
    // `p.slot` is null on an ad-hoc set, which no plan declared anything
    // for; `askFor` resolves that as WEIGHT and the set's own kind then
    // decides, so an ad-hoc rep set stores `load` and an ad-hoc hold
    // stores `time`. #244's brief said an ad-hoc set is written as `load`
    // outright; that is right for a dynamic one and WRONG for a hold,
    // which is asked in seconds on screen, and writing `load` there would
    // record a question nobody was shown.
    rpeScale = EffortScale.askFor(p.isTimed, p.slot?.progression).word,
    plannedReps = p.plannedReps,
    // The rep target the set RAN against (#157): the frozen figure the
    // short-set derivation, the rating tracker and the analyzer's target are
    // handed. Null on a set with no rep target.
    workingReps = p.targetReps,
    manualReps = p.manualReps,
    // What the sensor counted, beside what the set is recorded as (#286).
    // Both come off the frozen write, so a retry stores the same pair.
    liveReps = p.liveReps,
    // The live integrator's latch, frozen at endSet (#302); the repository
    // stores it inside the analysis blob.
    liveCountTrusted = p.liveCountTrusted,
    // The explosive pull's live peaks, frozen at endSet; stored the same way.
    livePeaks = p.livePeaks,
    actualDurationS = p.actualDurationS,
    // The word, not the constant: `HoldEndSource` owns the four strings and
    // the row stores one of them (#259).
    durationEndedBy = p.durationEndedBy?.published,
    plannedDurationS = p.plannedDurationS,
    // The hold the countdown ran to (#157), frozen at endSet; null on a set
    // that is not timed.
    workingDurationS = p.targetDurationS,
    side = p.side,
    plannedSide = p.plannedSide,
    tempo = p.tempoText,
    // The PLAN's tempo, off the frozen slot's declaration, never `tempo`, which
    // the bake has already written any adjustment into (#157). Null wherever
    // tempoText is forced null for a timed set, on an ad-hoc set (no slot, no
    // plan), and on an appended slot, whose plannedTempo is reset.
    plannedTempo = if (p.isTimed) null else p.slot?.plannedTempo,
    targetMeanConVelMps = p.slot?.targetMeanConVelMps,
    velocityLossStopPct = p.slot?.velocityLossStopPct,
    plannedRestS = p.slot?.restS,
    // The one instant the countdown and the rest-HR window already read
    // (#178), frozen at endSet; stored so a measured rest has two instants.
    restStartedAtMs = p.restStartedAtMs,
    plannedPrepS = p.plannedPrepS,
    prepS = p.prepS,
    prepWindow = p.prepWindow,
    workBegan = p.workBegan,
    startedAtMs = p.startedAtMs,
    endedAtMs = p.endedAtMs,
    analysis = analysis,
    geometry = p.geometry,
    imuSamples = p.samples,
    hrSamples = p.hrSamples,
    restHrSamples = p.restHrSamples,
    voiceCues = p.cues,
    repMarks = p.repMarks,
    sensors = p.sensors,
    secondary = p.secondary,
    rpe = written.rpe,
    failed = written.failed,
    // The OR's two halves, stored apart for the first time (#216). [failed] is
    // still the OR and nothing about it moves; this says whether the lifter
    // said so, which the row has never carried and which no export could
    // therefore publish.
    failedByLifter = written.failedByLifter,
    // The plan's declaration, and nothing else can set it: #187 took warm-up
    // off the effort scale, so there is no tile left to OR in. An ad-hoc or
    // appended set is false because nothing declared it, which is a gap in
    // what the app can express rather than a claim that the set was work.
    warmup = p.slot?.warmup == true,
    // Off the FROZEN slot, never off live state: the queue has already moved on
    // by the time a retry runs, and the question this answers is about the set
    // that was performed. An ad-hoc set has no slot and is not appended to
    // anything -- it is its own thing, and false is the right answer for it
    // rather than a missing one (#177).
    added = p.slot?.isAddedSet == true,
)

/**
 * What the session row the first set of a session hangs off is opened with.
 *
 * A free function taking what it needs, rather than a method, so that the one
 * platform call it makes is visible in isolation and so that the argument list
 * does not sit inside [RecordViewModel]. Keeping state transitions out of that
 * class is this file's convention against detekt's `LargeClass`; #208 split the
 * correction seam out of it and left 24 lines of growth under the default
 * 600, measurable by bisecting `LargeClass.threshold` on `:app:detekt` until
 * the finding appears.
 *
 * [ZoneId.systemDefault] is the only thing here that cannot be tested: it reads
 * the device setting, and no test in this repository runs on a device. What is
 * done WITH it -- resolving the offset that applied at this session's own start
 * instant, and refusing to report one at all when the id will not resolve --
 * is [RecordedTimeZone.resolve], which is pure and pinned in `:core:model`.
 *
 * Resolved against [PendingSetWrite.startedAtMs] rather than against the
 * current clock. The two are minutes apart in practice, but a zone's offset is
 * a function of the instant -- America/New_York is -04:00 in August and -05:00
 * in January -- so asking about the session's own instant is both free and the
 * only form that cannot be wrong for a set recorded across a transition.
 *
 * Read here, at the moment the session row is created, and never afterwards. A
 * zone read at export time would be the zone the phone is in then, which is a
 * different fact wearing the same name.
 */
private fun sessionOpeningOf(p: PendingSetWrite) = SessionOpening(
    planName = p.planName,
    planSessionName = p.planSessionName,
    startedAtMs = p.startedAtMs,
    timeZone = RecordedTimeZone.resolve(ZoneId.systemDefault().id, p.startedAtMs),
)

/**
 * Store [set], and on the first set of a session open the session row with it
 * (#48). Returns the set's id.
 *
 * [RecordState.sessionId] is read here and written here, and written only once
 * the first set has landed. It used to be written the moment the row was
 * opened, one write BEFORE the set's own, so a set insert that then failed
 * left the screen holding the id of a row with no set under it.
 */
private suspend fun recordPendingSet(
    repository: SessionRepository,
    state: MutableStateFlow<RecordState>,
    p: PendingSetWrite,
    set: CompletedSet,
): Long {
    state.value.sessionId?.let { return repository.recordSet(it, p.orderIdx, set) }
    val recorded = repository.recordFirstSet(sessionOpeningOf(p), p.orderIdx, set)
    state.value = state.value.copy(sessionId = recorded.sessionId)
    return recorded.setId
}

/**
 * Apply one tap of the prep control: work out which exercise it changes and what
 * the new value is, clamped, then write it.
 *
 * A free function taking what it needs, for the reason [sessionOpeningOf] gives.
 * The behaviour is unchanged by the move.
 *
 * Written to the settings store and read back through its flow rather than
 * copied onto the state here. One source of truth: a state field written
 * alongside the store is a second copy that survives exactly until the next
 * emission disagrees with it.
 *
 * On [appScope] rather than the ViewModel's own scope, the same reason
 * `rateLastSet` gives -- the rest screen is where this is tapped, and the pop
 * that leaves it cancels anything still running on the ViewModel's scope. The
 * clamp is applied here as well as in the store, so a tap at either end of the
 * range moves nothing rather than storing a value the store then corrects.
 */
private fun applyPrepAdjustment(s: RecordState, deltaS: Int, appScope: CoroutineScope, settings: SettingsStore) {
    val slot = s.upcomingSlot
    val exerciseId = s.prepExerciseId(slot)
    // A tap that lands on the plan's own prep CLEARS the override rather than
    // storing a copy of the plan's number, which would beat every later plan's
    // prep_s for this exercise (settings-onboarding F4). "Use plan prep" is
    // this tap with the delta that lands there.
    val seconds = LeadInPolicy.overrideAfterTap(slot?.prepS, s.prepSecondsFor(slot), deltaS)
    appScope.launch { if (seconds == null) settings.clearPrepS(exerciseId) else settings.setPrepS(exerciseId, seconds) }
}

/**
 * The three facts [mirrorSensorSettings] combines, carried out of the combine
 * transform so that the state read and the state write are one statement in
 * the collector.
 */
private data class SensorSettings(
    val roles: Map<String, SensorRole>,
    val paired: List<String>,
    val preferred: String?,
)

/**
 * Mirror the stored body weight AND the moment it was written onto the state;
 * free for the same reason (#181).
 *
 * Two flows in one collector rather than two collectors, because the value and
 * its date are one fact: `BodyWeightPromptPolicy.stateOf` reads both together,
 * and a state carrying a new weight beside the previous weight's date -- which
 * two independent collectors can produce for one recomposition -- is the one
 * combination that classifies wrongly in the silencing direction.
 */
private fun CoroutineScope.mirrorBodyWeight(settings: SettingsStore, state: MutableStateFlow<RecordState>) = launch {
    settings.bodyWeightKg.combine(settings.bodyWeightSetAtMs) { kg, atMs -> kg to atMs }
        .collect { (kg, atMs) ->
            state.value = state.value.copy(bodyWeightKg = kg, bodyWeightSetAtMs = atMs)
        }
}

/** Mirror the stored prep adjustments onto the state; free for the same reason. */
private fun CoroutineScope.mirrorPrepOverrides(settings: SettingsStore, state: MutableStateFlow<RecordState>) =
    launch { settings.prepOverrides.collect { state.value = state.value.copy(prepOverrides = it) } }

/**
 * Mirror everything that decides which accelerometer is which onto the state,
 * and keep the second link pointed at the right device (#156).
 *
 * Three sources in one collector rather than three collectors, because the
 * roster is a function of all of them together: a role assigned to a device
 * that has since been forgotten arms nothing, and a second device paired
 * without a label arms nothing either. It was four until #198 retired the
 * per-exercise count. Emitting a state that is right about
 * three of the four and then correcting it is a window in which the READY
 * screen shows a dot for a sensor that will not be captured.
 *
 * [onSecondaryAddress] is called with the address the second link should
 * maintain. It reads no count, because since #198 nothing does: two PAIRED and
 * labelled units arm two streams on every set, so the link the roster names is
 * the link every set captures from. Paired, not connected -- what the roster
 * names is a link to bring up, and whether it comes up is the link's answer.
 *
 * For a lifter with two labelled units that makes up to three concurrent GATT
 * links the steady state of every set, and the second client unlocks, sets
 * 100 Hz and subscribes. That was field item F1b and the owner has MEASURED
 * it: on field-34's dual-sensor session the second sensor cost 0.000 Hz on the
 * analysed stream. The capture is not in this repository -- there is no
 * `field-34` fixture among `core/dsp/src/test/resources/field-*.csv` -- so
 * nothing here re-checks the figure, and the session was two sets rather than
 * a whole one. It is not a reason to keep a count; it is not a discharge
 * either, and calling it one was this branch's own overstatement.
 *
 * The transform returns a [SensorSettings] and the state is read and written
 * in one statement inside `collect`, as `mirrorPrepOverrides` and all three
 * collectors of [mirrorLinkStates] do. Reading `state.value` in the transform
 * and assigning it in `collect` put the read and the write on either side of
 * `combine`'s channel hand-off. The three mirrors run as separate jobs on one
 * scope writing one `MutableStateFlow`, so anything [mirrorLinkStates] wrote
 * between the two was discarded by the write, and `imuConnected`,
 * `imuConnecting` and `imuState` re-emit only on a link-state CHANGE, so such
 * a loss does not heal itself. Read from source and reasoned about: nothing
 * in this repository can exercise [RecordViewModel], and this has not been
 * watched happen on a device.
 *
 * A free function for [sessionOpeningOf]'s reason.
 */
private fun CoroutineScope.mirrorSensorSettings(
    settings: SettingsStore,
    registry: DeviceRegistry,
    state: MutableStateFlow<RecordState>,
    onSecondaryAddress: (String?) -> Unit,
) = launch {
    combine(
        settings.sensorRoles,
        registry.knownDevices,
        registry.preferred(DeviceRole.IMU),
    ) { roles, known, preferred ->
        SensorSettings(
            roles = roles,
            paired = known.filter { it.role == DeviceRole.IMU }.map { it.address },
            preferred = preferred?.address,
        )
    }.collect { next ->
        state.value =
            state.value.copy(
                sensorRoles = next.roles,
                pairedImuAddresses = next.paired,
                preferredImuAddress = next.preferred,
            )
        onSecondaryAddress(
            SensorCapturePolicy.roster(
                pairedImuAddresses = next.paired,
                preferredAddress = next.preferred,
                roleByAddress = next.roles,
            ).secondaryAddress,
        )
    }
}

/**
 * The collect job for the accelerometer that is not the ARMED one.
 *
 * Deliberately not routed through `onSample`. That function asks
 * [LiveFeedPolicy] the same question about the ARMED unit's frames and, when
 * the answer is yes, feeds the tracker, the live readout and the rep
 * announcements; a second stream reaching them unconditionally would make the
 * bar appear to move twice. So this sample is OFFERED to [onLive] rather than
 * fed: whether the tracker takes it is [LiveFeedPolicy]'s answer and never
 * this collector's, and once the armed unit has delivered
 * [SensorCapturePolicy.MIN_ANALYSABLE_FRAMES] frames first, the answer is no
 * for the rest of the set. AN EARLIER VERSION SAID "on every set where the
 * armed unit is delivering the answer is no", which is wrong about the start
 * of a set -- before either unit has eight frames nothing is analysable and
 * the armed role holds the readout by default, not because it is delivering.
 *
 * The buffer is written BEFORE the offer, because the decision is taken over
 * frame counts and this frame is one of them.
 *
 * The journal is passed as a lambda rather than a reference because the field
 * it reads is reassigned by `beginSet` and cleared when a set is stored; the
 * in-set HR collector reads the same field the same way.
 */
private fun CoroutineScope.openSecondaryCollector(
    samples: SharedFlow<ImuSample>,
    buffer: MutableList<ImuSample>,
    journal: () -> SetJournal?,
    role: SensorRole,
    onLive: (ImuSample) -> Unit,
): Job = launch {
    samples.collect { sample ->
        buffer += sample
        journal()?.appendSecondaryImu(sample, role)
        onLive(sample)
    }
}

/**
 * Run the frozen set-write, and keep the recording service up for exactly as
 * long as it is in flight.
 *
 * Lifted out of [RecordViewModel] for [liveFeedOf]'s reason -- that class is
 * what detekt's `LargeClass` counts against a default of 600 -- and moved with
 * nothing changed: the same order, the same two catch clauses, the same
 * `finally`.
 *
 * THE CANCELLATION CLAUSE IS FIRST AND RETHROWS, because a cancelled write is
 * not a failed one and must not paint SAVE THIS SET AGAIN over a set that was
 * stored. The broad clause below it is deliberate: whatever failed, the set is
 * still only in memory, and the one thing that must not happen is the screen
 * moving on as though it had been stored.
 *
 * THE HOLD IS RELEASED ON BOTH TERMINAL BRANCHES. A write that failed is still
 * a write that is over: if the lifter is still here their own hold keeps the
 * service up behind SAVE THIS SET AGAIN, and if they have gone the buffers went
 * with the ViewModel and there is nothing left for the service to protect.
 */
private fun launchSetWrite(
    pending: PendingSetWrite,
    stateFlow: MutableStateFlow<RecordState>,
    holds: RecordingHolds,
    scope: CoroutineScope,
    write: suspend (PendingSetWrite) -> Unit,
) {
    stateFlow.value = stateFlow.value.copy(setWrite = SetWriteState.IN_FLIGHT)
    holds.acquire(RecordingHold.SET_WRITE)
    scope.launch(Dispatchers.Main.immediate) {
        try {
            write(pending)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            stateFlow.value = stateFlow.value.copy(setWrite = SetWriteState.FAILED)
        } finally {
            holds.release(RecordingHold.SET_WRITE)
        }
    }
}

/**
 * A [GuidedCadenceRunner] on this scope whose label, countdown, counted reps
 * and finish are mirrored into [state]; [markRep] journals each counted rep
 * before the count moves. Out of `RecordViewModel` to keep that class under
 * detekt's LargeClass threshold; the behaviour is the class's own.
 */
private fun CoroutineScope.mirroredGuidedRunner(
    state: MutableStateFlow<RecordState>,
    speak: (cues: List<String>, utterance: String) -> Unit,
    markRep: () -> Unit,
) = GuidedCadenceRunner(
    scope = this,
    speak = speak,
    // `leadInRunning` off the runner's OWN constant, not a copy of the
    // string: its first beat pushes a label before it sleeps, so this
    // clears on the instant the lead-in ends. A hold's prep pushes
    // nothing after it, so `startSetTimer` clears that one.
    update = { label, remaining, total ->
        state.value = state.value.copy(
            guidedLabel = label, guidedCountdown = remaining, guidedPhaseTotal = total,
            leadInRunning = label == LEAD_IN_LABEL,
        )
    },
    onRepCounted = { rep ->
        markRep()
        state.value = state.value.copy(manualReps = rep)
    },
    onFinished = { state.value = state.value.copy(guidedFinished = true) },
)

/**
 * The rest countdown: one tick a second down to zero, with the last three
 * seconds and the end spoken.
 *
 * EVERY TICK READS THE CLOCK, NOT THE PREVIOUS TICK (UX review 2026-11-06,
 * rest F10). The remainder is `RestClockPolicy.remainingS` of the rest's own
 * start instant, `RecordState.restStartedAtMs`, against the wall clock: the
 * same computation that seeds the screen and the instant the export's rest is
 * measured from. It used to subtract one per `delay(1_000)`, which added each
 * loop's overhead to the period and, because `delay` runs on uptime, stopped
 * counting while the CPU slept with the screen off. `delay` still sleeps
 * then; the next tick after waking shows the true remainder instead of
 * resuming where it stopped. Each sleep runs to the next whole second of the
 * period, `RestClockPolicy.msToNextTick`. A state carrying no start instant
 * -- the rest a CANCEL SET puts back, see [cancelledSetState] -- is given one
 * that reproduces its seeded remainder at the moment the loop starts, so it
 * counts on from that seed rather than from the original rest's start.
 *
 * THE CUE USES THE SAME CLOCK: `RestClockPolicy.cueOnTick` says the digit or
 * "Rest over" for the remainder this tick computed, once, as it is crossed.
 * A wake that jumps several seconds speaks only where the clock now is, never
 * a late burst of "3, 2, 1". Whether `delay` resumes promptly after a doze on
 * a real phone is a [Field] question.
 *
 * Lifted out of [RecordViewModel] for [liveFeedOf]'s reason -- that class is
 * what detekt's `LargeClass` counts against a default of 600; the lift itself
 * changed no behaviour.
 *
 * [voice] reads the `VoiceCounter` field at each use rather than capturing it,
 * for [openSecondaryCollector]'s reason: the field is cleared at `onCleared`
 * and a captured reference would outlive it. Nothing is written to the cue
 * track here, which is what it was before -- a rest countdown is not part of
 * any set's record.
 *
 * ONE DUCK FOR THE WHOLE COUNTDOWN (UX review 2026-11-06, voice F9, extends
 * #340). The voice's span is started at the first spoken digit and ended
 * after `Rest over` is handed over, so the music ducks once for "3, 2, 1,
 * Rest over" instead of four times in four seconds; focus goes once that
 * last word finishes. The `finally` ends the span however the countdown
 * stops -- START NEXT SET mid-countdown cancels this job -- so a cancelled
 * countdown can never leave the lifter's music held down.
 */
private fun CoroutineScope.restCountdown(stateFlow: MutableStateFlow<RecordState>, voice: () -> VoiceCounter?): Job =
    launch {
        val restS = stateFlow.value.restTotalS
        val startedAtMs =
            stateFlow.value.restStartedAtMs
                ?: (System.currentTimeMillis() - (restS - stateFlow.value.restRemainingS) * 1_000L)
        var shown = stateFlow.value.restRemainingS
        // The span starts at the first word actually said, not at 3: a tick
        // that jumps (the CPU slept) can skip 3 and land on 2 or on zero.
        var spanOpen = false
        try {
            while (shown > 0) {
                delay(RestClockPolicy.msToNextTick(startedAtMs, System.currentTimeMillis()))
                val remaining = RestClockPolicy.remainingS(restS, startedAtMs, System.currentTimeMillis())
                if (remaining == shown) continue
                val cue = RestClockPolicy.cueOnTick(shown, remaining, RecordViewModel.REST_COUNTDOWN_FROM_S)
                shown = remaining
                stateFlow.value = stateFlow.value.copy(restRemainingS = remaining)
                if (cue == null || !stateFlow.value.audioCues) continue
                if (!spanOpen) {
                    voice()?.spanStarted()
                    spanOpen = true
                }
                voice()?.speak(if (remaining == 0) NextSetCall.restOver(stateFlow.value.nextSetPhrase()) else cue)
            }
        } finally {
            voice()?.spanEnded()
        }
    }

/**
 * What the voice says about the next set when the rest runs out, or null when
 * there is none (UX review 2026-11-06, voice F4).
 *
 * The same figures `RecordScreen`'s "Up next" card draws -- the slot under the
 * lifter's standing statements of side, load, reps and seconds -- read at the
 * instant the rest ends, so a change made during the rest is the one said.
 * Null on an ad-hoc session and after the last planned set, where the card
 * shows no next set either. The wording is [NextSetCall.phrase]'s.
 */
private fun RecordState.nextSetPhrase(): String? {
    val next = nextSlot?.takeIf { !adHoc } ?: return null
    return NextSetCall.phrase(
        exerciseName = next.exercise.displayName,
        bodyweight = next.exercise.bodyweight,
        timed = next.isTimed,
        unit = weightUnit,
        loadKg = statedLoadKg ?: next.loadKg,
        reps = statedReps ?: next.reps,
        durationS = statedDurationS ?: next.durationS,
        side = SideChoicePolicy.carriedIntoNextSet(declaredSide = next.side, statedSide = statedSide),
        implementCount = next.implementCount,
    )
}

/**
 * One second of the in-set sensor watch (UX review 2026-11-06, BLE F1): moves
 * [RecordState.sensorLoss] and returns the word to speak now, or null.
 *
 * Asked from the set's own elapsed-time tick, so there is no new clock; the
 * reading is `ArmedSilencePolicy.deliveryOf` over the last-frame instants
 * `mirrorLinkStates` already keeps, for the analysed link and, when the set
 * armed one, the second. The rule -- only a sensor-counted set, only when
 * every armed unit is quiet, each word once a set -- is
 * [SensorLossPolicy.step]'s. The word is returned only with the voice on;
 * the banner stands either way. Free for [liveFeedOf]'s reason.
 */
private fun sensorLossTick(stateFlow: MutableStateFlow<RecordState>, counter: RepCounter, dual: Boolean): String? {
    val s = stateFlow.value
    val deliveries = SensorLossPolicy.deliveries(s.armedLinks(), dual, System.currentTimeMillis())
    val step = SensorLossPolicy.step(s.sensorLoss, counter == RepCounter.SENSOR, deliveries)
    if (step.watch != s.sensorLoss) stateFlow.value = stateFlow.value.copy(sensorLoss = step.watch)
    return step.cue?.takeIf { s.audioCues }
}

/**
 * The four instants [mirrorLinkStates] mirrors in one write (#213).
 *
 * A named carrier rather than a `List<Any>` out of `combine`, for
 * `SensorSettings`' reason: the four are the same primitive type and an
 * argument order swapped at the lambda would compile and be wrong about which
 * unit is silent.
 */
private data class ArmedLiveness(
    val analysedFrameAtMs: Long?,
    val secondaryFrameAtMs: Long?,
    val analysedArmedAtMs: Long,
    val secondaryArmedAtMs: Long,
)

/**
 * Hold the bar sensors' battery reads for exactly as long as the screen is
 * IN_SET (ble-devices F2, coordinator review): a WitMotion battery read is a
 * command written to the unit, and capture must be faithful.
 *
 * A mirror of the stage rather than a call on each way out of a set, so every
 * way out releases it -- endSet, CANCEL SET, a discard from the exit dialog,
 * and any path added later -- without each having to remember to. Leaving
 * IN_SET releases, which reads both units once: the rest-start read.
 * `beginSet` also holds directly, before the stage write this collector
 * reacts to, so no read can land between the two; `onCleared` releases, so a
 * screen torn down mid-set cannot leave the hold stuck.
 */
private fun CoroutineScope.holdBatteryDuringSets(autoConnect: AutoConnectManager, state: StateFlow<RecordState>) {
    launch {
        state.map { it.stage == Stage.IN_SET }.distinctUntilChanged().collect { autoConnect.holdBatteryRefresh(it) }
    }
}

/**
 * Mirror all three links' connection state onto the screen state.
 *
 * One free function rather than three collectors in `init`, and free for
 * [sessionOpeningOf]'s reason. The behaviour is unchanged by the move -- three
 * independent collectors, each copying one link's state onto its own fields.
 *
 * `imuConnected`, `imuConnecting` and `imuState` still mean THE ARMED SENSOR
 * -- the link to the preferred address -- and nothing else; since #207 that is
 * not always the stream the set's figures come from. The second link gets its
 * own fields rather than widening these (#156). `RecordState.sensorCanCount`
 * reads both links' connected flags, with the roster and the set's mount, to
 * say whether a sensor can count a set; `CountingPolicy.counterFor` still
 * decides who does.
 */
private fun CoroutineScope.mirrorLinkStates(autoConnect: AutoConnectManager, state: MutableStateFlow<RecordState>) {
    launch {
        autoConnect.imuState.collect { s ->
            state.value =
                state.value.copy(
                    imuConnected = s is ConnectionState.Connected,
                    imuConnecting = s is ConnectionState.Connecting,
                    imuState = s,
                )
        }
    }
    launch {
        autoConnect.imuStateB.collect { s ->
            state.value =
                state.value.copy(
                    imuConnectedB = s is ConnectionState.Connected,
                    imuStateB = s,
                )
        }
    }
    // The two links' DELIVERY, beside their connection state and deliberately
    // not folded into it (#213). Connected says the app issued a subscribe;
    // these say something came back. Four flows in one collector rather than
    // four collectors, because the SETUP card and the dots read them together
    // and a state right about three of four is a window in which the screen
    // names the wrong unit.
    //
    // `AutoConnectManager` coalesces these to at most one write per half
    // second per link, so this is nothing like a per-sample write onto the
    // screen state -- `feedTracker` already does one of those at 100 Hz during
    // a set, from whichever collector the live feed is pointed at (#210).
    launch {
        combine(
            autoConnect.imuFrameAtMs,
            autoConnect.imuFrameAtMsB,
            autoConnect.imuArmedAtMs,
            autoConnect.imuArmedAtMsB,
        ) { frameA, frameB, armedA, armedB ->
            ArmedLiveness(frameA, frameB, armedA, armedB)
        }.collect { next ->
            state.value =
                state.value.copy(
                    imuFrameAtMs = next.analysedFrameAtMs,
                    imuFrameAtMsB = next.secondaryFrameAtMs,
                    imuArmedAtMs = next.analysedArmedAtMs,
                    imuArmedAtMsB = next.secondaryArmedAtMs,
                )
        }
    }
    launch {
        autoConnect.hrmState.collect { s ->
            state.value =
                state.value.copy(
                    hrmConnected = s is ConnectionState.Connected,
                    hrmConnecting = s is ConnectionState.Connecting,
                    hrmState = s,
                )
        }
    }
}

/**
 * The instant a cued set's work began, read off the clock now, journaled as
 * well as returned (#100): a capture recovered after a kill is analysed from
 * this instant, the way `endSet`'s write is, and without it on the disk a
 * recovered prepped set is refused rather than counted from its countdown.
 * [PrepWindowPolicy.of] decides whether the pair is a window at all, the same
 * question `endSet` asks it; a pair it refuses journals nothing.
 *
 * Only the cadence runner's lead-in calls this. A hold's or carry's prep
 * (TIMED) is not journaled: `JournalRecoveryPolicy` refuses every timed set,
 * whose clock a kill leaves running, so the instant would be read by nothing.
 *
 * A free function for [sessionOpeningOf]'s reason, and so the call site stays
 * one line in a class detekt's `LargeClass` already counts at its limit.
 */
private fun journaledWorkStart(
    journal: SetJournal?,
    prepCase: PrepCase,
    setStartedAtMs: Long,
    atMs: Long = System.currentTimeMillis(),
): Long {
    PrepWindowPolicy.of(prepCase, setStartedAtMs, atMs)?.let { journal?.appendPrepWindow(it) }
    return atMs
}

/**
 * The bar's mass for live peak power: the set's load as `endSet` records it,
 * read here at START -- a load corrected on the rest screen afterwards (#205)
 * moves the row and not this figure, as it does not move repMetrics' power --
 * or null on a bodyweight lift -- whose load is what was ADDED, not
 * what moved -- and where no load is known.
 */
private fun barMassKgOf(s: RecordState, exercise: ExerciseDef): Double? {
    if (exercise.bodyweight) return null
    val slot = s.currentSlot
    return SetLoadPolicy.recordedLoad(
        adHoc = s.adHoc,
        plannedAddedKg = slot?.loadKg,
        typedAddedKg = s.weightUnit.parseToKg(s.loadInput),
        statedAddedKg = s.statedLoadKg,
        bodyweight = false,
        bodyWeightKg = s.bodyWeightKg,
        declaredPlannedAddedKg = slot?.plannedLoadKg,
    ).loadKg.takeIf { it > 0.0 }
}

/**
 * The facts a recovered capture is written back under (#100), read at the
 * set's start from the same inputs `endSet` reads at its end.
 *
 * The geometry, the stack rule and the load are the declaration [analysedAs]
 * and [SetLoadPolicy.recordedLoad] are handed there; the analysed-unit choice
 * is not made here, because it reads the stream, and the recovery makes it
 * again from the stream it finds on disk. A load changed after START is the
 * one way the two can differ, and the recovered row then carries the load the
 * set began at -- the only one a kill leaves on the disk.
 *
 * The counter and the prep seconds are [counterAtStart]'s,
 * [prepSecondsAtStart]'s and [plannedPrepSecondsAtStart]'s answers, the same
 * calls [RecordViewModel.beginSet] freezes them with, over the same state at
 * the same moment. The tempo, warm-up, added and planned-side facts are read
 * off the slot with the expressions `endSet` writes the row's own with (#100
 * review round 1), so a recovered set carries what its own write would have.
 */
private fun journalFactsOf(
    s: RecordState,
    exercise: ExerciseDef,
    prepCase: PrepCase,
    armedSensors: RecordedSensors?,
): JournalSetFacts {
    val slot = s.currentSlot
    val load =
        SetLoadPolicy.recordedLoad(
            adHoc = s.adHoc,
            plannedAddedKg = slot?.loadKg,
            typedAddedKg = s.weightUnit.parseToKg(s.loadInput),
            statedAddedKg = s.statedLoadKg,
            bodyweight = exercise.bodyweight,
            bodyWeightKg = s.bodyWeightKg,
            declaredPlannedAddedKg = slot?.plannedLoadKg,
        )
    return JournalSetFacts(
        exercise = exercise,
        geometry = slot?.geometry ?: SetGeometryPolicy.describe(exercise, null),
        stackRuleApplied = slot?.stackRuleApplied == true,
        loadKg = load.loadKg,
        bodyWeightKg = s.bodyWeightKg?.takeIf { exercise.bodyweight },
        timed = s.currentIsTimed,
        prepCase = prepCase,
        armedSensors = armedSensors,
        counter = counterAtStart(s, exercise),
        tempo = tempoTextAtStart(s).takeIf { !s.currentIsTimed },
        warmup = slot?.warmup == true,
        added = slot?.isAddedSet == true,
        plannedSide = if (s.adHoc) null else slot?.plannedSide,
        plannedPrepS = plannedPrepSecondsAtStart(s, prepCase),
        prepS = prepSecondsAtStart(s, prepCase),
    )
}

/**
 * The tempo the coming set is performed to, as text: the typed one on an
 * ad-hoc set, the slot's otherwise. Free functions for [sessionOpeningOf]'s
 * reason, and ONE statement each, because two readers take them at START --
 * [RecordViewModel.beginSet], which runs the set by them, and
 * [journalFactsOf], which journals them for #100's recovery -- and two copies
 * are how a journaled fact comes to disagree with the set it describes.
 */
private fun tempoTextAtStart(s: RecordState): String? =
    if (s.adHoc) s.tempoInput.ifBlank { null } else s.currentSlot?.tempo

/** Who counts the coming set, `CountingPolicy.counterFor`'s answer; see [tempoTextAtStart]. */
private fun counterAtStart(s: RecordState, exercise: ExerciseDef): RepCounter = CountingPolicy.counterFor(
    hasTempo = tempoTextAtStart(s)?.let { Tempo.parseOrNull(it) } != null,
    isTimed = s.currentIsTimed,
    kind = exercise.kind,
    imuConnected = s.sensorCanCount,
)

/** The prep the coming set runs, null where it runs none; see [tempoTextAtStart]. */
private fun prepSecondsAtStart(s: RecordState, prepCase: PrepCase): Int? =
    s.prepSecondsFor(s.currentSlot).takeIf { prepCase != PrepCase.NONE }

/** The prep the plan prescribed for the coming set, null where it runs none; see [tempoTextAtStart]. */
private fun plannedPrepSecondsAtStart(s: RecordState, prepCase: PrepCase): Int? =
    s.plannedPrepSecondsFor(s.currentSlot).takeIf { prepCase != PrepCase.NONE }

/**
 * Open the durable capture for a set that is about to begin.
 *
 * A free function taking what it needs, for the reason [sessionOpeningOf] gives.
 *
 * Everything here is read at the moment the set starts, because that is the
 * only moment some of it is true. [RecordState.imuConnected] in particular is
 * what lets a capture holding zero samples be read correctly: zero with the
 * sensor connected is a failure, zero without one is the expected outcome of a
 * manually counted set, and no stream can tell those apart afterwards.
 *
 * [RecordState.sessionId] is null for the first set of a session and that null
 * is carried rather than smoothed over. No session row exists until the first
 * set has been durably written -- which is exactly why losing the first set
 * loses the session too, and why the capture has to name the session by the
 * clock instead.
 *
 * Returns null when the disk refuses, and the caller records the set anyway.
 * A journal that cannot be opened is the situation before this existed; it
 * must not also be a reason not to lift.
 */
private fun openJournal(
    store: SetJournalStore,
    s: RecordState,
    exercise: ExerciseDef,
    sessionStartedAtMs: Long,
    startedAtMs: Long,
    roster: SensorRoster,
    prepCase: PrepCase,
): SetJournal? = store.open(
    SetJournalHeader(
        exerciseId = exercise.id,
        exerciseName = exercise.displayName,
        sessionId = s.sessionId,
        sessionStartedAtMs = sessionStartedAtMs,
        startedAtMs = startedAtMs,
        orderIdx = s.setsCompleted,
        imuConnected = s.imuConnected,
        planName = s.planName.takeIf { !s.adHoc },
        planSessionName = s.planSessionName.takeIf { !s.adHoc },
        // The roles this set was armed for, so a recovered capture holding one
        // stream can be told from one that was only ever armed for one -- the
        // same reason `imuConnected` is here. Empty on every one-sensor set.
        sensorRoles = roster.expected,
        armedRole = roster.analysed,
        // The second link's state at that same moment, for the reading
        // `imuConnected` is here for -- but only on a set actually armed for
        // two. Written when the link was held warm on sets armed for one
        // (#156); since #198 the link follows this same roster's
        // `secondaryAddress`, so the gate keeps the header from ever
        // recording a second stream a set was not armed to open `imu-b.csv`
        // for, and the interrupted-set card from reporting it missing.
        secondaryImuConnected = roster.secondary != null && s.imuConnectedB,
        // What #100's recovery needs to write the set back the way endSet
        // would have: the declaration the analysis runs under, the load, the
        // prep case and the armed roster -- frozen at the start like the rest
        // of this header, because a kill leaves no end to read them at.
        facts = journalFactsOf(s, exercise, prepCase, SensorCapturePolicy.recorded(roster)),
    ),
)

/**
 * The START on the session preview: either raise the body-weight prompt, or
 * start (#181, #202). A tap on the plan session card no longer reaches here --
 * it calls openPreview.
 *
 * Free function taking the state flow and a start callback, for
 * [planSessionState]'s reason.
 *
 * [BodyWeightPromptPolicy] decides whether to ASK, never whether the lifter may
 * train: both branches end in a started session, one of them after a dialog.
 * [nowMs] is read at the tap and passed in rather than read inside the
 * Composable, because a recomposing dialog re-deciding the staleness of the
 * stored weight is a decision that could change underneath a lifter already
 * typing into it.
 */
private fun askOrStartSession(
    state: MutableStateFlow<RecordState>,
    planSession: PlanSessionDef,
    nowMs: Long,
    onStart: (PlanSessionDef) -> Unit,
) {
    val s = state.value
    val ask =
        BodyWeightPromptPolicy.shouldPrompt(
            session = planSession,
            kg = s.bodyWeightKg,
            setAtMs = s.bodyWeightSetAtMs,
            nowMs = nowMs,
            skippedThisSession = s.bodyWeightPromptSkipped,
        )
    if (ask) state.value = s.copy(pendingBodyWeightSession = planSession) else onStart(planSession)
}

/**
 * A refused body-weight set has been answered (#61). [kg] null is CANCEL, and
 * a cancel is not a skip: no set starts, nothing is written, and the next
 * START asks again. There is nothing to skip to -- the app cannot record the
 * set without the number.
 *
 * On an answer the settings write is AWAITED and the state is then updated
 * from [kg] on the same continuation rather than waited for. `bodyWeightKg`
 * reaches [RecordState] through a collector on the settings flow, which is a
 * separate coroutine, so calling [onBegin] on the strength of the durable
 * write alone would race that collector and hit the refusal a second time
 * with the figure already stored.
 *
 * THE REFUSAL IS CLEARED BEFORE THE LAUNCH, not inside it. A second answer
 * arriving while the settings write is still in flight reads the flag,
 * finds it already false and returns, so one refusal cannot start two sets.
 * Clearing it after the awaited write left a window the second tap fell
 * into, and `answerBodyWeight` below has always cleared its own flag
 * synchronously for this reason. The state written inside the launch is
 * therefore `bodyWeightKg` alone; `state.value` is re-read there rather than
 * copied from `s`, so the clear above is not undone.
 *
 * [writeBodyWeightKg] is the durable write, taken as a function rather than
 * as the [SettingsStore] that provides it: `SettingsStore` is a concrete
 * class over an Android `Context`, and a `:app` unit test cannot build one.
 * `RecordViewModel` passes `container.settings::setBodyWeightKg`.
 *
 * Free function taking the state flow, for [askOrStartSession]'s reason, and
 * `internal` for `RefusedSetAnswerTest`'s -- the same arrangement
 * `advancedState` and `unitChangedState` are in.
 */
internal fun CoroutineScope.answerRefusedSet(
    state: MutableStateFlow<RecordState>,
    writeBodyWeightKg: suspend (Double) -> Unit,
    kg: Double?,
    onBegin: () -> Unit,
) {
    val s = state.value
    if (!s.bodyWeightRequiredForSet) return
    state.value = s.copy(bodyWeightRequiredForSet = false)
    if (kg == null) return
    launch {
        writeBodyWeightKg(kg)
        state.value = state.value.copy(bodyWeightKg = kg)
        onBegin()
    }
}

/**
 * The body-weight prompt has been answered. Either way the session starts (#181).
 *
 * [kg] null is the SKIP, and it is a real absence rather than a sentinel: a
 * skip writes nothing at all, not even a confirmation of the figure already
 * stored, because dating an unconfirmed number would buy fourteen days of
 * quiet for a value nobody looked at. What a skip does write is the
 * session-scoped flag that stops a second ask, cleared when the session closes.
 *
 * The write and the start are sequential inside one coroutine, so the stored
 * weight is durable before the session's first set can be set up. The recorded
 * load reads `bodyWeightKg` off the state at recordSet time, minutes later
 * either way, so the ordering is belt-and-braces rather than the thing that
 * makes the load right.
 *
 * Returns without doing anything when no prompt is pending, so a double tap on
 * SKIP or SAVE cannot start the session twice.
 */
private fun CoroutineScope.answerBodyWeight(
    state: MutableStateFlow<RecordState>,
    settings: SettingsStore,
    kg: Double?,
    onStart: (PlanSessionDef) -> Unit,
) {
    val pending = state.value.pendingBodyWeightSession ?: return
    state.value =
        state.value.copy(pendingBodyWeightSession = null, bodyWeightPromptSkipped = kg == null)
    launch {
        if (kg != null) settings.setBodyWeightKg(kg)
        onStart(pending)
    }
}

/**
 * What starting a session resets, stated once for both starts, and the one
 * thing it deliberately leaves alone: a new session does not inherit the last
 * one's trailing rest window -- the previous session's close wrote it onto
 * that session's last set where there was one and the write landed (#109),
 * and it belongs to neither set here.
 *
 * Returns the start instant rather than writing it, because the field it
 * belongs in is the ViewModel's and a free function has no business owning it.
 */
private fun openedSessionClocks(rr: MutableList<Double>, restHr: MutableList<HrSample>): Long {
    rr.clear()
    restHr.clear()
    return System.currentTimeMillis()
}

/**
 * The state a tap on a plan session card leaves behind: the queue BUILT and
 * being read, and nothing started (#202).
 *
 * The whole of the guarantee "looking starts nothing" is the shortness of this
 * function. It writes a stage, the session being read, and the queue. It does
 * not stamp [RecordViewModel.sessionStartedAtMs], clear the R-R or rest-HR
 * buffers, create a session row -- nothing does that until the first set is
 * recorded -- or start the foreground service, which `beginSet` starts. Every
 * one of those happens in `startPlanSession` and `beginSet` instead, on the far
 * side of the Start press.
 */
private fun previewState(s: RecordState, planSession: PlanSessionDef, queue: List<PlannedSlot>): RecordState =
    s.copy(stage = Stage.PREVIEW, previewSession = planSession, queue = queue, queueIndex = 0)

/**
 * Back to the session picker, dropping the queue. `RecordViewModel.abandonSetup`
 * is the only caller, and the preview's "Choose another session" is in turn
 * the only thing that calls it (#202), which is why [RecordState.previewSession]
 * is cleared here. The queue goes with it rather than being kept, so a second
 * look re-flattens rather than redrawing a list the plan may no longer say.
 */
private fun previewCancelledState(s: RecordState): RecordState =
    s.copy(stage = Stage.SETUP, previewSession = null, queue = emptyList(), queueIndex = 0)

/**
 * The state opening a plan session leaves behind. Free function for
 * [sessionOpeningOf]'s reason.
 */
private fun planSessionState(s: RecordState, planSession: PlanSessionDef, queue: List<PlannedSlot>): RecordState =
    s.copy(
        stage = Stage.READY,
        // Cleared as the session starts: from here on it is running, not being
        // read, and leaving the name behind would leave a second answer to
        // "which session is this" that nothing keeps up to date.
        previewSession = null,
        planSessionName = planSession.name,
        queue = queue,
        queueIndex = 0,
        adHoc = false,
        // A hold from a session before this one names a slot of that session.
        heldStatements = null,
        // Empty, not the plan's number rendered through inputValue: that
        // render is lossy, and seeding the field with it would put a
        // display-quantised value one keystroke away from being recorded as
        // the lifter's own. Empty also stops the field opening on "60" -- or
        // on whatever the last session left -- under a card stating the plan's
        // load, which is #22's shape in an editable box.
        loadInput = "",
        statedLoadKg = null,
        // Seeded from the first slot the way every later rest transition seeds
        // them, and REQUIRED now rather than cosmetic. These two fields opened
        // on "5" and "60" -- the class defaults, or whatever the last session
        // left -- and nothing on READY read them, so a plan asking 8 reps was
        // recorded as 8 anyway. beginSet's bake reads them, so an unseeded
        // field would write 5 over the plan's 8 at set one, and the reps box
        // the change dialog now offers would have opened showing a number the
        // plan never wrote.
        repsInput = queue.firstOrNull()?.reps?.toString() ?: s.repsInput,
        durationInput = queue.firstOrNull()?.durationS?.toString() ?: s.durationInput,
        // Seeded text is not a statement, one target over from statedLoadKg
        // above: nothing has been typed for set one yet, so the plan's own
        // count is what the bake will carry.
        statedReps = null,
        statedDurationS = null,
    )

/**
 * This slot as [NextSetInputs.of] reads it: the frozen declarations and the
 * live values, nothing else.
 */
internal fun PlannedSlot.nextSetSlot(): NextSetSlot = NextSetSlot(
    exerciseId = exercise.id,
    setIndexInExercise = setIndexInExercise,
    bodyweight = exercise.bodyweight,
    warmup = warmup,
    plannedLoadKg = plannedLoadKg,
    plannedReps = plannedReps,
    plannedDurationS = plannedDurationS,
    plannedTempo = plannedTempo,
    loadKg = loadKg,
    reps = reps,
    durationS = durationS,
    tempo = tempo,
)

/** What the lifter has stated for the set the boxes describe, as [NextSetInputs.of] reads it. */
internal val RecordState.nextSetStatements: NextSetStatements
    get() = NextSetStatements(
        loadKg = statedLoadKg,
        reps = statedReps,
        durationS = statedDurationS,
        tempo = statedTempo,
    )

/**
 * The next set's inputs written into the four stated fields and the four boxes,
 * the one place every route that changes the coming set writes them
 * (code-health review 2026-11-06, F2). A null box value leaves the box as it is.
 * `statedSide` is not here: each caller decides it, and every one clears it.
 */
private fun RecordState.withNextInputs(inputs: NextSetInputs): RecordState = copy(
    loadInput = inputs.loadKg?.let { weightUnit.inputValue(it) } ?: loadInput,
    statedLoadKg = inputs.statedKg,
    repsInput = inputs.reps?.toString() ?: repsInput,
    statedReps = inputs.statedReps,
    durationInput = inputs.durationS?.toString() ?: durationInput,
    statedDurationS = inputs.statedDurationS,
    statedTempo = inputs.statedTempo,
    tempoInput = inputs.adHocTempo,
)

/**
 * Add one more set of the exercise just finished, at the values standing for
 * it (#177, #188).
 *
 * The owner's case is in his own session's capture twice. Sets 4 and 5 of
 * field-33 are a seated overhead press prescribed 8 at 40 lb, recorded 7 and
 * failed, then dropped to 30 lb for a completed 8 -- the load was wrong for
 * the day and correcting it cost a set. Sets 14 to 16 are a lat pulldown
 * whose 60 lb opener is marked warm-up and whose working weight, 75 lb, was
 * found only after it. When the first set reveals the load was wrong, the
 * plan's remaining set count is the wrong count, and what the lifter wants
 * is one more set of the exercise they are on -- without editing the plan,
 * without an ad-hoc session, and without the added set being
 * indistinguishable from a prescribed one afterwards.
 *
 * WHAT IT INHERITS. [carriedValues] -- the same function the bake uses, not
 * a second copy of it -- so the appended slot opens on the carried load, the
 * carried rep count or hold, and the carried tempo: what is STANDING, which
 * after #124, #174 and #148 may be something the lifter said several sets
 * ago. A set that reverted to the prescription would re-create the problem
 * it exists to solve, by offering back the 40 lb that just failed.
 *
 * WHAT IT DOES NOT INHERIT. Every frozen declaration is cleared. Nothing
 * prescribed this set, so `plannedLoadKg`, `plannedReps`, `plannedDurationS`
 * and `plannedTempo` are null and their absence is a statement. That is what
 * keeps #157's frozen figures honest for the sets that DO have one, and what
 * makes `PlanValueCaption` draw nothing rather than claiming a prescription
 * (#175).
 *
 * EVERY FIELD, AND WHICH SLOT IT COMES FROM. Moving the anchor from the
 * upcoming slot to the finished one changed where every inherited and
 * carried field comes from, so every field the copy does not reset is stated
 * here rather than the one a reviewer happened to name. `AppendedSlotTest.APPEND_DECISIONS` holds the
 * same table and is asserted against the class BOTH ways: a new field cannot
 * be added without an answer, and a wrongly-grouped answer reds on the entry
 * itself in each of the six directions an entry can be moved between the
 * three groups. Six directions, six mutations, one build each -- the list and
 * the failing test per direction are in that file's header. An earlier
 * version of this sentence claimed the same thing with three of the six run,
 * and one of the unrun three, CARRIED mislabelled RESET, passed until a
 * fourth sweep was added for it (#188 round 3).
 *
 *  - From the anchor, because the appended set IS one more set of that
 *    exercise: `exercise`, `geometry`, `side`, `implementCount`,
 *    `implement`, `barKg`, `progression`, `exerciseNotes`,
 *    `exerciseNotesBehindTap`, `targetMeanConVelMps`, `velocityLossStopPct`,
 *    `restS`, `prepS`, `sensors`. `side` follows the set just DONE, so a
 *    unilateral block appends another set on the side whose load was wrong
 *    rather than the side coming up. `implement` and `barKg` follow it for
 *    the reason the list has no other answer available: one more set of the
 *    anchor's exercise is done on the anchor's implement, off the anchor's
 *    bar (#253).
 *  - From what is standing for that exercise, via [carriedValues]:
 *    `loadKg`, `reps`, `durationS`, `tempo`.
 *  - Cleared or recomputed: `plannedLoadKg`, `plannedReps`,
 *    `plannedDurationS`, `plannedTempo`, `plannedSide`, `setIndexInExercise`,
 *    `setsInExercise`, `isExerciseChange`, `isAddedSet`, and `warmup`.
 *
 * `warmup` is the one that describes the ANCHOR SET'S PURPOSE rather than
 * the exercise, which is why it is the one that had to move groups. `side`
 * is a statement about the set, as the bullet above says; the remaining
 * inherited fields all answer "how is this exercise performed", and the
 * appended set performs it the same way.
 *
 * A CONSEQUENCE, STATED RATHER THAN HIDDEN. Because the appended slot
 * declares nothing, `SetLoadPolicy.standingStatedAddedKg` and its three
 * neighbours compare a declaration against a null and stop the carry AT it
 * -- so a load the lifter states AFTER appending, on some set in between,
 * does not reach the appended set. The values snapshotted here do. That is a
 * re-statement the lifter has to make, not silent data loss: the rest
 * screen's box shows the snapshot and the set records exactly what the box
 * shows, which is the property #45 and #124 are about. Making the carry
 * reach it would mean teaching four policies that an appended set prescribes
 * no change, and that is a wider change than this issue.
 *
 * WHICH EXERCISE, AND WHEN THE TWO DIFFER. The anchor is the slot at
 * `queueIndex` -- the set just finished during rest, the set being set up on
 * READY -- and not `upcomingSlot`, which is the set that has not happened.
 * "The load was wrong" is a statement about a set already done. At a block
 * boundary the two are different exercises, and reading the upcoming one made
 * this build a slot of the NEXT exercise and queue it after the next block;
 * after the session's final set it made the control refuse outright, since the
 * upcoming index is one past the end (#188).
 *
 * `internal` RATHER THAN `private`, and that is the whole of the test seam
 * this function has. `AddSetControl.placement` decides WHERE the slot goes and
 * is pinned in `:core:model`; which slot each FIELD of the appended
 * [PlannedSlot] is copied from is decided here, on a type that lives in `:app`
 * and cannot be moved without dragging `ExerciseDef`, `ResolvedGeometry` and
 * the whole queue with it. Widening the visibility is what lets
 * `AppendedSlotTest` ask this function directly. It is called from one place,
 * [RecordViewModel.addSetOfCurrentExercise], and nothing else may call it.
 *
 * A FREE FUNCTION taking what it needs, for [jumpedState]'s reason.
 *
 * WHERE IT GOES is [AddSetControl.placement]'s, which is pure and pinned in
 * `AddSetControlTest`. The block's remaining sets keep their place; the
 * appended set follows them.
 *
 * `setIndexInExercise` is the previous slot's plus one, which is both what
 * the heading counts from and what makes the NEXT append land after this one
 * -- the placement rule walks the block by that index, so an appended slot has
 * to read as a continuation of it. `setsInExercise` is set to match, so the
 * card cannot say "Set 4 of 3"; the prescribed sets keep the plan's own
 * count, because that is what the plan asked of them.
 *
 * `isExerciseChange` is false and no other slot's flag is recomputed. The
 * insertion point is inside the block or at its end, so the appended set's
 * predecessor is always the same exercise, and the slot after the insertion
 * point keeps whichever answer it already had.
 *
 * Repeatable, and reversible since #206: nothing HERE shortens the queue,
 * and [removedState] takes the last appended set of the block back out
 * again while it is still queued.
 *
 * RUN ON A DEVICE, ONCE, and this is the only place that says so -- #177's own
 * commit body listed all of it as `[Field]` because it was written before the
 * bench run. On `barspeed-api35`, a three-set press block corrected 18.1 -> 13.6
 * kg with two appends taken on READY: the queue ran prescribed 2, prescribed 3,
 * then "Set 4 · you added this one" and "Set 5 · you added this one", both at
 * 13.6 kg, and the lat pulldown block that followed opened at its own declared
 * 27.2 kg. The appended sets' change dialog drew NO "Plan says" caption where
 * the prescribed sets drew one. `sqlite3` read five `set_records`: the three
 * prescribed carrying `plannedLoadKg` 18.14 and `added` 0, the two appended
 * carrying NULL and `added` 1. The saved export published `"added": true` on
 * exactly those two, omitted the key on the other three, and validated against
 * `docs/schemas/session-export.schema.json` under the same ajv invocation
 * `ci.yml` runs.
 *
 * RUN ON A DEVICE AGAIN FOR #188, at the boundary #177's run never reached.
 * On `barspeed-api35`, a two-set overhead press block followed by a one-set lat
 * pulldown block: after the LAST press set the control read "Load was wrong?
 * Add another Overhead Press set before Lat pulldown", and the appended set
 * drew as "Set 3 · you added this one · Overhead Press — 2 reps · 44.1 lb",
 * ahead of the pulldown, with the move-the-sensor card gone. `sqlite3` read
 * five `set_records` for that session: three `overhead_press` at 20.0 kg
 * (orderIdx 0, 1, 2) with the third carrying `plannedLoadKg` NULL and `added`
 * 1, then `lat_pulldown` at 30.0 kg prescribed, then a second `lat_pulldown`
 * with `added` 1 -- added from the "That was the last planned set" screen,
 * which had no control at all before #188. The appended press row carries the
 * PRESS load, not the pulldown's: what the defect used to write there was a
 * `lat_pulldown` row at 30.0 kg queued after the pulldown block.
 *
 * That last line is what matters most here, because it covers the hop no JVM
 * test can: `completedSetOf`'s `added = p.slot?.isAddedSet == true` survived
 * mutation with the whole suite green, and the exported document is the
 * evidence that it is wired. WHAT THE RUN DID NOT COVER: the install was fresh,
 * so Room created v12 outright and `MIGRATION_11_12` did NOT execute. It is
 * still unexecuted, and the cluster's two-way exercise still owes 10 -> 11 -> 12
 * against real rows.
 *
 * RUN ON A DEVICE A THIRD TIME, for the `warmup` fix, and this is what
 * discharges it. On `barspeed-api35`, a plan whose lat pulldown block declares
 * its 27.2 kg opener `warmup: true` and its 34 kg working set not. TWO
 * sessions, one per half of the leak: session 1 appended from the REST screen
 * after the warm-up ran, session 2 appended from READY before the warm-up set
 * was started. Both then ran all three sets. `sqlite3` read the same three
 * rows for each session -- `warmup` 1 / `added` 0 on the opener, 0 / 0 on the
 * working set, and 0 / 1 on the APPENDED set, with its `plannedLoadKg` and
 * `plannedReps` NULL. Before this fix that last row read `warmup` 1. The
 * session detail screen drew a WARM-UP chip on the opener and ADDED, with no
 * WARM-UP, on the appended set; the saved export published `"warmup": true`
 * on the opener, `"added": true` on the appended set, and no `warmup` key on
 * it at all. Logcat scoped to the app's own pid carried no `SQLiteException`,
 * no `FATAL` and no crash across both sessions. Same limits as the run above:
 * no sensor, so nothing about BLE, sample capture or the DSP, and a fresh
 * install, so no migration executed.
 */
internal fun appendedState(s: RecordState): RecordState? {
    if (s.adHoc) return null
    val placement =
        AddSetControl.placement(
            s.queue.map { AddSetSlotKey(it.exercise.id, it.setIndexInExercise, it.isAddedSet) },
            queueIndex = s.queueIndex,
            upcomingIndex = s.upcomingIndex,
        ) ?: return null
    val at = placement.insertAt
    val anchor = s.queue[placement.anchorIndex]
    val previous = s.queue[at - 1]
    // The anchor as it stands is what that exercise last RAN with: the bake
    // wrote the lifter's statements into it before the set started. So the
    // carry adds something only while those statements are still about this
    // exercise, and across a block boundary it must not run at all -- a load
    // typed for the exercise the lifter is about to do is not a statement
    // about the one they just finished, which is [jumpedState]'s rule one
    // control over.
    val base = if (placement.carriesStandingStatements) carriedValues(anchor, s) else anchor
    val appended =
        base.copy(
            plannedLoadKg = null,
            plannedReps = null,
            plannedDurationS = null,
            plannedTempo = null,
            // Nothing prescribed this set, so there is no prescribed side to
            // freeze either. RESET rather than inherited, with the other four
            // frozen declarations, and pinned as RESET in AppendedSlotTest.
            plannedSide = null,
            // The anchor's own side, EXPLICITLY: `base` is carriedValues(anchor)
            // whenever the lifter's statements still apply to this exercise,
            // and since #215 that function writes a stated side into the copy.
            // A side stated for the set this append DISPLACES is not a
            // statement about the appended set, and the table records `side`
            // as INHERITED. Without this line the two would disagree the
            // moment a lifter appended a set with an arm chosen.
            side = anchor.side,
            isAddedSet = true,
            // Never inherited. The anchor may be a plan-declared warm-up --
            // the 60 lb pulldown opener this KDoc names -- and an appended
            // set has no plan to have declared it. PlannedSlot.warmup and
            // completedSetOf both say so in as many words; without this line
            // they were false, and the set added BECAUSE the load was wrong
            // was written to set_records as a warm-up, which PLAN_PROMPT
            // tells the coach to drop from volume and progression.
            warmup = false,
            isExerciseChange = false,
            setIndexInExercise = previous.setIndexInExercise + 1,
            setsInExercise = previous.setIndexInExercise + 2,
        )
    val queue = s.queue.toMutableList().apply { add(at, appended) }
    if (!placement.becomesNextSet) return s.copy(queue = queue)
    // The appended set has displaced the one the rest screen was set up for,
    // and every editable box on that screen was seeded from the displaced
    // slot. Re-seeded here rather than left to drift, [jumpedState]'s
    // arrangement for the same event: the box and what the set would record
    // cannot be allowed to disagree, which is what #45 and #124 are about.
    // Unreachable from READY -- there the block always has the set being set
    // up still to run, so the appended set never lands next -- so #177's
    // behaviour on that screen is untouched.
    // The statements are cleared (NONE) for [jumpedState]'s reason: they were
    // statements about the set that is no longer coming up.
    // They are not lost: what stood for the displaced slot is held and given
    // back when it comes up again (OffPlanHold), as for an off-plan set.
    val inputs = NextSetInputs.of(last = null, next = appended.nextSetSlot(), stated = NextSetStatements.NONE)
    return s.withNextInputs(inputs).copy(
        queue = queue,
        // Cleared for the same reason, and it would have been cleared on the
        // next rest transition anyway: a side stated for the set that has just
        // been displaced is not a statement about the one now coming up.
        statedSide = null,
        heldStatements = s.heldOnDisplacing(s.queue.getOrNull(at)),
    )
}

/**
 * The state taking back an appended set leaves behind, or null when there is
 * none to take (#206).
 *
 * The mirror of [appendedState], and the same division of labour:
 * [RemoveSetControl.target] decides WHICH slot goes and whether the boxes have
 * to follow, on a projection of the queue that a `:core:model` test can build;
 * this function does the removal and the re-seed, on a type that lives in
 * `:app`.
 *
 * `internal` for [appendedState]'s reason, and called from one place,
 * [RecordViewModel.removeAddedSetOfCurrentExercise].
 *
 * WHAT THE LIFTER IS STANDING ON IS LEFT STANDING (#206 requirement 4). A
 * load or a rep count corrected for the EXERCISE is not a statement about the
 * one appended set, so taking that set back out does not roll it back; the
 * removal touches the queue and nothing else.
 *
 * THE ONE EXCEPTION IS NOT AN EXCEPTION TO THAT. Where the removed slot was
 * the set the next START would have run, every editable box on the rest
 * screen was seeded FROM IT, and the slot that comes up in its place is
 * outside the block -- the removal takes the last appended set, so nothing of
 * that exercise follows it. Leaving the boxes would show the finished
 * exercise's load on the next exercise's set: the box disagreeing with what
 * the set would record, which is what #45 and #124 are about. They are
 * re-seeded from the new upcoming slot, and the stated values cleared,
 * exactly as [jumpedState] and [appendedState] already do for the same event.
 * Nothing is reverted; the boxes follow the set that is now coming.
 *
 * At the very end of the queue there is no slot to re-seed from and nothing
 * to run, so the boxes are left alone: the screen becomes "That was the last
 * planned set".
 *
 * NOTHING IS WRITTEN TO ROOM AND NOTHING NEEDS TO BE. The slot being removed
 * has not run, so no `set_records` row, no raw stream and no export entry
 * exists for it. A set that HAS run is unreachable from here --
 * `RemoveSetControl.target` refuses every index below `upcomingIndex` -- which
 * is the boundary #206 draws and the reason this change carries no schema or
 * export move.
 */
internal fun removedState(s: RecordState): RecordState? {
    if (s.adHoc) return null
    val target = s.removeSetTarget ?: return null
    val at = target.removeAt
    val queue = s.queue.toMutableList().apply { removeAt(at) }.let { offPlanRemovalSensorMoves(s.queue[at], it, at) }
    if (!target.wasUpcoming) return s.copy(queue = queue)
    val upcoming = queue.getOrNull(at) ?: return s.copy(queue = queue)
    // An off-plan set's removal gives back what stood for the slot it was put
    // in front of (OffPlanHold). Otherwise the statements are cleared (NONE):
    // the slot that moved up is outside the block, so nothing said about the
    // removed set is about it.
    val back = s.heldStatementsAfter(s.queue[at], upcoming)
    val inputs =
        back?.inputs
            ?: NextSetInputs.of(last = null, next = upcoming.nextSetSlot(), stated = NextSetStatements.NONE)
    return s.withNextInputs(inputs).copy(
        queue = queue,
        // Cleared with the four statements: a side stated for the set that has
        // just been REMOVED is not a statement about the one that moved up.
        statedSide = back?.side,
        heldStatements = s.heldStatementsLeft(s.queue[at]),
    )
}

/**
 * What [OffPlanHold.resumed] gives back for [next] when [left] -- the slot just
 * run, skipped or removed -- was an off-plan set, else null.
 */
internal fun RecordState.heldStatementsAfter(left: PlannedSlot?, next: PlannedSlot?) =
    if (departsHold(left)) OffPlanHold.resumed(heldStatements, next?.nextSetSlot()) else null

/** The hold once [left] has gone: spent when [left] handed it back ([OffPlanHold.departs]), else kept. */
internal fun RecordState.heldStatementsLeft(left: PlannedSlot?) = heldStatements.takeUnless { departsHold(left) }

private fun RecordState.departsHold(left: PlannedSlot?) =
    left != null && OffPlanHold.departs(left.isAddedSet, left.exercise.id, heldStatements)

/**
 * [OffPlanHold.holdOnDisplace] for an added set put in front of [displaced]:
 * by "Different exercise..." or by "Add another" landing ahead of the block.
 */
internal fun RecordState.heldOnDisplacing(displaced: PlannedSlot?) = OffPlanHold.holdOnDisplace(
    displaced = displaced?.nextSetSlot(),
    displacedIsAdded = displaced?.isAddedSet == true,
    stated = nextSetStatements,
    side = statedSide,
    standing = heldStatements,
)

/**
 * The state dropping an upcoming PRESCRIBED set leaves behind, or null when
 * there is none to drop (#300).
 *
 * The third of the trio, and the same division of labour as the other two:
 * [SkipSetControl.target] decides WHICH slot goes, on a projection of the queue
 * a `:core:model` test can build; this function does the removal, the re-seed
 * and the record, on types that live in `:app`.
 *
 * `internal` for [appendedState]'s reason, and called from one place,
 * [RecordViewModel.skipUpcomingSet].
 *
 * WHAT THE LIFTER SAID IS RE-DECIDED AND NOT CLEARED, which is the rule
 * [restingState] applies at the same four fields: a load, a tempo, a rep count
 * or a hold the lifter stated holds for the rest of the exercise BLOCK, and
 * `SetLoadPolicy.standingStatedAddedKg`,
 * `TempoAdjustPolicy.standingAdjustedTempo`,
 * `SetRepsPolicy.standingStatedReps` and `standingStatedDurationS` are what
 * say whether it still holds. The pair they are asked about is the SKIPPED
 * slot's frozen declarations against the slot that moves up: the boxes on the
 * rest screen were showing the statement for the set now being dropped, so
 * that is the declaration the statement is a correction to. Where the block
 * ends at the skip the four answer null and the boxes fall back to the new
 * slot's own declarations. `SkippedSlotTest` pins both directions.
 *
 * WHERE THE BLOCK ENDS IS ASKED ONCE, of `SetLoadPolicy.sameExerciseBlock`,
 * rather than read off [SkipSetTarget.lastOfBlock]: the policies take that
 * answer as a parameter, and two statements of what a block is can disagree
 * about a session running one movement in two consecutive blocks --
 * [SkipSetControl]'s own KDoc names that hazard for the block scan.
 *
 * THE STATED SIDE IS THE ONE FIELD THAT DOES NOT CARRY. It is cleared for the
 * reason [restingState] gives at its own `statedSide = null`: the plan writes
 * unilateral work one set per side, so its order is the alternation, and a
 * choice that stood would put every remaining set of the block on one arm.
 *
 * WHAT THE REMAINING SETS KEEP is the numbering the PLAN gave them. Nothing
 * here renumbers a slot: a four-set block whose set 2 goes still shows
 * "Set 3 of 4" on the set after it, which is what a coach reading the export
 * against the plan needs. Renumbering would make the card agree with the queue
 * and disagree with the prescription.
 *
 * NOTHING IS WRITTEN TO ROOM HERE, and nothing about the removed slot ever will
 * be: it has not run, so no `set_records` row, no raw stream and no export entry
 * exists for it. What IS written, at the session close and in one column, is the
 * [SkippedSet] appended here -- the deviation itself, so an archive can tell a
 * decision from a lost set. A set that HAS run is unreachable from this control:
 * `SkipSetControl.target` only ever names `upcomingIndex`.
 */
internal fun skippedState(s: RecordState): RecordState? {
    if (s.adHoc) return null
    val target = s.skipSetTarget ?: return null
    val at = target.skipAt
    val slot = s.queue.getOrNull(at) ?: return null
    val skipped = s.skippedSets + SkipSetControl.recordOf(slot.exercise.id, target)
    val queue = s.queue.toMutableList().apply { removeAt(at) }
    val upcoming = queue.getOrNull(at) ?: return s.copy(queue = queue, skippedSets = skipped)
    // The SKIPPED slot is the "last" side of the pair: the boxes were showing
    // the statement for the set now being dropped, so that is the declaration
    // the statement is a correction to. NextSetInputs compares the FROZEN
    // declarations on both sides, which stay right whether or not a bake has
    // run -- on the body-weight refusal door the skipped slot HAS been baked.
    // No LastRanSet: the skipped slot never ran.
    // A skipped off-plan set gives back what stood for the slot behind it.
    val back = s.heldStatementsAfter(slot, upcoming)
    val inputs =
        back?.inputs ?: NextSetInputs.of(
            last = slot.nextSetSlot(),
            next = upcoming.nextSetSlot(),
            stated = s.nextSetStatements,
        )
    return s.withNextInputs(inputs).copy(
        queue = queue,
        skippedSets = skipped,
        heldStatements = s.heldStatementsLeft(slot),
        // NOT carried, and this is the field that differs from the four
        // statements -- see the KDoc's last paragraph. Written explicitly rather
        // than left to the copy: a field omitted here keeps the skipped set's
        // answer. A side held across an off-plan set is the exception.
        statedSide = back?.side,
    )
}

/**
 * The state SWITCH EXERCISE leaves behind.
 *
 * A free function taking what it needs, rather than a method, for the reason
 * [sessionOpeningOf] gives.
 *
 * [fixed] is non-empty because jumpToExercise returns before reaching here when
 * the chosen exercise has no sets left, so there is always a planned next set.
 * upcomingIndex is queueIndex + 1 from the rest screen and queueIndex from
 * READY: either way this slot has not been through the bake at startNextSet's
 * load carry, so its loadKg is still the plan's declaration rather than a value
 * the app wrote back.
 *
 * [RecordState.statedLoadKg] is cleared because the set being set up has just
 * changed. A load typed for the exercise the lifter was about to do is not a
 * statement about the one they switched to, and this route is reachable from
 * READY, where that typed value is the one the set would be recorded with.
 */
private fun jumpedState(s: RecordState, done: List<PlannedSlot>, fixed: List<PlannedSlot>): RecordState {
    // Refresh the editable inputs so they describe the new upcoming set, with
    // every statement cleared (NONE) for [RecordState.statedLoadKg]'s reason: a
    // load, tempo, rep count or hold set for the exercise the lifter was about
    // to do is not a statement about the one they switched to.
    val inputs = NextSetInputs.of(last = null, next = fixed.first().nextSetSlot(), stated = NextSetStatements.NONE)
    return s.withNextInputs(inputs).copy(
        queue = done + fixed,
        // Cleared for statedLoadKg's reason, one field over: an arm chosen
        // for the exercise the lifter was about to do is not a statement about
        // the one they switched to.
        statedSide = null,
    )
}

/**
 * Equipment busy: the chosen exercise's remaining sets pulled forward so they
 * are done next, keeping everything else in order -- or null when nothing
 * moves. Deviating set order is fine; recorded sets keep their actual
 * timestamps.
 *
 * MOVED OUT OF [RecordViewModel] UNCHANGED by #177, and behaviour-preserving:
 * every expression is the one that was inside the method, the three early
 * returns became three nulls, and the caller writes what comes back. It moved
 * out to make room for #177's entry point. This is the same relief
 * [jumpedState], [restingState] and [advancedState] were each extracted
 * for, and their KDocs say so.
 */
private fun jumpedToExerciseState(s: RecordState, exerciseId: String): RecordState? {
    if (s.adHoc) return null
    val done = s.queue.take(s.upcomingIndex)
    val remaining = s.queue.drop(s.upcomingIndex)
    if (remaining.firstOrNull()?.exercise?.id == exerciseId) return null
    val (target, others) = remaining.partition { it.exercise.id == exerciseId }
    if (target.isEmpty()) return null
    val reordered = target + others
    // Recompute "move the sensor" boundaries for the new order.
    val fixed =
        reordered.mapIndexed { i, slot ->
            val prevId = if (i == 0) done.lastOrNull()?.exercise?.id else reordered[i - 1].exercise.id
            slot.copy(isExerciseChange = prevId != null && prevId != slot.exercise.id)
        }
    return jumpedState(s, done, fixed)
}

/**
 * The state a set that has just begun recording leaves behind. Free function
 * for [ratedState]'s reason, and unchanged in content by the commit that moved
 * it out: every field it writes is written to the same value it was written to
 * inline.
 */
private fun inSetState(
    s: RecordState,
    manualSet: Boolean,
    guidedSet: Boolean,
    sensorCounted: Boolean,
    leadInRunning: Boolean,
): RecordState = s.copy(
    stage = Stage.IN_SET,
    // The roster `beginSet` armed this set with, read off the same state `s`
    // it read it from, so the top bar can go on drawing it while the live
    // roster moves underneath the set (#171 item 3).
    armedRoster = s.roster,
    setElapsedS = 0,
    live = LiveSetState(),
    manualSet = manualSet,
    manualReps = 0,
    // Cleared with the tally beside it: a count left over from the last set
    // would be drawn as this one's until the detector resolves a drive.
    sensorCounted = sensorCounted,
    sensorReps = 0,
    sensorRepFigures = emptyList(),
    explosivePeaks = null,
    explosivePeakAverage = null,
    // Cleared with the count it qualifies. A set that gave up its count must
    // not start the NEXT one with a blank ring (#280).
    liveCountWithheld = false,
    liveTrackerDropped = false,
    sensorLoss = SensorLossWatch(),
    guidedSet = guidedSet,
    guidedLabel = "",
    guidedCountdown = 0,
    guidedFinished = false,
    leadInRunning = leadInRunning,
)

/**
 * What a finished timed set records, or null for a set that is not timed at
 * all -- [timedKind] null, which the caller passes for a set that is not timed
 * and the set's `ExerciseKind` otherwise, because whether the release is asked
 * at all is `HoldEndPolicy.releaseConsulted`'s question and it asks the kind
 * (#314).
 *
 * Free function for [ratedState]'s reason, and it is the join of three rules
 * rather than any of them: [SetClockPolicy] says which instant the set is
 * measured FROM, `HoldRelease` in `:core:dsp` says when the implement was let
 * go, and `HoldEndPolicy` says which of the clock, that release and the tap the
 * recorded figure comes from (#259). All three are pinned in `:core:model` and
 * `:core:dsp`; what lives here is only the wiring, which nothing in this
 * repository can execute.
 */
private fun recordedTimedEnd(
    timedKind: ExerciseKind?,
    prepCase: PrepCase,
    tappedAtMs: Long,
    clockStartedAtMs: Long?,
    endedAtMs: Long,
    targetS: Int?,
    autoEnded: Boolean,
    analysedSamples: List<ImuSample>,
): TimedEnd? {
    if (timedKind == null) return null
    fun secondsTo(instantMs: Long) = SetClockPolicy.heldSeconds(prepCase, tappedAtMs, clockStartedAtMs, instantMs)
    // Asked whoever ended the set, and weighed unless the clock ended a CARRY:
    // `HoldEndPolicy.decideFor` withholds it there (#314), because no walking
    // carry has been captured to say how a footstrike reads. Until #311 a hold
    // the clock ended was not offered a release at all, so a hold let go
    // before its target and never tapped recorded the target (field-45 set
    // 13: 35 s against a release 30.742 s in). `HoldEndPolicy` now weighs it
    // against the target the same way it weighs it against a tap, and refuses
    // one at or after the target.
    val releaseAtMs = HoldRelease.atMs(analysedSamples, clockStartedAtMs)
    val decision = HoldEndPolicy.decideFor(
        kind = timedKind,
        measuredS = secondsTo(endedAtMs),
        targetS = targetS,
        autoEnded = autoEnded,
        sensorEndS = releaseAtMs?.let(::secondsTo),
    )
    return TimedEnd(
        seconds = decision.seconds,
        endedBy = decision.endedBy,
        // The instant, offered to the rest clock ONLY where it decided the
        // seconds. A release that was found and refused -- past the cap, or at
        // or after the tap -- must not move the rest either, or the countdown
        // and the recorded figure would again answer differently about when the
        // set ended (#178).
        restFromMs = releaseAtMs.takeIf { decision.endedBy == HoldEndSource.SENSOR },
    )
}

/**
 * What `endSet` says and writes as this set ends, or null for nothing:
 * `SetEnd.terminalCall`'s decision over this state's own facts.
 *
 * Free function for [sessionOpeningOf]'s reason. [clockEnded] is whether the
 * timed set's own clock ended it, and the timed voice's gate is the one the
 * tick loop asks before it speaks a countdown word, `LeadInPolicy.speaks` over
 * the set's [prepCase] and the audio setting -- one predicate, so a set whose
 * countdown was silent cannot be the one set that speaks its ending (#288).
 *
 * Where `SetEnd` asks for nothing, an UNGUIDED set with the voice on still
 * answers the END tap out loud (UX review 2026-11-06, voice F7), as a call
 * with NO recorded words: `speakCues` then speaks it and writes nothing, so
 * the record stays exactly what #141 left it. [UnguidedSetCall] says why.
 */
private fun RecordState.endingCall(clockEnded: Boolean, prepCase: PrepCase, spoken: List<VoiceCue>): SpokenCall? =
    SetEnd.terminalCall(
        guided = guidedSet,
        timed = currentIsTimed,
        clockEnded = clockEnded,
        voiceSpeaks = LeadInPolicy.speaks(prepCase, audioCues),
        spoken = spoken,
    ) ?: UnguidedSetCall.atEnd(prepCase, currentIsTimed, audioCues)?.let { SpokenCall(it, emptyList()) }

/**
 * The voice after the audio-cue toggle moved to [enabled] (#340).
 *
 * Switched on, a voice is made if there is none, which is what the collector
 * did alone before. A voice made while a set is IN_SET is told the set has
 * started, as `beginSet` tells the voice it finds: the voice toggle is
 * reachable mid-set now (UX review 2026-11-06, voice-audio F2), and a voice
 * that never heard `setStarted` would take audio focus per word and pump the
 * music for the rest of the set instead of holding it once. Switched off, the
 * voice that exists is told so, so a set whose voice has just gone quiet stops
 * holding the lifter's music down for the rest of it; [s]'s `guidedSet` says
 * whether a cadence is running, which speaks whatever the toggle says, and
 * `VoiceFocusPolicy.cuesSwitchedOff` decides what that changes. Free function
 * and one call site line for the reason the
 * file's other free functions give: detekt's `LargeClass` counts
 * [RecordViewModel] against a default of 600 and this paid for its line.
 *
 * Compile- and lint-gated only: no test reaches the collector or the voice.
 */
private fun cuesToggled(
    enabled: Boolean,
    voice: VoiceCounter?,
    s: RecordState,
    make: () -> VoiceCounter,
): VoiceCounter? = when {
    enabled -> voice ?: make().also { if (s.stage == Stage.IN_SET) it.setStarted() }
    else -> voice?.also { it.cuesSwitchedOff(cadenceSpeaks = s.guidedSet) }
}

/**
 * Which instant the rest after this set runs from.
 *
 * Free function for [sessionOpeningOf]'s reason, and asked ONCE at the freeze because
 * two readers take it: the countdown the lifter watches and the heart-rate window
 * the archive publishes as the next set's `rest_before_hrm`. Computing it twice
 * is how those two come to disagree, which is the defect #178 measured at
 * 53.06 s.
 *
 * [sensorEndAtMs] is the release, and only where one DECIDED the recorded
 * seconds (#259) -- `TimedEnd.restFromMs`, never a release that was found and
 * refused. [guided] is the set's `guidedSet` and [journal]'s rep marks are the
 * set's own; which cue or mark on the record seeds the instant is
 * `RestStart`'s (#284), the ordering `RestClockPolicy`'s, and what lives here
 * is the wiring.
 */
private fun restStartedFrom(
    cues: List<VoiceCue>,
    guided: Boolean,
    journal: SetJournal?,
    sensorEndAtMs: Long?,
    endedAtMs: Long,
): Long = RestStart.of(cues, guided, journal?.repMarks.orEmpty(), sensorEndAtMs, endedAtMs)

/**
 * What a finished timed set ended at: the seconds recorded, the word saying who
 * decided them, and the instant the rest runs from where a release decided it.
 *
 * One carrier rather than three returns, because the three are one decision and
 * a caller that could take the seconds without the word is a caller that can
 * publish a sensor end as a measurement.
 */
private data class TimedEnd(val seconds: Int, val endedBy: HoldEndSource, val restFromMs: Long?)

/**
 * The rest-screen state the set just written leaves behind. Free function for
 * [sessionOpeningOf]'s reason.
 *
 * queue[queueIndex + 1] has not been through startNextSet's bake yet, so its
 * loadKg is still the plan's declaration. That is the field to seed from, not
 * plannedLoadKg: plannedLoadKg is frozen at the plan's number and would discard
 * an in-rest edit made to a set that then got postponed. Nothing else pins that
 * ordering, and the seam's unit tests cannot see it break.
 *
 * The write half stays outside the seam: startNextSet carries a load into this
 * same slot when the lifter taps through, so what is seeded below is read back
 * as a declaration one set later.
 *
 * [RecordState.statedLoadKg] is re-decided rather than cleared. What the lifter
 * said about the load holds for the rest of the exercise block, and
 * [SetLoadPolicy.standingStatedAddedKg] is what says whether it still holds
 * here. At the exercise boundary it does not, and the field is re-seeded from
 * the plan exactly as it always was (#124). Where the plan declares a
 * DIFFERENT load for the set coming up it now holds as a distance rather than
 * as a number -- the coming set's own declaration shifted by the correction --
 * so a progressive block keeps stepping and keeps the correction (#143). The
 * sentence that stood here said the statement was dropped in that case; it was
 * true when written and is deleted rather than reworded.
 *
 * [RecordState.statedTempo] is re-decided on the same boundaries but, since
 * #143, NOT by the same rule: [TempoAdjustPolicy.standingAdjustedTempo] drops
 * the adjustment wherever the two declarations differ, where the load carries
 * it as a distance, and it has no warm-up guard. A tempo the lifter set on the
 * wheels holds for the rest of the block, and no further. #148.
 *
 * [restS] is the whole prescribed period and [restRemainingS] is what is left
 * of it at the moment this state is built. TWO arguments rather than one, and
 * the second is not derivable from the first here: how much of the rest has
 * already gone is a decision about instants, taken by
 * [com.macrophage.barspeed.model.RestClockPolicy] where a test can reach it,
 * and this function only places the answer. The progress ring reads the pair,
 * so a period seeded part-drained draws part-drained. #172.
 */
private fun restingState(
    s: RecordState,
    p: PendingSetWrite,
    analysis: SetAnalysis,
    written: CorrectedRatingRow,
    restS: Int,
    restRemainingS: Int,
): RecordState {
    val nextSlot = s.nextSlot
    // What the lifter said, and whether each statement still applies to the set
    // coming up: NextSetInputs asks the carry policies about the two slots'
    // FROZEN declarations -- never their live values, which the bake has
    // already written a statement into -- bounded by one block. The plan's own
    // warm-up declarations are read off the slots, never s.lastSetWarmup, which
    // still describes the set BEFORE p.slot here.
    //
    // The LastRanSet is the WORKING values of the set just finished, not its
    // frozen prescription: what the lifter last did is the only thing to go on
    // where the plan offers nothing. addedKg, never loadKg: seeding the box with
    // the body-weight-inclusive total is what made a loadless block climb set
    // over set.
    // After an off-plan set, what stood for the slot it was put in front of
    // comes back (OffPlanHold); that pair is two exercises, so the carry
    // policies alone would drop it.
    val back = s.heldStatementsAfter(p.slot, nextSlot)
    val inputs =
        back?.inputs ?: NextSetInputs.of(
            last = p.slot?.nextSetSlot(),
            next = nextSlot?.nextSetSlot(),
            stated = s.nextSetStatements,
            lastRan =
            LastRanSet(
                addedKg = p.addedKg,
                reps = p.targetReps,
                durationS = p.targetDurationS,
                tempo = p.tempoText,
            ),
        )
    // The four statements and the four boxes, a standing statement shown ahead
    // of the plan's number so the box and what the set would record cannot
    // disagree. The ad-hoc tempo field among them is one nothing on a plan
    // session draws or reads -- the wheels read statedTempo -- and it is no
    // longer handed the last tempo that ran when a planned set is coming up.
    return s.withNextInputs(inputs).copy(
        stage = Stage.RESTING,
        setWrite = SetWriteState.NONE,
        restTotalS = restS,
        restStartedAtMs = p.restStartedAtMs,
        lastFeedback =
        SetFeedback(
            exerciseName = p.exercise.displayName,
            loadKg = p.loadKg,
            // Both frozen with the rest of the write. The count comes off the
            // slot rather than off live state, which has already moved on by
            // the time the rest screen draws.
            addedKg = p.addedKg,
            // The exercise's own declaration, frozen here with the load it
            // qualifies. Read off the pending write rather than off
            // s.currentExercise, which by the time the rest screen draws is
            // already the movement coming up.
            bodyweight = p.exercise.bodyweight,
            implementCount = p.slot?.implementCount,
            // Off the pending write's own exercise, beside `explosive` one
            // field below, which reads the same declaration.
            kind = p.exercise.kind,
            analysis = analysis,
            // What the row was written with, by the same precedence
            // SessionRepository.recordSet applies (#286): a count a person
            // stated, then what the sensor called live, then the batch
            // segmenter's. `repsOverride` one field down is seeded from the
            // stated figure alone, so on a manual set the two are equal and
            // neither is a correction, and on an uncorrected sensor-counted set
            // the override is null and this is the live count -- the number the
            // lifter watched all set, which is what the correction control must
            // open from.
            recordedReps = p.manualReps ?: p.liveReps ?: analysis.reps.size,
            // The WORKING targets, not the plan's frozen prescription. This
            // feedback is about the set just finished -- what it was trying to
            // do -- and the hold verdict beside it reads the same pair: a
            // lifter who cut a 45 s plank to 30 and held 30 made their hold,
            // and grading them against the 45 the plan wrote would call it
            // short for a change they made deliberately. The prescription is
            // recorded separately and is what the export publishes.
            plannedReps = p.targetReps,
            tempo = p.tempoText,
            actualDurationS = p.actualDurationS,
            durationEndedBy = p.durationEndedBy,
            plannedDurationS = p.targetDurationS,
            side = p.side,
            explosive = p.exercise.kind == ExerciseKind.EXPLOSIVE,
            // Off the in-set state, which still describes the set being
            // written: the stage stays IN_SET until this state replaces it.
            sensorCounted = s.setEndKind == SetEndKind.SENSOR_COUNTED,
            // Off the FROZEN geometry, which is what the row stores and what
            // the exporter re-derives the published word from -- so the chip
            // the lifter reads between sets and the word the coach reads in
            // the export are one decision applied to one object (#250).
            velocityLossRegime =
            VelocityLossRegime.of(p.tempoText, p.geometry.concentricUp, p.geometry.horizontal, p.geometry.kind),
            repsOverride = p.manualReps,
            // Resolved from the FROZEN pair, not from live state, and by the
            // same call `completedSetOf` makes -- one decision, two readers
            // (#244).
            rpeAsk = EffortScale.askFor(p.isTimed, p.slot?.progression),
        ),
        lastSetRpe = written.rpe,
        lastSetFailed = written.failed,
        // The rating frozen with the write is the only tap there has been at
        // this point; `written.failed` above already carries the derived
        // shortfall OR-ed in, and that OR is what this field exists to see past.
        lastSetTappedFailed = written.failedByLifter,
        lastSetWarmup = p.slot?.warmup == true,
        // A new set arrives unmarked, whatever the last one carried, for the
        // reason stated at the reason fields below.
        lastSetWarmupMark = null,
        // A new set arrives carrying no reason and having never been asked,
        // whatever the last one carried. Written explicitly rather than left
        // to a default, because this is a copy of the previous state and a
        // field omitted here keeps the FINISHED SET BEFORE'S answer -- which
        // is how a reason ends up published against the wrong set.
        lastSetLimiter = null,
        lastSetLimiterNote = null,
        restRemainingS = restRemainingS,
        // Set from the frozen index rather than incremented, so a retry cannot
        // count the same set twice.
        setsCompleted = p.orderIdx + 1,
        // Off the pending write, never off s.currentExercise, which by the time
        // the rest screen draws is already the movement coming up.
        lastSetExerciseId = p.exercise.id,
        // NOT carried, and this is the field that differs from the four
        // statements. A stated side expires with the set it was made for: the
        // plan writes unilateral work one set per side, so its own order is the
        // alternation, and a choice that stood would put every remaining set of
        // the block on one arm. Written explicitly rather than left to the
        // copy: a field omitted here keeps the finished set's answer. A side
        // held across an off-plan set was chosen for the coming set, not this one.
        statedSide = back?.side,
        heldStatements = s.heldStatementsLeft(p.slot),
        // The set is written, so there is nothing left for CANCEL SET to take
        // back (UX review 2026-11-06, rest F2).
        cancelTo = null,
    )
}

/**
 * The state one tap of a tempo stepper leaves behind. Free function for
 * [sessionOpeningOf]'s reason.
 *
 * The tempo the tapped digit belongs to is read from [RecordState.statedTempo]
 * falling back to the upcoming slot's own declaration -- the same expression
 * the control draws itself from, so what is on screen and what is written back
 * cannot disagree about which tempo is being edited.
 *
 * A tap that would not spell a tempo returns the state UNCHANGED rather than
 * clamping to something near it. [TempoAdjustPolicy.withDigit] is what decides,
 * and it refuses anything the control could not have drawn, so this cannot
 * write a prescription the metronome will not play or the exporter will not
 * recognise. In practice the control only offers values that pass; a refusal
 * here means the slot's tempo was not one four single-character digits can
 * show, and the control is not drawn for those at all.
 */
private fun tempoAdjustedState(s: RecordState, position: Int, value: String): RecordState {
    // The upcoming slot is what says which stroke is the DRIVE, and the digit
    // carries that answer with it: TempoAdjustPolicy.withDigit takes a
    // TempoDigit rather than a position so a caller cannot ask about a digit
    // without saying which lift it belongs to. #251. The same guard the
    // control draws itself behind -- TempoAdjuster returns early with no slot
    // -- so no tap the screen can produce reaches the null branch.
    val exercise = s.upcomingSlot?.exercise ?: return s
    val digit =
        TempoAdjustPolicy.digits(exercise.concentricUp, exercise.horizontal)
            .firstOrNull { it.position == position } ?: return s
    val editing = s.statedTempo ?: s.upcomingSlot?.tempo
    val turned = TempoAdjustPolicy.withDigit(editing, digit, value) ?: return s
    return s.copy(statedTempo = turned)
}

/**
 * The state starting an ad-hoc session leaves behind. Free function for
 * [sessionOpeningOf]'s reason, and because the added argument would push the call
 * past 120 characters: the wrap costs five code lines against the size limit
 * where moving the whole expression out costs none.
 *
 * [RecordState.statedLoadKg] is cleared to keep one rule rather than to close a
 * reachable defect: resolve reads the typed field, never the stated one, on an
 * ad-hoc set.
 *
 * Opens on the picker's first exercise -- the lift recorded most recently, when
 * there is one -- with its boxes filled from that last time, through
 * [prefilledState] (UX review 2026-11-06, record-setup F3). It used to open on
 * Back Squat at "60" and 5 whatever the lifter trains.
 */
private fun adHocSessionState(s: RecordState): RecordState = prefilledState(
    s.copy(
        stage = Stage.READY,
        adHoc = true,
        queue = emptyList(),
        statedLoadKg = null,
        statedReps = null,
        statedDurationS = null,
        // An ad-hoc session has no prescription to deviate from; its side is
        // sideInput, which the Both/Left/Right chips write.
        statedSide = null,
    ),
    s.exerciseOptions.firstOrNull()?.id ?: s.selectedExerciseId,
)

/**
 * The state tapping through to the next planned set leaves behind, with any
 * in-rest edits applied. Free function for [sessionOpeningOf]'s reason.
 *
 * [RecordState.statedTempo] travels with [RecordState.statedLoadKg] through
 * both branches and for the same reasons, one field over.
 *
 * [RecordState.statedLoadKg] is cleared in the ad-hoc branch, which never reads
 * it, and SURVIVES the plan branch. The bake below consumes it into the slot,
 * and it is also the statement [restingState] puts back to
 * [SetLoadPolicy.standingStatedAddedKg] once the set that slot carries has been
 * written -- clearing it here would end a carry after one set from the other
 * side of the same rule. Between here and there nothing reads it that the bake
 * has not already given the same number to: [SetLoadPolicy.resolve] prefers it
 * over a declaration that now equals it, and the plate line prefers it over a
 * `loadKg` that now equals it.
 *
 * `internal` rather than private for `appendedState`'s reason: it is a pure
 * function over [RecordState], and `LastPlannedSetTest` is the only thing on
 * the CI path that can reach what tapping START does to the queue.
 */
internal fun advancedState(s: RecordState): RecordState {
    if (s.adHoc) {
        return s.copy(
            stage = Stage.READY,
            statedLoadKg = null,
            statedTempo = null,
            statedReps = null,
            statedDurationS = null,
            statedSide = null,
        )
    }
    // Nothing to advance to, so advancing does nothing (#195). This branch
    // used to share the ad-hoc one: it wrote READY and left `queueIndex`
    // where it was, so the slot just recorded became the current slot again
    // and `startNextSet` -- which calls `beginSet` in the same frame -- ran
    // the finished set a second time. The row it wrote carried the plan's
    // prescription with `added` false, so nothing in the export could tell it
    // from the planned set it duplicated.
    //
    // The state is returned UNTOUCHED rather than moved to a close state: the
    // lifter is on the rest screen and finishing is a decision they take, not
    // one taken for them while the phone is on the floor. The screen no
    // longer offers a control that reaches here -- `RestControlPolicy
    // .restScreen` withholds START with no next slot -- so this is the
    // second half of one rule rather than the only guard.
    val next = s.nextSlot ?: return s
    return bakedState(s, next, s.queueIndex + 1)
}

/**
 * The state starting another set leaves behind, or null where starting one is
 * not a thing that may be done (#195).
 *
 * A free function for [advancedState]'s reason. Returning null rather than a
 * boolean is what keeps the call site the three lines it already was, and it
 * is [appendedState]'s and [jumpedToExerciseState]'s idiom besides.
 *
 * THE CANCEL NOW FOLLOWS THE WRITE at the call site, which it did not before.
 * Safe because both run on the main dispatcher inside one non-suspending
 * function, so the countdown cannot resume between them; and harmless even if
 * it could, because each tick copies whatever `stateFlow.value` holds at that
 * moment and changes only `restRemainingS`, so a tick landing after the write
 * cannot put the stage back.
 *
 * The SAME projection `RecordScreen`'s `restControls` makes, so the button
 * and the tap cannot disagree about the state they are looking at.
 * `hasNextSlot` is `nextSlot != null` -- the slot START would run, null after
 * the last planned set and non-null again the moment the lifter appends one.
 *
 * Withheld means withheld: after the last planned set `startNextSet` returns
 * without cancelling the rest clock or touching the queue, and the lifter
 * either appends a set or finishes. The other case this refuses -- a close in
 * flight -- is one the screen already stopped drawing, so the guard closes a
 * tap nothing can currently deliver rather than removing a control.
 */
internal fun startedNextSetState(s: RecordState): RecordState? {
    val screen =
        RestControlPolicy.restScreen(
            close = s.sessionClose,
            askedToFinish = s.askingSessionRpe,
            hasNextSlot = s.nextSlot != null,
            adHoc = s.adHoc,
        )
    if (RestControl.START_NEXT_SET !in screen.controls) return null
    // What a failed close becomes once the lifter lifts on (#49), decided by
    // RestControlPolicy.closeOnNextSet. Where it goes back to NONE, what the
    // close had not written goes with it: the next finish freezes afresh.
    val close = RestControlPolicy.closeOnNextSet(s.sessionClose)
    return advancedState(s).copy(
        sessionClose = close,
        closeUnwritten = s.closeUnwritten.takeIf { close != SessionCloseState.NONE },
        // The rest screen as it stood, for CANCEL SET (UX review 2026-11-06,
        // rest F2): the slot not consumed, the statements not baked.
        cancelTo = s,
    )
}

/**
 * What Home's hero opened Record for (UX review 2026-11-06, home-nav F2, F3):
 * continue the open session, start a new one past it, or preview the next
 * plan session. Carried as the `entry` argument of the record route.
 */
enum class RecordEntry {
    CONTINUE,
    NEW,
    PREVIEW,
    ;

    companion object {
        fun parse(value: String?): RecordEntry? = entries.firstOrNull { it.name.equals(value, ignoreCase = true) }
    }
}

/** What [homeEntryStep] says to do now about a [RecordEntry]. */
enum class HomeEntryStep {
    /** Not yet: the offer or the plan this entry needs has not arrived. */
    WAIT,

    /** Nothing more to do: no entry, or the lifter has already moved on. */
    DROP,

    /** Take the dialog's "Continue it" path. */
    CONTINUE,

    /** Take the dialog's "Start a new one" path. */
    START_NEW,

    /** Open the named plan session's preview, as its card would. */
    PREVIEW,
}

/**
 * What to do about Home's [entry] given the screen's state [s] (UX review
 * 2026-11-06, home-nav F2, F3). A free function, outside [RecordViewModel],
 * so `app/src/test` reaches it and the class does not grow.
 *
 * Anything the lifter does first wins: once the screen has left SETUP the
 * entry is dropped. CONTINUE waits for the offer AND, on a plan row, for the
 * row's session to be among the loaded plan sessions: `continueOffered` reads
 * that list, and acting before the plan arrived would read the row as gone
 * from the plan and leave it as "Start a new one" leaves it. PREVIEW waits
 * for the named session the same way.
 */
internal fun homeEntryStep(entry: RecordEntry?, s: RecordState, planSessionName: String?): HomeEntryStep {
    if (entry == null || s.stage != Stage.SETUP) return HomeEntryStep.DROP
    val offer = s.resumeOffer
    return when (entry) {
        RecordEntry.CONTINUE -> when {
            offer == null -> HomeEntryStep.WAIT
            offer.planSessionName != null && s.planSessions.none { it.name == offer.planSessionName } ->
                HomeEntryStep.WAIT
            else -> HomeEntryStep.CONTINUE
        }
        RecordEntry.NEW -> if (offer == null) HomeEntryStep.WAIT else HomeEntryStep.START_NEW
        // Waits for the resume check and for any offer to be answered
        // (PlanSessionAutoOpen): opening the preview first left SETUP, where
        // alone "Continue this session?" is offered.
        RecordEntry.PREVIEW -> when {
            s.resumeContinued -> HomeEntryStep.DROP
            !PlanSessionAutoOpen.mayOpen(s.resumeChecked, offer != null, s.resumeContinued) -> HomeEntryStep.WAIT
            s.planSessions.any { it.name == planSessionName } -> HomeEntryStep.PREVIEW
            else -> HomeEntryStep.WAIT
        }
    }
}

/**
 * Carry out [homeEntryStep]'s answer for Home's [entry]; true once nothing is
 * left to do. An extension rather than a member, so [RecordViewModel] stays
 * inside detekt's LargeClass bound; it calls only the screen's own public
 * entry points ([RecordViewModel.continueSession],
 * [RecordViewModel.declineResume], [RecordViewModel.openPreview]).
 */
fun RecordViewModel.applyHomeEntry(entry: RecordEntry?, planSessionName: String?): Boolean {
    val s = state.value
    when (homeEntryStep(entry, s, planSessionName)) {
        HomeEntryStep.WAIT -> return false
        HomeEntryStep.DROP -> Unit
        HomeEntryStep.CONTINUE -> continueSession()
        HomeEntryStep.START_NEW -> declineResume()
        HomeEntryStep.PREVIEW -> s.planSessions.firstOrNull { it.name == planSessionName }?.let { openPreview(it) }
    }
    return true
}

/**
 * Ask, once, whether an earlier visit left a session open that the lifter may
 * want to continue (#48); every decision is [SessionResumePolicy.offer]'s.
 *
 * Launched from `init`, so it asks on entry and only on entry. The answer is
 * written onto [RecordState.resumeOffer] only while the screen is still on
 * SETUP: a lifter who has already chosen a session while the read ran has
 * answered the question by choosing.
 *
 * A visit entered while a recovery runs (`RecordingHold.RECOVERY_WRITE`) is
 * offered nothing, and is not asked again when the recovery ends seconds
 * later: its next set opens a session of its own rather than continuing the
 * earlier one. That splits one workout across two rows and loses, doubles or
 * misplaces nothing; it is the intended trade for never offering a session a
 * recovery may be placing a set in (whole-branch review of 0.2.0, round 2,
 * CAP-R2-N1).
 */
private fun CoroutineScope.offerResume(
    repository: SessionRepository,
    holds: RecordingHolds,
    state: MutableStateFlow<RecordState>,
) = launch {
    // resumeChecked is set on EVERY way out -- an offer, no offer, a
    // recovery hold, a failed read -- because a PREVIEW entry (Home's next
    // session, Plan detail's per-session START) waits for it before opening
    // a preview (PlanSessionAutoOpen). Left unset, it would open nothing.
    try {
        val nowMs = System.currentTimeMillis()
        val writing = RecordingServicePolicy.writing(holds.held.value)
        val latest = repository.latestSession(nowMs - SessionResumePolicy.LOOKBACK_MS, nowMs)
        val offer = SessionResumePolicy.offer(latest, nowMs, writing) ?: return@launch
        if (state.value.stage == Stage.SETUP) state.value = state.value.copy(resumeOffer = offer)
    } finally {
        state.value = state.value.copy(resumeChecked = true)
    }
}

/**
 * The earlier visit's row adopted as this session's, and the next set numbered
 * after its last (#48). [continueOffered] is the only caller.
 *
 * On its own this leaves the stage at SETUP, which is where an ad-hoc row
 * continues: the lifter chooses there, and the set recorded next goes into the
 * adopted row because [RecordState.sessionId] is already set -- the first-set
 * path is the only one that opens a row, and it is not taken. A plan row is
 * never left here; see [SessionResumePolicy.landing].
 *
 * THE SKIPPED-SET LIST, named rather than designed away. A continued
 * session's close writes only the skips taken on this visit
 * ([RecordState.skippedSets] starts empty on each visit and `endSession` stores
 * it as the row's list); the earlier visit's were in its memory and are gone,
 * and a slot the earlier visit skipped comes back as a slot to do.
 */
private fun resumedState(s: RecordState): RecordState {
    val offer = s.resumeOffer ?: return s
    val next = offer.nextOrderIdx
    return s.copy(resumeOffer = null, sessionId = offer.sessionId, setsCompleted = next, resumedAtOrderIdx = next)
}

/**
 * "Continue it" (#48; owner's ruling 2026-11-06, UX review rest F1, home-nav
 * F1, setup F1, reliability F3): a plan row goes straight back to its OWN plan
 * session, on the first planned set it holds no row for.
 *
 * It used to stop at SETUP, where the lifter picked a session again -- any
 * session, whose sets then went into this row -- and the plan's queue started
 * again at slot 0, so getting back to his place meant skipping sets he had
 * done (each skip exported as dropped work) or lifting them again. Now no
 * other session can be picked into the row: the queue is the row's own
 * session's, with every slot the row already holds a set for taken out by
 * [SessionResumePolicy.remainingSlots]. Something else is "Start a new one".
 *
 * Through the preview stage rather than straight to READY for one reason: the
 * body-weight prompt is drawn there, and [askOrStartSession] still asks it.
 * When it does not ask, the start is immediate and READY is the first frame
 * the lifter sees.
 *
 * The offer is cleared only once the queue is built, so the dialog stays up
 * (and modal) meanwhile: nothing else can be picked in that window, and a
 * second tap on Continue, or a Start a new one, finds a different offer and
 * this one gives way.
 *
 * A plan row with no slot left, or whose session is gone from the active
 * plan, is not adopted (focused review of batch1-resume, finding 1): adopted,
 * it would sit on SETUP open to any session. The offer is cleared as
 * "Start a new one" clears it and [RecordState.resumeNotice] says why.
 */
private fun CoroutineScope.continueOffered(
    repository: SessionRepository,
    state: MutableStateFlow<RecordState>,
    onStart: (PlanSessionDef) -> Unit,
) = launch {
    val offer = state.value.resumeOffer ?: return@launch
    // Recorded before anything else: whatever this lands on, a PREVIEW entry
    // must not then open a different preview on top of it.
    state.value = state.value.copy(resumeContinued = true)
    val planSession = offer.planSessionName?.let { name -> state.value.planSessions.firstOrNull { it.name == name } }
    val remaining = planSession?.let { resumedQueue(repository.flattenPlan(it), offer.storedSets) }.orEmpty()
    if (state.value.resumeOffer != offer) return@launch
    when (SessionResumePolicy.landing(offer.planSessionName, planSession != null, remaining.size)) {
        ResumeLanding.AD_HOC -> state.value = resumedState(state.value)
        // Not adopted: the offer goes exactly as "Start a new one" takes it,
        // the earlier row untouched, and SETUP says why.
        ResumeLanding.NEW_SESSION -> state.value = state.value.copy(
            resumeOffer = null,
            resumeNotice = offer.planSessionName?.let { SessionResumePolicy.newSessionNotice(it, planSession != null) },
        )
        ResumeLanding.PLAN_SESSION -> {
            val session = planSession ?: return@launch
            state.value = previewState(resumedState(state.value), session, remaining)
            askOrStartSession(state, session, System.currentTimeMillis(), onStart)
        }
    }
}

/**
 * [queue] with every slot [stored] already fills taken out, in plan order;
 * which slots those are is [SessionResumePolicy.remainingSlots]'s decision.
 *
 * The plan's own numbering stays on each slot, as it does after a skip, so the
 * set the lifter lands on still reads "Set 3 of 4". The "move the sensor" flag
 * is recomputed for the new neighbours, as SWITCH EXERCISE recomputes it, and
 * is off on the first slot, as it is on the first slot of any session.
 */
internal fun resumedQueue(queue: List<PlannedSlot>, stored: List<StoredSet>): List<PlannedSlot> {
    val kept = SessionResumePolicy.remainingSlots(queue.map { it.exercise.id }, stored).map { queue[it] }
    return kept.mapIndexed { i, slot ->
        slot.copy(isExerciseChange = i > 0 && kept[i - 1].exercise.id != slot.exercise.id)
    }
}

/**
 * The heart rate the close writes as the window after the last set; every
 * decision is [SessionResumePolicy.closeRestHr]'s (#48, #109). A free function
 * for [closedState]'s reason.
 */
private fun closeRestHrOf(s: RecordState, samples: List<HrSample>): List<HrSample> =
    SessionResumePolicy.closeRestHr(s.resumedAtOrderIdx, s.setsCompleted, samples)

/**
 * The state START SET on READY starts from, or null where READY may not start
 * a set while the close is where it is (#49, #333); every decision is
 * [RestControlPolicy]'s.
 *
 * READY is the second door to a set, beside `startNextSet` on the rest
 * screen. Both pass through `beginSet`, which asks this first, so the gate
 * holds whichever door was used; `startNextSet` has already applied the same
 * close rule through [startedNextSetState], and asking again finds nothing
 * left to change.
 */
internal fun readyStartState(s: RecordState): RecordState? {
    if (!RestControlPolicy.readyMayStartSet(s.sessionClose)) return null
    // What a failed close becomes once the lifter lifts on (#49), decided by
    // RestControlPolicy.closeOnNextSet as on the rest screen's door.
    val close = RestControlPolicy.closeOnNextSet(s.sessionClose)
    return s.copy(sessionClose = close, closeUnwritten = s.closeUnwritten.takeIf { close != SessionCloseState.NONE })
}

/**
 * The state a landed session close leaves behind. A free function for
 * [sessionOpeningOf]'s reason: `RecordViewModel` is what detekt's
 * `LargeClass` counts, and #333's close-state wiring had to be paid for.
 * Behaviour-preserving: the same fields, the same values.
 */
private fun closedState(s: RecordState): RecordState = s.copy(
    stage = Stage.FINISHED,
    sessionClose = SessionCloseState.NONE,
    closeUnwritten = null,
    // The skip lasted the session out and no longer applies (#181).
    // Cleared here rather than at the next start so the flag names
    // one session and cannot be read as a standing preference.
    bodyWeightPromptSkipped = false,
    // A refusal is a fact about a set that was never started, and
    // this session has no more sets. The dialog draws only on
    // READY -- the stage dispatch sends FINISHED to
    // `FinishedStage`, which never calls `BodyWeightRefusal` --
    // so this clear is defensive: it stops a flag about a set
    // that was never started from outliving the session that
    // refused it (#61).
    bodyWeightRequiredForSet = false,
)

/**
 * The same bake, applied to the set already current, when START is tapped on
 * READY.
 *
 * READY is drawn before the first set of a visit (a session's, or a continued
 * session's, #48) and it now carries the whole change-set dialog (#152),
 * because the owner's case is walking into a gym where every
 * squat rack is occupied: set one is exactly when rerouting matters. Three of
 * the four controls in that dialog wrote nothing that reached set one before
 * this function existed, and the failure was silent in the worst way -- the
 * control accepted the tap, the screen showed the new value, and `beginSet`
 * read past it:
 *
 *  - `beginSet` takes the rep target from `currentSlot.reps`, never
 *    `repsInput`, on a planned set.
 *  - It takes the tempo from `currentSlot.tempo`, never `statedTempo`, so the
 *    metronome, the voice guide and the compliance verdict all ran the plan's
 *    tempo while the screen showed the lifter's.
 *  - The hold seconds come from `currentSlot.durationS` through
 *    `currentTimedTargetS`.
 *
 * Only the load already worked, because `SetLoadPolicy.resolve` reads
 * `statedLoadKg` directly. From set two onwards all four have always worked,
 * because `startNextSet` runs [advancedState] first and the bake is what makes
 * them work. This is that same bake with the same arguments on the slot
 * `upcomingIndex` already names -- one rule reaching both screens, rather than
 * a second copy of it for the first set.
 *
 * Not merged into `beginSet`: `beginSet` is also the ad-hoc entry point, where
 * there is no slot to bake into and the typed fields are read directly.
 */
private fun startedFromReadyState(s: RecordState): RecordState {
    val slot = s.currentSlot
    val started = if (s.adHoc || slot == null) s else bakedState(s, slot, s.queueIndex)
    // What CANCEL SET puts back (UX review 2026-11-06, rest F2): the rest
    // screen where START NEXT SET already took it, else READY before the bake.
    return started.copy(cancelTo = s.cancelTo ?: s)
}

/**
 * The state CANCEL SET leaves behind, or null where it may not be taken
 * ([RecordState.mayCancelSet]); owner's ruling 2026-11-06, UX review rest F2.
 *
 * The screen the set was started from, put back: its stage (READY, or RESTING
 * between sets), its queue and position, so the slot is not consumed, the
 * lifter's statements as they stood before the bake, and every in-set field
 * as it was. Everything else -- the links, the heart rate, the settings, the
 * close -- is today's, because those moved on their own while the set ran.
 * A close the set start dropped stays dropped: `startNextSet` has already
 * discarded its frozen copy.
 *
 * The rest clock resumes from what was left less the seconds the set's clock
 * ran. A hold's prep runs before its clock, so those seconds are not taken
 * off and the rest reads a little long, which errs on the side the owner's
 * "rest is a minimum" ruling allows.
 *
 * Nothing is written: no set row, no stream, no skip. The capture is stopped
 * and its journal deleted by `RecordViewModel.cancelSet`.
 */
internal fun cancelledSetState(now: RecordState): RecordState? {
    val back = now.cancelTo?.takeIf { now.mayCancelSet } ?: return null
    return now.copy(
        stage = back.stage,
        queue = back.queue,
        queueIndex = back.queueIndex,
        loadInput = back.loadInput,
        statedLoadKg = back.statedLoadKg,
        statedTempo = back.statedTempo,
        statedReps = back.statedReps,
        statedDurationS = back.statedDurationS,
        statedSide = back.statedSide,
        repsInput = back.repsInput,
        durationInput = back.durationInput,
        tempoInput = back.tempoInput,
        armedRoster = back.armedRoster,
        setElapsedS = back.setElapsedS,
        live = back.live,
        manualSet = back.manualSet,
        manualReps = back.manualReps,
        sensorCounted = back.sensorCounted,
        sensorReps = back.sensorReps,
        liveCountWithheld = back.liveCountWithheld,
        liveTrackerDropped = back.liveTrackerDropped,
        guidedSet = back.guidedSet,
        guidedLabel = back.guidedLabel,
        guidedCountdown = back.guidedCountdown,
        guidedPhaseTotal = back.guidedPhaseTotal,
        guidedFinished = back.guidedFinished,
        leadInRunning = back.leadInRunning,
        repCallAtDriveEnd = back.repCallAtDriveEnd,
        explosiveUpStroke = back.explosiveUpStroke,
        explosiveDownStroke = back.explosiveDownStroke,
        restRemainingS = (back.restRemainingS - now.setElapsedS).coerceAtLeast(0),
        // Dropped so the countdown rebuilds a start that matches the seed above
        // (rest is a minimum: the cancelled set's seconds are not rest). Kept,
        // the original start would pull the first tick down by the lead-in and
        // could say a digit or "Rest over" a second after the cancel.
        restStartedAtMs = null,
        cancelTo = null,
    )
}

/**
 * The lifter's edits written into the slot the next START will run.
 *
 * One function for both entry points, because two copies of "which of the
 * plan's numbers does a statement displace" is two rules. [index] is
 * `upcomingIndex` at both call sites -- `queueIndex + 1` during rest,
 * `queueIndex` on READY -- and the stage becomes READY either way.
 */
private fun bakedState(s: RecordState, next: PlannedSlot, index: Int): RecordState {
    val edited = carriedValues(next, s)
    val queue = s.queue.toMutableList()
    queue[index] = edited
    return s.copy(queue = queue, queueIndex = index, stage = Stage.READY)
}

/**
 * [slot] with the lifter's standing statements written into the four values a
 * set is run with, and its frozen declarations untouched.
 *
 * Extracted from [bakedState] verbatim -- every argument is the same expression
 * over the same inputs, and nothing about what it computes moved. It is a
 * function of its own because a SECOND caller arrives with #177: an appended
 * set starts from what the lifter is standing on, which is exactly this, and
 * "what is standing" stated in two places is two rules that can disagree about
 * a load carried across a warm-up.
 */
private fun carriedValues(slot: PlannedSlot, s: RecordState): PlannedSlot {
    val next = slot
    return next.copy(
        loadKg =
        SetLoadPolicy.carriedIntoNextSet(
            declaredAddedKg = next.loadKg,
            statedAddedKg = s.statedLoadKg,
        ),
        // NOT behaviour-identical to the two `?:` expressions on main,
        // which read `s.repsInput.toIntOrNull() ?: next.reps` and
        // `s.durationInput.toIntOrNull() ?: next.durationS`. c1 moved those
        // verbatim into SetRepsPolicy; this commit changes what is handed
        // to them. The outcome coincides on a validated plan only because
        // the boxes are re-seeded from the very declaration they fall back
        // to, and PlanSetDef.validate requires exactly one of reps /
        // duration_s, so no slot the bake reads is countless.
        // The rule is SetRepsPolicy's now for the reason the load's is
        // SetLoadPolicy's: it is about to grow a boundary, and a rule that
        // grows in :app grows where no test on the CI path can reach it.
        // statedReps / statedDurationS, not the text boxes. The boxes are
        // re-seeded on every rest transition and hold a number whether or
        // not the lifter typed one; reading them here is the same mistake
        // #45 was for the load, where a seeded field was read back as a
        // statement the lifter never made. What displaces the plan's
        // declaration is a count the lifter actually gave, and nothing
        // else.
        //
        // plannedReps and plannedDurationS are deliberately not in this
        // copy: they stay frozen at the plan's declaration so restingState
        // can tell a prescribed change from a standing statement one set
        // later, and so the export can publish what was prescribed.
        reps =
        if (next.isTimed) {
            next.reps
        } else {
            SetRepsPolicy.carriedIntoNextSet(declaredReps = next.reps, statedReps = s.statedReps)
        },
        durationS =
        if (next.isTimed) {
            SetRepsPolicy.carriedDurationIntoNextSet(
                declaredDurationS = next.durationS,
                statedDurationS = s.statedDurationS,
            )
        } else {
            next.durationS
        },
        // statedTempo, not tempoInput. The text field is the ad-hoc
        // control and reading it here is how one exercise's tempo reached
        // the next: restingState seeded it from the set just finished
        // whenever the coming one declared none. What displaces the plan's
        // declaration now is a tempo the lifter actually set on the wheels
        // for THIS block, and nothing else.
        //
        // plannedTempo is deliberately not in this copy: it stays frozen at
        // the plan's declaration so restingState can tell a prescribed
        // tempo change from a standing adjustment one set later.
        tempo =
        TempoAdjustPolicy.carriedIntoNextSet(
            declaredTempo = next.tempo,
            adjustedTempo = s.statedTempo,
        ),
        // The lifter's choice of arm for THIS set, displacing the plan's
        // prescription where they made one. plannedSide is deliberately not in
        // this copy, for the reason every other frozen declaration is not: it
        // stays at what the plan asked for so the card can strike the change
        // and the export can publish both.
        side =
        SideChoicePolicy.carriedIntoNextSet(
            declaredSide = next.side,
            statedSide = s.statedSide,
        ),
    )
}

data class RecordState(
    val stage: Stage = Stage.SETUP,
    val planName: String? = null,
    val planSessionName: String? = null,
    val planSessions: List<PlanSessionDef> = emptyList(),
    val queue: List<PlannedSlot> = emptyList(),
    val queueIndex: Int = 0,
    val adHoc: Boolean = false,
    /**
     * What the exercise picker offers, the lifter's own lifts first: built by
     * `withPickerOptions` from [recentLifts] and [planSessions] through
     * `AdHocPicker.options`. The seeds alone until either has loaded.
     */
    val exerciseOptions: List<ExerciseDef> = ExerciseDef.SEED,
    /** The latest sessions' sets, newest session first, as the picker reads them; see `mirrorRecentLifts`. */
    val recentLifts: List<RecordedLift> = emptyList(),
    val selectedExerciseId: String = ExerciseDef.SEED.first().id,
    val loadInput: String = "60",
    /**
     * The added load the lifter has stated for the set now being set up, in kg,
     * and null when they have stated nothing for it.
     *
     * A different fact from [loadInput], which is one string reused across
     * every set of a session and holds a value from an earlier set until
     * something re-seeds it. This has no default that means anything and is
     * written only by [RecordViewModel.updateLoadInput] -- a keystroke -- or by
     * [SetLoadPolicy.standingStatedAddedKg] ruling on a rest transition that an
     * earlier keystroke still applies. Seeding the text does NOT set it, and
     * that separation is what makes a forgotten clear cost a stale string on
     * screen rather than a stale recorded load.
     */
    val statedLoadKg: Double? = null,
    val repsInput: String = "5",
    /**
     * The rep count the lifter has stated for the set now being set up, and
     * null when they have stated nothing for it.
     *
     * A different fact from [repsInput], exactly as [statedLoadKg] is a
     * different fact from [loadInput]: the text is one string reused across
     * every set of a session and re-seeded on every rest transition, while this
     * is written only by [RecordViewModel.updateRepsInput] -- a keystroke -- or
     * by [SetRepsPolicy.standingStatedReps] ruling that an earlier keystroke
     * still applies. Seeding the text does NOT set it. #174.
     */
    val statedReps: Int? = null,
    val durationInput: String = "60",
    /** The hold analogue of [statedReps], one target over. */
    val statedDurationS: Int? = null,
    /** Ad-hoc unilateral side: null (bilateral), "left", or "right". */
    val sideInput: String? = null,
    /**
     * The side the lifter has said the set now being set up will work, and null
     * when they have said nothing about it (#215).
     *
     * A different fact from [sideInput], which is the AD-HOC selector: that one
     * says which limb an unplanned set is for and is never read on a planned
     * set. This is a deviation from a prescription that exists, written only by
     * a tap of the change-next-set control.
     *
     * IT EXPIRES WITH THE SET IT WAS MADE FOR, which is where it parts company
     * with [statedLoadKg], [statedReps] and [statedTempo]: those stand across
     * the exercise block until the plan prescribes otherwise, and this is
     * cleared on every rest transition. A plan writes unilateral work one set
     * per side, so the plan's own order IS the alternation; a statement that
     * stood would flip every remaining set of the block onto one arm, which is
     * the opposite of what a lifter swapping arm order for ONE set asked for.
     */
    val statedSide: String? = null,
    /**
     * The statements that stood for the slot an off-plan set was put in front
     * of, held aside while that set is upcoming and given back when the slot
     * comes up again ([OffPlanHold], whole-release review). Null otherwise.
     */
    val heldStatements: HeldStatements? = null,
    /**
     * The AD-HOC tempo text field. A plan session neither draws it nor reads
     * it: its control is the digit steppers, and what they produce is
     * [statedTempo].
     */
    val tempoInput: String = "",
    /**
     * The tempo the lifter has set on the steppers for the set now being set up,
     * and null when they have set none.
     *
     * The tempo analogue of [statedLoadKg] and separate from [tempoInput] for
     * the reason given there: this has no default that means anything, is
     * written only by a tap of a stepper or by
     * [TempoAdjustPolicy.standingAdjustedTempo] ruling that an earlier tap
     * still applies, and cannot outlive the block it was made in. Seeding a
     * text field does not set it.
     *
     * It cannot hold a tempo the app will not run. Every value that reaches it
     * comes from [TempoAdjustPolicy.withDigit], which refuses anything four
     * single-character digits could not have drawn, and no value a digit takes
     * clears it.
     */
    val statedTempo: String? = null,
    val live: LiveSetState = LiveSetState(),
    /** Sensorless rep set: the lifter taps to count reps. */
    val manualSet: Boolean = false,
    val manualReps: Int = 0,
    /**
     * The SENSOR is counting the set in progress (#286): a rep-based lift with
     * no prescribed tempo and an IMU connected.
     *
     * `CountingPolicy.counterFor` decides it, frozen at [RecordViewModel.beginSet]
     * like everything else about a set's arming. It picks the in-set branch and
     * the START SET label, and it is the state in which a `+1 REP` tap is a
     * CORRECTION of the sensor's count rather than the count itself.
     *
     * Never true at the same time as [manualSet] or [guidedSet]: all three are
     * read off one [RepCounter].
     */
    val sensorCounted: Boolean = false,
    /**
     * The count a sensor-counted set stands at -- what the ring draws and what
     * the voice has just said, which are one number by construction (#252's
     * rule applied to the sensor's counter).
     *
     * The live counter's spoken total plus whatever the lifter has corrected it
     * by, through `RepCountPolicy.displayedCount`. NOT [live]'s `repCount`:
     * that is `StreamingSetTracker`'s own pairing rule over its own velocity,
     * and it is drawn nowhere.
     *
     * One sentence is DELETED rather than reworded -- *"what the app speaks and
     * records comes from the batch detector's rule instead"* -- because since
     * issue #301 a sensor-counted set is counted by a detector that shares no
     * rule with the batch detector and reads no velocity estimate:
     * `DriveImpulseCounter` from #301, `CycleRepCounter` since #305, and from
     * v0.2.3 `LockoutRepCounter` on a squat and `DriveImpulseCounter` again on
     * an explosive pull.
     *
     * 0 before the first call, which is the honest figure there: no drive has
     * been resolved yet.
     */
    val sensorReps: Int = 0,
    /**
     * True once the live count has been GIVEN UP for the rest of this set
     * (#280).
     *
     * A distinct state and not a [sensorReps] of 0: zero is a count, and a
     * lifter glancing at the ring reads it as a detector that has missed every
     * rep. [LiveCountReadout] is what the screen asks for every figure derived
     * from the count, so the number, the arc and the cadence line cannot
     * disagree about whether there is one.
     *
     * Set when [LiveFeedPolicy] moves the readout to the partner unit's stream
     * on a set whose declaration describes a MOUNT rather than the lift, and the
     * geometry of the unit now feeding is not one anything measured.
     * `LiveFallbackPolicy` is the rule. Cleared at the start of every set, and
     * cleared within one only by [saySensorCount] -- which after a withhold can
     * be reached by nothing but the lifter's own `+1 REP` tap, because the
     * tracker is gone. The ring then redraws a number the LIFTER stated, never
     * one the detector resolved.
     *
     * IT SAYS NOTHING ABOUT WHAT WAS RECORDED. Both buffers, both journals and
     * both archived raw streams are exactly what they would have been, and the
     * set's own figures still come from `AnalysedRolePolicy` and `SetAnalyzer`
     * over the whole set -- which the rest screen shows as it always did.
     */
    val liveCountWithheld: Boolean = false,
    /**
     * True once #280's fallback has DROPPED THE TRACKER for the rest of this
     * set: the second job [liveCountWithheld] used to do alone.
     *
     * The two part at the lifter's `+1 REP` tap. [saySensorCount] clears
     * [liveCountWithheld], because the ring may then draw the number the
     * lifter stated. It does not bring the tracker back: `live` stays the
     * empty `LiveSetState` the withhold published, so its velocity is the
     * reset 0.0 and its phase the reset IDLE. Read off the count's flag, the
     * velocity line drew `+0.00 m/s` again and the tempo ring "Ready" for the
     * rest of the set, after one tap. The figures read from `live` -- the
     * velocity line and the ring's caption -- read this instead.
     *
     * Set with [liveCountWithheld] and cleared only at the start of a set.
     */
    val liveTrackerDropped: Boolean = false,
    /**
     * The per-rep bars of a sensor-counted set: one entry per rep [sensorReps]
     * stands at, null for a rep with no figure (a `+1 REP` tap, or a call no
     * tracker run matched). `LiveRepFigures` builds it from the counter's own
     * calls, so the bars are as many as the number spoken. NOT [live]'s
     * `repMeanVelocities`, which the tracker's retired pairing rule fills
     * (UX review 2026-11-06, dsp-core F1).
     */
    val sensorRepFigures: List<RepFigure?> = emptyList(),
    /**
     * An explosive pull's live peak velocity and power per rep, the mean of
     * both units with their spread (`ExplosivePeakMeter`), one entry per rep
     * [sensorReps] stands at. NULL on every other set -- no meter runs there,
     * which is not the same as a rep with no figure.
     */
    val explosivePeaks: List<ExplosivePeak?>? = null,
    /** The mean over [explosivePeaks]' reps that have a figure, or null. */
    val explosivePeakAverage: ExplosivePeak? = null,
    /**
     * True on an explosive pull whose meter has a bar mass, so the headline
     * reads PEAK POWER in W from the START, and on a rep with no figure, rather
     * than switching unit with whatever the last rep happened to carry.
     */
    val explosivePowerExpected: Boolean = false,
    /**
     * What this set has said about its bar sensors going quiet, and whether
     * they are quiet now -- [SensorLossWatch.lost] draws the in-set banner
     * (UX review 2026-11-06, BLE F1). Cleared only at the start of a set.
     */
    val sensorLoss: SensorLossWatch = SensorLossWatch(),
    /** Active guided-cadence set: the app calls the tempo and counts the reps. */
    val guidedSet: Boolean = false,
    val guidedLabel: String = "",
    val guidedCountdown: Int = 0,
    val guidedPhaseTotal: Int = 1,
    /**
     * True while the lead-in before the set's own work is playing -- the prep
     * before a hold or a carry, and the identical prep before a guided
     * cadence.
     *
     * The set is recording and nothing it will be measured on has started:
     * [setElapsedS] is 0 and stays there until a hold's prep ends, and the
     * guide has called no stroke. A different question from [guidedSet], which
     * says whether a CADENCE follows the lead-in; a hold has none.
     *
     * One flag for both, and not two that must agree: the two windows are the
     * same fact about the set -- it has not begun -- and [setStarted] is the
     * only thing that reads it apart from the ring the prep draws.
     */
    val leadInRunning: Boolean = false,

    /**
     * True when THIS set's plan says the rep number at the end of each drive
     * rather than at the start of the rep (#266), so the prep countdown can say
     * so once.
     *
     * Read off the same [TempoSchedule] the runner is handed, at the moment the
     * set begins, rather than resolved a second time from the exercise: two
     * resolutions of one question are two facts that can disagree, and the way
     * they disagree is the screen promising a placement the voice does not use.
     *
     * False on every set that is not a guided cadence, including a hold and a
     * carry, because none of them has a rep number at all.
     */
    val repCallAtDriveEnd: Boolean = false,

    /**
     * True when THIS set's tempo writes `X` in digit 3, so the prep countdown
     * can name an explosive first drive in the word the voice will open on
     * (#264): `StartCuePolicy` shows `DRIVE` where it would show `UP`, on a
     * vertical lift that starts at the bottom with its drive up.
     *
     * Read off the same parsed tempo the runner's [TempoSchedule] is built
     * from, at the moment the set begins, for [repCallAtDriveEnd]'s reason:
     * a second parse of the slot's tempo string is a second fact that can
     * disagree with the voice.
     */
    val explosiveUpStroke: Boolean = false,

    /**
     * [explosiveUpStroke]'s sibling for digit 1, which plan schema 1.15
     * accepts as `X` so a lift whose drive moves DOWN can declare an
     * explosive drive (#258). Set at the same moment from the same parsed
     * tempo, for the same reason.
     */
    val explosiveDownStroke: Boolean = false,

    /** True once the voice guide has called the prescription all the way through. */
    val guidedFinished: Boolean = false,
    val setElapsedS: Int = 0,
    val hrBpm: Int? = null,
    /** Rolling HRV (RMSSD, ms) over the last ~2 minutes of beats. */
    val hrvMs: Int? = null,
    val lastFeedback: SetFeedback? = null,
    /**
     * The exercise the set just finished ran against, frozen with the rest of
     * the write.
     *
     * The id, not the display name [SetFeedback.exerciseName] carries: it is
     * compared against [selectedExerciseId] to decide whether a load corrected
     * on the rest screen may reach the set coming up on an ad-hoc session,
     * where there is no slot to compare against.
     */
    val lastSetExerciseId: String? = null,
    val restRemainingS: Int = 0,
    val restTotalS: Int = 0,
    /**
     * When the rest on screen started, the instant [restRemainingS] is counted
     * from (UX review 2026-11-06, rest F10). Null before the first rest, and
     * after a CANCEL SET, whose rest is re-seeded from the remainder instead
     * (see [cancelledSetState]); the countdown then rebuilds a matching start.
     */
    val restStartedAtMs: Long? = null,
    /** RPE the lifter picked for the just-finished set (rest screen), if any. */
    val lastSetRpe: Int? = null,
    /**
     * The effective failed verdict: what the lifter tapped OR the shortfall
     * derived from the count, exactly as it was stored with the set row.
     */
    val lastSetFailed: Boolean = false,
    /**
     * The lifter's own failure tap, kept apart from [lastSetFailed] so the rest
     * screen can tell a verdict the lifter gave from one the app derived.
     *
     * `SetRatingTracker` holds both facts and ORs them privately, so without
     * this field the two are indistinguishable downstream by construction, and
     * a screen that has to attribute one of them cannot. #140.
     */
    val lastSetTappedFailed: Boolean = false,
    val lastSetWarmup: Boolean = false,
    /**
     * Why the just-finished set ended, or null where nothing has been said
     * (#189).
     *
     * Null is the state a skip leaves behind as well as the state a set nobody
     * was asked about carries, and the two are deliberately not distinguished
     * on this screen: both mean there is no answer, and the row says so in
     * words either way. What IS distinguished is whether the page has already
     * been offered for this set, which is composable state in RecordScreen's
     * RestingStage and is deliberately not a field here: a skip stores
     * nothing, so the record has nothing to remember.
     */
    val lastSetLimiter: SetLimiter? = null,
    /** The lifter's own words, where [lastSetLimiter] is [SetLimiter.OTHER]. */
    val lastSetLimiterNote: String? = null,
    /**
     * The lifter's own statement about the just-finished set's purpose, or
     * null where they have not made one (#194).
     *
     * Beside [lastSetWarmup] and never instead of it: that field is what the
     * PLAN declared, frozen at the write, and `WarmupMarkPolicy` composes the
     * two. Null is silence and is not a quiet false -- it is the ordinary
     * state of every set on a declared plan.
     */
    val lastSetWarmupMark: Boolean? = null,
    val audioCues: Boolean = true,
    val imuConnected: Boolean = false,
    val imuConnecting: Boolean = false,
    val hrmConnected: Boolean = false,
    val hrmConnecting: Boolean = false,
    /** The dot and the SETUP advice both need the whole state, not just these booleans. */
    val imuState: ConnectionState = ConnectionState.Disconnected,
    val hrmState: ConnectionState = ConnectionState.Disconnected,
    /**
     * The prescribed sets the lifter has skipped in this session, in the order
     * they were dropped (#300).
     *
     * ON THE STATE and not in a field on [RecordViewModel], for
     * [removeSetTarget]'s reason one control over: the close reads it and
     * `skippedState` writes it, and a second copy beside the state is a copy
     * that survives exactly until the two disagree.
     *
     * HELD IN MEMORY UNTIL THE CLOSE, which is where the whole list is written
     * as one column -- and the exposure that buys, stated rather than excused.
     * A `sessions` row already exists at every skip: `SkipSetControl.target`
     * refuses `setIndexInExercise == 0`, so a set of the block has been
     * recorded before any skip is offered, and the list could be written at the
     * tap. It is not. It rides with `hrvRmssdMs` and the session rating, so a
     * session the process does not survive publishes no skips -- and those
     * holes read as the data loss this key was minted to rule out.
     */
    val skippedSets: List<SkippedSet> = emptyList(),
    val sessionId: Long? = null,
    val setsCompleted: Int = 0,
    /**
     * Where the set-end durable write has got to.
     *
     * Not the same fact as `endingSet`, which is set when the set ends and is
     * cleared only by the next `beginSet`, so it stays true for the whole of
     * RESTING. This one goes back to NONE the moment the write lands, which is
     * what Back needs to know: the stage is IN_SET for all three values.
     */
    val setWrite: SetWriteState = SetWriteState.NONE,
    /**
     * Where the close of the session has got to.
     *
     * Independent of [setWrite], not a fourth value on it. Both can be
     * outstanding at once in principle, and the record exit gate answers them
     * with separate parameters so that pair stays representable.
     *
     * Written by [SessionCloser] through `onSessionCloseState` -- IN_FLIGHT
     * when a close starts, FAILED or REST_UNSAVED when it comes back failed --
     * and put back to NONE by `onSessionClosed` when it lands, by
     * [startedNextSetState] when the lifter starts another set from the rest
     * screen over a FAILED close (#49, `RestControlPolicy.closeOnNextSet`), and
     * by [readyStartState] when they start one from READY over the same.
     * The list is of every writer; an earlier copy of this paragraph named
     * only the first two, and the third was added without it (#69's class,
     * named in review). So every branch
     * `RecordExitPolicy` and [RestControlPolicy] take on it is live. This
     * paragraph used to say nothing set it to anything but NONE yet; that went
     * false when the close moved to `appScope` and is corrected rather than
     * deleted (#69).
     *
     * Since #333 a failed close reports one of two states: FAILED where its
     * session write did not land, REST_UNSAVED where only the rest window
     * after the last set did not.
     */
    val sessionClose: SessionCloseState = SessionCloseState.NONE,
    /**
     * What a close that came back failed has not written (#333), or null while
     * no close has failed. Read by the unfinished-session prompt, whose words
     * are `SessionNotClosedCopy`'s; set and cleared with [sessionClose].
     */
    val closeUnwritten: UnwrittenClose? = null,
    /**
     * The open session an earlier visit left, while the "Continue this
     * session?" prompt is up (#48), or null. [SessionResumePolicy] decides
     * whether there is one to ask about.
     */
    val resumeOffer: LatestSession? = null,
    /**
     * True once the entry check behind [resumeOffer] has answered, whatever
     * it found. A PREVIEW entry waits for it ([homeEntryStep],
     * [com.macrophage.barspeed.model.PlanSessionAutoOpen]).
     */
    val resumeChecked: Boolean = false,
    /** True once "Continue it" was tapped on this visit; see [resumeChecked]. */
    val resumeContinued: Boolean = false,
    /**
     * The SETUP caption after "Continue it" found a plan row it could not
     * continue ([SessionResumePolicy.newSessionNotice]), or null.
     */
    val resumeNotice: String? = null,
    /**
     * The `orderIdx` this visit's first set takes, where the session was
     * continued from an earlier visit (#48), or null where it was started on
     * this one. Read by the close, whose HRV input covers only what this visit
     * received ([SessionResumePolicy.closeRrMs]) and whose final rest window
     * belongs to a set this visit recorded ([SessionResumePolicy.closeRestHr]).
     * One field for both, so "continued" and "where it was continued from"
     * cannot disagree.
     */
    val resumedAtOrderIdx: Int? = null,
    /**
     * The screen the set in progress was started from -- READY, or the rest
     * screen when START NEXT SET was the door -- for CANCEL SET to put back
     * (UX review 2026-11-06, rest F2), or null when no set is running.
     *
     * Taken by [startedNextSetState] and [startedFromReadyState] before either
     * advances or bakes the queue, cleared by [restingState] when the set is
     * written and by `beginSet`'s refusal, which starts no set. Its own
     * [cancelTo] is always null, so the snapshot never nests.
     */
    val cancelTo: RecordState? = null,
    /**
     * True once the lifter has tapped Finish session and before they have
     * answered or skipped the session rating (#159).
     *
     * The lifter's intent and nothing else. It does not gate the close, does
     * not gate any write, and is not a fourth value on [sessionClose]: what may
     * be drawn while it is true is [RestControlPolicy]'s decision, taken from
     * this and the close state together, so that the rating panel can only ever
     * appear where the finish control would have. Cleared by answering, by
     * skipping and by starting another set.
     */
    val askingSessionRpe: Boolean = false,
    val weightUnit: WeightUnit = WeightUnit.KG,
    /** Lifter body weight, the base load for pull-ups and dips; null until set. */
    val bodyWeightKg: Double? = null,
    /**
     * When [bodyWeightKg] was written, epoch millis, or null when the app does
     * not know -- a value carried over from a build that stored no date. Read
     * only by the start-of-session prompt (#181); nothing that records a set
     * consults it.
     */
    val bodyWeightSetAtMs: Long? = null,
    /**
     * The plan session being READ on [Stage.PREVIEW], before anything has been
     * started (#202). Null in every other stage.
     *
     * Held separately from [planSessionName], which is written by
     * `planSessionState` at the Start press and is what the record screen's
     * title and the stored session row read. Keeping the two apart is what
     * makes "a session is being looked at" and "a session is running"
     * different facts: nothing downstream of the preview can mistake a
     * previewed session for a started one by reading the name.
     */
    val previewSession: PlanSessionDef? = null,
    /**
     * The plan session waiting on the body-weight prompt, or null when nothing
     * is being asked.
     *
     * The session itself rather than a boolean, because the answer has to
     * start THAT session. Holding a flag and re-reading a selection would be
     * two facts about one intent.
     */
    val pendingBodyWeightSession: PlanSessionDef? = null,
    /**
     * The lifter has said "not now" to the body-weight prompt since the last
     * session closed. Nothing asks again until then (#181).
     */
    val bodyWeightPromptSkipped: Boolean = false,
    /**
     * A set was asked to start, the lifter's own body is its load, and no body
     * weight is stored -- so it did NOT start and the screen is asking for one
     * (#61).
     *
     * A refusal, not a prompt, and the two are deliberately different fields.
     * [bodyWeightPromptSkipped] silences the start-of-session ASK; nothing
     * silences this, because there is no answer it could take that would let
     * the app record a load it does not have. `RecordViewModel.beginSet`
     * writes it and refuses; `answerBodyWeightForSet` clears it.
     */
    val bodyWeightRequiredForSet: Boolean = false,
    /**
     * The lifter's prep adjustments, exercise id to seconds. Empty until the
     * settings flow first emits, which is why nothing here reads it directly --
     * [prepSecondsFor] falls back through the plan's declaration to the default.
     */
    val prepOverrides: Map<String, Int> = emptyMap(),
    /**
     * The second accelerometer's link, issue #156.
     *
     * [imuConnected] and [imuState] are NOT redefined to mean "any IMU" or
     * "all IMUs". They had four consumers between them -- the dot, the SETUP
     * advice, whether a set is sensor-counted, and the set journal's header,
     * which exists so that a capture of zero samples can be read correctly --
     * and the right answer differs per consumer, so one flag cannot serve both
     * sensors. These are separate fields. The third consumer reads
     * [sensorCanCount] since the owner's 2026-11-18 report, which asks this
     * link as well as the armed one; the other three are untouched.
     */
    val imuStateB: ConnectionState = ConnectionState.Disconnected,
    val imuConnectedB: Boolean = false,
    /**
     * When the analysed bar sensor last delivered a frame, or null while it
     * never has, and when its link was armed (#213).
     *
     * Beside [imuState] rather than folded into it, for the reason the second
     * link got its own fields rather than widening the first's:
     * [ConnectionState.Connected] means this app ISSUED a notification
     * subscribe, and these four are the only evidence anything came back. The
     * armed instants are a grace floor -- see `ArmedSilencePolicy` -- and not
     * a claim that a link was up at them.
     *
     * Read together with [imuStateB] and [imuFrameAtMsB] by
     * `ArmedSilencePolicy`'s two readings through [armedLinks], and never one
     * without the others.
     */
    val imuFrameAtMs: Long? = null,
    val imuFrameAtMsB: Long? = null,
    val imuArmedAtMs: Long = 0L,
    val imuArmedAtMsB: Long = 0L,
    /** Device address to role, as the lifter labelled them; see `SettingsStore.sensorRoles`. */
    val sensorRoles: Map<String, SensorRole> = emptyMap(),
    /** Every paired IMU address, and which of them the analysed link maintains. */
    val pairedImuAddresses: List<String> = emptyList(),
    val preferredImuAddress: String? = null,
    /**
     * Why the recording foreground service is not protecting this session,
     * or null while no refusal has been reported (#53).
     *
     * Mirrored from `RecordingHolds.foregroundFailure`, and drawn by
     * `RecordScreen` as a banner above every stage -- the field exists for
     * that banner and has no other reader. Null is "nothing has said it is
     * refused", not "protected": the start request and the service going
     * foreground are two steps, and between them nothing has reported.
     */
    val foregroundFailure: ForegroundStartFailure? = null,
    /**
     * Whether the speech engine can speak, and whether the media volume it
     * plays on was 0 at the last session or set start. Mirrored from
     * `VoiceCounter` by `mirrorVoiceHealth`; `VoiceHealth.warning` turns them
     * into the Record screen's one-line warning (UX review 2026-11-06, voice
     * F1 and F3).
     */
    val voiceStatus: VoiceStatus = VoiceStatus.STARTING,
    val mediaVolumeZero: Boolean = false,
    /**
     * The [roster] the set in progress was armed with, frozen by `inSetState`
     * when it began, or null before the session's first set.
     *
     * Not cleared between sets; [barRoster] is the one reader and it asks
     * whether a set is recording before using it (#171 item 3).
     */
    val armedRoster: SensorRoster? = null,
) {
    /**
     * What the top bar's sensor dots are drawn from: [armedRoster] while a set
     * records, [roster] otherwise. [SensorCapturePolicy.shownRoster] decides,
     * in `:core:model` where it is pinned.
     */
    val barRoster: SensorRoster get() = SensorCapturePolicy.shownRoster(roster, armedRoster, stage == Stage.IN_SET)

    val currentSlot: PlannedSlot? get() = queue.getOrNull(queueIndex)
    val nextSlot: PlannedSlot? get() = queue.getOrNull(queueIndex + 1)

    /**
     * The exercise the set being set up or recorded runs against.
     *
     * On the state rather than in [RecordViewModel] because the live readout
     * needs it too: the in-set tempo ring resolves which digit it is charging a
     * phase against, and it has to resolve that against the SAME lift
     * [RecordViewModel.beginSet] handed the tracker. Two statements of this
     * rule is one more than can be kept in agreement.
     */
    val currentExercise: ExerciseDef
        get() = currentSlot?.exercise ?: ExerciseDef.resolvedById(selectedExerciseId)

    /** Index of the first not-yet-done slot: during rating/rest the current one is already complete. */
    val upcomingIndex: Int
        get() = if (stage == Stage.RESTING) queueIndex + 1 else queueIndex

    /** The slot the next START will run: the current one, or the next during rest. */
    val upcomingSlot: PlannedSlot? get() = queue.getOrNull(upcomingIndex)

    /**
     * The appended set "Remove the set you added" would take, or null when
     * there is none (#206).
     *
     * On the state rather than in [RecordViewModel] because the SCREEN needs
     * it too: the control is drawn only when there is something to remove, and
     * it names the set it will take. Two statements of which set that is would
     * be one more than can be kept in agreement -- a button naming set 5 while
     * the tap removes set 4 is the same class of defect as #45.
     *
     * `isAddedSet` is projected explicitly here, and [AddSetSlotKey] takes it
     * without a default so this line cannot be forgotten.
     */
    val removeSetTarget: RemoveSetTarget?
        get() = if (adHoc) {
            null
        } else {
            RemoveSetControl.target(
                queue.map { AddSetSlotKey(it.exercise.id, it.setIndexInExercise, it.isAddedSet) },
                queueIndex = queueIndex,
                upcomingIndex = upcomingIndex,
            )
        }

    /**
     * The upcoming prescribed set "Skip Set N" would drop, or null when there
     * is none (#300).
     *
     * On the state for [removeSetTarget]'s reason, and it is the same hazard:
     * the control names the set it will take and the tap takes the set this
     * names, so there is one lookup and not two.
     *
     * ADHOC IS REFUSED HERE, as it is there. An ad-hoc session has no plan, so
     * it has no prescribed set to deviate from and nothing to skip -- the
     * projection below would be over a queue that does not exist.
     */
    val skipSetTarget: SkipSetTarget?
        get() = if (adHoc) {
            null
        } else {
            SkipSetControl.target(
                queue.map { AddSetSlotKey(it.exercise.id, it.setIndexInExercise, it.isAddedSet) },
                upcomingIndex = upcomingIndex,
            )
        }

    /**
     * The slot AFTER the one being set up, and null at the end of the queue.
     *
     * Read by the change-set dialog's captions and by nothing else: whether a
     * statement the lifter is making right now will outlive this set is a
     * question about the pair of slots the carry policies compare, so the
     * caption asks those policies about this slot and this one rather than
     * asserting a reach of its own (#174, #175).
     */
    val slotAfterUpcoming: PlannedSlot? get() = queue.getOrNull(upcomingIndex + 1)

    /** Which exercise's prep a control on screen is editing. */
    fun prepExerciseId(slot: PlannedSlot?): String = slot?.exercise?.id ?: currentExercise.id

    /**
     * The prep a set of [slot] will play: the lifter's stored adjustment, else
     * the plan's declaration, else the default.
     *
     * A function taking the slot rather than a property, because the screen and
     * [RecordViewModel.beginSet] ask about different slots -- the next one during
     * rest, the current one at START. The RULE is stated once, in
     * [LeadInPolicy.resolve]; only the subject differs.
     */
    fun prepSecondsFor(slot: PlannedSlot?): Int = LeadInPolicy.resolve(slot?.prepS, prepOverrides[prepExerciseId(slot)])

    /** What the plan prescribed for [slot]: its declaration, or the default. */
    fun plannedPrepSecondsFor(slot: PlannedSlot?): Int = LeadInPolicy.planned(slot?.prepS)

    /**
     * What a set beginning right now would be armed with.
     *
     * A property rather than a function taking a slot, since #198: the roster
     * is a fact about which units are PAIRED, how the lifter has labelled
     * them and which address is preferred -- it is handed those three and no
     * link state -- and no slot enters into it. Whether an armed link then
     * produces a stream is a
     * separate question this property does not answer.
     * `sensorCountFor`, `plannedSensorCountFor` and
     * `sensorExerciseId` stood beside a `rosterFor(slot)` here and are gone
     * with the count they resolved.
     *
     * Everything about which physical unit is which is decided by
     * [SensorCapturePolicy.roster] in `:core:model`, where a test runs on it.
     * This only hands it what it needs; the screen reads the answer to draw
     * the capture line and the second dot, and `beginSet` reads it again at
     * the moment the set starts, which is the only moment it is true.
     */
    /**
     * What each of this set's ARMED units is doing at [nowMs], with the
     * TOO_SOON grace floor taken from when its link was armed (#213).
     *
     * A function taking `nowMs` rather than a property, and that is forced:
     * the answer changes as time passes with no state change to drive a
     * recomposition, so the SCREEN ticks and passes the instant in. A property
     * reading the clock itself would answer correctly once and then hold a
     * stale answer for as long as nothing else moved.
     *
     * Empty on every one-sensor set, because [SensorRoster.analysed] is null
     * there and there is no armed role to report against. That is not the same
     * as nothing being said about such a set: [soleSilenceOver] answers the
     * same question about the one link, without a role (#224), and the card
     * draws from both.
     */
    fun armedDelivery(nowMs: Long): Map<SensorRole, ArmedDelivery> = ArmedSilencePolicy.liveDeliveryByRole(
        analysed = roster.analysed,
        secondary = roster.secondary,
        links = armedLinks(),
        nowMs = nowMs,
    )

    val roster: SensorRoster get() = SensorCapturePolicy.roster(
        pairedImuAddresses = pairedImuAddresses,
        preferredAddress = preferredImuAddress,
        roleByAddress = sensorRoles,
    )

    /**
     * True when the set coming up will play a prep -- a tempo'd lift, or a hold
     * or a carry. [LeadInPolicy.playsPrep], asked of the upcoming slot rather
     * than the current one, so the control on the rest screen is about the set
     * it sits above.
     */
    val upcomingPlaysPrep: Boolean
        get() {
            val slot = upcomingSlot
            val tempo = if (adHoc) tempoInput.ifBlank { null } else slot?.tempo
            return LeadInPolicy.playsPrep(
                hasTempo = tempo?.let { Tempo.parseOrNull(it) } != null,
                isTimed = slot?.isTimed ?: currentIsTimed,
                kind = (slot?.exercise ?: currentExercise).kind,
            )
        }

    /** Other exercises with sets still to do — offered when equipment is busy. */
    val exerciseChoices: List<ExerciseChoice>
        get() {
            if (adHoc) return emptyList()
            val remaining = queue.drop(upcomingIndex)
            val upcomingId = remaining.firstOrNull()?.exercise?.id ?: return emptyList()
            return remaining
                .groupBy { it.exercise.id }
                .filterKeys { it != upcomingId }
                .map { (id, slots) -> ExerciseChoice(id, slots.first().exercise.displayName, slots.size) }
        }

    /** True when the set being set up / recorded is duration-based (hold or carry). */
    val currentIsTimed: Boolean
        get() = currentSlot?.isTimed
            ?: (adHoc && exerciseOptions.firstOrNull { it.id == selectedExerciseId }?.isTimed == true)

    /** Target seconds for the current timed set. */
    val currentTimedTargetS: Int?
        get() = if (!currentIsTimed) null else currentSlot?.durationS ?: durationInput.toIntOrNull()

    /** Reps asked of the set in progress; ad-hoc sets use the typed target. */
    val currentTargetReps: Int?
        get() = if (adHoc) repsInput.toIntOrNull() else currentSlot?.reps

    /**
     * True once the set in progress has delivered what it was asked for — the
     * point at which rating the effort makes sense. Before it, the only honest
     * way out is to stop early, which is a failed set.
     *
     * Judged exactly where the count can be trusted, matching the auto-fail rule
     * in [RecordViewModel.endSet]: timed sets against the clock, voice-guided
     * sets against the guide, and hand-counted sets against the app's own rep
     * count. A sensor total is never trusted here — a low miscount would
     * otherwise leave a lifter who finished every rep with no way to end the set
     * except by logging it as a failure — and a set with no target has nothing
     * to fall short of. Since #286 that refusal covers the straight-reps set as
     * well as the explosive one: the sensor counts it, so nothing here judges
     * it, and the lifter ends it and rates it as they do an explosive set.
     */
    val setTargetMet: Boolean
        get() = when {
            // The same rule the set write applies, asked of the same function
            // rather than written out a second time here (#168): a threshold
            // stated twice is a threshold that can disagree with itself, and
            // this one decides which controls the lifter is offered while the
            // write decides whether the set is recorded as failed.
            currentIsTimed -> !TimedSetEndPolicy.fellShort(setElapsedS, currentTimedTargetS)
            // The guide finishing IS the set being done. Its rep count lands
            // before the closing cue is spoken -- one stroke early on a tempo
            // whose rep ends on its second stroke, and a stroke plus the
            // closing pause early on one that ends in a pause (#265) -- and a
            // guided set given no rep target never finishes on its own at all.
            guidedSet -> guidedFinished || currentTargetReps == null
            manualSet -> currentTargetReps?.let { manualReps >= it } ?: true
            else -> true
        }

    /**
     * Whether the app KNOWS the set in progress has delivered its
     * prescription -- and null where it cannot know at all (#186).
     *
     * A different question from [setTargetMet], and the difference is the
     * whole of why this exists. That one answers `true` wherever there is
     * nothing to fall short of, because its job is to decide which way OUT
     * sits beside the grid and a set with no target must not be pushed down
     * the failure path. This one has to distinguish "not finished yet" from
     * "nothing here can ever say it finished": the second is an ad-hoc hold
     * with no target, or a guided set the plan gave no rep count, and
     * `GuidedCadenceRunner` never calls `onFinished` on one of those at all.
     * Rendering that absence as `false` would withhold the effort grid for the
     * whole set and leave a tapped failure as the only exit.
     */
    val setComplete: Boolean?
        get() = SetCompletionPolicy.complete(
            timed = currentIsTimed,
            timedTargetS = currentTimedTargetS,
            elapsedS = setElapsedS,
            guided = guidedSet,
            targetReps = currentTargetReps,
            guidedFinished = guidedFinished,
        )

    /**
     * Whether the thing the set is JUDGED on has begun -- a hold's clock, a
     * guided set's cadence. On a guided set `setElapsedS` is already ticking
     * here, because `beginSet` starts the tick loop before the cadence's
     * lead-in; nothing records that figure on a guided set, and it is not what
     * this asks about.
     *
     * False for the whole lead-in, which is a window in which the set is
     * recording, nothing has been measured, and the question of how it went
     * has no answer at all -- not even "not yet".
     */
    val setStarted: Boolean
        get() = !leadInRunning

    /**
     * Whether CANCEL SET is drawn: a set is running, there is a screen to go
     * back to, and [SetCancelPolicy] says nothing it is measured on has
     * happened yet -- still in the lead-in, or no rep counted on a rep set.
     */
    val mayCancelSet: Boolean
        get() = stage == Stage.IN_SET && cancelTo != null &&
            SetCancelPolicy.mayCancel(currentIsTimed, leadInRunning, maxOf(manualReps, sensorReps))

    /**
     * Which completion signal, if any, the set in progress has -- the decision
     * [SetEndControlPolicy] gates on, made in `:core:model` where a test runs
     * on it every push rather than inside a composable nothing can reach.
     */
    val setEndKind: SetEndKind
        get() = SetEndKind.of(
            timed = currentIsTimed,
            explosive = currentExerciseKind == ExerciseKind.EXPLOSIVE,
            guided = guidedSet,
            // The same flag InSetStage routes on: a rep set that is neither
            // hand-counted nor guided is the one the SENSOR counts.
            handCounted = manualSet,
        )

    /**
     * What the movement in front of the lifter IS, for the set being set up or
     * recorded.
     *
     * The queue's slot where there is one, the ad-hoc picker's selection
     * otherwise, and DYNAMIC where neither has resolved yet. Read by
     * [setEndKind] and by the screen, which used to carry its own copy of
     * these three lines; two statements of "which exercise is this" can
     * disagree, and the one in the screen was unreachable by any test.
     *
     * NOT [currentExercise], whose fallback is a seed lookup by id: that one
     * answers a question about the exercise DEFINITION and invents an empty
     * definition rather than returning nothing, which would call a custom
     * timed exercise DYNAMIC.
     */
    val currentExerciseKind: ExerciseKind
        get() = currentSlot?.exercise?.kind
            ?: exerciseOptions.firstOrNull { it.id == selectedExerciseId }?.kind
            ?: ExerciseKind.DYNAMIC

    /**
     * Whether a sensor is there to count a set of [currentExercise] started
     * now: [CountingPolicy.sensorLinked], asked of the armed link, the second
     * labelled unit's link on a set armed for two, and the set's own geometry.
     *
     * Read by `beginSet` for the set's counter and its voice, and by the START
     * SET label, so the two read one answer about the sensor. The label still
     * takes the exercise's kind by its own fallbacks, which predates this.
     * [imuConnected] keeps meaning the armed link alone for its other readers,
     * the dot, the SETUP advice and the journal header (#156).
     */
    val sensorCanCount: Boolean
        get() = CountingPolicy.sensorLinked(
            armedConnected = imuConnected,
            partnerConnected = roster.secondary != null && imuConnectedB,
            mountSpecific = currentExercise.liftDirection().mountSpecific,
        )
}

/**
 * The three latches the in-set voice keeps, and the two calls that move them.
 *
 * At file scope rather than inside [RecordViewModel] for [liveFeedOf]'s
 * reason: detekt's `LargeClass` counts that class against a default of 600 and
 * this branch put it over. Moving these five declarations out is what brought
 * it back under.
 *
 * The DECISION is [VoiceMilestonePolicy]'s, in `:core:model` where a test runs
 * on it. What is left here is the latches and the call to [speak].
 *
 * THE AUDIO-CUES GATE IS THE CALLER'S. Both entry points below are asked only
 * where cues are on, so a set recorded with the voice off leaves every latch
 * where it was -- which is what the two functions in [RecordViewModel] did
 * before this class took them.
 */
/**
 * The sensor's rep count for ONE set: the caller, what it has called, and what
 * the lifter has corrected it by (#145, #286).
 *
 * Outside [RecordViewModel] for the reason [VoiceMilestones] below is:
 * detekt's `LargeClass` counts that class against a default of 600, and this
 * cluster is four fields and two decisions that say nothing about recording.
 * Nothing here touches state, the journal or the voice -- the view model does
 * that with the number this returns.
 *
 * WHICH DETECTOR IT HOLDS IS NOT DECIDED HERE. `LiveRepCounters.forCounted`
 * builds it from `LiveCounterPolicy`'s answer for the set's `RepCounter`, so
 * this class holds a `LiveRepCounter` and the choice between the detectors
 * in `:core:dsp` is one row of a `when` in `:core:model` with a test on it
 * (#301). Before that seam existed this constructed a `LiveRepCaller` directly
 * and an `if` in `beginSet` decided whether to construct one at all.
 *
 * `LiveRepCaller`, the counter a sensor-counted set used from #286, applies
 * `RepSegmenter`'s own pairing rule to the velocity `StreamingSetTracker`
 * publishes, so its number comes from the BATCH detector's rule over a causal
 * estimate rather than from the tracker's second statement of that rule.
 * `LiveRepCall`'s KDoc states what is and is not shared between the two.
 *
 * THE SAMPLES IT SEES are whichever stream [LiveFeedPolicy.feedsTracker] has
 * latched (#210), so on a dual-sensor set where the armed unit falls behind
 * mid-set this count is made across a change of unit and the counter is
 * not reset at the switch; `sensors.analysedFellBack` on the exported row is
 * the only thing that says so.
 *
 * EXCEPT ON A BARBELL'S EXPLOSIVE PULL THAT DECLARES NO MOUNT, which counts
 * from BOTH units (owner, 2026-12-06): `LiveRepCounters.bothUnits` builds an
 * `ExplosivePullCounter`, [feedUnit] hands it every frame of each unit
 * whichever stream is latched, and [counter] stays null so the latched
 * stream counts nothing a second time. One unit streaming -- one armed, or
 * the other silent -- is that unit's count alone.
 */
private class SensorRepCounter {
    private var counter: LiveRepCounter? = null

    /** One bar per rep [shown] stands at; see [RecordState.sensorRepFigures]. */
    private val bars = LiveRepFigures()

    /** The bars, read after every change to the count. */
    val figures: List<RepFigure?>
        get() = bars.figures

    /** What the detector has called, 0 before the first rep and after a reset. */
    var called = 0
        private set

    /**
     * How many reps the lifter has added with `+1 REP` during this set.
     *
     * An OFFSET rather than a replacement, `RepCountPolicy.correctedCount`'s
     * rule: the detector goes on counting behind the correction, so a lifter
     * who adds the rep it missed at three still reads six when it has called
     * five. Non-zero is also what makes the stored count the LIFTER's, which
     * the export publishes as `corrected`.
     */
    var correctionDelta = 0
        private set

    /**
     * Arm for a set the sensor counts, or DISARM for one it does not.
     *
     * `LiveRepCounters.bothUnits` decides first whether the set is counted
     * from both units; where it is not, `LiveRepCounters.forCounted` decides
     * whether a live counter runs on a set with this [RepCounter] at all, and
     * which detector it is. Both come through `LiveRepCounters.forSet`, which
     * is pinned never to return both. Both null is a set with another counter,
     * and it clears the figures as well as the counter -- a count left over
     * from the last set would be read by [endSet]'s frozen write as this one's.
     *
     * [direction] is passed on every set, counted or not. It is the geometry the
     * tracker beside this was built from, so a counter that does get built reads
     * the same lift; on a set nothing counts it is simply unused.
     */
    fun begin(setCounter: RepCounter, direction: LiftDirection, barMassKg: Double?) {
        val counters = LiveRepCounters.forSet(setCounter, direction, barMassKg)
        bothUnits = counters.bothUnits
        counter = counters.single
        called = 0
        correctionDelta = 0
        bars.clear()
        meter = bothUnits?.meter
            ?: if (counter != null && direction.explosivePull) ExplosivePeakMeter(direction, barMassKg) else null
    }

    /**
     * The two-unit counter of a barbell's explosive pull that declares no
     * mount, or null; see the class KDoc. Where set, it owns [meter] and tells it of each
     * counted rep itself.
     */
    private var bothUnits: ExplosivePullCounter? = null

    /**
     * Live peak velocity and power per rep on an explosive pull the sensor
     * counts, from both units (owner, 2026-12-04); null on every other set.
     */
    private var meter: ExplosivePeakMeter? = null

    /** [meter]'s figures, one per rep [shown] stands at, or null with no meter. */
    val peaks: List<ExplosivePeak?>?
        get() = meter?.figures

    /** [meter]'s mean over the reps with a figure. */
    val peakAverage: ExplosivePeak?
        get() = meter?.average

    /** Whether this set's meter has a bar mass and so will show power. */
    val measuresPower: Boolean
        get() = meter?.measuresPower == true

    /** [meter]'s figures for the set's record, or null with no meter. */
    val recordedPeaks: List<LivePeak>?
        get() = meter?.recorded()

    /**
     * What one frame of unit [unit] (0 armed, 1 the other) did beyond the
     * latched stream: [say] the count to say where the two-unit counter
     * counted a rep, and [peaksChanged] where a peak figure may have changed.
     */
    class UnitFed(val say: Int?, val peaksChanged: Boolean)

    /**
     * One frame of unit [unit] to the two-unit counter where there is one, and
     * otherwise to [meter] alone. [counts] is false where the sensor's voice
     * does not run on this set, so the frame is measured and nothing counted --
     * the gate the latched stream's count sits behind in `feedTracker`.
     */
    fun feedUnit(unit: Int, sample: ImuSample, counts: Boolean): UnitFed {
        val both = bothUnits ?: return UnitFed(null, meter?.feed(unit, sample) == true)
        val fed = both.feed(unit, sample, counts)
        val call = fed.call as? RepCall.Speak ?: return UnitFed(null, fed.peaksChanged)
        called = call.count
        bars.onCall(call, fed.runs)
        return UnitFed(shown(), fed.peaksChanged)
    }

    /**
     * Rebuild the detector for a new geometry mid-set, and report the count the
     * set now stands at (#280).
     *
     * WHAT IS DISCARDED is the detector and its own count; what is KEPT is
     * [correctionDelta], because that is the lifter's statement and nothing
     * about the sensor's mounting makes it wrong. Wiping it would delete a `+1
     * REP` tap the lifter had already made and heard.
     *
     * The discarded count is whatever the detector had called off the unit that
     * stopped feeding, which the switch's own condition bounds at fewer than
     * `SensorCapturePolicy.MIN_ANALYSABLE_FRAMES` frames. It is written as a
     * reset rather than relied on as a no-op: nothing here measures what a live
     * detector calls in seven frames, and the honest form is to not depend on
     * it.
     *
     * A null [setCounter] cannot reach here -- the caller only rebuilds where a
     * tracker was running -- but [begin]'s own rule is reused rather than
     * restated, so a set with no live counter rebuilds to no live counter.
     *
     * A set counted from both units is left as it is. It cannot reach here
     * either: a rebuild needs a declared stack mount, and [bothUnits] is only
     * built where the lift declares none. Were it reached, building a
     * [counter] beside [bothUnits] would count every rep twice.
     */
    fun rebuild(setCounter: RepCounter, direction: LiftDirection): Int {
        if (bothUnits != null) return shown()
        counter = LiveRepCounters.forCounted(setCounter, direction)
        called = 0
        bars.onRebuild()
        meter?.onRebuild()
        return shown()
    }

    /**
     * One published sample. The count to SAY where the detector called a rep,
     * and null where it said nothing -- which is every sample but one per rep,
     * and every sample of a set nothing is counting.
     */
    fun feed(live: LiveSetState, timestampMs: Long, tracker: StreamingSetTracker): Int? {
        val call = counter?.feed(live, timestampMs) ?: return null
        if (call !is RepCall.Speak) return null
        called = call.count
        bars.onCall(call, tracker.recentDriveRuns)
        meter?.onCall(call.count, call.atTimestampMs)
        return shown()
    }

    /** One `+1 REP` tap: the count the set now stands at. */
    fun correct(): Int {
        correctionDelta += 1
        bars.onCorrection()
        meter?.onCorrection()
        return shown()
    }

    private fun shown(): Int = RepCountPolicy.displayedCount(
        counter = RepCounter.SENSOR,
        tally = 0,
        liveCount = called,
        correctionDelta = correctionDelta,
    )
}

private class VoiceMilestones(private val speak: (List<String>) -> Unit) {
    private var announceReps = false
    private var plannedReps: Int? = null
    private var milestones = VoiceMilestonePolicy.Milestones.CALLS_SET_OVER
    private var countedPhase: Phase = Phase.IDLE
    private var spokenSecond = 0
    private var announcedRep = 0

    /** Clear every latch for a new set, and take the set's own three facts. */
    fun startSet(announceReps: Boolean, plannedReps: Int?, milestones: VoiceMilestonePolicy.Milestones) {
        this.announceReps = announceReps
        this.plannedReps = plannedReps
        this.milestones = milestones
        countedPhase = Phase.IDLE
        spokenSecond = 0
        announcedRep = 0
    }

    /**
     * One live frame's TEMPO COUNT: the bare digits through a detected phase.
     *
     * `onLive(phase, elapsedS, repCount)` stood here and did this and then
     * called [announceRep]. Split by #286, because the two are now asked on
     * different sets: the digits only where a tempo was prescribed with nothing
     * to play it, and the rep call from the live rep caller's count rather than
     * from the tracker's. A caller that wants both asks for both.
     */
    fun onPhase(phase: Phase, elapsedS: Double) {
        val next = VoiceMilestonePolicy.phaseCount(phase, elapsedS, countedPhase, spokenSecond)
        countedPhase = next.phase
        spokenSecond = next.second
        next.speak?.let { speak(listOf(it)) }
    }

    /**
     * Voice at each lockout: "Rep N" as reps complete, and at and just before
     * the planned count whatever [VoiceMilestonePolicy.repMilestone] says for
     * this set's [milestones]. Reached from the live frame above and from the
     * manual tap.
     *
     * [then], where given, is said straight after the call in the same
     * utterance and written as its own row; it is said only where the call
     * itself is.
     */
    fun announceRep(repCount: Int, then: String? = null) {
        if (!announceReps) return
        val cue = VoiceMilestonePolicy.repMilestone(repCount, announcedRep, plannedReps, milestones) ?: return
        announcedRep = repCount
        speak(listOfNotNull(cue, then))
    }
}

class RecordViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as LiftingApp).container
    private val autoConnect = container.autoConnect
    private val sessionRepository = container.sessionRepository

    private val stateFlow = MutableStateFlow(RecordState())
    val state: StateFlow<RecordState> = stateFlow

    private val imuBuffer = mutableListOf<ImuSample>()

    /**
     * The capture from the accelerometer that is not the ARMED one (#156).
     *
     * [imuBuffer] is the ARMED unit's capture -- the stream of whichever
     * address the preference names -- and since #207 that is not always the
     * stream the figures come from: where the armed unit delivered too few
     * frames to analyse and this one delivered enough, [armedCaptureOf] points the analysis here and
     * [RecordedSensors.analysedFellBack] records the move. This one is filled
     * by a collector that reaches the buffer and the journal and nothing else.
     */
    private val imuBufferB = mutableListOf<ImuSample>()
    private val hrBuffer = mutableListOf<HrSample>()

    /**
     * Heart rate belonging to a REST rather than to a set: the READY window
     * before the first set, and every rest window after one. Issue #90.
     *
     * Not "while no set is running", which is what this said until #178 and is
     * no longer true. A rest starts when the set was CALLED OVER, and a guided
     * set goes on recording after that -- 53.06 s after it on one measured set
     * -- so at each freeze this buffer is seeded with the tail of the set's own
     * capture from that instant, by `RestClockPolicy.restWindowSeed`. Those
     * samples arrived while a set WAS running and are rest all the same. They
     * are COPIED, not moved: the set's `hrm` stream still holds them.
     *
     * RAW. These are the notifications as received, duplicates and all, taken
     * from the sample the collector was handed rather than from the
     * de-duplicated beats it derives beside them. Issue #81 removes re-sent
     * intervals from the two ANALYSIS accumulators and deliberately leaves
     * every raw capture untouched; this is a raw capture. Storing the
     * de-duplicated form here would look entirely plausible and would destroy
     * the only data anyone could use to measure #81's cost at resting rates.
     *
     * Cleared when the set that carries it is frozen for writing, not when the
     * next one begins: a window belongs to the set that FOLLOWS it, except the
     * last, which the session close writes onto the set BEFORE it (#109).
     */
    private val restHrBuffer = mutableListOf<HrSample>()

    /** Spoken cues this set, epoch-ms stamped for IMU cross-reference in exports. */
    private val cueBuffer = mutableListOf<VoiceCue>()
    private var tracker: StreamingSetTracker? = null
    private var collectJob: Job? = null
    private var collectJobB: Job? = null

    /**
     * What the set in progress was armed with, frozen at [beginSet].
     *
     * Read at the moment the set starts and not again, because that is the
     * only moment it is true: the lifter can label a device or forget one
     * mid-session, and a set already recording must be stored as the thing it
     * was armed as.
     *
     * NOT CLEARED BETWEEN SETS (#171). Both fields are assigned at every
     * [beginSet] and nothing resets them, so from the end of one set to the
     * start of the next they still hold the set just ended. This KDoc said
     * "Null between sets." through three review rounds of #156 and it was
     * never true. What keeps a stale value from deciding anything is that
     * [endSet] cancels both collectors before anything else, and
     * [onSample], [onSecondarySample] and [liveFeedNow] -- the readers
     * besides `endSet`'s own `captureAt` -- run only from those collectors.
     * [armedSensors] IS null on an ordinary one-sensor set, because
     * [SensorCapturePolicy.recorded] returns null there; that null is the
     * set's answer, not the between-sets state.
     */
    private var armedSensors: RecordedSensors? = null
    private var armedSecondaryRole: SensorRole? = null

    /** Which role's samples are reaching the tracker, this set: [liveFeedOf] (#210). */
    private var liveFedBy: SensorRole? = null

    /**
     * The geometry this set's live tracker was built from, frozen at [beginSet]
     * (#280).
     *
     * Frozen for [armedSensors]' reason and for one more: it is the declaration
     * a fallback has to be judged against, and re-reading
     * `currentExercise.liftDirection()` at the switch would read whatever the
     * screen's selection says at that instant rather than what this set was
     * armed as.
     *
     * Null only before the session's first set. Like [armedSensors] it is
     * assigned at every [beginSet] and never reset, so between sets it holds
     * the set just ended (#171: this KDoc said "Null between sets" and
     * credited that null with making [applyLiveFallback] a no-op outside a
     * set; neither was true). What actually keeps a frame from reaching
     * [applyLiveFallback] between sets is [endSet] cancelling both collectors,
     * which are the only callers of [liveFeedNow].
     */
    private var liveDirection: LiftDirection? = null
    private var hrJob: Job? = null
    private var tickJob: Job? = null
    private var restJob: Job? = null
    private var guidedCadence: GuidedCadenceRunner? = null
    private var setStartedAtMs = 0L

    /**
     * When the set's own clock started, or null while it has not started.
     *
     * Distinct from [setStartedAtMs], which is when RECORDING started and is the
     * set journal's t0. Which of the two a figure is measured from is
     * [SetClockPolicy]'s decision, not this file's.
     */
    private var clockStartedAtMs: Long? = null

    /**
     * When this set's WORK began -- the instant its prep ended -- or null
     * where the set has none (#185).
     *
     * A second field beside [clockStartedAtMs] rather than a reuse of it,
     * because the two are the same instant on a TIMED set and different ones
     * everywhere else: a cued set starts its clock at the tap and begins its
     * work when the cadence's first stroke is called. Folding them would make
     * "the set was ended while its prep was still running" unrepresentable on a
     * cued set -- the clock instant would equal the tap, and a zero-length
     * window would be published for a prep that in fact never finished.
     *
     * Reset per set in [beginSet]. `PrepWindowPolicy` refuses a value earlier
     * than the tap as well, so a stale one cannot become a window; that rule is
     * in `:core:model` where a test reaches it, and this reset is not it.
     */
    private var workStartedAtMs: Long? = null

    /** Which prep the set in progress played; frozen at [beginSet] for [endSet]. */
    private var prepCaseForSet: PrepCase = PrepCase.NONE

    /**
     * The set in progress is ending because its clock reached the planned
     * duration, not because the lifter ended it.
     *
     * Set by [startSetTimer] on the tick [TimedSetEndPolicy.endsNow] answers
     * for, immediately before it calls [endSet], and cleared at [beginSet].
     * [endSet] reads it to decide which figure the set records: the
     * prescription for an end the app timed, the measurement for one the
     * lifter made. Written from the tick coroutine and read in [endSet], both
     * on the main dispatcher, as every other field here is.
     */
    private var autoEndedSet = false

    /** When this session began, for grouping a session's captures on disk. */
    private var sessionStartedAtMs = 0L

    /**
     * The set being performed right now, on disk.
     *
     * Null when no set is running, or when the disk refused to open one. It
     * outlives [endSet] deliberately: the set being over and the set being
     * stored are a whole durable write apart, and this is what covers that gap.
     */
    private var journal: SetJournal? = null
    private val ratings = SetRatingTracker(sessionRepository, correctionFailed())

    /**
     * The effort grid is seven separately clickable tiles, and finishing a set
     * takes a few hundred ms (analysis, then gzipping the whole sample stream).
     * Two fingers landing on two tiles would otherwise run endSet twice, which
     * starts two sessions and writes the same set twice.
     */
    private var endingSet = false

    /**
     * The set-end write's frozen input, kept until that write lands so a failed
     * one can be retried from exactly what the lifter finished.
     */
    private var pendingWrite: PendingSetWrite? = null

    /**
     * The prep prescribed for the set in progress, and the prep that played.
     * Both null on a set that played none.
     *
     * Held here for the same reason `plannedRepsForSet` is: the value is decided
     * at [beginSet], when the set's guided-ness is known, and is needed at
     * [endSet], which is a different call with different state in front of it.
     */
    private var plannedPrepSForSet: Int? = null
    private var prepSForSet: Int? = null

    /**
     * The row id the set-end write already obtained, or null if it has not got
     * that far. A retry that ignored this would insert the set a second time,
     * under the same orderIdx, with its own copy of the gzipped stream, and
     * nothing in the app can delete a set row.
     */
    private var writtenSetId: Long? = null

    /**
     * Why the foreground service is running, for the whole process.
     *
     * Not a field of this ViewModel's own, and that is the point: the question
     * it answers is asked in [onCleared], as this instance is being destroyed,
     * about work that outlives it.
     */
    private val holds = container.recordingHolds

    /** Closing the session, on the scope this screen going away cannot cancel. */
    private val closer = SessionCloser(sessionRepository, container.appScope, holds)

    /** All R-R intervals seen during the active session (sets + rests) for session HRV. */
    private val sessionRrMs = mutableListOf<Double>()

    /** Recent beats only, for the live rolling HRV readout. */
    private val recentRrMs = ArrayDeque<Double>()

    /**
     * The last heart-rate notification that carried R-R intervals, at any stage.
     *
     * [RrIngest] needs it to tell a notification that brought a new beat from
     * one re-sending the last. Deliberately NOT cleared when a session starts:
     * a beat that completed before the session began is not new merely because
     * [sessionRrMs] is.
     *
     * Nor cleared across a dropout, and that is right rather than merely
     * tolerable. A strap that has lost contact holds its last value and keeps
     * re-sending it -- which is why the unworn capture collapses from 46, 91
     * and 91 intervals to 1, 1 and 6. Resetting on reconnect would let the
     * first notification back count a beat the strap had already reported.
     *
     * Advanced through [RrIngest.nextPrevious] rather than assigned here, so
     * the one rule about when the reference moves has one implementation. This
     * one is reached by no test on the CI path.
     */
    private var lastHrSample: HrSample? = null

    // Made now whatever the cue toggle says (UX review 2026-11-06, voice F8): the engine binds
    // asynchronously, so a voice first made at a tempo set's START lost its opening words.
    private var voice: VoiceCounter? = VoiceCounter(app)

    // One utterance for a rep call and the peak power after it: the engine
    // speaks with QUEUE_FLUSH, so a second utterance would cut the call off.
    private val milestones = VoiceMilestones { speakCues(it, it.joinToString(", ")) }
    private var plannedRepsForSet: Int? = null

    /**
     * Whether the SENSOR-driven counter may speak on the set in progress.
     *
     * `SetVoicePolicy.guidesFor` in `:core:model` decides it, frozen here at
     * [beginSet] as everything else about a set's arming is. It used to be
     * `!manualSet`, read out of the state at every arriving sample -- and that
     * flag also picks the UI branch, the counter completion is judged against
     * and whether a rep tap is accepted, so one variable answered four
     * questions and was wrong for this one on every timed set (#217).
     */
    private var sensorVoiceRuns = false

    /**
     * Who counts the set in progress (#286), frozen at [beginSet].
     *
     * Read after the set by [endSet] to decide which figures the row is written
     * with, and by [addManualRep] to decide what a tap means. Frozen rather than
     * re-derived for the reason the armed sensors are: the lifter can label or
     * forget a device mid-session, and a tap landing after that must not mean
     * something different from every tap before it.
     */
    private var setCounter: RepCounter = RepCounter.MANUAL

    /** The sensor's count for the set in progress; see [SensorRepCounter]. */
    private val sensorCounter = SensorRepCounter()

    /**
     * Whether the sensor's voice counts the SECONDS of each phase as well as
     * calling the reps.
     *
     * True only on a set PRESCRIBED a tempo with nothing to play it -- an
     * explosive lift carrying a tempo string, which `LeadInPolicy.prepCase`
     * gives no cadence. There the digits are the only tempo feedback there is.
     *
     * False on a straight-reps set, and that is a decision rather than an
     * omission: with no tempo prescribed there is nothing for a per-second
     * digit to be measured against, and a lifter hearing "one, two, three"
     * through a pull and then "Rep 4" is hearing two counters at once. What
     * that sounds like in a gym is a [Field] question nothing here can answer,
     * so the app does not create it.
     */
    private var sensorSpeaksPhaseSeconds = false

    init {
        viewModelScope.mirrorLinkStates(autoConnect, stateFlow)
        viewModelScope.holdBatteryDuringSets(autoConnect, stateFlow)
        // A refused foreground start is reported by the service, which no
        // ViewModel owns, so it reaches the screen through the process-wide
        // holds rather than through beginSet's return (#53).
        viewModelScope.launch {
            holds.foregroundFailure.collect { stateFlow.value = stateFlow.value.copy(foregroundFailure = it) }
        }
        viewModelScope.offerResume(sessionRepository, holds, stateFlow)
        viewModelScope.launch {
            container.planRepository.activePlan.collect { entity ->
                stateFlow.value = activePlanState(stateFlow.value, entity?.let { container.planRepository.decode(it) })
            }
        }
        viewModelScope.mirrorRecentLifts(sessionRepository, stateFlow)
        // Passive HR display even outside sets; R-R intervals feed the HRV readouts.
        viewModelScope.launch {
            autoConnect.hrSamples.collect { hr ->
                // Which beats this notification brought, decided in :core:hrm
                // where a test can reach the rule. This strap re-sends its last
                // completed R-R when no beat has arrived (#81), and counting
                // those again deflates every HRV the app publishes.
                val beats = RrIngest.newBeats(lastHrSample, hr)
                lastHrSample = RrIngest.nextPrevious(lastHrSample, hr)
                // The raw notification, not `beats`. This buffer is a capture,
                // not an analysis, and the de-duplication above must not reach
                // it -- see restHrBuffer's own note. This collector runs at
                // every stage; the in-set collector below owns IN_SET, so the
                // guard here is what keeps the two captures disjoint.
                if (stateFlow.value.stage in setOf(Stage.READY, Stage.RESTING)) restHrBuffer += hr
                if (beats.isNotEmpty()) {
                    recentRrMs.addAll(beats)
                    while (recentRrMs.size > ROLLING_HRV_BEATS) recentRrMs.removeFirst()
                    val inSession =
                        stateFlow.value.stage in setOf(Stage.READY, Stage.IN_SET, Stage.RESTING)
                    if (inSession) sessionRrMs += beats
                }
                stateFlow.value =
                    stateFlow.value.copy(
                        hrBpm = hr.bpm,
                        hrvMs = Hrv.rmssdMs(recentRrMs.toList())?.toInt(),
                    )
            }
        }
        viewModelScope.launch {
            container.settings.weightUnit.collect { unit ->
                // Every decision is [unitChangedState]'s, including the load
                // field's -- the chip is a display action and must not change
                // what the set records (#77).
                stateFlow.value = unitChangedState(stateFlow.value, unit)
            }
        }
        viewModelScope.mirrorBodyWeight(container.settings, stateFlow)
        viewModelScope.mirrorPrepOverrides(container.settings, stateFlow)
        viewModelScope.mirrorVoiceHealth(voice, stateFlow)
        viewModelScope.mirrorSensorSettings(container.settings, container.deviceRegistry, stateFlow) { address ->
            autoConnect.setSecondaryImuAddress(address)
        }
        viewModelScope.launch {
            container.settings.audioCues.collect { enabled ->
                stateFlow.value = stateFlow.value.copy(audioCues = enabled)
                // One line, not two: see [cuesToggled].
                voice = cuesToggled(enabled, voice, stateFlow.value) { VoiceCounter(getApplication()) }
            }
        }
    }

    // Expression bodies. Both were a `viewModelScope.launch` whose Job nobody
    // read, and both still are; what changed is the declared return type,
    // which no caller uses.
    fun toggleAudioCues() = viewModelScope.launch { container.settings.setAudioCues(!stateFlow.value.audioCues) }

    fun toggleWeightUnit() =
        viewModelScope.launch { container.settings.setWeightUnit(stateFlow.value.weightUnit.other()) }

    /** The START on the preview (#202); [askOrStartSession] decides. */
    fun requestPlanSession(planSession: PlanSessionDef) =
        askOrStartSession(stateFlow, planSession, System.currentTimeMillis(), ::startPlanSession)

    /** A tap on a plan session card: build the queue and SHOW it; [previewState] starts nothing (#202). */
    fun openPreview(planSession: PlanSessionDef) = viewModelScope.launch {
        stateFlow.value = previewState(stateFlow.value, planSession, sessionRepository.flattenPlan(planSession))
    }

    /** The body-weight prompt's answer, null meaning skip; [answerBodyWeight] decides. */
    fun answerBodyWeightPrompt(kg: Double?) =
        viewModelScope.answerBodyWeight(stateFlow, container.settings, kg, ::startPlanSession)

    /** The refused set's answer, null meaning cancel; [answerRefusedSet] decides (#61). */
    fun answerBodyWeightForSet(kg: Double?) =
        viewModelScope.answerRefusedSet(stateFlow, container.settings::setBodyWeightKg, kg, ::beginSet)

    /**
     * Start on the queue the lifter has just READ -- the same list `openPreview`
     * built, never a second flatten of the same plan (#202).
     */
    private fun startPlanSession(planSession: PlanSessionDef) {
        sessionStartedAtMs = openedSessionClocks(sessionRrMs, restHrBuffer)
        stateFlow.value = planSessionState(stateFlow.value, planSession, stateFlow.value.queue)
    }

    /** Equipment busy: every decision is [jumpedToExerciseState]'s; this is the tap. */
    fun jumpToExercise(exerciseId: String) =
        jumpedToExerciseState(stateFlow.value, exerciseId)?.let { stateFlow.value = it }

    /** One more set of the exercise just finished (#177, #188); every decision is [appendedState]'s. */
    fun addSetOfCurrentExercise() = appendedState(stateFlow.value)?.let { stateFlow.value = it }

    /**
     * Take back a set the lifter appended (#206); every decision is
     * [removedState]'s.
     *
     * Nothing is written to Room here and nothing needs to be: the slot being
     * removed has not run, so no row, no raw stream and no export entry exists
     * for it. A set that HAS run is not reachable from this control at all --
     * `RemoveSetControl.target` refuses every index below `upcomingIndex`.
     */
    fun removeAddedSetOfCurrentExercise() = removedState(stateFlow.value)?.let { stateFlow.value = it }

    /**
     * Drop the upcoming PRESCRIBED set (#300); every decision is
     * [skippedState]'s.
     *
     * ONE LINE, where its two neighbours take three, and it is not a style
     * preference: this class is held under detekt's `LargeClass` default of
     * 600, which counts code and not comments, and the one-line form spends
     * none of what is left.
     * Written down so it is not tidied back into shape by someone who reads
     * the inconsistency as an oversight. The structural answer is to move
     * behaviour out of this class, which is a task of its own and not this
     * one.
     */
    fun skipUpcomingSet() = skippedState(stateFlow.value)?.let { stateFlow.value = it }

    fun startAdHocSession() {
        sessionStartedAtMs = openedSessionClocks(sessionRrMs, restHrBuffer)
        stateFlow.value = adHocSessionState(stateFlow.value)
    }

    // One line, like skipUpcomingSet and selectSide, for skipUpcomingSet's
    // reason: detekt's `LargeClass` counts this class against a default of
    // 600, and these two pay for the line #302's frozen live-trust flag adds
    // to endSet.
    fun selectExercise(id: String) = exerciseTappedState(stateFlow.value, id).let { stateFlow.value = it }

    /** "Different exercise..." on SWITCH EXERCISE (record-setup F2); every decision is [offPlanAddedState]'s. */
    fun addOffPlanExercise(id: String) = offPlanAddedState(stateFlow.value, id)?.let { stateFlow.value = it }

    // One line each, these input updaters, for selectExercise's reason above;
    // the copies are RecordInputEdits.kt's.
    fun updateLoadInput(text: String) = stateFlow.value.withLoadInput(text).let { stateFlow.value = it }

    // The keystroke is the only thing that makes a count a STATEMENT, which is
    // updateLoadInput's arrangement one target over: the text and the statement
    // are written together here and nowhere else, so a re-seed of the text
    // cannot manufacture one. An unparseable box states nothing rather than
    // stating zero -- a lifter mid-retype has not asked for a zero-rep set.
    fun updateRepsInput(text: String) = stateFlow.value.withRepsInput(text).let { stateFlow.value = it }

    fun updateDurationInput(text: String) = stateFlow.value.withDurationInput(text).let { stateFlow.value = it }

    fun selectSide(side: String?) = stateFlow.value.copy(sideInput = side).let { stateFlow.value = it }

    /**
     * The lifter's statement that the NEXT set works this arm (#215).
     *
     * Deliberately not [selectSide], which writes [RecordState.sideInput] --
     * the ad-hoc selector, read only where there is no plan. This is a
     * deviation from a prescription that exists, it applies to one set, and
     * `restingState` clears it once that set has been written.
     *
     * Stored raw and judged by [SideChoicePolicy] at every reader, rather than
     * validated here: one rule, in the module a test runs in.
     */
    fun stateNextSetSide(side: String?) = stateFlow.value.copy(statedSide = side).let { stateFlow.value = it }

    fun updateTempoInput(text: String) = stateFlow.value.copy(tempoInput = text).let { stateFlow.value = it }

    /** One tap of a tempo digit's stepper between sets; every decision is [tempoAdjustedState]'s. */
    fun adjustTempoDigit(position: Int, value: String) =
        tempoAdjustedState(stateFlow.value, position, value).let { stateFlow.value = it }

    /**
     * Begin recording the current set.
     *
     * The first statement is the bake, and it is here rather than beside the
     * START button because this is the one door every set goes through. See
     * [startedFromReadyState] for what silently failed to reach set one
     * without it. On the rest-screen path `startNextSet` has already run the
     * same bake through `advancedState`, and running it again is a no-op:
     * every field it writes has already been given the value it would write,
     * and `upcomingIndex` is `queueIndex` once the stage is READY. Ad-hoc sets
     * pass straight through it untouched.
     */
    fun beginSet() {
        // Before anything this function arms. NOT before the bake on the
        // rest-screen door: startNextSet has already run advancedState and
        // cancelled the rest clock, so a refusal there is reached with the
        // planned queue already advanced -- or, on an ad-hoc session, with
        // statedLoadKg, statedTempo, statedReps, statedDurationS and
        // statedSide already cleared -- and the rest clock already stopped.
        // Nothing durable is written on either branch. Why it refuses at all
        // is SetLoadPolicy.blocksSetStart's KDoc (#61).
        //
        // Here rather than on the START button, because the button is not the
        // only door: `startNextSet` writes READY and calls this in the same
        // frame for every set after the first, so a gate on the tap would
        // cover set one and nothing else.
        //
        // The close gate comes first of all, for the same reason (#49, #333):
        // READY draws the session-close controls too, so a close can be in
        // flight, failed or half-written when this is reached.
        val gate = readyStartState(stateFlow.value) ?: return
        val before = stateFlow.value
        if (SetLoadPolicy.blocksSetStart(before.currentExercise.bodyweight, before.bodyWeightKg)) {
            stateFlow.value = before.copy(bodyWeightRequiredForSet = true, cancelTo = null)
            return
        }
        // An ad-hoc load box that is empty or not a number would record 0 kg
        // (record-setup F4). READY shows the box with "Enter a load" under it.
        if (before.adHocLoadRefused()) return
        // The rating panel goes with it. Starting another set is how a lifter
        // backs out of a mistapped Finish, and a flag left set here would
        // reopen the panel the next time they reach the rest screen -- asking
        // about a workout they have carried on with.
        // A close the set drops goes with its frozen copy, as startNextSet's does.
        if (gate.sessionClose != before.sessionClose) closer.discard()
        autoConnect.holdBatteryRefresh(true) // No battery read into a capture (ble-devices F2).
        stateFlow.value = startedFromReadyState(gate).copy(askingSessionRpe = false)
        val s = stateFlow.value
        val exercise = s.currentExercise
        // ONE statement of this set's geometry, read here and frozen below. The
        // tracker, the live counter and the fallback rule at a feed switch all
        // have to be judged against the same declaration; three reads of
        // `exercise.liftDirection()` are three facts that can disagree (#280).
        val direction = exercise.liftDirection()
        val tracker = StreamingSetTracker.forLift(direction)
        this.tracker = tracker
        liveDirection = direction
        imuBuffer.clear()
        imuBufferB.clear()
        hrBuffer.clear()
        cueBuffer.clear()
        // What this set is armed with, read once, here. The lifter can label a
        // device or forget one mid-session, so a set already recording has to
        // be stored as the thing it was armed as rather than as whatever the
        // settings say when it ends. `recorded` returns null on the ordinary
        // one-sensor set, which is what keeps that set's row and both export
        // documents exactly what they were.
        val roster = s.roster
        armedSensors = SensorCapturePolicy.recorded(roster)
        armedSecondaryRole = roster.secondary
        // The readout starts on the armed unit; nothing has arrived yet.
        liveFedBy = armedSensors?.analysed
        endingSet = false
        // #339: the voice holds audio focus for a set once it has spoken.
        // VoiceFocusPolicy decides; this and endSet are the set's two edges.
        voice?.setStarted()
        plannedRepsForSet =
            if (s.currentIsTimed) {
                null
            } else if (s.adHoc) {
                s.repsInput.toIntOrNull()
            } else {
                s.currentSlot?.reps
            }
        // Guided cadence: the app calls the tempo out loud and counts the reps
        // itself — the DEFAULT for all tempo work. A missed phase switch in
        // sensor counting corrupts the whole set, so the app's own count wins;
        // the sensor still records for velocity/power metrics.
        val guidedTempo = tempoTextAtStart(s)?.let { Tempo.parseOrNull(it) }
        // The same rule the import gate warns an inert prep_s against and the
        // same one the screen offers the prep control on. Stated once, in a
        // module with tests, because three statements of it would be three rules.
        val prepCase = LeadInPolicy.prepCase(guidedTempo != null, s.currentIsTimed, exercise.kind)
        // A cadence runner runs on exactly the sets whose prep runs into one,
        // read from the case rather than restated, so it cannot drift from it.
        val guidedSet = prepCase == PrepCase.CUED
        // WHO COUNTS THIS SET, decided in `:core:model` over a table of every
        // shape a set can have (#286). This block used to open with
        // `var manualSet = !s.currentIsTimed && (exercise.kind != EXPLOSIVE ||
        // !s.imuConnected)`, forced true again below for a guided set, and that
        // one boolean answered four questions. The three the app still asks are
        // read off this counter instead, so they cannot disagree.
        val counter = counterAtStart(s, exercise)
        setCounter = counter
        // The lifter's or the guide's tally IS the count on these sets, which is
        // the question `manualSet` is asked most often -- and it still gates
        // which in-set branch draws and which counter completion is judged
        // against. Thirty-one of the thirty-two shapes answer exactly as the
        // expression above did; the straight-reps set with a sensor connected is
        // the one that moved, and `CountingPolicyTest > the lift changes one row
        // and names it` is where that is asserted.
        val manualSet = CountingPolicy.tallyIsTheCount(counter)
        val sensorCounted = counter == RepCounter.SENSOR
        // Never announce reps on timed sets: a carry's gait can trip the rep
        // detector. And never let the SENSOR's counter call the set over: a
        // sensor whose count runs ahead would be telling the lifter their set is
        // over when it is not, and a straight-reps set is exactly the set where
        // the lifter may do more reps than were prescribed. The rule is
        // CountingPolicy's; a MANUAL set keeps "Done", and #285 narrowed what the
        // ANALYSER does with the word rather than changing what is said.
        milestones.startSet(
            announceReps = !s.currentIsTimed,
            plannedReps = plannedRepsForSet,
            milestones = CountingPolicy.milestones(counter),
        )
        // Who speaks while the work is under way, decided in `:core:model` and
        // pinned there. `SetVoicePolicyTest > the sensor speaks on exactly the
        // sets the sensor counts` asserts that this and the counter above are
        // one decision over every shape.
        sensorVoiceRuns =
            SetVoicePolicy.sensorCounts(guidedTempo != null, s.currentIsTimed, exercise.kind, s.sensorCanCount)
        sensorSpeaksPhaseSeconds = sensorCounted && guidedTempo != null
        // The live rep counter (#145), armed for the first time here. Handed the
        // set's counter and the direction the tracker beside it was built from,
        // so both read the same lift; a counter built with a different geometry
        // would call reps off a stroke the tracker is not integrating. WHETHER a
        // counter is built and WHICH one are both `LiveCounterPolicy`'s answer
        // now, not an `if` here: this line used to read
        // `begin(if (sensorCounted) exercise.liftDirection() else null)` (#301).
        sensorCounter.begin(counter, direction, barMassKgOf(s, exercise))
        // The word the prep of a hold or a carry ends on, at the instant the
        // set's clock starts. Non-null on every TIMED prep and on nothing else:
        // LeadInPolicy pairs the case with the word, so this is one decision
        // read twice rather than two decisions that can disagree.
        val timedStartWord = LeadInPolicy.timedStartWord(exercise.kind).takeIf { prepCase == PrepCase.TIMED }
        // The prep, decided once here and used twice: handed to the runner
        // below, and frozen onto the set record at endSet. One expression,
        // because a constant read by the player and a second statement of it at
        // the write site are two facts that can disagree -- and the way they
        // disagree leaves every capture claiming a prep nobody heard.
        //
        // Recorded only when the set played a prep. A set that played none has
        // no prep, and writing 0 for it would be absence rendered as a value:
        // 0 is a real prep, the one where nothing is spoken before the set
        // begins.
        //
        // The PLANNED half is what the plan prescribed, which is its declaration
        // or the default -- not what was played. Whenever the two differ the
        // lifter adjusted the prep; they are equal both when no adjustment
        // exists and when it happens to equal what the plan prescribed.
        val prepS = s.prepSecondsFor(s.currentSlot)
        plannedPrepSForSet = plannedPrepSecondsAtStart(s, prepCase)
        prepSForSet = prepSecondsAtStart(s, prepCase)
        prepCaseForSet = prepCase
        clockStartedAtMs = null
        workStartedAtMs = null
        autoEndedSet = false
        setStartedAtMs = System.currentTimeMillis()
        if (sessionStartedAtMs == 0L) sessionStartedAtMs = setStartedAtMs
        // Opened before the collectors below start, so no sample can arrive
        // with nowhere durable to go. A null here is the disk refusing, which
        // is the state this whole mechanism replaces -- it must not also stop
        // the set being recorded in memory as it always was.
        journal = openJournal(container.setJournals, s, exercise, sessionStartedAtMs, setStartedAtMs, roster, prepCase)
        // Every set, not just the first. The catch in
        // RecordingService.onStartCommand ends every refusal
        // ForegroundStartPolicy.classify recognises in stopSelf(startId), so a
        // start that was refused leaves nothing running and this is the only
        // retry.
        holds.acquire(RecordingHold.SESSION)

        val timedTargetS = s.currentTimedTargetS
        collectJob =
            viewModelScope.launch {
                autoConnect.imuSamples.collect { sample -> onSample(sample) }
            }
        // Opened after the journal and only when a role was armed, so no
        // sample can arrive with nowhere durable to go and no unlabelled
        // stream can be captured. Null role means one sensor, and this job
        // does not exist.
        collectJobB =
            roster.secondary?.let { role ->
                viewModelScope.openSecondaryCollector(
                    autoConnect.imuSamplesB, imuBufferB, { journal }, role, ::onSecondarySample,
                )
            }
        hrJob =
            viewModelScope.launch {
                autoConnect.hrSamples.collect { hr ->
                    hrBuffer += hr
                    journal?.appendHr(hr)
                    stateFlow.value = stateFlow.value.copy(hrBpm = hr.bpm)
                }
            }
        // A timed prep starts the clock itself, when it ends. Every other set
        // is measured from here, exactly as before.
        if (timedStartWord == null) startSetTimer(timedTargetS)
        // Both lead-ins in one expression, read from the two branches below:
        // set here rather than at the runner's first push, so no frame of a
        // lead-in renders as a set already under way.
        stateFlow.value =
            inSetState(s, manualSet, guidedSet, sensorCounted, leadInRunning = timedStartWord != null || guidedSet)
                .copy(explosivePowerExpected = sensorCounter.measuresPower)
        // Voice F7: an unguided set answers the START tap; spoken, never recorded.
        UnguidedSetCall.atStart(prepCase, s.currentIsTimed, s.audioCues)?.let { speakOnly(it) }
        if (timedStartWord != null) {
            val speaks = LeadInPolicy.speaks(prepCase, s.audioCues)
            startTimedPrep(prepS, timedStartWord, speaks) { startSetTimer(timedTargetS) }
        } else if (guidedSet && guidedTempo != null) {
            val schedule = TempoSchedule.of(guidedTempo, exercise.liftDirection())
            // The prep countdown tells the lifter where the rep number lands, on
            // the plans that put it at the end of the drive and on no others
            // (#266). The plan is built from the schedule the runner is about to
            // be handed, so the screen cannot promise a placement the voice does
            // not use.
            stateFlow.value = stateFlow.value.copy(
                repCallAtDriveEnd = CadencePlan.of(schedule).announcesAtConcentricEnd,
                explosiveUpStroke = guidedTempo.isExplosiveUpStroke,
                explosiveDownStroke = guidedTempo.isExplosiveDownStroke,
            )
            startGuidedCadence(schedule, plannedRepsForSet, prepS)
        }
    }

    private fun onSample(sample: ImuSample) {
        imuBuffer += sample
        journal?.appendImu(sample)
        if (LiveFeedPolicy.feedsTracker(liveFeedNow(), armedSensors?.analysed)) feedTracker(sample)
        feedUnit(0, sample)
    }

    /** A frame from the unit that is NOT the armed one; see [liveFeedOf] (#210). */
    private fun onSecondarySample(sample: ImuSample) {
        if (LiveFeedPolicy.feedsTracker(liveFeedNow(), armedSecondaryRole ?: return)) feedTracker(sample)
        feedUnit(1, sample)
    }

    /**
     * Each unit's frames to the explosive pull's two-unit counter and peak
     * meter, whichever unit feeds the readout: an explosive pull that declares
     * no mount is counted from both units, and the figures are both units'
     * mean. A rep's second unit can close its run after the call, so the
     * figures are republished when one does.
     */
    private fun feedUnit(unit: Int, sample: ImuSample) {
        val fed = sensorCounter.feedUnit(unit, sample, counts = sensorVoiceRuns)
        fed.say?.let(::saySensorCount)
        if (fed.say != null || !fed.peaksChanged) return
        stateFlow.value = stateFlow.value.copy(
            explosivePeaks = sensorCounter.peaks,
            explosivePeakAverage = sensorCounter.peakAverage,
        )
    }

    /**
     * Which stream feeds the readout, the latch with it, and -- on the one frame
     * that MOVES it -- what the live count does about the change of unit.
     *
     * [liveFeedOf] is the stream decision and [applyLiveFallback] the count's
     * (#280). Both are asked here rather than at the two call sites so that the
     * fallback is asked exactly once per switch: [LiveFeed.switched] is true on
     * one call only, and a second asking after the latch has moved would read it
     * false and decide nothing.
     */
    private fun liveFeedNow(): LiveFeed =
        liveFeedOf(armedSensors, armedSecondaryRole, liveFedBy, imuBuffer.size, imuBufferB.size)
            .also {
                liveFedBy = it.role
                if (it.switched) applyLiveFallback(it)
            }

    /**
     * The live count's answer to a feed switch: carry on, rebuild under a
     * measured geometry, or give the count up for the rest of the set (#280).
     *
     * The DECISION is [liveFallbackAt]'s and through it
     * `LiveFallbackPolicy.atSwitch`'s, which is also where every reason is
     * written down. What is here is what has to happen to this object, and the
     * three branches are inline rather than three functions because
     * `RecordViewModel` is what detekt's `LargeClass` counts.
     *
     * REBUILD REPLACES THE TRACKER rather than carrying it over, which is what
     * #210 deliberately did not do: its integrator state was built from the
     * armed unit's frames, and folding one unit's motion into the other's
     * integral is the thing this change exists to stop. The switch's own
     * condition bounds what is thrown away at fewer than
     * `SensorCapturePolicy.MIN_ANALYSABLE_FRAMES` frames, and the lifter's
     * `+1 REP` taps survive it -- `SensorRepCounter.rebuild` keeps the
     * correction offset. Nothing is said out loud: the count continues, and a
     * word at a switch the lifter cannot feel is noise on the channel the count
     * itself comes down.
     *
     * WITHHOLD DROPS THE TRACKER, so [feedTracker] returns on its first line
     * for every remaining frame: no velocity published, no phase second spoken,
     * no rep called. NOTHING THAT RECORDS IS TOUCHED -- [onSample] appends to
     * [imuBuffer] and the journal before it asks whether the tracker is fed,
     * the secondary collector appends before it asks at all, and both raw
     * streams reach the archive whole. One word is said once, through
     * [speakCue] so the instant is on the set's cue track, and only where the
     * sensor's voice was the thing counting and cues are on -- the gate every
     * other in-set word is under. On a set recorded with the voice off nothing
     * is said and no cue row is written; the ring still stops.
     */
    private fun applyLiveFallback(feed: LiveFeed) {
        val declared = liveDirection ?: return
        val answer = liveFallbackAt(feed, declared, armedSecondaryRole, imuBuffer, imuBufferB, workStartedAtMs)
        when (answer) {
            LiveFallback.Continue -> Unit
            is LiveFallback.Rebuild -> {
                val measured = declared.forMeasuredMount(answer.sensorOnStack)
                tracker = StreamingSetTracker.forLift(measured)
                stateFlow.value = stateFlow.value
                    .copy(
                        live = LiveSetState(),
                        sensorReps = sensorCounter.rebuild(setCounter, measured),
                        // After the rebuild: argument order is evaluation order.
                        sensorRepFigures = sensorCounter.figures,
                        explosivePeaks = sensorCounter.peaks,
                        explosivePeakAverage = sensorCounter.peakAverage,
                    )
            }
            LiveFallback.Withhold -> {
                tracker = null
                stateFlow.value = stateFlow.value
                    .copy(liveCountWithheld = true, liveTrackerDropped = true, live = LiveSetState())
                if (sensorVoiceRuns && stateFlow.value.audioCues) speakCue(LiveFallbackPolicy.WITHHELD_CUE)
            }
        }
    }

    /** The body [onSample] carried until #210, now reachable from either collector. */
    private fun feedTracker(sample: ImuSample) {
        val fed = tracker ?: return
        val live = fed.feed(sample)
        stateFlow.value = stateFlow.value.copy(live = live)
        // Manual/guided sets: the app (or the lifter) is the counter — the
        // sensor keeps recording for velocity metrics, but its phase counts and
        // rep calls must stay silent or two voices count over each other.
        if (!sensorVoiceRuns) return
        // The phase digits, on the one shape that still gets them: a set
        // prescribed a tempo with nothing to play it. See
        // [sensorSpeaksPhaseSeconds] for why a straight-reps set does not.
        if (sensorSpeaksPhaseSeconds && stateFlow.value.audioCues) {
            milestones.onPhase(live.phase, live.currentPhaseElapsedS)
        }
        // The rep call (#145). Fed the tracker's own published sample rather
        // than a second integrator over the same stream, and the ARRIVAL stamp
        // rather than the reconstructed clock, so a cue written from it lines up
        // against the IMU stream and the rep marks.
        sensorCounter.feed(live, sample.timestampMs, fed)?.let(::saySensorCount)
    }

    /**
     * The count the sensor has just reached: draw it and say it.
     *
     * ONE NUMBER for both, which is the whole point. The ring reads `sensorReps`
     * and the voice is handed the same value, so the screen cannot show one
     * count while the voice says another -- #252's defect on the guided ring,
     * and the one shipped on explosive sets, where the ring drew
     * `StreamingSetTracker.repCount` while the row stored the segmenter's.
     */
    private fun saySensorCount(shown: Int) {
        // The withhold goes with it. After [withholdLiveCount] the tracker is
        // gone, so the SENSOR cannot reach this function again for the rest of
        // the set; a number arriving here after a withhold can only be the
        // lifter's own `+1 REP` tap, and the ring may draw a figure the lifter
        // stated (#280). [RecordState.liveTrackerDropped] stays set: the
        // tracker is still gone, and the figures read from `live` with it.
        stateFlow.value = stateFlow.value.copy(
            sensorReps = shown,
            sensorRepFigures = sensorCounter.figures,
            explosivePeaks = sensorCounter.peaks,
            explosivePeakAverage = sensorCounter.peakAverage,
            liveCountWithheld = false,
        )
        // An explosive pull's peak power rides after the call, in the same
        // utterance (owner, 2026-12-04: "say the peak power number after each
        // rep"). The figure is what the meter holds at the call; a unit whose
        // run closes later fills the screen in, not the voice.
        if (stateFlow.value.audioCues) {
            milestones.announceRep(shown, ExplosivePeakText.spoken(sensorCounter.peaks?.lastOrNull()))
        }
    }

    /**
     * Start the set's own clock: the seconds on screen, and what a timed set
     * says as its target approaches.
     *
     * A function rather than four lines inside [beginSet] because WHEN it runs
     * is a decision. The instant it runs is the instant the set is measured
     * from -- [endSet] reads [clockStartedAtMs] and nothing else -- so a caller
     * that runs it too early folds whatever came before into the set's figure.
     *
     * What is said comes from [TimedSetVoice] in `:core:dsp`, where every case
     * of it is a literal in a test. This walks the seconds and hands each cue to
     * [speakCue], which writes it to the cue track as the tempo calls are
     * written.
     *
     * ## Why the loop ends the set (#168)
     *
     * A hold used to run until the lifter ended it by hand. The voice already
     * announced the planned end, so the bar went down on the word and
     * everything from there until the phone was back out was recorded as hold
     * time -- inflation in one direction, on every timed set, indistinguishable
     * in the record from a longer hold. The clock ends the set now, and the
     * rare genuine overage is stated afterwards on the rest screen where every
     * other post-set correction lives.
     *
     * The remainder is computed ONCE per tick, by
     * [TimedSetEndPolicy.remainingS], and the same value is handed to the voice
     * and to [TimedSetEndPolicy.endsNow]. That is the whole guard against the
     * word and the end landing on different seconds; a second expression of
     * "has it reached the target" anywhere in this function is the defect.
     *
     * The order within the tick is load-bearing. The cue is spoken and written
     * BEFORE [endSet] runs, because [endSet] freezes `cueBuffer` into the
     * pending write -- speaking after it would drop the terminal word from the
     * set's own cue track, which is the boundary the exporter's rep window is
     * cut at. `break` after it, because [endSet] cancels [tickJob] from inside
     * the job's own coroutine and the cancellation is not observed until the
     * next suspension point.
     */
    private fun startSetTimer(timedTargetS: Int?) {
        clockStartedAtMs = System.currentTimeMillis()
        // On a TIMED set this function is reached only from the prep's own
        // callback -- beginSet skips it while a timed start word exists -- so
        // the instant the clock starts is the instant the prep ended, which is
        // what #168 moved the clock here for. One read of the wall clock rather
        // than a second one a statement later, because two reads are two facts
        // that can disagree. On any other case the work start is not this
        // instant and is not written here.
        if (prepCaseForSet == PrepCase.TIMED) workStartedAtMs = clockStartedAtMs
        stateFlow.value = stateFlow.value.copy(leadInRunning = false)
        tickJob =
            viewModelScope.launch {
                var seconds = 0
                while (true) {
                    delay(1_000)
                    seconds++
                    stateFlow.value = stateFlow.value.copy(setElapsedS = seconds)
                    sensorLossTick(stateFlow, setCounter, armedSecondaryRole != null)?.let { speakCue(it) }
                    val remainingS = TimedSetEndPolicy.remainingS(seconds, timedTargetS)
                    if (remainingS != null && LeadInPolicy.speaks(prepCaseForSet, stateFlow.value.audioCues)) {
                        TimedSetVoice.cueFor(remainingS)?.let { speakCue(it) }
                    }
                    if (TimedSetEndPolicy.endsNow(remainingS)) {
                        autoEndedSet = true
                        endSet()
                        break
                    }
                }
            }
    }

    /**
     * A [GuidedCadenceRunner] wired to this view model's voice, journal and
     * state.
     *
     * One construction site rather than one per thing a runner can be asked to
     * play. The `speak` split is load-bearing and easy to get subtly wrong: the
     * FIRST argument is the cue that goes on the record, the second is what is
     * spoken, and a NULL cue means speak it and write nothing down. A second
     * copy of that line is a second chance to record a countdown digit that
     * `LeadInPlan.RECORDED` says must not be recorded.
     *
     * [RecordState.guidedLabel], [RecordState.guidedCountdown] and
     * [RecordState.guidedPhaseTotal] carry whatever a running voice guide is
     * saying. `guidedSet` is a different question -- whether a CADENCE follows
     * the prep -- and is answered in [beginSet].
     */
    private fun newVoiceRunner(): GuidedCadenceRunner {
        // Reached only from beginSet, after its setStarted, so a voice made
        // here is made inside a set and is told so (#339).
        if (voice == null) voice = VoiceCounter(getApplication()).also { it.setStarted() }
        return viewModelScope.mirroredGuidedRunner(
            stateFlow,
            speak = { cues, utterance -> if (cues.isEmpty()) speakOnly(utterance) else speakCues(cues, utterance) },
            markRep = { journal?.appendRepMark(System.currentTimeMillis()) },
        )
    }

    /** See [GuidedCadenceRunner]; the runner speaks and counts, the VM just mirrors state. */
    private fun startGuidedCadence(schedule: TempoSchedule, plannedReps: Int?, prepS: Int) {
        // The runner says when its lead-in ends, which on a cued set is where
        // the work begins: the set's own clock started at the tap and says
        // nothing about it, and the cue track cannot answer it either, because
        // LeadInPlan fixes the launch phrase a prescribed distance from the
        // first stroke call whatever the prep was (#185).
        val onWorkStarted = { workStartedAtMs = journaledWorkStart(journal, prepCaseForSet, setStartedAtMs) }
        guidedCadence = newVoiceRunner().also { it.start(schedule, plannedReps, prepS, onWorkStarted) }
    }

    /**
     * Play the prep before a hold or a carry, and start the set's clock when it
     * ends rather than when the lifter tapped START.
     *
     * [onStarted] is [startSetTimer], handed through the runner instead of
     * being called here. Called here, a 45 s hang with a 10 s prep would record
     * 55 s: `duration_s` and `plannedDuration_s` would agree with each other,
     * `startedAt` is not a per-set key in `session.json`, and the auto-fail rule
     * compares that same inflated figure against the prescription. The witness
     * in the gym is audible -- `TimedSetVoice` counts against the same figure,
     * so "15 seconds" would arrive with 25 seconds of holding left to go; see
     * [SetClockPolicy] for the silent one at the desk.
     *
     * [speaks] false plays the same seconds in silence. The clock still starts
     * at the end of them, so the toggle changes what the lifter hears and what
     * reaches the cue track, and no figure the set records.
     */
    private fun startTimedPrep(prepS: Int, startWord: String, speaks: Boolean, onStarted: () -> Unit) {
        guidedCadence = newVoiceRunner().also { it.startPrep(prepS, startWord, speaks, onStarted) }
    }

    /**
     * Speak an in-set cue and log it on the sample clock (see VoiceCue).
     *
     * [cueText] is what goes on the record: the phase that was called. It is a
     * persisted format -- every cue-track fixture and parser matches these
     * strings exactly -- so it must not pick up whatever else the voice happens
     * to say at the same moment. [utterance] is what is spoken.
     */
    // An expression body for the reason toggleAudioCues above is one: detekt
    // counts this class's lines of code against a LargeClass default of 600,
    // so #109's one new argument to closer.close had to be paid for here.
    private fun speakCue(cueText: String, utterance: String = cueText) = speakCues(listOf(cueText), utterance)

    /**
     * Speak one utterance and log every word of it that belongs on the record.
     *
     * One utterance, several rows: a caller may hand over several words said
     * at one instant, which is why [cueTexts] is a list. The guide MERGED a
     * rep call into a stroke's own word until #293 -- "Down, Rep 3" -- because
     * TTS speaks with QUEUE_FLUSH and a second utterance would cancel the
     * first; it REPLACES the word now, so a cadence call is one word and one
     * row. One caller hands over two: [VoiceMilestones], for an explosive
     * pull's rep call and the rep's peak power after it (owner, 2026-12-04),
     * said as one utterance and written as two rows at one instant.
     *
     * The instant is still read ONCE, before the rows, and that is the rule
     * rather than a leftover of the merge: reading the clock per row would let
     * two words of a single utterance straddle a millisecond boundary and
     * appear as two things the app said in sequence.
     *
     * Words the app speaks and deliberately does not record never reach here:
     * the lead-in's countdown digits go to [speakOnly], which the cadence
     * callback picks on an empty row list.
     */
    private fun speakCues(cueTexts: List<String>, utterance: String) {
        val at = System.currentTimeMillis()
        for (text in cueTexts) {
            val cue = VoiceCue(at, text)
            cueBuffer += cue
            journal?.appendCue(cue)
        }
        voice?.speak(utterance)
    }

    /**
     * Speak without recording: touches neither [cueBuffer] nor the journal.
     *
     * The lead-in's countdown digits and its `"N seconds"` opener come here.
     * `LeadInPlan.RECORDED` is the canonical statement of which lead-in words
     * are written down and why the digits are not; this function is only the
     * half that obeys it.
     */
    // An expression body to pay for #339's two lines in beginSet and endSet,
    // for toggleAudioCues's reason above.
    private fun speakOnly(utterance: String) = voice?.speak(utterance)

    /**
     * The `+1 REP` tap, which means different things to different counters
     * (#286).
     *
     * On a MANUAL set it IS the count. On a SENSOR-counted set it is a
     * CORRECTION of the count the sensor called -- the lifter disagreeing with
     * the detector while the set is under way, which #284 measured the detector
     * earning: 6 for 5 performed on a synthetic hitch, 1 for 5 on a synthetic
     * drop. On a guided or timed set it does nothing, and no screen offers it.
     *
     * `CountingPolicy.tapMeaning` is the rule, so the three cases are a table in
     * `:core:model` rather than a chain of flags here.
     */
    fun addManualRep() {
        val s = stateFlow.value
        // Ending a set takes a few hundred ms of analysis and gzipping, and the
        // in-set screen stays up for all of it. A tap landing in that window
        // would count a rep onto a set already written at the old count, and
        // could swap the effort grid back in for a set that is over.
        if (endingSet) return
        when (CountingPolicy.tapMeaning(setCounter)) {
            RepTap.COUNT -> {
                val count = s.manualReps + 1
                // The one fact in a set that no reprocessing of any stream can
                // rebuild. The sensor records what the bar did; it never records
                // what the lifter decided a rep was worth.
                journal?.appendRepMark(System.currentTimeMillis())
                stateFlow.value = s.copy(manualReps = count)
                if (s.audioCues) milestones.announceRep(count)
            }
            // NO REP MARK, deliberately. The marks are the per-rep instants
            // of a set the LIFTER counted and the export reads them that way;
            // writing only the corrections into that stream would mix two
            // counters' instants with nothing saying which is which, and a
            // partial record of when the reps happened is worse than none. The
            // correction is recorded as the COUNT instead, and the sensor's own
            // figure survives beside it in `liveReps`.
            RepTap.CORRECTION -> saySensorCount(sensorCounter.correct())
            RepTap.IGNORED -> return
        }
    }

    /**
     * One Correct-popup SAVE's count or hold and rating (#310): the rep count
     * when the sensor miscounted (or the set was manual), a hold or a carry's
     * seconds (#168) -- the only way a genuine overage is entered, after the
     * set; see [durationCorrectedState] for why it is not offered mid-set --
     * and the effort the lifter re-rated beside it.
     */
    fun correctLastSet(draft: CountAndRatingDraft) = applyCountAndRating(stateFlow, draft, ratings, container.appScope)

    /**
     * Rest-screen correction of the load the just-finished set was recorded at
     * (#205), the one value in a set nothing in the app can observe. See
     * [applyCountAndRating] for why this runs on appScope, and
     * [applyLoadCorrection] for what it does to the load standing for the set
     * coming up.
     */
    fun addLastSetLoad(deltaKg: Double) = applyLoadCorrection(stateFlow, deltaKg, ratings, container.appScope)

    /**
     * Finish the set, logging [rating] as part of the same tap: freeze
     * everything the durable write needs, then run that write.
     *
     * Split in two on purpose. Everything above the launch is read from live
     * state and from the clock, so it is captured once, here, and the write
     * consumes the frozen copy. A retry that recomputed instead would re-read
     * the clock: a 60 s plank ended at 45 s and retried 20 s later would store
     * a 65 s hold that never happened, and would flip from a failed set to one
     * that met its target, because the shortfall test compares against 90% of
     * the prescription.
     *
     * [endingSet] is never cleared here, including when the write fails, and it
     * still has two jobs once the set is over.
     *
     * It guards re-entry to this function: the effort grid is seven separately
     * clickable tiles, and two fingers landing on two of them would otherwise
     * run this twice and store the set twice.
     *
     * It also guards [addManualRep] across the frame in which the set ends.
     * `+1 REP` is no longer drawn once the write starts — the screen gates that
     * button on the write state — but the gate only takes effect at the next
     * recomposition, and the button from the previous composition is on screen
     * and hittable until then. A tap landing in that frame would count a rep
     * onto a set whose count is already frozen into the write.
     */
    fun endSet(rating: SetRating? = null) {
        if (endingSet) return
        endingSet = true
        listOf(collectJob, collectJobB, hrJob, tickJob).forEach { it?.cancel() }
        guidedCadence?.cancel()
        val s = stateFlow.value
        // The set has to SAY it is over, or nothing on the record does. A
        // guided set the lifter ends early never reaches the runner's `Done`,
        // so until #141 its cue track stopped on a stroke and `SetEnd`
        // returned NotCued: the rep list was unbounded, `detectionsAfter`
        // reported null rather than a count, and the rest clock had no instant
        // to start from. Spoken as well as written, because the archive is a
        // record of what the app SAID (#176) and because the lifter gets no
        // confirmation the set is over on exactly the sets that ended badly.
        //
        // Since #288 a timed set the lifter ends before its clock is asked the
        // same question: field-41's hang broken at 5 s ended with no word.
        //
        // BEFORE the cue buffer is frozen below, which is the whole of the
        // ordering constraint: `speakCues` appends to `cueBuffer`, and the
        // pending write copies it. The word is chosen by `SetEnd.terminalCall`
        // in :core:dsp -- which sets get one, and whether the record already
        // carries a boundary, are its decisions and not this function's.
        s.endingCall(autoEndedSet, prepCaseForSet, cueBuffer)?.let { speakCues(it.recorded, it.utterance) }
        voice?.setEnded()
        val exercise = s.currentExercise
        val slot = s.currentSlot
        val isTimed = s.currentIsTimed
        // Pull-ups and dips move the lifter: the plan's number is what was ADDED
        // (negative when a band or machine assists), so the load that actually
        // travelled is body weight plus that; and the planned load is paired
        // on the same scale, from the same bodyWeightKg reading, so a compliant
        // set cannot disagree with itself (#25). All three figures are one
        // call into :core:model (#65), where RecordedLoadTest reaches them.
        val (addedKg, loadKg, plannedLoadKg) =
            SetLoadPolicy.recordedLoad(
                adHoc = s.adHoc,
                plannedAddedKg = slot?.loadKg,
                typedAddedKg = s.weightUnit.parseToKg(s.loadInput),
                statedAddedKg = s.statedLoadKg,
                bodyweight = exercise.bodyweight,
                bodyWeightKg = s.bodyWeightKg,
                declaredPlannedAddedKg = slot?.plannedLoadKg,
            )
        // THREE numbers, and this is where they part. The plan's PRESCRIPTION
        // comes off the frozen declaration and is what the set is recorded and
        // exported against; the WORKING target is the slot's live count, which
        // carries the lifter's standing statement, and is what every judgment
        // reads. An ad-hoc set has no plan, so the typed box is both.
        val plannedReps = if (s.adHoc) s.repsInput.toIntOrNull() else slot?.plannedReps
        val targetReps = s.currentTargetReps
        val side = if (s.adHoc) s.sideInput else slot?.side
        // The slot's FROZEN declaration, never its live `side`, which the bake
        // has already written the lifter's choice into. Comparing those two
        // would compare a value against itself and the export could never show
        // a deviation. An ad-hoc set has no plan to have prescribed one.
        val plannedSide = if (s.adHoc) null else slot?.plannedSide
        val plannedDurationS =
            when {
                !isTimed -> null
                s.adHoc -> s.durationInput.toIntOrNull()
                else -> slot?.plannedDurationS
            }
        val targetDurationS = if (isTimed) s.currentTimedTargetS else null
        // Measured from the instant the set's CLOCK started, which is not the
        // instant recording started once a prep sits in front of a hold. The
        // rule is SetClockPolicy's, in a module with tests; this hands it both
        // instants and the case that decides between them. One reading of the
        // clock, shared with the row's own endedAt, so the two cannot disagree.
        val endedAtMs = System.currentTimeMillis()
        // Then, for a hold the CLOCK ended rather than the lifter, the figure
        // the set records is the seconds it was working to and not the
        // measurement (#168) -- plannedDurationS unless the lifter changed the
        // hold in the change-set dialog, in which case theirs -- unless its
        // armed unit saw the implement let go 1 to 20 s before it (#311).
        // The two disagree by whatever the dispatcher did -- delay(1_000)
        // drifts positive, so a sixty-tick hold measures 60 or 61 -- and 61
        // against a 60 s target reads as a hold carried past target on every
        // set, for a reason that is nothing to do with the lifter. A set the
        // lifter ended records what it lasted, to the tap or, since #259, to
        // the release its armed unit saw.
        // Which buffer the DSP is pointed at, and what the row says about the
        // choice (#207). Frozen here with everything else, from the buffers as
        // they stand at the end of the set.
        //
        // ABOVE the duration rather than below it, which is where it sat until
        // #259: the analysed stream is what a hold's own end instant is read
        // off, so the duration cannot be worked out before the capture has
        // been chosen. Nothing else about the move changes -- the buffers and
        // both instants are the same ones it was called with.
        //
        // SINCE #278 IT IS ALSO ASKED WHICH UNIT RODE THE STACK, which is the
        // last four arguments and the reason this call is no longer one line.
        // They are the set's own declaration and the two bounds of its working
        // window; `captureAt` defaults all four, and a call that leaves them
        // out never consults the verdict, so passing them HERE is what wires
        // the choice in. This call and the declaration `SetAnalyzer` is run
        // under read the same `exercise`.
        val capture = s.captureAt(
            armedSensors, armedSecondaryRole, imuBuffer, imuBufferB, setStartedAtMs, endedAtMs,
            exercise, prepCaseForSet, workStartedAtMs, cueBuffer.toList(), s.guidedSet,
        )
        val timedEnd =
            recordedTimedEnd(
                timedKind = s.currentExerciseKind.takeIf { isTimed },
                prepCase = prepCaseForSet,
                tappedAtMs = setStartedAtMs,
                clockStartedAtMs = clockStartedAtMs,
                endedAtMs = endedAtMs,
                // The target the CLOCK ran to, which is the lifter's if they
                // set one: #168 replaces a measured 61 with the target it was
                // counting down, and the countdown ran to what was on screen.
                targetS = targetDurationS,
                autoEnded = autoEndedSet,
                // The stream the set's OWN figures come from -- on a two-unit
                // set, whichever one `captureAt` chose. One stream, not both.
                analysedSamples = capture.samples,
            )
        val tempoText = when {
            isTimed -> null
            s.adHoc -> s.tempoInput.ifBlank { null }
            else -> slot?.tempo
        }
        // The two rep figures the row is written with, from one decision in
        // `:core:model` (#286). `stated` is the count a person or the guide gave
        // -- null on a sensor-counted set the lifter did not correct, which is
        // what leaves `repsManual` false and lets the export publish `sensor`
        // rather than `corrected`. `live` is what the detector called, kept
        // whether or not it is still the figure the set is recorded as.
        val recordedReps =
            RepCountPolicy.recorded(setCounter, s.manualReps, sensorCounter.called, sensorCounter.correctionDelta)
        val manualReps = recordedReps.stated
        // Where the rest after this set runs from: once, here, carried on the
        // frozen write, and read by both the countdown and the rest-HR window
        // below (#178). [restStartedFrom] holds the argument and the wiring.
        val restStartedAtMs = restStartedFrom(cueBuffer.toList(), s.guidedSet, journal, timedEnd?.restFromMs, endedAtMs)
        pendingWrite =
            PendingSetWrite(
                // The definition SetAnalyzer is handed and the description the
                // row stores, from ONE decision once the analysed unit's
                // stream has been read (#323) -- [analysedAs] holds the
                // argument and the wiring. Read twice, but a pure function of
                // the same three values cannot disagree with itself.
                exercise = analysedAs(exercise, slot, capture).exercise,
                geometry = analysedAs(exercise, slot, capture).geometry,
                analysedSignal = capture.analysedSignal,
                slot = slot,
                isTimed = isTimed,
                loadKg = loadKg,
                plannedLoadKg = plannedLoadKg,
                addedKg = addedKg,
                // The term totalKg above actually added, and null where it
                // added none -- on loaded work there is no body in the load
                // path, and on a body-weight set recorded before any body
                // weight was entered totalKg used 0 kg (#61) with nothing
                // observed to record. Absence rather than a 0, which would
                // read as a lifter who weighs nothing.
                bodyWeightKg = s.bodyWeightKg?.takeIf { exercise.bodyweight },
                plannedReps = plannedReps,
                targetReps = targetReps,
                manualReps = manualReps,
                liveReps = recordedReps.live,
                // Null where a withhold dropped the tracker or none was fed (#302).
                liveCountTrusted = tracker?.publishedCountTrusted,
                livePeaks = sensorCounter.recordedPeaks,
                side = side,
                plannedSide = plannedSide,
                tempoText = tempoText,
                plannedDurationS = plannedDurationS,
                targetDurationS = targetDurationS,
                actualDurationS = timedEnd?.seconds,
                durationEndedBy = timedEnd?.endedBy,
                plannedPrepS = plannedPrepSForSet,
                prepS = prepSForSet,
                // The rule is PrepWindowPolicy's, in a module with tests; this
                // hands it the case and both instants, and captureAt asks it the
                // same question with the same three. It refuses rather than
                // inventing a window -- no prep, a prep the set was ended
                // during, and an inverted pair each state nothing.
                prepWindow = PrepWindowPolicy.of(prepCaseForSet, setStartedAtMs, workStartedAtMs),
                // The same two facts, asked the other question (#216): did the
                // work start at all. A set with no prep began at the tap; a
                // prepped set began when :app captured the instant, and did not
                // when it never did.
                workBegan = AbandonedSetPolicy.workBegan(prepCaseForSet, workStartedAtMs),
                startedAtMs = setStartedAtMs,
                endedAtMs = endedAtMs,
                restStartedAtMs = restStartedAtMs,
                orderIdx = s.setsCompleted,
                samples = capture.samples,
                hrSamples = hrBuffer.toList(),
                restHrSamples = restHrBuffer.toList(),
                cues = cueBuffer.toList(),
                repMarks = journal?.repMarks.orEmpty(),
                sensors = capture.sensors,
                // A role and its samples together, so a full stream cannot
                // exist without a label. Non-null with an EMPTY list when the
                // role was armed and its unit produced nothing -- which the
                // repository turns into no row and a declaration that still
                // names the role, the state that makes a flat battery readable
                // afterwards rather than invisible -- and non-null with the
                // rows it did send where a unit delivered too few frames to
                // analyse (#209) or was moved off for a short span or for
                // never moving (#242, #287), which are archived like any
                // other capture.
                secondary = capture.secondary,
                rating = rating,
                planName = s.planName.takeIf { !s.adHoc },
                planSessionName = s.planSessionName.takeIf { !s.adHoc },
                targets =
                SetTargets(
                    // The working target: SetAnalyzer grades the reps it
                    // detected against what the set was trying to do.
                    plannedReps = targetReps,
                    // What the SET was counted as, whoever counted it (#286).
                    // It was `if (s.manualSet) s.manualReps else null`, so a
                    // sensor-counted set handed the analyzer nothing and its
                    // coaching line "Sensor resolved N of M reps" could not
                    // appear. It can now, and on a straight-reps set it is the
                    // batch count against the LIVE count -- the comparison the
                    // first deadlift session is read for.
                    countedReps = recordedReps.stated ?: recordedReps.live,
                    tempo = tempoText?.let { Tempo.parseOrNull(it) },
                    // Whether a CADENCE RAN, which is not the same question as
                    // whether a tempo was written down -- an explosive lift
                    // carrying one is paced by nothing. Frozen from the set's
                    // own prep case, the same value `guidedSet` is, so the
                    // analyzer's set-end boundary and the runner that spoke
                    // the terminal word cannot disagree about whether one ran
                    // (#285).
                    cadenceGuided = s.guidedSet,
                    targetMeanConcentricVelocityMps = slot?.targetMeanConVelMps,
                    velocityLossStopPct = slot?.velocityLossStopPct,
                ),
            )
        // Cleared once it is FROZEN into the pending write, not when the next
        // set begins. A window belongs to the set that FOLLOWS it, except the
        // last, which the session close writes onto the set BEFORE it (#109) --
        // and clearing it here rather than at beginSet means a retry replays
        // the frozen copy rather than a buffer that kept filling behind it.
        restHrBuffer.clear()
        // Then seeded with whatever of this set's own capture belongs to the
        // rest rather than to the set, by the same instant the countdown runs
        // from (#178). The samples stay in the set's `hrm` stream as well --
        // this reads the frozen buffer and moves nothing -- so no published
        // figure computed over that stream changes, and a window that begins
        // before the set stopped recording is stated by both documents rather
        // than by neither.
        restHrBuffer += RestClockPolicy.restWindowSeed(hrBuffer.toList(), restStartedAtMs)
        launchSetWrite()
    }

    /**
     * CANCEL SET (UX review 2026-11-06, rest F2): the set is thrown away and the
     * screen it was started from comes back; [cancelledSetState] decides.
     *
     * The capture stops as [endSet] stops it, the journal is closed and
     * deleted so no recovery offers it later, and nothing is frozen or
     * written. [endingSet] is set so a `+1 REP` or an end-set tap already in
     * flight from the in-set screen lands on nothing; `beginSet` clears it.
     */
    fun cancelSet() {
        val back = cancelledSetState(stateFlow.value)?.takeIf { !endingSet } ?: return
        endingSet = true
        listOf(collectJob, collectJobB, hrJob, tickJob).forEach { it?.cancel() }
        guidedCadence?.cancel()
        voice?.setEnded()
        journal?.let { j -> container.appScope.launch { j.close() }.invokeOnCompletion { j.discard() } }
        journal = null
        stateFlow.value = back
        if (back.stage == Stage.RESTING) startRestCountdown()
    }

    /**
     * Store the set that failed to store, from the copy frozen when it ended.
     * Nothing is recomputed and nothing is re-read from the clock.
     */
    fun retrySetWrite() {
        if (stateFlow.value.setWrite != SetWriteState.FAILED) return
        launchSetWrite()
    }

    /**
     * Run the durable write on a scope the record screen cannot take with it.
     *
     * On `appScope` rather than `viewModelScope`, because the pop that destroys
     * this ViewModel cancels `viewModelScope` at whichever suspension point the
     * write has reached: inside the analysis, between starting the session and
     * inserting the set, or between the set row and its gzipped IMU stream.
     * `appScope` is created once per process in `AppContainer` and is never
     * cancelled.
     *
     * Dispatched on `Main.immediate`, which is the load-bearing half.
     * `appScope` is `SupervisorJob() + Dispatchers.Default`, so
     * launching unqualified would put every `stateFlow.value =
     * stateFlow.value.copy(...)` below on a background thread. Those are
     * non-atomic read-modify-writes and there are dozens of them in this
     * file, so an off-main writer is how the RESTING transition gets lost
     * and the screen strands on a set that was in fact written. Until #262
     * demo mode was one, writing to that flow off the main thread through
     * `launchDemoStream`; it is gone, and this reasoning is what keeps the
     * next one from being added. `Main.immediate` keeps every one of them
     * exactly where it is today.
     *
     * The catch is not optional. `appScope` has no `CoroutineExceptionHandler`,
     * so anything escaping reaches the default uncaught handler and kills the
     * process. That is what happens today on `viewModelScope` too, but it can
     * now arrive after the screen is gone. Swallowing it silently would be worse
     * than the crash, so the failure becomes a state the screen shows and a
     * retry the lifter can tap, with the buffers still in memory behind it.
     *
     * The hold is what keeps the process worth as much to Android as the work
     * is worth to the lifter. Surviving the pop was only half the problem: the
     * write can outlive the screen and still be running when [onCleared] gives
     * the foreground service up, and everything it is carrying — the samples,
     * the rating, the wall times — exists in this process and nowhere else
     * until the insert lands.
     */
    /**
     * A free function since #280, for [liveFeedOf]'s reason: `RecordViewModel`
     * is what detekt's `LargeClass` counts, and lifting this block out is what
     * makes room for the fallback branches this issue adds. Nothing about the
     * write moved -- the same order, the same two catch clauses and the same
     * `finally`.
     */
    private fun launchSetWrite() {
        val pending = pendingWrite ?: return
        launchSetWrite(pending, stateFlow, holds, container.appScope) { runSetWrite(it) }
    }

    private suspend fun runSetWrite(p: PendingSetWrite) {
        // The set is over, so nothing more will be appended: release the file
        // handles and let everything queued reach the filesystem. Deliberately
        // NOT a delete. The capture has to outlive this write and die only when
        // the row lands, because if this write is what fails the capture is the
        // only copy left -- and on a retry the lifter may well have walked away
        // between the two.
        journal?.close()
        // Sensor data is analyzed even on manually-counted sets — the manual
        // count overrides the rep COUNT, but velocity/power metrics still come
        // from the bar sensor when it was recording.
        val analysis = withContext(Dispatchers.Default) { setAnalysisOf(p) }
        sessionRepository.ensureExerciseExists(p.exercise.id)

        // Stopped early = failed. Judged only where the count is trustworthy:
        // timed sets against the clock, manual/guided sets against the app's
        // own rep count — never against a possibly-miscounted sensor total.
        // Since #286 a straight-reps set with a sensor is no longer in the
        // manual class, so nothing auto-fails it either: p.manualReps is null
        // on such a set unless the lifter corrected the count, the rule
        // declines to judge it, and a short set is recorded as failed only if
        // the lifter taps the failed tile. Auto-failing on a live count the
        // detector may have undercounted would write a failure the lifter never
        // made. setTargetMet's KDoc states the same refusal on the control side
        // and the two still match; what changed is which sets are in the manual
        // class, not the rule.
        //
        // The rule is SetShortfallPolicy.atWrite in :core:model (#157), where
        // its branches are pinned. What stays here, compile- and lint-gated
        // only, is which figures it is handed: the WORKING targets
        // (targetReps, targetDurationS), never the frozen plan (plannedReps,
        // plannedDurationS). A lifter who states 6 and does 6 has not stopped
        // early; judging them against the plan's 8 would record a failed set
        // for a change they made deliberately, and after #137 that reaches the
        // RPE record. From database v20 the row stores the working target it
        // was judged against (workingReps, workingDurationS, via
        // completedSetOf) beside plannedReps and the actual count; from export
        // 1.23 both documents publish it as workingReps and workingDuration_s
        // beside plannedReps and plannedDuration_s. Its seconds
        // rule is TimedSetEndPolicy.fellShort, the function setTargetMet's
        // timed branch asks, so the screen and the record draw one boundary
        // (#168).
        val stoppedEarly =
            SetShortfallPolicy.atWrite(
                timed = p.isTimed,
                recordedS = p.actualDurationS,
                workingDurationS = p.targetDurationS,
                statedReps = p.manualReps,
                workingReps = p.targetReps,
            )
        // The lifter's tap is authoritative for effort, but a set that ended
        // short of its target is still a failed set — both facts are recorded.
        val written = ratings.onSetRecorded(p.targetReps, p.targetDurationS, stoppedEarly, p.rating)

        // Reusing an id already returned is what keeps a retry from writing the
        // set twice. The rating travels with the row rather than following it as
        // an update, so there is no second statement left to fail after the row
        // has landed.
        val setId =
            writtenSetId ?: recordPendingSet(sessionRepository, stateFlow, p, completedSetOf(p, analysis, written))
                .also { writtenSetId = it }
        ratings.attachTo(setId)
        // The row and every stream belonging to it are in one transactional
        // call above, so reaching here is the first moment the capture is
        // genuinely redundant. Discarded rather than left to accumulate: an
        // orphan that outlives the set it duplicates would offer the lifter a
        // recovery for a set they already have.
        journal?.discard()
        journal = null

        val restS = p.slot?.restS ?: DEFAULT_REST_S
        // How much of the rest is left now, against the instant frozen with
        // the write. That instant is a release that decided a hold's seconds
        // (#259), else the instant `RestStart.of` reads off the set's record --
        // a terminal cue `SetEnd.of` admits, or on a set no cadence ran the
        // lifter's last `+1 REP` tap (#284 H1) -- and a set with none of those
        // falls back to the instant the write froze. #172. Since #141 a
        // guided set the lifter ended early is not in that group (`endSet`
        // speaks `SetEnd.STOPPED` before freezing the buffer), since #295
        // neither is a timed set its clock ended, whose `Time` is terminal,
        // and since #288 neither is a timed set the lifter
        // ended with the timed voice on, which says `Set ended` at the tap.
        // It is READ here rather than worked out again, because
        // #178 gave it a second reader in the rest-HR window and two
        // computations of one instant is how they came to disagree.
        val restRemainingS = RestClockPolicy.remainingS(restS, p.restStartedAtMs, System.currentTimeMillis())
        stateFlow.value = restingState(stateFlow.value, p, analysis, written, restS, restRemainingS)
        pendingWrite = null
        writtenSetId = null
        startRestCountdown()
    }

    /**
     * A free function since #280, for [liveFeedOf]'s reason: `RecordViewModel`
     * is what detekt's `LargeClass` counts, and lifting this loop out of the
     * class is what makes room for the fallback branches above.
     * Behaviour-preserving -- the same loop over the same flow, with the voice
     * passed in rather than read from the field.
     */
    private fun startRestCountdown() {
        restJob?.cancel()
        restJob = viewModelScope.restCountdown(stateFlow) { voice }
    }

    /**
     * Correct a mistapped effort rating from the rest screen. The tap can change
     * how the set FELT, but it cannot erase the fact that the set ended short of
     * its target — that verdict comes from the rep count, not from an opinion.
     */
    fun rateLastSet(rpe: Int?, failed: Boolean) = applyRating(stateFlow, rpe, failed, ratings, container.appScope)

    fun toggleLastSetWarmup() = applyWarmupMark(stateFlow, ratings, container.appScope)

    fun limitLastSet(limiter: SetLimiter?, note: String? = null) =
        applyLimiter(stateFlow, limiter, note, ratings, container.appScope)

    /** One tap of the prep control; the work is in the free [applyPrepAdjustment]. */
    fun adjustPrep(deltaS: Int) = applyPrepAdjustment(stateFlow.value, deltaS, container.appScope, container.settings)

    /** Advance to the next planned set; [startedNextSetState] says whether there is one (#195). */
    fun startNextSet() {
        val close = stateFlow.value.sessionClose
        stateFlow.value = startedNextSetState(stateFlow.value) ?: return
        if (stateFlow.value.sessionClose != close) closer.discard()
        restJob?.cancel()
        beginSet()
    }

    /**
     * Close the session the lifter just asked to finish.
     *
     * This was the last durable writer on this screen still running on
     * `viewModelScope`, and the pop cancels that scope wherever the write has
     * got to: inside `sessionById`, inside the read of every set row, or inside
     * the update itself. What that costs is not the timestamp. `endedAtMs`,
     * `hrAvgBpm` and `hrMaxBpm` are all rebuildable later from rows that are
     * already durable — the set rows carry their own end times and their own
     * heart-rate columns. `hrvRmssdMs` is not. Its input is [sessionRrMs],
     * accumulated across READY, IN_SET and RESTING, and each of those windows
     * reaches storage on its own: IN_SET as the set's `hrm` stream, READY and
     * each inter-set rest as the following set's `rest_before_hrm` stream, and
     * the window after the last set as `rest_after_hrm` written by the close
     * below (#109). What is held here and nowhere else is the accumulated
     * list itself and the single `hrvRmssdMs` computed from it.
     *
     * So the work moves to `appScope`, joining the set write and the two rest
     * screen corrections, and on `Dispatchers.Main.immediate` for the reason
     * [launchSetWrite] documents: `appScope` is `SupervisorJob() +
     * Dispatchers.Default`, and every `stateFlow.value = stateFlow.value.copy()`
     * in this file is a non-atomic read-modify-write.
     *
     * Everything the close needs is frozen here, above the launch, rather than
     * read inside it. That is the freeze [PendingSetWrite] performs and it is
     * what makes the retry a retry.
     *
     * The consequence to weigh, named rather than buried: a lifter who taps
     * Finish and then leaves before it lands now gets the finish, where
     * cancellation used to win. Cancellation winning was never a decision — it
     * was an artefact of the scope. Honouring the finish writes an end time that
     * was measured when they asked, a summary over the sets that exist, and the
     * HRV computed over the intervals the session received; nothing false is
     * written. The screen no longer
     * offers "Leave without finishing" during that window at all, which is what
     * makes this a completed instruction rather than a contradicted one.
     *
     * [sessionRpe] is the lifter's own 1-to-10 answer for the whole session,
     * or null where they skipped it or were never asked (#159). It is frozen
     * with everything else, so a retry after a failed close writes the answer
     * they actually gave rather than nothing. Null is a real outcome and not a
     * fallback: an unrated session records an absence, and no midpoint is
     * substituted for it anywhere between here and the export.
     */
    fun finishSession(sessionRpe: Int?) {
        restJob?.cancel()
        stateFlow.value = stateFlow.value.copy(askingSessionRpe = false)
        closer.close(
            sessionId = stateFlow.value.sessionId,
            endedAtMs = System.currentTimeMillis(),
            // Snapshotted, not handed the live list: the passive HR collector
            // keeps appending to it for as long as this ViewModel lives.
            rrMs = SessionResumePolicy.closeRrMs(stateFlow.value.resumedAtOrderIdx != null, sessionRrMs.toList()),
            sessionRpe = sessionRpe,
            restHrSamples = closeRestHrOf(stateFlow.value, restHrBuffer.toList()),
            // Snapshotted with everything else the close freezes (#300). The
            // list is the lifter's own decisions and exists nowhere durable
            // until this write lands.
            skippedSets = stateFlow.value.skippedSets,
            onState = ::onSessionCloseState,
            onClosed = ::onSessionClosed,
        )
    }

    /**
     * Ask how the session felt, before closing it (#159).
     *
     * The rest and ready screens' Finish session control lands here rather
     * than on [finishSession], so the rating is asked for at the one moment the
     * lifter has finished and is still holding the phone. There is no other
     * moment: the close writes the column once and nothing corrects it
     * afterwards.
     *
     * NO PARAMETER AND NO DEFAULT ON [finishSession], deliberately. Every route
     * that closes a session now states its own answer at its own call site --
     * a number, or null for the skip. The exit dialog's Finish session asks
     * through here too (UX review 2026-11-06, rest F7). A default would let a
     * new caller record an absence without deciding to.
     */
    fun askSessionRpe() {
        if (stateFlow.value.sessionClose != SessionCloseState.NONE) return
        stateFlow.value = stateFlow.value.copy(askingSessionRpe = true)
    }

    /**
     * Close the session again after a close that failed, from the copy frozen
     * when the lifter first asked. Nothing is recomputed and nothing is re-read
     * from the clock.
     */
    fun retrySessionClose() {
        if (RestControl.RETRY_FINISH !in RestControlPolicy.controls(stateFlow.value.sessionClose)) return
        closer.retry(::onSessionCloseState, ::onSessionClosed)
    }

    private fun onSessionCloseState(close: SessionCloseState, unwritten: UnwrittenClose?) {
        stateFlow.value = stateFlow.value.copy(sessionClose = close, closeUnwritten = unwritten)
    }

    /**
     * The session is closed. The screen has no further use for the service.
     *
     * [RecordingHold.SESSION] rather than the close's own hold, and getting that
     * wrong is a real hazard rather than a naming quibble: this runs inside
     * [SessionCloser]'s try, so its `finally` releases
     * [RecordingHold.SESSION_CLOSE] a moment later and that release is what
     * emits the stop. Releasing the close's hold here instead would leave the
     * screen's hold held with nothing able to give it up, and `FinishedStage`
     * navigates on a tap and never on its own — so the lifter would sit on the
     * finished-session screen with a "Recording session" notification that
     * nothing takes down.
     */
    private fun onSessionClosed() {
        holds.release(RecordingHold.SESSION)
        stateFlow.value = closedState(stateFlow.value)
    }

    /** "Continue it" on the resume prompt (#48); every decision is [continueOffered]'s. */
    fun continueSession() = viewModelScope.continueOffered(sessionRepository, stateFlow, ::startPlanSession)

    /** "Start a new one": the earlier row is left exactly as it is (#48). */
    fun declineResume() = stateFlow.value.copy(resumeOffer = null).let { stateFlow.value = it }

    /** Back to the session picker; every decision is [previewCancelledState]'s. */
    fun abandonSetup() = previewCancelledState(stateFlow.value).let { stateFlow.value = it }

    /**
     * The record flow's owner is going away: the "record" nav entry was popped
     * — RecordScreen draws a Back button in the top bar in every stage — or the
     * Activity is finishing.
     *
     * `viewModelScope` is ALREADY cancelled by the time this runs, so cleanup
     * launched there would compile, run nothing, and report nothing.
     * `ViewModel.clear()` closes the scope closeable and only then calls this;
     * in lifecycle 2.8.7 that is `ViewModelImpl.clear()` walking
     * `keyToCloseables`, where `viewModelScope` is registered under
     * `...ViewModelCoroutineScope.JOB_KEY`, and `CloseableCoroutineScope.close`
     * is a bare cancel of the context. Everything here is therefore called
     * inline.
     *
     * This gives up the screen's reason to run the foreground service. It no
     * longer stops it. `RecordingService.start` fires on every [beginSet], and
     * the stop was once reachable only from [finishSession] — so leaving by any
     * other route left the service running with nothing else able to stop it —
     * but the stop now comes from whichever reason is the last to go away, and
     * on this path that is usually the set write, a moment later.
     *
     * The history is kept because both halves of it were true in turn. This
     * function used to explain that stopping here was safe because no recording
     * survives the instance: both sample collectors are `viewModelScope`-bound
     * and `imuBuffer`/`hrBuffer` go with it. That stopped being true when
     * [endSet] began copying those buffers into a [PendingSetWrite] BEFORE
     * launching a write that runs on `appScope` — a set can be in the middle of
     * being stored at the moment this runs, and its samples are in this process
     * and nowhere else until the insert lands. The correction was recorded and
     * the stop left unconditional anyway, deferred to a field measurement. What
     * changed is not that the measurement arrived. It is that the same window
     * opened over the session close, which the screen advertises as safe to
     * leave in as many words, over an `hrvRmssdMs` that no later reprocessing
     * can rebuild.
     *
     * Deferred, never skipped. The two writes that can outlive this screen give
     * their reasons up in a `finally`, so a write that failed releases exactly
     * as a write that landed, and the "Recording session" notification cannot
     * be stranded by anything short of the process dying.
     *
     * This writes nothing to the database, and that is now a settled ruling
     * rather than deferred work. The session row is left open with `endedAtMs`
     * null, which is the honest state: the session was left, not finished.
     * Since #48 a null end time no longer means only "abandoned". A row left
     * open with a set inside `SessionResumePolicy.RESUME_WINDOW_MS` is offered
     * for continuing on the next visit to Record, so null now means "left and
     * not finished, and possibly still to be continued"; the row a lifter
     * continues gets its end time from the finish they ask for. This
     * paragraph said null was "the only signal anywhere that the session was
     * abandoned" and that the column had exactly one reader; both went stale
     * with #48 and are corrected here rather than deleted.
     * `SessionEntity.endedAtMs` has two readers: `Exporters`, which builds the
     * export under `explicitNulls = false` and so omits the key entirely while
     * it is null, and `SessionRepository.latestSession`, which reads it for
     * the resume question. The published schema does not require it, so
     * nothing downstream breaks on the absence.
     *
     * Four reasons, against closing it here:
     *
     *  - It would override a choice the lifter just made. The RESTING exit
     *    prompt offers "Leave without finishing" and says in as many words that
     *    the session stays open, to be continued from Record or left without an
     *    end time (#48). A close on this path makes both branches of that prompt
     *    do the same thing, and leaves nothing to continue.
     *  - The stages that reach here with a session row are IN_SET and RESTING,
     *    and RESTING is exactly the deliberate-abandonment case. There is no
     *    third bucket to close.
     *  - There is no timestamp to write. `System.currentTimeMillis()` here
     *    measures when the screen was destroyed, which can be long after the
     *    last rep; the honest measured alternative, the last set's own
     *    `endedAtMs`, means something different from what a deliberate finish
     *    writes into the same column.
     *  - It could not be complete. This function is not called on a task swipe
     *    or a process kill, so `endedAtMs == null` would stop meaning "left
     *    without a finish" and start meaning "left in one of the ways that
     *    happen not to run this". Today every way of leaving writes the same
     *    null, and the resume question reads it the same whichever way it was.
     *
     * What piece 4 does instead is make the close the lifter DOES ask for
     * survive this screen going away; see [finishSession].
     */
    override fun onCleared() {
        autoConnect.holdBatteryRefresh(false)
        voice?.shutdown()
        voice = null
        holds.release(RecordingHold.SESSION)
        super.onCleared()
    }

    companion object {
        const val DEFAULT_REST_S = 150
        const val REST_COUNTDOWN_FROM_S = 3

        /** ~2 minutes of beats at typical training heart rates. */
        const val ROLLING_HRV_BEATS = 150
    }
}
