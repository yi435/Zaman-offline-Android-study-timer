package com.studytimer.app.domain.model

import com.studytimer.app.domain.timer.TimerActionTarget
import com.studytimer.app.domain.timer.TimerEngine
import java.util.Locale

enum class OngoingNotificationAction {
    PAUSE,
    RESUME,
    FINISH,
}

data class OngoingTimerNotificationSpec(
    val title: String,
    val statusText: String,
    val useChronometer: Boolean,
    val chronometerCountDown: Boolean,
    val chronometerBaseWallMs: Long,
    val actions: List<OngoingNotificationAction>,
    val target: TimerActionTarget,
)

/**
 * Pure Kotlin projection from persisted [ActiveTimerState] + [ClockSample] into a quiet,
 * event-driven ongoing notification specification.
 *
 * - Returns `null` when [TimerStatus.IDLE] so any active ongoing notification is cleared.
 * - Uses OS-driven chronometer timestamps (`nowWallMs +/- remaining/elapsed`) while RUNNING so
 *   zero polling or foreground service is required.
 * - Exposes `Pause` during study, `Resume` while PAUSED, and `Finish` strictly on study phases
 *   (`STOPWATCH`, `FOCUS`, `CUSTOM_COUNTDOWN`) — never on breaks.
 * - Embeds the exact [TimerActionTarget] so stale taps from an older phase/generation are safely
 *   ignored.
 */
object OngoingTimerNotificationResolver {

    fun resolve(
        state: ActiveTimerState,
        sample: ClockSample,
    ): OngoingTimerNotificationSpec? {
        if (state.status == TimerStatus.IDLE) return null
        val target = TimerActionTarget.fromState(state) ?: return null

        val isStudyPhase = state.phase == TimerPhase.STOPWATCH ||
            state.phase == TimerPhase.FOCUS ||
            state.phase == TimerPhase.CUSTOM_COUNTDOWN

        val title = when (state.mode) {
            TimerMode.STOPWATCH -> when (state.phase) {
                TimerPhase.SHORT_BREAK, TimerPhase.LONG_BREAK -> "Focus · Break"
                else -> "Focus"
            }
            TimerMode.POMODORO -> when (state.phase) {
                TimerPhase.FOCUS -> "Pomodoro · Focus"
                TimerPhase.SHORT_BREAK -> "Pomodoro · Short Break"
                TimerPhase.LONG_BREAK -> "Pomodoro · Long Break"
                else -> "Pomodoro"
            }
            TimerMode.CUSTOM_COUNTDOWN -> when (state.phase) {
                TimerPhase.SHORT_BREAK, TimerPhase.LONG_BREAK -> "Countdown · Break"
                else -> "Countdown"
            }
        }

        val isCountUp = state.phase == TimerPhase.STOPWATCH || state.isUntimedBreak
        val display = TimerEngine().computeDisplay(state, sample, TimerPolicy())
        val running = state.status == TimerStatus.RUNNING

        val chronometerBaseWallMs = if (isCountUp) {
            sample.wallClockMs - display.displayMs
        } else {
            sample.wallClockMs + display.displayMs
        }

        val statusText = if (running) {
            if (isStudyPhase) "In progress" else "Break in progress"
        } else {
            "Paused · ${formatClock(display.displayMs)}"
        }

        val actions = buildList {
            if (!running) add(OngoingNotificationAction.RESUME)
            else if (isStudyPhase) add(OngoingNotificationAction.PAUSE)
            if (isStudyPhase) add(OngoingNotificationAction.FINISH)
        }

        return OngoingTimerNotificationSpec(
            title = title,
            statusText = statusText,
            useChronometer = running,
            chronometerCountDown = !isCountUp,
            chronometerBaseWallMs = chronometerBaseWallMs,
            actions = actions,
            target = target,
        )
    }

    private fun formatClock(durationMs: Long): String {
        val totalSeconds = (durationMs.coerceAtLeast(0L) + 999L) / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    /**
     * Produces a unique `Intent.data` URI keyed by `(action, mode, phase, generation, segmentId)`
     * so Android's `PendingIntent` pool (`Intent.filterEquals`, which ignores extras) never reuses
     * or overwrites an earlier notification action's target across sessions or phases.
     */
    fun actionDataUriString(
        action: OngoingNotificationAction,
        target: TimerActionTarget,
    ): String {
        val seg = target.segmentId?.takeIf { it.isNotBlank() } ?: "none"
        return "zaman-timer://action/${action.name}/${target.mode.name}/${target.phase.name}/${target.generation}/$seg"
    }
}
