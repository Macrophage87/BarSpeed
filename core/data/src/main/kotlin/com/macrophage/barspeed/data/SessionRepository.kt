package com.macrophage.barspeed.data

import com.macrophage.barspeed.dsp.ImuCsv
import com.macrophage.barspeed.dsp.LivePeak
import com.macrophage.barspeed.dsp.SetAnalysis
import com.macrophage.barspeed.hrm.HrTrust
import com.macrophage.barspeed.model.CustomExerciseRepair
import com.macrophage.barspeed.model.ExerciseDef
import com.macrophage.barspeed.model.FinalRestWindowDecision
import com.macrophage.barspeed.model.FinalRestWindowPolicy
import com.macrophage.barspeed.model.HoldEndSource
import com.macrophage.barspeed.model.HrSample
import com.macrophage.barspeed.model.ImuSample
import com.macrophage.barspeed.model.LatestSession
import com.macrophage.barspeed.model.PrepWindow
import com.macrophage.barspeed.model.RecordedSensors
import com.macrophage.barspeed.model.RecordedTimeZone
import com.macrophage.barspeed.model.ResolvedGeometry
import com.macrophage.barspeed.model.SecondaryCapture
import com.macrophage.barspeed.model.SensorCapturePolicy
import com.macrophage.barspeed.model.SessionExport
import com.macrophage.barspeed.model.SessionHeartRate
import com.macrophage.barspeed.model.SessionRpe
import com.macrophage.barspeed.model.SkippedSet
import com.macrophage.barspeed.model.StoredExerciseRow
import com.macrophage.barspeed.model.StoredSet
import com.macrophage.barspeed.model.VoiceCue
import com.macrophage.barspeed.model.VoidSetPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlin.coroutines.CoroutineContext

/** Everything the record flow needs to persist about a finished set. */
data class CompletedSet(
    val exerciseId: String,
    val exerciseName: String,
    val loadKg: Double,
    val plannedLoadKg: Double?,
    /**
     * The load the set RAN against, resolved when it ended, on [loadKg]'s
     * body-weight-inclusive scale (#157). [SetRecordEntity.workingLoadKg]
     * states what the column means; this is the object that fills it.
     *
     * Non-null with no default: every set has a load, and a defaulted
     * parameter is one a call site can silently stop passing. At the moment a
     * set is written it equals [loadKg]; the two part only when a rest-screen
     * correction later overwrites the row's `loadKg`.
     */
    val workingLoadKg: Double,
    /**
     * The body weight [loadKg] was computed with, or null where no body-weight
     * term went into it (#220). [SetRecordEntity.bodyWeightKg] states the three
     * cases null covers; this is the object that fills it.
     */
    val bodyWeightKg: Double? = null,
    /**
     * Which question this set's [rpe] answers, as the published word (#244).
     *
     * [SetRecordEntity.rpeScale] states what the word is, why it is the
     * RESOLVED scale rather than the plan's declaration, and what null means;
     * this is the object that fills it. Null on a set recorded by a caller
     * that does not supply one, which no shipped call site is.
     */
    val rpeScale: String? = null,
    val plannedReps: Int?,
    /**
     * The rep count the set RAN against, or null on a set with no rep target
     * (#157). [SetRecordEntity.workingReps] states what the column means; this
     * is the object that fills it.
     */
    val workingReps: Int? = null,
    /** Lifter-counted reps for sensorless sets; overrides the analysis count. */
    val manualReps: Int? = null,
    /**
     * What the sensor's live detector counted during the set, or null where no
     * live counter ran (#286).
     *
     * [SetRecordEntity.liveReps] states what the column means and what its null
     * covers; this is the object that fills it. It is the count the LIFTER
     * HEARD, so it goes on the row even when [manualReps] corrects it -- the
     * pair is what lets the export publish `corrected` beside the figure that
     * was corrected.
     *
     * `RepCountPolicy.recorded` in `:core:model` is what produces the pair, and
     * it never returns a stated count beside a live one except on a corrected
     * sensor set.
     */
    val liveReps: Int? = null,
    /**
     * Whether the live tracker stayed within its displacement bound for the
     * whole set, or null where no live tracker covered the set (#302). The
     * caller reads it off `StreamingSetTracker.publishedCountTrusted`.
     *
     * Stored inside `analysisJson` as `SetAnalysis.liveCountTrusted` rather
     * than in a column: [recordSet] copies it onto the analysis it encodes, so
     * `DATABASE_VERSION` does not move. It overwrites whatever the analysis
     * carried there, which is always null -- `SetAnalyzer` never sets it.
     */
    val liveCountTrusted: Boolean? = null,
    /**
     * The live peak figures of an explosive pull the sensor counted, one per
     * rep that had one, or null on every other set. The caller reads them off
     * `ExplosivePeakMeter.recorded` as the set ends.
     *
     * Stored inside `analysisJson` as `SetAnalysis.livePeaks`, by
     * [liveCountTrusted]'s route, so `DATABASE_VERSION` does not move. An
     * empty list is stored as null: a meter that ran and matched no rep has
     * nothing to compare.
     */
    val livePeaks: List<LivePeak>? = null,
    /**
     * Timed sets (planks, carries): recorded and planned hold/carry seconds.
     *
     * `actualDurationS` is the seconds the set was working to on a set that
     * ran to its planned end (#168) -- `plannedDurationS` unless the lifter
     * changed the hold in the change-set dialog, in which case theirs -- the
     * span to the release the sensor read on a hold let go of before the phone
     * was reached (#259), the span to the tap where no release was found or the
     * one found was refused, and the stated figure on one corrected afterwards
     * from the rest screen. This is the object [SessionRepository.recordSet]
     * fills [SetRecordEntity] from, so the two carry the same four cases --
     * and WHICH of them a given row is in is [durationEndedBy], from database
     * v19.
     */
    val actualDurationS: Int? = null,
    /**
     * Which of the four things that can end a hold produced [actualDurationS]:
     * `HoldEndSource`'s published word, or null on a set that is not timed
     * (#259).
     *
     * Decided in `:app` by `HoldEndPolicy` at the same moment the seconds are,
     * and carried here rather than re-derived: the release instant the sensor
     * case rests on is read off the frozen in-set stream, which this repository
     * never sees as samples.
     */
    val durationEndedBy: String? = null,
    val plannedDurationS: Int? = null,
    /**
     * The hold seconds the set RAN against, or null on a set that is not timed
     * (#157). [SetRecordEntity.workingDurationS] states what the column means.
     */
    val workingDurationS: Int? = null,
    /**
     * The side this set WORKED: "left", "right", or null on bilateral work.
     *
     * Since #215 this is the lifter's own choice where they made one on the
     * change-next-set control, and the plan's prescription otherwise. Before
     * it, it was always a copy of the prescription and no reading of the row
     * could say which limb moved (#144).
     */
    val side: String? = null,
    /**
     * The side the PLAN prescribed, frozen beside [side] the way
     * [plannedReps] is frozen beside the count.
     *
     * Null on bilateral work, on an ad-hoc set, on an appended set -- nothing
     * prescribed any of those -- and on every set recorded before database
     * v14.
     */
    val plannedSide: String? = null,
    val tempo: String?,
    /**
     * The tempo the PLAN declared, frozen at flatten, beside [tempo], which is
     * the working one (#157). [SetRecordEntity.plannedTempo] states what its
     * null covers.
     */
    val plannedTempo: String? = null,
    val targetMeanConVelMps: Double?,
    val velocityLossStopPct: Double?,
    val plannedRestS: Int?,
    /**
     * The instant the rest after this set runs from, epoch-ms (#157) -- the
     * value `RestClockPolicy.startedAtMs` gave at the set-end freeze.
     * [SetRecordEntity.restStartedAtMs] states why it is stored.
     *
     * Non-null with no default, [workingLoadKg]'s reason: every set the
     * recorder writes has a rest instant, and a defaulted parameter is one a
     * call site can silently stop passing -- the export's measured rest would
     * then go absent on every new set with nothing to red. The column stays
     * nullable, because a row written before v20 has none.
     */
    val restStartedAtMs: Long,
    /**
     * The prep prescribed before this set, and the prep the caller handed the
     * voice guide, in whole seconds.
     *
     * Both null on a set that ran no voice guide -- see [SetRecordEntity.plannedPrepS],
     * which is the pair these two become. They have no default, deliberately:
     * a defaulted parameter is one a call site can silently stop passing, and
     * the RESOLVED prep exists only at recording time. Null is a legitimate
     * value here and has to be written out.
     */
    val plannedPrepS: Int?,
    val prepS: Int?,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val analysis: SetAnalysis,
    /**
     * The direction and sensor geometry [analysis] was produced with.
     *
     * Captured at set end rather than looked up later: the resolution combines
     * a plan's declarations with the built-in definition, and neither the plan
     * nor the built-in list is guaranteed to still say the same thing when the
     * session is exported.
     */
    val geometry: ResolvedGeometry? = null,
    val imuSamples: List<ImuSample>,
    val hrSamples: List<HrSample>,
    /**
     * Heart rate recorded during the rest window BEFORE this set, issue #90.
     *
     * Empty when nothing was captured -- no strap, or the first set of a
     * session begun without a READY window. Empty is not zero and is not a
     * measurement; it simply writes no stream.
     *
     * RAW, and that is a requirement rather than an incidental. These samples
     * must be every notification the strap sent, duplicates included, the same
     * way [hrSamples] is. Issue #81 de-duplicates the two ANALYSIS
     * accumulators and deliberately leaves the raw capture untouched, because
     * the raw capture is the only irreplaceable artifact and a later reader may
     * know more than this code does. A de-duplicated stream stored here would
     * look entirely plausible and would silently destroy the only data anyone
     * could ever use to measure #81's cost at resting heart rates.
     */
    val restHrSamples: List<HrSample> = emptyList(),
    /** Spoken cues during the set, epoch-ms stamped for IMU cross-reference. */
    val voiceCues: List<VoiceCue> = emptyList(),
    /**
     * The instants this set's counter advanced, epoch-ms, issue #158 -- on a
     * guided set the cadence guide's per-cycle count, not observed reps (#294).
     *
     * Empty is the ordinary case and does NOT mean no rep was performed: marks
     * exist only where something counted them out loud -- the lifter's `+1
     * REP` tap or the guided cadence runner -- and a sensor-counted set
     * produces none at all. The segmenter's reps carry an ordinal index and no
     * instant, so nothing can supply these after the fact.
     */
    val repMarks: List<Long> = emptyList(),
    /**
     * How the set was rated at the moment it ended, stored with the row rather
     * than updated onto it afterwards.
     *
     * The effort tile IS the end-set control, so the rating is part of the same
     * gesture that finished the set and is captured once. Writing it as a
     * second statement left a window in which the row existed rated as nothing:
     * a set the lifter tapped as failed would read as an unremarkable set if
     * anything went wrong between the two, and no screen can edit a set's
     * rating once the rest screen is gone.
     *
     * The defaults are the same values [SetRecordEntity] defaults to, so a set
     * recorded without a rating is stored exactly as it was before.
     */
    val rpe: Int? = null,
    val failed: Boolean = false,
    val warmup: Boolean = false,
    /**
     * True when the lifter APPENDED this set to the exercise mid-session
     * rather than the plan prescribing it (#177). See
     * [SetRecordEntity.added], where what the flag means and why it is a
     * column rather than a derivation is stated once.
     */
    val added: Boolean = false,
    /**
     * How many accelerometers this set was armed with and which stream was
     * analysed, or null on the ordinary one-sensor set (#156).
     *
     * Null covers both "one bar sensor" and "recorded by a build that could
     * not capture two". It does NOT cover a set that met two PAIRED units it
     * could not tell apart -- that carries a declaration naming the gap,
     * because the gap is recoverable from nothing else.
     */
    val sensors: RecordedSensors? = null,
    /**
     * The second accelerometer's capture, or null when there was not one.
     *
     * A role and its samples as ONE object rather than two parallel fields, so
     * that samples cannot exist without a label. The alternative -- a bare
     * `imuSamplesB` list beside a nullable role -- makes a state constructible
     * in which a full stream has no role, and every way out of that state is
     * bad: dropping it is silent data loss, and writing it with a guessed role
     * puts a fabricated provenance on a real capture. Making it unconstructible
     * is cheaper than choosing.
     *
     * [imuSamples] keeps its exact meaning: the ANALYSED stream, whatever role
     * it carries.
     */
    val secondary: SecondaryCapture? = null,
    /**
     * Where this set's prep was, or null when the set has none to state
     * (#185).
     *
     * Built by `PrepWindowPolicy` in `:core:model` and by nothing else. Null on
     * a set that ran no prep, on one ended while its prep was still running,
     * on every set recorded by a build that could not state one, and on a set
     * whose only durable copy is its `SetJournal` zip, which holds the prep's
     * samples and has no prep concept at all -- four different reasons for
     * the same silence, and none of them is a claim that the lifter was never
     * stationary.
     *
     * Defaulted last, so a positional constructor call in a test or a screen
     * keeps compiling and keeps meaning what it meant.
     */
    val prepWindow: PrepWindow? = null,
    /**
     * Whether this set's work phase ever began (#216), or null where the
     * caller cannot say.
     *
     * `AbandonedSetPolicy.workBegan` in `:core:model` is what answers it, and
     * nothing else may. Defaulted last for [prepWindow]'s reason, and the
     * default is null rather than true: a caller that stops passing it says
     * "the app could not observe this", which is the state every pre-v15 row
     * is in, and never "the work began".
     */
    val workBegan: Boolean? = null,
    /**
     * Whether the LIFTER called this set failed, as against the app deriving
     * it (#216), or null where the caller cannot say.
     *
     * Beside [failed], never inside it: [failed] is the OR of the tap and the
     * derived shortfall and stays exactly that.
     */
    val failedByLifter: Boolean? = null,
    /**
     * True when this set is being written from an interrupted set's capture
     * rather than by the set ending (#100). [SetRecordEntity.recovered] states
     * what the flag means; this is the object that fills it.
     *
     * Defaulted false, and the default is the truth for every caller but one:
     * the record screen writes a set because it ended, and only the recovery
     * of a journal left behind by a killed process writes one that did not.
     */
    val recovered: Boolean = false,
)

/**
 * What a session row is opened with, carried by the first set of a session so
 * the two can reach the database together (#48).
 *
 * [timeZone] has no default, for [SessionRepository.startSession]'s reason: it
 * is a fact that exists only at recording time, and a defaulted field is one a
 * caller can silently stop filling. Null is a legitimate value, written out.
 */
data class SessionOpening(
    val planName: String?,
    val planSessionName: String?,
    val startedAtMs: Long,
    val timeZone: RecordedTimeZone?,
)

/** The two ids [SessionRepository.recordFirstSet] produced: the session it opened and its first set. */
data class RecordedFirstSet(val sessionId: Long, val setId: Long)

class SessionRepository(
    private val sessionDao: SessionDao,
    private val exerciseDao: ExerciseDao,
    private val json: Json = Json { ignoreUnknownKeys = true },
    /**
     * Where a set's row and streams are built -- the streams CSV-encoded and
     * gzipped -- before the insert (#36). Defaulted last, so every positional
     * call keeps compiling and keeps meaning what it meant; a test passes its
     * own to see the work reach it, which is why it is `internal`.
     */
    internal val encodeContext: CoroutineContext = Dispatchers.Default,
) {
    val sessions: Flow<List<SessionEntity>> = sessionDao.observeSessions()

    /**
     * Open a session row.
     *
     * [timeZone] is the device's zone and UTC offset as the caller observed
     * them, and it has no default on purpose: a defaulted parameter is one a
     * call site can silently stop passing, and this is a fact that exists only
     * at recording time. Null is a legitimate value — it means the caller could
     * not establish one — but it has to be written out.
     */
    suspend fun startSession(
        planName: String?,
        planSessionName: String?,
        startedAtMs: Long,
        timeZone: RecordedTimeZone?,
    ): Long = sessionDao.insertSession(
        sessionEntityOf(SessionOpening(planName, planSessionName, startedAtMs, timeZone)),
    )

    private fun sessionEntityOf(opening: SessionOpening) = SessionEntity(
        startedAtMs = opening.startedAtMs,
        // Written as a pair or not at all. The columns are separately
        // nullable because Room has no other option, but a row carrying
        // an offset and no zone is a state nothing here produces.
        zoneId = opening.timeZone?.id,
        utcOffsetMinutes = opening.timeZone?.utcOffsetMinutes,
        planName = opening.planName,
        planSessionName = opening.planSessionName,
    )

    /**
     * Store the FIRST set of a session, opening the session row it hangs off
     * (#48).
     *
     * One transactional DAO call, [SessionDao.insertSessionWithFirstSet]: the
     * row, the set under it and the set's streams land together or not at
     * all. As two writes -- the row, then the set -- a set insert that failed
     * left the row behind with no set under it, and Home drew a 0-set session
     * card for a workout that recorded nothing. Whether the database commits
     * them together is Room's `@Transaction`, which no test here can observe.
     *
     * The row and the streams are built on [encodeContext] first, as
     * [recordSet]'s are.
     */
    suspend fun recordFirstSet(opening: SessionOpening, orderIdx: Int, set: CompletedSet): RecordedFirstSet {
        // The set row's sessionId is a placeholder; the DAO stamps the real one.
        val (row, streams) = withContext(encodeContext) { setRowOf(0L, orderIdx, set) to streamsOf(set) }
        val (sessionId, setId) = sessionDao.insertSessionWithFirstSet(sessionEntityOf(opening), row, streams)
        return RecordedFirstSet(sessionId, setId)
    }

    /**
     * Store one finished set: the row, every raw stream belonging to it, and
     * the rating it ended with, in a single transactional DAO call.
     *
     * One call, not four. The row and its streams used to go in separately,
     * which left a set row in history whose gzipped IMU stream could be
     * missing -- the set reads as saved while the capture everything derived
     * stays recoverable from is gone. Nothing in the repository interleaves
     * with them now; whether the database commits them together is Room's
     * `@Transaction` on [SessionDao.insertSetWithStreams], which no test here
     * can observe.
     *
     * The row and its streams are built on [encodeContext], not on the
     * caller's thread (#36). Building them CSV-encodes and gzips the whole
     * capture, and the record screen calls this from the main thread.
     */
    suspend fun recordSet(sessionId: Long, orderIdx: Int, set: CompletedSet): Long {
        val (row, streams) = withContext(encodeContext) { setRowOf(sessionId, orderIdx, set) to streamsOf(set) }
        return sessionDao.insertSetWithStreams(row, streams)
    }

    /**
     * Every raw stream belonging to [set], CSV-encoded and gzipped. This is
     * the expensive half of a set write: the whole IMU capture is encoded and
     * compressed here, once per stream.
     */
    private fun streamsOf(set: CompletedSet): List<RawStreamEntity> =
        // setId is stamped by the DAO once the row exists; these carry a
        // placeholder until then.
        buildList {
            if (set.imuSamples.isNotEmpty()) {
                add(
                    RawStreamEntity(
                        setId = 0L,
                        kind = RawStreamEntity.KIND_IMU,
                        csvGzip = Gzip.compress(ImuCsv.encode(set.imuSamples)),
                        sampleRateHz = set.analysis.sampleRateHz,
                        // The role of the stream the DSP analysed, and null on
                        // a one-sensor set -- where there is no second stream
                        // to tell it from, and a label nobody assigned would
                        // state which physical unit the capture came from.
                        role = set.sensors?.analysed?.let(SensorCapturePolicy::wireOf),
                    ),
                )
            }
            // The second accelerometer, immediately after the one its figures
            // are NOT drawn from, so the archive lists the set's own analysed
            // capture first (#156).
            //
            // sampleRateHz is null and that is the whole of the reasoning: the
            // column holds `analysis.sampleRateHz`, measured over the stream
            // the DSP analysed, and there is no analysis of this one. Anything
            // written here is either a fabrication or a second, differently
            // derived quantity in a column that already means one thing.
            // Nothing is lost -- the exporter measures a rate from the stream
            // itself and treats the column only as a fallback.
            //
            // Written only when samples exist. An armed unit that captured
            // nothing gets no row, because a row holding a header and no data
            // would publish a stream that recorded nothing; the DECLARATION
            // below is what says the role was armed, and the pair of those two
            // facts is what makes a flat battery readable afterwards.
            set.secondary?.takeIf { it.samples.isNotEmpty() }?.let { secondary ->
                add(
                    RawStreamEntity(
                        setId = 0L,
                        kind = RawStreamEntity.KIND_IMU,
                        csvGzip = Gzip.compress(ImuCsv.encode(secondary.samples)),
                        sampleRateHz = null,
                        role = SensorCapturePolicy.wireOf(secondary.role),
                    ),
                )
            }
            if (set.hrSamples.isNotEmpty()) {
                add(
                    RawStreamEntity(
                        setId = 0L,
                        kind = RawStreamEntity.KIND_HRM,
                        csvGzip = Gzip.compress(HrCsv.encode(set.hrSamples)),
                    ),
                )
            }
            if (set.restHrSamples.isNotEmpty()) {
                add(
                    RawStreamEntity(
                        setId = 0L,
                        kind = RawStreamEntity.KIND_REST_BEFORE_HRM,
                        csvGzip = Gzip.compress(HrCsv.encode(set.restHrSamples)),
                    ),
                )
            }
            if (set.voiceCues.isNotEmpty()) {
                add(
                    RawStreamEntity(
                        setId = 0L,
                        kind = RawStreamEntity.KIND_CUES,
                        csvGzip = Gzip.compress(CueCsv.encode(set.voiceCues)),
                    ),
                )
            }
            // Last, and beside the cue track on purpose: the two are the
            // set's two clocks and the pair is only readable together. A cue
            // is what the app SAID, on a schedule; a mark is what was
            // COUNTED. Written only when marks exist, because an empty file
            // would claim the app counted and counted nothing -- false on
            // every sensor-counted set, which never counts out loud at all.
            if (set.repMarks.isNotEmpty()) {
                add(
                    RawStreamEntity(
                        setId = 0L,
                        kind = RawStreamEntity.KIND_REPS,
                        csvGzip = Gzip.compress(RepMarkCsv.encode(set.repMarks)),
                    ),
                )
            }
            // Where the prep was, for the sets that had one (#185). Written
            // only when the set stated a window: no prep, or a prep the set
            // was ended during, leaves no row, and an empty file would be a
            // bracket a reader would look for a stationary period inside.
            //
            // No sampleRateHz and no role. One interval has no cadence to
            // state, and it came from no sensor -- the rate column means the
            // rate the DSP analysed a stream at, and a figure here would label
            // this row with another stream's.
            set.prepWindow?.let { window ->
                add(
                    RawStreamEntity(
                        setId = 0L,
                        kind = RawStreamEntity.KIND_PREP,
                        csvGzip = Gzip.compress(PrepWindowCsv.encode(window)),
                    ),
                )
            }
        }

    private fun setRowOf(sessionId: Long, orderIdx: Int, set: CompletedSet): SetRecordEntity {
        // Summarised over the samples the strap's own report supports, not
        // over every sample that arrived. A bpm of zero is the strap saying it
        // has no reading, and a reported R-R interval of zero is a claim that
        // no time passed between two beats; averaging either in as a value is
        // how a strap lying on a table came to publish a plausible resting
        // heart rate. What is stored is untouched -- the gzipped stream
        // keeps every sample, zeros included.
        val hr = HrTrust.summarize(set.hrSamples)
        return SetRecordEntity(
            sessionId = sessionId,
            orderIdx = orderIdx,
            exerciseId = set.exerciseId,
            exerciseName = set.exerciseName,
            loadKg = set.loadKg,
            plannedLoadKg = set.plannedLoadKg,
            // The planned / working / actual triple (#157): the target the
            // set RAN against, beside the plan's frozen figure and the
            // actual one. Copied as the caller froze them, never filled
            // from a sibling -- a working figure read off the plan is the
            // defect this column exists to end.
            workingLoadKg = set.workingLoadKg,
            // What the caller says the load arithmetic used, never a
            // lookup made here: the app holds one body weight and it
            // moves, so a reading taken at write time would already be a
            // different fact from the one totalKg added (#220).
            bodyWeightKg = set.bodyWeightKg,
            // The word the caller froze when the set ended, never a
            // reading of the plan taken here: the plan can have been
            // edited between the tap and this write (#244).
            rpeScale = set.rpeScale,
            // Three counters in precedence order, and the order is the
            // trust order rather than an accident: a count a PERSON stated
            // wins, then the count the sensor called while the lifter was
            // watching it, then the batch segmenter's -- which is what a
            // set nobody counted has always stored (#286).
            actualReps = set.manualReps ?: set.liveReps ?: set.analysis.reps.size,
            repsManual = set.manualReps != null,
            // Stored whether or not it is the figure above. A correction
            // rewrites actualReps and cannot reach this, which is the whole
            // point of the column: the sensor's own count survives the
            // lifter disagreeing with it.
            liveReps = set.liveReps,
            plannedReps = set.plannedReps,
            workingReps = set.workingReps,
            actualDurationS = set.actualDurationS,
            durationEndedBy = set.durationEndedBy,
            plannedDurationS = set.plannedDurationS,
            workingDurationS = set.workingDurationS,
            side = set.side,
            plannedSide = set.plannedSide,
            rpe = set.rpe,
            failed = set.failed,
            failedByLifter = set.failedByLifter,
            warmup = set.warmup,
            added = set.added,
            tempo = set.tempo,
            plannedTempo = set.plannedTempo,
            targetMeanConVelMps = set.targetMeanConVelMps,
            velocityLossStopPct = set.velocityLossStopPct,
            plannedRestS = set.plannedRestS,
            restStartedAtMs = set.restStartedAtMs,
            plannedPrepS = set.plannedPrepS,
            prepS = set.prepS,
            workBegan = set.workBegan,
            startedAtMs = set.startedAtMs,
            endedAtMs = set.endedAtMs,
            // The live tracker's latch rides in the analysis blob (#302), and an
            // explosive pull's live peaks beside it: null encodes to nothing, so
            // a set without one is stored byte for byte as it was before the
            // field existed.
            analysisJson = json.encodeToString(
                SetAnalysis.serializer(),
                set.analysis.copy(
                    liveCountTrusted = set.liveCountTrusted,
                    livePeaks = set.livePeaks?.takeIf { it.isNotEmpty() },
                ),
            ),
            // Which contract the blob above was computed under (#38): this
            // build's, because this build computed it and no later export
            // re-runs the analyzer. Read here, beside the blob, never by an
            // exporter, whose constant describes the DOCUMENT it writes.
            analysisSchemaVersion = SessionExport.SCHEMA_VERSION,
            // Copied as the caller states it (#100): only the recovery of an
            // interrupted set's capture states true, and a row it writes must
            // never read as a set that ended.
            recovered = set.recovered,
            // Written only when the caller states one. There is no default
            // to fall back on: an invented geometry reads exactly like a
            // measured one and would be believed.
            geometryJson =
            set.geometry?.let { json.encodeToString(ResolvedGeometry.serializer(), it) },
            // Written whenever the caller states one, which is every set
            // that is not the plain one-sensor case -- including a set
            // that met two PAIRED units it could not tell apart. What
            // arrived is observable from the streams; what was IN THE WAY
            // is observable from nothing, so leaving this null on a
            // shortfall would make it indistinguishable from an ordinary
            // one-sensor set forever.
            sensorsJson =
            set.sensors?.let { json.encodeToString(RecordedSensors.serializer(), it) },
            hrEndOfSetBpm = hr.endOfSetBpm,
            hrAvgBpm = hr.avgBpm,
            hrMaxBpm = hr.maxBpm,
        )
    }

    /**
     * Close a session: stamp when it ended, summarise its heart rate and store
     * how the whole thing felt.
     *
     * Written once per session or never. [SessionDao.updateSession] has one
     * caller and it is this function, so nothing corrects these five columns
     * afterwards, and a session that is already closed is therefore left exactly
     * as it is.
     *
     * That guard is not only about a duplicated end time. [hrvRmssdMs] is an
     * argument with a null default, copied onto the row unconditionally, so a
     * caller that omits it used to erase a stored HRV.
     * The heart-rate summary is recomputed from the set rows on every call, so a
     * later close would also replace a correct summary with one drawn from a set
     * list that has since changed.
     *
     * What it does not do, said plainly. Two callers already suspended inside
     * this function can both read a null end time before either writes, and that
     * is reachable: the rest screen's Finish button is an undebounced
     * `TextButton`, so two taps launch two coroutines. The guard closes the
     * sequential case, which is the common one; re-entry is refused in the
     * ViewModel, which is where the concurrent case is actually closed. A
     * `Mutex` here would be the wrong instrument for a residue whose whole harm
     * is an end time and an HRV differing by the gap between two taps.
     *
     * [sessionRpe] is the lifter's own 1-to-10 answer for the whole session
     * (#159), and it joins [hrvRmssdMs] in the population that guard protects
     * rather than the heart-rate summary. It is stated once, at the finish,
     * with no correction surface anywhere -- unlike a set's rpe, which the rest
     * screen can still change -- and it is recorded in no artifact, so a second
     * close overwriting it with the null of a caller that omitted the argument
     * would destroy the only copy. The guard above is what stops that, and the
     * pin is `a second close cannot erase or invent a session rating`.
     *
     * Passed through [SessionRpe.accepted], so a value off the published scale
     * is stored as absent rather than written or clamped. Nothing the app draws
     * can produce one -- the control is built from `SessionRpe.VALUES` -- so
     * one arriving here is a programming error at the last durable write of a
     * session, and dropping the rating is the only response that loses nothing
     * but the thing that went wrong. Clamping an 11 to 10 would record the
     * hardest session the lifter ever had; throwing would take [hrvRmssdMs]
     * down with the close.
     *
     * [skippedSets] is the prescribed sets the lifter dropped during the session
     * (#300), and it joins [sessionRpe] and [hrvRmssdMs] in the population the
     * guard above protects: the list is held only in `:app`'s heap while the
     * session runs, so a second close writing an empty one would erase every
     * skip the lifter made.
     */
    suspend fun endSession(
        sessionId: Long,
        endedAtMs: Long,
        hrvRmssdMs: Double? = null,
        sessionRpe: Int? = null,
        skippedSets: List<SkippedSet> = emptyList(),
    ) {
        val session = sessionDao.sessionById(sessionId) ?: return
        if (session.endedAtMs != null) return
        val sets = sessionDao.setsForSession(sessionId)
        // The one rule a reader of an unclosed session derives the same
        // figure by (#62); see SessionHeartRate.
        val hr = SessionHeartRate.aggregate(sets.map { it.hrAvgBpm }, sets.map { it.hrMaxBpm })
        sessionDao.updateSession(
            session.copy(
                endedAtMs = endedAtMs,
                hrAvgBpm = hr.avgBpm,
                hrMaxBpm = hr.maxBpm,
                hrvRmssdMs = hrvRmssdMs,
                sessionRpe = SessionRpe.accepted(sessionRpe),
                skippedSetsJson = encodeSkippedSets(skippedSets),
            ),
        )
    }

    /**
     * The rest window after the LAST set of a session, issue #109.
     *
     * SEPARATE FROM [endSession] and called after it, deliberately. The two
     * writes are not one transaction and cannot be: this one inserts onto a
     * row that is already durable, which is the second, non-atomic write path
     * `rest_before_hrm`'s forward attachment exists to avoid. The ordering is
     * chosen by what is unrecoverable -- `hrvRmssdMs` is held only in `:app`'s
     * heap and exists nowhere else, so the session close goes first and this
     * write can never delay or fail it.
     *
     * Both directions of failure are stated. If this throws, the caller's
     * close reports REST_UNSAVED (#333: the session write landed and only this
     * window is missing) and the frozen close is kept for a retry. The caller
     * does not call [endSession] again once it has landed, and the decision
     * below is guarded against inserting twice, so the retry never writes
     * twice, though it is not free: reaching this function again costs the
     * set list and that set's raw streams a second time -- two reads to
     * re-establish state before the retry can add the window that is missing.
     * [endSession]'s own guard against a second write still stands behind
     * that, for a caller that does call it again. If the process dies before
     * the caller reaches this line, the window is lost -- it lives only in
     * `:app`'s heap until here -- and that is the SAME durability every other
     * rest window has between one set and the next. What changes is that this
     * one now has a write to reach at all.
     *
     * Returns what was decided rather than a bare boolean, so a caller and a
     * reader can tell an absent strap from a session that recorded no set.
     * Nothing on the set row is touched: the set's own frozen heart-rate
     * columns describe the set, and this window is not part of it.
     */
    suspend fun recordFinalRestWindow(sessionId: Long, samples: List<HrSample>): FinalRestWindowDecision {
        // ORDER BY orderIdx with no secondary key and no uniqueness
        // constraint on that column (Daos.kt), so lastOrNull() is only as
        // correct as the caller's own counter discipline: two set rows
        // sharing an orderIdx would make this an unspecified SQLite tie
        // rather than a defined last set. RecordViewModel assigns orderIdx
        // from an in-memory, monotonically increasing setsCompleted, which
        // holds today; nothing at the schema level enforces it.
        val last = sessionDao.setsForSession(sessionId).lastOrNull()
        val decision =
            FinalRestWindowPolicy.decide(
                sampleCount = samples.size,
                hasSetToAttachTo = last != null,
                alreadyWritten =
                last != null &&
                    sessionDao.rawStreamsForSet(last.id)
                        .any { it.kind == RawStreamEntity.KIND_REST_AFTER_HRM },
            )
        // The insert, and only on WRITE. Every other branch is a refusal with
        // a name, and none of them writes a file: an empty CSV would claim a
        // window was captured and was silent, which is a different fact from
        // the strap having been off.
        if (decision == FinalRestWindowDecision.WRITE && last != null) {
            sessionDao.insertRawStream(
                RawStreamEntity(
                    setId = last.id,
                    kind = RawStreamEntity.KIND_REST_AFTER_HRM,
                    csvGzip = Gzip.compress(HrCsv.encode(samples)),
                    // No rate and no role, for the reasons the prep window
                    // states: there is no analysis of this stream to take a
                    // cadence from, and it came from a strap rather than an
                    // accelerometer. Either written here would label the row
                    // with another stream's fact.
                ),
            )
        }
        return decision
    }

    /**
     * The newest session started between [sinceMs] and [nowMs], with what the
     * resume question needs to know about its sets (#48), or null where none
     * started in that span.
     *
     * The newest whatever its state, closed or not, so the caller can tell
     * "the last session was finished" from "there was no session". Read
     * through `sessionsInRange`, an existing query, rather than a new one: a
     * new abstract DAO member would have to be implemented by every
     * hand-written fake in this module's tests.
     */
    suspend fun latestSession(sinceMs: Long, nowMs: Long): LatestSession? {
        val row = sessionDao.sessionsInRange(sinceMs, nowMs).maxByOrNull { it.startedAtMs } ?: return null
        val sets = sessionDao.setsForSession(row.id)
        return LatestSession(
            sessionId = row.id,
            startedAtMs = row.startedAtMs,
            endedAtMs = row.endedAtMs,
            setCount = sets.size,
            lastSetEndedAtMs = sets.maxOfOrNull { it.endedAtMs },
            nextOrderIdx = (sets.maxOfOrNull { it.orderIdx } ?: -1) + 1,
            planSessionName = row.planSessionName,
            // Where a continued plan session picks up (UX review 2026-11-06,
            // rest F1); SessionResumePolicy.remainingSlots reads these.
            storedSets = sets.map { StoredSet(it.exerciseId, added = it.added, voided = it.voided) },
        )
    }

    /**
     * The exercise and start instant of every set held by a session started
     * between [fromMs] and [toMs] (#100).
     *
     * What `JournalRecoveryPolicy.alreadyStored` compares a recovered capture
     * against: a set row is the capture's set when it is the same exercise
     * begun at the same instant. Read through `sessionsInRange` and
     * `setsForSession`, existing queries, for [latestSession]'s reason -- a new
     * abstract DAO member would have to be implemented by every hand-written
     * fake in this module's tests.
     */
    suspend fun setsBegunInSessionsBetween(fromMs: Long, toMs: Long): List<Pair<String, Long>> =
        sessionDao.sessionsInRange(fromMs, toMs)
            .flatMap { session -> sessionDao.setsForSession(session.id) }
            .map { set -> set.exerciseId to set.startedAtMs }

    fun observeSession(id: Long): Flow<SessionEntity?> = sessionDao.observeSession(id)

    fun observeSets(sessionId: Long): Flow<List<SetRecordEntity>> = sessionDao.observeSetsForSession(sessionId)

    suspend fun session(id: Long): SessionEntity? = sessionDao.sessionById(id)

    suspend fun sets(sessionId: Long): List<SetRecordEntity> = sessionDao.setsForSession(sessionId)

    suspend fun rawStreams(setId: Long): List<RawStreamEntity> = sessionDao.rawStreamsForSet(setId)

    /**
     * [session]'s heart-rate summary, its HRV included (#62): the one read the
     * exporter, the session detail header and the history card share.
     *
     * [sets] must be [session]'s own set rows. A closed session publishes
     * what its close stored and reads no stream; an unclosed one derives its
     * HRV from [storedHrWindows]. See [SessionHeartRate.of].
     */
    suspend fun sessionHeartRate(session: SessionEntity, sets: List<SetRecordEntity>): SessionHeartRate =
        session.heartRate(sets) { storedHrWindows(sets) }

    /**
     * The session's stored heart-rate windows, in session order, as
     * `SessionHrv.rmssdMs` takes them (#62 half (b)): for each of [sets], in
     * the order given, its `rest_before_hrm` window and then its `hrm`
     * stream.
     *
     * `rest_after_hrm` is not read. Its only writer is [recordFinalRestWindow],
     * which runs after [endSession], so a session with no end time -- the only
     * kind whose HRV is derived -- never has one.
     *
     * Every kind is matched by equality, as [RawStreamEntity.KIND_REST_BEFORE_HRM]
     * requires. A window that is missing, or that will not inflate or parse,
     * contributes nothing rather than failing the read, the same handling the
     * exporter gives a set's own `hrm` stream; the HRV is then computed over
     * the windows that remain.
     */
    suspend fun storedHrWindows(sets: List<SetRecordEntity>): List<List<HrSample>> = sets.flatMap { set ->
        val streams = sessionDao.rawStreamsForSet(set.id)
        listOf(RawStreamEntity.KIND_REST_BEFORE_HRM, RawStreamEntity.KIND_HRM).mapNotNull { kind ->
            streams.firstOrNull { it.kind == kind }
                ?.let { stream -> runCatching { HrCsv.decode(Gzip.decompress(stream.csvGzip)) }.getOrNull() }
        }
    }

    /**
     * Rest-screen effort rating (RPE, failed, or warm-up) applied to the
     * just-recorded set.
     *
     * [failedByLifter] travels with [failed] and is not optional here (#216).
     * A default would let a call site quietly stop passing it and store "the
     * app could not tell" over an answer the app has, on the one screen where
     * the lifter states it.
     */
    suspend fun rateSet(setId: Long, rpe: Int?, failed: Boolean, failedByLifter: Boolean?, warmup: Boolean) =
        sessionDao.updateRpe(setId, rpe, failed, failedByLifter, warmup)

    /**
     * The lifter's own statement that the just-recorded set was, or was not,
     * preparatory (#194).
     *
     * Never touches `warmup`, which is what the PLAN declared and is frozen at
     * the write. The two are composed at the read by
     * [com.macrophage.barspeed.model.WarmupMarkPolicy], so that unmarking a
     * plan-declared warm-up does not delete the plan's word from the row.
     */
    suspend fun setWarmupMark(setId: Long, warmupMark: Boolean?) = sessionDao.updateWarmupMark(setId, warmupMark)

    /**
     * Why the set ended, from the page offered after a failed set, and
     * correctable on the rest screen (#189).
     *
     * Null clears it, which is what a lifter changing their mind back to no
     * answer leaves behind. Absence is a state here and not a default, so
     * there is nothing to fall back to.
     *
     * The note is normalized by the caller and again is stored exactly as
     * published; this method does not second-guess it.
     */
    suspend fun setLimiter(setId: Long, limiter: String?, limiterNote: String?) =
        sessionDao.updateLimiter(setId, limiter, limiterNote)

    /**
     * Mark a recorded set as one the lifter did not perform, or take the mark
     * back (#60).
     *
     * NOTHING IS DELETED. The row keeps its place and its `orderIdx`, its
     * gzipped IMU, heart-rate and cue streams stay in `raw_streams`, and both
     * export writers go on carrying the set -- marked.
     * [com.macrophage.barspeed.model.VoidSetPolicy] states what the mark
     * excludes and what it keeps, and it is the only place that list is
     * written down.
     *
     * THE REASON IS NORMALIZED AND CLEARED HERE, not at the screen. Normalized
     * because it reaches the raw archive's manifest, whose string writer
     * escapes nothing, so a newline or a backslash in it would make that whole
     * document unparseable for every set in the session; cleared because a
     * reason surviving an un-void would publish "the app fabricated this set"
     * beside a set the lifter says they DID perform. The DAO's query writes
     * whatever it is handed, so both rules live in this one method rather than
     * at each caller.
     */
    suspend fun setVoided(setId: Long, voided: Boolean, reason: String? = null) {
        val stored = if (voided) VoidSetPolicy.reason(reason) else null
        sessionDao.updateVoided(setId = setId, voided = voided, reason = stored)
    }

    /**
     * Lifter correction of a miscounted (or uncounted) set's reps.
     *
     * WHAT IT DOES NOT REWRITE: `liveReps`. The DAO's query moves `actualReps`
     * and sets `repsManual`, and leaving the sensor's own count where it is is
     * deliberate (#286) -- it is what the lifter heard, the export publishes it
     * beside the word `corrected`, and it is the figure a hand count is scored
     * against afterwards. Rewriting it would destroy the measurement on exactly
     * the sets where the detector was wrong.
     */
    suspend fun overrideReps(setId: Long, reps: Int) = sessionDao.overrideReps(setId, reps)

    /**
     * Lifter correction of the load a just-finished set was recorded at, from
     * the rest screen (#205).
     *
     * [loadKg] is the body-weight-inclusive total, computed by
     * [com.macrophage.barspeed.model.SetLoadPolicy.correctedTotalKg] from the
     * total and the added load the write itself stored, so this method never
     * sees a body weight and cannot move one.
     *
     * THE SET JUST FINISHED, AND ONLY THAT ONE. This takes an id like every
     * other correction here and so is not itself what bounds the scope; what
     * bounds it is that `SetRatingTracker` is pointed at exactly one row and
     * the rest screen is the only caller. Editing an arbitrary past set from
     * the history screen is a larger and different change and is not in
     * #205.
     *
     * WHAT IT DOES NOT REWRITE, and this is the part a reader needs. The
     * stored `analysisJson` was computed by `SetAnalyzer` from the load as it
     * stood at set end, so the per-rep `peakPowerW` and `meanConPowerW` in it
     * -- and the set-level figures the export derives from them -- are still
     * on the OLD load after this runs. They are recomputable, because the
     * gzipped raw IMU stream is persisted per set and the corrected load is
     * now on the row, but nothing in the app recomputes them today. Rescaling
     * them here would put the bar-power rule in a second place; re-running the
     * DSP is a change of its own. Named rather than papered over.
     */
    suspend fun overrideLoad(setId: Long, loadKg: Double) = sessionDao.overrideLoad(setId, loadKg)

    /**
     * Lifter correction of a hold or carry's recorded seconds, from the rest
     * screen -- with the word that says the lifter is who restated them.
     *
     * The counterpart of [overrideReps] for the sets that have no reps. Its
     * one caller is the post-set addition #168 puts on the rest screen: a
     * timed set now ends when its clock reaches the seconds it was working
     * to, so a hold the lifter genuinely carried on past it is stated here
     * afterwards rather than mid-set, where the owner would never see it.
     *
     * The paragraph that stood here -- that this sets no "corrected by the
     * lifter" flag because `set_records` has no column for one, so the export
     * cannot distinguish a corrected hold from a measured one -- went false at
     * database v19 and is deleted rather than reworded. `durationEndedBy` is
     * that column and #249 is the ask it answers.
     *
     * The word is decided HERE and not at the call site: `:app` has one
     * duration control and every tap of it is the lifter's, so a caller that
     * could pass a different word would be a caller that could publish a
     * correction as a measurement. It travels in the SAME statement as the
     * seconds, because two statements are two chances for a row to hold a
     * figure and a word that disagree.
     */
    suspend fun overrideDuration(setId: Long, seconds: Int) =
        sessionDao.overrideDuration(setId, seconds, HoldEndSource.CORRECTED.published)

    /**
     * [overrideDuration], [overrideReps] and [rateSet] for one Correct-popup
     * SAVE, as one transaction (`SessionDao.correctCountAndRating`). The
     * seconds carry [HoldEndSource.CORRECTED], the word [overrideDuration]
     * decides. UX review 2026-11-06, data-layer F4.
     */
    suspend fun correctCountAndRating(
        setId: Long,
        seconds: Int?,
        reps: Int?,
        rpe: Int?,
        failed: Boolean,
        failedByLifter: Boolean?,
        warmup: Boolean,
    ) = sessionDao.correctCountAndRating(
        setId = setId,
        seconds = seconds,
        endedBy = HoldEndSource.CORRECTED.published,
        reps = reps,
        rpe = rpe,
        failed = failed,
        failedByLifter = failedByLifter,
        warmup = warmup,
    )

    suspend fun deleteSession(id: Long) = sessionDao.deleteSession(id)

    fun decodeAnalysis(entity: SetRecordEntity): SetAnalysis? = try {
        json.decodeFromString(SetAnalysis.serializer(), entity.analysisJson)
    } catch (e: Exception) {
        null
    }

    /**
     * The prescribed sets this session's lifter deliberately did not do (#300).
     *
     * EMPTY RATHER THAN NULL, because the export publishes a list and an empty
     * one is dropped by `encodeDefaults = false`. The two states the COLUMN
     * keeps apart -- a session that skipped nothing and a session recorded
     * before v19 -- are deliberately not separated here:
     * [SessionEntity.skippedSetsJson] says both mean "this row asserts no skip",
     * and neither may be read as proof that everything prescribed was done.
     *
     * A column that will not decode answers empty, [decodeGeometry]'s rule and
     * for a sharper reason than tidiness. The alternative is an export that
     * throws, which loses the session's sets, its rest windows and its gzipped
     * streams -- everything that cannot be recomputed -- to recover a list of
     * set numbers that can be re-read off the plan.
     */
    fun decodeSkippedSets(session: SessionEntity): List<SkippedSet> = try {
        session.skippedSetsJson?.let { json.decodeFromString(ListSerializer(SkippedSet.serializer()), it) }.orEmpty()
    } catch (e: Exception) {
        emptyList()
    }

    /**
     * The skip list as the column stores it, or null where nothing was skipped.
     *
     * NULL AND NEVER `"[]"`. An empty array stored on every session would say
     * each of them was checked and had none, which is the one claim that cannot
     * be made about the archive: no build before v19 could record a skip, and a
     * session that simply ends still drops its remainder without writing
     * anything here.
     */
    private fun encodeSkippedSets(skippedSets: List<SkippedSet>): String? = skippedSets
        .takeIf { it.isNotEmpty() }
        ?.let { json.encodeToString(ListSerializer(SkippedSet.serializer()), it) }

    /**
     * The geometry this set was analysed against, or null when the row does not
     * carry one.
     *
     * Null covers two cases and deliberately does not distinguish them: a row
     * written before the column existed, and a column that will not decode.
     * Both mean the same thing to a reader — the app cannot say how this set
     * was measured — and both must stay absent rather than fall back to a
     * plausible-looking default.
     */
    fun decodeGeometry(entity: SetRecordEntity): ResolvedGeometry? = try {
        entity.geometryJson?.let { json.decodeFromString(ResolvedGeometry.serializer(), it) }
    } catch (e: Exception) {
        null
    }

    /**
     * How many accelerometers this set was armed with, or null when the row
     * does not say.
     *
     * Null covers three cases and deliberately distinguishes none of them, on
     * [decodeGeometry]'s reasoning: a row written before the column existed, an
     * ordinary one-sensor set, and a column that will not decode. All three
     * mean the same thing to a reader -- one stream, no role -- and none may
     * fall back to a plausible-looking default.
     */
    fun decodeSensors(entity: SetRecordEntity): RecordedSensors? = try {
        entity.sensorsJson?.let { json.decodeFromString(RecordedSensors.serializer(), it) }
    } catch (e: Exception) {
        null
    }

    /**
     * Seeded + user-defined exercises, id → definition. Unknown ids infer a kind from the name.
     *
     * `sensorOnStack` comes from [ExerciseDef.ridesStack] on both non-seed
     * branches (#223). [SetGeometryPolicy.resolve]'s `stackMount` step ORs
     * what this method returned with `ExerciseDef.ridesStack` of the same
     * id, and both non-seed branches here already set it to exactly that,
     * so the OR cannot change the answer at this SHA. It is not ignored: a
     * `true` from here would survive an id [ExerciseDef.STACK_MOUNTED_IDS]
     * does not cover, which is why the line is here rather than left to
     * `resolve` alone -- so a future caller of this definition without
     * going through `resolve` cannot disagree with the plan path (round 2
     * finding 7). This is the PLAN path: its only caller is `PlanQueue.kt`'s
     * `flattenPlan`. A set started from the exercise picker with no plan at
     * all does not reach this method -- `RecordState.currentExercise`
     * resolves it through [ExerciseDef.resolvedById], which falls back to
     * [ExerciseDef.inferred] for a non-seed id, the definition this
     * method's own fallback builds, so the two paths agree on start, kind
     * and stack mount for an id with no stored row (#69 item 4). That
     * ad-hoc case is reachable since the picker offers recent and planned ids
     * as well as the seeds (UX review 2026-11-06, `AdHocPicker.options`).
     */
    suspend fun exerciseById(id: String): ExerciseDef {
        ExerciseDef.seedById(id)?.let { return it }
        val custom = exerciseDao.byId(id)
        return if (custom != null) {
            CustomExerciseRepair.definition(custom.id, StoredExerciseRow(custom.displayName, custom.startsWith))
        } else {
            ExerciseDef.inferred(id)
        }
    }

    suspend fun ensureExerciseExists(id: String) {
        if (ExerciseDef.seedById(id) != null) return
        val stored = exerciseDao.byId(id)
        val row =
            if (stored == null) {
                CustomExerciseRepair.inferredRow(id)
            } else {
                // #59: a row written under an older inference is rewritten
                // with today's, and a row that already agrees is left alone.
                CustomExerciseRepair.repaired(id, StoredExerciseRow(stored.displayName, stored.startsWith))
                    ?: return
            }
        exerciseDao.insert(CustomExerciseEntity(id = id, displayName = row.displayName, startsWith = row.startsWith))
    }
}
