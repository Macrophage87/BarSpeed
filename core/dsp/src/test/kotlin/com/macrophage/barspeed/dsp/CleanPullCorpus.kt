package com.macrophage.barspeed.dsp

import com.macrophage.barspeed.model.ExerciseDef
import com.macrophage.barspeed.model.ExerciseKind
import com.macrophage.barspeed.model.ImuSample
import com.macrophage.barspeed.model.StartPhase

/**
 * The owner's clean-pull sessions enrolled for the live counter, one row per
 * set, with the numbers [CleanPullFieldTest] pins.
 *
 * ## Adding a session
 *
 * 1. Copy each set's two IMU streams byte for byte out of the export's
 *    `setNN_<exercise>_imu-a.csv` and `-imu-b.csv` into
 *    `core/dsp/src/test/resources/live-cleanpull/<session date>/` as
 *    `setNN-imu-a.csv` and `setNN-imu-b.csv` -- nothing else from the zip:
 *    no heart rate, no `meta.json`, no `session.json`. A second session on
 *    one date takes a `-2` suffix on the directory.
 * 2. Add a [Session] below, every field read from that export's own
 *    `meta.json` except [CleanPullSet.handCount], which is the owner's word
 *    and says where it came from in the table in [CleanPullFieldTest]'s KDoc.
 *    [Session.exportVersion] is the sets' `analysisSchemaVersion`; it picks
 *    the rule the replay licence runs, and a version [CleanPullFieldTest]
 *    has no rule for fails by name. A 1.29 export from a build before
 *    df445758 (no landing rule) is not replayed by this rule; 1.29 is
 *    unreleased and was edited in place.
 * 3. A set whose export holds no stream for the armed unit's partner gets
 *    null in that unit's column. The armed unit's stream is required.
 *    A set the replay cannot reproduce is not enrolled: one whose
 *    `meta.json` has `sensorInverted` or `sensorOnStack` true, a
 *    `travelRatio` other than 1.0 or a plane other than vertical, since the
 *    fixture replays [CLEAN_PULL]'s declared geometry and from 1.29 a
 *    mount-specific set ran one unit; and a 1.27 or 1.28 set with
 *    `sensors.analysedFellBack`, where the live count crossed to the partner.
 * 4. Run `CleanPullFieldTest` with the four measured columns left at
 *    [UNMEASURED]; it fails once, naming what every unmeasured set measured.
 *    Write those in, and add the session's provenance row to that KDoc.
 *    `WIDEST_PAIR_MS` and `CLOSEST_OWN_MS` are extremes over every session,
 *    and `WIDEST_ARRIVAL_GAP_MS` too: a session can move them. Re-pin each
 *    one it moves and say so in the commit body. A set whose fused count is
 *    not its hand count is added by name to the expected list in
 *    `the fused count against the owner's hand count`, and a stream with an
 *    arrival gap over `ExplosivePullCounter.GAP_CHECK_MS` to `GAPPED_STREAMS`;
 *    `WIDEST_ARRIVAL_GAP_MS` is over the streams not listed.
 *
 * The four measured columns are what the counters did at enrolment, not the
 * truth: a set whose fused count differs from its hand count is pinned as it
 * is, and `the fused count against the owner's hand count` names it.
 */
internal object CleanPullCorpus {
    /**
     * One enrolled set. [unitA], [unitB] and [fused] are counts, null in a
     * unit's column where the export holds no stream for it; [liveReplay] is
     * the recording build's rule replayed on the armed unit.
     */
    data class CleanPullSet(
        val set: Int,
        val loadLb: Double,
        val handCount: Int,
        /** `liveReps` in the export's `meta.json`: what the app counted live on that build. */
        val liveReps: Int,
        val liveReplay: Int = UNMEASURED,
        val unitA: Int? = UNMEASURED,
        val unitB: Int? = UNMEASURED,
        val fused: Int = UNMEASURED,
    )

    /**
     * One export. [dir] is the directory under `live-cleanpull/`; [armedRole] is
     * `meta.json`'s `analysedRole`, the unit the app fed its tracker from and
     * so unit 0 of [ExplosivePullCounter]. [appVersion] is provenance;
     * [exportVersion] is the sets' `analysisSchemaVersion`.
     */
    data class Session(
        val dir: String,
        val appVersion: String,
        val exportVersion: String,
        val armedRole: String,
        val sets: List<CleanPullSet>,
    )

    /** A measured column not yet written in; see "Adding a session". */
    const val UNMEASURED = -1

    /** The lift every clean pull declared: concentric-first, up, vertical, free weight, explosive. */
    val CLEAN_PULL = ExerciseDef("clean_pull", "Clean Pull", StartPhase.CONCENTRIC, ExerciseKind.EXPLOSIVE)

    val SESSIONS = listOf(
        Session(
            dir = "2026-12-04",
            appVersion = "0.2.2",
            exportVersion = "1.27",
            armedRole = "b",
            sets = listOf(
                CleanPullSet(1, 95.0, handCount = 3, liveReps = 0, liveReplay = 0, unitA = 3, unitB = 3, fused = 3),
                CleanPullSet(2, 115.0, handCount = 3, liveReps = 0, liveReplay = 0, unitA = 3, unitB = 3, fused = 3),
                CleanPullSet(3, 135.0, handCount = 3, liveReps = 0, liveReplay = 0, unitA = 3, unitB = 2, fused = 3),
                CleanPullSet(4, 155.0, handCount = 3, liveReps = 0, liveReplay = 0, unitA = 2, unitB = 3, fused = 3),
                CleanPullSet(5, 155.0, handCount = 3, liveReps = 0, liveReplay = 0, unitA = 1, unitB = 3, fused = 3),
            ),
        ),
        Session(
            dir = "2026-12-06",
            appVersion = "0.2.3",
            exportVersion = "1.28",
            armedRole = "b",
            sets = listOf(
                CleanPullSet(1, 95.0, handCount = 3, liveReps = 3, liveReplay = 3, unitA = 3, unitB = 3, fused = 3),
                CleanPullSet(2, 115.0, handCount = 3, liveReps = 5, liveReplay = 5, unitA = 3, unitB = 3, fused = 3),
                CleanPullSet(3, 155.0, handCount = 3, liveReps = 4, liveReplay = 4, unitA = 3, unitB = 3, fused = 3),
                CleanPullSet(4, 155.0, handCount = 3, liveReps = 4, liveReplay = 4, unitA = 3, unitB = 3, fused = 3),
                CleanPullSet(5, 155.0, handCount = 3, liveReps = 4, liveReplay = 4, unitA = 3, unitB = 3, fused = 3),
            ),
        ),
    )

    private fun path(session: Session, set: Int, role: String) =
        "/live-cleanpull/${session.dir}/set%02d-imu-$role.csv".format(set)

    /** Unit [role]'s stream of [set]; fails naming the file where it is missing. */
    fun stream(session: Session, set: Int, role: String): List<ImuSample> = streamOrNull(session, set, role)
        ?: error("${session.dir} set $set: no stream at ${path(session, set, role)}")

    /** Unit [role]'s stream of [set], or null where no such file is on the classpath. */
    fun streamOrNull(session: Session, set: Int, role: String): List<ImuSample>? = CleanPullCorpus::class.java
        .getResourceAsStream(path(session, set, role))
        ?.use { ImuCsv.decode(it.readBytes().decodeToString()) }

    /** The other role on a two-unit bar. */
    fun partnerOf(role: String): String = if (role == "a") "b" else "a"

    /** Whether the row says the export holds a stream for [role]: false only where its column is null. */
    fun hasStream(set: CleanPullSet, role: String): Boolean = (if (role == "a") set.unitA else set.unitB) != null

    /**
     * Both units' frames of [set] in arrival order, each tagged 0 for the
     * armed unit and 1 for its partner -- the order the two collectors hand
     * them to `RecordViewModel`, as near as the stamps say. Ties keep the armed
     * unit first; nothing records which arrived first within one millisecond.
     * [partnerLagMs] is added to every partner stamp, for the lag tolerance.
     */
    fun interleaved(session: Session, set: CleanPullSet, partnerLagMs: Long = 0L): List<Pair<Int, ImuSample>> {
        val armed = stream(session, set.set, session.armedRole).map { 0 to it }
        val partnerRole = partnerOf(session.armedRole)
        val partner = if (hasStream(set, partnerRole)) {
            stream(session, set.set, partnerRole).map { 1 to it.copy(timestampMs = it.timestampMs + partnerLagMs) }
        } else {
            emptyList()
        }
        return (armed + partner).sortedWith(compareBy({ it.second.timestampMs }, { it.first }))
    }
}
