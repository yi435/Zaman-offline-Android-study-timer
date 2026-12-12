package com.studytimer.app.domain.stats

import com.studytimer.app.domain.learning.computeActualWeeklyMinutes
import com.studytimer.app.domain.model.CompletionStatus
import com.studytimer.app.domain.model.StudySession
import com.studytimer.app.domain.model.Subject
import com.studytimer.app.domain.model.TimerMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class StudyStatisticsCalculatorTest {

    private fun session(
        id: String,
        endedAtWallMs: Long,
        durationMs: Long,
        subjectId: String? = null,
        status: CompletionStatus = CompletionStatus.COMPLETED,
        isManual: Boolean = false,
        mode: TimerMode = TimerMode.POMODORO,
    ): StudySession = StudySession(
        id = id,
        mode = mode,
        completionStatus = status,
        startedAtWallMs = endedAtWallMs - durationMs,
        endedAtWallMs = endedAtWallMs,
        plannedDurationMs = durationMs,
        durationMs = durationMs,
        subjectId = subjectId,
        topic = null,
        notes = null,
        isManualEntry = isManual,
    )

    @Test
    fun emptyInputReturnsZeroedStatsAndEmptyBreakdowns() {
        val zone = ZoneOffset.UTC
        val nowWall = LocalDateTime.of(2026, 11, 29, 15, 0).toInstant(zone).toEpochMilli()

        for (range in StatsRange.entries) {
            val snap = StudyStatisticsCalculator.calculate(
                sessions = emptyList(),
                subjects = emptyList(),
                range = range,
                nowWallMs = nowWall,
                zoneId = zone,
            )
            assertEquals(0L, snap.totalDurationMs)
            assertEquals(0, snap.savedSessionCount)
            assertEquals(0, snap.completedSessionCount)
            assertEquals(0, snap.finishedEarlyCount)
            assertEquals(0, snap.manualSessionCount)
            assertEquals(0L, snap.averageSessionDurationMs)
            assertTrue(snap.subjectBreakdown.isEmpty())
            assertEquals(0, snap.thisWeekActualMinutes)
            assertEquals(0L, snap.dailyBuckets.sumOf { it.totalDurationMs })
            assertEquals(0L, snap.weeklyBuckets.sumOf { it.totalDurationMs })
            assertEquals(4, snap.recentWeeklyTrendBuckets.size)
        }
    }

    @Test
    fun rangeBoundariesRespectHalfOpenLocalCalendarDaysAndMondayWeekStart() {
        val zone = ZoneOffset.UTC
        // Sunday 2026-11-29 12:00 UTC -> Monday of this week is 2026-11-23
        val nowWall = LocalDateTime.of(2026, 11, 29, 12, 0).toInstant(zone).toEpochMilli()

        val prevSundayEnd = LocalDateTime.of(2026, 11, 22, 23, 59, 59, 999_000_000).toInstant(zone).toEpochMilli()
        val mondayExactStart = LocalDateTime.of(2026, 11, 23, 0, 0, 0).toInstant(zone).toEpochMilli()
        val todayExactStart = LocalDateTime.of(2026, 11, 29, 0, 0, 0).toInstant(zone).toEpochMilli()
        val nextMondayExactStart = LocalDateTime.of(2026, 11, 30, 0, 0, 0).toInstant(zone).toEpochMilli()
        val prevMonthEnd = LocalDateTime.of(2026, 10, 31, 23, 59, 59).toInstant(zone).toEpochMilli()

        val sessions = listOf(
            session("oct", prevMonthEnd, 60L * 60_000L),
            session("prev-sun", prevSundayEnd, 30L * 60_000L),
            session("mon-start", mondayExactStart, 20L * 60_000L),
            session("today-start", todayExactStart, 25L * 60_000L),
            session("next-mon-excl", nextMondayExactStart, 40L * 60_000L),
        )

        val todaySnap = StudyStatisticsCalculator.calculate(sessions, emptyList(), StatsRange.TODAY, nowWall, zone)
        assertEquals(25L * 60_000L, todaySnap.totalDurationMs)
        assertEquals(1, todaySnap.savedSessionCount)
        assertEquals(1, todaySnap.dailyBuckets.size)

        val weekSnap = StudyStatisticsCalculator.calculate(sessions, emptyList(), StatsRange.THIS_WEEK, nowWall, zone)
        assertEquals(45L * 60_000L, weekSnap.totalDurationMs)
        assertEquals(2, weekSnap.savedSessionCount)
        assertEquals(7, weekSnap.dailyBuckets.size)
        assertEquals(LocalDate.of(2026, 11, 23), weekSnap.dailyBuckets.first().startDate)
        assertEquals(LocalDate.of(2026, 11, 29), weekSnap.dailyBuckets.last().startDate)
        assertEquals(45L * 60_000L, weekSnap.dailyBuckets.sumOf { it.totalDurationMs })
        // Weekly total matches computeActualWeeklyMinutes identically
        val bounds = StudyStatisticsCalculator.computeBounds(StatsRange.THIS_WEEK, nowWall, zone)
        assertEquals(
            computeActualWeeklyMinutes(sessions, bounds.startWallMs!!, bounds.endWallMs!!),
            weekSnap.thisWeekActualMinutes,
        )
        assertEquals(45, weekSnap.thisWeekActualMinutes)

        val monthSnap = StudyStatisticsCalculator.calculate(sessions, emptyList(), StatsRange.THIS_MONTH, nowWall, zone)
        assertEquals(115L * 60_000L, monthSnap.totalDurationMs) // prev-sun (30) + mon (20) + today (25) + Nov 30 (40)
        assertEquals(30, monthSnap.dailyBuckets.size) // November has 30 days
        assertEquals(115L * 60_000L, monthSnap.dailyBuckets.sumOf { it.totalDurationMs })
        assertEquals(115L * 60_000L, monthSnap.weeklyBuckets.sumOf { it.totalDurationMs })

        val allSnap = StudyStatisticsCalculator.calculate(sessions, emptyList(), StatsRange.ALL_TIME, nowWall, zone)
        assertEquals(175L * 60_000L, allSnap.totalDurationMs)
        assertEquals(5, allSnap.savedSessionCount)
    }

    @Test
    fun dstSpringForwardAndFallBackDaysUseTrueLocalCalendarBoundariesAndTimeZones() {
        val nyZone = ZoneId.of("America/New_York")

        // Spring-forward DST day in New York: 2026-03-08 (23-hour day!)
        val springNow = LocalDateTime.of(2026, 3, 8, 12, 0).atZone(nyZone).toInstant().toEpochMilli()
        val springBounds = StudyStatisticsCalculator.computeBounds(StatsRange.TODAY, springNow, nyZone)
        assertEquals(23L * 60L * 60L * 1000L, springBounds.endWallMs!! - springBounds.startWallMs!!)

        // Fall-back DST day in New York: 2026-11-01 (25-hour day!)
        val fallNow = LocalDateTime.of(2026, 11, 1, 12, 0).atZone(nyZone).toInstant().toEpochMilli()
        val fallBounds = StudyStatisticsCalculator.computeBounds(StatsRange.TODAY, fallNow, nyZone)
        assertEquals(25L * 60L * 60L * 1000L, fallBounds.endWallMs!! - fallBounds.startWallMs!!)

        // Session at 23:30 on 2026-11-01 New York is inside Today in NY, but already 2026-11-02 in UTC!
        val lateNySessionWall = LocalDateTime.of(2026, 11, 1, 23, 30).atZone(nyZone).toInstant().toEpochMilli()
        val lateSession = session("dst-late", lateNySessionWall, 30L * 60_000L)

        val nySnap = StudyStatisticsCalculator.calculate(listOf(lateSession), emptyList(), StatsRange.TODAY, fallNow, nyZone)
        assertEquals(30L * 60_000L, nySnap.totalDurationMs)
        assertEquals(1, nySnap.savedSessionCount)

        val utcNowSameInstant = fallNow // Still 2026-11-01 17:00 UTC, whereas lateSession is 2026-11-02 04:30 UTC
        val utcSnap = StudyStatisticsCalculator.calculate(listOf(lateSession), emptyList(), StatsRange.TODAY, utcNowSameInstant, ZoneOffset.UTC)
        assertEquals(0L, utcSnap.totalDurationMs)
        assertEquals(0, utcSnap.savedSessionCount)
    }

    @Test
    fun tallyAverageAndCompletionCountsSeparateCompletedEarlyAndManualSessions() {
        val zone = ZoneOffset.UTC
        val nowWall = LocalDateTime.of(2026, 11, 29, 14, 0).toInstant(zone).toEpochMilli()

        val sessions = listOf(
            session("s1", nowWall - 3_600_000L, 25L * 60_000L, status = CompletionStatus.COMPLETED, isManual = false),
            session("s2", nowWall - 2_400_000L, 10L * 60_000L, status = CompletionStatus.FINISHED_EARLY, isManual = false),
            session("s3", nowWall - 1_200_000L, 45L * 60_000L, status = CompletionStatus.COMPLETED, isManual = true),
            session("s4", nowWall - 600_000L, 20L * 60_000L, status = CompletionStatus.COMPLETED, isManual = false, mode = TimerMode.STOPWATCH),
        )

        val snap = StudyStatisticsCalculator.calculate(sessions, emptyList(), StatsRange.TODAY, nowWall, zone)
        assertEquals(100L * 60_000L, snap.totalDurationMs)
        assertEquals(4, snap.savedSessionCount)
        assertEquals(3, snap.completedSessionCount)
        assertEquals(1, snap.finishedEarlyCount)
        assertEquals(1, snap.manualSessionCount)
        assertEquals(25L * 60_000L, snap.averageSessionDurationMs)
    }

    @Test
    fun subjectBreakdownGroupsNamedSubjectsAndMapsDeletedOrNullToUnassigned() {
        val zone = ZoneOffset.UTC
        val nowWall = LocalDateTime.of(2026, 11, 29, 14, 0).toInstant(zone).toEpochMilli()
        val subjects = listOf(
            Subject(id = "math", name = "Calculus", colorHex = 0xFF6C8CFFL, createdAtWallMs = 1_000L),
            Subject(id = "os", name = "Operating Systems", colorHex = 0xFF4ADE80L, createdAtWallMs = 2_000L),
        )
        val sessions = listOf(
            session("s1", nowWall - 4_000_000L, 30L * 60_000L, subjectId = "math"),
            session("s2", nowWall - 3_000_000L, 20L * 60_000L, subjectId = "math"),
            session("s3", nowWall - 2_000_000L, 25L * 60_000L, subjectId = "os"),
            session("s4", nowWall - 1_000_000L, 15L * 60_000L, subjectId = null),
            session("s5", nowWall - 500_000L, 10L * 60_000L, subjectId = "deleted-subject-id"),
        )

        val snap = StudyStatisticsCalculator.calculate(sessions, subjects, StatsRange.TODAY, nowWall, zone)
        assertEquals(3, snap.subjectBreakdown.size)

        // Sorted descending by totalDurationMs: Calculus (50m), Operating Systems (25m), Unassigned (25m, named before Unassigned on tie)
        assertEquals("math", snap.subjectBreakdown[0].subjectId)
        assertEquals(50L * 60_000L, snap.subjectBreakdown[0].totalDurationMs)
        assertEquals(2, snap.subjectBreakdown[0].sessionCount)
        assertEquals(0.50f, snap.subjectBreakdown[0].shareFraction, 0.001f)

        assertEquals("os", snap.subjectBreakdown[1].subjectId)
        assertEquals(25L * 60_000L, snap.subjectBreakdown[1].totalDurationMs)

        assertEquals(null, snap.subjectBreakdown[2].subjectId)
        assertEquals(StudyStatisticsCalculator.UNASSIGNED_SUBJECT_NAME, snap.subjectBreakdown[2].subjectName)
        assertEquals(25L * 60_000L, snap.subjectBreakdown[2].totalDurationMs)
        assertEquals(2, snap.subjectBreakdown[2].sessionCount)
        assertEquals(0.25f, snap.subjectBreakdown[2].shareFraction, 0.001f)
    }

    @Test
    fun archivedDateRangesRemainChronologicalInAllTimeWithoutEmptyYearGaps() {
        val zone = ZoneOffset.UTC
        val nowWall = LocalDateTime.of(2026, 11, 29, 14, 0).toInstant(zone).toEpochMilli()

        val mar2025 = LocalDateTime.of(2025, 3, 12, 10, 0).toInstant(zone).toEpochMilli()
        val jan2026 = LocalDateTime.of(2026, 1, 15, 16, 0).toInstant(zone).toEpochMilli()
        val nov2026 = LocalDateTime.of(2026, 11, 28, 11, 0).toInstant(zone).toEpochMilli()

        // Input intentionally unsorted to confirm chronological bucket ordering
        val sessions = listOf(
            session("a3", nov2026, 40L * 60_000L),
            session("a1", mar2025, 50L * 60_000L),
            session("a2", jan2026, 30L * 60_000L),
        )

        val allSnap = StudyStatisticsCalculator.calculate(sessions, emptyList(), StatsRange.ALL_TIME, nowWall, zone)
        assertEquals(120L * 60_000L, allSnap.totalDurationMs)
        assertEquals(3, allSnap.dailyBuckets.size)
        assertEquals(
            listOf(LocalDate.of(2025, 3, 12), LocalDate.of(2026, 1, 15), LocalDate.of(2026, 11, 28)),
            allSnap.dailyBuckets.map { it.startDate },
        )
        assertEquals(120L * 60_000L, allSnap.dailyBuckets.sumOf { it.totalDurationMs })

        assertEquals(3, allSnap.weeklyBuckets.size)
        assertTrue(allSnap.weeklyBuckets[0].startDate.isBefore(allSnap.weeklyBuckets[1].startDate))
        assertTrue(allSnap.weeklyBuckets[1].startDate.isBefore(allSnap.weeklyBuckets[2].startDate))
        assertEquals(120L * 60_000L, allSnap.weeklyBuckets.sumOf { it.totalDurationMs })
    }

    @Test
    fun defaultHighlightAndScrollAnchorBringLateMonthSelectedBarIntoView() {
        val zone = ZoneOffset.UTC
        val nowWall = LocalDateTime.of(2026, 11, 29, 14, 0).toInstant(zone).toEpochMilli()

        // Pixel 7 repro scenario: Nov 1 (15m), Nov 28 (20m), Nov 29 (10m) in a 30-day November
        val sessions = listOf(
            session("nov1", LocalDateTime.of(2026, 11, 1, 10, 0).toInstant(zone).toEpochMilli(), 15L * 60_000L),
            session("nov28", LocalDateTime.of(2026, 11, 28, 10, 0).toInstant(zone).toEpochMilli(), 20L * 60_000L),
            session("nov29", LocalDateTime.of(2026, 11, 29, 10, 0).toInstant(zone).toEpochMilli(), 10L * 60_000L),
        )
        val monthSnap = StudyStatisticsCalculator.calculate(sessions, emptyList(), StatsRange.THIS_MONTH, nowWall, zone)
        val selected = StudyStatisticsCalculator.defaultHighlightedBucketIndex(monthSnap.dailyBuckets)
        assertEquals(28, selected) // 0-based index for Nov 29

        val anchor = StudyStatisticsCalculator.initialScrollAnchorIndex(selected, monthSnap.dailyBuckets.size)
        assertEquals(26, anchor) // Nov 27..30 visible, keeping Nov 28 & Nov 29 clearly in viewport

        // Edge cases: early-month selection stays at 0, null selection stays at 0
        assertEquals(0, StudyStatisticsCalculator.initialScrollAnchorIndex(0, 30))
        assertEquals(0, StudyStatisticsCalculator.initialScrollAnchorIndex(1, 30))
        assertEquals(0, StudyStatisticsCalculator.initialScrollAnchorIndex(null, 30))
    }

    @Test
    fun noSubjectSessionsAcrossAllModesAreCountedInAllStatsTotalsBucketsAndUnassignedBreakdown() {
        val zone = ZoneOffset.UTC
        val now = LocalDateTime.of(2026, 11, 29, 18, 0).toInstant(zone).toEpochMilli()
        val sessions = listOf(
            StudySession(
                id = "no-sub-focus",
                mode = TimerMode.STOPWATCH,
                completionStatus = CompletionStatus.COMPLETED,
                startedAtWallMs = now - 40L * 60_000L,
                endedAtWallMs = now - 20L * 60_000L,
                plannedDurationMs = 0L,
                durationMs = 20L * 60_000L,
                subjectId = null,
                topic = null,
                notes = null,
                isManualEntry = false,
            ),
            StudySession(
                id = "no-sub-pomo-early",
                mode = TimerMode.POMODORO,
                completionStatus = CompletionStatus.FINISHED_EARLY,
                startedAtWallMs = now - 15L * 60_000L,
                endedAtWallMs = now - 5L * 60_000L,
                plannedDurationMs = 25L * 60_000L,
                durationMs = 10L * 60_000L,
                subjectId = null,
                topic = null,
                notes = null,
                isManualEntry = false,
            ),
        )

        for (range in StatsRange.entries) {
            val snap = StudyStatisticsCalculator.calculate(
                sessions = sessions,
                subjects = emptyList(),
                range = range,
                nowWallMs = now,
                zoneId = zone,
            )
            assertEquals("Total duration mismatch for $range", 30L * 60_000L, snap.totalDurationMs)
            assertEquals("Saved count mismatch for $range", 2, snap.savedSessionCount)
            assertEquals("Completed count mismatch for $range", 1, snap.completedSessionCount)
            assertEquals("Early count mismatch for $range", 1, snap.finishedEarlyCount)
            assertEquals("Average mismatch for $range", 15L * 60_000L, snap.averageSessionDurationMs)
            assertEquals("Weekly actual minutes mismatch for $range", 30, snap.thisWeekActualMinutes)
            assertEquals(1, snap.subjectBreakdown.size)
            assertEquals(StudyStatisticsCalculator.UNASSIGNED_SUBJECT_NAME, snap.subjectBreakdown.single().subjectName)
            assertEquals(30L * 60_000L, snap.subjectBreakdown.single().totalDurationMs)
        }
    }

    @Test
    fun mondayNov30RolloverDisplaysExactRangeDatesAndClipsMonthEdgeWeeklyBuckets() {
        val zone = ZoneOffset.UTC
        // Monday, Nov 30, 2026 14:00 UTC -> Sunday Nov 29 belongs to prior Mon–Sun week (Nov 23–29)
        val mondayNov30 = LocalDateTime.of(2026, 11, 30, 14, 0).toInstant(zone).toEpochMilli()
        val nov1 = LocalDateTime.of(2026, 11, 1, 10, 0).toInstant(zone).toEpochMilli()
        val sundayNov29 = LocalDateTime.of(2026, 11, 29, 21, 0).toInstant(zone).toEpochMilli()
        val mondayMorningNov30 = LocalDateTime.of(2026, 11, 30, 9, 0).toInstant(zone).toEpochMilli()
        val oct31 = LocalDateTime.of(2026, 10, 31, 22, 0).toInstant(zone).toEpochMilli()

        val sessions = listOf(
            session("oct31", oct31, 45L * 60_000L),
            session("nov1", nov1, 20L * 60_000L),
            session("sun29", sundayNov29, 50L * 60_000L),
            session("mon30", mondayMorningNov30, 30L * 60_000L),
        )

        val todaySnap = StudyStatisticsCalculator.calculate(sessions, emptyList(), StatsRange.TODAY, mondayNov30, zone)
        assertEquals("Mon, Nov 30, 2026", todaySnap.rangeDateLabel)
        assertEquals(30L * 60_000L, todaySnap.totalDurationMs)

        val weekSnap = StudyStatisticsCalculator.calculate(sessions, emptyList(), StatsRange.THIS_WEEK, mondayNov30, zone)
        assertEquals("Mon, Nov 30 – Sun, Dec 6", weekSnap.rangeDateLabel)
        // Sunday Nov 29 rolled into previous week; only Monday Nov 30 (30m) is in this week
        assertEquals(30L * 60_000L, weekSnap.totalDurationMs)
        assertEquals(1, weekSnap.savedSessionCount)

        val monthSnap = StudyStatisticsCalculator.calculate(sessions, emptyList(), StatsRange.THIS_MONTH, mondayNov30, zone)
        assertEquals("Nov 1 – Nov 30, 2026", monthSnap.rangeDateLabel)
        assertEquals(100L * 60_000L, monthSnap.totalDurationMs) // Nov 1 (20) + Sun Nov 29 (50) + Mon Nov 30 (30)
        // Edge weekly buckets MUST be clipped strictly within Nov 1..Nov 30 (never Oct 26 or Dec 6!)
        assertEquals(LocalDate.of(2026, 11, 1), monthSnap.weeklyBuckets.first().startDate)
        assertEquals(LocalDate.of(2026, 11, 2), monthSnap.weeklyBuckets.first().endDateExclusive)
        assertEquals("Nov 1", monthSnap.weeklyBuckets.first().shortLabel)
        assertEquals(LocalDate.of(2026, 11, 30), monthSnap.weeklyBuckets.last().startDate)
        assertEquals(LocalDate.of(2026, 12, 1), monthSnap.weeklyBuckets.last().endDateExclusive)
        assertEquals("Nov 30", monthSnap.weeklyBuckets.last().shortLabel)
        assertEquals(100L * 60_000L, monthSnap.weeklyBuckets.sumOf { it.totalDurationMs })

        val allSnap = StudyStatisticsCalculator.calculate(sessions, emptyList(), StatsRange.ALL_TIME, mondayNov30, zone)
        assertEquals("Oct 31, 2026 – Nov 30, 2026", allSnap.rangeDateLabel)
    }

    @Test
    fun chartSeriesResolutionKeepsTodaySingleDayAndSwitchesLineChartToDailyPointsEvenFromWeeklyMonthBars() {
        val zone = ZoneOffset.UTC
        val mondayNov30 = LocalDateTime.of(2026, 11, 30, 14, 0).toInstant(zone).toEpochMilli()
        val sessions = listOf(
            session("nov10", LocalDateTime.of(2026, 11, 10, 10, 0).toInstant(zone).toEpochMilli(), 25L * 60_000L),
            session("nov29", LocalDateTime.of(2026, 11, 29, 10, 0).toInstant(zone).toEpochMilli(), 40L * 60_000L),
            session("nov30", LocalDateTime.of(2026, 11, 30, 10, 0).toInstant(zone).toEpochMilli(), 30L * 60_000L),
        )

        // 1. TODAY uses hourly buckets (24 on UTC day) in BOTH Bars and Line views!
        val todaySnap = StudyStatisticsCalculator.calculate(sessions, emptyList(), StatsRange.TODAY, mondayNov30, zone)
        val todayBars = StudyStatisticsCalculator.resolveChartSeries(todaySnap, ChartGranularity.WEEKLY, ChartVisualStyle.BARS)
        val todayLine = StudyStatisticsCalculator.resolveChartSeries(todaySnap, ChartGranularity.WEEKLY, ChartVisualStyle.LINE)
        assertEquals(24, todayBars.buckets.size)
        assertEquals(30L * 60_000L, todayBars.buckets.sumOf { it.totalDurationMs })
        assertEquals(24, todayLine.buckets.size)
        assertEquals(30L * 60_000L, todayLine.buckets.sumOf { it.totalDurationMs })

        // 2. THIS_MONTH: Bars+Weekly uses clipped weekly aggregate bars; switching to Line shows strictly the 30 daily points!
        val monthSnap = StudyStatisticsCalculator.calculate(sessions, emptyList(), StatsRange.THIS_MONTH, mondayNov30, zone)
        val monthWeeklyBars = StudyStatisticsCalculator.resolveChartSeries(monthSnap, ChartGranularity.WEEKLY, ChartVisualStyle.BARS)
        assertEquals(6, monthWeeklyBars.buckets.size)
        assertEquals(LocalDate.of(2026, 11, 1), monthWeeklyBars.buckets.first().startDate)
        assertEquals(LocalDate.of(2026, 11, 30), monthWeeklyBars.buckets.last().startDate)

        val monthLineFromWeekly = StudyStatisticsCalculator.resolveChartSeries(monthSnap, ChartGranularity.WEEKLY, ChartVisualStyle.LINE)
        assertEquals(30, monthLineFromWeekly.buckets.size)
        assertEquals(LocalDate.of(2026, 11, 1), monthLineFromWeekly.buckets.first().startDate)
        assertEquals(LocalDate.of(2026, 11, 30), monthLineFromWeekly.buckets.last().startDate)

        // 3. THIS_WEEK: strictly daily (7 days Mon–Sun, no previous-week spill) in BOTH Bars and Line!
        val weekSnap = StudyStatisticsCalculator.calculate(sessions, emptyList(), StatsRange.THIS_WEEK, mondayNov30, zone)
        val weekBars = StudyStatisticsCalculator.resolveChartSeries(weekSnap, ChartGranularity.WEEKLY, ChartVisualStyle.BARS)
        assertEquals(7, weekBars.buckets.size)
        assertEquals(LocalDate.of(2026, 11, 30), weekBars.buckets.first().startDate)
        assertEquals(LocalDate.of(2026, 12, 6), weekBars.buckets.last().startDate)
        val weekLine = StudyStatisticsCalculator.resolveChartSeries(weekSnap, ChartGranularity.WEEKLY, ChartVisualStyle.LINE)
        assertEquals(7, weekLine.buckets.size)
        assertEquals(LocalDate.of(2026, 11, 30), weekLine.buckets.first().startDate)
        assertEquals(LocalDate.of(2026, 12, 6), weekLine.buckets.last().startDate)
    }

    @Test
    fun dstMonthEdgeBucketsStayStrictlyInsideSelectedMonth() {
        val nyZone = ZoneId.of("America/New_York")
        // March 2026 in NY contains spring-forward DST (March 8) and starts on Sunday March 1
        val midMarch = LocalDateTime.of(2026, 3, 15, 12, 0).atZone(nyZone).toInstant().toEpochMilli()
        val mar1 = LocalDateTime.of(2026, 3, 1, 9, 0).atZone(nyZone).toInstant().toEpochMilli()
        val mar8Dst = LocalDateTime.of(2026, 3, 8, 15, 0).atZone(nyZone).toInstant().toEpochMilli()
        val mar31 = LocalDateTime.of(2026, 3, 31, 22, 0).atZone(nyZone).toInstant().toEpochMilli()

        val sessions = listOf(
            session("m1", mar1, 20L * 60_000L),
            session("m8", mar8Dst, 35L * 60_000L),
            session("m31", mar31, 25L * 60_000L),
        )
        val snap = StudyStatisticsCalculator.calculate(sessions, emptyList(), StatsRange.THIS_MONTH, midMarch, nyZone)
        assertEquals(31, snap.dailyBuckets.size)
        assertEquals(LocalDate.of(2026, 3, 1), snap.weeklyBuckets.first().startDate)
        assertEquals(LocalDate.of(2026, 3, 2), snap.weeklyBuckets.first().endDateExclusive)
        assertEquals(LocalDate.of(2026, 3, 30), snap.weeklyBuckets.last().startDate)
        assertEquals(LocalDate.of(2026, 4, 1), snap.weeklyBuckets.last().endDateExclusive)
        assertEquals(80L * 60_000L, snap.weeklyBuckets.sumOf { it.totalDurationMs })
        assertEquals(80L * 60_000L, snap.dailyBuckets.sumOf { it.totalDurationMs })
    }

    @Test
    fun todayActivityUsesActualLocalDstHoursFor23And25HourDays() {
        val zone = ZoneId.of("America/New_York")

        // 2026-03-08: 23-hour spring-forward DST day (no 2:00 AM hour)
        val springNow = LocalDateTime.of(2026, 3, 8, 14, 0).atZone(zone).toInstant().toEpochMilli()
        val springSession = StudySession(
            "sp1", TimerMode.STOPWATCH, CompletionStatus.COMPLETED,
            springNow - 1_200_000L, springNow, 0L, 1_200_000L, null, null, null, false,
        )
        val springStats = StudyStatisticsCalculator.calculate(
            sessions = listOf(springSession),
            subjects = emptyList(),
            range = StatsRange.TODAY,
            nowWallMs = springNow,
            zoneId = zone,
        )
        assertEquals(23, springStats.hourlyBuckets.size)
        val springSeries = StudyStatisticsCalculator.resolveChartSeries(springStats, ChartGranularity.DAILY, ChartVisualStyle.BARS)
        assertEquals(23, springSeries.buckets.size)
        assertEquals(1_200_000L, springSeries.buckets.sumOf { it.totalDurationMs })
        assertEquals("14:00–15:00", springSeries.buckets.single { it.isCurrent }.detailLabel)

        // 2026-11-01: 25-hour fall-back DST day (two distinct 1:00 AM hours)
        val fallStart = LocalDate.of(2026, 11, 1).atStartOfDay(zone)
        val first1AmMs = fallStart.plusHours(1).plusMinutes(15).toInstant().toEpochMilli()
        val second1AmMs = fallStart.plusHours(2).plusMinutes(15).toInstant().toEpochMilli()
        val fallNow = fallStart.plusHours(12).toInstant().toEpochMilli()
        val fallStats = StudyStatisticsCalculator.calculate(
            sessions = listOf(
                StudySession("f1", TimerMode.STOPWATCH, CompletionStatus.COMPLETED, first1AmMs - 600_000L, first1AmMs, 0L, 600_000L, null, null, null, false),
                StudySession("f2", TimerMode.STOPWATCH, CompletionStatus.COMPLETED, second1AmMs - 900_000L, second1AmMs, 0L, 900_000L, null, null, null, false),
            ),
            subjects = emptyList(),
            range = StatsRange.TODAY,
            nowWallMs = fallNow,
            zoneId = zone,
        )
        assertEquals(25, fallStats.hourlyBuckets.size)
        // Unique bucket keys even across repeated local hour!
        assertEquals(25, fallStats.hourlyBuckets.map { it.bucketKey }.toSet().size)
        assertEquals(600_000L, fallStats.hourlyBuckets[1].totalDurationMs)
        assertEquals(900_000L, fallStats.hourlyBuckets[2].totalDurationMs)
        assertEquals("01:00–01:00", fallStats.hourlyBuckets[1].detailLabel)
        assertEquals("01:00–02:00", fallStats.hourlyBuckets[2].detailLabel)
    }

    @Test
    fun thisWeekIsDailyOnlyWithNoPreviousWeekSpillAndAllTimeSupportsWeeklyAndMonthly() {
        val zone = ZoneOffset.UTC
        val now = LocalDateTime.of(2026, 11, 30, 12, 0).toInstant(zone).toEpochMilli() // Monday
        val prevWeek = LocalDateTime.of(2026, 11, 25, 12, 0).toInstant(zone).toEpochMilli()
        val octSession = LocalDateTime.of(2026, 10, 10, 12, 0).toInstant(zone).toEpochMilli()
        val sessions = listOf(
            StudySession("w1", TimerMode.STOPWATCH, CompletionStatus.COMPLETED, now - 600_000L, now, 0L, 600_000L, null, null, null, false),
            StudySession("prev", TimerMode.STOPWATCH, CompletionStatus.COMPLETED, prevWeek - 1_800_000L, prevWeek, 0L, 1_800_000L, null, null, null, false),
            StudySession("oct", TimerMode.STOPWATCH, CompletionStatus.COMPLETED, octSession - 1_200_000L, octSession, 0L, 1_200_000L, null, null, null, false),
        )

        val weekStats = StudyStatisticsCalculator.calculate(sessions, emptyList(), StatsRange.THIS_WEEK, now, zone)
        // Even if WEEKLY granularity is passed, THIS_WEEK strictly returns its 7 daily buckets (no prev-week spill!)
        val weekBars = StudyStatisticsCalculator.resolveChartSeries(weekStats, ChartGranularity.WEEKLY, ChartVisualStyle.BARS)
        assertEquals(7, weekBars.buckets.size)
        assertEquals(600_000L, weekBars.buckets.sumOf { it.totalDurationMs })

        val allStats = StudyStatisticsCalculator.calculate(sessions, emptyList(), StatsRange.ALL_TIME, now, zone)
        val allMonthlyBars = StudyStatisticsCalculator.resolveChartSeries(allStats, ChartGranularity.MONTHLY, ChartVisualStyle.BARS)
        assertEquals(2, allMonthlyBars.buckets.size) // Oct 2026 & Nov 2026
        assertEquals(1_200_000L, allMonthlyBars.buckets[0].totalDurationMs)
        assertEquals(2_400_000L, allMonthlyBars.buckets[1].totalDurationMs)

        val allMonthlyLine = StudyStatisticsCalculator.resolveChartSeries(allStats, ChartGranularity.MONTHLY, ChartVisualStyle.LINE)
        assertTrue(allMonthlyLine.isLineChart)
        assertEquals(2, allMonthlyLine.buckets.size)

        val allWeeklyLine = StudyStatisticsCalculator.resolveChartSeries(allStats, ChartGranularity.WEEKLY, ChartVisualStyle.LINE)
        assertTrue(allWeeklyLine.isLineChart)
        assertEquals(allStats.weeklyBuckets.size, allWeeklyLine.buckets.size)
    }

    @Test
    fun statsPeriodModeDefaultsToCalendarAndRollingLabelsMatchSpecification() {
        assertEquals(StatsPeriodMode.ROLLING, StatsPeriodMode.fromStored(null))
        assertEquals(StatsPeriodMode.ROLLING, StatsPeriodMode.fromStored("unknown"))
        assertEquals(StatsPeriodMode.CALENDAR, StatsPeriodMode.fromStored("calendar"))
        assertEquals(StatsPeriodMode.ROLLING, StatsPeriodMode.fromStored("rolling"))
        assertEquals(StatsPeriodMode.ROLLING, StatsPeriodMode.fromStored("ROLLING"))

        assertEquals("Today", StatsRange.TODAY.labelFor(StatsPeriodMode.CALENDAR))
        assertEquals("This week", StatsRange.THIS_WEEK.labelFor(StatsPeriodMode.CALENDAR))
        assertEquals("This month", StatsRange.THIS_MONTH.labelFor(StatsPeriodMode.CALENDAR))
        assertEquals("All time", StatsRange.ALL_TIME.labelFor(StatsPeriodMode.CALENDAR))

        assertEquals("Last 24 hours", StatsRange.TODAY.labelFor(StatsPeriodMode.ROLLING))
        assertEquals("Last 7 days", StatsRange.THIS_WEEK.labelFor(StatsPeriodMode.ROLLING))
        assertEquals("Last 30 days", StatsRange.THIS_MONTH.labelFor(StatsPeriodMode.ROLLING))
        assertEquals("All time", StatsRange.ALL_TIME.labelFor(StatsPeriodMode.ROLLING))
    }

    @Test
    fun rollingLast24HoursCutsOffAccuratelyToNowWithHourlyBinsAndRangeScopedRecentSessions() {
        val zone = ZoneOffset.UTC
        // Mid-hour now: Mon Nov 30, 2026 14:35 UTC -> 24h cutoff is Sun Nov 29, 2026 14:35 UTC
        val nowMid = LocalDateTime.of(2026, 11, 30, 14, 35).toInstant(zone).toEpochMilli()
        val exactStart = nowMid - StudyStatisticsCalculator.ROLLING_24H_MS
        val subjects = listOf(
            Subject("math", "Math", 0xFF6C8CFFL, 1_000L),
            Subject("bio", "Biology", 0xFF4ADE80L, 2_000L),
        )
        val sessions = listOf(
            session("too-old", exactStart - 1L, 60L * 60_000L, subjectId = "bio"),
            session("at-cutoff", exactStart, 20L * 60_000L, subjectId = "math"),
            session("yesterday-eve", LocalDateTime.of(2026, 11, 29, 22, 10).toInstant(zone).toEpochMilli(), 30L * 60_000L, subjectId = "bio"),
            session("at-now", nowMid, 15L * 60_000L, subjectId = "math"),
            session("future-excl", nowMid + 1L, 45L * 60_000L, subjectId = "bio"),
        )

        val snap = StudyStatisticsCalculator.calculate(
            sessions = sessions,
            subjects = subjects,
            range = StatsRange.TODAY,
            nowWallMs = nowMid,
            zoneId = zone,
            periodMode = StatsPeriodMode.ROLLING,
        )
        assertEquals(StatsPeriodMode.ROLLING, snap.periodMode)
        assertEquals("Last 24 hours", snap.rangeLabel)
        assertEquals("Nov 29 14:35 – 14:35", snap.rangeDateLabel)
        assertEquals(
            "Hourly · Last 24h",
            StudyStatisticsCalculator.resolveChartSeries(snap, ChartGranularity.DAILY, ChartVisualStyle.BARS).caption,
        )
        assertEquals(65L * 60_000L, snap.totalDurationMs) // 20m + 30m + 15m
        assertEquals(3, snap.savedSessionCount)
        assertEquals(25, snap.hourlyBuckets.size) // Sun 14:35..15:00 through Mon 14:00..14:35
        assertEquals(65L * 60_000L, snap.hourlyBuckets.sumOf { it.totalDurationMs })
        assertEquals(3, snap.hourlyBuckets.sumOf { it.sessionCount })
        assertTrue(snap.hourlyBuckets.last().isCurrent)
        assertEquals("Sun 14:35–15:00", snap.hourlyBuckets.first().detailLabel)
        assertEquals("Mon 14:00–14:35", snap.hourlyBuckets.last().detailLabel)

        // Subject breakdown & recent sessions strictly follow the rolling 24h range
        assertEquals(2, snap.subjectBreakdown.size)
        assertEquals("math", snap.subjectBreakdown[0].subjectId)
        assertEquals(35L * 60_000L, snap.subjectBreakdown[0].totalDurationMs)
        assertEquals("bio", snap.subjectBreakdown[1].subjectId)
        assertEquals(30L * 60_000L, snap.subjectBreakdown[1].totalDurationMs)
        assertEquals(listOf("at-now", "yesterday-eve", "at-cutoff"), snap.recentSessions.map { it.id })

        // Exact top-of-hour now produces 24 hourly buckets and still captures a session ending at exact now
        val nowTop = LocalDateTime.of(2026, 11, 30, 14, 0).toInstant(zone).toEpochMilli()
        val topSnap = StudyStatisticsCalculator.calculate(
            sessions = listOf(
                session("top-old", nowTop - StudyStatisticsCalculator.ROLLING_24H_MS - 1L, 10L * 60_000L),
                session("top-start", nowTop - StudyStatisticsCalculator.ROLLING_24H_MS, 15L * 60_000L),
                session("top-now", nowTop, 25L * 60_000L),
            ),
            subjects = emptyList(),
            range = StatsRange.TODAY,
            nowWallMs = nowTop,
            zoneId = zone,
            periodMode = StatsPeriodMode.ROLLING,
        )
        assertEquals(24, topSnap.hourlyBuckets.size)
        assertEquals(40L * 60_000L, topSnap.hourlyBuckets.sumOf { it.totalDurationMs })
        assertEquals(25L * 60_000L, topSnap.hourlyBuckets.last().totalDurationMs)
        assertTrue(topSnap.hourlyBuckets.last().isCurrent)
    }

    @Test
    fun rolling7And30DaysUseTrueElapsedWindowsIncludingJustAfterMidnightAndPartialOldestDate() {
        val zone = ZoneOffset.UTC
        // Just after midnight: Tue Dec 1, 2026 00:05 UTC
        // True 7x24h cutoff = Tue Nov 24, 2026 00:05 UTC; True 30x24h cutoff = Sun Nov 1, 2026 00:05 UTC
        val nowWall = LocalDateTime.of(2026, 12, 1, 0, 5).toInstant(zone).toEpochMilli()
        val start7 = nowWall - StudyStatisticsCalculator.ROLLING_7D_MS
        val start30 = nowWall - StudyStatisticsCalculator.ROLLING_30D_MS

        val sessions = listOf(
            // Exactly outside and inside 30x24h (partial oldest date: Sun Nov 1)
            session("m30-out", start30 - 1L, 50L * 60_000L),
            session("m30-in-exact", start30, 40L * 60_000L),
            session("m30-partial-oldest", LocalDateTime.of(2026, 11, 1, 18, 0).toInstant(zone).toEpochMilli(), 15L * 60_000L),
            // Exactly outside and inside 7x24h (partial oldest date: Tue Nov 24)
            session("w7-out", start7 - 1L, 35L * 60_000L),
            session("w7-in-exact", start7, 20L * 60_000L),
            session("w7-partial-oldest", LocalDateTime.of(2026, 11, 24, 19, 30).toInstant(zone).toEpochMilli(), 10L * 60_000L),
            session("nov29-sun", LocalDateTime.of(2026, 11, 29, 20, 0).toInstant(zone).toEpochMilli(), 30L * 60_000L),
            // Exact now and future
            session("dec1-now", nowWall, 25L * 60_000L),
            session("dec1-future", nowWall + 1L, 60L * 60_000L),
        )

        val rolling7 = StudyStatisticsCalculator.calculate(
            sessions = sessions,
            subjects = emptyList(),
            range = StatsRange.THIS_WEEK,
            nowWallMs = nowWall,
            zoneId = zone,
            periodMode = StatsPeriodMode.ROLLING,
        )
        assertEquals("Last 7 days", rolling7.rangeLabel)
        assertEquals("Nov 24 – Dec 1", rolling7.rangeDateLabel)
        assertEquals(8, rolling7.dailyBuckets.size) // Nov 24 (partial) .. Dec 1 (partial)
        assertEquals(LocalDate.of(2026, 11, 24), rolling7.dailyBuckets.first().startDate)
        assertEquals(LocalDate.of(2026, 12, 1), rolling7.dailyBuckets.last().startDate)
        assertEquals("Nov 24", rolling7.dailyBuckets.first().shortLabel)
        assertEquals("Dec 1", rolling7.dailyBuckets.last().shortLabel)
        // Includes w7-in-exact (20) + w7-partial-oldest (10) + nov29-sun (30) + dec1-now (25) = 85m; excludes w7-out & dec1-future!
        assertEquals(85L * 60_000L, rolling7.totalDurationMs)
        assertEquals(4, rolling7.savedSessionCount)
        assertEquals(85L * 60_000L, rolling7.dailyBuckets.sumOf { it.totalDurationMs })
        assertEquals(4, rolling7.dailyBuckets.sumOf { it.sessionCount })
        // Partial oldest date bucket holds both Nov 24 eligible sessions (20m + 10m = 30m)
        assertEquals(30L * 60_000L, rolling7.dailyBuckets.first().totalDurationMs)
        assertEquals(listOf("dec1-now", "nov29-sun", "w7-partial-oldest", "w7-in-exact"), rolling7.recentSessions.map { it.id })
        // Calendar Mon–Sun weekly goal seam preserved untouched!
        val calWeekBounds = StudyStatisticsCalculator.computeBounds(StatsRange.THIS_WEEK, nowWall, zone, StatsPeriodMode.CALENDAR)
        assertEquals(
            computeActualWeeklyMinutes(sessions, calWeekBounds.startWallMs!!, calWeekBounds.endWallMs!!),
            rolling7.thisWeekActualMinutes,
        )

        val rolling30 = StudyStatisticsCalculator.calculate(
            sessions = sessions,
            subjects = emptyList(),
            range = StatsRange.THIS_MONTH,
            nowWallMs = nowWall,
            zoneId = zone,
            periodMode = StatsPeriodMode.ROLLING,
        )
        assertEquals("Last 30 days", rolling30.rangeLabel)
        assertEquals("Nov 1 – Dec 1", rolling30.rangeDateLabel)
        assertEquals(31, rolling30.dailyBuckets.size) // Nov 1 (partial) .. Dec 1 (partial)
        assertEquals(LocalDate.of(2026, 11, 1), rolling30.dailyBuckets.first().startDate)
        assertEquals(LocalDate.of(2026, 12, 1), rolling30.dailyBuckets.last().startDate)
        // Includes m30-in-exact (40) + m30-partial-oldest (15) + w7-out (35) + w7-in-exact (20) + w7-partial-oldest (10) + nov29-sun (30) + dec1-now (25) = 175m
        assertEquals(175L * 60_000L, rolling30.totalDurationMs)
        assertEquals(7, rolling30.savedSessionCount)
        assertEquals(175L * 60_000L, rolling30.dailyBuckets.sumOf { it.totalDurationMs })
        assertEquals(7, rolling30.dailyBuckets.sumOf { it.sessionCount })
        assertEquals(175L * 60_000L, rolling30.weeklyBuckets.sumOf { it.totalDurationMs })
        assertEquals(7, rolling30.weeklyBuckets.sumOf { it.sessionCount })
        // Partial oldest date bucket holds both Nov 1 eligible sessions (40m + 15m = 55m)
        assertEquals(55L * 60_000L, rolling30.dailyBuckets.first().totalDurationMs)
        assertEquals(55L * 60_000L, rolling30.weeklyBuckets.first().totalDurationMs)
        assertEquals(
            listOf("dec1-now", "nov29-sun", "w7-partial-oldest", "w7-in-exact", "w7-out", "m30-partial-oldest", "m30-in-exact"),
            rolling30.recentSessions.map { it.id },
        )

        // ALL_TIME semantics are identical between Calendar and Rolling
        val allCal = StudyStatisticsCalculator.calculate(sessions, emptyList(), StatsRange.ALL_TIME, nowWall, zone, StatsPeriodMode.CALENDAR)
        val allRoll = StudyStatisticsCalculator.calculate(sessions, emptyList(), StatsRange.ALL_TIME, nowWall, zone, StatsPeriodMode.ROLLING)
        assertEquals("All time", allRoll.rangeLabel)
        assertEquals(allCal.totalDurationMs, allRoll.totalDurationMs)
        assertEquals(allCal.savedSessionCount, allRoll.savedSessionCount)
        assertEquals(allCal.weeklyBuckets, allRoll.weeklyBuckets)
        assertEquals(allCal.monthlyBuckets, allRoll.monthlyBuckets)
        assertEquals(allCal.recentSessions, allRoll.recentSessions)
    }

    @Test
    fun rolling24h7d30dConserveAllTimeAcrossDstSpringForwardFallBackAndLocalDateCrossings() {
        val nyZone = ZoneId.of("America/New_York")

        // 1. 24h Spring-forward: Sun Mar 8, 2026 14:00 EDT -> 24 real hours ago is Sat Mar 7, 2026 13:00 EST
        val springNow = LocalDateTime.of(2026, 3, 8, 14, 0).atZone(nyZone).toInstant().toEpochMilli()
        val sat1300Est = LocalDateTime.of(2026, 3, 7, 13, 0).atZone(nyZone).toInstant().toEpochMilli()
        val sun0315Edt = LocalDateTime.of(2026, 3, 8, 3, 15).atZone(nyZone).toInstant().toEpochMilli()

        val spring24 = StudyStatisticsCalculator.calculate(
            sessions = listOf(
                session("before-24h", sat1300Est - 1L, 30L * 60_000L),
                session("at-24h", sat1300Est, 20L * 60_000L),
                session("post-spring", sun0315Edt, 25L * 60_000L),
            ),
            subjects = emptyList(),
            range = StatsRange.TODAY,
            nowWallMs = springNow,
            zoneId = nyZone,
            periodMode = StatsPeriodMode.ROLLING,
        )
        assertEquals(24, spring24.hourlyBuckets.size)
        assertEquals(24, spring24.hourlyBuckets.map { it.bucketKey }.toSet().size)
        assertEquals("Mar 7 13:00 – 14:00", spring24.rangeDateLabel)
        assertEquals(45L * 60_000L, spring24.totalDurationMs)
        assertEquals(45L * 60_000L, spring24.hourlyBuckets.sumOf { it.totalDurationMs })

        // 2. 7x24h & 30x24h across Spring-forward DST just after midnight (Mon Mar 9, 2026 00:30 EDT):
        // 7x24h crosses into Sun Mar 1 23:30 EST (9 local dates: Mar 1..Mar 9!)
        // 30x24h crosses into Fri Feb 6 23:30 EST (32 local dates: Feb 6..Mar 9!)
        val postSpringMidnight = LocalDateTime.of(2026, 3, 9, 0, 30).atZone(nyZone).toInstant().toEpochMilli()
        val start7Spring = postSpringMidnight - StudyStatisticsCalculator.ROLLING_7D_MS
        val start30Spring = postSpringMidnight - StudyStatisticsCalculator.ROLLING_30D_MS

        assertEquals(LocalDate.of(2026, 3, 1), java.time.Instant.ofEpochMilli(start7Spring).atZone(nyZone).toLocalDate())
        assertEquals(LocalDate.of(2026, 2, 6), java.time.Instant.ofEpochMilli(start30Spring).atZone(nyZone).toLocalDate())

        val dstCrossSessions = listOf(
            session("m30-out", start30Spring - 1L, 45L * 60_000L),
            session("m30-oldest-partial", start30Spring, 33_333L), // Feb 6 23:30 EST (partial oldest date!)
            session("w7-out", start7Spring - 1L, 25L * 60_000L),
            session("w7-oldest-partial", start7Spring, 12_345L), // Mar 1 23:30 EST (partial oldest date!)
            session("mar8-dst", sun0315Edt, 44_444L),
            session("mar9-now", postSpringMidnight, 55_555L),
            session("mar9-future", postSpringMidnight + 1L, 99_999L),
        )

        val spring7 = StudyStatisticsCalculator.calculate(
            sessions = dstCrossSessions,
            subjects = emptyList(),
            range = StatsRange.THIS_WEEK,
            nowWallMs = postSpringMidnight,
            zoneId = nyZone,
            periodMode = StatsPeriodMode.ROLLING,
        )
        assertEquals("Mar 1 – Mar 9", spring7.rangeDateLabel)
        assertEquals(9, spring7.dailyBuckets.size)
        assertEquals(12_345L + 44_444L + 55_555L, spring7.totalDurationMs)
        assertEquals(spring7.totalDurationMs, spring7.dailyBuckets.sumOf { it.totalDurationMs })
        assertEquals(3, spring7.dailyBuckets.sumOf { it.sessionCount })
        assertEquals(12_345L, spring7.dailyBuckets.first().totalDurationMs)

        val spring30 = StudyStatisticsCalculator.calculate(
            sessions = dstCrossSessions,
            subjects = emptyList(),
            range = StatsRange.THIS_MONTH,
            nowWallMs = postSpringMidnight,
            zoneId = nyZone,
            periodMode = StatsPeriodMode.ROLLING,
        )
        assertEquals("Feb 6 – Mar 9", spring30.rangeDateLabel)
        assertEquals(32, spring30.dailyBuckets.size)
        val expected30Ms = 33_333L + 25L * 60_000L + 12_345L + 44_444L + 55_555L
        assertEquals(expected30Ms, spring30.totalDurationMs)
        assertEquals(expected30Ms, spring30.dailyBuckets.sumOf { it.totalDurationMs })
        assertEquals(5, spring30.dailyBuckets.sumOf { it.sessionCount })
        assertEquals(expected30Ms, spring30.weeklyBuckets.sumOf { it.totalDurationMs })
        assertEquals(5, spring30.weeklyBuckets.sumOf { it.sessionCount })
        assertEquals(33_333L, spring30.dailyBuckets.first().totalDurationMs)

        // 3. Fall-back DST: Sun Nov 1, 2026 14:00 EST -> 24h keeps both 1:00 AM hours distinct
        val fallStart = LocalDate.of(2026, 11, 1).atStartOfDay(nyZone)
        val first1AmMs = fallStart.plusHours(1).plusMinutes(20).toInstant().toEpochMilli()
        val second1AmMs = fallStart.plusHours(2).plusMinutes(20).toInstant().toEpochMilli()
        val fallNow = fallStart.plusHours(15).toInstant().toEpochMilli() // 14:00 EST

        val fall24 = StudyStatisticsCalculator.calculate(
            sessions = listOf(
                session("fb1", first1AmMs, 15L * 60_000L),
                session("fb2", second1AmMs, 25L * 60_000L),
            ),
            subjects = emptyList(),
            range = StatsRange.TODAY,
            nowWallMs = fallNow,
            zoneId = nyZone,
            periodMode = StatsPeriodMode.ROLLING,
        )
        assertEquals(24, fall24.hourlyBuckets.size)
        assertEquals(24, fall24.hourlyBuckets.map { it.bucketKey }.toSet().size)
        assertEquals(40L * 60_000L, fall24.totalDurationMs)
        assertEquals(40L * 60_000L, fall24.hourlyBuckets.sumOf { it.totalDurationMs })
        assertEquals(15L * 60_000L, fall24.hourlyBuckets.single { it.shortLabel == "1a" }.totalDurationMs)
        assertEquals(25L * 60_000L, fall24.hourlyBuckets.single { it.shortLabel == "1a*" }.totalDurationMs)

        // 4. Local-date crossing across timezones (same instant falls on Nov 1 in NY vs Nov 2 in UTC)
        val lateNyWall = LocalDateTime.of(2026, 11, 1, 23, 30).atZone(nyZone).toInstant().toEpochMilli()
        val checkNow = lateNyWall + StudyStatisticsCalculator.ROLLING_7D_MS // exact 7x24h later -> included in BOTH zones!
        val nyRoll7 = StudyStatisticsCalculator.calculate(
            sessions = listOf(session("tz-edge", lateNyWall, 30L * 60_000L)),
            subjects = emptyList(),
            range = StatsRange.THIS_WEEK,
            nowWallMs = checkNow,
            zoneId = nyZone,
            periodMode = StatsPeriodMode.ROLLING,
        )
        val utcRoll7 = StudyStatisticsCalculator.calculate(
            sessions = listOf(session("tz-edge", lateNyWall, 30L * 60_000L)),
            subjects = emptyList(),
            range = StatsRange.THIS_WEEK,
            nowWallMs = checkNow,
            zoneId = ZoneOffset.UTC,
            periodMode = StatsPeriodMode.ROLLING,
        )
        assertEquals(30L * 60_000L, nyRoll7.totalDurationMs)
        assertEquals(30L * 60_000L, utcRoll7.totalDurationMs)
        // Same instant buckets onto its true local date in each timezone (Nov 1 in NY vs Nov 2 in UTC)
        assertEquals(LocalDate.of(2026, 11, 1), nyRoll7.dailyBuckets.single { it.totalDurationMs > 0L }.startDate)
        assertEquals(LocalDate.of(2026, 11, 2), utcRoll7.dailyBuckets.single { it.totalDurationMs > 0L }.startDate)
    }
}
