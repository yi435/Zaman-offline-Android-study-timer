package com.studytimer.app.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.studytimer.app.data.repository.GoalMutationResult
import com.studytimer.app.data.repository.SessionMutationResult
import com.studytimer.app.data.repository.StudyHistoryRepository
import com.studytimer.app.data.repository.SubjectMutationResult
import com.studytimer.app.domain.goals.DailyStudyTargetCalculator
import com.studytimer.app.domain.goals.DailyStudyTargetProgress
import com.studytimer.app.domain.goals.DailyTargetValidationResult
import com.studytimer.app.domain.goals.GoalDurationPreset
import com.studytimer.app.domain.goals.SubjectStudyGoal
import com.studytimer.app.domain.goals.SubjectStudyGoalCalculator
import com.studytimer.app.domain.goals.SubjectStudyGoalProgress
import com.studytimer.app.domain.learning.WeeklyGoalInput
import com.studytimer.app.domain.learning.WeeklyGoalProgress
import com.studytimer.app.domain.learning.WeeklyGoalProgressCalculator
import com.studytimer.app.domain.model.StudySession
import com.studytimer.app.domain.model.Subject
import com.studytimer.app.domain.stats.StatsPeriodMode
import com.studytimer.app.domain.stats.StatsRange
import com.studytimer.app.domain.stats.StudyStatisticsCalculator
import com.studytimer.app.domain.stats.StudyStatisticsSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.ZoneId

private data class ClockContext(
    val wallClockMs: Long,
    val zoneId: ZoneId,
)

data class HistoryUiState(
    val sessions: List<StudySession> = emptyList(),
    val subjects: List<Subject> = emptyList(),
    val subjectsById: Map<String, Subject> = emptyMap(),
    val lastSelectedSubjectId: String? = null,
    val selectedRange: StatsRange = StatsRange.THIS_WEEK,
    val statsPeriodMode: StatsPeriodMode = StatsPeriodMode.ROLLING,
    val stats: StudyStatisticsSnapshot = StudyStatisticsCalculator.calculate(
        sessions = emptyList(),
        subjects = emptyList(),
        range = StatsRange.THIS_WEEK,
        nowWallMs = System.currentTimeMillis(),
        zoneId = ZoneId.systemDefault(),
        periodMode = StatsPeriodMode.ROLLING,
    ),
    val subjectGoals: List<SubjectStudyGoalProgress> = emptyList(),
    val dailyStudyTargetMinutes: Int? = null,
    val dailyTargetProgress: DailyStudyTargetProgress? = null,
    val studyStreak: Int? = null,
    val weeklyGoalProgress: WeeklyGoalProgress = WeeklyGoalProgress.NotImplemented(0),
)

class HistoryViewModel(
    private val repository: StudyHistoryRepository,
    private val weeklyGoalCalculator: WeeklyGoalProgressCalculator,
) : ViewModel() {

    private val selectedRangeFlow = MutableStateFlow(StatsRange.THIS_WEEK)
    private val clockContextFlow = MutableStateFlow(currentClockContext())

    private data class GoalsRangeContext(
        val goals: List<SubjectStudyGoal>,
        val dailyTargetMinutes: Int?,
        val statsPeriodMode: StatsPeriodMode,
        val range: StatsRange,
        val clockCtx: ClockContext,
        val showStudyStreak: Boolean = false,
    )

    private val goalsAndRangeFlow = combine(
        repository.subjectGoalsFlow,
        repository.dailyStudyTargetMinutesFlow,
        repository.statsPeriodModeFlow,
        selectedRangeFlow,
        clockContextFlow,
    ) { goals, dailyTarget, periodMode, range, clockCtx ->
        GoalsRangeContext(goals, dailyTarget, periodMode, range, clockCtx)
    }.combine(repository.showStudyStreakFlow) { context, show ->
        context.copy(showStudyStreak = show)
    }

    val uiState: StateFlow<HistoryUiState> = combine(
        repository.sessionsFlow,
        repository.subjectsFlow,
        repository.lastSelectedSubjectIdFlow,
        goalsAndRangeFlow,
    ) { sessions, subjects, lastSubjectId, ctx ->
        val goals: List<SubjectStudyGoal> = ctx.goals
        val dailyTargetMinutes: Int? = ctx.dailyTargetMinutes
        val periodMode: StatsPeriodMode = ctx.statsPeriodMode
        val range: StatsRange = ctx.range
        val clockCtx: ClockContext = currentClockContext()

        val stats = StudyStatisticsCalculator.calculate(
            sessions = sessions,
            subjects = subjects,
            range = range,
            nowWallMs = clockCtx.wallClockMs,
            zoneId = clockCtx.zoneId,
            periodMode = periodMode,
        )
        val evaluatedGoals = SubjectStudyGoalCalculator.evaluate(
            goals = goals,
            sessions = sessions,
            subjects = subjects,
            nowWallMs = clockCtx.wallClockMs,
            zoneId = clockCtx.zoneId,
        )
        val goalProgress = weeklyGoalCalculator.calculate(
            WeeklyGoalInput(
                actualWeeklyMinutes = stats.thisWeekActualMinutes,
                targetWeeklyMinutes = DEFAULT_WEEKLY_GOAL_MINUTES,
            )
        )
        val dailyProgress = DailyStudyTargetCalculator.calculate(
            targetMinutes = dailyTargetMinutes,
            sessions = sessions,
            nowWallMs = clockCtx.wallClockMs,
            zoneId = clockCtx.zoneId,
        )
        HistoryUiState(
            sessions = sessions,
            subjects = subjects,
            subjectsById = subjects.associateBy { it.id },
            lastSelectedSubjectId = lastSubjectId,
            selectedRange = range,
            statsPeriodMode = periodMode,
            stats = stats,
            subjectGoals = evaluatedGoals,
            dailyStudyTargetMinutes = dailyTargetMinutes,
            dailyTargetProgress = dailyProgress,
            studyStreak = dailyTargetMinutes?.takeIf { ctx.showStudyStreak }?.let { target ->
                DailyStudyTargetCalculator.currentStreak(target, sessions, clockCtx.wallClockMs, clockCtx.zoneId)
            },
            weeklyGoalProgress = goalProgress,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HistoryUiState(),
    )

    fun selectRange(range: StatsRange) {
        refreshClockContext()
        selectedRangeFlow.value = range
    }

    fun refreshClockContext() {
        clockContextFlow.value = currentClockContext()
    }

    private fun currentClockContext(): ClockContext = ClockContext(
        wallClockMs = repository.clockProvider.sample().wallClockMs,
        zoneId = ZoneId.systemDefault(),
    )

    fun addSubject(rawName: String, onResult: (SubjectMutationResult) -> Unit) {
        viewModelScope.launch {
            onResult(repository.addSubject(rawName))
        }
    }

    fun renameSubject(subjectId: String, rawName: String, onResult: (SubjectMutationResult) -> Unit) {
        viewModelScope.launch {
            onResult(repository.renameSubject(subjectId, rawName))
        }
    }

    fun countSessionsForSubject(subjectId: String, onCount: (Int) -> Unit) {
        viewModelScope.launch {
            onCount(repository.countSessionsForSubject(subjectId))
        }
    }

    fun deleteSubject(subjectId: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deleteSubject(subjectId)
            onDone()
        }
    }

    fun addSubjectGoal(
        subjectId: String?,
        hoursText: String,
        minutesText: String,
        durationPreset: GoalDurationPreset,
        customDaysText: String,
        onResult: (GoalMutationResult) -> Unit,
    ) {
        viewModelScope.launch {
            refreshClockContext()
            onResult(
                repository.addSubjectGoal(
                    subjectId = subjectId,
                    hoursText = hoursText,
                    minutesText = minutesText,
                    durationPreset = durationPreset,
                    customDaysText = customDaysText,
                )
            )
        }
    }

    fun updateSubjectGoal(
        goalId: String,
        subjectId: String?,
        hoursText: String,
        minutesText: String,
        durationPreset: GoalDurationPreset,
        customDaysText: String,
        onResult: (GoalMutationResult) -> Unit,
    ) {
        viewModelScope.launch {
            refreshClockContext()
            onResult(
                repository.updateSubjectGoal(
                    goalId = goalId,
                    subjectId = subjectId,
                    hoursText = hoursText,
                    minutesText = minutesText,
                    durationPreset = durationPreset,
                    customDaysText = customDaysText,
                )
            )
        }
    }

    fun saveDailyStudyTarget(
        hoursText: String,
        minutesText: String,
        onResult: (DailyTargetValidationResult) -> Unit,
    ) {
        val result = DailyStudyTargetCalculator.validateTargetMinutes(hoursText, minutesText)
        if (result is DailyTargetValidationResult.Valid) {
            viewModelScope.launch {
                refreshClockContext()
                repository.setDailyStudyTargetMinutes(result.targetMinutes)
                onResult(result)
            }
        } else {
            onResult(result)
        }
    }

    fun clearDailyStudyTarget(onDone: () -> Unit = {}) {
        viewModelScope.launch {
            refreshClockContext()
            repository.setDailyStudyTargetMinutes(null)
            onDone()
        }
    }

    fun deleteSubjectGoal(goalId: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            refreshClockContext()
            repository.deleteSubjectGoal(goalId)
            onDone()
        }
    }

    fun addManualSession(
        durationMinutesText: String,
        dateIso: String,
        timeHm: String,
        subjectId: String?,
        topic: String,
        notes: String,
        onResult: (SessionMutationResult) -> Unit,
    ) {
        viewModelScope.launch {
            refreshClockContext()
            onResult(
                repository.addManualSession(
                    durationMinutesText = durationMinutesText,
                    dateIso = dateIso,
                    timeHm = timeHm,
                    subjectId = subjectId,
                    topic = topic,
                    notes = notes,
                )
            )
        }
    }

    fun updateSession(
        sessionId: String,
        newDurationMinutesText: String?,
        newDateIso: String?,
        newTimeHm: String?,
        subjectId: String?,
        topic: String,
        notes: String,
        onResult: (SessionMutationResult) -> Unit,
    ) {
        viewModelScope.launch {
            refreshClockContext()
            onResult(
                repository.updateSession(
                    sessionId = sessionId,
                    newDurationMinutesText = newDurationMinutesText,
                    newDateIso = newDateIso,
                    newTimeHm = newTimeHm,
                    subjectId = subjectId,
                    topic = topic,
                    notes = notes,
                )
            )
        }
    }

    fun deleteSession(sessionId: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            refreshClockContext()
            repository.deleteSession(sessionId)
            onDone()
        }
    }

    companion object {
        private const val DEFAULT_WEEKLY_GOAL_MINUTES = 300

        fun factory(
            repository: StudyHistoryRepository,
            weeklyGoalCalculator: WeeklyGoalProgressCalculator,
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    HistoryViewModel(
                        repository = repository,
                        weeklyGoalCalculator = weeklyGoalCalculator,
                    ) as T
            }
    }
}
