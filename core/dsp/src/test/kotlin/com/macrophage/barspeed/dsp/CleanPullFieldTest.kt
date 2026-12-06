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
 * | session dir | export epoch | app | sets |
 * |---|---|---|---|
 * | `2026-12-04` | 2026-12-04T17:25:15.209Z | 0.2.2 | 1-5 |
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
 * and `reps` was stored as 0 on every set. Set 5's role-`a` stream stops
 * 3.7 s into a 13.1-s set, which `sensorsSilent` records as the link lost.
 *
 * ## What is pinned
 *
 * Per set, [CleanPullCorpus]'s columns: v0.2.2's rule on the armed unit (the
 * replay licence: it must reproduce `liveReps`), [DriveImpulseCounter] on each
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
        return CleanPullCorpus.stream(session, set, role).orEmpty()
            .mapNotNull { counter.feed(tracker.feed(it), it.timestampMs) as? RepCall.Speak }
    }

    /** What the app builds for a sensor-counted clean pull, fed both units in arrival order. */
    private fun fused(session: Session, set: Int, windowMs: Long? = null): ExplosivePullCounter {
        val counter = if (windowMs == null) {
            LiveRepCounters.bothUnits(RepCounter.SENSOR, direction, massKg = null)
                ?: error("a sensor-counted clean pull must count from both units")
        } else {
            ExplosivePullCounter(direction, massKg = null, windowMs = windowMs)
        }
        CleanPullCorpus.interleaved(session, set).forEach { (unit, sample) -> counter.feed(unit, sample) }
        return counter
    }

    /** Every enrolled set has its measured columns written in; see `CleanPullCorpus`, "Adding a session". */
    @Test
    fun `every enrolled set has its counts written in`() {
        each { session, set ->
            val measured = listOf(set.v022, set.unitA, set.unitB, set.fused)
            assertTrue(
                CleanPullCorpus.UNMEASURED !in measured,
                "${label(session, set)}: write in v022=${v022(session, set.set)}, " +
                    "unitA=${alone(session, set.set, "a")}, unitB=${alone(session, set.set, "b")}, " +
                    "fused=${fused(session, set.set).called}",
            )
        }
    }

    private fun v022(session: Session, set: Int): Int {
        val v022 = CycleRepCounter(direction.copy(explosivePull = false), CycleRule(DspConfig(), fallRejects = true))
        return calls(v022, session, set, session.armedRole).size
    }

    private fun alone(session: Session, set: Int, role: String): Int =
        calls(DriveImpulseCounter(direction), session, set, role).size

    /**
     * The replay licence: the full-cycle rule v0.2.2 ran on this lift, built by
     * its parts so it does not follow production, calls the exported
     * `liveReps` on the armed unit on every set. Without it the counts below
     * are a model of the live path rather than a replay of it.
     */
    @Test
    fun `replaying the armed unit under v0_2_2's rule reproduces liveReps`() {
        each { session, set ->
            assertEquals(set.liveReps, set.v022, "${label(session, set)}: the table's own v022 against liveReps")
            assertEquals(set.v022, v022(session, set.set), label(session, set))
        }
    }

    /** [DriveImpulseCounter] on each unit alone -- v0.2.3's counter, which counted the armed unit only. */
    @Test
    fun `each unit alone`() {
        each { session, set ->
            assertEquals(set.unitA, alone(session, set.set, "a"), "${label(session, set)}: role a alone")
            assertEquals(set.unitB, alone(session, set.set, "b"), "${label(session, set)}: role b alone")
        }
    }

    /** What the app counts on a clean pull now: both units, each pull once. */
    @Test
    fun `both units`() {
        each { session, set ->
            val counter = fused(session, set.set)
            assertEquals(set.fused, counter.called, "${label(session, set)}: fused")
            assertEquals(
                listOf(set.armedAlone(session), set.partnerAlone(session)),
                counter.calledByUnit,
                "${label(session, set)}: each unit's own calls inside the fused counter",
            )
        }
    }

    private fun CleanPullSet.armedAlone(session: Session) = if (session.armedRole == "a") unitA else unitB

    private fun CleanPullSet.partnerAlone(session: Session) = if (session.armedRole == "a") unitB else unitA

    /**
     * Whether either unit alone gets every enrolled set right by the owner's
     * hand count. On 2026-12-04 neither did: role b missed a pull of set 3 and
     * role a one of set 4 and two of set 5.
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
        CleanPullCorpus.SESSIONS.forEach { session ->
            session.sets.forEach { set ->
                val a = calls(DriveImpulseCounter(direction), session, set.set, "a").map { it.atTimestampMs }
                val b = calls(DriveImpulseCounter(direction), session, set.set, "b").map { it.atTimestampMs }
                listOf(a, b).forEach { unit -> own += unit.zipWithNext { x, y -> y - x } }
                a.forEach { t -> b.minOfOrNull { abs(it - t) }?.takeIf { it < 1_000L }?.let(pairs::add) }
            }
        }
        assertEquals(WIDEST_PAIR_MS, pairs.max(), "widest gap between the units' calls on one pull")
        assertEquals(CLOSEST_OWN_MS, own.min(), "closest two calls of one unit")
        assertTrue(WIDEST_PAIR_MS < ExplosivePullCounter.COINCIDENCE_MS)
        assertTrue(ExplosivePullCounter.COINCIDENCE_MS < CLOSEST_OWN_MS)
    }

    /**
     * The gate is what turns two units' calls into one count: with no window
     * every paired pull counts twice, and a window narrower than the units'
     * gap counts some twice.
     */
    @Test
    fun `without the window a pull both units saw counts twice`() {
        val session = CleanPullCorpus.SESSIONS.single { it.dir == "2026-12-04" }
        assertEquals(listOf(6, 6, 5, 5, 4), session.sets.map { fused(session, it.set, windowMs = 0L).called }, "0 ms")
        assertEquals(listOf(4, 3, 4, 3, 3), session.sets.map { fused(session, it.set, windowMs = 30L).called }, "30 ms")
    }

    /**
     * The peak meter has one entry per counted rep, so the figures on screen
     * line up with the count -- including set 3's middle pull, which role b
     * missed and which v0.2.3, counting role b, gave no bar. How many units
     * each figure is the mean of: two wherever both streams held a run.
     */
    @Test
    fun `the peak meter has one figure per counted rep`() {
        val session = CleanPullCorpus.SESSIONS.single { it.dir == "2026-12-04" }
        val units = session.sets.map { set -> fused(session, set.set).meter.figures.map { it?.units } }
        assertEquals(
            listOf(listOf(2, 2, 2), listOf(2, 2, 2), listOf(2, 2, 2), listOf(2, 1, 2), listOf(2, 1, 1)),
            units,
            "units per figure, sets 1-5",
        )
    }

    private companion object {
        const val WIDEST_PAIR_MS = 53L
        const val CLOSEST_OWN_MS = 2_636L
    }
}
