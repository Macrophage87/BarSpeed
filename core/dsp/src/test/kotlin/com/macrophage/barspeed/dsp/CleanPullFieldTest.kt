package com.macrophage.barspeed.dsp

import com.macrophage.barspeed.dsp.CleanPullCorpus.CleanPullSet
import com.macrophage.barspeed.dsp.CleanPullCorpus.Session
import com.macrophage.barspeed.model.ImuSample
import com.macrophage.barspeed.model.RepCounter
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The owner's clean pulls, replayed through the live counters on each unit
 * alone and on both.
 *
 * ## Provenance
 *
 * | session dir | export epoch | app | analysisSchemaVersion | sets |
 * |---|---|---|---|---|
 * | `2026-12-04` | 2026-12-04T17:25:15.209Z | 0.2.2 | 1.27 | 1-5 |
 * | `2026-12-06` | 2026-12-06T12:13:34.560Z | 0.2.3 | 1.28 | 1-5 |
 *
 * The archive behind each row, by sha256: `2026-12-04`,
 * `22cf853e699d9395c9dbb90c674c3f731e8f545a65e05191c4a20928b201775d`;
 * `2026-12-06`, `c5ae85d98931b2d0d3ea422a6714d624d0dc3855fd90df565d0021359e31c56d`.
 *
 * **2026-12-04.** Sensor WitMotion WT901BLECL, two units armed, roles `b`
 * and `a`, `analysedRole: "b"`. Enrolled with the owner's consent on
 * 2026-12-06 ("I'll be doing a lot of clean pulls so we can keep testing").
 * Committed per set under `live-cleanpull/2026-12-04/`: byte copies of
 * `setNN_clean_pull_imu-a.csv` as `setNN-imu-a.csv` and `-imu-b.csv` as
 * `setNN-imu-b.csv`. Nothing else from the archive is committed; it holds no
 * cue track, rep marks or prep rows for these sets. Every field below is
 * copied from its `meta.json`:
 *
 * | set | load kg (lb) | plannedReps | reps stored | repsSource | liveReps | samples b / a | other |
 * |---|---|---|---|---|---|---|---|
 * | 1 | 43.091275150953365 (95) | 3 | 0 | `sensor` | 0 | 2264 / 2260 | `warmup` |
 * | 2 | 52.163122551154075 (115) | 3 | 0 | `sensor` | 0 | 1708 / 1708 | `warmup` |
 * | 3 | 61.234969951354785 (135) | 3 | 0 | `sensor` | 0 | 1676 / 1672 | |
 * | 4 | 70.3068173515555 (155) | 3 | 0 | `sensor` | 0 | 2228 / 2224 | |
 * | 5 | 70.3068173515555 (155) | 3 | 0 | `sensor` | 0 | 1308 / 372 | `sensorsSilent: {"a": "notLinked"}` |
 *
 * Common to all five: `exercise: "clean_pull"`, `startsWith: "concentric"`,
 * `concentric: "up"` (`declared`), `plane: "vertical"`, `sensorOnStack` and
 * `sensorInverted` false, `travelRatio` 1.0, `kind: "explosive"`,
 * `bodyweight` false, `rpe` 1, no `tempoPrescribed` key.
 *
 * **The hand count is the owner's word, not the file**: three reps on every
 * set, relayed on 2026-12-06. The file cannot say it -- the live count was 0
 * and `reps` was stored as 0 on every set. Set 5's role-`a` stream ends
 * 3.7 s after `startedAt_ms`, in a set of 13.2 s (`startedAt_ms` to
 * `endedAt_ms`), and `sensorsSilent` records `a` as `notLinked`: no usable
 * link as the set ended.
 *
 * **2026-12-06.** Same sensor model, two units armed, roles `b` and `a`,
 * `analysedRole: "b"`, no `sensors.analysedFellBack`. Committed under
 * `live-cleanpull/2026-12-06/` the same way: byte copies of the ten
 * `setNN_clean_pull_imu-{a,b}.csv`, sets 1-5, nothing else from the
 * archive. Every field below is copied from its `meta.json`:
 *
 * | set | load kg (lb) | plannedReps | reps stored | repsSource | liveReps | samples b / a | other |
 * |---|---|---|---|---|---|---|---|
 * | 1 | 43.091275150953365 (95) | 3 | 3 | `sensor` | 3 | 2756 / 2752 | `warmup` |
 * | 2 | 52.163122551154075 (115) | 3 | 5 | `sensor` | 5 | 2644 / 2644 | `warmup` |
 * | 3 | 70.3068173515555 (155) | 3 | 4 | `sensor` | 4 | 1856 / 1856 | |
 * | 4 | 70.3068173515555 (155) | 3 | 4 | `sensor` | 4 | 1536 / 1540 | |
 * | 5 | 70.3068173515555 (155) | 3 | 4 | `sensor` | 4 | 2688 / 2692 | |
 *
 * Common to all five as on 2026-12-04, `workingReps` 3 on each. The owner
 * reported the live count "sometimes counts bounces on the mat, leading to
 * absurd numbers". **The hand count is the owner's word**: "3 each",
 * relayed on 2026-12-06 -- three on every set, which `plannedReps` and
 * `workingReps` also hold, where `liveReps` and `reps` hold 3, 5, 4, 4
 * and 4.
 *
 * ## What is pinned
 *
 * Per set, [CleanPullCorpus]'s columns: the recording build's rule on the
 * armed unit (the replay licence: it must reproduce `liveReps`; v0.2.2's
 * full-cycle rule on 2026-12-04, v0.2.3's drive-impulse counter without the
 * landing rule on 2026-12-06), [DriveImpulseCounter] on each
 * unit alone, and [ExplosivePullCounter] -- what the app builds for a
 * sensor-counted explosive pull -- on both. On 2026-12-04 role `b` alone
 * read 3, 3, 2, 3, 3 and role `a` alone 3, 3, 3, 2, 1; both read 3 on every
 * set. On 2026-12-06 both units alone read 3 on every set and both read 3,
 * with [DriveImpulseCounter]'s landing rule; `the landing rule` pins what
 * each read without it.
 */
class CleanPullFieldTest {
    private val direction = CleanPullCorpus.CLEAN_PULL.liftDirection()

    private fun each(check: (Session, CleanPullSet) -> Unit) =
        CleanPullCorpus.SESSIONS.forEach { session -> session.sets.forEach { check(session, it) } }

    private fun label(session: Session, set: CleanPullSet) = "${session.dir} set ${set.set}"

    /** The calls [counter] makes over one unit's stream, through the app's own tracker. */
    private fun calls(counter: LiveRepCounter, session: Session, set: Int, role: String): List<RepCall.Speak> {
        val tracker = StreamingSetTracker.forLift(direction)
        return CleanPullCorpus.stream(session, set, role)
            .mapNotNull { counter.feed(tracker.feed(it), it.timestampMs) as? RepCall.Speak }
    }

    /** What the app builds for a sensor-counted clean pull, fed both units in arrival order. */
    private fun fused(
        session: Session,
        set: CleanPullSet,
        windowMs: Long? = null,
        partnerLagMs: Long = 0L,
        counts: Boolean = true,
    ): ExplosivePullCounter {
        val counter = if (windowMs == null) {
            LiveRepCounters.bothUnits(RepCounter.SENSOR, direction, massKg = null)
                ?: error("a sensor-counted clean pull must count from both units")
        } else {
            ExplosivePullCounter(direction, massKg = null, windowMs = windowMs)
        }
        CleanPullCorpus.interleaved(session, set, partnerLagMs).forEach { (unit, sample) ->
            counter.feed(unit, sample, counts)
        }
        return counter
    }

    /**
     * The count the recording build made live on the armed unit, by
     * [Session.exportVersion]: 1.27 (v0.2.2) the full-cycle rule with its FALL
     * rejection, 1.28 (v0.2.3) the drive-impulse counter on the armed unit
     * alone, 1.29 both units. Each is built from its parts rather than through
     * `LiveCounterPolicy`, so a change to which counter production selects does
     * not move it; a change to the counters, `DspConfig`'s defaults or
     * `StreamingSetTracker` does, and the licence reds if that moves a count
     * off `liveReps`.
     */
    private fun liveReplay(session: Session, set: CleanPullSet): Int = when (session.exportVersion) {
        "1.27" -> calls(
            CycleRepCounter(direction.copy(explosivePull = false), CycleRule(DspConfig(), fallRejects = true)),
            session,
            set.set,
            session.armedRole,
        ).size
        "1.28" -> calls(DriveImpulseCounter(direction, NO_LANDING_RULE), session, set.set, session.armedRole).size
        "1.29" -> fused(session, set).called
        else -> error("${session.dir}: no replay rule for analysisSchemaVersion ${session.exportVersion}")
    }

    private fun alone(session: Session, set: CleanPullSet, role: String): Int? {
        if (!CleanPullCorpus.hasStream(set, role)) return null
        return calls(DriveImpulseCounter(direction), session, set.set, role).size
    }

    /**
     * Every enrolled set has its measured columns written in, and its files
     * are the files the row says: the armed unit's always, the partner's
     * exactly where its column is not null. Every unmeasured set is named in
     * one failure.
     */
    @Test
    fun `every enrolled set has its streams and its counts written in`() {
        val unmeasured = mutableListOf<String>()
        each { session, set ->
            val armed = session.armedRole
            assertTrue(CleanPullCorpus.hasStream(set, armed), "${label(session, set)}: the armed unit's column is null")
            CleanPullCorpus.stream(session, set.set, armed)
            val partner = CleanPullCorpus.partnerOf(armed)
            assertEquals(
                CleanPullCorpus.hasStream(set, partner),
                CleanPullCorpus.streamOrNull(session, set.set, partner) != null,
                "${label(session, set)}: role $partner's file against its column (null means no stream)",
            )
            val measured = listOf(set.liveReplay, set.unitA, set.unitB, set.fused)
            if (CleanPullCorpus.UNMEASURED in measured) {
                unmeasured += "${label(session, set)}: write in liveReplay=${liveReplay(session, set)}, " +
                    "unitA=${alone(session, set, "a")}, unitB=${alone(session, set, "b")}, " +
                    "fused=${fused(session, set).called}"
            }
        }
        assertEquals(emptyList(), unmeasured, "sets with a measured column left UNMEASURED")
    }

    /**
     * The replay licence: the rule the recording build ran, replayed on the
     * armed unit, calls the exported `liveReps` on every set. Without it the
     * counts below are a model of the live path rather than a replay of it.
     */
    @Test
    fun `replaying the armed unit under the recording build's rule reproduces liveReps`() {
        each { session, set ->
            assertEquals(set.liveReps, set.liveReplay, "${label(session, set)}: the table's own liveReplay")
            assertEquals(set.liveReplay, liveReplay(session, set), label(session, set))
        }
    }

    /** [DriveImpulseCounter] on each unit alone -- v0.2.3's counter, which counted the armed unit only. */
    @Test
    fun `each unit alone`() {
        each { session, set ->
            assertEquals(set.unitA, alone(session, set, "a"), "${label(session, set)}: role a alone")
            assertEquals(set.unitB, alone(session, set, "b"), "${label(session, set)}: role b alone")
        }
    }

    /** What the app counts on a clean pull now: both units, each pull once. */
    @Test
    fun `both units`() {
        each { session, set ->
            val counter = fused(session, set)
            assertEquals(set.fused, counter.called, "${label(session, set)}: fused")
            val partner = CleanPullCorpus.partnerOf(session.armedRole)
            assertEquals(
                listOf(alone(session, set, session.armedRole), alone(session, set, partner) ?: 0),
                counter.calledByUnit,
                "${label(session, set)}: each unit's own calls inside the fused counter",
            )
        }
    }

    /**
     * The voice gate: fed with `counts` false, as `RecordViewModel` feeds it on
     * a set whose sensor voice does not run, nothing is counted and the meter
     * makes no figure.
     */
    @Test
    fun `fed with counts false nothing is counted`() {
        val session = CleanPullCorpus.SESSIONS.single { it.dir == "2026-12-04" }
        val counter = fused(session, session.sets.first(), counts = false)
        assertEquals(0, counter.called, "called")
        assertEquals(listOf(0, 0), counter.calledByUnit, "each unit's calls")
        assertEquals(emptyList(), counter.meter.figures, "the meter's figures")
    }

    /**
     * Compares the table's own columns and runs no counter; the stream-level
     * pin is `each unit alone`. On 2026-12-04 neither unit's column matched
     * the hand count on every set: role b counted 2 of set 3's three, and role
     * a 2 of set 4's and 1 of set 5's, whose stream ended 3.7 s into the set.
     */
    @Test
    fun `neither unit alone matches the owner's hand count on every set`() {
        val sets = CleanPullCorpus.SESSIONS.flatMap { it.sets }
        assertEquals(
            listOf(false, false),
            listOf(sets.all { it.unitA == it.handCount }, sets.all { it.unitB == it.handCount }),
            "whether role a, then role b, alone matched on every set",
        )
    }

    /**
     * Which enrolled sets the fused count gets wrong by the owner's hand count:
     * none on 2026-12-04 or 2026-12-06, the two captures the landing rule was
     * fitted on, so neither is held-out evidence for it. A later session that
     * adds one is listed here by name rather than hidden in a band.
     */
    @Test
    fun `the fused count against the owner's hand count`() {
        val wrong = CleanPullCorpus.SESSIONS.flatMap { session ->
            session.sets.filter { it.fused != it.handCount }.map { label(session, it) }
        }
        assertEquals(emptyList(), wrong, "sets whose fused count is not the hand count")
    }

    /**
     * The landing rule ([DspConfig.landingWindowS]). On 2026-12-06 the bar
     * was let go after a pull, fell and landed on the mat, and the landing's
     * spike read as a drive: without the rule role a alone read 4, 3, 4, 5, 5,
     * role b alone 3, 5, 4, 4, 4 -- v0.2.3's live count -- and both 4, 5, 4,
     * 5, 5. With it every one is 3, the corpus columns. On 2026-12-04 it
     * moves no count.
     */
    @Test
    fun `the landing rule removes the bar landing on the mat and nothing else here`() {
        fun without(session: Session) = listOf(
            session.sets.map { calls(DriveImpulseCounter(direction, NO_LANDING_RULE), session, it.set, "a").size },
            session.sets.map { calls(DriveImpulseCounter(direction, NO_LANDING_RULE), session, it.set, "b").size },
            session.sets.map { set ->
                val counter = ExplosivePullCounter(direction, massKg = null, config = NO_LANDING_RULE)
                CleanPullCorpus.interleaved(session, set).forEach { (u, sample) -> counter.feed(u, sample) }
                counter.called
            },
        )
        fun columns(session: Session) =
            listOf(session.sets.map { it.unitA }, session.sets.map { it.unitB }, session.sets.map { it.fused })
        val bounced = CleanPullCorpus.SESSIONS.single { it.dir == "2026-12-06" }
        assertEquals(
            listOf(listOf(4, 3, 4, 5, 5), listOf(3, 5, 4, 4, 4), listOf(4, 5, 4, 5, 5)),
            without(bounced),
            "2026-12-06 without the rule: role a, role b, both",
        )
        assertEquals(List(3) { List(5) { 3 } }, columns(bounced), "2026-12-06 with it")
        val still = CleanPullCorpus.SESSIONS.single { it.dir == "2026-12-04" }
        assertEquals(columns(still), without(still), "2026-12-04 with and without it")
    }

    /**
     * Pulls closer together than either capture holds, made by splicing: each
     * pull of a set, from `lead` ms before the earliest drive start of either
     * unit's call on it to [SPLICE_AFTER_CALL_MS] after the call, joined end
     * to end with the stamps closed up, so each pull keeps its own float.
     * With no landing rule every spliced set counts its pulls but 2026-12-04
     * set 3 at the shortest lead, which reads 2 of 3. With it most lose pulls,
     * because the top of a pull reads as free fall and the next drive starts
     * inside [DspConfig.landingWindowS] of it. Synthetic: no lifter pulled at
     * these spacings. The splice removes the bar's descent, so a pull's float
     * ends only 50 to 500 ms plus what is left of [SPLICE_AFTER_CALL_MS]
     * before the next drive. A real touch-and-go pull cannot be lowered that
     * fast, so these spacings bound the rule's loss from above at a given
     * call spacing.
     */
    @Test
    fun `pulls spliced closer together are lost to the landing rule`() {
        for ((leadMs, pin) in SPLICED) {
            val (spacing, counts) = pin
            val spliced = CleanPullCorpus.SESSIONS.flatMap { session ->
                session.sets.map { spliced(session, it, leadMs) }
            }
            val gaps = spliced.flatMap { (_, callsMs) -> callsMs.zipWithNext { a, b -> b - a } }
            assertEquals(spacing, gaps.min()..gaps.max(), "lead $leadMs: call spacing, ms")
            fun counted(config: DspConfig) = spliced.map { (frames, _) ->
                val counter = ExplosivePullCounter(direction, massKg = null, config = config)
                frames.forEach { (u, sample) -> counter.feed(u, sample) }
                counter.called
            }
            assertEquals(spliced.map { it.second.size }, counts.first, "lead $leadMs: pulls spliced")
            assertEquals(counts.second, counted(NO_LANDING_RULE), "lead $leadMs: no landing rule")
            assertEquals(counts.third, counted(DspConfig()), "lead $leadMs: the landing rule")
        }
    }

    /** One unit's calls under [DspConfig]'s defaults: (call stamp, stamp of the frame its drive started on). */
    private fun callsWithDrive(stream: List<ImuSample>): List<Pair<Long, Long>> {
        val tracker = StreamingSetTracker.forLift(direction)
        val counter = DriveImpulseCounter(direction)
        val elapsed = mutableListOf<Double>()
        return stream.mapNotNull { sample ->
            val live = tracker.feed(sample)
            elapsed += live.elapsedS
            val call = counter.feed(live, sample.timestampMs) as? RepCall.Speak ?: return@mapNotNull null
            val startS = checkNotNull(call.drive).startS
            sample.timestampMs to stream[elapsed.indexOfFirst { it >= startS }].timestampMs
        }
    }

    /** [set]'s pulls spliced as `pulls spliced closer together` says, and each pull's call stamp in the splice. */
    private fun spliced(
        session: Session,
        set: CleanPullSet,
        leadMs: Long,
    ): Pair<List<Pair<Int, ImuSample>>, List<Long>> {
        val frames = CleanPullCorpus.interleaved(session, set)
        val calls = frames.groupBy({ it.first }, { it.second }).values
            .flatMap(::callsWithDrive)
            .sortedBy { it.first }
        val pulls = mutableListOf<Pair<Long, Long>>()
        for ((callMs, driveMs) in calls) {
            val last = pulls.lastOrNull()
            if (last != null && callMs - last.first <= WIDEST_PAIR_MS) {
                pulls[pulls.lastIndex] = last.first to minOf(last.second, driveMs)
            } else {
                pulls += callMs to driveMs
            }
        }
        val start = frames.first().second.timestampMs
        val cuts = listOf(start to pulls.first().second - leadMs) +
            pulls.map { (callMs, driveMs) -> driveMs - leadMs to callMs + SPLICE_AFTER_CALL_MS }
        val out = mutableListOf<Pair<Int, ImuSample>>()
        val callsMs = mutableListOf<Long>()
        var cursor = start
        cuts.forEachIndexed { i, (fromMs, toMs) ->
            frames.filter { it.second.timestampMs in fromMs until toMs }
                .forEach { (u, x) -> out += u to x.copy(timestampMs = cursor + x.timestampMs - fromMs) }
            if (i > 0) callsMs += cursor + pulls[i - 1].first - fromMs
            cursor += toMs - fromMs
        }
        return out to callsMs
    }

    /**
     * The window, measured. Over every enrolled session, on one pull the two
     * units' calls were at most [WIDEST_PAIR_MS] apart, and two calls of one
     * unit at least [CLOSEST_OWN_MS] (2026-12-06, with the landing rule);
     * [ExplosivePullCounter.COINCIDENCE_MS] sits between.
     * Read off the units alone: each of role a's calls against role b's
     * nearest call, where that is within 1 s.
     */
    @Test
    fun `the coincidence window sits between the pair gap and the rep spacing`() {
        val pairs = mutableListOf<Long>()
        val own = mutableListOf<Long>()
        each { session, set -> spacing(session, set, pairs, own) }
        assertEquals(WIDEST_PAIR_MS, pairs.max(), "widest gap between the units' calls on one pull")
        assertEquals(CLOSEST_OWN_MS, own.min(), "closest two calls of one unit")
        assertTrue(WIDEST_PAIR_MS < ExplosivePullCounter.COINCIDENCE_MS)
        assertTrue(ExplosivePullCounter.COINCIDENCE_MS < CLOSEST_OWN_MS)
    }

    /**
     * Adds [set]'s pair gaps and one-unit call spacings, reading only the
     * roles the row says have a stream; pairs only where both do.
     */
    private fun spacing(session: Session, set: CleanPullSet, pairs: MutableList<Long>, own: MutableList<Long>) {
        fun stamps(role: String) = if (CleanPullCorpus.hasStream(set, role)) {
            calls(DriveImpulseCounter(direction), session, set.set, role).map { it.atTimestampMs }
        } else {
            null
        }
        val a = stamps("a")
        val b = stamps("b")
        listOfNotNull(a, b).forEach { unit -> own += unit.zipWithNext { x, y -> y - x } }
        if (a != null && b != null) {
            a.forEach { t -> b.minOfOrNull { abs(it - t) }?.takeIf { it < 1_000L }?.let(pairs::add) }
        }
    }

    /**
     * A row whose partner column is null runs on the armed unit alone: built
     * here over 2026-12-04 set 5's role-b stream, which is committed, with
     * role a declared absent. Not enrolled; it checks the null-partner path.
     */
    @Test
    fun `a row with no partner stream runs on the armed unit alone`() {
        val enrolled = CleanPullCorpus.SESSIONS.single { it.dir == "2026-12-04" }
        val row = enrolled.sets.single { it.set == 5 }.copy(unitA = null)
        val session = enrolled.copy(sets = listOf(row))
        assertEquals(0, liveReplay(session, row), "the licence")
        assertEquals(null, alone(session, row, "a"), "role a")
        assertEquals(3, alone(session, row, "b"), "role b")
        val counter = fused(session, row)
        assertEquals(3, counter.called, "fused")
        assertEquals(listOf(3, 0), counter.calledByUnit, "each unit's calls")
        val pairs = mutableListOf<Long>()
        val own = mutableListOf<Long>()
        spacing(session, row, pairs, own)
        assertEquals(emptyList(), pairs, "no pair gaps without a partner")
        assertEquals(2, own.size, "role b's two spacings")
    }

    /**
     * Which enrolled streams hold an arrival gap the counter weighs as late
     * or lost frames, [GAPPED_STREAMS] by name; over every other stream the
     * widest gap between consecutive frames is [WIDEST_ARRIVAL_GAP_MS],
     * under [ExplosivePullCounter.GAP_CHECK_MS]. A session with a real
     * dropout is enrolled by adding its streams to the list.
     */
    @Test
    fun `the gap check sits above every enrolled stream's arrival gaps but the listed ones`() {
        val gapped = mutableListOf<String>()
        var widest = 0L
        each { session, set ->
            listOf("a", "b").filter { CleanPullCorpus.hasStream(set, it) }.forEach { role ->
                val stamps = CleanPullCorpus.stream(session, set.set, role).map { it.timestampMs }
                val gap = stamps.zipWithNext { x, y -> y - x }.max()
                if (gap > ExplosivePullCounter.GAP_CHECK_MS) {
                    gapped += "${label(session, set)} role $role"
                } else {
                    widest = maxOf(widest, gap)
                }
            }
        }
        assertEquals(GAPPED_STREAMS, gapped, "streams with an arrival gap over GAP_CHECK_MS")
        assertEquals(WIDEST_ARRIVAL_GAP_MS, widest, "widest arrival gap inside one unlisted stream")
        assertTrue(
            WIDEST_ARRIVAL_GAP_MS <= ExplosivePullCounter.GAP_CHECK_MS,
            "an unlisted stream's gap is over GAP_CHECK_MS",
        )
    }

    /**
     * The gate is what turns two units' calls into one count: with no window
     * every paired pull counts twice, and a window narrower than the units'
     * gap counts some twice.
     */
    @Test
    fun `without the window a pull both units saw counts twice`() {
        val session = CleanPullCorpus.SESSIONS.single { it.dir == "2026-12-04" }
        assertEquals(listOf(6, 6, 5, 5, 4), session.sets.map { fused(session, it, windowMs = 0L).called }, "0 ms")
        assertEquals(listOf(4, 3, 4, 3, 3), session.sets.map { fused(session, it, windowMs = 30L).called }, "30 ms")
    }

    /**
     * The lag the gate tolerates: every partner frame stamped later by a fixed
     * lag, as a link that delivers one unit behind the other would. Measured
     * through the app's own construction.
     */
    @Test
    fun `the count holds against lag between the units, until the lag passes the window`() {
        val session = CleanPullCorpus.SESSIONS.single { it.dir == "2026-12-04" }
        fun at(lagMs: Long) = session.sets.map { fused(session, it, partnerLagMs = lagMs).called }
        listOf(300L, 700L, 900L, 959L).forEach { assertEquals(listOf(3, 3, 3, 3, 3), at(it), "partner $it ms late") }
        assertEquals(listOf(4, 3, 3, 3, 3), at(960L), "partner 960 ms late")
        assertEquals(LAG_COUNTS_TWICE, at(LAG_PAST_WINDOW_MS), "partner $LAG_PAST_WINDOW_MS ms late")
        listOf(-300L, -700L, -947L).forEach { assertEquals(listOf(3, 3, 3, 3, 3), at(it), "armed ${-it} ms late") }
        assertEquals(listOf(3, 3, 4, 3, 3), at(-948L), "armed 948 ms late")
        assertEquals(LAG_COUNTS_TWICE, at(-LAG_PAST_WINDOW_MS), "armed $LAG_PAST_WINDOW_MS ms late")
    }

    /**
     * Each unit's run attaches to its own call, so the figures do not move
     * with the lag between the units: on both captures, every rep's velocity
     * and unit count at these lags, both signs, equal those with none.
     */
    @Test
    fun `the peak figures hold against lag between the units`() {
        fun figures(lagMs: Long) = CleanPullCorpus.SESSIONS.flatMap { session ->
            session.sets.map { set ->
                fused(session, set, partnerLagMs = lagMs).meter.figures.map { figure ->
                    figure?.let { Math.round(it.velocityMps * 1000) to it.units }
                }
            }
        }
        val still = figures(0L)
        listOf(-700L, -300L, 200L, 300L, 700L, 900L).forEach { assertEquals(still, figures(it), "lag $it ms") }
    }

    /** Every frame of [units] stamped in [fromMs, fromMs + lenMs] arrives at its end, none lost. */
    private fun delayed(
        frames: List<Pair<Int, ImuSample>>,
        units: Set<Int>,
        fromMs: Long,
        lenMs: Long,
    ): List<Pair<Int, ImuSample>> = frames.map { (u, x) ->
        if (u in units && x.timestampMs in fromMs..fromMs + lenMs) u to x.copy(timestampMs = fromMs + lenMs) else u to x
    }.sortedBy { it.second.timestampMs }

    private fun noGapCheck() = ExplosivePullCounter(direction, massKg = null, gapCheckMs = Long.MAX_VALUE)

    private fun counted(counter: ExplosivePullCounter, frames: List<Pair<Int, ImuSample>>): Int {
        frames.forEach { (u, sample) -> counter.feed(u, sample) }
        return counter.called
    }

    /**
     * Frames held back and delivered together, none lost, are judged late
     * and counted as if no gap had been weighed: held back 350, 500 or
     * 1000 ms on both units or on one, from 0.5 s into the set every
     * 0.25 s, on every enrolled set, every placement counts what the counter
     * with no gap check counts. So do the sets with every frame held to a
     * 400 ms or 600 ms boundary, which 300b4cb6's restart counted 0 on.
     */
    @Test
    fun `frames that arrive late are counted as if no gap were weighed`() {
        var placements = 0
        val differ = mutableListOf<String>()
        each { session, set ->
            val frames = CleanPullCorpus.interleaved(session, set)
            val start = frames.first().second.timestampMs
            val span = frames.last().second.timestampMs - start
            for (lenMs in listOf(350L, 500L, 1_000L)) {
                for (units in listOf(setOf(0, 1), setOf(0), setOf(1))) {
                    var fromMs = 500L
                    while (fromMs + lenMs < span) {
                        val moved = delayed(frames, units, start + fromMs, lenMs)
                        val checked = counted(LiveRepCounters.bothUnits(RepCounter.SENSOR, direction, null)!!, moved)
                        val unchecked = counted(noGapCheck(), moved)
                        placements++
                        if (checked != unchecked) {
                            differ += "${label(session, set)} $units $fromMs+$lenMs: $checked, $unchecked"
                        }
                        fromMs += 250L
                    }
                }
            }
        }
        assertEquals(DELAY_PLACEMENTS, placements, "placements tried")
        assertEquals(emptyList(), differ, "placements the gap check counted differently")
        for (stepMs in listOf(400L, 600L)) {
            val counts = CleanPullCorpus.SESSIONS.associate { session ->
                session.dir to session.sets.map { set ->
                    val held = CleanPullCorpus.interleaved(session, set)
                        .map { (u, x) -> u to x.copy(timestampMs = (x.timestampMs + stepMs - 1) / stepMs * stepMs) }
                        .sortedBy { it.second.timestampMs }
                    counted(LiveRepCounters.bothUnits(RepCounter.SENSOR, direction, null)!!, held) to
                        counted(noGapCheck(), held)
                }
            }
            assertEquals(
                counts.mapValues { (_, v) -> v.map { it.second } },
                counts.mapValues { (_, v) -> v.map { it.first } },
                "every frame held to $stepMs ms",
            )
            assertEquals(HELD_TO_BOUNDARY, counts.mapValues { (_, v) -> v.map { it.first } }, "held to $stepMs ms")
        }
    }

    /**
     * Frames lost from one unit: every cut of 0.5, 1.5 or 3 s from either
     * unit, from 0.5 s in every 0.5 s, on every enrolled set. [CUT_COUNTS]
     * holds per session the cuts tried and how many count more and fewer
     * than the uncut set, then the same with no gap check.
     */
    @Test
    fun `a unit's stream cut and resumed`() {
        val measured = CleanPullCorpus.SESSIONS.associate { session -> session.dir to IntArray(5) }
        each { session, set ->
            val tally = measured.getValue(session.dir)
            val frames = CleanPullCorpus.interleaved(session, set)
            for (unit in (0..1).filter { u -> frames.any { it.first == u } }) {
                val t0 = frames.first { it.first == unit }.second.timestampMs
                val span = frames.last { it.first == unit }.second.timestampMs - t0
                for (lenMs in listOf(500L, 1_500L, 3_000L)) {
                    var fromMs = 500L
                    while (fromMs + lenMs < span) {
                        val cut = (t0 + fromMs) until (t0 + fromMs + lenMs)
                        val kept = frames.filterNot { it.first == unit && it.second.timestampMs in cut }
                        val checked = counted(LiveRepCounters.bothUnits(RepCounter.SENSOR, direction, null)!!, kept)
                        val unchecked = counted(noGapCheck(), kept)
                        tally[0]++
                        if (checked > set.fused) tally[1]++
                        if (checked < set.fused) tally[2]++
                        if (unchecked > set.fused) tally[3]++
                        if (unchecked < set.fused) tally[4]++
                        fromMs += 500L
                    }
                }
            }
        }
        assertEquals(
            CUT_COUNTS,
            measured.mapValues { it.value.toList() },
            "per session: cuts, more, fewer; more, fewer with no gap check",
        )
    }

    /**
     * What the voice says after a rep call is the meter's figure for that rep
     * at the call. On every rep both units called, on both captures, it is
     * the figure the set records at 0, 20 and 50 ms of lag between the units;
     * at 100 ms it is not on the four [SPOKEN_UNEQUAL] names, all on
     * 2026-12-06.
     * At every lag tried up to 700 ms either way the spoken figure is inside
     * the range of the units' own figures for that rep, the recorded mean
     * plus and minus its spread, except the three [SPOKEN_OUTSIDE] names: at
     * 700 ms the late unit's run of an earlier movement ends within
     * [ExplosivePeakMeter.PAIR_RUN_MS] of the counting unit's, and is
     * averaged in.
     */
    @Test
    fun `the spoken power is the recorded figure, or within the units' own`() {
        val outside = mutableListOf<String>()
        val unequal = mutableListOf<String>()
        var twoUnit = 0
        for (lagMs in listOf(0L, 20L, -20L, 50L, -50L, 100L, -100L, 200L, -200L, 300L, -300L, 700L, -700L)) {
            each { session, set ->
                val counter = ExplosivePullCounter(direction, massKg = SPOKEN_MASS_KG)
                val spoken = mutableListOf<ExplosivePeak?>()
                CleanPullCorpus.interleaved(session, set, partnerLagMs = lagMs).forEach { (u, sample) ->
                    if (counter.feed(u, sample).call is RepCall.Speak) spoken += counter.meter.figures.lastOrNull()
                }
                counter.meter.figures.forEachIndexed { i, recorded ->
                    if (recorded?.units != 2) return@forEachIndexed
                    val said = spoken[i]?.powerW
                    val mean = checkNotNull(recorded.powerW)
                    val spread = mean * checkNotNull(recorded.powerSpreadPct) / 100.0
                    val where = "lag $lagMs ${label(session, set)} rep ${i + 1}: " +
                        "said ${said?.roundToLong()}, recorded ${mean.roundToLong()}"
                    if (abs(lagMs) <= 100L) {
                        twoUnit++
                        if (said == null || abs(said - mean) > 0.5) unequal += where
                    }
                    if (said != null && (said < mean - spread - 0.5 || said > mean + spread + 0.5)) outside += where
                }
            }
        }
        assertEquals(SPOKEN_TWO_UNIT_REPS, twoUnit, "two-unit reps within 100 ms of lag")
        assertEquals(SPOKEN_UNEQUAL, unequal, "spoken power not the recorded figure, within 100 ms of lag")
        assertEquals(SPOKEN_OUTSIDE, outside, "spoken power outside the units' own figures")
    }

    /**
     * The peak meter has one entry per counted rep, so the figures on screen
     * line up with the count -- including set 3's middle pull, which role b
     * did not count and which v0.2.3, counting role b, gave no bar. How many
     * units each figure is the mean of: the units that called the rep.
     */
    @Test
    fun `the peak meter has one figure per counted rep`() {
        val session = CleanPullCorpus.SESSIONS.single { it.dir == "2026-12-04" }
        val units = session.sets.map { set -> fused(session, set).meter.figures.map { it?.units } }
        assertEquals(
            listOf(listOf(2, 2, 2), listOf(2, 2, 2), listOf(2, 1, 2), listOf(2, 1, 2), listOf(2, 1, 1)),
            units,
            "units per figure, sets 1-5",
        )
    }

    private companion object {
        val NO_LANDING_RULE = DspConfig(landingWindowS = -1.0)
        const val WIDEST_PAIR_MS = 53L
        const val CLOSEST_OWN_MS = 2_579L
        const val LAG_PAST_WINDOW_MS = 1_100L
        const val WIDEST_ARRIVAL_GAP_MS = 91L
        val GAPPED_STREAMS = emptyList<String>()
        val CUT_COUNTS = mapOf(
            "2026-12-04" to listOf(935, 7, 75, 50, 43),
            "2026-12-06" to listOf(1274, 5, 0, 66, 0),
        )
        val HELD_TO_BOUNDARY = mapOf("2026-12-04" to listOf(3, 3, 2, 3, 3), "2026-12-06" to listOf(3, 3, 3, 3, 3))
        const val DELAY_PLACEMENTS = 7119
        const val SPLICE_AFTER_CALL_MS = 450L

        /** Lead, ms, to (call spacing, ms; pulls, then counts with no landing rule and with it, per set). */
        val SPLICED = mapOf(
            50L to (
                1041L..1309L to
                    Triple(List(10) { 3 }, listOf(3, 3, 2, 3, 3, 3, 3, 3, 3, 3), listOf(1, 1, 2, 1, 1, 1, 1, 1, 2, 1))
                ),
            250L to (1241L..1509L to Triple(List(10) { 3 }, List(10) { 3 }, listOf(1, 2, 3, 1, 1, 2, 1, 1, 2, 1))),
            500L to (1491L..1759L to Triple(List(10) { 3 }, List(10) { 3 }, listOf(3, 3, 3, 1, 3, 3, 1, 1, 2, 2))),
        )
        const val SPOKEN_MASS_KG = 60.0
        const val SPOKEN_TWO_UNIT_REPS = 182
        val SPOKEN_UNEQUAL = listOf(
            "lag 100 2026-12-06 set 1 rep 1: said 4435, recorded 3013",
            "lag 100 2026-12-06 set 1 rep 3: said 1315, recorded 1456",
            "lag 100 2026-12-06 set 4 rep 3: said 709, recorded 606",
            "lag -100 2026-12-06 set 1 rep 2: said 1304, recorded 1730",
        )
        val SPOKEN_OUTSIDE = listOf(
            "lag 700 2026-12-04 set 4 rep 3: said 684, recorded 1101",
            "lag 700 2026-12-04 set 5 rep 1: said 993, recorded 917",
            "lag -700 2026-12-04 set 5 rep 1: said 1140, recorded 917",
        )
        val LAG_COUNTS_TWICE = listOf(6, 6, 5, 5, 4)
    }
}
