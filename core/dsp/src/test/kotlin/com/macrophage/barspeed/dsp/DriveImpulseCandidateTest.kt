package com.macrophage.barspeed.dsp

import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Candidate (c) of issue #301's design round, measured: the velocity-free
 * drive-impulse counter, over the nine captures the proposal tabled and over
 * the whole corpus truth set.
 *
 * Every table in this file re-derives one in that proposal. See
 * [DriveImpulseCandidate] for the rule and for why its four constants are
 * test-local, and [CandidateCorpus] for where each capture's truth comes from.
 *
 * ## What moved on re-derivation, and what did not
 *
 * The result the recommendation rests on HELD: 5, 5 and 3 on the three
 * deadlifts, thirteen of fifteen reps with no phantom, and the set-up pull
 * excluded by the peak term alone.
 *
 * What moved is the cost side, in the direction that matters. Round 1 published
 * 7, 6, 5, 9, 9, 1 for the six non-deadlift captures of the nine and a corpus
 * row of 168 with an over-count of 13. Measured here: 8, 8, 7, 10, 11, 2, and a
 * corpus row of **181 with an over-count of 20**. Every moved cell moved UP, so
 * candidate (c) over-counts the committed corpus by half again as much as the
 * proposal claimed. The proposal's corpus shipped row, 112, does not re-derive
 * either; the shipped tracker's own `repCount` over this truth set totals
 * **108**. Round 1's harness is gone, so what caused each difference cannot be
 * established -- these are the figures with code behind them.
 *
 * ## THE CORPUS ROW ABOVE WAS MEASURED OVER 33 SCORED CAPTURES AND IS NOW 42
 *
 * The figures in the paragraph above are what this file measured when the
 * corpus held 45 captures. Issue #259 committed three holds and issues #290 and
 * #255 six more captures, and the corpus row re-measured over the 42 scored
 * captures reads truth **296**, shipped **124** at an over-count of **1**,
 * candidate (c) **206** at an over-count of **23**. The comparison with the proposal's round-1 numbers is
 * left standing as the record of that measurement rather than rewritten
 * against a corpus round 1 never saw.
 *
 * What the six add is not neutral for candidate (c): it reports 10 against a
 * truth of 7 on field-42 set 2, and 1 against 8 on the cable row and both
 * assisted pull-ups -- three of the four captures it collapses on are now
 * stack-mounted machines. That is a finding about (c) on stack lifts, raised
 * here and not acted on; #301 chose (c) on the corpus it had.
 *
 * ## These tables now measure the PRODUCTION class
 *
 * Two sentences stood here and are DELETED rather than reworded, because the
 * owner chose candidate (c) and they are no longer true: *"NOTHING HERE IS WIRED
 * TO ANYTHING. No production file on this branch changes."* The rule is
 * [DriveImpulseCounter] in `:core:dsp`'s main source set and its four constants
 * are [DspConfig] properties. Every assertion below is unchanged from the commit
 * that measured the model, and that is the point: the extraction is licensed by
 * these numbers re-deriving against the production class without one of them
 * moving.
 *
 * What is still true is that WHICH SETS this counter counts is decided
 * elsewhere -- `LiveCounterPolicy` in `:core:model` -- and nothing in this file
 * asserts anything about that.
 */
class DriveImpulseCandidateTest {
    private fun candidate(fixture: String): List<Double> {
        val capture = CandidateCorpus.capture(fixture)
        return DriveImpulseCandidate.callsAtS(LiveCountCandidates.load(fixture), capture.direction)
    }

    private fun shipped(fixture: String): Int =
        LiveCountCandidates.shippedCount(fixture, CandidateCorpus.capture(fixture).direction)

    /**
     * The corpus list is every committed capture, and 46 of the 58 carry a
     * truth.
     *
     * It read 33 of 45 before two landings grew it. Issue #259's three holds
     * landed first: a hold's cue track is committed and calls no rep, so each
     * takes a truth of 0 on the CUES basis, exactly as the hold already in the
     * list does. Issues #290 and #255 then committed six field-42 captures,
     * all six carrying a STATED truth -- the lifter's own count, from that
     * session's `session.json` -- so the stated basis grew from five
     * captures to eleven. Issue #278 then committed seven pairs, four of
     * whose base captures were not already here -- field-42 sets 8 and 10,
     * the field-41 triceps pushdown and the field-41 lat pulldown. Each of
     * the four carries the metronome's own cue track and no rep file, so
     * each takes a cue-called truth and the CUES basis alone moves, 19 to
     * 23.
     *
     * Asserted against the resource directory rather than a hand-kept number,
     * for the reason `RepRefusalCorpusTest` gives for its own list: a capture
     * committed without a row here would sit outside every total below and
     * nothing would say so.
     */
    @Test
    fun `the candidate corpus is every committed capture, 51 of them with a truth`() {
        assertEquals(FieldCorpus.onClasspath(), CandidateCorpus.ALL.map { it.fixture }.sorted())
        // 68, not 63: issue #335 committed field-46's five back squats, and
        // `CandidateCorpus.UNSETTLED` gives them no truth, so neither the
        // scored count nor any basis moves.
        assertEquals(68, CandidateCorpus.ALL.size, "captures on the classpath")
        val scored = CandidateCorpus.scored()
        // 46, not 42: the four #278 base captures new to this corpus each
        // take a cue-called truth. 51, not 46: issue #305's five field-44
        // deadlifts each take the owner's stated count, so only the STATED
        // basis moves, 11 to 16.
        assertEquals(51, scored.size, "captures with a truth")
        assertEquals(
            listOf(16, 12, 23),
            listOf(
                scored.count { it.second.basis == CandidateCorpus.Basis.STATED },
                scored.count { it.second.basis == CandidateCorpus.Basis.MARKS },
                scored.count { it.second.basis == CandidateCorpus.Basis.CUES },
            ),
            "captures by truth basis: stated, marks, cue-called",
        )
    }

    /** The nine-capture table: hand count, what the sensor said, what (c) would have said. */
    @Test
    fun `the nine-capture table re-derives from the branch`() {
        val rows = CandidateCorpus.NINE.map { fixture ->
            val truth = CandidateCorpus.truth(fixture)
            listOf(
                fixture,
                truth.reps.toString(),
                truth.basis.name,
                shipped(fixture).toString(),
                candidate(fixture).size.toString(),
            )
        }
        println("capture | truth | basis | shipped live | candidate (c)")
        rows.forEach { println(it.joinToString(" | ")) }
        assertEquals(
            listOf(5, 5, 5, 6, 7, 5, 8, 8, 2),
            CandidateCorpus.NINE.map { CandidateCorpus.truth(it).reps },
            "truth, capture by capture",
        )
        assertEquals(
            listOf(3, 1, 2, 0, 3, 1, 0, 2, 1),
            CandidateCorpus.NINE.map { shipped(it) },
            "the shipped live count, capture by capture",
        )
        assertEquals(
            listOf(5, 5, 3, 8, 8, 7, 10, 11, 2),
            CandidateCorpus.NINE.map { candidate(it).size },
            "candidate (c), capture by capture",
        )
    }

    /**
     * Per rep on the three deadlifts, against the drive windows the session
     * analysis resolved -- see [CandidateCorpus.DEADLIFT_WINDOWS] for what that
     * truth is and is not.
     *
     * Set 6's two misses are its slowest pulls at 102 kg, which is the cost this
     * candidate carries into the field: an intent-threshold detector under-counts
     * a grind.
     */
    @Test
    fun `candidate c calls thirteen of the fifteen deadlift reps with no phantom`() {
        val perSet = CandidateCorpus.DEADLIFT_WINDOWS.keys.sorted().map { fixture ->
            val calls = candidate(fixture)
            println("$fixture calls at ${calls.map { (it * 100).toInt() / 100.0 }}")
            fixture to CandidateCorpus.perRep(fixture, calls)
        }
        perSet.forEach { println("${it.first} -> ${it.second}") }
        assertEquals(
            listOf(
                CandidateCorpus.PerRep(counted = 5, missed = 0, phantom = 0),
                CandidateCorpus.PerRep(counted = 5, missed = 0, phantom = 0),
                CandidateCorpus.PerRep(counted = 3, missed = 2, phantom = 0),
            ),
            perSet.map { it.second },
            "counted / missed / phantom, set 4 then 5 then 6",
        )
        assertEquals(13, perSet.sumOf { it.second.counted }, "deadlift reps called, of fifteen")
        assertEquals(0, perSet.sumOf { it.second.phantom }, "phantom calls")
    }

    /**
     * The set-up pull on set 6 is excluded by the peak term and by nothing else.
     *
     * Lowering [DspConfig.drivePeakAccelMps2] to 1.6 puts a call back on the
     * set-up pull and recovers neither of the two reps set 6 misses, so the term
     * is doing exactly one job and it is fitted to this session.
     *
     * The override is a [DspConfig] copy now that the constants live there, so
     * this test drives the same production state machine as every other row in
     * this file. It used to hold its own copy of the rule with the peak
     * parameterised -- a second statement of the decision, which is exactly what
     * moving the constants out of the harness removes.
     */
    @Test
    fun `dropping the peak term to 1_6 restores the phantom and recovers nothing`() {
        val fixture = "field-deadlift-straight-5rep-s43-set06"
        val capture = CandidateCorpus.capture(fixture)
        val relaxed = DriveImpulseCandidate.callsAtS(
            LiveCountCandidates.load(fixture),
            capture.direction,
            DspConfig(drivePeakAccelMps2 = 1.6),
        )
        println("$fixture at peak 1.6: ${relaxed.map { (it * 100).toInt() / 100.0 }}")
        val perRep = CandidateCorpus.perRep(fixture, relaxed)
        println("$fixture at peak 1.6 -> $perRep")
        assertEquals(1, perRep.phantom, "phantom calls once the peak term is relaxed")
        assertEquals(3, perRep.counted, "reps called -- unchanged, so the term recovers nothing")
    }

    /**
     * The whole corpus, 42 captures with a truth. This is the row that decides
     * the candidate cannot simply become the counter everywhere: it recovers a
     * great deal on barbell work and collapses on stack and machine work, where
     * its sensor-frame thresholds are applied through a pulley ratio.
     */
    @Test
    fun `the corpus table re-derives, and names where candidate c collapses`() {
        var truthTotal = 0
        var shippedTotal = 0
        var candidateTotal = 0
        var shippedOver = 0
        var candidateOver = 0
        var shippedMatched = 0
        var candidateMatched = 0
        println("capture | truth | basis | shipped | candidate (c)")
        for ((capture, truth) in CandidateCorpus.scored()) {
            val reps = truth.reps!!
            val live = shipped(capture.fixture)
            val drive = candidate(capture.fixture).size
            println("${capture.fixture} | $reps | ${truth.basis} | $live | $drive")
            truthTotal += reps
            shippedTotal += live
            candidateTotal += drive
            shippedOver += max(0, live - reps)
            candidateOver += max(0, drive - reps)
            shippedMatched += minOf(live, reps)
            candidateMatched += minOf(drive, reps)
        }
        println("truth $truthTotal shipped $shippedTotal/$shippedOver candidate $candidateTotal/$candidateOver")
        println("matched: shipped $shippedMatched candidate $candidateMatched of $truthTotal")
        // Re-measured at this tree over the 58 captures the corpus holds
        // since issue #278's four new base captures entered it: truth 296 ->
        // 338, shipped 124 -> 138, its over-count unchanged at 1, matched 123
        // -> 137; candidate (c) 206 -> 207, its over-count unchanged at 23,
        // matched 183 -> 184. Neither counter's over-count moves, so nothing
        // either path calls on the four lands beyond that capture's truth.
        // Issue #305's five field-44 deadlifts, scored against the owner's
        // settled 5/5/5/4/2: truth 338 -> 359, the velocity path 138 -> 150
        // (2/3/1/3/3 on them) with its over-count 1 -> 2 -- set 5's 3 against
        // 2 completed -- and matched 137 -> 148; candidate (c), now the
        // production counter, 207 -> 222 (5/5/5/0/0) with its over-count
        // unchanged at 23 and matched 184 -> 199. The landing rule
        // (DspConfig.landingWindowS, from the 2026-12-06 clean pulls) takes
        // two calls off: 222 -> 220, one over-count on
        // field-reardeltfly-s32-set06 (16 -> 15 against 12) and one counted
        // rep on field-legcurl-1030-10rep (2 -> 1 against 10), a stack lift
        // production does not arm this counter on. Over-count 23 -> 22,
        // matched 199 -> 198.
        assertEquals(359, truthTotal, "reps the corpus truth set holds")
        assertEquals(150, shippedTotal, "reps the shipped live counter reports over them")
        assertEquals(2, shippedOver, "reps the shipped counter reports beyond a capture's truth")
        assertEquals(220, candidateTotal, "reps candidate (c) reports")
        assertEquals(22, candidateOver, "reps candidate (c) reports beyond a capture's truth")
        assertEquals(148, shippedMatched, "reps the shipped counter reports within a capture's truth")
        assertEquals(198, candidateMatched, "reps candidate (c) reports within a capture's truth")
        val collapse = listOf(
            "field-legcurl-1030-10rep",
            "field-legcurl-1030-12rep",
            "field-legpress-single-2011-8rep-s36-set07",
            "field-pullup-3010-8rep-s37-set09",
        )
        assertEquals(
            listOf(10 to 1, 12 to 0, 8 to 0, 8 to 0),
            collapse.map { CandidateCorpus.truth(it).reps to candidate(it).size },
            "truth against candidate (c) on the captures it collapses on",
        )
    }
}
