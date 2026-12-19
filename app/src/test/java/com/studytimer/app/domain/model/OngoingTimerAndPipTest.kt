package com.studytimer.app.domain.model

import com.studytimer.app.domain.export.BackupParseResult
import com.studytimer.app.domain.export.PortableBackupMedia
import com.studytimer.app.domain.export.ZamanBackupCodec
import com.studytimer.app.domain.export.ZamanBackupPayload
import com.studytimer.app.domain.timer.EngineEffect
import com.studytimer.app.domain.timer.TimerActionTarget
import com.studytimer.app.domain.timer.TimerCommand
import com.studytimer.app.domain.timer.TimerEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class OngoingTimerAndPipTest {

    private val engine = TimerEngine()
    private val defaultPolicy = TimerPolicy()

    @Test
    fun ongoingNotificationSpecCoversIdleRunningPausedAndBreakActions() {
        val nowElapsed = 100_000L
        val nowWall = 1_700_000_100_000L
        val sample = ClockSample(nowElapsed, nowWall, 1)

        // IDLE -> null (clear ongoing notification)
        assertNull(
            OngoingTimerNotificationResolver.resolve(
                state = ActiveTimerState.initial(TimerMode.STOPWATCH, defaultPolicy),
                sample = sample,
            )
        )

        // Focus count-up RUNNING -> chronometer count-up + PAUSE & FINISH
        val swRunning = engine.reduce(
            ActiveTimerState.initial(TimerMode.STOPWATCH, defaultPolicy),
            TimerCommand.Start,
            ClockSample(90_000L, nowWall - 10_000L, 1),
            defaultPolicy,
        ).state
        val swSpec = OngoingTimerNotificationResolver.resolve(swRunning, sample)!!
        assertTrue(swSpec.useChronometer)
        assertFalse(swSpec.chronometerCountDown)
        assertEquals(nowWall - 10_000L, swSpec.chronometerBaseWallMs)
        assertEquals(listOf(OngoingNotificationAction.PAUSE, OngoingNotificationAction.FINISH), swSpec.actions)

        // Focus count-up PAUSED -> static text + RESUME & FINISH
        val swPaused = engine.reduce(swRunning, TimerCommand.Pause, sample, defaultPolicy).state
        val swPausedSpec = OngoingTimerNotificationResolver.resolve(swPaused, sample)!!
        assertFalse(swPausedSpec.useChronometer)
        assertEquals(listOf(OngoingNotificationAction.RESUME, OngoingNotificationAction.FINISH), swPausedSpec.actions)

        // Pomodoro FOCUS RUNNING -> chronometer count-down + PAUSE & FINISH
        val pomoRunning = engine.reduce(
            ActiveTimerState.initial(TimerMode.POMODORO, defaultPolicy),
            TimerCommand.Start,
            sample,
            defaultPolicy,
        ).state
        val pomoSpec = OngoingTimerNotificationResolver.resolve(pomoRunning, sample)!!
        assertTrue(pomoSpec.useChronometer)
        assertTrue(pomoSpec.chronometerCountDown)
        assertEquals(nowWall + defaultPolicy.focusDurationMs, pomoSpec.chronometerBaseWallMs)
        assertEquals(listOf(OngoingNotificationAction.PAUSE, OngoingNotificationAction.FINISH), pomoSpec.actions)

        // A running break shows the clock without study controls.
        val breakState = pomoRunning.copy(
            phase = TimerPhase.SHORT_BREAK,
            plannedDurationMs = defaultPolicy.shortBreakDurationMs,
            remainingAtAnchorMs = defaultPolicy.shortBreakDurationMs,
        )
        val breakSpec = OngoingTimerNotificationResolver.resolve(breakState, sample)!!
        assertTrue(breakSpec.actions.isEmpty())

        // Ongoing channel is strictly separate from all completion alert channels
        CompletionSound.entries.forEach { sound ->
            listOf(true, false).forEach { vib ->
                val completion = AlertChannelResolver.resolve(
                    AlertSettings(sound, vib, "c.wav", "c.wav", 1L)
                )
                assertNotEquals(AlertChannelResolver.ONGOING_TIMER_CHANNEL_ID, completion.channelId)
            }
        }
    }

    @Test
    fun targetedNotificationActionsRejectStaleTargetsAndFinishQuietly() {
        val t0 = ClockSample(10_000L, 1_700_000_000_000L, 1)
        val started = engine.reduce(
            ActiveTimerState.initial(TimerMode.POMODORO, defaultPolicy),
            TimerCommand.Start,
            t0,
            defaultPolicy,
        ).state
        val runningTarget = TimerActionTarget.fromState(started)!!

        // Stale ResumeTargeted on RUNNING state is a no-op
        val staleResume = engine.reduce(started, TimerCommand.ResumeTargeted(runningTarget), t0, defaultPolicy)
        assertEquals(TimerStatus.RUNNING, staleResume.state.status)
        assertTrue(staleResume.effects.isEmpty())

        // Matching PauseTargeted pauses cleanly
        val t1 = ClockSample(70_000L, 1_700_000_060_000L, 1)
        val pausedRes = engine.reduce(started, TimerCommand.PauseTargeted(runningTarget), t1, defaultPolicy)
        assertEquals(TimerStatus.PAUSED, pausedRes.state.status)
        assertTrue(pausedRes.effects.contains(EngineEffect.CancelAlarm))

        // Stale PauseTargeted with old target after already paused is a no-op
        val stalePause = engine.reduce(pausedRes.state, TimerCommand.PauseTargeted(runningTarget), t1, defaultPolicy)
        assertEquals(pausedRes.state, stalePause.state)
        assertTrue(stalePause.effects.isEmpty())

        // Matching ResumeTargeted resumes cleanly
        val pausedTarget = TimerActionTarget.fromState(pausedRes.state)!!
        val t2 = ClockSample(80_000L, 1_700_000_070_000L, 1)
        val resumedRes = engine.reduce(pausedRes.state, TimerCommand.ResumeTargeted(pausedTarget), t2, defaultPolicy)
        assertEquals(TimerStatus.RUNNING, resumedRes.state.status)

        // Stale FinishStudy with old pre-resume target is rejected (generation changed!)
        val staleFinish = engine.reduce(resumedRes.state, TimerCommand.FinishStudy(pausedTarget), t2, defaultPolicy)
        assertEquals(TimerStatus.RUNNING, staleFinish.state.status)
        assertTrue(staleFinish.effects.isEmpty())

        // Matching FinishStudy persists draft quietly with ZERO completion notification and resets to IDLE
        val resumedTarget = TimerActionTarget.fromState(resumedRes.state)!!
        val finishRes = engine.reduce(resumedRes.state, TimerCommand.FinishStudy(resumedTarget), t2, defaultPolicy)
        assertEquals(TimerStatus.IDLE, finishRes.state.status)
        assertTrue(finishRes.effects.any { it is EngineEffect.PersistDraft })
        assertFalse(finishRes.effects.any { it is EngineEffect.ShowCompletionNotification })
    }

    @Test
    fun pipAndStartInFullScreenRulesBehavePredictably() {
        assertTrue(shouldEnterPipOnUserLeave(true, true, TimerStatus.RUNNING, true))
        assertTrue(shouldEnterPipOnUserLeave(true, true, TimerStatus.PAUSED, true))
        assertFalse(shouldEnterPipOnUserLeave(true, true, TimerStatus.IDLE, true))
        assertFalse(shouldEnterPipOnUserLeave(true, false, TimerStatus.RUNNING, true))
        assertFalse(shouldEnterPipOnUserLeave(false, true, TimerStatus.RUNNING, true))
        assertFalse(shouldEnterPipOnUserLeave(true, true, TimerStatus.RUNNING, false))

        assertFalse(shouldEnterFullScreenOnExplicitStart(false))
        assertTrue(shouldEnterFullScreenOnExplicitStart(true))
    }

    @Test
    fun portableBackupRoundTripsNewDisplayPreferencesAndDefaultsCompatiblyForOlderBackups() {
        val appearance = AppearanceSettings(
            pipOnHomeFromFullScreenEnabled = false,
            startInFullScreenEnabled = true,
        )
        val encoded = ZamanBackupCodec.encode(
            payload = ZamanBackupPayload(
                subjects = emptyList(),
                sessions = emptyList(),
                goals = emptyList(),
                preferences = TimerPreferencesSnapshot(),
                appearance = appearance,
                alerts = AlertSettings(),
                lastSelectedSubjectId = null,
                media = PortableBackupMedia(),
            ),
            exportedAtWallMs = 1_796_000_000_000L,
            zoneId = ZoneOffset.UTC,
        )
        val parsed = (ZamanBackupCodec.parseAndValidate(encoded.jsonContent) as BackupParseResult.Valid).backup
        assertFalse(parsed.settings!!.appearance.pipOnHomeFromFullScreenEnabled)
        assertTrue(parsed.settings!!.appearance.startInFullScreenEnabled)

        // Older v2 backup lacking the two new keys parses cleanly with safe defaults (PiP ON, Start-in-Full-Screen OFF)
        val legacyV2Json = encoded.jsonContent
            .replace(",\n      \"pipOnHomeFromFullScreenEnabled\": false,\n      \"startInFullScreenEnabled\": true", "")
        val parsedOld = (ZamanBackupCodec.parseAndValidate(legacyV2Json) as BackupParseResult.Valid).backup
        assertNotNull(parsedOld.settings)
        assertTrue(parsedOld.settings!!.appearance.pipOnHomeFromFullScreenEnabled)
        assertFalse(parsedOld.settings!!.appearance.startInFullScreenEnabled)
    }

    @Test
    fun actionDataUriIsDistinctAcrossActionModePhaseGenerationAndSegment() {
        val base = TimerActionTarget(TimerMode.POMODORO, TimerPhase.FOCUS, generation = 4L, segmentId = "seg-1")
        val uris = setOf(
            OngoingTimerNotificationResolver.actionDataUriString(OngoingNotificationAction.PAUSE, base),
            OngoingTimerNotificationResolver.actionDataUriString(OngoingNotificationAction.RESUME, base),
            OngoingTimerNotificationResolver.actionDataUriString(OngoingNotificationAction.FINISH, base),
            OngoingTimerNotificationResolver.actionDataUriString(OngoingNotificationAction.PAUSE, base.copy(mode = TimerMode.CUSTOM_COUNTDOWN)),
            OngoingTimerNotificationResolver.actionDataUriString(OngoingNotificationAction.PAUSE, base.copy(phase = TimerPhase.SHORT_BREAK)),
            OngoingTimerNotificationResolver.actionDataUriString(OngoingNotificationAction.PAUSE, base.copy(generation = 5L)),
            OngoingTimerNotificationResolver.actionDataUriString(OngoingNotificationAction.PAUSE, base.copy(segmentId = "seg-2")),
            OngoingTimerNotificationResolver.actionDataUriString(OngoingNotificationAction.PAUSE, base.copy(segmentId = null)),
        )
        assertEquals(8, uris.size)
    }
}
