package com.macrophage.barspeed.data

import com.macrophage.barspeed.dsp.LivePeak
import com.macrophage.barspeed.dsp.SetAnalysis
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Where [SessionRepository.recordSet] stores an explosive pull's live peaks
 * (export 1.28): inside `analysisJson`, as `SetAnalysis.livePeaks`, by the
 * route `SessionRepositoryLiveTrustTest` pins for the live tracker's latch,
 * so no column and no database version are spent. A set with none to state
 * -- null, or a meter that matched no rep -- is stored byte for byte as it
 * was before the field existed. No Room runs here.
 */
class SessionRepositoryLivePeaksTest {
    private class RecordingDao : SessionDao {
        val sets = mutableListOf<SetRecordEntity>()

        override suspend fun insertSession(session: SessionEntity): Long = 1L

        override suspend fun updateSession(session: SessionEntity) = Unit

        override suspend fun insertSet(set: SetRecordEntity): Long {
            sets += set
            return 7L
        }

        override suspend fun insertRawStream(stream: RawStreamEntity): Long = 1L

        override fun observeSessions(): Flow<List<SessionEntity>> = flowOf(emptyList())

        override suspend fun sessionById(id: Long): SessionEntity? = null

        override fun observeSession(id: Long): Flow<SessionEntity?> = flowOf(null)

        override suspend fun setsForSession(sessionId: Long): List<SetRecordEntity> = emptyList()

        override fun observeSetsForSession(sessionId: Long): Flow<List<SetRecordEntity>> = flowOf(emptyList())

        override suspend fun rawStreamsForSet(setId: Long): List<RawStreamEntity> = emptyList()

        override suspend fun updateRpe(
            setId: Long,
            rpe: Int?,
            failed: Boolean,
            failedByLifter: Boolean?,
            warmup: Boolean,
        ) = Unit

        override suspend fun updateVoided(setId: Long, voided: Boolean, reason: String?) = Unit

        override suspend fun updateLimiter(setId: Long, limiter: String?, limiterNote: String?) = Unit

        override suspend fun updateWarmupMark(setId: Long, warmupMark: Boolean?) = Unit

        override suspend fun overrideReps(setId: Long, reps: Int) = Unit

        override suspend fun overrideLoad(setId: Long, loadKg: Double) = Unit

        override suspend fun overrideDuration(setId: Long, seconds: Int, endedBy: String?) = Unit

        override suspend fun sessionsInRange(fromMs: Long, toMs: Long): List<SessionEntity> = emptyList()

        override suspend fun deleteSession(id: Long) = Unit
    }

    private class StubExerciseDao : ExerciseDao {
        override suspend fun insert(exercise: CustomExerciseEntity) = Unit

        override fun observeAll(): Flow<List<CustomExerciseEntity>> = flowOf(emptyList())

        override suspend fun all(): List<CustomExerciseEntity> = emptyList()

        override suspend fun byId(id: String): CustomExerciseEntity? = null
    }

    private val noReps = SetAnalysis(emptyList(), 99.4, null, null, emptyList())

    private fun completedSet(livePeaks: List<LivePeak>?) = CompletedSet(
        exerciseId = "clean_pull",
        exerciseName = "Clean Pull",
        loadKg = 43.09,
        workingLoadKg = 43.09,
        plannedLoadKg = 43.09,
        plannedReps = 3,
        liveReps = 3,
        livePeaks = livePeaks,
        tempo = null,
        targetMeanConVelMps = null,
        velocityLossStopPct = null,
        plannedRestS = 180,
        plannedPrepS = null,
        prepS = null,
        startedAtMs = 1_000L,
        endedAtMs = 61_000L,
        restStartedAtMs = 61_000L,
        analysis = noReps,
        imuSamples = emptyList(),
        hrSamples = emptyList(),
    )

    private suspend fun stored(livePeaks: List<LivePeak>?): Pair<SessionRepository, SetRecordEntity> {
        val dao = RecordingDao()
        val repository = SessionRepository(dao, StubExerciseDao())
        repository.recordSet(sessionId = 1L, orderIdx = 0, set = completedSet(livePeaks))
        return repository to dao.sets.single()
    }

    @Test
    fun `the live peaks are stored in the analysis blob and read back unchanged`() = runTest {
        val peaks = listOf(LivePeak(1, 2.36, 4.2, 1145.4, 3.6, units = 2), LivePeak(3, 1.2, units = 1))
        val (repository, row) = stored(peaks)
        assertEquals(peaks, repository.decodeAnalysis(row)?.livePeaks)
    }

    @Test
    fun `none, or an empty list, is stored as before the field existed`() = runTest {
        for (peaks in listOf(null, emptyList<LivePeak>())) {
            val (repository, row) = stored(peaks)
            assertEquals(Json.encodeToString(SetAnalysis.serializer(), noReps), row.analysisJson, "$peaks")
            assertNull(repository.decodeAnalysis(row)?.livePeaks, "$peaks")
        }
    }
}
