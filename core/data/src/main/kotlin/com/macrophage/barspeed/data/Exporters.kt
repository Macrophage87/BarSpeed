package com.macrophage.barspeed.data

import com.macrophage.barspeed.dsp.AccelArtefact
import com.macrophage.barspeed.dsp.DeliveredRate
import com.macrophage.barspeed.dsp.ImuCsv
import com.macrophage.barspeed.dsp.LivePeak
import com.macrophage.barspeed.dsp.RollExcursion
import com.macrophage.barspeed.dsp.RomBound
import com.macrophage.barspeed.dsp.SetAnalyzer
import com.macrophage.barspeed.dsp.SetEnd
import com.macrophage.barspeed.dsp.VelocityEstimator
import com.macrophage.barspeed.dsp.VelocityLoss
import com.macrophage.barspeed.hrm.HrTrust
import com.macrophage.barspeed.model.AbandonedSetPhase
import com.macrophage.barspeed.model.AbandonedSetPolicy
import com.macrophage.barspeed.model.ArmedSilencePolicy
import com.macrophage.barspeed.model.EffortScale
import com.macrophage.barspeed.model.ExerciseExport
import com.macrophage.barspeed.model.ExerciseKind
import com.macrophage.barspeed.model.FailureProvenancePolicy
import com.macrophage.barspeed.model.GeometryExport
import com.macrophage.barspeed.model.GeometrySourceExport
import com.macrophage.barspeed.model.HoldEndSource
import com.macrophage.barspeed.model.HrSessionSummary
import com.macrophage.barspeed.model.HrSetSummary
import com.macrophage.barspeed.model.ImuSample
import com.macrophage.barspeed.model.LivePeakExport
import com.macrophage.barspeed.model.PhaseTallyExport
import com.macrophage.barspeed.model.PrepWindow
import com.macrophage.barspeed.model.RecordedTimeZone
import com.macrophage.barspeed.model.RepMarkAlignment
import com.macrophage.barspeed.model.RepMetricsExport
import com.macrophage.barspeed.model.RepsSource
import com.macrophage.barspeed.model.RepsSourcePolicy
import com.macrophage.barspeed.model.ResolvedGeometry
import com.macrophage.barspeed.model.RestMeasurePolicy
import com.macrophage.barspeed.model.SensorCapturePolicy
import com.macrophage.barspeed.model.SensorRole
import com.macrophage.barspeed.model.SessionExport
import com.macrophage.barspeed.model.SetExport
import com.macrophage.barspeed.model.SetLimiter
import com.macrophage.barspeed.model.SetPrescriptionExport
import com.macrophage.barspeed.model.SetSensorsExport
import com.macrophage.barspeed.model.SetSummaryExport
import com.macrophage.barspeed.model.TempoComplianceExport
import com.macrophage.barspeed.model.VelocityLossRegime
import com.macrophage.barspeed.model.VoidSetPolicy
import com.macrophage.barspeed.model.WarmupMarkPolicy
import com.macrophage.barspeed.model.WeightUnit
import com.macrophage.barspeed.model.WorkStartPolicy
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Builds the LLM-facing session export JSON (docs/schemas/session-export.schema.json).
 *
 * [dispatcher] is where issue #29 lives: neither this class nor [RawExporter]
 * used to switch dispatcher at all, so every caller ran the whole of this
 * work -- CSV decode, gzip inflate, JSON serialization -- on whatever context
 * it happened to be launched from, which for every production caller is
 * `viewModelScope`'s `Dispatchers.Main.immediate`. Wrapping here, not at each
 * call site, is deliberate: that is the exact shape that produced #29 in the
 * first place, where one call site (`SessionDetailViewModel.savePendingTo`)
 * remembered to wrap and four others did not. `Default`, not `IO`: this work
 * is CPU-bound, and Room's own suspend DAO calls dispatch on their own
 * executor regardless of what this wraps them in, so the choice here decides
 * only what thread the codec work runs on.
 */
@OptIn(ExperimentalSerializationApi::class)
class SessionExporter(
    private val sessionRepository: SessionRepository,
    private val json: Json =
        Json {
            prettyPrint = true
            encodeDefaults = false
            explicitNulls = false
        },
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    /**
     * Which physical unit carries each A/B label, read ONCE per export (#260).
     *
     * A supplier and not a map, because the pairing outlives this object: the
     * exporter is built at process start and the lifter can re-label a unit at
     * any time afterwards, so a map captured here would go stale silently. It
     * is read once in [buildExport] and threaded down, so every set in one
     * document is labelled by ONE reading -- two reads could straddle a
     * re-label and attribute two sets of one session to different units.
     *
     * WHAT THIS CANNOT BE. The pairing is not recorded with the set: nothing in
     * `RawStreamEntity` or `SetRecordEntity` stores the address a capture came
     * from, so this is the pairing AS IT STANDS NOW and the published
     * description says so. A column would be the durable answer and is not what
     * this is.
     *
     * Defaulted to no pairing, which publishes nothing, so every construction
     * that has no pairing store to read -- the tests in this module included --
     * writes exactly the document it wrote before this parameter existed.
     */
    private val sensorRoleByAddress: suspend () -> Map<String, SensorRole> = { emptyMap() },
) {
    /**
     * [minBpmOverride] is the fold for issue #29's double decompression, not
     * a general-purpose cache: when a set's id is a key in this map, its
     * value -- possibly null, meaning computed and nothing was trusted -- is
     * used as-is instead of this class inflating that set's own HRM stream
     * itself. [RawExporter] is the only caller that supplies it, because it
     * has already inflated that same stream once to write the zip's raw CSV
     * entry, and a second inflate here would buy nothing. The standalone
     * `exportJson`/`buildExport` path -- summary and detailed JSON shared
     * from the session-detail screen, with no zip involved -- passes none,
     * and every set falls back to inflating its own stream, unchanged from
     * before this parameter existed.
     */
    suspend fun buildExport(
        sessionId: Long,
        includeRepDetail: Boolean,
        minBpmOverride: Map<Long, Int?> = emptyMap(),
    ): SessionExport? = withContext(dispatcher) {
        val session = sessionRepository.session(sessionId) ?: return@withContext null
        val sets = sessionRepository.sets(sessionId)

        // ONE reading of the pairing for the whole document (#260). Two
        // readings could straddle a re-label and attribute two sets of one
        // session to different units.
        val roleByAddress = sensorRoleByAddress()
        // Each set's NEXT set's start, across the whole session rather than
        // within an exercise: the measured rest runs to whichever set came
        // next (#157). Taken before the grouping below, which loses the order.
        val nextStart = nextStartsById(sets)
        // Read over every set row, voided included, as endSession reads them,
        // and on an unclosed session over its stored heart-rate streams (#62).
        val sessionHr = sessionRepository.sessionHeartRate(session, sets)
        val byExercise = sets.groupBy { it.exerciseId }
        val exercises =
            byExercise.map { (exerciseId, records) ->
                ExerciseExport(
                    exercise = exerciseId,
                    sets = records.map { record ->
                        setExport(record, includeRepDetail, minBpmOverride, roleByAddress, nextStart[record.id])
                    },
                )
            }
        SessionExport(
            startedAt = Instant.ofEpochMilli(session.startedAtMs).toString(),
            endedAt = session.endedAtMs?.let { Instant.ofEpochMilli(it).toString() },
            // The two instants above are UTC and stay that way; this is what
            // makes them readable as a time of day. Taken from the row rather
            // than from ZoneId.systemDefault(): the exporting device's zone
            // now is not evidence of the zone the session was recorded in, and
            // a session recorded before these columns existed has no answer.
            timeZone = RecordedTimeZone.of(session.zoneId, session.utcOffsetMinutes),
            planRef =
            listOfNotNull(session.planName, session.planSessionName)
                .takeIf { it.isNotEmpty() }?.joinToString(" / "),
            notes = session.notes,
            // Copied from the row and gated by nothing (#159). It is the
            // lifter's own statement about the whole session, so unlike every
            // heart-rate figure below it there is no population it could
            // outlive: it is not aggregated from the set rows and withholding
            // it with them would delete an answer that was given. Null when
            // the lifter skipped the rating or when the session predates it,
            // and `explicitNulls = false` drops the key rather than writing a
            // number nobody said.
            sessionRpe = session.sessionRpe,
            // The prescribed sets the lifter dropped on purpose (#300, export
            // 1.21). Copied off the row and gated by nothing, for the reason
            // the rating above is: it is the lifter's own decision, not a figure
            // aggregated from the set rows, so no gate over those rows may
            // withhold it. `encodeDefaults = false` drops the empty list, so a
            // session that skipped nothing publishes no key -- which is what
            // keeps "omitted when none" true rather than aspirational.
            //
            // NOT written into any set, and there is no set to write it into:
            // the skipped slot never ran. A reader counts adherence as
            // recorded-and-not-voided over prescribed, and a skipped set
            // published as a set of zero reps would be counted as performed by
            // everything that counts sets.
            skippedSets = sessionRepository.decodeSkippedSets(session),
            // The session block is aggregated from the set rows, so it must not
            // outlive them. When a session HAS sets and not one of them can
            // still say anything about heart rate, its frozen columns were
            // aggregated from figures this export no longer publishes, and
            // publishing them would leave the session asserting what every one
            // of its sets has withdrawn. That is the retroactive half of issue
            // #83: for sessions already recorded, these columns are the only
            // place the unworn figures survive.
            //
            // THE PAIR IS RIGHT FOR TWO OF THE THREE FIGURES AND WRONG FOR THE
            // THIRD. avgBpm and maxBpm ARE aggregated from the set rows, so
            // withholding them with the rows is the same quantity. hrvRmssdMs
            // is not: `RecordViewModel` accumulates its input across READY,
            // IN_SET and RESTING, while this gate reads only the per-set IN_SET
            // streams. A session whose in-set streams are all silenced but
            // whose rest windows were sound loses a figure this gate never
            // looked at. No capture held here separates the two populations --
            // a strap on a table is on a table for the rests too -- so the
            // outcome is right on the one session that fires it, for a reason
            // narrower than the gate states.
            //
            // All three figures are read through SessionHeartRate (#62): what
            // the close stored where the row has an end time. Otherwise avgBpm
            // and maxBpm are the same aggregate over the set rows, so a session
            // the lifter never finished publishes the figures its close would
            // have written, and hrvRmssd_ms is SessionHrv's RMSSD over the
            // session's stored rest_before_hrm and hrm streams (1.24). That HRV
            // is computed from stored streams, not from the intervals the close
            // received, so it is not guaranteed to equal what a close would
            // have stored; the published description says how closely the two
            // agreed where both exist.
            heartRate =
            if (exercises.isNotEmpty() && exercises.all { it.sets.all { set -> set.hr == null } }) {
                null
            } else if (sessionHr.avgBpm != null || sessionHr.maxBpm != null || sessionHr.hrvRmssdMs != null) {
                HrSessionSummary(
                    avgBpm = sessionHr.avgBpm,
                    maxBpm = sessionHr.maxBpm,
                    hrvRmssdMs = sessionHr.hrvRmssdMs?.let { Math.round(it * 10.0) / 10.0 },
                )
            } else {
                null
            },
            exercises = exercises,
        )
    }

    suspend fun exportJson(
        sessionId: Long,
        includeRepDetail: Boolean,
        minBpmOverride: Map<Long, Int?> = emptyMap(),
    ): String? = withContext(dispatcher) {
        buildExport(sessionId, includeRepDetail, minBpmOverride)
            ?.let { json.encodeToString(SessionExport.serializer(), it) }
    }

    private suspend fun setExport(
        record: SetRecordEntity,
        includeRepDetail: Boolean,
        minBpmOverride: Map<Long, Int?>,
        roleByAddress: Map<String, SensorRole>,
        nextStartedAtMs: Long?,
    ): SetExport {
        val analysis = sessionRepository.decodeAnalysis(record)
        val reps = analysis?.reps.orEmpty()
        // The set's two PEAK figures are AccelArtefact.setPeakConVelMps and
        // setPeakPowerW, read in the summary below (#290, #255, #306). Both are
        // pure functions of the stored per-rep figures, so they are answerable
        // here for the reason velocityLoss below is, and a rep stored before a
        // count or flag existed carries null and is KEPT, which is what stops
        // an old set losing the peak it has always published.
        //
        // The reps a RANGE claim may be taken over: those whose displacement the
        // ZUPT pass bounded (#291). Derived from the stored per-rep flags -- a
        // pure function of the rep list
        // the row already holds -- and a rep stored before the flag existed
        // carries null and is KEPT, so no archived set loses the mean and the
        // spread it has always published. RomBound owns that rule.
        val romBounded = RomBound.boundedReps(reps)
        // Re-asked of the stored REPS, never read from the stored scalar.
        // analysis.velocityLossPct is frozen into analysisJson when the set is
        // recorded, so every set already on disk carries a figure computed
        // under whatever rule was in force then -- including the 0.0 this
        // withholds. Reading that column would leave the whole history
        // republishing it on every export. The judgement is a pure function of
        // the rep list the row already holds, which is what makes it
        // answerable here at all; the hr block below re-asks its own question
        // of the stored raw stream for the same reason (issue #83, schema 1.9).
        val velocityLoss = VelocityLoss.of(reps)
        // Decoded ONCE and shared with the geometry block below, so the word
        // published here and the geometry published beside it are statements
        // about the same stored object. Two decodes of one column would not
        // disagree today; they are two places to change when one of them
        // starts falling back, which is how a published provenance drifts
        // from the value it describes.
        val geometry = sessionRepository.decodeGeometry(record)
        // Cues are still fetched here even when RawExporter already fetched
        // this same set's streams for the zip entries -- named, not fixed:
        // RawExporter's own inflate is for the raw CSV text, this one for
        // parsed VoiceCue objects, and threading that through too was judged
        // more machinery than issue #29 asked for. minBpm is the one this
        // issue named, and that one no longer inflates a second time.
        val streams = sessionRepository.rawStreams(record.id)
        val voiceCues =
            if (includeRepDetail) {
                streams.firstOrNull { it.kind == RawStreamEntity.KIND_CUES }
                    ?.let { CueCsv.decode(Gzip.decompress(it.csvGzip)) }
                    ?.takeIf { it.isNotEmpty() }
            } else {
                null
            }
        // The instants the set's counter advanced, issue #158 -- on a guided
        // set the cadence guide's per-cycle count, not observed reps (#294) -- from
        // the same fetch the cue track came out of.
        //
        // Detail-gated on the same terms as voiceCues: both are per-set event
        // lists on the raw clock, read against the IMU stream rather than
        // read in prose, and the summary export exists to be short.
        //
        // takeIf isNotEmpty is what keeps absence a single state. A stream
        // holding nothing but its header would otherwise publish an empty
        // array, which is a CLAIM -- that the app counted, and counted
        // nothing -- and false on the ordinary sensor-counted set, which
        // never counts out loud. runCatching for the decode: a mark is the
        // least of what this document carries and a stream that will not
        // parse is not worth failing an export over, the same shape the HRM
        // decode below uses.
        //
        // Decoded in BOTH modes since #246, and published only in the detailed
        // one: on a guided set the marks are what `repMetricsComplete` is
        // judged against, and that flag is published in the summary too. The
        // stream is a column of integers, so the extra inflate is small.
        val decodedMarks =
            streams.firstOrNull { it.kind == RawStreamEntity.KIND_REPS }
                ?.let { stream -> runCatching { RepMarkCsv.decode(Gzip.decompress(stream.csvGzip)) }.getOrNull() }
        val storedMarks = decodedMarks.orEmpty()
        val repMarks = storedMarks.takeIf { includeRepDetail && it.isNotEmpty() }
        // Whose marks they are decides whether they are a grid; see
        // repMetricsComplete below. The guide's called count is the same
        // decode's length, null where no stream is stored or it will not
        // parse -- exactly what `guideCalls()` hands `repsSource` below, so
        // the gate and the published word are one derivation's (#336).
        val guideCounted = record.repsSourceOf(geometry?.kind, decodedMarks?.size) == RepsSource.METRONOME
        // Issue #83 reaches ALREADY-RECORDED sets here, not only new ones.
        // endOfSetBpm, avgBpm and maxBpm are frozen columns written when the
        // set was recorded; gating only the record path would leave every set
        // already on disk exporting them unchanged. So the stored stream is
        // asked the same question here.
        //
        // Decoded ONCE and both answers taken from it. minBpm used to inflate
        // this stream on its own; adding a second inflate for the verdict
        // would have reintroduced exactly the double decompression issue #29
        // removed, in the commit whose KDoc above records that it was removed.
        val hrSamples =
            streams.firstOrNull { it.kind == RawStreamEntity.KIND_HRM }
                ?.let { stream -> runCatching { HrCsv.decode(Gzip.decompress(stream.csvGzip)) }.getOrNull() }
        val streamTracksAHeart = hrSamples?.let { HrTrust.tracksAHeart(it) }
        val minBpm =
            if (record.id in minBpmOverride) {
                minBpmOverride.getValue(record.id)
            } else {
                hrSamples?.let { HrTrust.summarize(it).minBpm }
            }
        // What this set may publish about its own duration and its own prep,
        // which depends on whether its work phase ever began (#216). One call
        // for all three answers, so this writer cannot take one of them and
        // leave another behind -- and the same call in buildSetDescriptor, so
        // the two documents cannot disagree.
        val phase = AbandonedSetPolicy.published(record.workBegan, record.actualDurationS, record.prepS)
        return SetExport(
            loadKg = record.loadKg,
            loadLb = Math.round(record.loadKg * WeightUnit.LB_PER_KG * 10.0) / 10.0,
            // The set's targets and its rest, from ONE builder (#219), the same
            // one the archive's manifest calls: [prescriptionExport] states
            // which columns each key reads.
            prescription = record.prescriptionExport(nextStartedAtMs),
            // How much of loadKg was the lifter (#220). Straight off the row,
            // never recomputed: it is the figure the arithmetic used, and the
            // one body weight the app holds has moved since. Absent where the
            // row holds none, which is loaded work, a row written before
            // database v17, and a body-weight set recorded while the app knew
            // no body weight -- the column's own KDoc says the last two cannot
            // be told apart.
            bodyWeightKg = record.bodyWeightKg,
            // Withheld on a timed set (#71): the row's NOT NULL column holds
            // the batch segmenter's count there, which no counter produced.
            // One extension read by both writers, so the two cannot disagree.
            reps = record.publishedReps,
            repsManual = record.repsManual,
            // WHOSE count that figure is (#286). Derived rather than stored,
            // and derived HERE rather than at each writer: the manifest below
            // asks the same extension, so the two documents cannot come to
            // disagree about who counted a set.
            repsSource = record.publishedRepsSource(geometry?.kind, streams.guideCalls()),
            // What the sensor counted, beside what the set is recorded as.
            // Published straight off the row and never recomputed: the stored
            // analysis holds the BATCH count, a different detector's answer
            // (#302; the live one reads the acceleration, not a velocity --
            // a drive impulse from #301, a full cycle since #305).
            liveReps = record.liveReps,
            // The guide's own count beside its word (#336), off the same
            // stream count `repsSource` read above.
            guideReps = record.guideRepsOf(geometry?.kind, streams.guideCalls()),
            // The live integrator's latch, frozen into the stored analysis when
            // the set was recorded (#302). Read off the blob and never
            // recomputed; null -- no tracker covered the set's end, or the set
            // predates the key -- stays absent rather than becoming an answer.
            countTrusted = analysis?.liveCountTrusted,
            durationS = phase.durationS,
            // WHICH of the four things that can end a hold produced that figure
            // (#259). Straight off the row, through the enum, and gated on the
            // duration being published at all -- a set abandoned in its prep has
            // no seconds and cannot have a word about them.
            durationEndedBy = record.publishedHoldEnd(phase),
            abandonedInPrep = phase.abandonedInPrep,
            side = record.side,
            plannedSide = record.plannedSide,
            rpe = record.rpe,
            // Which question that number answers (#244). Withheld from a set
            // carrying no rating: `EffortScale.publishedScale` owns the rule,
            // asked here and at the manifest writer below so the two cannot
            // come to differ.
            rpeScale = EffortScale.publishedScale(record.rpe, record.rpeScale),
            failed = record.failed,
            // Whose verdict the failure is (#216). Never beside a set that did
            // not fail: a `false` there would read as a derived failure that
            // never happened.
            failedByLifter = FailureProvenancePolicy.published(record.failed, record.failedByLifter),
            // Why it ended, and the words that go with `other` (#189). Both,
            // or the note is orphaned from the answer it belongs to.
            limiter = record.publishedLimiter,
            limiterNote = record.publishedLimiterNote,
            // The lifter's statement that they did not perform this set, and
            // their words for it (#60). Both, and the reason only where the
            // mark stands beside it -- [publishedVoidReason]'s gate, so a
            // reason left on a row by some other path can never be published
            // beside a set the lifter says they DID perform.
            voided = record.voided,
            voidReason = record.publishedVoidReason,
            // The plan's declaration and the lifter's mark, composed (#194).
            // WarmupMarkPolicy owns which wins; reading either column raw here
            // would put that rule in a second place and let the two writers
            // disagree about the same set.
            warmup = WarmupMarkPolicy.effective(record.warmup, record.warmupMark),
            warmupByLifter = WarmupMarkPolicy.markedByLifter(record.warmupMark),
            added = record.added,
            plannedPrepS = record.plannedPrepS,
            prepS = phase.prepS,
            tempoCompliance =
            analysis?.tempoCompliance?.let {
                TempoComplianceExport(
                    prescribed = it.prescribed.notation(),
                    toleranceS = it.toleranceS,
                    withinTolerance = it.repsFullyCompliant,
                    of = it.repsEvaluated,
                    scoredPhases = it.phases.filter { p -> p.scored }.map { p -> p.phase },
                    // The scored movement phases some rep resolved, each with
                    // its own two counts (#66 (c), 1.26): the ratio above folds
                    // them together rep by rep, over whatever each rep
                    // resolved. Copied from the stored analysis, never
                    // re-counted, and null rather than empty where nothing
                    // qualifies. tallyPhases() rather than the stored flag,
                    // because a grade stored before v0.1.36 can flag a pause or
                    // an unresolved phase as scored (L1 review round 1).
                    byPhase =
                    it.tallyPhases()
                        .map { p -> PhaseTallyExport(p.phase, p.repsWithinTolerance, p.repsEvaluated) }
                        .ifEmpty { null },
                    prescribedEccConRatio = it.prescribedEccConRatio,
                    actualEccConRatio = it.actualEccConRatio,
                    // Frozen with the ratio when the set was analysed (#88);
                    // null on a set analysed before, and never re-counted here.
                    actualEccConRatioReps = it.actualEccConRatioReps,
                )
            },
            velocityLossPct = velocityLoss.pctOrNull,
            velocityLossBasis = velocityLoss.basis.takeIf { reps.isNotEmpty() },
            // Which QUESTION the figure above answers (#250, schema 1.19).
            //
            // DERIVED here rather than stored, and derivable at all only
            // because both inputs were frozen on the row when the set was
            // recorded: its own prescription, and the plane, drive direction
            // and kind of its geometry. So a set recorded long before this
            // key existed gains the word on re-export, exactly as
            // velocityLossBasis above is re-asked of the stored reps rather
            // than republished.
            //
            // Null where the regime is not decidable, and null means the key
            // is omitted -- a set with no stored geometry, a hold or a carry,
            // an unparseable tempo. Absence is a state here: a reader that
            // finds no word reads the figure the way every reader read every
            // set before this key existed. VelocityLossRegime is the one
            // statement of the rule and the only place it may be restated.
            velocityLossRegime =
            VelocityLossRegime.of(
                tempoPrescribed = record.tempo,
                concentricUp = geometry?.concentricUp,
                horizontal = geometry?.horizontal,
                kind = geometry?.kind,
            )?.wireName,
            // How many detections the analyzer refused as not reps of this
            // set, and why (#125, schema 1.19).
            //
            // READ off the stored analysis, never recomputed -- the same rule
            // and the same reason as summary.noRepsReason directly below. The
            // rep list this class holds is the list AFTER the refusal, so it
            // cannot say how many were removed to produce it; only the pass
            // that removed them can, and that pass ran when the set was
            // analysed. A set recorded before this shipped carries no answer
            // and publishes neither key, permanently.
            //
            // Absence is a state and is preserved through: a null here means
            // no bound could be derived, which is a different fact from 0.
            refusedDetections = analysis?.refusedDetections,
            refusedDetectionReason = analysis?.refusedDetectionReason,
            // How many detections finished before the set's work began and are
            // therefore not reps of it (#245, schema 1.19). Read off the stored
            // analysis for the reason the two keys above are: the rep list this
            // class holds is the list AFTER the exclusion and cannot say how
            // many were removed to produce it. Absence is preserved through --
            // a null here means the set has no work-start instant, which is a
            // different fact from 0.
            detectionsBeforeWorkStart = analysis?.detectionsBeforeWorkStart,
            // How many of this set's samples the sensor cannot have measured
            // (#290, #255, schema 1.21). Read off the stored analysis for the
            // reason the three counts above are: the judgement needs the sample
            // stream, and this class deliberately does not inflate one at export
            // time. Absence is preserved through -- a null means the set was
            // analysed before the count existed, which is a different fact
            // from 0.
            artefactSamples = analysis?.artefactSamples,
            // minBpm in this list is load-bearing, not defensive padding: it is
            // computed fresh, below, from this set's raw stream, while the
            // other three are read off columns frozen at record time. Those two
            // sources can disagree about whether there is anything to report at
            // all -- an old session predating minBpm's existence has no way for
            // its frozen columns to predict it -- so this cannot assume all
            // four move together, and listOfNotNull is what lets a fourth
            // condition join the other three without tripping detekt's
            // ComplexCondition on a fourth `||`.
            hr =
            if (
                streamTracksAHeart != false &&
                listOfNotNull(record.hrEndOfSetBpm, record.hrAvgBpm, record.hrMaxBpm, minBpm).isNotEmpty()
            ) {
                HrSetSummary(record.hrEndOfSetBpm, record.hrAvgBpm, record.hrMaxBpm, minBpm)
            } else {
                null
            },
            voiceCues = voiceCues,
            repMarks = repMarks,
            // What an explosive pull's live readout showed per rep (1.28),
            // read off the stored analysis like countTrusted and never
            // recomputed; detailed export only, beside repMetrics, which is
            // what it is published to be compared with.
            livePeaks = analysis?.livePeaks?.takeIf { includeRepDetail && it.isNotEmpty() }?.map(::livePeakExport),
            // The stored rep count comes from the lifter or the voice guide; the
            // sensor segmenter is a separate opinion. Say so when they disagree
            // rather than letting a short per-rep array look like the whole set.
            //
            // COUNT EQUALITY was all this compared until export 1.26, so errors
            // that cancel published true (#246). On a METRONOME set whose reps
            // carry the instant their drive began, equal counts are now also
            // judged against the guide's own marks: RepMarkAlignment is the
            // rule and says what it cannot catch. Only the guide's marks are a
            // grid -- a tap follows its rep by a lag nothing bounds -- so every
            // other set, and every set analysed before the instant was stored,
            // stays at count equality, as the published description says.
            //
            // Gated on the reps, never on the export mode. The three figures
            // this qualifies -- velocityLoss_pct, tempoCompliance and summary --
            // are published in both artifacts and all three are computed from
            // this same list, so a caveat keyed on whether per-rep detail was
            // requested leaves the summary-only reader holding the numbers with
            // the warning removed.
            repMetricsComplete =
            RepMarkAlignment.repMetricsComplete(
                detections = reps.size,
                recordedReps = record.actualReps,
                cadenceMarks = storedMarks.takeIf { guideCounted }.orEmpty(),
                driveStartsMs = reps.map { it.driveStartedAtMs },
            ),
            // The input the tempo verdict above was reached from. Published
            // because tempoCompliance is not checkable without it: the digits
            // are positional, so which stroke is the eccentric follows from the
            // drive direction and the plane rather than from the digit order.
            //
            // Absent when the row carries none, and never defaulted in. Every
            // set recorded before this column existed is permanently in that
            // state, and a fabricated "vertical, drive up, sensor on the bar"
            // would read identically to a squat that really was measured so.
            geometry = geometry?.let(::geometryExport),
            // How many accelerometers this set was armed with (#156).
            //
            // Read off the ROW and the raw-stream ROWS, both already fetched
            // above -- no stream is inflated for it, so the standalone share
            // path costs exactly what it cost before. `present` is the one
            // observation in the block: which armed roles actually produced a
            // row. Everything else is what the set declared when it began.
            //
            // Absent on the ordinary one-sensor set, which is what keeps such
            // an export what earlier versions wrote. Not gated on
            // includeRepDetail: how many sensors a set was recorded with
            // qualifies every figure the summary publishes, and a caveat that
            // appears only in the detailed export leaves the summary-only
            // reader holding the numbers with the warning removed.
            sensors = sensorsExport(record, streams, roleByAddress, geometry?.kind),
            // Which contract the build that RECORDED this set analysed it
            // under (#38), copied from the row and never filled in: null on
            // every row written before database v21 stays absent, because
            // this build's version on a set it did not analyse is the very
            // claim the key exists to stop making.
            analysisSchemaVersion = record.analysisSchemaVersion,
            // Written back into History from an interrupted set's capture
            // rather than by the set ending (#100), copied from the row.
            // Omitted when false: every set that ended, and every row from
            // before database v21, keeps its bytes.
            recovered = record.recovered,
            repMetrics =
            if (includeRepDetail && reps.isNotEmpty()) {
                reps.map {
                    RepMetricsExport(
                        eccS = it.eccS,
                        bottomPauseS = it.bottomPauseS,
                        conS = it.conS,
                        topPauseS = it.topPauseS,
                        meanConVelMps = it.meanConVelMps,
                        peakConVelMps = it.peakConVelMps,
                        meanEccVelMps = it.meanEccVelMps,
                        romM = it.romM,
                        // Published UNCHANGED, with the bound beside it (#291).
                        // The row is what its own drive window measured; the
                        // summary line is the claim, and the claim is what
                        // narrows -- AccelArtefact.peakEligible's own division.
                        romBounded = it.romBounded,
                        peakPowerW = it.peakPowerW,
                        meanConPowerW = it.meanConPowerW,
                        // Samples in this rep's own span the sensor cannot have
                        // measured (#290, #255, schema 1.21). Published on the
                        // ROW whose peaks it qualifies, and read off the stored
                        // analysis like every other count here -- the judgement
                        // needs the sample stream, which this class does not
                        // inflate.
                        artefactSamples = it.artefactSamples,
                        // The same count over the guard band before the span
                        // (#306, schema 1.22), read off the stored analysis on
                        // the same terms. Null on every rep stored before the
                        // band existed, and published as absence.
                        guardArtefactSamples = it.guardArtefactSamples,
                    )
                }
            } else {
                null
            },
            summary =
            SetSummaryExport(
                meanConVelMps = reps.map { it.meanConVelMps }.averageOrNull()?.round3(),
                // Over the reps whose own span carries no sample above the
                // physical bound, never over every rep (#290, #255, schema
                // 1.21). One impossible reading is sufficient to be a MAXIMUM,
                // so a set's published peak is otherwise whatever its worst
                // artefact was: field-42 set 2 published 3606.3 W on a
                // 24.9 kg press. AccelArtefact.setPeakConVelMps is the one
                // statement of which figure a set publishes as its peak; this
                // file does not hold a second copy of the rule (#306).
                peakConVelMps = AccelArtefact.setPeakConVelMps(reps),
                meanEccS = reps.mapNotNull { it.eccS }.averageOrNull()?.round2(),
                meanConS = reps.map { it.conS }.averageOrNull()?.round2(),
                // Both range figures over the reps whose displacement the
                // analysis can bound, never over every rep (#291), and both
                // absent when no rep is bounded. A mean and a
                // deviation taken over displacements nothing bounds are claims
                // about the integrator: field-42 set 7 published a 98.1 % spread
                // over six bench reps performed to a 3010 count, from a rep
                // reading 1.592 m on a lift that travels about 0.45 m. RomBound
                // is the one statement of which reps qualify; romSpreadPct
                // applies it itself, so this file narrows only the mean.
                // ONE bounded rep is enough for a MEAN and two are needed for a
                // DISPERSION, which is why this is not
                // RomBound.MIN_BOUNDED_REPS: a mean over one rep is a
                // well-defined figure about that rep, where a deviation over one
                // rep is zero by construction and would read as reps that agreed.
                // averageOrNull returns null on an empty list, so a set with no
                // bounded rep publishes no mean.
                meanRomM = romBounded.map { it.romM }.averageOrNull()?.round3(),
                romSpreadPct = SetAnalyzer.romSpreadPct(reps),
                peakPowerW = AccelArtefact.setPeakPowerW(reps),
                meanConPowerW = reps.mapNotNull { it.meanConPowerW }.averageOrNull()?.round1(),
                // Why every key above is absent, when they all are. Schema
                // 1.18, issue #138: a healthy stream can segment to nothing,
                // and a `summary: {}` carrying no reason is byte-identical to
                // a manual set recorded with no sensor at all.
                //
                // READ off the stored analysis, never recomputed. The
                // judgement needs the sample series, not the rep list, so it
                // is not answerable here the way velocityLossBasis above is;
                // re-running the segmenter would mean inflating this set's IMU
                // stream at export time, which this class deliberately does not
                // do. The consequence is stated rather than hidden: every set
                // recorded before 1.18 keeps publishing an empty summary with
                // no reason, permanently, and no later export fills it in.
                //
                // Gated on the REPS, not on whether the analysis carries a
                // word, for the reason repMetricsComplete gives at its own call
                // site -- and not on the export mode either, because the
                // summary reader is exactly the reader who most needs to be
                // told the figures are absent rather than zero.
                noRepsReason = analysis?.noRepsReason?.wireName?.takeIf { reps.isEmpty() },
            ),
        )
    }

    /**
     * A set's lowest trusted bpm, read from its own raw HRM stream rather
     * than the stored row -- the only way this figure can exist for a
     * session recorded before it did. [SetRecordEntity.hrEndOfSetBpm],
     * hrAvgBpm and hrMaxBpm are frozen at whatever HrTrust.isTrusted meant
     * when SessionRepository.recordSet ran; this is computed under whatever
     * it means right now, at export time. That is a real divergence if
     * isTrusted is ever changed later, and it is also exactly what buys
     * retroactive coverage: an old session gets a minBpm computed under
     * today's rule from data it already has, rather than one frozen under a
     * rule that predates the concept of minBpm entirely. [setExport]'s hr
     * gate cannot assume this figure and its three siblings move together,
     * because they are answered by two different clocks.
     *
     * Reached only when [setExport] has no [minBpmOverride] entry for this
     * set -- the standalone `exportJson`/`buildExport` path, summary and
     * detailed JSON with no zip involved. [RawExporter] never reaches this
     * function: it inflates the same HRM stream once, to write the zip's raw
     * CSV entry, and supplies the result through the override instead of
     * asking this class to inflate it again. A malformed or absent stream
     * yields null rather than failing the export, the same shape
     * [RawExporter]'s IMU decode uses.
     */
    private fun minBpm(streams: List<RawStreamEntity>): Int? =
        streams.firstOrNull { it.kind == RawStreamEntity.KIND_HRM }
            ?.let { stream -> runCatching { HrCsv.decode(Gzip.decompress(stream.csvGzip)) }.getOrNull() }
            ?.let { HrTrust.summarize(it).minBpm }

    /**
     * The set's sensor declaration, with the roles that actually arrived
     * filled in, or null when the row states none.
     *
     * [SensorCapturePolicy.present] decides the intersection, in `:core:model`
     * where a test runs on it: which roles count as present is the kind of
     * rule that would otherwise be restated here and in `RawExporter` and
     * disagree in one of them.
     *
     * A stream whose role string this build does not recognise is dropped by
     * [SensorCapturePolicy.roleFromWire] rather than mapped onto a role it
     * does know, so a document written by a later version cannot relabel
     * somebody's capture on the way through.
     */
    private fun sensorsExport(
        record: SetRecordEntity,
        streams: List<RawStreamEntity>,
        roleByAddress: Map<String, SensorRole>,
        kind: ExerciseKind?,
    ): SetSensorsExport? {
        val declared = sessionRepository.decodeSensors(record) ?: return null
        val captured =
            streams.filter { it.kind == RawStreamEntity.KIND_IMU }
                .mapNotNull { SensorCapturePolicy.roleFromWire(it.role) }
        val present = SensorCapturePolicy.present(declared.expected, captured)
        val delivered = deliveredByRole(record, streams, kind, present)
        return SetSensorsExport(
            count = declared.count,
            expected = declared.expected.map(SensorCapturePolicy::wireOf),
            present = present.map(SensorCapturePolicy::wireOf),
            analysedRole = declared.analysed?.let(SensorCapturePolicy::wireOf),
            // Read off the row, never re-decided here (#207). The analysis
            // this document publishes was computed when the set was RECORDED,
            // from whichever stream the record path chose then; deciding again
            // at export time would name a role the frozen figures did not come
            // from. A row an earlier build wrote therefore keeps publishing
            // the role it named, with no flag, and that is what it means.
            analysedFellBack = declared.analysedFellBack,
            shortfall = declared.shortfall?.let(SensorCapturePolicy::shortfallToWire),
            // Read off the row for `analysedFellBack`'s reason (#213). What a
            // link looked like when a set ended is not recoverable afterwards
            // from anything, so re-deciding it here would publish a reading of
            // a link state that exists now rather than one that existed then.
            // Empty on every set an earlier build wrote, and the exporter
            // drops an empty map, so such a set publishes no key -- which is
            // correct rather than a default, no earlier build having been able
            // to observe delivery at all.
            silent = declared.silent
                .map { (role, delivery) ->
                    SensorCapturePolicy.wireOf(role) to ArmedSilencePolicy.wireOf(delivery)
                }.toMap(),
            // The same reading for the set whose single stream carries no role
            // (#224). Read off the row for `silent`'s reason, and never both --
            // a row carrying roles carries the map, a row carrying none carries
            // this. Absent on every set an earlier build wrote, which is
            // correct: no build before this one could observe an unroled link.
            soleSilent = declared.soleSilent?.let(ArmedSilencePolicy::wireOf),
            // Which physical unit carried each armed role (#260). The rule is
            // [SensorCapturePolicy.unitAddresses]' -- roles the set armed only,
            // and no entry for a role two addresses claim -- rather than a
            // second reading of the pairing here, for `present`'s reason: a
            // copy of that decision would be free to disagree with the one the
            // screens draw.
            //
            // DERIVED, and the only key in this object that is not read off the
            // row. It is the pairing as it stands now, so a lifter who
            // re-labels the units between recording a session and exporting it
            // publishes the new labelling over the old capture; the published
            // description says exactly that. Nothing stores the address a
            // capture came from, so the alternative is not a better derivation
            // -- it is a column.
            unitAddresses = SensorCapturePolicy.unitAddresses(declared.expected, roleByAddress)
                .map { (role, address) -> SensorCapturePolicy.wireOf(role) to address }
                .toMap(),
            // WHY the analysed role is the one it is (#278). Read off the row
            // for `analysedFellBack`'s reason: the rule ran over the two
            // streams as they stood when the set ended, so re-deciding here
            // would attribute today's rule to figures produced by yesterday's.
            // Null on every row written before the app could decide it, and the
            // exporter drops a null, so such a set publishes no key -- absence,
            // not a defaulted `declared` claiming a rule ran over a set nothing
            // looked at.
            analysedRoleBasis = declared.analysedRoleBasis?.published,
            // What each present unit's link delivered over the working window
            // (#321). MEASURED HERE from the stored rows, not read off the
            // row: nothing stores it, and measuring at export is what reaches
            // every set already recorded. Both maps are keyed by the same
            // roles; a role whose window holds one distinct stamp keeps its
            // rate and has no spacing.
            deliveredRateHz = delivered.mapValues { (_, measured) -> measured.hz.round1() },
            burstSpacingMs =
            delivered.mapNotNull { (role, measured) -> measured.burstSpacingMs?.let { role to it } }.toMap(),
        )
    }

    /**
     * Each present role's delivery over the set's working window, keyed by the
     * role's wire spelling, or empty where no present role has a stream that
     * can state one (#321).
     *
     * [DeliveredRate] is the arithmetic and [RollExcursion]'s window is the
     * interval. What is decided here is only where the two bounds come from,
     * and they come from where [RawExporter] takes them for the raw archive's
     * `rollExcursion_deg`: the stored prep window's work start, and [SetEnd.of]
     * over the stored cue track with `RepsSourcePolicy.guideCounted` over the
     * row's frozen tempo, its timed marker and [kind]. So a `Done` on a set no
     * cadence ran on closes neither window (#285), and the archive does not
     * hold two answers to when one set ended.
     *
     * Each stream is inflated and parsed here, which [SetSensorsExport]'s own
     * KDoc states as this key's price. Only roled IMU streams of roles in
     * [present] are touched, so a set whose stream carries no role inflates
     * nothing more than it did. A one-sensor set with no sensors declaration
     * never reaches this function at all; a sole-silent one-sensor set does
     * declare and does reach it, with [present] empty, so it too inflates
     * nothing more than it did. Every inflate and decode is inside
     * `runCatching`: a stream that will not parse costs its own figure and
     * not the export.
     */
    private fun deliveredByRole(
        record: SetRecordEntity,
        streams: List<RawStreamEntity>,
        kind: ExerciseKind?,
        present: List<SensorRole>,
    ): Map<String, DeliveredRate.Measured> {
        val imu =
            streams.filter { it.kind == RawStreamEntity.KIND_IMU }.mapNotNull { stream ->
                SensorCapturePolicy.roleFromWire(stream.role)?.takeIf { it in present }?.let { it to stream }
            }
        if (imu.isEmpty()) return emptyMap()
        val workStartedAtMs =
            streams.firstOrNull { it.kind == RawStreamEntity.KIND_PREP }
                ?.let { stream -> runCatching { PrepWindowCsv.decode(Gzip.decompress(stream.csvGzip)) }.getOrNull() }
                ?.workStartedAtMs
        val cadenceGuided =
            RepsSourcePolicy.guideCounted(
                hasTempo = record.tempo != null,
                isTimed = record.actualDurationS != null,
                kind = kind,
            )
        val end =
            streams.firstOrNull { it.kind == RawStreamEntity.KIND_CUES }
                ?.let { stream -> runCatching { CueCsv.decode(Gzip.decompress(stream.csvGzip)) }.getOrNull() }
                ?.let { cues -> SetEnd.of(cues, cadenceGuided) }
                ?: SetEnd.NotCued
        return imu.mapNotNull { (role, stream) ->
            runCatching { ImuCsv.decode(Gzip.decompress(stream.csvGzip)) }.getOrNull()
                ?.let { samples -> DeliveredRate.of(samples, workStartedAtMs, end) }
                ?.let { measured -> SensorCapturePolicy.wireOf(role) to measured }
        }.toMap()
    }

    /**
     * Into the plan's own vocabulary, so a reader holding both schemas reads
     * `"concentric": "down"` the same way in each.
     *
     * [ResolvedGeometry] speaks in the app's terms because it records what the
     * app used; this is the one place the two vocabularies meet.
     */
    // A hold or a carry has no stroke, so it publishes neither stroke word nor
    // a source for either (#297, export 1.26): the stored values are an
    // absence the resolver had to fill, never something measured or declared.
    private fun geometryExport(g: ResolvedGeometry): GeometryExport {
        val stroke = GeometryExport.publishesStroke(g.kind)
        return GeometryExport(
            startsWith = g.startsWith.name.lowercase().takeIf { stroke },
            concentric = (if (g.concentricUp) "up" else "down").takeIf { stroke },
            plane = if (g.horizontal) "horizontal" else "vertical",
            sensorOnStack = g.sensorOnStack,
            sensorInverted = g.sensorInverted,
            travelRatio = g.travelRatio,
            kind = g.kind.name.lowercase(),
            bodyweight = g.bodyweight,
            source =
            GeometrySourceExport(
                startsWith = g.sources.startsWith.name.lowercase().takeIf { stroke },
                concentric = g.sources.concentric.name.lowercase().takeIf { stroke },
                plane = g.sources.plane.name.lowercase(),
                kind = g.sources.kind.name.lowercase(),
                travelRatio = g.sources.travelRatio.name.lowercase(),
                sensorOnStack = g.sources.sensorOnStack.name.lowercase(),
                bodyweight = g.sources.bodyweight.name.lowercase(),
                // Null on a row stored before 1.26 (#289), which never recorded
                // it, and so omitted: no answer is invented for such a set.
                sensorInverted = g.sources.sensorInverted?.name?.lowercase(),
            ),
        )
    }

    private fun List<Double>.averageOrNull(): Double? = if (isEmpty()) null else average()

    private fun Double.round1(): Double = Math.round(this * 10.0) / 10.0

    private fun Double.round2(): Double = Math.round(this * 100.0) / 100.0

    private fun Double.round3(): Double = Math.round(this * 1000.0) / 1000.0
}

/**
 * The answer as it may be PUBLISHED: read back through the vocabulary, or
 * absent (#189).
 *
 * THE PUBLISH BOUNDARY IS THE LAST GATE, NOT A SECOND OPINION. The vocabulary
 * is enforced where the value is PRODUCED and this build cannot write a row
 * that breaks it -- but the column is TEXT, and `SetLimiter.ofStored`'s own
 * KDoc says a row written by a LATER build may carry a value this one has
 * never heard of, so an unrecognised one publishes as NO answer rather than as
 * a member of a closed enum the document promises.
 */
private val SetRecordEntity.publishedLimiter: String?
    get() = SetLimiter.ofStored(limiter)?.stored

/**
 * Whose count this row's [SetRecordEntity.actualReps] is (#286), read by both
 * export writers as the published word and by the history card's count chip
 * (#325) -- one derivation, so the card and the export cannot name two
 * counters for one row.
 *
 * One definition read by both export writers, [publishedLimiterNote]'s reason:
 * the session document is serialised by kotlinx and the archive's manifest is
 * assembled as text by a different function, and a rule written twice drifts.
 *
 * The RULE is `RepsSourcePolicy`'s, in `:core:model` where a table covers every
 * row of it. What this adds is the two inputs the policy cannot read off a row
 * itself:
 *
 * - TIMED is `actualDurationS != null`. That column is written only by
 *   `recordedTimedEnd`, which returns null on every set that is not a hold
 *   or a carry, so the column IS the timed marker. `AbandonedSetPolicy` reads
 *   it the same way one field up. The PUBLISHED duration is not used, because a
 *   set abandoned in its prep publishes no duration and is still a timed set.
 * - A CADENCE HAVING RUN is `RepsSourcePolicy.guideCounted` over two frozen
 *   facts: the `tempo` prescribed onto the row when the set was recorded --
 *   never a plan read at export time, which can have been edited or deleted
 *   since -- and [kind], the kind of exercise the same row's geometry froze.
 *   BOTH, because a tempo is not a cadence: an explosive lift is judged on peak
 *   velocity and is paced by nothing whatever tempo is written on it, so the
 *   tempo alone published `metronome` for a set the lifter tapped rep by rep.
 *   [kind] is null on a row with no stored geometry, where the fallback is the
 *   tempo and the collapse is the policy's to state.
 *
 * - WHAT THE GUIDE CALLED is [guideCalls], the length of the set's archived
 *   rep-mark stream (#336). On a guided set that stream holds one mark per rep
 *   the cadence called and nothing else, so it is the guide's own count, kept
 *   whatever the lifter later corrected `actualReps` to; [guideCalls] the
 *   function reads it. Null where no such stream is stored.
 *
 * @param kind the frozen geometry's exercise kind, or null where the row stores
 *   no geometry. Passed rather than looked up: the exercise catalogue at export
 *   time is not what the set was recorded against, `custom_exercises` stores no
 *   kind at all, and `ExerciseDef`'s kind for an id outside the seed list is its
 *   own admitted guess.
 * @param guideCalls how many reps the cadence guide called, or null. Required
 *   rather than defaulted, so a caller cannot leave it out and publish a word
 *   the export would not.
 */
fun SetRecordEntity.repsSourceOf(kind: ExerciseKind?, guideCalls: Int?): RepsSource? = RepsSourcePolicy.published(
    liveReps = liveReps,
    repsManual = repsManual,
    timed = actualDurationS != null,
    guideCounted =
    RepsSourcePolicy.guideCounted(
        hasTempo = tempo != null,
        isTimed = actualDurationS != null,
        kind = kind,
    ),
    recordedReps = actualReps,
    guideCalls = guideCalls,
)

/**
 * The guide's own called count this row publishes as `guideReps` (1.26,
 * #336), or null: [RepsSourcePolicy.publishedGuideReps] over the same inputs
 * [repsSourceOf] reads, so the count beside the word and the word itself are
 * one derivation's.
 */
fun SetRecordEntity.guideRepsOf(kind: ExerciseKind?, guideCalls: Int?): Int? = RepsSourcePolicy.publishedGuideReps(
    liveReps = liveReps,
    repsManual = repsManual,
    timed = actualDurationS != null,
    guideCounted =
    RepsSourcePolicy.guideCounted(
        hasTempo = tempo != null,
        isTimed = actualDurationS != null,
        kind = kind,
    ),
    guideCalls = guideCalls,
)

/**
 * One stored [LivePeak] as published: velocity to the millimetre per second,
 * power to a tenth of a watt and the spreads to a tenth of a percent -- finer
 * than the in-set screen's 0.01 m/s, whole watts and whole percent, so the
 * comparison with repMetrics is not rounded away. No figure here is accurate
 * to that resolution.
 */
internal fun livePeakExport(peak: LivePeak): LivePeakExport = LivePeakExport(
    rep = peak.rep,
    peakVelMps = roundTo(peak.velocityMps, 1_000.0),
    peakVelSpreadPct = peak.velocitySpreadPct?.let { roundTo(it, 10.0) },
    peakPowerW = peak.powerW?.let { roundTo(it, 10.0) },
    peakPowerSpreadPct = peak.powerSpreadPct?.let { roundTo(it, 10.0) },
    units = peak.units,
)

private fun roundTo(value: Double, scale: Double): Double = Math.round(value * scale) / scale

/**
 * How many rep marks a set's archived rep-mark stream holds, or null where it
 * stores none or the stream will not parse (#336).
 *
 * On a guided set that is the count the cadence guide called; on a set the
 * lifter tapped it is their taps; a sensor-counted set stores none. Which of
 * those it is, `RepsSourcePolicy` decides from the set's shape -- this only
 * counts. `runCatching` for the reason the session document's own rep-mark
 * decode gives: a mark is the least of what either document carries.
 */
fun List<RawStreamEntity>.guideCalls(): Int? = firstOrNull { it.kind == RawStreamEntity.KIND_REPS }
    ?.let { stream -> runCatching { RepMarkCsv.decode(Gzip.decompress(stream.csvGzip)).size }.getOrNull() }

/** [repsSourceOf] as the word both export writers publish. */
private fun SetRecordEntity.publishedRepsSource(kind: ExerciseKind?, guideCalls: Int?): String? =
    repsSourceOf(kind, guideCalls)?.wireName

/**
 * The rep count this row publishes, or null on a timed set (#71).
 *
 * One definition read by both export writers, [publishedRepsSource]'s reason.
 * TIMED is `actualDurationS != null`, the marker that function reads and for
 * the reason it states: a set abandoned in its prep publishes no duration and
 * is still a timed set. `RepsSourcePolicy.publishedReps` owns the rule.
 */
private val SetRecordEntity.publishedReps: Int?
    get() = RepsSourcePolicy.publishedReps(actualReps, timed = actualDurationS != null)

/**
 * The word saying which of four things decided this row's recorded seconds, or
 * null where there is nothing to say. Issue #259.
 *
 * READ BACK THROUGH THE ENUM rather than published as stored. The column is
 * TEXT; a row written by a build this one does not know about, or by a hand
 * editing the database, could hold anything, and the published key is
 * schema-constrained to four words. An unknown word publishes nothing, which is
 * the same absence a pre-v19 row gets.
 *
 * GATED ON THE DURATION being published. [AbandonedSetPhase.durationS] is null
 * on a set that never entered its work phase (#216) and on every set that is
 * not timed; a word about seconds that are not published would qualify nothing.
 *
 * @param phase the same phase decision the duration itself is published from,
 *   passed rather than recomputed so the two cannot disagree about whether this
 *   set has seconds.
 */
private fun SetRecordEntity.publishedHoldEnd(phase: AbandonedSetPhase): String? =
    phase.durationS?.let { HoldEndSource.ofPublished(durationEndedBy)?.published }

/**
 * The free-text note as it may be PUBLISHED: only where an answer stands
 * beside it (#189).
 *
 * One definition, read by both export writers, and that is the point rather
 * than tidiness. The session document is serialised by kotlinx and the raw
 * archive's manifest is assembled as text by a different function; a rule
 * written twice is a rule that drifts, and the half that drifts is whichever
 * writer the next change does not open.
 *
 * The gate is on the ANSWER being present rather than on it being `other`,
 * which is the weaker of the two available rules and is chosen deliberately.
 * Nothing this app writes puts a note beside any other answer -- the write
 * path drops it -- so the stricter rule would fire only on a row this build
 * did not produce, and would silently delete a lifter's words from the export
 * rather than publish something a reader can see is odd. What it does refuse
 * is a note with NO answer to attach to: that is free text a reader can
 * neither group nor attribute, and the published schema promises it is not
 * there.
 *
 * The note is normalized again on the way out, and that second pass matters
 * more than the gate above it: the manifest is assembled as text and escapes
 * nothing, so one stored backslash does not corrupt one note, it makes
 * meta.json unparseable for every set in the session.
 */
private val SetRecordEntity.publishedLimiterNote: String?
    get() = SetLimiter.normalizeNote(limiterNote)?.takeIf { publishedLimiter != null }

/**
 * This row's targets and its rest as the export publishes them (#157, #219).
 *
 * The one builder of [SetPrescriptionExport] in this module, called by both
 * writers. Every key but one reads one column, straight off the row and never
 * recomputed: the plan's frozen load, count, hold and tempo; the working load,
 * count and hold the set ran against; the plan's rest; and the tempo the set
 * ran. No working key is backfilled from its planned sibling: a row written
 * before database v20 holds null in each, and publishes nothing for them.
 *
 * `restMeasured_s` is the one computed key, [RestMeasurePolicy.measuredS]
 * over the row's stored rest instant and [nextStartedAtMs], the next set's
 * start. Null where either is absent -- a row written before v20, the last set
 * of a session -- or where the two are inverted.
 *
 * @param nextStartedAtMs the start instant of the set that came next in the
 *   session, in `orderIdx` order, or null on the last set.
 */
private fun SetRecordEntity.prescriptionExport(nextStartedAtMs: Long?): SetPrescriptionExport = SetPrescriptionExport(
    plannedLoadKg = plannedLoadKg,
    workingLoadKg = workingLoadKg,
    plannedReps = plannedReps,
    workingReps = workingReps,
    plannedDurationS = plannedDurationS,
    workingDurationS = workingDurationS,
    restS = plannedRestS,
    restMeasuredS = RestMeasurePolicy.measuredS(restStartedAtMs, nextStartedAtMs),
    tempoPrescribed = tempo,
    plannedTempo = plannedTempo,
)

/**
 * Each set's NEXT set's start instant, by set id, in `orderIdx` order across
 * the whole session (#157). The last set has no entry.
 *
 * Across the session and not within an exercise, because the rest after a set
 * ends at whichever START came next -- the owner's reading of where rest
 * ends, 2026-09-25: "I consider rests a minimum. If it takes more time to
 * setup I do." One function for both writers, so the manifest and the session
 * document measure one rest from one pair of instants.
 */
private fun nextStartsById(sets: List<SetRecordEntity>): Map<Long, Long> =
    sets.sortedBy { it.orderIdx }.zipWithNext { set, next -> set.id to next.startedAtMs }.toMap()

/**
 * The void reason as it may be PUBLISHED: only where the mark stands beside
 * it (#60).
 *
 * One definition, read by both export writers, for [publishedLimiterNote]'s
 * reason and against the same failure: the session document is serialised by
 * kotlinx while the raw archive's manifest is assembled as text, and a rule
 * written twice is a rule that drifts.
 *
 * NORMALIZED AGAIN ON THE WAY OUT, which matters more than the gate. The
 * manifest escapes nothing, so one stored backslash does not corrupt one
 * reason -- it makes that whole document unparseable for every set in the
 * session. `SessionRepository.setVoided` normalizes on the way in as well;
 * this pass is what makes the claim true of a row this build did not write.
 *
 * The gate is the mark, because a reason without one is words a reader can
 * neither group nor attribute, and the published schema promises it is not
 * there.
 */
private val SetRecordEntity.publishedVoidReason: String?
    get() = VoidSetPolicy.reason(voidReason)?.takeIf { voided }

/**
 * Builds the raw-data zip: per-set CSVs (device-frame IMU + HRM), the FULL
 * detailed session analysis (session.json — everything the JSON export has,
 * including per-rep velocity/power, tempo compliance, RPE, sides, durations,
 * and HRV), and a meta.json manifest describing every file (spec 4.3).
 */
class RawExporter(
    private val sessionRepository: SessionRepository,
    private val sessionExporter: SessionExporter,
    private val appVersion: String,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    /**
     * BEST_SPEED, not the ZipOutputStream default (DEFAULT_COMPRESSION):
     * measured on issue #29's own 17-set composite, DEFLATE at the default
     * level cost 503-614 ms (min 503, 7 trials); BEST_SPEED cost 119-204 ms
     * (min 119) for a 25.5% larger archive (1,671,929 B against 1,332,338
     * B). No change to what a reader gets out of the zip: a Deflater level
     * only decides how hard the algorithm looks for redundancy, never the
     * decompressed bytes, so every entry is still the identical plain-text
     * CSV it always was. A constructor parameter, not a hardcoded call,
     * because a level is otherwise unreadable back out of a zip archive --
     * only the compression METHOD is recorded in the format, not the level
     * -- so a test that wants to prove which level actually ran needs to
     * hold two real archives built at two known levels apart, not infer one
     * from output size against a hand-built reference with different
     * entries and therefore different overhead.
     */
    private val zipCompressionLevel: Int = Deflater.BEST_SPEED,
) {
    /**
     * Issue #29's fold, in one place: each set's streams are fetched once and
     * each stream's bytes are inflated once, here, in this loop -- not once
     * for the raw zip entry and again for whatever structured figure needs
     * it. The IMU decode this used to duplicate (`imuSamples`, its own
     * separate inflate) is gone; the text this loop already holds is parsed
     * directly. The HRM decode is folded the same way, but crosses into
     * [SessionExporter]: `minBpm` is computed here, from the text this loop
     * already holds, and handed to [SessionExporter.exportJson] through
     * [SessionExporter.buildExport]'s `minBpmOverride`, rather than letting
     * that call inflate the same stream a second time the way it did when
     * minBpm was added for issue #90.
     *
     * The fold stops at this class. [SessionExporter], called last here to
     * write `session.json`, inflates some of the same streams again from its
     * own fetch: the HRM stream for its trust verdict, the cue track for
     * `voiceCues`, and since #321 each present role's IMU stream, with the
     * prep and cue streams, to measure `deliveredRate_hz` and
     * `burstSpacing_ms`. [SetSensorsExport]'s KDoc states the #321 part as
     * that key's price.
     */
    suspend fun buildZip(sessionId: Long): ByteArray? = withContext(dispatcher) {
        val session = sessionRepository.session(sessionId) ?: return@withContext null
        val sets = sessionRepository.sets(sessionId)
        val out = ByteArrayOutputStream()
        val meta = StringBuilder()
        meta.append("{\n  \"epoch\": \"${Instant.ofEpochMilli(session.startedAtMs)}\",\n")
        // Beside the instant they qualify. The zip has to stand on its own: an
        // analysis that opens only the CSVs has `epoch` and a pile of epoch
        // milliseconds, and nothing that turns either into a local time of day.
        //
        // Flat keys here and a nested object in session.json, which is what the
        // two documents already do with geometry. `timeZoneId` rather than
        // `timeZone` so one key name never means a string in one artifact and
        // an object in the other. Omitted entirely when the session carries no
        // zone -- this file writes no null literals.
        RecordedTimeZone.of(session.zoneId, session.utcOffsetMinutes)?.let { zone ->
            meta.append("  \"utcOffsetMinutes\": ${zone.utcOffsetMinutes},\n")
            meta.append("  \"timeZoneId\": \"${zone.id.replace("\"", "'")}\",\n")
        }
        meta.append("  \"appVersion\": \"$appVersion\",\n  \"sensorModel\": \"WitMotion WT901BLECL\",\n")
        meta.append("  \"analysisFile\": \"session.json\",\n")
        meta.append("  \"csvHeaderImu\": \"${ImuCsv.HEADER}\",\n  \"csvHeaderHrm\": \"${HrCsv.HEADER}\",\n")
        meta.append("  \"csvHeaderCues\": \"${CueCsv.HEADER}\",\n")
        // A header per format the archive can contain. The rep-mark CSV needs
        // no change to the zip loop -- every stream is written as
        // set%02d_<exercise>_<kind>.csv and the kind alone names the file --
        // but a column layout stated nowhere is one a reader has to guess at.
        // docs/schemas/raw-meta.schema.json (#326) describes this key; the
        // layout itself is only ever stated here.
        meta.append("  \"csvHeaderReps\": \"${RepMarkCsv.HEADER}\",\n")
        // A fifth format, and the same reasoning: the prep window is stored as
        // a stream and so is written into the archive as a file by the same
        // loop, and a file whose column layout is stated nowhere is one a
        // reader has to guess at.
        meta.append("  \"csvHeaderPrep\": \"${PrepWindowCsv.HEADER}\",\n")
        meta.append("  \"sets\": [\n")

        // zipCompressionLevel is documented on the constructor parameter, not
        // repeated here.
        ZipOutputStream(out).apply { setLevel(zipCompressionLevel) }.use { zip ->
            val setLines = mutableListOf<String>()
            // Every set gets an entry, even null, so setExport's `record.id in
            // minBpmOverride` check (rather than a value-nullity check) can tell
            // "computed here, nothing trusted" apart from "not computed here".
            val minBpmBySet = mutableMapOf<Long, Int?>()
            // The same next-start reading session.json takes, so the two
            // documents measure one rest from one pair of instants (#157).
            val nextStart = nextStartsById(sets)
            for ((idx, record) in sets.withIndex()) {
                val streams = sessionRepository.rawStreams(record.id)
                val files = mutableListOf<String>()
                // Keyed by role, not a single `var`, and that is issue #156's
                // near miss rather than a tidy-up. This used to be
                // `var imuText` assigned in the loop, so a set carrying two
                // `imu` rows handed the descriptor only the LAST one seen --
                // one of the lifter's two captures silently missing from a
                // manifest that looked complete. The key is nullable because a
                // one-sensor stream carries no role, and that entry is exactly
                // what the unchanged single-sensor path reads back.
                val imuTextByRole = LinkedHashMap<String?, String>()
                val imuFileByRole = LinkedHashMap<String?, String>()
                // Parsed from the text this loop already inflated, like every
                // other figure the descriptor reads out of a stream.
                var prepWindow: PrepWindow? = null
                // The instant the app CALLED the set over, from the text this
                // loop already inflated. `SetEnd` is asked rather than the cue
                // track re-read here, so the boundary the raw manifest windows
                // a roll sweep at is the same one the rep list is bounded at
                // and the archive cannot come to hold two answers to it.
                //
                // The decode is inside `runCatching` for the reason the IMU
                // decode beside it is: `CueCsv.decode` throws on a malformed
                // row. That guard cannot be observed through this exporter
                // today -- `SessionExporter` decodes the SAME stream unguarded
                // when it builds `session.json`, later in this same call, so a
                // corrupt cue row fails the whole export there. Named and left
                // alone: it is a defect of its own and not #133's.
                //
                // Which terminal word may bound it depends on whether a
                // CADENCE ran, and that is `RepsSourcePolicy.guideCounted`
                // over the two frozen facts this exporter already publishes
                // `repsSource` from. Not the tempo alone WHERE THE GEOMETRY
                // IS STORED, which is what keeps an unpaced explosive lift
                // from reading as guided; on a row with no stored geometry
                // `guideCounted` falls back to the tempo. It also reads the
                // tempo COLUMN, which holds the string as prescribed, while
                // `RecordViewModel` freezes the live `cadenceGuided` from a
                // PARSED tempo -- so on a row whose tempo string
                // `Tempo.parseOrNull` rejects, the two derivations disagree
                // wherever the tempo is what decides: any row with no stored
                // geometry, and a stored-geometry row that is not explosive.
                // A stored-geometry explosive row answers false either way.
                // On those shapes the raw manifest's roll window may be
                // bounded where the stored rep list was not. `Done` is also the
                // rep-count milestone a lifter counting their own set hears
                // at the planned count, so on such a set it bounds nothing
                // and the roll sweep below covers the whole capture (#285).
                val cadenceGuided =
                    RepsSourcePolicy.guideCounted(
                        hasTempo = record.tempo != null,
                        isTimed = record.actualDurationS != null,
                        kind = sessionRepository.decodeGeometry(record)?.kind,
                    )
                var setEnd: SetEnd = SetEnd.NotCued
                for (stream in streams) {
                    val name = entryName(idx, record, stream)
                    val text = Gzip.decompress(stream.csvGzip)
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(text.toByteArray(Charsets.UTF_8))
                    zip.closeEntry()
                    files += name
                    when (stream.kind) {
                        RawStreamEntity.KIND_IMU -> {
                            imuTextByRole[stream.role] = text
                            imuFileByRole[stream.role] = name
                        }
                        RawStreamEntity.KIND_HRM -> minBpmBySet[record.id] = minBpmFrom(text)
                        RawStreamEntity.KIND_PREP -> prepWindow = PrepWindowCsv.decode(text)
                        RawStreamEntity.KIND_CUES ->
                            setEnd =
                                runCatching {
                                    SetEnd.of(CueCsv.decode(text), cadenceGuided)
                                }.getOrDefault(SetEnd.NotCued)
                    }
                }
                if (record.id !in minBpmBySet) minBpmBySet[record.id] = null
                // The raw zip has to stand on its own: an analysis that opens
                // only the CSVs must still be able to tell left from right, a
                // warm-up from a working set, and which sets were rotating
                // enough for attitude error to matter.
                setLines +=
                    buildSetDescriptor(
                        idx,
                        record,
                        streams,
                        files,
                        imuTextByRole,
                        imuFileByRole,
                        prepWindow,
                        setEnd,
                        nextStart[record.id],
                    )
            }
            meta.append(setLines.joinToString(",\n")).append("\n  ]\n}\n")
            zip.putNextEntry(ZipEntry("meta.json"))
            zip.write(meta.toString().toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            val sessionJson =
                sessionExporter.exportJson(sessionId, includeRepDetail = true, minBpmOverride = minBpmBySet)
            sessionJson?.let {
                zip.putNextEntry(ZipEntry("session.json"))
                zip.write(it.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        out.toByteArray()
    }

    /**
     * A malformed HRM stream yields null rather than failing the export, the
     * same shape [imuSamples] uses for the IMU side.
     */
    private fun minBpmFrom(hrText: String): Int? =
        runCatching { HrCsv.decode(hrText) }.getOrNull()?.let { HrTrust.summarize(it).minBpm }

    /**
     * What a stream is called inside the archive.
     *
     * The role is appended to the KIND segment rather than being folded into
     * the kind itself: `raw_streams.kind` stays the equality-matched vocabulary
     * every selector in this package relies on, and the hyphenated form exists
     * only here, in a filename, where a person reads it. A one-sensor stream
     * carries no role and keeps the name it has always had, which is what makes
     * a single-sensor archive byte-identical to what earlier versions wrote.
     */
    private fun entryName(idx: Int, record: SetRecordEntity, stream: RawStreamEntity): String {
        val kind = stream.role?.let { "${stream.kind}-$it" } ?: stream.kind
        return "set%02d_%s_%s.csv".format(idx + 1, record.exerciseId, kind)
    }

    private fun buildSetDescriptor(
        idx: Int,
        record: SetRecordEntity,
        streams: List<RawStreamEntity>,
        files: List<String>,
        imuTextByRole: Map<String?, String>,
        imuFileByRole: Map<String?, String>,
        prepWindow: PrepWindow?,
        setEnd: SetEnd,
        nextStartedAtMs: Long?,
    ): String {
        // The same policy the session document asks, so the two cannot
        // disagree about one set (#216).
        val phase = AbandonedSetPolicy.published(record.workBegan, record.actualDurationS, record.prepS)
        val fields = mutableListOf<String>()
        fun num(key: String, value: Any?) = value?.let { fields += "\"$key\": $it" }
        fun str(key: String, value: String?) = value?.let { fields += "\"$key\": \"${it.replace("\"", "'")}\"" }
        fun flag(key: String, value: Boolean) = if (value) fields += "\"$key\": true" else Unit

        // Not [flag]. That one omits a false, which is right for warmup and
        // failed -- absence there reads correctly as "not flagged" -- and wrong
        // for geometry, where a reader that cannot see the key has to decide
        // whether the sensor was on a stack, and "the app did not say" and
        // "the app said no" are different answers.
        fun bool(key: String, value: Boolean) = fields.add("\"$key\": $value")

        num("set", idx + 1)
        str("exercise", record.exerciseId)
        num("load_kg", record.loadKg)
        num("load_lb", Math.round(record.loadKg * WeightUnit.LB_PER_KG * 10.0) / 10.0)
        // Beside the sum it is part of, in the manifest as well as in
        // session.json (#220). `num` drops a null, so a set with no
        // body-weight term publishes no key rather than a zero.
        num("bodyWeight_kg", record.bodyWeightKg)
        // [num] drops the null [publishedReps] returns on a timed set (#71),
        // and writes a rep set's 0, which is a count.
        num("reps", record.publishedReps)
        // The set's targets and its rest -- planned, working, and the rest two
        // instants measured -- from the SAME object session.json publishes
        // (#219, #157). Each writer listing these keys for itself is how
        // `plannedLoad_kg`, `plannedDuration_s` and `rest_s` reached
        // session.json and never this manifest; a key added to
        // [SetPrescriptionExport] now reaches both or neither. [str] for a
        // string and [num] for a number, so the manifest writes each value the
        // way it writes every other, and a null -- absent from both documents
        // -- is skipped rather than written as a literal.
        Json.encodeToJsonElement(SetPrescriptionExport.serializer(), record.prescriptionExport(nextStartedAtMs))
            .jsonObject.filterValues { it != JsonNull }
            .forEach { (key, value) ->
                val primitive = value.jsonPrimitive
                if (primitive.isString) str(key, primitive.content) else num(key, primitive.content)
            }
        num("duration_s", phase.durationS)
        // Beside the figure it qualifies, in the manifest as well as in the
        // session document (#259). Two writers, one fact, one extension.
        str("durationEndedBy", record.publishedHoldEnd(phase))
        // The set never entered its work phase, so the zeros beside this are
        // absences rather than measurements (#216). In the manifest as well as
        // the session document: two writers, one fact.
        flag("abandonedInPrep", phase.abandonedInPrep)
        str("side", record.side)
        // The prescription beside the arm worked, in the archive's manifest as
        // well as in the session document (#215). Two writers, one fact: a key
        // wired into only one of them publishes half a record, and which half
        // depends on which file the coach opened.
        str("plannedSide", record.plannedSide)
        num("rpe", record.rpe)
        // Beside the number it qualifies, in the manifest as well as in
        // session.json (#244). `str` drops a null, and the null here is the
        // same decision the session document makes.
        str("rpeScale", EffortScale.publishedScale(record.rpe, record.rpeScale))
        flag("failed", record.failed)
        // [bool] and not [flag], gated on there being a failure at all: a
        // published false here is a real statement -- the app derived it and
        // the lifter never said so -- and omitting it would lose exactly the
        // half of the record #216 exists to add.
        FailureProvenancePolicy.published(record.failed, record.failedByLifter)?.let { bool("failedByLifter", it) }
        // The recording build's contract (#38), as session.json publishes it.
        // Two writers, one fact; [str] drops the null every pre-v21 row holds.
        str("analysisSchemaVersion", record.analysisSchemaVersion)
        // The reason, in the archive's manifest as well as in the session
        // document. Two writers, one fact: a change wired into only one of
        // them publishes half a record, and which half depends on which file
        // the coach opened.
        //
        // [str] and not [bool]: absence must go on reading as "not asked" for
        // every archive already written. The note is the first FREE TEXT this
        // writer has ever carried -- every value before it was a machine token
        // -- and it is safe here because it is normalized on the way OUT, in
        // [publishedLimiterNote], and not only on the way in. Relying on the
        // write path alone was an assumption about a writer held at a reader:
        // a backslash arriving from a row this build did not write would not
        // corrupt the note, it would make this whole manifest unparseable for
        // every set in the session.
        str("limiter", record.publishedLimiter)
        str("limiterNote", record.publishedLimiterNote)
        flag("warmup", WarmupMarkPolicy.effective(record.warmup, record.warmupMark))
        // Which of the two facts this document carries. Without it a
        // plan-declared ramp and one the lifter marked at the rack read
        // identically, and the plan's own word -- overridden in the value
        // above -- would vanish with nothing saying it had.
        flag("warmupByLifter", WarmupMarkPolicy.markedByLifter(record.warmupMark))
        // [flag], never [bool]: absence must go on reading as "prescribed"
        // for every archive already written, and a `false` here would change
        // the bytes of every past session's manifest for no gain (#177).
        flag("added", record.added)
        // The lifter's statement that they did not perform this set, in the
        // archive's manifest as well as in the session document. Two writers,
        // one fact: a mark wired into only one of them publishes half a
        // record, and which half depends on which file the coach opened.
        //
        // [flag], never [bool]: absence must go on reading as "performed, or
        // recorded before the app could ask" for every archive already
        // written, and a `false` here would change the bytes of every past
        // session's manifest for no gain -- the rule `added` follows one line
        // above.
        flag("voided", record.voided)
        // A set written back from an interrupted capture (#100): the same
        // fact session.json publishes, and [flag] for the reason `added`
        // gives -- absence keeps reading as "the set ended" in every archive.
        flag("recovered", record.recovered)
        str("voidReason", record.publishedVoidReason)
        flag("repsManual", record.repsManual)
        // Whose count `reps` above is, and what the sensor counted (#286). Here
        // as well as in session.json because the archive has to stand on its
        // own: a reader who opens the CSVs alone has this file and nothing else,
        // and `reps` without it is an integer with four possible authors.
        //
        // [num] drops a null, which is what withholds the live count from every
        // set no live counter ran on -- and writes a real 0, which is also
        // right: a sensor-counted set whose detector resolved nothing counted
        // zero.
        //
        // The geometry is decoded ONCE here and read again by the geometry block
        // below, so the kind the counter word is derived from and the kind this
        // manifest publishes are one fact. session.json decodes it once for the
        // same reason, at the top of `setExport`.
        val geometry = sessionRepository.decodeGeometry(record)
        str("repsSource", record.publishedRepsSource(geometry?.kind, streams.guideCalls()))
        num("liveReps", record.liveReps)
        // The prep, both halves. [num] drops a null, which is right -- a set
        // that ran no voice guide has no prep -- and writes a real 0, which is
        // also right: 0 is the prep in which nothing is spoken before the first
        // stroke call, not the absence of one.
        //
        // Here as well as in session.json because the archive has to stand on
        // its own, and because the cue track can no longer answer it: LeadInPlan
        // fixes the launch phrase to the END of the prep, so Ready sits a
        // prescribed PHRASE_S seconds before the first movement cue whether the
        // prep was 2 seconds or 20.
        num("plannedPrep_s", record.plannedPrepS)
        num("prep_s", phase.prepS)
        // Which way the lift moved and how the sensor was mounted.
        //
        // This manifest is the only thing a reader who opens the CSVs alone
        // has: the samples are device-frame and carry no phase labels, so
        // without this there is nothing to tell an eccentric from a concentric.
        // On a leg curl or a pushdown the down stroke is the drive, and no
        // accelerometer trace says so.
        //
        // Omitted entirely for a set that carries no stored geometry, which is
        // every set recorded before the column existed.
        //
        // `concentricSource` is the word beside the word: whether that
        // direction was DECLARED by a plan, SEEDED, or is the app's default
        // standing because nothing said (#263). `seeded` here means only
        // that the id has an ExerciseDef.SEED entry -- SetGeometryPolicy
        // computes one `seeded` flag from `seedById` and passes it to five
        // of the seven geometry values, this one among them -- and NOT that
        // a seed supplied a drive direction; no seed carries one, which is
        // what DriveDownFamilyTest pins. `inferred` is the fourth word of
        // that enum and is unreachable here: this value is resolved with
        // inference switched off, because guessing the drive from words in
        // an id is deliberately refused. session.json has published it as
        // geometry.source.concentric since the geometry block landed; this
        // manifest published the resolved value alone, so a reader with the
        // CSVs and this file could not tell field-39 (#263)'s four
        // "concentric": "up" pulldowns -- every one of them a default --
        // from four the plan meant.
        // Flat here and nested there, which is what these two documents
        // already do with geometry.
        //
        // A hold or a carry writes none of the three stroke keys (#297), the
        // split session.json takes through the same GeometryExport.publishesStroke.
        geometry?.let { g ->
            if (GeometryExport.publishesStroke(g.kind)) {
                str("startsWith", g.startsWith.name.lowercase())
                str("concentric", if (g.concentricUp) "up" else "down")
                str("concentricSource", g.sources.concentric.name.lowercase())
            }
            str("plane", if (g.horizontal) "horizontal" else "vertical")
            bool("sensorOnStack", g.sensorOnStack)
            bool("sensorInverted", g.sensorInverted)
            num("travelRatio", g.travelRatio)
            str("kind", g.kind.name.lowercase())
            bool("bodyweight", g.bodyweight)
        }
        // How many accelerometers this set was armed with, which roles they
        // carried and which one everything else in this descriptor describes
        // (#156). Omitted entirely on the ordinary one-sensor set, which is
        // what keeps that archive's manifest what it has always been.
        //
        // Flat keys here and a nested object in session.json, which is what
        // the two documents already do with geometry and with the time zone;
        // the names differ deliberately, so one key never means a number in
        // one artifact and an object in the other.
        val declared = sessionRepository.decodeSensors(record)
        val analysedRole = declared?.analysed?.let(SensorCapturePolicy::wireOf)
        declared?.let { d ->
            num("sensorsArmed", d.count)
            // Absent when nothing was in the way, which is a dual set and the
            // ordinary one-sensor set both -- and the ordinary one does not
            // reach here at all, the whole declaration being null. Present
            // for two PAIRED units the app could not tell apart, the state
            // session.json also publishes and which neither document can
            // otherwise express, and, since #224, for a one-sensor set whose
            // sole unit was silent -- which reaches here with a declaration
            // and no shortfall, because nothing was in the roster's way.
            // Paired, not connected: nothing here has looked at a link, so it
            // does not say the second unit was on.
            str("sensorsShortfall", d.shortfall?.let(SensorCapturePolicy::shortfallToWire))
            // Written even when empty. An empty list is a set whose stream
            // carries no role: two paired units the app could not tell apart,
            // or -- since #224 -- one paired unit that delivered nothing, or
            // -- since #209 -- one that delivered too few frames to analyse.
            // Which of the two is sensorsShortfall and sensorsSoleSilent. An
            // absent key would read as this version not stating it.
            fields += "\"sensorRolesExpected\": " +
                "[${d.expected.joinToString(", ") { "\"${SensorCapturePolicy.wireOf(it)}\"" }}]"
            str("analysedRole", analysedRole)
            // [flag], so a false is omitted rather than written: the ordinary
            // set says nothing here and session.json says nothing there,
            // because its exporter drops the same default. Both documents
            // express "the analysed role is the role the set armed" by
            // omission, which is also what every archive written before this
            // key existed says.
            flag("analysedFellBack", d.analysedFellBack)
            // WHY that role, in the same three words session.json publishes
            // (#278). Worth the key HERE in particular: this manifest already
            // carries each role's own `rollExcursion_deg` and
            // `rollExcursionBasis`, which are ONE of the two inputs the
            // `stackSignature` rule read. The peak |wx| its rate guard reads is
            // published nowhere, and the roll figure here is rounded to 0.1
            // degrees against a STRICT 3.0 bound, so a reader holding these two
            // keys can CHECK the roll half of the verdict against the figure
            // beside it -- not re-derive it, which means decoding the imu CSV
            // in this same archive. Absent on every row
            // written before the app could decide it. When this key landed the
            // manifest had no published schema and so no version entry; it is
            // in raw-meta.schema.json's first entry (#326).
            str("analysedRoleBasis", d.analysedRoleBasis?.published)
            // Which armed units the analysis refused -- too few frames to
            // analyse across the whole set (#209), or, from export 1.26, a
            // stream that spanned less of the set than its partner's or a
            // unit that never moved while its partner did (#242, #287) --
            // and whose link was not delivering as the set ended, with what
            // the app could see of each one's link then (#213). Written only
            // when such a unit exists, so an ordinary dual set's descriptor
            // is what it has always been.
            //
            // An object under one key, where every other sensor key here is
            // flat. The flat convention is about keeping one name from meaning
            // a number in this document and an object in session.json; this is
            // a per-role fact and a flattening of it would have to invent
            // `sensorsSilentA`, whose absence could not be told from a role
            // that was never armed. It carries the SAME words session.json
            // carries, so a reader who opens the archive and one who opens the
            // analysis get one account of one set.
            if (d.silent.isNotEmpty()) {
                fields += "\"sensorsSilent\": {" +
                    d.silent.entries.joinToString(", ") { (role, delivery) ->
                        "\"${SensorCapturePolicy.wireOf(role)}\": \"${ArmedSilencePolicy.wireOf(delivery)}\""
                    } + "}"
            }
            // The same word for the set whose single stream carries no role
            // (#224), and FLAT rather than an object because there is no role
            // to key it by -- which is what makes it fit this document's flat
            // convention where `sensorsSilent` could not. Written only when
            // that one link was silent, so an ordinary one-sensor descriptor
            // is byte-for-byte what it has always been: such a set stores no
            // declaration at all and never reaches this branch.
            str("sensorsSoleSilent", d.soleSilent?.let(ArmedSilencePolicy::wireOf))
        }
        num("startedAt_ms", record.startedAtMs)
        num("endedAt_ms", record.endedAtMs)
        // Where the prep was, on the clock ImuCsv's timestamp_ms column is
        // stamped with, so a reader who opens this archive and no other
        // document can select the rows that fall before the set began (#185).
        //
        // Epoch milliseconds and not offsets. The keys either side of these
        // are already epoch milliseconds, and an offset would need a base --
        // the only top-level instant this manifest carries is the SESSION's
        // start, which is not this set's.
        //
        // BOTH halves, though the first equals startedAt_ms on every set this
        // build records. The window is one fact, and half of it living under a
        // key that means the row's own tap instant is how a reader ends up
        // bracketing a set with two instants that were never a pair.
        //
        // Omitted together when the set stored no window, which is every set
        // recorded before this version, every set that ran no prep, and every
        // set ended while its prep was still running. The absence is not a
        // claim that the lifter was never stationary, and no zero substitutes
        // for it: a zero here would be an instant in 1970.
        //
        // What is NOT here is anything derived from the samples inside the
        // window -- no stillness score, no gravity vector, no transform. Those
        // are the analysis's, which has the whole set, can filter without phase
        // lag and can re-run when a method turns out wrong; every derived
        // quantity published here is one it could not revise.
        //
        // The work start alone is asked of [WorkStartPolicy] (#337): a set
        // that ran no prep stores no window, the app let its work begin at the
        // START SET tap, and the policy owns which instant that is -- a lower
        // bound on the work, not where lifting began. The prep start is the stored
        // window's only -- a set with no prep has no prep to have started.
        prepWindow?.let { window -> num("prepStartedAt_ms", window.startedAtMs) }
        num(
            "workStartedAt_ms",
            WorkStartPolicy.publishedAtMs(prepWindow, record.startedAtMs, record.prepS, record.workBegan),
        )
        // Parsed from the text buildZip's own loop already inflated -- not
        // re-inflated here, and shared with sampleRate_hz and
        // rollExcursion_deg below besides: decoding a whole IMU capture even
        // once more for either figure would buy nothing.
        //
        // The ANALYSED stream, selected by role rather than by "whichever IMU
        // row came first". On a one-sensor set there is no declaration and the
        // unroled entry is read, which is byte-for-byte the behaviour this
        // manifest has always had. Where the analysed role has no entry at all
        // every figure below is withheld rather than taken from the surviving
        // stream -- publishing one sensor's cadence under a key every reader
        // takes to describe the other is the wrong pair in its sharpest form.
        // Since #207 a set THIS build records reaches that state only when
        // nothing streamed; one whose armed unit alone was silent is analysed
        // from the unit that was not, so its role and its entry match. A row
        // an older build wrote can still be in it and is left there: the
        // figures that row carries were computed from no stream, and measuring
        // the survivor here would describe a capture the set was not analysed
        // from.
        val samples = imuSamples(if (declared == null) imuTextByRole[null] else imuTextByRole[analysedRole])
        // Measured from the stream this key describes, not read off the row.
        //
        // What this states is the mean rate at which the rows in that file
        // ARRIVED -- (n-1) intervals over the span of their timestamps -- and
        // not the rate the sensor sampled at. The two are equal only if nothing
        // was dropped, and a dropout cannot be seen from the stream.
        //
        // Reading it off the row published a zero for every set the segmenter
        // never analysed, because those sets store a placeholder analysis while
        // the capture runs regardless. Deriving it here costs a set the DSP did
        // measure nothing at all: the stored figure came from this same
        // arithmetic over these same samples, and the CSV round trip preserves
        // both terms exactly.
        //
        // The stored value survives only as a fallback for a stream that will
        // not parse, and only when it is itself positive. Where neither can
        // state a rate the key is omitted: this manifest expresses every other
        // unknown by omission, and a rate is a number the reader divides by.
        val measuredRate =
            samples?.let {
                VelocityEstimator.measuredSampleRateOrNull(
                    it.size,
                    (it.last().timestampMs - it.first().timestampMs) / 1000.0,
                )
            }
        // Matched on the role as well as the kind. `firstOrNull { kind ==
        // KIND_IMU }` would take the first IMU row on a dual set whatever it
        // was, which on a set whose analysed role has no row of its own is the
        // OTHER sensor's stored figure under the analysed sensor's key. Since
        // #207 that shape is a set an older build recorded, or one where
        // nothing streamed -- rarer, and still wrong to publish.
        val storedRate =
            streams.firstOrNull { it.kind == RawStreamEntity.KIND_IMU && it.role == analysedRole }?.sampleRateHz
        num("sampleRate_hz", (measuredRate ?: storedRate)?.takeIf { it > 0.0 })
        // Attitude excursion decides which analysis is even valid on this set:
        // a rail-guided machine barely rotates and integrates cleanly, while a
        // mount that tumbles leaks gravity into every sample.
        //
        // Measured over the WORKING WINDOW and on an UNWRAPPED signal since
        // #133; [RollExcursion] holds both decisions and argues them. What
        // this key states therefore changed, and the basis beside it says
        // which interval a given set's figure covers rather than leaving a
        // reader to work it out from the presence of other keys. Both are
        // withheld together where the window holds too little to measure --
        // there is no basis for a figure that was not published.
        rollExcursion(samples, prepWindow, setEnd)?.let { measured ->
            num("rollExcursion_deg", Math.round(measured.degrees * 10.0) / 10.0)
            str("rollExcursionBasis", measured.basis.published)
        }
        // One entry per capture that actually arrived, each figure measured
        // from ITS OWN stream. A role that is armed and absent has no entry
        // here and appears in sensorRolesExpected only; the roles MISSING are
        // the set difference between the two, deliberately not a third key
        // that could disagree with its own inputs.
        sensorStreamEntries(imuTextByRole, imuFileByRole, prepWindow, setEnd)?.let {
            fields += "\"sensors\": $it"
        }
        fields += "\"files\": [${files.joinToString(", ") { "\"$it\"" }}]"
        return "    {${fields.joinToString(", ")}}"
    }

    /**
     * The `sensors` array of a dual set's descriptor, or null when there is
     * none to write.
     *
     * Null on every set whose IMU streams carry no role, which is every
     * one-sensor set and every set recorded before roles existed -- so the
     * descriptor those produce is untouched.
     *
     * Each entry's `samples`, `sampleRate_hz` and `rollExcursion_deg` are
     * computed from that entry's own decoded stream. That is one extra
     * `ImuCsv.decode` per dual set and no extra INFLATE: the text is the one
     * `buildZip`'s loop already decompressed to write the CSV entry. A rate is
     * omitted where the stream cannot state one, and never written as zero,
     * the same rule the set-level key follows.
     */
    private fun sensorStreamEntries(
        imuTextByRole: Map<String?, String>,
        imuFileByRole: Map<String?, String>,
        prepWindow: PrepWindow?,
        setEnd: SetEnd,
    ): String? {
        val roled = imuTextByRole.entries.filter { it.key != null }
        if (roled.isEmpty()) return null
        val entries =
            roled.map { (role, text) ->
                val samples = imuSamples(text)
                val parts = mutableListOf("\"role\": \"$role\"", "\"file\": \"${imuFileByRole[role]}\"")
                samples?.let { s ->
                    parts += "\"samples\": ${s.size}"
                    VelocityEstimator.measuredSampleRateOrNull(
                        s.size,
                        (s.last().timestampMs - s.first().timestampMs) / 1000.0,
                    )?.takeIf { it > 0.0 }?.let { parts += "\"sampleRate_hz\": $it" }
                }
                rollExcursion(samples, prepWindow, setEnd)?.let { measured ->
                    parts += "\"rollExcursion_deg\": ${Math.round(measured.degrees * 10.0) / 10.0}"
                    parts += "\"rollExcursionBasis\": \"${measured.basis.published}\""
                }
                "{${parts.joinToString(", ")}}"
            }
        return "[${entries.joinToString(", ")}]"
    }

    /**
     * This set's IMU capture, parsed from the text [buildZip]'s own loop
     * already inflated -- never re-inflated here -- or null when there is
     * nothing readable to work from: no stream (so no text), text that will
     * not decode, or a decode with no data rows.
     *
     * The decode stays inside `runCatching`: a gzip round trip is not the
     * only way this fails. [ImuCsv.decode] parses each row and throws on a
     * malformed one, and a manifest is not worth failing an entire export
     * over.
     */
    private fun imuSamples(imuText: String?): List<ImuSample>? {
        if (imuText == null) return null
        val samples = runCatching { ImuCsv.decode(imuText) }.getOrNull() ?: return null
        return samples.ifEmpty { null }
    }

    /**
     * How far the sensor's roll swept across the WORKING part of the set, and
     * which interval that was, or null when the stream cannot say (#133).
     *
     * The arithmetic and both of its arguments are [RollExcursion]'s; the only
     * thing decided here is which two instants the window is built from --
     * [PrepWindow.workStartedAtMs] and the set's terminal cue -- and that a
     * set with no stream at all is null rather than a range over nothing.
     *
     * This used to be `max(roll) - min(roll)` over every row in the capture
     * file, which saturated at 360 because `roll_deg` is bounded, and which
     * counted the seconds before the lifter began and, on a guided set, the
     * seconds spent racking the load afterwards. Both halves were measured on
     * the archived captures; `RollExcursion` names the sessions and figures.
     */
    private fun rollExcursion(
        samples: List<ImuSample>?,
        prepWindow: PrepWindow?,
        setEnd: SetEnd,
    ): RollExcursion.Measured? = samples?.let { RollExcursion.of(it, prepWindow?.workStartedAtMs, setEnd) }
}
