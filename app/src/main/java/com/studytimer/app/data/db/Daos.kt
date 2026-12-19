package com.studytimer.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ActiveTimerDao {
    @Query("SELECT * FROM active_timer_state WHERE id = 1 LIMIT 1")
    fun observe(): Flow<ActiveTimerStateEntity?>

    @Query("SELECT * FROM active_timer_state WHERE id = 1 LIMIT 1")
    suspend fun get(): ActiveTimerStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ActiveTimerStateEntity)
}

@Dao
interface CompletionDraftDao {
    @Query("SELECT * FROM completion_drafts ORDER BY createdAtWallMs DESC")
    fun observeAll(): Flow<List<CompletionDraftEntity>>

    @Query("SELECT * FROM completion_drafts WHERE completionId = :completionId LIMIT 1")
    suspend fun getById(completionId: String): CompletionDraftEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entity: CompletionDraftEntity): Long

    @Query("UPDATE completion_drafts SET breakDurationMs = breakDurationMs + :durationMs WHERE completionId = :completionId")
    suspend fun addBreakTime(completionId: String, durationMs: Long): Int

    @Query("DELETE FROM completion_drafts WHERE completionId = :completionId")
    suspend fun deleteById(completionId: String): Int

    @Query("DELETE FROM completion_drafts")
    suspend fun deleteAll(): Int
}

@Dao
interface StudySessionDao {
    @Query("SELECT * FROM study_sessions ORDER BY endedAtWallMs DESC")
    fun observeAll(): Flow<List<StudySessionEntity>>

    @Query("SELECT * FROM study_sessions WHERE endedAtWallMs >= :startWallMs AND endedAtWallMs < :endWallMs ORDER BY endedAtWallMs DESC")
    fun observeInRange(startWallMs: Long, endWallMs: Long): Flow<List<StudySessionEntity>>

    @Query("SELECT * FROM study_sessions WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): StudySessionEntity?

    @Query("SELECT COUNT(*) FROM study_sessions WHERE subjectId = :subjectId")
    suspend fun countBySubjectId(subjectId: String): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entity: StudySessionEntity): Long

    @Update
    suspend fun update(entity: StudySessionEntity): Int

    @Query("SELECT * FROM study_sessions ORDER BY endedAtWallMs DESC")
    suspend fun getAll(): List<StudySessionEntity>

    @Query("UPDATE study_sessions SET breakDurationMs = breakDurationMs + :durationMs WHERE id = :id")
    suspend fun addBreakTime(id: String, durationMs: Long): Int

    @Query("DELETE FROM study_sessions WHERE id = :id")
    suspend fun deleteById(id: String): Int

    @Query("DELETE FROM study_sessions")
    suspend fun deleteAll(): Int
}

@Dao
interface SubjectDao {
    @Query("SELECT * FROM subjects ORDER BY name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<SubjectEntity>>

    @Query("SELECT * FROM subjects ORDER BY name COLLATE NOCASE ASC")
    suspend fun getAll(): List<SubjectEntity>

    @Query("SELECT * FROM subjects WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): SubjectEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: SubjectEntity)

    @Query("UPDATE subjects SET name = :name WHERE id = :id")
    suspend fun rename(id: String, name: String): Int

    @Query("DELETE FROM subjects WHERE id = :id")
    suspend fun deleteById(id: String): Int

    @Query("DELETE FROM subjects")
    suspend fun deleteAll(): Int
}
