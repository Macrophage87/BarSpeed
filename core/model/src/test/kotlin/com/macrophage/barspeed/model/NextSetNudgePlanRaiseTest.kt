package com.macrophage.barspeed.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The grid stays away when the plan already steps the next set up.
 *
 * The owner's words after the 2026-12-11 ascending clean-pull session
 * (95 / 115 / 135 / 155 / 175 lb, three reps, every set rated "much more"):
 * *"Perhaps don't add cards to increase weight when there's already a
 * programmed increase."* Set 3 at 135 lb offered +5..+30 lb above an Up next
 * card already reading 155 lb.
 */
class NextSetNudgePlanRaiseTest {
    private fun lb(v: Double) = WeightUnit.LB.toKg(v)

    private fun load(lb: Double?) = PlannedTargets(lb?.let(::lb), 3, null)

    @Test
    fun `the 2026-12-11 ladder step from 135 to 155 lb is a programmed raise`() {
        assertTrue(NextSetNudgePolicy.planRaisesNext(ProgressionKind.WEIGHT, load(135.0), load(155.0)))
    }

    @Test
    fun `a programmed raise empties the grid on the top headroom rung`() {
        val offered =
            NextSetNudgePolicy.options(
                tier = HeadroomTier.MUCH_MORE,
                failed = false,
                warmup = false,
                setsLeftInExercise = 2,
                progression = ProgressionKind.WEIGHT,
                unit = WeightUnit.LB,
                planRaisesNext = NextSetNudgePolicy.planRaisesNext(ProgressionKind.WEIGHT, load(135.0), load(155.0)),
            )
        assertEquals(emptyList(), offered)
    }

    @Test
    fun `a flat block is not a raise, so a 5x5 keeps its grid`() {
        assertFalse(NextSetNudgePolicy.planRaisesNext(ProgressionKind.WEIGHT, load(185.0), load(185.0)))
    }

    @Test
    fun `a descending block is not a raise`() {
        assertFalse(NextSetNudgePolicy.planRaisesNext(ProgressionKind.WEIGHT, load(155.0), load(135.0)))
    }

    @Test
    fun `an appended set declares nothing, so nothing defers to it`() {
        assertFalse(NextSetNudgePolicy.planRaisesNext(ProgressionKind.WEIGHT, load(175.0), load(null)))
        assertFalse(NextSetNudgePolicy.planRaisesNext(ProgressionKind.WEIGHT, load(null), load(175.0)))
    }

    @Test
    fun `only the progression's own dimension is read`() {
        val holdLoadMoreReps = PlannedTargets(lb(135.0), 3, null) to PlannedTargets(lb(135.0), 5, null)
        assertFalse(
            NextSetNudgePolicy.planRaisesNext(ProgressionKind.WEIGHT, holdLoadMoreReps.first, holdLoadMoreReps.second),
        )
        assertTrue(
            NextSetNudgePolicy.planRaisesNext(ProgressionKind.REPS, holdLoadMoreReps.first, holdLoadMoreReps.second),
        )
    }

    @Test
    fun `a longer programmed hold is a raise for a timed exercise`() {
        assertTrue(
            NextSetNudgePolicy.planRaisesNext(
                ProgressionKind.TIME,
                PlannedTargets(null, null, 30),
                PlannedTargets(null, null, 45),
            ),
        )
    }

    @Test
    fun `one bar written in kilograms then pounds stays flat`() {
        val kg = PlannedTargets(40.82, 5, null)
        val lb = PlannedTargets(lb(90.0), 5, null)
        assertFalse(NextSetNudgePolicy.planRaisesNext(ProgressionKind.WEIGHT, kg, lb))
        assertFalse(NextSetNudgePolicy.planRaisesNext(ProgressionKind.WEIGHT, lb, kg))
    }

    @Test
    fun `a step of exactly the tolerance is not a raise, and a quarter-pound plate is`() {
        assertFalse(
            NextSetNudgePolicy.planRaisesNext(
                ProgressionKind.WEIGHT,
                PlannedTargets(0.0, 5, null),
                PlannedTargets(0.05, 5, null),
            ),
        )
        assertTrue(NextSetNudgePolicy.planRaisesNext(ProgressionKind.WEIGHT, load(135.0), load(135.25)))
    }

    @Test
    fun `an exercise that holds everything is never a raise`() {
        assertFalse(NextSetNudgePolicy.planRaisesNext(ProgressionKind.NONE, load(135.0), load(155.0)))
    }
}
