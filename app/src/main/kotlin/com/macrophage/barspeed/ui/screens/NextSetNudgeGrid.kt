package com.macrophage.barspeed.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.macrophage.barspeed.model.HeadroomTier
import com.macrophage.barspeed.model.NextSetNudge
import com.macrophage.barspeed.model.NextSetNudgePolicy
import com.macrophage.barspeed.model.PlannedTargets
import com.macrophage.barspeed.model.ProgressionKind
import com.macrophage.barspeed.model.WarmupMarkPolicy
import com.macrophage.barspeed.record.RecordState
import com.macrophage.barspeed.record.RecordViewModel
import com.macrophage.barspeed.ui.components.SectionCaption

/**
 * The grid offered after a set the lifter says had more in it: put that onto
 * the NEXT set of the same exercise, in one tap (#214).
 *
 * ## Nothing here decides anything
 *
 * Whether to draw at all, and what the tiles are, is
 * [NextSetNudgePolicy.options]'s answer, pinned by `NextSetNudgeOptionsTest`
 * on the CI path. This file projects [RecordState] onto that function's seven
 * inputs and draws the result. That split is the point: no test in this repo
 * can reach a composable, so a rule written inside one is a rule nothing can
 * measure.
 *
 * ## What a tap writes, and how far it carries
 *
 * A tile calls the SAME ViewModel entry point the change-next-set dialog's box
 * calls -- `updateLoadInput`, `updateRepsInput`, `updateDurationInput` -- so
 * the increment is a lifter STATEMENT indistinguishable from a typed one from
 * the moment it is made. It lands on the next set unconditionally, and from
 * there it carries exactly as a typed correction carries: through
 * `SetLoadPolicy.standingStatedAddedKg` for load and
 * `SetRepsPolicy.standingStatedReps` / `standingStatedDurationS` for the other
 * two, which hold it for the rest of the exercise block and drop it at the
 * boundary.
 *
 * **THE PARAGRAPH THAT STOOD HERE SAID THE TILE'S ADDITION VANISHED AT THE
 * NEXT STEP OF A PROGRESSIVE BLOCK, AND IT IS DELETED RATHER THAN REWORDED:
 * #143 fixed the carry it described.** `standingStatedAddedKg` no longer
 * requires the two slots' frozen declarations to be equal. Where they differ
 * it carries the DISTANCE between the statement and the declaration it was
 * made on, so on a 60 / 60 / 80 block a tile tapped for +10 after the first
 * set makes the second 70 and the third 90: the block still steps by the
 * plan's own difference and the ten pounds stay on. That is the reading this
 * grid was always making -- its tiles are increments, and
 * `NextSetNudgePolicy.bumpedLoadKg` is `current + nudge.amount`.
 *
 * Since v0.2.5 the grid is not drawn at all where the plan's frozen
 * declaration already raises the next set
 * (`NextSetNudgePolicy.planRaisesNext`, the owner's 2026-12-11 ruling), so a
 * tile is only ever tapped before a step the plan holds level or lowers; the
 * carry above still applies to the later steps of the block.
 *
 * The carry itself is still `SetLoadPolicy.standingStatedAddedKg`'s answer and
 * not this file's, and the reps and hold tiles are unchanged: they go on
 * yielding to a plan that declares a different count for the next set, which
 * is what keeps a 10 / 8 / 6 scheme descending.
 *
 * ## Why a tap closes the grid
 *
 * One tap is one decision. Left open, a second tap would compound onto the
 * first -- +10 then +5 is +15 -- and nothing on screen would say which of the
 * two readings had happened. That holds only because the `done` flag is
 * remembered ABOVE every early return in this function; see the comment at
 * its declaration for what happens when it is not. What the change WAS stays
 * visible: the Up next card, drawn immediately BELOW this grid since #236,
 * strikes the plan's figure through and shows the new one, because
 * `cardValues` reads the same `statedLoadKg` / `statedReps` / `statedDurationS`
 * the tap just wrote. Anything further goes through CHANGE NEXT SET, which is
 * also where CUSTOM leads.
 *
 * ## Placement
 *
 * Drawn from `RestingStage` directly BEFORE `NextSetBlock`, after
 * `ArmedSilenceCard` -- so the card it changes is the one immediately below
 * it. THE SENTENCE HERE SAID "directly after `NextSetBlock`, because ... the
 * card it changes is the one immediately above it", AND IT IS DELETED RATHER
 * THAN LEFT TO BE READ AROUND: #236 moved the call, and both halves of it are
 * now false. The old order put this grid below the Up next card plus five
 * adjustment controls, which on a phone is below the fold: the lifter who had
 * just rated a set in the headroom range had to scroll past the thing the
 * grid changes to reach the grid. The owner's field report after v0.1.50 is
 * that it got lost there. Nothing about what this grid decides or when it
 * draws changed with the move (#214's rule is untouched); only where the
 * column puts it.
 *
 * FIVE OF ITS SEVEN INPUTS ARE WRITTEN DURING REST, so this row can appear or vanish
 * part-way through one and shift what is drawn below it. `toggleLastSetWarmup`
 * writes `lastSetWarmupMark` through `applyWarmupMark`; `ratedState` writes
 * `lastSetRpe` and `lastSetFailed`; `applyCountAndRating` and
 * `durationCorrectedState` each write `lastSetFailed`;
 * `addSetOfCurrentExercise` writes, through `appendedState`, the queue that
 * `setsLeftInExercise` is counted off.
 *
 * ALL FOUR of those controls are drawn BELOW this row since #236. Three are
 * inside `LastSetDetail` and, since #237, one tap further down still: the
 * warm-up toggle, the effort re-rating and the rep and duration corrections
 * are all inside the popup the Correct button opens, so acting on any of them
 * now costs a tap to reach and a confirm to apply. The fourth,
 * `AddSetSection`, is inside `NextSetBlock`, which `RestingStage` now calls
 * AFTER this row rather than before it. Acting on any of them can move the
 * next target under the finger that acted.
 *
 * THE PLAN-RAISE INPUT IS WRITTEN DURING REST TOO. `planRaisesNext`
 * compares the finished slot against `nextSlot`, and `skipUpcomingSet`
 * replaces `nextSlot` through `skippedState`, so on 135 / 135 / 155 skipping
 * set 2 makes this row vanish and on 135 / 155 / 135 it makes it appear.
 * Remove set, add set and the equipment-busy jump replace `nextSlot` too
 * when they change the set that runs next (`nextSlot` is
 * `queue[queueIndex + 1]`).
 * `skippedState`, `removedState` and `jumpedToExerciseState` also change the
 * queue `setsLeftInExercise` is counted off. `SkipSetSection` is drawn below
 * this row and acts through a confirm dialog; whether the reflow lands under a
 * finger is a [Field] question, not a property claimed here.
 *
 * A FURTHER WRITER NOW SITS ABOVE THIS ROW, so "all four are below it" is no
 * longer the whole picture. `RestEffortPromptSection` (#283) asks a hold THAT
 * RAN ITS CLOCK how hard it was -- and only such a hold, since the owner's rule
 * on #283 asks nothing of a failed set -- drawn from `RestingStage` above this
 * call, and its tap reaches `lastSetRpe` and `lastSetFailed` through the same
 * `ratedState` the Correct popup's re-rating uses. So on a hold that met its
 * target this row's first appearance is now caused from ABOVE, while on a hold
 * broken early the question never draws and this row stays as it was: a tap on
 * one of the question's three headroom rungs is
 * what makes `HeadroomTier.ofRpe(lastSetRpe)` stop returning null, and the same
 * tap closes the question, so the block above this row disappears in the
 * composition that draws this row. Whether those two movements net out in the
 * column, and where that leaves the finger that just tapped, is a [Field]
 * question and is not claimed here. Nothing on this screen has been rendered.
 *
 * THE APPEND CASE CHANGED DIRECTION WITH THE MOVE, and it is the one to watch.
 * On the last set of an exercise `setsLeftInExercise` is 0 and `nextSlot` may
 * be null, so this row draws nothing; appending a set of the same exercise
 * gives it both and the row appears. Under the old order it appeared BELOW
 * `AddSetSection` and reflowed only what was under it. Under the new one it
 * appears ABOVE `AddSetSection` and pushes that button down, so the control
 * that was just tapped is the control that moves.
 *
 * Whether that reaches the stacked-target hazard #137 removed elsewhere on
 * this screen is UNMEASURED and is a [Field] question, not a property claimed
 * here. The bench run saw the row drawn and tapped; it never appended a set
 * from a rest in which this row could appear, and it never toggled a control
 * beneath the row and re-read the layout.
 */
@Composable
internal fun NextSetNudgeSection(state: RecordState, viewModel: RecordViewModel) {
    // HOISTED ABOVE EVERY EARLY RETURN IN THIS FUNCTION, and that placement is
    // the whole of what makes the paragraph above true. A `remember` reached
    // only on some compositions leaves no slot on the ones that return before
    // it, so `done` re-initialises to false the next time the row draws --
    // and the rest-screen controls named under ## Placement can each
    // empty `options` and refill it inside one rest. Below the returns, taking
    // +10, marking the set a warm-up and unmarking it would put the row back
    // with its answer forgotten, and a second tile would compound.
    //
    // Keyed on setsCompleted, as every other per-set page on this screen is:
    // an answer given about one set must not survive into the next one's rest.
    var done by remember(state.setsCompleted) { mutableStateOf(false) }
    var changing by remember(state.setsCompleted) { mutableStateOf(false) }
    if (state.adHoc) return
    // The slot that just FINISHED. During RESTING `currentSlot` is that set,
    // not the one coming up -- `queueIndex` does not advance until START --
    // and it is the exercise whose declaration decides what is offered.
    val finished = state.currentSlot ?: return
    val next = state.nextSlot ?: return
    val options =
        NextSetNudgePolicy.options(
            tier = HeadroomTier.ofRpe(state.lastSetRpe),
            // The OR of the lifter's own tap and the derived shortfall, which
            // is what this field already carries. A set stopped short and then
            // rated on a headroom rung must not be offered more load.
            failed = state.lastSetFailed,
            // The plan's declaration AND the lifter's own mark, composed by
            // the one function that answers this. Never the declaration alone.
            warmup = WarmupMarkPolicy.effective(state.lastSetWarmup, state.lastSetWarmupMark),
            setsLeftInExercise =
            NextSetNudgePolicy.setsLeftInExercise(
                finished.exercise.id,
                state.queue.drop(state.queueIndex + 1).map { it.exercise.id },
            ),
            progression = finished.progression,
            unit = state.weightUnit,
            // The plan's frozen declarations for the two slots, never the
            // boxes: a programmed step up means the grid stays away.
            planRaisesNext =
            NextSetNudgePolicy.planRaisesNext(
                finished.progression,
                PlannedTargets(finished.plannedLoadKg, finished.plannedReps, finished.plannedDurationS),
                PlannedTargets(next.plannedLoadKg, next.plannedReps, next.plannedDurationS),
            ),
        )
    if (options.isEmpty()) return
    // Which of them the rung puts first, or null where the rule declines to
    // pick (#244). The OFFER is unchanged -- every rung offers the full #214
    // row, the owner's "Give the option to add more at each of the headroom
    // intervals" -- and this only decides which tile is drawn filled.
    val suggested = NextSetNudgePolicy.suggestedStep(HeadroomTier.ofRpe(state.lastSetRpe), options)

    if (changing) {
        ChangeSetDialog(state, viewModel, next, next = true) { changing = false }
    }
    if (done) return

    Spacer(Modifier.height(12.dp))
    SectionCaption(nudgeCaption(options.first().kind))
    Spacer(Modifier.height(6.dp))
    options.chunked(3).forEach { row ->
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        ) {
            row.forEach { nudge ->
                // Filled for the suggested step, outlined for the rest. A
                // suggestion and not a restriction: every tile does exactly
                // what it did before and the lifter can take any of them, so
                // the difference is a colour and nothing else.
                if (nudge == suggested) {
                    Button(
                        onClick = {
                            applyNudge(state, viewModel, nudge)
                            done = true
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(nudge.label, style = MaterialTheme.typography.labelLarge)
                    }
                } else {
                    OutlinedButton(
                        onClick = {
                            applyNudge(state, viewModel, nudge)
                            done = true
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(nudge.label, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        // Skip writes NOTHING. The next set keeps exactly the load, reps and
        // hold it was seeded with, and no statement is recorded -- there is
        // nothing for the export to carry, because declining to change
        // something is already what an absent statement means.
        // Kept a TextButton (#201): the quiet half of this row, present and findable but not
        // invited, as the effort grid's SKIP is.
        TextButton(onClick = { done = true }, modifier = Modifier.weight(1f)) { Text("SKIP") }
        // The existing surface, not a second load editor. Everything in that
        // dialog is reachable whatever this exercise declares, which is the
        // owner's "the user can still change it on the usual screen".
        OutlinedButton(
            onClick = { changing = true },
            modifier = Modifier.weight(1f),
            contentPadding = ButtonDefaults.TextButtonContentPadding,
        ) {
            Text("CUSTOM")
        }
    }
}

/**
 * The line above the tiles, per dimension.
 *
 * Says what the tap DOES rather than what the last set was: the rating has
 * already been given by the time this draws, and the question on screen is
 * about the set coming up.
 */
private fun nudgeCaption(kind: ProgressionKind): String = when (kind) {
    ProgressionKind.WEIGHT -> "Had more in you — add to the next set?"
    ProgressionKind.REPS -> "Had more in you — add reps to the next set?"
    ProgressionKind.TIME -> "Had more in you — add time to the next set?"
    // Unreachable: NONE returns no options, so no caption is ever asked for.
    // Written out rather than left to an else, so adding a kind is a compile
    // error here instead of a silently wrong line on a screen.
    ProgressionKind.NONE -> ""
}

/**
 * Write the tap through the same entry point a typed correction uses.
 *
 * The seed the increment is added TO is the STATEMENT if there is one and the
 * box otherwise, never the slot's own declaration: the box is what the rest
 * transition already seeded from the plan, and reading the slot instead would
 * discard a correction the lifter made moments earlier in the same rest.
 *
 * Every arm is null-safe in the same direction. A box the app cannot parse is
 * a load or a count nobody stated, and the arithmetic returns null rather than
 * treating absence as a zero to add to -- so a tap in that state writes
 * nothing at all instead of putting a figure on the card the lifter never
 * gave.
 */
private fun applyNudge(state: RecordState, viewModel: RecordViewModel, nudge: NextSetNudge) {
    when (nudge.kind) {
        ProgressionKind.WEIGHT -> {
            val currentKg = state.statedLoadKg ?: state.weightUnit.parseToKg(state.loadInput)
            NextSetNudgePolicy.bumpedLoadKg(currentKg, nudge, state.weightUnit)?.let {
                viewModel.updateLoadInput(state.weightUnit.inputValue(it))
            }
        }
        ProgressionKind.REPS ->
            NextSetNudgePolicy.bumpedCount(state.repsInput.trim().toIntOrNull(), nudge)?.let {
                viewModel.updateRepsInput(it.toString())
            }
        ProgressionKind.TIME ->
            NextSetNudgePolicy.bumpedCount(state.durationInput.trim().toIntOrNull(), nudge)?.let {
                viewModel.updateDurationInput(it.toString())
            }
        ProgressionKind.NONE -> Unit
    }
}
