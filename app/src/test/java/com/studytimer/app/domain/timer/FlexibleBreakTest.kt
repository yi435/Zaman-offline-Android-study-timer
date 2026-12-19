package com.studytimer.app.domain.timer

import com.studytimer.app.domain.model.ActiveTimerState
import com.studytimer.app.domain.model.ClockSample
import com.studytimer.app.domain.model.TimerMode
import com.studytimer.app.domain.model.TimerPhase
import com.studytimer.app.domain.model.TimerPolicy
import com.studytimer.app.domain.model.TimerStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FlexibleBreakTest {
    private val engine = TimerEngine()
    private val policy = TimerPolicy()

    @Test
    fun extendingRunningPomodoroBreakMovesAlarmAndRejectsOldDelivery() {
        val queued = ActiveTimerState.initial(TimerMode.POMODORO, policy).copy(phase = TimerPhase.SHORT_BREAK)
        val started = reduce(queued, TimerCommand.Start, 0)
        val oldAlarm = started.effects.filterIsInstance<EngineEffect.ScheduleAlarm>().single()
        val extended = reduce(started.state, TimerCommand.ExtendBreak(oldAlarm.segmentId, 10), 60)
        val newAlarm = extended.effects.filterIsInstance<EngineEffect.ScheduleAlarm>().single()

        assertEquals(14 * 60_000L, engine.computeDisplay(extended.state, sample(60), policy).displayMs)
        assertEquals(oldAlarm.triggerAtElapsedMs + 10 * 60_000L, newAlarm.triggerAtElapsedMs)
        assertEquals(extended.state, reduce(extended.state, oldAlarm.asCommand(), 300).state)

        val ended = reduce(extended.state, newAlarm.asCommand(), 900)
        assertEquals(TimerPhase.FOCUS, ended.state.phase)
        assertEquals(TimerPhase.SHORT_BREAK, ended.effects.filterIsInstance<EngineEffect.ShowCompletionNotification>().single().completedPhase)
        assertTrue(ended.effects.none { it is EngineEffect.PersistDraft })
        assertEquals(5 * 60_000L, policy.shortBreakDurationMs)
    }

    @Test
    fun extensionCannotTurnAnExpiredBreakIntoAnotherBreak() {
        val focus = reduce(ActiveTimerState.initial(), TimerCommand.Start, 0).state
        val started = reduce(focus, TimerCommand.StartOpenBreak(60_000L), 30).state
        val ended = reduce(started, TimerCommand.ExtendBreak(started.segmentId!!, 1), 90)

        assertEquals(TimerPhase.STOPWATCH, ended.state.phase)
        assertTrue(ended.effects.none { it is EngineEffect.ScheduleAlarm })
        assertEquals(1, ended.effects.filterIsInstance<EngineEffect.ShowCompletionNotification>().size)
    }

    @Test
    fun untimedBreakCountsUpAcrossCheckpointsAndResumesOnlyStudyTime() {
        val focus = reduce(ActiveTimerState.initial(), TimerCommand.Start, 0).state
        val started = reduce(focus, TimerCommand.StartUntimedBreak, 90)

        assertEquals(listOf(EngineEffect.CancelAlarm), started.effects)
        val checked = reduce(started.state, TimerCommand.Reconcile, 350)
        assertTrue(checked.effects.isEmpty())
        assertEquals(300_000L, engine.computeDisplay(checked.state, sample(390), policy).displayMs)

        val paused = reduce(checked.state, TimerCommand.Pause, 390).state
        assertEquals(300_000L, engine.computeDisplay(paused, sample(450), policy).displayMs)
        val resumedBreak = reduce(paused, TimerCommand.Resume, 450)
        assertFalse(resumedBreak.effects.any { it is EngineEffect.ScheduleAlarm })
        assertEquals(330_000L, engine.computeDisplay(resumedBreak.state, sample(480), policy).displayMs)

        val resumedFocus = reduce(resumedBreak.state, TimerCommand.SkipPhase, 480)
        assertEquals(TimerStatus.RUNNING, resumedFocus.state.status)
        assertEquals(TimerPhase.STOPWATCH, resumedFocus.state.phase)
        assertEquals(100_000L, engine.computeDisplay(resumedFocus.state, sample(490), policy).displayMs)
        assertTrue(resumedFocus.effects.none { it is EngineEffect.PersistDraft || it is EngineEffect.ShowCompletionNotification })
    }

    @Test
    fun extendingPausedBreakKeepsStudyTimeAndWaitsForResumeToSchedule() {
        val study = reduce(ActiveTimerState.initial(), TimerCommand.Start, 0).state
        val started = reduce(study, TimerCommand.StartOpenBreak(60_000L), 30).state
        val paused = reduce(started, TimerCommand.Pause, 40).state
        val added = reduce(paused, TimerCommand.ExtendBreak(paused.segmentId!!, 7), 70)
        assertEquals(470_000L, added.state.remainingAtAnchorMs)
        assertEquals(30_000L, added.state.accumulatedElapsedMs)
        assertEquals(TimerStatus.PAUSED, added.state.status)
        assertTrue(added.effects.isEmpty())
        val resumed = reduce(added.state, TimerCommand.Resume, 120)
        assertEquals(sample(590).elapsedRealtimeMs, resumed.effects.filterIsInstance<EngineEffect.ScheduleAlarm>().single().triggerAtElapsedMs)
    }

    @Test
    fun invalidStaleAndUntimedExtensionsDoNotMoveTheDeadline() {
        val study = reduce(ActiveTimerState.initial(), TimerCommand.Start, 0).state
        val timed = reduce(study, TimerCommand.StartOpenBreak(60_000L), 30).state
        val untimed = reduce(study, TimerCommand.StartUntimedBreak, 30).state
        for (state in listOf(timed, untimed, study)) {
            val minutes = if (state == timed) listOf(-1, 0, 61) else listOf(10)
            for (value in minutes) {
                val result = reduce(state, TimerCommand.ExtendBreak(state.segmentId!!, value), 35)
                assertEquals(state, result.state)
                assertTrue(result.effects.isEmpty())
            }
        }
        assertEquals(timed, reduce(timed, TimerCommand.ExtendBreak("stale", 5), 35).state)
    }

    @Test
    fun aLateStudyPauseMustNotPauseTheNewBreak() {
        val auto = policy.copy(focusDurationMs = 60_000L, autoStartBreak = true)
        val start = engine.reduce(ActiveTimerState.initial(TimerMode.POMODORO, auto), TimerCommand.Start, sample(0), auto)
        val late = engine.reduce(start.state, TimerCommand.Pause, sample(61), auto)
        assertEquals(TimerPhase.SHORT_BREAK, late.state.phase)
        assertEquals(TimerStatus.RUNNING, late.state.status)
        assertTrue(late.effects.any { it is EngineEffect.ScheduleAlarm })
    }

    @Test
    fun repeatedBreaksCountOnlyTimeTakenAndExcludeStudyPauses() {
        var state = reduce(ActiveTimerState.initial(), TimerCommand.Start, 0).state
        state = reduce(state, TimerCommand.Pause, 30).state
        state = reduce(state, TimerCommand.Resume, 100).state
        state = reduce(state, TimerCommand.StartOpenBreak(60_000L), 110).state
        state = reduce(state, TimerCommand.ExtendBreak(state.segmentId!!, 5), 115).state
        state = reduce(state, TimerCommand.SkipPhase, 130).state
        state = reduce(state, TimerCommand.Resume, 180).state
        state = reduce(state, TimerCommand.StartUntimedBreak, 190).state
        state = reduce(state, TimerCommand.Reconcile, 210).state
        state = reduce(state, TimerCommand.SkipPhase, 250).state
        val finish = reduce(state, TimerCommand.FinishEarly, 260)
        val draft = finish.effects.filterIsInstance<EngineEffect.PersistDraft>().single().draft
        assertEquals(60_000L, draft.actualDurationMs)
        assertEquals(80_000L, draft.breakDurationMs)
        assertEquals(0L, finish.state.breakDurationMs)
    }

    @Test
    fun lateAlarmCountsOnlyTheRequestedBreakAndDoesNotRepeatIt() {
        val study = reduce(ActiveTimerState.initial(), TimerCommand.Start, 0).state
        val started = reduce(study, TimerCommand.StartOpenBreak(60_000L), 20)
        val alarm = started.effects.filterIsInstance<EngineEffect.ScheduleAlarm>().single().asCommand()
        val end = reduce(started.state, alarm, 120).state
        assertEquals(60_000L, end.breakDurationMs)
        val duplicate = reduce(end, alarm, 135).state
        assertEquals(end, duplicate)
        assertEquals(0L, reduce(duplicate, TimerCommand.Reset, 136).state.breakDurationMs)
    }

    @Test
    fun automaticBreakUpdatesOnlyItsOwnStudyRecord() {
        for (mode in listOf(TimerMode.POMODORO, TimerMode.CUSTOM_COUNTDOWN)) {
            val auto = policy.copy(focusDurationMs = 60_000L, customCountdownDurationMs = 60_000L, autoStartBreak = true)
            fun step(state: ActiveTimerState, command: TimerCommand, seconds: Int) = engine.reduce(state, command, sample(seconds), auto)
            val start = step(ActiveTimerState.initial(mode, auto), TimerCommand.Start, 0).state
            val started = step(start, TimerCommand.Reconcile, 65)
            val owner = started.effects.filterIsInstance<EngineEffect.PersistDraft>().single().draft.completionId
            val ended = step(started.state, TimerCommand.SkipPhase, 78)
            val credit = ended.effects.filterIsInstance<EngineEffect.RecordBreak>().single()
            assertEquals(owner, credit.completionId)
            assertEquals(18_000L, credit.durationMs)
            assertEquals(null, ended.state.breakOwnerId)
            assertTrue(step(ended.state, TimerCommand.Reconcile, 88).effects.none { it is EngineEffect.RecordBreak })
            val late = step(start, TimerCommand.Reconcile, 500)
            assertEquals(300_000L, late.effects.filterIsInstance<EngineEffect.PersistDraft>().single().draft.breakDurationMs)
        }
    }

    @Test
    fun queuedPomodoroDoesNotCountWaitingBeforeStart() {
        val start = reduce(ActiveTimerState.initial(TimerMode.POMODORO, policy), TimerCommand.Start, 0).state
        val queued = reduce(start, TimerCommand.Reconcile, 1500).state
        val running = reduce(queued, TimerCommand.Start, 1800).state
        val end = reduce(running, TimerCommand.SkipPhase, 1815)
        assertEquals(15_000L, end.effects.filterIsInstance<EngineEffect.RecordBreak>().single().durationMs)
    }

    @Test
    fun resettingPomodoroBreakRetainsItsOwnerAndExcludesWaitingTime() {
        val study = reduce(ActiveTimerState.initial(TimerMode.POMODORO, policy), TimerCommand.Start, 0).state
        val queued = reduce(study, TimerCommand.Reconcile, 1500).state
        val running = reduce(queued, TimerCommand.Start, 1510).state
        val reset = reduce(running, TimerCommand.Reset, 1520)
        assertEquals(queued.breakOwnerId, reset.state.breakOwnerId)
        val first = reset.effects.filterIsInstance<EngineEffect.RecordBreak>().single()
        assertEquals(10_000L, first.durationMs)
        val restarted = reduce(reset.state, TimerCommand.Start, 1700).state
        val second = reduce(restarted, TimerCommand.SkipPhase, 1720).effects.filterIsInstance<EngineEffect.RecordBreak>().single()
        assertEquals(first.completionId, second.completionId)
        assertEquals(20_000L, second.durationMs)
    }

    private fun reduce(state: ActiveTimerState, command: TimerCommand, seconds: Int) =
        engine.reduce(state, command, sample(seconds), policy)

    private fun sample(seconds: Int) = ClockSample(1_000L + seconds * 1_000L, 1_700_000_000_000L + seconds * 1_000L, 1)

    private fun EngineEffect.ScheduleAlarm.asCommand() = TimerCommand.AlarmFired(segmentId, generation)
}
