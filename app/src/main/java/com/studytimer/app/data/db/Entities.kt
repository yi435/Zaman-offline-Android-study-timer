package com.studytimer.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.studytimer.app.domain.model.ActiveTimerState
import com.studytimer.app.domain.model.CompletionDraft
import com.studytimer.app.domain.model.CompletionStatus
import com.studytimer.app.domain.model.RecoveryNotice
import com.studytimer.app.domain.model.StudySession
import com.studytimer.app.domain.model.Subject
import com.studytimer.app.domain.model.TimerMode
import com.studytimer.app.domain.model.TimerPhase
import com.studytimer.app.domain.model.TimerStatus

@Entity(tableName = "active_timer_state")
data class ActiveTimerStateEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    val mode: String,
    val phase: String,
    val status: String,
    val segmentId: String?,
    val generation: Long,
    val plannedDurationMs: Long,
    val remainingAtAnchorMs: Long,
    val accumulatedElapsedMs: Long,
    val anchorElapsedRealtimeMs: Long,
    val anchorWallClockMs: Long,
    val anchorBootCount: Int?,
    val startedWallClockMs: Long?,
    val completedFocusCountInCycle: Int,
    val recoveryNotice: String,
    val breakOwnerId: String? = null,
    @ColumnInfo(defaultValue = "0") val breakDurationMs: Long = 0L,
) {
    fun toDomain(): ActiveTimerState = ActiveTimerState(
        mode = TimerMode.valueOf(mode),
        phase = TimerPhase.valueOf(phase),
        status = TimerStatus.valueOf(status),
        segmentId = segmentId,
        generation = generation,
        plannedDurationMs = plannedDurationMs,
        remainingAtAnchorMs = remainingAtAnchorMs,
        accumulatedElapsedMs = accumulatedElapsedMs,
        breakDurationMs = breakDurationMs,
        breakOwnerId = breakOwnerId,
        anchorElapsedRealtimeMs = anchorElapsedRealtimeMs,
        anchorWallClockMs = anchorWallClockMs,
        anchorBootCount = anchorBootCount,
        startedWallClockMs = startedWallClockMs,
        completedFocusCountInCycle = completedFocusCountInCycle,
        recoveryNotice = RecoveryNotice.valueOf(recoveryNotice),
    )

    companion object {
        const val SINGLETON_ID = 1

        fun fromDomain(state: ActiveTimerState): ActiveTimerStateEntity = ActiveTimerStateEntity(
            id = SINGLETON_ID,
            mode = state.mode.name,
            phase = state.phase.name,
            status = state.status.name,
            segmentId = state.segmentId,
            generation = state.generation,
            plannedDurationMs = state.plannedDurationMs,
            remainingAtAnchorMs = state.remainingAtAnchorMs,
            accumulatedElapsedMs = state.accumulatedElapsedMs,
            breakDurationMs = state.breakDurationMs,
            breakOwnerId = state.breakOwnerId,
            anchorElapsedRealtimeMs = state.anchorElapsedRealtimeMs,
            anchorWallClockMs = state.anchorWallClockMs,
            anchorBootCount = state.anchorBootCount,
            startedWallClockMs = state.startedWallClockMs,
            completedFocusCountInCycle = state.completedFocusCountInCycle,
            recoveryNotice = state.recoveryNotice.name,
        )
    }
}

@Entity(tableName = "completion_drafts")
data class CompletionDraftEntity(
    @PrimaryKey val completionId: String,
    val mode: String,
    val phase: String,
    val completionStatus: String,
    val startedAtWallMs: Long,
    val endedAtWallMs: Long,
    val plannedDurationMs: Long,
    val actualDurationMs: Long,
    @ColumnInfo(defaultValue = "0") val breakDurationMs: Long = 0L,
    val createdAtWallMs: Long,
) {
    fun toDomain(): CompletionDraft = CompletionDraft(
        completionId = completionId,
        mode = TimerMode.valueOf(mode),
        phase = TimerPhase.valueOf(phase),
        completionStatus = CompletionStatus.valueOf(completionStatus),
        startedAtWallMs = startedAtWallMs,
        endedAtWallMs = endedAtWallMs,
        plannedDurationMs = plannedDurationMs,
        actualDurationMs = actualDurationMs,
        breakDurationMs = breakDurationMs,
        createdAtWallMs = createdAtWallMs,
    )

    companion object {
        fun fromDomain(draft: CompletionDraft): CompletionDraftEntity = CompletionDraftEntity(
            completionId = draft.completionId,
            mode = draft.mode.name,
            phase = draft.phase.name,
            completionStatus = draft.completionStatus.name,
            startedAtWallMs = draft.startedAtWallMs,
            endedAtWallMs = draft.endedAtWallMs,
            plannedDurationMs = draft.plannedDurationMs,
            actualDurationMs = draft.actualDurationMs,
            breakDurationMs = draft.breakDurationMs,
            createdAtWallMs = draft.createdAtWallMs,
        )
    }
}

@Entity(
    tableName = "subjects",
    indices = [Index(value = ["name"], unique = true)],
)
data class SubjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val colorHex: Long,
    val createdAtWallMs: Long,
) {
    fun toDomain(): Subject = Subject(
        id = id,
        name = name,
        colorHex = colorHex,
        createdAtWallMs = createdAtWallMs,
    )

    companion object {
        fun fromDomain(subject: Subject): SubjectEntity = SubjectEntity(
            id = subject.id,
            name = subject.name,
            colorHex = subject.colorHex,
            createdAtWallMs = subject.createdAtWallMs,
        )
    }
}

@Entity(
    tableName = "study_sessions",
    foreignKeys = [
        ForeignKey(
            entity = SubjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["subjectId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["subjectId"]),
        Index(value = ["endedAtWallMs"]),
    ],
)
data class StudySessionEntity(
    @PrimaryKey val id: String,
    val mode: String,
    val completionStatus: String,
    val startedAtWallMs: Long,
    val endedAtWallMs: Long,
    val plannedDurationMs: Long,
    val durationMs: Long,
    val subjectId: String?,
    val topic: String?,
    val notes: String?,
    val isManualEntry: Boolean,
    @ColumnInfo(defaultValue = "0") val breakDurationMs: Long = 0L,
) {
    fun toDomain(): StudySession = StudySession(
        id = id,
        mode = TimerMode.valueOf(mode),
        completionStatus = CompletionStatus.valueOf(completionStatus),
        startedAtWallMs = startedAtWallMs,
        endedAtWallMs = endedAtWallMs,
        plannedDurationMs = plannedDurationMs,
        durationMs = durationMs,
        subjectId = subjectId,
        topic = topic,
        notes = notes,
        isManualEntry = isManualEntry,
        breakDurationMs = breakDurationMs,
    )

    companion object {
        fun fromDomain(session: StudySession): StudySessionEntity = StudySessionEntity(
            id = session.id,
            mode = session.mode.name,
            completionStatus = session.completionStatus.name,
            startedAtWallMs = session.startedAtWallMs,
            endedAtWallMs = session.endedAtWallMs,
            plannedDurationMs = session.plannedDurationMs,
            durationMs = session.durationMs,
            subjectId = session.subjectId,
            topic = session.topic,
            notes = session.notes,
            isManualEntry = session.isManualEntry,
            breakDurationMs = session.breakDurationMs,
        )
    }
}
