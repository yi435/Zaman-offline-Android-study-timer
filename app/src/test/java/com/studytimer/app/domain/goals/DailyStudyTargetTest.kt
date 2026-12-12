package com.studytimer.app.domain.goals

import com.studytimer.app.domain.export.BackupParseResult
import com.studytimer.app.domain.export.PortableBackupMedia
import com.studytimer.app.domain.export.ZamanBackupCodec
import com.studytimer.app.domain.export.ZamanBackupPayload
import com.studytimer.app.domain.model.AlertSettings
import com.studytimer.app.domain.model.ClockBackgroundFraming
import com.studytimer.app.domain.model.BreakSound
import com.studytimer.app.domain.model.AppearanceSettings
import com.studytimer.app.domain.model.CompletionStatus
import com.studytimer.app.domain.model.StudySession
import com.studytimer.app.domain.model.TimerMode
import com.studytimer.app.domain.model.TimerPreferencesSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class DailyStudyTargetTest {

    @Test
    fun streakCountsConsecutiveLocalDaysAndAllowsTodayToBeInProgress() {
        val zone = ZoneId.of("America/New_York")
        val today = LocalDateTime.of(2026, 3, 9, 12, 0)
        fun session(daysAgo: Long, minutes: Int): StudySession {
            val end = today.minusDays(daysAgo).atZone(zone).toInstant().toEpochMilli()
            val duration = minutes * 60_000L
            return StudySession("day-$daysAgo-$minutes", TimerMode.STOPWATCH, CompletionStatus.COMPLETED,
                end - duration, end, 0, duration, null, null, null, false)
        }

        val now = today.atZone(zone).toInstant().toEpochMilli()
        val sessions = listOf(session(0, 10), session(1, 20), session(1, 10), session(2, 30), session(4, 60))
        assertEquals(2, DailyStudyTargetCalculator.currentStreak(30, sessions, now, zone))
        assertEquals(3, DailyStudyTargetCalculator.currentStreak(30, sessions + session(0, 20), now, zone))
        assertEquals(0, DailyStudyTargetCalculator.currentStreak(60, sessions, now, zone))
    }

    @Test
    fun returnsNullWhenDisabledAndAggregatesAllSubjectsAndModesForLocalDay() {
        val zone = ZoneId.of("America/New_York")
        val now = LocalDateTime.of(2026, 3, 8, 22, 0).atZone(zone).toInstant().toEpochMilli() // 23h spring-forward DST day
        val yesterdayLate = LocalDateTime.of(2026, 3, 7, 23, 59).atZone(zone).toInstant().toEpochMilli()
        val morningToday = LocalDateTime.of(2026, 3, 8, 8, 30).atZone(zone).toInstant().toEpochMilli()
        val afternoonToday = LocalDateTime.of(2026, 3, 8, 15, 0).atZone(zone).toInstant().toEpochMilli()

        val sessions = listOf(
            StudySession("s0", TimerMode.STOPWATCH, CompletionStatus.COMPLETED, yesterdayLate - 600_000L, yesterdayLate, 0L, 600_000L, "sub-1", null, null, false),
            StudySession("s1", TimerMode.POMODORO, CompletionStatus.COMPLETED, morningToday - 1_500_000L, morningToday, 1_500_000L, 1_500_000L, "sub-1", null, null, false),
            StudySession("s2", TimerMode.CUSTOM_COUNTDOWN, CompletionStatus.FINISHED_EARLY, afternoonToday - 1_800_000L, afternoonToday, 1_800_000L, 1_800_000L, null, null, null, true),
        )

        assertNull(DailyStudyTargetCalculator.calculate(null, sessions, now, zone))
        assertNull(DailyStudyTargetCalculator.calculate(0, sessions, now, zone))

        val progress = DailyStudyTargetCalculator.calculate(60, sessions, now, zone)!!
        assertEquals(60, progress.targetMinutes)
        assertEquals(3_300_000L, progress.completedDurationMs) // 25m + 30m = 55m (excludes yesterday!)
        assertEquals(300_000L, progress.remainingMs)
        assertFalse(progress.isReached)

        val reached = DailyStudyTargetCalculator.calculate(45, sessions, now, zone)!!
        assertTrue(reached.isReached)
        assertEquals(0L, reached.remainingMs)
        assertEquals(1f, reached.progressFraction, 0.001f)
    }

    @Test
    fun fallBackDst25HourDayIncludesBothExtraHourSessionsAndValidatesBounds() {
        val zone = ZoneId.of("America/New_York")
        // 2026-11-01 is 25-hour fall-back DST day
        val dayStart = LocalDateTime.of(2026, 11, 1, 0, 30).atZone(zone).toInstant().toEpochMilli()
        val dayLate = LocalDateTime.of(2026, 11, 1, 23, 30).atZone(zone).toInstant().toEpochMilli()
        val sessions = listOf(
            StudySession("d1", TimerMode.STOPWATCH, CompletionStatus.COMPLETED, dayStart - 600_000L, dayStart, 0L, 600_000L, null, null, null, false),
            StudySession("d2", TimerMode.STOPWATCH, CompletionStatus.COMPLETED, dayLate - 600_000L, dayLate, 0L, 600_000L, null, null, null, false),
        )
        val p = DailyStudyTargetCalculator.calculate(30, sessions, dayLate, zone)!!
        assertEquals(1_200_000L, p.completedDurationMs)

        assertTrue(DailyStudyTargetCalculator.validateTargetMinutes("0", "0") is DailyTargetValidationResult.Invalid)
        assertTrue(DailyStudyTargetCalculator.validateTargetMinutes("15", "0") is DailyTargetValidationResult.Invalid)
        val ok = DailyStudyTargetCalculator.validateTargetMinutes("1", "30") as DailyTargetValidationResult.Valid
        assertEquals(90, ok.targetMinutes)
    }

    @Test
    fun rejectsLargeInputPreventingIntOverflow() {
        // Input 71582789 hours should be rejected, not wrap around to ~44 minutes
        val result = DailyStudyTargetCalculator.validateTargetMinutes("71582789", "0")
        assertTrue(result is DailyTargetValidationResult.Invalid)

        // Also test large minutes input
        val result2 = DailyStudyTargetCalculator.validateTargetMinutes("0", "71582789")
        assertTrue(result2 is DailyTargetValidationResult.Invalid)
    }

    @Test
    fun portableBackupRoundTripsDailyStudyTargetAndDefaultsNullCompatibly() {
        val encoded = ZamanBackupCodec.encode(
            payload = ZamanBackupPayload(
                subjects = emptyList(),
                sessions = emptyList(),
                goals = emptyList(),
                preferences = TimerPreferencesSnapshot(),
                appearance = AppearanceSettings(
                    showStudyStreak = true,
                    animateClockBackground = false,
                    clockBackgroundFraming = ClockBackgroundFraming(horizontal = 0.8f),
                ),
                alerts = AlertSettings(breakStartSound = BreakSound.CHIME, breakEndSound = BreakSound.SILENT),
                lastSelectedSubjectId = null,
                dailyStudyTargetMinutes = 120,
                media = PortableBackupMedia(),
            ),
            exportedAtWallMs = 1_796_000_000_000L,
            zoneId = ZoneOffset.UTC,
        )
        val parsed = (ZamanBackupCodec.parseAndValidate(encoded.jsonContent) as BackupParseResult.Valid).backup
        val settings = parsed.settings!!
        assertEquals(120, settings.dailyStudyTargetMinutes)
        assertTrue(settings.appearance.showStudyStreak)
        assertFalse(settings.appearance.animateClockBackground)
        assertEquals(ClockBackgroundFraming(horizontal = 0.8f), settings.appearance.clockBackgroundFraming)
        assertEquals(BreakSound.CHIME, settings.alerts.breakStartSound)
        assertEquals(BreakSound.SILENT, settings.alerts.breakEndSound)

        val stripped = encoded.jsonContent.replace("    \"dailyStudyTargetMinutes\": 120,\n", "")
        val parsedLegacy = (ZamanBackupCodec.parseAndValidate(stripped) as BackupParseResult.Valid).backup
        assertNull(parsedLegacy.settings!!.dailyStudyTargetMinutes)
    }
}
