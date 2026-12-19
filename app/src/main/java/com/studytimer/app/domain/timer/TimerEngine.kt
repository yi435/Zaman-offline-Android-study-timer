package com.studytimer.app.domain.timer

import com.studytimer.app.domain.model.ActiveTimerState
import com.studytimer.app.domain.model.ClockSample
import com.studytimer.app.domain.model.CompletionDraft
import com.studytimer.app.domain.model.CompletionStatus
import com.studytimer.app.domain.model.OneSessionOverride
import com.studytimer.app.domain.model.OneSessionStage
import com.studytimer.app.domain.model.RecoveryNotice
import com.studytimer.app.domain.model.TimerMode
import com.studytimer.app.domain.model.TimerPhase
import com.studytimer.app.domain.model.TimerPolicy
import com.studytimer.app.domain.model.TimerStatus
import com.studytimer.app.domain.model.isBreak
import java.util.UUID

sealed interface TimerCommand {
    data object Start : TimerCommand
    data object Pause : TimerCommand
    data class PauseTargeted(val expectedTarget: TimerActionTarget) : TimerCommand
    data object Resume : TimerCommand
    data class ResumeTargeted(val expectedTarget: TimerActionTarget) : TimerCommand
    data object Reset : TimerCommand
    data object FinishEarly : TimerCommand
    data class FinishStudy(val expectedTarget: TimerActionTarget) : TimerCommand
    data object SkipPhase : TimerCommand
    data object StopCycle : TimerCommand
    data class SelectMode(val mode: TimerMode) : TimerCommand
    data class ApplyPolicyToIdle(val policy: TimerPolicy) : TimerCommand
    data object Reconcile : TimerCommand
    data class AlarmFired(val segmentId: String, val generation: Long) : TimerCommand
    data class StartOpenBreak(val durationMs: Long) : TimerCommand
    data object StartUntimedBreak : TimerCommand
    data class ExtendBreak(val segmentId: String, val minutes: Int) : TimerCommand
    data object DismissRecoveryNotice : TimerCommand
}

sealed interface EngineEffect {
    data class ScheduleAlarm(
        val triggerAtElapsedMs: Long,
        val segmentId: String,
        val generation: Long,
    ) : EngineEffect

    data object CancelAlarm : EngineEffect

    data class PersistDraft(val draft: CompletionDraft) : EngineEffect
    data class RecordBreak(val completionId: String, val durationMs: Long) : EngineEffect

    data class ShowCompletionNotification(
        val completedPhase: TimerPhase,
        val nextPhase: TimerPhase?,
        val completionId: String,
    ) : EngineEffect
}

data class EngineResult(
    val state: ActiveTimerState,
    val effects: List<EngineEffect>,
)

data class SessionEngineResult(
    val state: ActiveTimerState,
    val effects: List<EngineEffect>,
    val nextOverride: OneSessionOverride?,
)

data class TimerDisplayState(
    val mode: TimerMode,
    val phase: TimerPhase,
    val status: TimerStatus,
    val displayMs: Long,
    val progress: Float,
    val completedFocusCountInCycle: Int,
    val longBreakInterval: Int,
    val recoveryNotice: RecoveryNotice,
    val isUntimedBreak: Boolean = false,
)

/**
 * Pure Kotlin timer state machine with zero Android framework dependencies.
 * All time calculations accept explicit [ClockSample] inputs for deterministic testing.
 */
class TimerEngine(
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    /**
     * Pure coordinator combining [reduce] with the bounded lifecycle of a mode-scoped
     * [OneSessionOverride]:
     * - Countdown override: applies to one Countdown run, then clears on completion, finish early,
     *   reset, or mode switch.
     * - Pomodoro override: applies to one Focus block plus its immediate break (if reached), then
     *   clears so the next Focus (including `autoStartNextFocus`) uses [savedPolicy]. Also clears
     *   on finish early, skip break, reset, stop cycle, or mode switch.
     * - Never mutates an already running or paused segment.
     */
    fun reduceWithSessionOverride(
        state: ActiveTimerState,
        command: TimerCommand,
        sample: ClockSample,
        savedPolicy: TimerPolicy,
        currentOverride: OneSessionOverride?,
    ): SessionEngineResult {
        val switchingModeWhileIdle = command is TimerCommand.SelectMode &&
            state.status == TimerStatus.IDLE &&
            command.mode != state.mode
        val activeOverride = if (switchingModeWhileIdle) {
            null
        } else {
            currentOverride?.takeIf { it.mode == state.mode }
        }

        val effectivePolicy = when (activeOverride?.mode) {
            TimerMode.POMODORO -> savedPolicy.copy(
                focusDurationMs = activeOverride.config.focusMinutes * 60_000L,
                shortBreakDurationMs = activeOverride.config.shortBreakMinutes * 60_000L,
                longBreakDurationMs = activeOverride.config.longBreakMinutes * 60_000L,
                longBreakInterval = activeOverride.config.longBreakInterval,
            )
            TimerMode.CUSTOM_COUNTDOWN -> savedPolicy.copy(
                customCountdownDurationMs = activeOverride.config.customCountdownMinutes * 60_000L,
            )
            else -> savedPolicy
        }
        val preserveArmedCountdownForNext = activeOverride != null &&
            activeOverride.mode == TimerMode.CUSTOM_COUNTDOWN &&
            activeOverride.stage == OneSessionStage.ARMED &&
            state.status != TimerStatus.IDLE

        val postSessionPolicy = if (activeOverride != null && !preserveArmedCountdownForNext) {
            savedPolicy
        } else {
            effectivePolicy
        }

        val engineResult = reduce(
            state = state,
            command = command,
            sample = sample,
            policy = effectivePolicy,
            postSessionFallbackPolicy = postSessionPolicy,
        )

        val nextOverride = resolveNextOverride(
            prevState = state,
            nextState = engineResult.state,
            effects = engineResult.effects,
            command = command,
            currentOverride = currentOverride,
            activeOverride = activeOverride,
        )

        return SessionEngineResult(
            state = engineResult.state,
            effects = engineResult.effects,
            nextOverride = nextOverride,
        )
    }

    private fun resolveNextOverride(
        prevState: ActiveTimerState,
        nextState: ActiveTimerState,
        effects: List<EngineEffect>,
        command: TimerCommand,
        currentOverride: OneSessionOverride?,
        activeOverride: OneSessionOverride?,
    ): OneSessionOverride? {
        if (currentOverride == null) return null
        if (command is TimerCommand.StopCycle) return null
        if (command is TimerCommand.SelectMode) {
            return if (prevState.status == TimerStatus.IDLE && command.mode != prevState.mode) {
                null
            } else {
                currentOverride
            }
        }
        // Any override targeting another mode cannot apply and is cleared cleanly.
        if (activeOverride == null || activeOverride.mode != nextState.mode) {
            return null
        }

        return when (activeOverride.mode) {
            TimerMode.CUSTOM_COUNTDOWN -> when (command) {
                TimerCommand.Reset -> null
                TimerCommand.FinishEarly, is TimerCommand.FinishStudy ->
                    if (nextState == prevState && effects.isEmpty()) activeOverride else null
                TimerCommand.Start -> if (prevState.status == TimerStatus.IDLE && nextState.status == TimerStatus.RUNNING) {
                    activeOverride.copy(stage = OneSessionStage.FOCUS_RUNNING)
                } else {
                    activeOverride
                }
                else -> {
                    val countdownCompleted = prevState.phase == TimerPhase.CUSTOM_COUNTDOWN &&
                        effects.any { it is EngineEffect.PersistDraft }
                    if (countdownCompleted && activeOverride.stage == OneSessionStage.FOCUS_RUNNING) {
                        null
                    } else {
                        activeOverride
                    }
                }
            }

            TimerMode.POMODORO -> when (command) {
                TimerCommand.Reset -> null
                TimerCommand.FinishEarly, is TimerCommand.FinishStudy -> when {
                    nextState == prevState && effects.isEmpty() -> activeOverride
                    prevState.phase == TimerPhase.FOCUS &&
                        (nextState.phase == TimerPhase.SHORT_BREAK || nextState.phase == TimerPhase.LONG_BREAK) ->
                        // Reconciled natural completion into immediate break -> preserve override for this break!
                        activeOverride.copy(stage = OneSessionStage.BREAK_QUEUED)
                    prevState.phase == TimerPhase.FOCUS -> null
                    prevState.phase == TimerPhase.SHORT_BREAK || prevState.phase == TimerPhase.LONG_BREAK -> null
                    else -> activeOverride
                }
                TimerCommand.SkipPhase -> if (prevState.phase == TimerPhase.SHORT_BREAK || prevState.phase == TimerPhase.LONG_BREAK) {
                    null
                } else {
                    activeOverride
                }
                TimerCommand.Start -> if (prevState.status == TimerStatus.IDLE && nextState.status == TimerStatus.RUNNING) {
                    when (prevState.phase) {
                        TimerPhase.FOCUS -> activeOverride.copy(stage = OneSessionStage.FOCUS_RUNNING)
                        TimerPhase.SHORT_BREAK, TimerPhase.LONG_BREAK -> activeOverride.copy(stage = OneSessionStage.BREAK_QUEUED)
                        else -> activeOverride
                    }
                } else {
                    activeOverride
                }
                else -> {
                    val focusCompleted = prevState.phase == TimerPhase.FOCUS &&
                        effects.any { it is EngineEffect.PersistDraft }
                    val breakCompleted = (prevState.phase == TimerPhase.SHORT_BREAK || prevState.phase == TimerPhase.LONG_BREAK) &&
                        nextState.phase == TimerPhase.FOCUS
                    when {
                        breakCompleted -> null
                        focusCompleted && (nextState.phase == TimerPhase.SHORT_BREAK || nextState.phase == TimerPhase.LONG_BREAK) ->
                            activeOverride.copy(stage = OneSessionStage.BREAK_QUEUED)
                        focusCompleted && nextState.phase == TimerPhase.FOCUS ->
                            // Delayed overrun past an auto-started break consumed both focus and its break.
                            null
                        else -> activeOverride
                    }
                }
            }

            TimerMode.STOPWATCH -> null
        }
    }

    fun reduce(
        state: ActiveTimerState,
        command: TimerCommand,
        sample: ClockSample,
        policy: TimerPolicy,
        postSessionFallbackPolicy: TimerPolicy = policy,
    ): EngineResult {
        val result = transition(state, command, sample, policy, postSessionFallbackPolicy)
        if (!state.phase.isBreak() || state.status == TimerStatus.IDLE) return result
        // Resetting a Pomodoro break queues the same break again. Credit the elapsed
        // part now and keep its study record linked when the clock restarts.
        if (result.state.phase.isBreak() && command != TimerCommand.Reset) return result

        // Count only the part actually taken. The display already handles pause, extensions,
        // reboot and late alarms. Wall-clock gaps also include pauses and are not break time.
        val displayed = computeDisplay(state, sample, policy).displayMs
        val taken = if (state.isUntimedBreak) displayed else (state.plannedDurationMs - displayed).coerceAtLeast(0L)
        if (state.mode == TimerMode.STOPWATCH) {
            if (result.state.status == TimerStatus.IDLE) return result
            return result.copy(state = result.state.copy(breakDurationMs = state.breakDurationMs + taken))
        }
        val owner = state.breakOwnerId ?: return result
        return result.copy(
            state = result.state.copy(breakOwnerId = owner.takeIf { result.state.phase.isBreak() }),
            effects = if (taken > 0) result.effects + EngineEffect.RecordBreak(owner, taken) else result.effects,
        )
    }

    private fun transition(
        state: ActiveTimerState,
        command: TimerCommand,
        sample: ClockSample,
        policy: TimerPolicy,
        postSessionFallbackPolicy: TimerPolicy,
    ): EngineResult = when (command) {
        TimerCommand.Start -> handleStart(state, sample, policy)
        TimerCommand.Pause -> handlePause(state, sample, policy, postSessionFallbackPolicy)
        is TimerCommand.PauseTargeted -> {
            if (state.status == TimerStatus.RUNNING && !state.phase.isBreak() && command.expectedTarget.matches(state)) {
                handlePause(state, sample, policy, postSessionFallbackPolicy)
            } else {
                EngineResult(state, emptyList())
            }
        }
        TimerCommand.Resume -> handleResume(state, sample, policy, postSessionFallbackPolicy)
        is TimerCommand.ResumeTargeted -> {
            if (state.status == TimerStatus.PAUSED && command.expectedTarget.matches(state)) {
                handleResume(state, sample, policy, postSessionFallbackPolicy)
            } else {
                EngineResult(state, emptyList())
            }
        }
        TimerCommand.Reset -> handleReset(state, postSessionFallbackPolicy)
        TimerCommand.FinishEarly -> handleFinishEarly(state, sample, policy, postSessionFallbackPolicy)
        is TimerCommand.FinishStudy -> handleFinishStudy(state, command.expectedTarget, sample, policy, postSessionFallbackPolicy)
        TimerCommand.SkipPhase -> handleSkipPhase(state, sample, postSessionFallbackPolicy)
        TimerCommand.StopCycle -> handleStopCycle(state, postSessionFallbackPolicy)
        is TimerCommand.SelectMode -> handleSelectMode(state, command.mode, postSessionFallbackPolicy)
        is TimerCommand.ApplyPolicyToIdle -> handleApplyPolicyToIdle(state, command.policy)
        TimerCommand.Reconcile -> handleReconcile(state, sample, policy, fromAlarm = false, postSessionFallbackPolicy = postSessionFallbackPolicy)
        is TimerCommand.AlarmFired -> handleAlarmFired(state, command.segmentId, command.generation, sample, policy, postSessionFallbackPolicy)
        is TimerCommand.StartOpenBreak -> handleStartOpenBreak(state, command.durationMs, sample, policy)
        TimerCommand.StartUntimedBreak -> handleStartOpenBreak(state, 0L, sample, policy)
        is TimerCommand.ExtendBreak ->
            handleExtendBreak(state, command, sample, policy, postSessionFallbackPolicy)
        TimerCommand.DismissRecoveryNotice -> EngineResult(
            state = state.copy(recoveryNotice = RecoveryNotice.NONE),
            effects = emptyList(),
        )
    }

    fun computeDisplay(
        state: ActiveTimerState,
        sample: ClockSample,
        policy: TimerPolicy,
    ): TimerDisplayState {
        val displayMs: Long
        val progress: Float
        when (state.status) {
            TimerStatus.IDLE -> {
                if (state.phase == TimerPhase.STOPWATCH) {
                    displayMs = 0L
                    progress = 0f
                } else {
                    // Always reflect the current effective policy when IDLE so UI label and Start agree.
                    val effectivePlanned = policy.durationFor(state.phase).coerceAtLeast(1L)
                    displayMs = effectivePlanned
                    progress = 0f
                }
            }

            TimerStatus.PAUSED -> {
                if (state.phase == TimerPhase.STOPWATCH) {
                    displayMs = state.accumulatedElapsedMs.coerceAtLeast(0L)
                    progress = 0f
                } else if (state.isUntimedBreak) {
                    displayMs = state.remainingAtAnchorMs
                    progress = 0f
                } else {
                    val planned = state.plannedDurationMs.coerceAtLeast(1L)
                    displayMs = state.remainingAtAnchorMs.coerceIn(0L, planned)
                    progress = 1f - (displayMs.toFloat() / planned.toFloat())
                }
            }

            TimerStatus.RUNNING -> {
                val delta = resolveElapsedDelta(state, sample)
                if (state.phase == TimerPhase.STOPWATCH) {
                    displayMs = when (delta) {
                        is DeltaResolution.Valid -> state.accumulatedElapsedMs + delta.deltaMs
                        DeltaResolution.BackwardClockSkew -> state.accumulatedElapsedMs
                    }
                    progress = 0f
                } else if (state.isUntimedBreak) {
                    displayMs = state.remainingAtAnchorMs + ((delta as? DeltaResolution.Valid)?.deltaMs ?: 0L)
                    progress = 0f
                } else {
                    val planned = state.plannedDurationMs.coerceAtLeast(1L)
                    displayMs = when (delta) {
                        is DeltaResolution.Valid -> (state.remainingAtAnchorMs - delta.deltaMs).coerceIn(0L, state.remainingAtAnchorMs)
                        DeltaResolution.BackwardClockSkew -> state.remainingAtAnchorMs
                    }
                    progress = 1f - (displayMs.toFloat() / planned.toFloat())
                }
            }
        }

        return TimerDisplayState(
            mode = state.mode,
            phase = state.phase,
            status = state.status,
            displayMs = displayMs,
            progress = progress.coerceIn(0f, 1f),
            completedFocusCountInCycle = state.completedFocusCountInCycle,
            longBreakInterval = policy.longBreakInterval.coerceAtLeast(1),
            recoveryNotice = state.recoveryNotice,
            isUntimedBreak = state.isUntimedBreak,
        )
    }

    private fun handleStart(
        state: ActiveTimerState,
        sample: ClockSample,
        policy: TimerPolicy,
    ): EngineResult {
        if (state.status == TimerStatus.RUNNING) {
            return handleReconcile(state, sample, policy, fromAlarm = false)
        }
        if (state.status == TimerStatus.PAUSED) {
            return handleResume(state, sample, policy)
        }

        val planned = policy.durationFor(state.phase)
        val segmentId = idGenerator()
        val nextGen = state.generation + 1L
        val nextState = state.copy(
            status = TimerStatus.RUNNING,
            segmentId = segmentId,
            generation = nextGen,
            plannedDurationMs = planned,
            remainingAtAnchorMs = planned,
            accumulatedElapsedMs = 0L,
            anchorElapsedRealtimeMs = sample.elapsedRealtimeMs,
            anchorWallClockMs = sample.wallClockMs,
            anchorBootCount = sample.bootCount,
            startedWallClockMs = sample.wallClockMs,
            recoveryNotice = RecoveryNotice.NONE,
        )

        val effects = if (state.phase == TimerPhase.STOPWATCH || planned <= 0L) {
            listOf(EngineEffect.CancelAlarm)
        } else {
            listOf(
                EngineEffect.ScheduleAlarm(
                    triggerAtElapsedMs = sample.elapsedRealtimeMs + planned,
                    segmentId = segmentId,
                    generation = nextGen,
                )
            )
        }
        return EngineResult(nextState, effects)
    }

    private fun handlePause(
        state: ActiveTimerState,
        sample: ClockSample,
        policy: TimerPolicy,
        postSessionFallbackPolicy: TimerPolicy = policy,
    ): EngineResult {
        if (state.status != TimerStatus.RUNNING) return EngineResult(state, emptyList())

        // First reconcile in case the segment is already due or clock skew occurred.
        val reconciled = handleReconcile(state, sample, policy, fromAlarm = false, postSessionFallbackPolicy = postSessionFallbackPolicy)
        if (reconciled.state.status != TimerStatus.RUNNING || reconciled.state.segmentId != state.segmentId) {
            return reconciled
        }

        val current = reconciled.state
        val nextGen = current.generation + 1L
        val pausedState = current.copy(
            status = TimerStatus.PAUSED,
            generation = nextGen,
            anchorElapsedRealtimeMs = sample.elapsedRealtimeMs,
            anchorWallClockMs = sample.wallClockMs,
            anchorBootCount = sample.bootCount,
        )
        return EngineResult(
            state = pausedState,
            effects = reconciled.effects.filterNot { it is EngineEffect.ScheduleAlarm } + EngineEffect.CancelAlarm,
        )
    }

    private fun handleResume(
        state: ActiveTimerState,
        sample: ClockSample,
        policy: TimerPolicy,
        postSessionFallbackPolicy: TimerPolicy = policy,
    ): EngineResult {
        if (state.status != TimerStatus.PAUSED) return EngineResult(state, emptyList())

        val segmentId = state.segmentId ?: idGenerator()
        val nextGen = state.generation + 1L
        val remaining = if (state.phase == TimerPhase.STOPWATCH) 0L else state.remainingAtAnchorMs.coerceAtLeast(0L)
        val countsUp = state.phase == TimerPhase.STOPWATCH || state.isUntimedBreak
        if (!countsUp && remaining == 0L) {
            return completeCountdownSegment(
                state = state.copy(segmentId = segmentId, generation = nextGen),
                sample = sample,
                policy = policy,
                postSessionFallbackPolicy = postSessionFallbackPolicy,
                overrunMs = 0L,
                endedAtWallMs = sample.wallClockMs,
            )
        }

        val resumed = state.copy(
            status = TimerStatus.RUNNING,
            segmentId = segmentId,
            generation = nextGen,
            anchorElapsedRealtimeMs = sample.elapsedRealtimeMs,
            anchorWallClockMs = sample.wallClockMs,
            anchorBootCount = sample.bootCount,
            startedWallClockMs = state.startedWallClockMs ?: sample.wallClockMs,
            recoveryNotice = RecoveryNotice.NONE,
        )
        val effects = if (countsUp) {
            listOf(EngineEffect.CancelAlarm)
        } else {
            listOf(
                EngineEffect.ScheduleAlarm(
                    triggerAtElapsedMs = sample.elapsedRealtimeMs + remaining,
                    segmentId = segmentId,
                    generation = nextGen,
                )
            )
        }
        return EngineResult(resumed, effects)
    }

    private fun handleReset(
        state: ActiveTimerState,
        policy: TimerPolicy,
    ): EngineResult {
        val targetPhase = when (state.mode) {
            TimerMode.STOPWATCH -> TimerPhase.STOPWATCH
            TimerMode.CUSTOM_COUNTDOWN -> TimerPhase.CUSTOM_COUNTDOWN
            TimerMode.POMODORO -> state.phase
        }
        val planned = policy.durationFor(targetPhase)
        val resetState = state.copy(
            phase = targetPhase,
            breakDurationMs = 0L,
            breakOwnerId = state.breakOwnerId.takeIf { targetPhase.isBreak() },
            status = TimerStatus.IDLE,
            segmentId = null,
            generation = state.generation + 1L,
            plannedDurationMs = planned,
            remainingAtAnchorMs = planned,
            accumulatedElapsedMs = 0L,
            anchorElapsedRealtimeMs = 0L,
            anchorWallClockMs = 0L,
            anchorBootCount = null,
            startedWallClockMs = null,
            recoveryNotice = RecoveryNotice.NONE,
        )
        return EngineResult(resetState, listOf(EngineEffect.CancelAlarm))
    }

    private fun handleStopCycle(
        state: ActiveTimerState,
        policy: TimerPolicy,
    ): EngineResult {
        val phase = ActiveTimerState.defaultPhaseFor(state.mode)
        val planned = policy.durationFor(phase)
        val stopped = state.copy(
            breakDurationMs = 0L,
            breakOwnerId = null,
            phase = phase,
            status = TimerStatus.IDLE,
            segmentId = null,
            generation = state.generation + 1L,
            plannedDurationMs = planned,
            remainingAtAnchorMs = planned,
            accumulatedElapsedMs = 0L,
            anchorElapsedRealtimeMs = 0L,
            anchorWallClockMs = 0L,
            anchorBootCount = null,
            startedWallClockMs = null,
            completedFocusCountInCycle = 0,
            recoveryNotice = RecoveryNotice.NONE,
        )
        return EngineResult(stopped, listOf(EngineEffect.CancelAlarm))
    }

    private fun handleFinishStudy(
        state: ActiveTimerState,
        expectedTarget: TimerActionTarget,
        sample: ClockSample,
        policy: TimerPolicy,
        postSessionFallbackPolicy: TimerPolicy = policy,
    ): EngineResult {
        if (!expectedTarget.matches(state)) return EngineResult(state, emptyList())
        if (state.phase == TimerPhase.SHORT_BREAK || state.phase == TimerPhase.LONG_BREAK) {
            return EngineResult(state, emptyList())
        }
        return handleFinishEarly(state, sample, policy, postSessionFallbackPolicy)
    }

    private fun handleFinishEarly(
        state: ActiveTimerState,
        sample: ClockSample,
        policy: TimerPolicy,
        postSessionFallbackPolicy: TimerPolicy = policy,
    ): EngineResult {
        if (state.status == TimerStatus.IDLE) return EngineResult(state, emptyList())
        if (state.phase == TimerPhase.SHORT_BREAK || state.phase == TimerPhase.LONG_BREAK) {
            // Breaks do not create study drafts; finishing a break early behaves like skipping it.
            return handleSkipPhase(state, sample, postSessionFallbackPolicy)
        }

        val current = if (state.status == TimerStatus.RUNNING) {
            val reconciled = handleReconcile(state, sample, policy, fromAlarm = false, postSessionFallbackPolicy = postSessionFallbackPolicy)
            // Natural completion may transition straight into an auto-started RUNNING break!
            // Preserve the reconciled focus draft, notification, break alarm, and transitioned state.
            if (reconciled.effects.any { it is EngineEffect.PersistDraft } || reconciled.state.phase != state.phase) {
                return reconciled
            }
            reconciled.state
        } else {
            state
        }

        val actualElapsed = if (current.mode == TimerMode.STOPWATCH) {
            current.accumulatedElapsedMs.coerceAtLeast(0L)
        } else {
            (current.plannedDurationMs - current.remainingAtAnchorMs)
                .coerceIn(0L, current.plannedDurationMs)
        }

        val effects = mutableListOf<EngineEffect>(EngineEffect.CancelAlarm)
        val completionId = current.segmentId ?: idGenerator()
        if (actualElapsed > 0L) {
            val completionStatus = if (current.mode == TimerMode.STOPWATCH) {
                CompletionStatus.COMPLETED
            } else {
                CompletionStatus.FINISHED_EARLY
            }
            val (startedAt, orderedEndedAt) = resolveOrderedSessionTimestamps(
                startedWallClockMs = current.startedWallClockMs,
                candidateEndedWallMs = sample.wallClockMs,
                actualDurationMs = actualElapsed,
            )
            effects += EngineEffect.PersistDraft(
                CompletionDraft(
                    completionId = completionId,
                    mode = current.mode,
                    phase = current.phase,
                    completionStatus = completionStatus,
                    startedAtWallMs = startedAt,
                    endedAtWallMs = orderedEndedAt,
                    plannedDurationMs = current.plannedDurationMs,
                    actualDurationMs = actualElapsed,
                    breakDurationMs = current.breakDurationMs,
                    createdAtWallMs = sample.wallClockMs,
                )
            )
        }

        // Finish Early does NOT increment completedFocusCountInCycle.
        val planned = postSessionFallbackPolicy.durationFor(current.phase)
        val idleState = current.copy(
            breakDurationMs = 0L,
            breakOwnerId = null,
            status = TimerStatus.IDLE,
            segmentId = null,
            generation = current.generation + 1L,
            plannedDurationMs = planned,
            remainingAtAnchorMs = planned,
            accumulatedElapsedMs = 0L,
            anchorElapsedRealtimeMs = 0L,
            anchorWallClockMs = 0L,
            anchorBootCount = null,
            startedWallClockMs = null,
            recoveryNotice = RecoveryNotice.NONE,
        )
        return EngineResult(idleState, effects)
    }

    private fun handleSkipPhase(
        state: ActiveTimerState,
        sample: ClockSample,
        policy: TimerPolicy,
    ): EngineResult {
        // Open-ended Focus manual break: cancel break alarm and return to PAUSED Focus keeping study time intact.
        if (state.mode == TimerMode.STOPWATCH && state.phase == TimerPhase.SHORT_BREAK) {
            val restoredFocus = state.copy(
                phase = TimerPhase.STOPWATCH,
                status = TimerStatus.PAUSED,
                segmentId = null,
                generation = state.generation + 1L,
                plannedDurationMs = 0L,
                remainingAtAnchorMs = 0L,
                anchorElapsedRealtimeMs = sample.elapsedRealtimeMs,
                anchorWallClockMs = sample.wallClockMs,
                anchorBootCount = sample.bootCount,
                recoveryNotice = RecoveryNotice.NONE,
            )
            return if (state.isUntimedBreak) {
                handleResume(restoredFocus, sample, policy)
            } else {
                EngineResult(restoredFocus, listOf(EngineEffect.CancelAlarm))
            }
        }

        // Countdown-triggered short break: skipping returns cleanly to IDLE Countdown (or starts Focus if auto-next is on).
        if (state.mode == TimerMode.CUSTOM_COUNTDOWN && (state.phase == TimerPhase.SHORT_BREAK || state.phase == TimerPhase.LONG_BREAK)) {
            return if (policy.autoStartNextFocus) {
                val baseFocus = state.copy(
                    mode = TimerMode.STOPWATCH,
                    phase = TimerPhase.STOPWATCH,
                    status = TimerStatus.IDLE,
                    segmentId = null,
                    generation = state.generation + 1L,
                    plannedDurationMs = 0L,
                    remainingAtAnchorMs = 0L,
                    accumulatedElapsedMs = 0L,
                    anchorElapsedRealtimeMs = 0L,
                    anchorWallClockMs = 0L,
                    anchorBootCount = null,
                    startedWallClockMs = null,
                    completedFocusCountInCycle = 0,
                    recoveryNotice = RecoveryNotice.NONE,
                )
                handleStart(baseFocus, sample, policy)
            } else {
                val nextPlanned = policy.durationFor(TimerPhase.CUSTOM_COUNTDOWN)
                val idleCountdown = state.copy(
                    phase = TimerPhase.CUSTOM_COUNTDOWN,
                    status = TimerStatus.IDLE,
                    segmentId = null,
                    generation = state.generation + 1L,
                    plannedDurationMs = nextPlanned,
                    remainingAtAnchorMs = nextPlanned,
                    accumulatedElapsedMs = 0L,
                    anchorElapsedRealtimeMs = 0L,
                    anchorWallClockMs = 0L,
                    anchorBootCount = null,
                    startedWallClockMs = null,
                    recoveryNotice = RecoveryNotice.NONE,
                )
                EngineResult(idleCountdown, listOf(EngineEffect.CancelAlarm))
            }
        }

        // Break-only skip contract: skipping is only valid for Pomodoro break phases (idle, running, or paused).
        val isBreakPhase = state.mode == TimerMode.POMODORO &&
            (state.phase == TimerPhase.SHORT_BREAK || state.phase == TimerPhase.LONG_BREAK)
        if (!isBreakPhase) return EngineResult(state, emptyList())

        val nextPhase = TimerPhase.FOCUS
        val nextCycleCount = if (state.phase == TimerPhase.LONG_BREAK) {
            0
        } else {
            state.completedFocusCountInCycle
        }
        val nextPlanned = policy.durationFor(nextPhase)
        val nextGen = state.generation + 1L

        val baseNext = state.copy(
            phase = nextPhase,
            breakOwnerId = null,
            status = TimerStatus.IDLE,
            segmentId = null,
            generation = nextGen,
            plannedDurationMs = nextPlanned,
            remainingAtAnchorMs = nextPlanned,
            accumulatedElapsedMs = 0L,
            anchorElapsedRealtimeMs = 0L,
            anchorWallClockMs = 0L,
            anchorBootCount = null,
            startedWallClockMs = null,
            completedFocusCountInCycle = nextCycleCount,
            recoveryNotice = RecoveryNotice.NONE,
        )

        return if (policy.autoStartNextFocus) {
            handleStart(baseNext, sample, policy)
        } else {
            EngineResult(baseNext, listOf(EngineEffect.CancelAlarm))
        }
    }


    private fun handleStartOpenBreak(
        state: ActiveTimerState,
        durationMs: Long,
        sample: ClockSample,
        policy: TimerPolicy,
    ): EngineResult {
        if (state.mode != TimerMode.STOPWATCH || state.phase != TimerPhase.STOPWATCH) {
            return EngineResult(state, emptyList())
        }
        if (state.status == TimerStatus.IDLE || durationMs < 0L) {
            return EngineResult(state, emptyList())
        }

        val current = if (state.status == TimerStatus.RUNNING) {
            val reconciled = handleReconcile(state, sample, policy, fromAlarm = false)
            if (reconciled.state.status != TimerStatus.RUNNING) {
                return reconciled
            }
            reconciled.state
        } else {
            state
        }

        val breakSegId = idGenerator()
        val nextGen = current.generation + 1L
        val onBreak = current.copy(
            phase = TimerPhase.SHORT_BREAK,
            status = TimerStatus.RUNNING,
            segmentId = breakSegId,
            generation = nextGen,
            plannedDurationMs = durationMs,
            remainingAtAnchorMs = durationMs,
            // Preserve accumulatedElapsedMs (study time) and startedWallClockMs untouched.
            anchorElapsedRealtimeMs = sample.elapsedRealtimeMs,
            anchorWallClockMs = sample.wallClockMs,
            anchorBootCount = sample.bootCount,
            recoveryNotice = RecoveryNotice.NONE,
        )
        val effect = if (onBreak.isUntimedBreak) {
            EngineEffect.CancelAlarm
        } else {
            EngineEffect.ScheduleAlarm(sample.elapsedRealtimeMs + durationMs, breakSegId, nextGen)
        }
        return EngineResult(onBreak, listOf(effect))
    }

    private fun handleExtendBreak(
        state: ActiveTimerState,
        command: TimerCommand.ExtendBreak,
        sample: ClockSample,
        policy: TimerPolicy,
        postSessionFallbackPolicy: TimerPolicy,
    ): EngineResult {
        val segmentId = command.segmentId
        if (command.minutes !in 1..60 || state.status == TimerStatus.IDLE || !state.phase.isBreak() ||
            state.isUntimedBreak || state.segmentId != segmentId
        ) return EngineResult(state, emptyList())

        val reconciled = handleReconcile(state, sample, policy, false, postSessionFallbackPolicy)
        val current = reconciled.state
        if (current.status != state.status || current.segmentId != segmentId) return reconciled

        val extraMs = command.minutes * 60_000L
        val extended = current.copy(
            plannedDurationMs = current.plannedDurationMs + extraMs,
            remainingAtAnchorMs = current.remainingAtAnchorMs + extraMs,
            generation = current.generation + 1L,
        )
        if (extended.status == TimerStatus.PAUSED) return EngineResult(extended, emptyList())
        val alarm = EngineEffect.ScheduleAlarm(
            sample.elapsedRealtimeMs + extended.remainingAtAnchorMs,
            segmentId,
            extended.generation,
        )
        return EngineResult(extended, listOf(alarm))
    }

    private fun handleSelectMode(
        state: ActiveTimerState,
        mode: TimerMode,
        policy: TimerPolicy,
    ): EngineResult {
        if (state.mode == mode) return EngineResult(state, emptyList())
        if (state.status != TimerStatus.IDLE) {
            // Do not silently destroy an active/paused session when switching tabs/modes; caller must reset/finish first.
            return EngineResult(state, emptyList())
        }
        val phase = ActiveTimerState.defaultPhaseFor(mode)
        val planned = policy.durationFor(phase)
        return EngineResult(
            state = state.copy(
                mode = mode,
                phase = phase,
                breakOwnerId = null,
                breakDurationMs = 0L,
                plannedDurationMs = planned,
                remainingAtAnchorMs = planned,
                accumulatedElapsedMs = 0L,
                completedFocusCountInCycle = 0,
                recoveryNotice = RecoveryNotice.NONE,
            ),
            effects = emptyList(),
        )
    }

    private fun handleApplyPolicyToIdle(
        state: ActiveTimerState,
        policy: TimerPolicy,
    ): EngineResult {
        if (state.status != TimerStatus.IDLE) return EngineResult(state, emptyList())
        val planned = policy.durationFor(state.phase)
        return EngineResult(
            state = state.copy(
                plannedDurationMs = planned,
                remainingAtAnchorMs = planned,
            ),
            effects = emptyList(),
        )
    }

    private fun handleAlarmFired(
        state: ActiveTimerState,
        segmentId: String,
        generation: Long,
        sample: ClockSample,
        policy: TimerPolicy,
        postSessionFallbackPolicy: TimerPolicy = policy,
    ): EngineResult {
        // Guard against stale or duplicate alarms racing pause/resume/reset/completion.
        if (state.status != TimerStatus.RUNNING) return EngineResult(state, emptyList())
        if (state.segmentId != segmentId || state.generation != generation) {
            return EngineResult(state, emptyList())
        }
        return handleReconcile(state, sample, policy, fromAlarm = true, postSessionFallbackPolicy = postSessionFallbackPolicy)
    }

    private fun handleReconcile(
        state: ActiveTimerState,
        sample: ClockSample,
        policy: TimerPolicy,
        fromAlarm: Boolean,
        postSessionFallbackPolicy: TimerPolicy = policy,
    ): EngineResult {
        if (state.status != TimerStatus.RUNNING) {
            return EngineResult(state, emptyList())
        }

        val deltaResolution = resolveElapsedDelta(state, sample)
        when (deltaResolution) {
            DeltaResolution.BackwardClockSkew -> {
                // Clearly unreliable backward wall clock across reboot or invalid monotonic sample:
                // pause cleanly, clamp to persisted allowance, and notify UI.
                val paused = state.copy(
                    status = TimerStatus.PAUSED,
                    generation = state.generation + 1L,
                    anchorElapsedRealtimeMs = sample.elapsedRealtimeMs,
                    anchorWallClockMs = sample.wallClockMs,
                    anchorBootCount = sample.bootCount,
                    recoveryNotice = RecoveryNotice.CLOCK_SKEW_PAUSED,
                )
                return EngineResult(paused, listOf(EngineEffect.CancelAlarm))
            }

            is DeltaResolution.Valid -> {
                val deltaMs = deltaResolution.deltaMs
                if (state.phase == TimerPhase.STOPWATCH) {
                    val reanchored = state.copy(
                        accumulatedElapsedMs = state.accumulatedElapsedMs + deltaMs,
                        anchorElapsedRealtimeMs = sample.elapsedRealtimeMs,
                        anchorWallClockMs = sample.wallClockMs,
                        anchorBootCount = sample.bootCount,
                    )
                    return EngineResult(reanchored, emptyList())
                }

                if (state.isUntimedBreak) {
                    // For an untimed break this field holds elapsed break time, separate from study time.
                    return EngineResult(
                        state.copy(
                            remainingAtAnchorMs = state.remainingAtAnchorMs + deltaMs,
                            anchorElapsedRealtimeMs = sample.elapsedRealtimeMs,
                            anchorWallClockMs = sample.wallClockMs,
                            anchorBootCount = sample.bootCount,
                        ),
                        emptyList(),
                    )
                }

                // Countdown or Pomodoro phase
                val remainingBeforeClamp = state.remainingAtAnchorMs - deltaMs
                if (remainingBeforeClamp > 0L) {
                    val clampedRemaining = remainingBeforeClamp.coerceIn(1L, state.remainingAtAnchorMs)
                    val checkpointed = state.copy(
                        remainingAtAnchorMs = clampedRemaining,
                        accumulatedElapsedMs = if (state.mode == TimerMode.STOPWATCH) {
                            state.accumulatedElapsedMs
                        } else {
                            (state.plannedDurationMs - clampedRemaining).coerceAtLeast(0L)
                        },
                        anchorElapsedRealtimeMs = sample.elapsedRealtimeMs,
                        anchorWallClockMs = sample.wallClockMs,
                        anchorBootCount = sample.bootCount,
                    )
                    val segId = checkpointed.segmentId ?: idGenerator()
                    val effects = if (fromAlarm || !deltaResolution.wasSameBoot) {
                        // Re-schedule outstanding alarm after early wake, reboot, or boot-count fallback.
                        listOf(
                            EngineEffect.ScheduleAlarm(
                                triggerAtElapsedMs = sample.elapsedRealtimeMs + clampedRemaining,
                                segmentId = segId,
                                generation = checkpointed.generation,
                            )
                        )
                    } else {
                        listOf(
                            EngineEffect.ScheduleAlarm(
                                triggerAtElapsedMs = sample.elapsedRealtimeMs + clampedRemaining,
                                segmentId = segId,
                                generation = checkpointed.generation,
                            )
                        )
                    }
                    return EngineResult(checkpointed, effects)
                }

                // Segment is due (remaining <= 0).
                val overrunMs = (-remainingBeforeClamp).coerceAtLeast(0L)
                val endedAtWallMs = sample.wallClockMs - overrunMs
                return completeCountdownSegment(
                    state = state,
                    sample = sample,
                    policy = policy,
                    postSessionFallbackPolicy = postSessionFallbackPolicy,
                    overrunMs = overrunMs,
                    endedAtWallMs = endedAtWallMs,
                )
            }
        }
    }

    private fun completeCountdownSegment(
        state: ActiveTimerState,
        sample: ClockSample,
        policy: TimerPolicy,
        postSessionFallbackPolicy: TimerPolicy = policy,
        overrunMs: Long,
        endedAtWallMs: Long,
    ): EngineResult {
        val completionId = state.segmentId ?: idGenerator()
        val effects = mutableListOf<EngineEffect>()

        when (state.phase) {
            TimerPhase.CUSTOM_COUNTDOWN -> {
                val shortBreakDuration = postSessionFallbackPolicy.durationFor(TimerPhase.SHORT_BREAK)
                val (startedAt, orderedEndedAt) = resolveOrderedSessionTimestamps(
                    startedWallClockMs = state.startedWallClockMs,
                    candidateEndedWallMs = endedAtWallMs,
                    actualDurationMs = state.plannedDurationMs,
                )
                effects += EngineEffect.PersistDraft(
                    CompletionDraft(
                        completionId = completionId,
                        mode = TimerMode.CUSTOM_COUNTDOWN,
                        phase = TimerPhase.CUSTOM_COUNTDOWN,
                        completionStatus = CompletionStatus.COMPLETED,
                        breakDurationMs = if (policy.autoStartBreak && overrunMs >= shortBreakDuration) shortBreakDuration else 0L,
                        startedAtWallMs = startedAt,
                        endedAtWallMs = orderedEndedAt,
                        plannedDurationMs = state.plannedDurationMs,
                        actualDurationMs = state.plannedDurationMs,
                        createdAtWallMs = sample.wallClockMs,
                    )
                )
                if (!policy.autoStartBreak) {
                    effects += EngineEffect.CancelAlarm
                    effects += EngineEffect.ShowCompletionNotification(
                        completedPhase = TimerPhase.CUSTOM_COUNTDOWN,
                        nextPhase = null,
                        completionId = completionId,
                    )
                    val nextPlanned = postSessionFallbackPolicy.durationFor(TimerPhase.CUSTOM_COUNTDOWN)
                    return EngineResult(
                        state = state.copy(
                            status = TimerStatus.IDLE,
                            segmentId = null,
                            generation = state.generation + 1L,
                            plannedDurationMs = nextPlanned,
                            remainingAtAnchorMs = nextPlanned,
                            accumulatedElapsedMs = 0L,
                            anchorElapsedRealtimeMs = 0L,
                            anchorWallClockMs = 0L,
                            anchorBootCount = null,
                            startedWallClockMs = null,
                            recoveryNotice = RecoveryNotice.NONE,
                        ),
                        effects = effects,
                    )
                }

                // Auto-start configured short break after natural Countdown completion (bounded catch-up, zero fabrication).
                if (overrunMs < shortBreakDuration) {
                    val remainingBreakMs = (shortBreakDuration - overrunMs).coerceAtLeast(1L)
                    val breakSegmentId = idGenerator()
                    val breakGen = state.generation + 1L
                    effects += EngineEffect.ScheduleAlarm(
                        triggerAtElapsedMs = sample.elapsedRealtimeMs + remainingBreakMs,
                        segmentId = breakSegmentId,
                        generation = breakGen,
                    )
                    effects += EngineEffect.ShowCompletionNotification(
                        completedPhase = TimerPhase.CUSTOM_COUNTDOWN,
                        nextPhase = TimerPhase.SHORT_BREAK,
                        completionId = completionId,
                    )
                    return EngineResult(
                        state = state.copy(
                            mode = TimerMode.CUSTOM_COUNTDOWN,
                            phase = TimerPhase.SHORT_BREAK,
                            status = TimerStatus.RUNNING,
                            segmentId = breakSegmentId,
                            breakOwnerId = completionId,
                            generation = breakGen,
                            plannedDurationMs = shortBreakDuration,
                            remainingAtAnchorMs = remainingBreakMs,
                            accumulatedElapsedMs = overrunMs,
                            anchorElapsedRealtimeMs = sample.elapsedRealtimeMs,
                            anchorWallClockMs = sample.wallClockMs,
                            anchorBootCount = sample.bootCount,
                            startedWallClockMs = orderedEndedAt,
                            recoveryNotice = RecoveryNotice.NONE,
                        ),
                        effects = effects,
                    )
                } else {
                    // Break window also elapsed during delayed recovery: NEVER fabricate a running Focus session.
                    effects += EngineEffect.CancelAlarm
                    val targetMode = if (postSessionFallbackPolicy.autoStartNextFocus) {
                        TimerMode.STOPWATCH
                    } else {
                        TimerMode.CUSTOM_COUNTDOWN
                    }
                    val targetPhase = ActiveTimerState.defaultPhaseFor(targetMode)
                    val nextPlanned = postSessionFallbackPolicy.durationFor(targetPhase)
                    effects += EngineEffect.ShowCompletionNotification(
                        completedPhase = TimerPhase.CUSTOM_COUNTDOWN,
                        nextPhase = targetPhase,
                        completionId = completionId,
                    )
                    return EngineResult(
                        state = state.copy(
                            mode = targetMode,
                            phase = targetPhase,
                            status = TimerStatus.IDLE,
                            segmentId = null,
                            generation = state.generation + 1L,
                            plannedDurationMs = nextPlanned,
                            remainingAtAnchorMs = nextPlanned,
                            accumulatedElapsedMs = 0L,
                            anchorElapsedRealtimeMs = 0L,
                            anchorWallClockMs = 0L,
                            anchorBootCount = null,
                            startedWallClockMs = null,
                            completedFocusCountInCycle = 0,
                            recoveryNotice = RecoveryNotice.NONE,
                        ),
                        effects = effects,
                    )
                }
            }

            TimerPhase.FOCUS -> {
                val interval = policy.longBreakInterval.coerceAtLeast(1)
                val newCompletedCount = state.completedFocusCountInCycle + 1
                val nextBreakPhase = if (newCompletedCount >= interval) {
                    TimerPhase.LONG_BREAK
                } else {
                    TimerPhase.SHORT_BREAK
                }
                val nextBreakDuration = policy.durationFor(nextBreakPhase)
                val (startedAt, orderedEndedAt) = resolveOrderedSessionTimestamps(
                    startedWallClockMs = state.startedWallClockMs,
                    candidateEndedWallMs = endedAtWallMs,
                    actualDurationMs = state.plannedDurationMs,
                )
                effects += EngineEffect.PersistDraft(
                    CompletionDraft(
                        completionId = completionId,
                        mode = TimerMode.POMODORO,
                        phase = TimerPhase.FOCUS,
                        completionStatus = CompletionStatus.COMPLETED,
                        breakDurationMs = if (policy.autoStartBreak && overrunMs >= nextBreakDuration) nextBreakDuration else 0L,
                        startedAtWallMs = startedAt,
                        endedAtWallMs = orderedEndedAt,
                        plannedDurationMs = state.plannedDurationMs,
                        actualDurationMs = state.plannedDurationMs,
                        createdAtWallMs = sample.wallClockMs,
                    )
                )

                if (!policy.autoStartBreak) {
                    effects += EngineEffect.CancelAlarm
                    effects += EngineEffect.ShowCompletionNotification(
                        completedPhase = TimerPhase.FOCUS,
                        nextPhase = nextBreakPhase,
                        completionId = completionId,
                    )
                    return EngineResult(
                        state = state.copy(
                            phase = nextBreakPhase,
                            breakOwnerId = completionId,
                            status = TimerStatus.IDLE,
                            segmentId = null,
                            generation = state.generation + 1L,
                            plannedDurationMs = nextBreakDuration,
                            remainingAtAnchorMs = nextBreakDuration,
                            accumulatedElapsedMs = 0L,
                            anchorElapsedRealtimeMs = 0L,
                            anchorWallClockMs = 0L,
                            anchorBootCount = null,
                            startedWallClockMs = null,
                            completedFocusCountInCycle = newCompletedCount,
                            recoveryNotice = RecoveryNotice.NONE,
                        ),
                        effects = effects,
                    )
                }

                // Bounded catch-up when autoStartBreak is ON:
                if (overrunMs < nextBreakDuration) {
                    val remainingBreakMs = (nextBreakDuration - overrunMs).coerceAtLeast(1L)
                    val breakSegmentId = idGenerator()
                    val breakGen = state.generation + 1L
                    effects += EngineEffect.ScheduleAlarm(
                        triggerAtElapsedMs = sample.elapsedRealtimeMs + remainingBreakMs,
                        segmentId = breakSegmentId,
                        generation = breakGen,
                    )
                    effects += EngineEffect.ShowCompletionNotification(
                        completedPhase = TimerPhase.FOCUS,
                        nextPhase = nextBreakPhase,
                        completionId = completionId,
                    )
                    return EngineResult(
                        state = state.copy(
                            phase = nextBreakPhase,
                            status = TimerStatus.RUNNING,
                            segmentId = breakSegmentId,
                            breakOwnerId = completionId,
                            generation = breakGen,
                            plannedDurationMs = nextBreakDuration,
                            remainingAtAnchorMs = remainingBreakMs,
                            accumulatedElapsedMs = overrunMs,
                            anchorElapsedRealtimeMs = sample.elapsedRealtimeMs,
                            anchorWallClockMs = sample.wallClockMs,
                            anchorBootCount = sample.bootCount,
                            startedWallClockMs = orderedEndedAt,
                            completedFocusCountInCycle = newCompletedCount,
                            recoveryNotice = RecoveryNotice.NONE,
                        ),
                        effects = effects,
                    )
                } else {
                    // Break window also fully elapsed during delayed recovery.
                    // Stop cleanly in IDLE on next FOCUS; NEVER fabricate a historic focus session.
                    val resetCycle = if (nextBreakPhase == TimerPhase.LONG_BREAK) 0 else newCompletedCount
                    val nextFocusDuration = postSessionFallbackPolicy.durationFor(TimerPhase.FOCUS)
                    effects += EngineEffect.CancelAlarm
                    effects += EngineEffect.ShowCompletionNotification(
                        completedPhase = TimerPhase.FOCUS,
                        nextPhase = TimerPhase.FOCUS,
                        completionId = completionId,
                    )
                    return EngineResult(
                        state = state.copy(
                            phase = TimerPhase.FOCUS,
                            status = TimerStatus.IDLE,
                            segmentId = null,
                            generation = state.generation + 1L,
                            plannedDurationMs = nextFocusDuration,
                            remainingAtAnchorMs = nextFocusDuration,
                            accumulatedElapsedMs = 0L,
                            anchorElapsedRealtimeMs = 0L,
                            anchorWallClockMs = 0L,
                            anchorBootCount = null,
                            startedWallClockMs = null,
                            completedFocusCountInCycle = resetCycle,
                            recoveryNotice = RecoveryNotice.NONE,
                        ),
                        effects = effects,
                    )
                }
            }

            TimerPhase.SHORT_BREAK, TimerPhase.LONG_BREAK -> {
                if (state.mode == TimerMode.STOPWATCH) {
                    val canAutoResumeFocus = postSessionFallbackPolicy.autoStartNextFocus &&
                        overrunMs <= postSessionFallbackPolicy.autoStartLiveGraceMs
                    effects += EngineEffect.CancelAlarm
                    effects += EngineEffect.ShowCompletionNotification(
                        completedPhase = state.phase,
                        nextPhase = TimerPhase.STOPWATCH,
                        completionId = completionId,
                    )
                    return EngineResult(
                        state = state.copy(
                            phase = TimerPhase.STOPWATCH,
                            status = if (canAutoResumeFocus) TimerStatus.RUNNING else TimerStatus.PAUSED,
                            segmentId = if (canAutoResumeFocus) idGenerator() else null,
                            generation = state.generation + 1L,
                            plannedDurationMs = 0L,
                            remainingAtAnchorMs = 0L,
                            // Preserve exact accumulatedElapsedMs and startedWallClockMs (study time only, zero fabricated overrun).
                            anchorElapsedRealtimeMs = sample.elapsedRealtimeMs,
                            anchorWallClockMs = sample.wallClockMs,
                            anchorBootCount = sample.bootCount,
                            recoveryNotice = RecoveryNotice.NONE,
                        ),
                        effects = effects,
                    )
                }
                if (state.mode == TimerMode.CUSTOM_COUNTDOWN) {
                    effects += EngineEffect.CancelAlarm
                    val canTransferToRunningFocus = postSessionFallbackPolicy.autoStartNextFocus &&
                        overrunMs <= postSessionFallbackPolicy.autoStartLiveGraceMs
                    return when {
                        canTransferToRunningFocus -> {
                            effects += EngineEffect.ShowCompletionNotification(
                                completedPhase = state.phase,
                                nextPhase = TimerPhase.STOPWATCH,
                                completionId = completionId,
                            )
                            EngineResult(
                                state = state.copy(
                                    mode = TimerMode.STOPWATCH,
                                    phase = TimerPhase.STOPWATCH,
                                    status = TimerStatus.RUNNING,
                                    segmentId = idGenerator(),
                                    generation = state.generation + 1L,
                                    plannedDurationMs = 0L,
                                    remainingAtAnchorMs = 0L,
                                    accumulatedElapsedMs = 0L,
                                    anchorElapsedRealtimeMs = sample.elapsedRealtimeMs,
                                    anchorWallClockMs = sample.wallClockMs,
                                    anchorBootCount = sample.bootCount,
                                    startedWallClockMs = sample.wallClockMs,
                                    completedFocusCountInCycle = 0,
                                    recoveryNotice = RecoveryNotice.NONE,
                                ),
                                effects = effects,
                            )
                        }
                        postSessionFallbackPolicy.autoStartNextFocus -> {
                            // Delayed recovery past live grace: land cleanly in IDLE Focus, never fabricate elapsed time.
                            effects += EngineEffect.ShowCompletionNotification(
                                completedPhase = state.phase,
                                nextPhase = TimerPhase.STOPWATCH,
                                completionId = completionId,
                            )
                            EngineResult(
                                state = state.copy(
                                    mode = TimerMode.STOPWATCH,
                                    phase = TimerPhase.STOPWATCH,
                                    status = TimerStatus.IDLE,
                                    segmentId = null,
                                    generation = state.generation + 1L,
                                    plannedDurationMs = 0L,
                                    remainingAtAnchorMs = 0L,
                                    accumulatedElapsedMs = 0L,
                                    anchorElapsedRealtimeMs = 0L,
                                    anchorWallClockMs = 0L,
                                    anchorBootCount = null,
                                    startedWallClockMs = null,
                                    completedFocusCountInCycle = 0,
                                    recoveryNotice = RecoveryNotice.NONE,
                                ),
                                effects = effects,
                            )
                        }
                        else -> {
                            val nextCountdownPlanned = postSessionFallbackPolicy.durationFor(TimerPhase.CUSTOM_COUNTDOWN)
                            effects += EngineEffect.ShowCompletionNotification(
                                completedPhase = state.phase,
                                nextPhase = TimerPhase.CUSTOM_COUNTDOWN,
                                completionId = completionId,
                            )
                            EngineResult(
                                state = state.copy(
                                    mode = TimerMode.CUSTOM_COUNTDOWN,
                                    phase = TimerPhase.CUSTOM_COUNTDOWN,
                                    status = TimerStatus.IDLE,
                                    segmentId = null,
                                    generation = state.generation + 1L,
                                    plannedDurationMs = nextCountdownPlanned,
                                    remainingAtAnchorMs = nextCountdownPlanned,
                                    accumulatedElapsedMs = 0L,
                                    anchorElapsedRealtimeMs = 0L,
                                    anchorWallClockMs = 0L,
                                    anchorBootCount = null,
                                    startedWallClockMs = null,
                                    recoveryNotice = RecoveryNotice.NONE,
                                ),
                                effects = effects,
                            )
                        }
                    }
                }
                val nextCycleCount = if (state.phase == TimerPhase.LONG_BREAK) {
                    0
                } else {
                    state.completedFocusCountInCycle
                }
                val nextFocusDuration = postSessionFallbackPolicy.durationFor(TimerPhase.FOCUS)
                val canAutoStartFocus = postSessionFallbackPolicy.autoStartNextFocus && overrunMs <= postSessionFallbackPolicy.autoStartLiveGraceMs

                if (canAutoStartFocus) {
                    val focusSegmentId = idGenerator()
                    val focusGen = state.generation + 1L
                    effects += EngineEffect.ScheduleAlarm(
                        triggerAtElapsedMs = sample.elapsedRealtimeMs + nextFocusDuration,
                        segmentId = focusSegmentId,
                        generation = focusGen,
                    )
                    effects += EngineEffect.ShowCompletionNotification(
                        completedPhase = state.phase,
                        nextPhase = TimerPhase.FOCUS,
                        completionId = completionId,
                    )
                    return EngineResult(
                        state = state.copy(
                            phase = TimerPhase.FOCUS,
                            status = TimerStatus.RUNNING,
                            segmentId = focusSegmentId,
                            generation = focusGen,
                            plannedDurationMs = nextFocusDuration,
                            remainingAtAnchorMs = nextFocusDuration,
                            accumulatedElapsedMs = 0L,
                            anchorElapsedRealtimeMs = sample.elapsedRealtimeMs,
                            anchorWallClockMs = sample.wallClockMs,
                            anchorBootCount = sample.bootCount,
                            startedWallClockMs = sample.wallClockMs,
                            completedFocusCountInCycle = nextCycleCount,
                            recoveryNotice = RecoveryNotice.NONE,
                        ),
                        effects = effects,
                    )
                } else {
                    effects += EngineEffect.CancelAlarm
                    effects += EngineEffect.ShowCompletionNotification(
                        completedPhase = state.phase,
                        nextPhase = TimerPhase.FOCUS,
                        completionId = completionId,
                    )
                    return EngineResult(
                        state = state.copy(
                            phase = TimerPhase.FOCUS,
                            status = TimerStatus.IDLE,
                            segmentId = null,
                            generation = state.generation + 1L,
                            plannedDurationMs = nextFocusDuration,
                            remainingAtAnchorMs = nextFocusDuration,
                            accumulatedElapsedMs = 0L,
                            anchorElapsedRealtimeMs = 0L,
                            anchorWallClockMs = 0L,
                            anchorBootCount = null,
                            startedWallClockMs = null,
                            completedFocusCountInCycle = nextCycleCount,
                            recoveryNotice = RecoveryNotice.NONE,
                        ),
                        effects = effects,
                    )
                }
            }

            TimerPhase.STOPWATCH -> return EngineResult(state, emptyList())
        }
    }

    private fun resolveOrderedSessionTimestamps(
        startedWallClockMs: Long?,
        candidateEndedWallMs: Long,
        actualDurationMs: Long,
    ): Pair<Long, Long> {
        val safeDuration = actualDurationMs.coerceAtLeast(0L)
        if (startedWallClockMs == null) {
            return (candidateEndedWallMs - safeDuration) to candidateEndedWallMs
        }
        val orderedEndedAt = candidateEndedWallMs.coerceAtLeast(startedWallClockMs + safeDuration)
        return startedWallClockMs to orderedEndedAt
    }

    private sealed interface DeltaResolution {
        data class Valid(val deltaMs: Long, val wasSameBoot: Boolean) : DeltaResolution
        data object BackwardClockSkew : DeltaResolution
    }

    private fun resolveElapsedDelta(
        state: ActiveTimerState,
        sample: ClockSample,
    ): DeltaResolution {
        val sameBootValid = state.anchorBootCount != null &&
            sample.bootCount != null &&
            state.anchorBootCount == sample.bootCount &&
            sample.elapsedRealtimeMs >= state.anchorElapsedRealtimeMs

        if (sameBootValid) {
            return DeltaResolution.Valid(
                deltaMs = (sample.elapsedRealtimeMs - state.anchorElapsedRealtimeMs).coerceAtLeast(0L),
                wasSameBoot = true,
            )
        }

        // Reboot detected, bootCount unavailable, or monotonic sample regressed:
        // Conservative wall-clock fallback.
        val wallDelta = sample.wallClockMs - state.anchorWallClockMs
        return if (wallDelta < 0L) {
            DeltaResolution.BackwardClockSkew
        } else {
            DeltaResolution.Valid(
                deltaMs = wallDelta,
                wasSameBoot = false,
            )
        }
    }
}
