package com.macrophage.barspeed.dsp

import com.macrophage.barspeed.dsp.CleanPullCorpus.CleanPullSet
import com.macrophage.barspeed.dsp.CleanPullCorpus.Session
import com.macrophage.barspeed.model.RepCounter
import kotlin.math.abs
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
 *
 * The archive behind each row, by sha256: `2026-12-04`,
 * `22cf853e699d9395c9dbb90c674c3f731e8f545a65e05191c4a20928b201775d`.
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
 * ## What is pinned
 *
 * Per set, [CleanPullCorpus]'s columns: the recording build's rule on the
 * armed unit (the replay licence: it must reproduce `liveReps`; v0.2.2's
 * full-cycle rule on this session), [DriveImpulseCounter] on each
 * unit alone, and [ExplosivePullCounter] -- what the app builds for a
 * sensor-counted explosive pull -- on both. On 2026-12-04 role `b` alone
 * read 3, 3, 2, 3, 3 and role `a` alone 3, 3, 3, 2, 1; both read 3 on every
 * set.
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
        "1.28" -> calls(DriveImpulseCounter(direction), session, set.set, session.armedRole).size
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
     * none on 2026-12-04. A later session that adds one is listed here by
     * name rather than hidden in a band.
     */
    @Test
    fun `the fused count against the owner's hand count`() {
        val wrong = CleanPullCorpus.SESSIONS.flatMap { session ->
            session.sets.filter { it.fused != it.handCount }.map { label(session, it) }
        }
        assertEquals(emptyList(), wrong, "sets whose fused count is not the hand count")
    }

    /**
     * The window, measured. On one pull the two units' calls on 2026-12-04
     * were at most [WIDEST_PAIR_MS] apart, and two calls of one unit at least
     * [CLOSEST_OWN_MS]; [ExplosivePullCounter.COINCIDENCE_MS] sits between.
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
     * The longest gap between one unit's consecutive frames inside a set,
     * over every enrolled stream, and the gap that restarts a unit sits above
     * it.
     */
    @Test
    fun `the restart gap sits above every enrolled stream's own arrival gaps`() {
        var widest = 0L
        each { session, set ->
            listOf("a", "b").filter { CleanPullCorpus.hasStream(set, it) }.forEach { role ->
                val stamps = CleanPullCorpus.stream(session, set.set, role).map { it.timestampMs }
                widest = maxOf(widest, stamps.zipWithNext { x, y -> y - x }.max())
            }
        }
        assertEquals(WIDEST_ARRIVAL_GAP_MS, widest, "widest arrival gap inside one stream")
        assertTrue(WIDEST_ARRIVAL_GAP_MS < ExplosivePullCounter.GAP_RESTART_MS)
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
     * with the lag between the units: every rep's velocity and unit count at
     * these lags, both signs, equal those with none.
     */
    @Test
    fun `the peak figures hold against lag between the units`() {
        val session = CleanPullCorpus.SESSIONS.single { it.dir == "2026-12-04" }
        fun figures(lagMs: Long) = session.sets.map { set ->
            fused(session, set, partnerLagMs = lagMs).meter.figures.map { figure ->
                figure?.let { Math.round(it.velocityMps * 1000) to it.units }
            }
        }
        val still = figures(0L)
        listOf(-700L, -300L, 200L, 300L, 700L, 900L).forEach { assertEquals(still, figures(it), "lag $it ms") }
    }

    /**
     * A unit whose stream stops and resumes inside a set is restarted, and
     * does not add reps: every cut of 0.5, 1.5 or 3 s from either unit,
     * starting every 0.5 s from 0.5 s in, never counts more than the
     * uncut set. Measured at this tree: with no restart, 85 of these 935
     * cuts over-counted. Some cuts count fewer -- a rep only the cut unit
     * called is lost with its frames -- and [CUTS_UNDER] pins how many.
     */
    @Test
    fun `a unit's stream cut and resumed adds no rep`() {
        val session = CleanPullCorpus.SESSIONS.single { it.dir == "2026-12-04" }
        var cuts = 0
        val over = mutableListOf<String>()
        var under = 0
        session.sets.forEach { set ->
            for (unit in 0..1) {
                val frames = CleanPullCorpus.interleaved(session, set)
                val t0 = frames.first { it.first == unit }.second.timestampMs
                val span = frames.last { it.first == unit }.second.timestampMs - t0
                for (lenMs in listOf(500L, 1_500L, 3_000L)) {
                    var fromMs = 500L
                    while (fromMs + lenMs < span) {
                        val cut = (t0 + fromMs) until (t0 + fromMs + lenMs)
                        val counter = LiveRepCounters.bothUnits(RepCounter.SENSOR, direction, massKg = null)!!
                        frames.filterNot { it.first == unit && it.second.timestampMs in cut }
                            .forEach { (u, sample) -> counter.feed(u, sample) }
                        cuts++
                        if (counter.called > set.fused) {
                            over += "set ${set.set} unit $unit $fromMs+$lenMs: ${counter.called}"
                        }
                        if (counter.called < set.fused) under++
                        fromMs += 500L
                    }
                }
            }
        }
        assertEquals(CUTS, cuts, "cuts tried")
        assertEquals(emptyList(), over, "cuts that counted more than the uncut set")
        assertEquals(CUTS_UNDER, under, "cuts that counted fewer")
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
        const val WIDEST_PAIR_MS = 53L
        const val CLOSEST_OWN_MS = 2_636L
        const val LAG_PAST_WINDOW_MS = 1_100L
        const val WIDEST_ARRIVAL_GAP_MS = 91L
        const val CUTS = 935
        const val CUTS_UNDER = 128
        val LAG_COUNTS_TWICE = listOf(6, 6, 5, 5, 4)
    }
}
