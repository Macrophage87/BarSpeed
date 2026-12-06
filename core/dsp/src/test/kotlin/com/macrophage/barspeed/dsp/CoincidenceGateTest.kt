package com.macrophage.barspeed.dsp

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * [CoincidenceGate]'s rule on drawn calls: which calls of two units are new
 * reps. Each case is a list of `(unit, arrival ms)` calls and the answers.
 */
class CoincidenceGateTest {
    private fun admitted(windowMs: Long, vararg calls: Pair<Int, Long>): List<Boolean> {
        val gate = CoincidenceGate(windowMs)
        return calls.map { (unit, atMs) -> gate.admit(unit, atMs) == null }
    }

    @Test
    fun `the other unit's call inside the window is the same rep`() {
        assertEquals(listOf(true, false), admitted(500, 0 to 1_000L, 1 to 1_030L))
        assertEquals(listOf(true, false), admitted(500, 1 to 1_000L, 0 to 1_500L), "at the window's edge")
        assertEquals(listOf(true, true), admitted(500, 1 to 1_000L, 0 to 1_501L), "one past it")
    }

    @Test
    fun `one unit's own calls are never paired`() {
        assertEquals(listOf(true, true), admitted(500, 0 to 1_000L, 0 to 1_010L))
    }

    @Test
    fun `a counted call pairs with one call of the other unit only`() {
        assertEquals(listOf(true, false, true), admitted(500, 0 to 1_000L, 1 to 1_020L, 1 to 1_040L))
    }

    /** A call that was paired cannot pair again: it was the second view of a rep already counted. */
    @Test
    fun `a paired call does not pair with a later one`() {
        assertEquals(listOf(true, false, true), admitted(500, 0 to 1_000L, 1 to 1_020L, 0 to 1_040L))
    }

    /** Two collectors: the other unit's frame can be handed over after a later-stamped one. */
    @Test
    fun `the window is on the absolute gap`() {
        assertEquals(listOf(true, false), admitted(500, 0 to 1_030L, 1 to 1_000L))
        assertEquals(listOf(true, true), admitted(500, 0 to 7_000L, 1 to 1_000L), "far earlier is not the same rep")
    }

    /** One unit missed a rep: the other's call counts, and the next pull pairs as usual. */
    @Test
    fun `a rep one unit missed counts once and the next pull pairs`() {
        assertEquals(
            listOf(true, false, true, true, false),
            admitted(500, 0 to 1_000L, 1 to 1_030L, 1 to 4_000L, 0 to 7_000L, 1 to 7_040L),
        )
    }

    /** A call that is the second view of a rep names the rep the other unit's call counted. */
    @Test
    fun `a paired call names the rep it pairs with`() {
        val gate = CoincidenceGate(500)
        assertEquals(null, gate.admit(0, 1_000L, rep = 1))
        assertEquals(null, gate.admit(1, 4_000L, rep = 2))
        assertEquals(2, gate.admit(0, 4_030L, rep = 3))
    }
}
