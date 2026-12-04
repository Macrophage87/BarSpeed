package com.macrophage.barspeed.data

import com.macrophage.barspeed.dsp.LivePeak
import com.macrophage.barspeed.dsp.SetAnalysis
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * WHAT THE EXPORT PUBLISHES OF AN EXPLOSIVE PULL'S LIVE PEAKS (export 1.28,
 * owner 2026-12-04: "include the live power figures. That way we can see how
 * well they compare with post-hoc data").
 *
 * The figures ride inside the row's stored analysis, as `countTrusted`'s latch
 * does (`SessionExportCountTrustedTest`), and are published under
 * `livePeaks` in the detailed export only, beside `repMetrics`. Asserted
 * against the exported text, on that test's terms; `FakeSessionDao` executes
 * no Room.
 */
class SessionExportLivePeaksTest {
    private class FakeSessionDao(
        private val session: SessionEntity,
        private val rows: List<SetRecordEntity>,
    ) : SessionDao {
        override suspend fun insertSession(session: SessionEntity): Long = 1L

        override suspend fun updateSession(session: SessionEntity) = Unit

        override suspend fun insertSet(set: SetRecordEntity): Long = 1L

        override suspend fun insertRawStream(stream: RawStreamEntity): Long = 1L

        override fun observeSessions(): Flow<List<SessionEntity>> = flowOf(listOf(session))

        override suspend fun sessionById(id: Long): SessionEntity? = session.takeIf { it.id == id }

        override fun observeSession(id: Long): Flow<SessionEntity?> = flowOf(session)

        override suspend fun setsForSession(sessionId: Long): List<SetRecordEntity> =
            rows.filter { it.sessionId == sessionId }

        override fun observeSetsForSession(sessionId: Long): Flow<List<SetRecordEntity>> = flowOf(rows)

        override suspend fun rawStreamsForSet(setId: Long): List<RawStreamEntity> = emptyList()

        override suspend fun updateRpe(
            setId: Long,
            rpe: Int?,
            failed: Boolean,
            failedByLifter: Boolean?,
            warmup: Boolean,
        ) = Unit

        override suspend fun updateLimiter(setId: Long, limiter: String?, limiterNote: String?) = Unit

        override suspend fun updateWarmupMark(setId: Long, warmupMark: Boolean?) = Unit

        override suspend fun updateVoided(setId: Long, voided: Boolean, reason: String?) = Unit

        override suspend fun overrideReps(setId: Long, reps: Int) = Unit

        override suspend fun overrideLoad(setId: Long, loadKg: Double) = Unit

        override suspend fun overrideDuration(setId: Long, seconds: Int, endedBy: String?) = Unit

        override suspend fun sessionsInRange(fromMs: Long, toMs: Long): List<SessionEntity> = emptyList()

        override suspend fun deleteSession(id: Long) = Unit
    }

    private class FakeExerciseDao : ExerciseDao {
        override suspend fun insert(exercise: CustomExerciseEntity) = Unit

        override fun observeAll(): Flow<List<CustomExerciseEntity>> = flowOf(emptyList())

        override suspend fun all(): List<CustomExerciseEntity> = emptyList()

        override suspend fun byId(id: String): CustomExerciseEntity? = null
    }

    private val json = Json { ignoreUnknownKeys = true }

    /** A sensor-counted clean pull, as the repository stores one with its live peaks in the blob. */
    private fun exporter(livePeaks: List<LivePeak>?): SessionExporter {
        val analysis = SetAnalysis(
            reps = emptyList(),
            sampleRateHz = 99.4,
            velocityLossPct = null,
            tempoCompliance = null,
            verdicts = emptyList(),
            livePeaks = livePeaks,
        )
        val row = SetRecordEntity(
            id = 5L,
            sessionId = 1L,
            orderIdx = 0,
            exerciseId = "clean_pull",
            exerciseName = "Clean Pull",
            loadKg = 43.09,
            actualReps = 3,
            repsManual = false,
            liveReps = 3,
            plannedReps = 3,
            startedAtMs = 1_000L,
            endedAtMs = 31_000L,
            analysisJson = json.encodeToString(SetAnalysis.serializer(), analysis),
        )
        val dao = FakeSessionDao(
            session = SessionEntity(id = 1L, startedAtMs = 1_000L, endedAtMs = 31_000L),
            rows = listOf(row),
        )
        return SessionExporter(SessionRepository(dao, FakeExerciseDao()))
    }

    private val peaks = listOf(
        LivePeak(1, 2.36449, 4.2149, 1145.4449, 3.6449, units = 2),
        // Rep 2 was a `+1 REP` tap: no figure, no entry, and rep 3 keeps its place.
        LivePeak(3, 1.2, null, 885.0, null, units = 1),
    )

    private fun setOf(text: String) = Json.parseToJsonElement(text).jsonObject
        .getValue("exercises").jsonArray.single().jsonObject
        .getValue("sets").jsonArray.single().jsonObject

    /** Each rep as stored, rounded, keyed by its place in the count; a one-unit rep has no spreads. */
    @Test
    fun `the detailed export publishes each rep's live figures`() = runTest {
        val set = setOf(exporter(peaks).exportJson(1L, includeRepDetail = true)!!)
        val reps = set.getValue("livePeaks").jsonArray.map { it.jsonObject }
        assertEquals(listOf(1, 3), reps.map { it.getValue("rep").jsonPrimitive.int }, "rep places")
        val first = reps[0]
        assertEquals("2.364", first.getValue("peakVel_mps").jsonPrimitive.content, "velocity to three decimals")
        assertEquals("4.2", first.getValue("peakVelSpread_pct").jsonPrimitive.content, "velocity spread")
        assertEquals("1145.4", first.getValue("peakPower_w").jsonPrimitive.content, "power to one decimal")
        assertEquals("3.6", first.getValue("peakPowerSpread_pct").jsonPrimitive.content, "power spread")
        assertEquals(2, first.getValue("units").jsonPrimitive.int)
        val third = reps[1]
        assertFalse("peakVelSpread_pct" in third, "a one-unit rep has nothing to compare: $third")
        assertFalse("peakPowerSpread_pct" in third, "a one-unit rep has nothing to compare: $third")
        assertEquals(1, third.getValue("units").jsonPrimitive.int)
    }

    /** Per-rep detail, on repMetrics' terms: the summary export carries none. */
    @Test
    fun `the summary export carries no live peaks`() = runTest {
        val text = exporter(peaks).exportJson(1L, includeRepDetail = false)!!
        assertFalse("livePeaks" in text, "expected no livePeaks in the summary export, got: $text")
    }

    /** A set without them -- every set but an explosive pull, and every older set -- publishes no key. */
    @Test
    fun `a set with no stored live peaks publishes no key`() = runTest {
        val text = exporter(null).exportJson(1L, includeRepDetail = true)!!
        assertFalse("livePeaks" in text, "expected no livePeaks, got: $text")
        assertTrue("\"reps\": 3" in text, "the set itself is still exported: $text")
    }
}
