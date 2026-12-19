package com.studytimer.app.domain.stats

import com.studytimer.app.domain.learning.computeActualWeeklyMinutes
import com.studytimer.app.domain.model.CompletionStatus
import com.studytimer.app.domain.model.StudySession
import com.studytimer.app.domain.model.Subject
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale

enum class StatsPeriodMode(val label: String) {
    ROLLING("Rolling"),
    CALENDAR("Calendar");

    companion object {
        fun fromStored(raw: String?, fallback: StatsPeriodMode = ROLLING): StatsPeriodMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: fallback
    }
}

enum class StatsRange(val label: String) {
    TODAY("Today"),
    THIS_WEEK("This week"),
    THIS_MONTH("This month"),
    ALL_TIME("All time");

    fun labelFor(periodMode: StatsPeriodMode): String = when (periodMode) {
        StatsPeriodMode.CALENDAR -> label
        StatsPeriodMode.ROLLING -> when (this) {
            TODAY -> "Last 24 hours"
            THIS_WEEK -> "Last 7 days"
            THIS_MONTH -> "Last 30 days"
            ALL_TIME -> "All time"
        }
    }
}

enum class ChartGranularity(val label: String) {
    DAILY("Daily"),
    WEEKLY("Weekly"),
    MONTHLY("Monthly"),
}

enum class ChartVisualStyle(val label: String) {
    BARS("Bars"),
    LINE("Line"),
}

data class ResolvedChartSeries(
    val buckets: List<TimeBucket>,
    val caption: String,
    val isLineChart: Boolean,
)

data class CalendarBounds(
    val startWallMs: Long?,
    val endWallMs: Long?,
    val startDate: LocalDate?,
    val endDateExclusive: LocalDate?,
)

data class SubjectBreakdownItem(
    val subjectId: String?,
    val subjectName: String,
    val colorHex: Long,
    val totalDurationMs: Long,
    val sessionCount: Int,
    val shareFraction: Float,
)

data class TimeBucket(
    val startDate: LocalDate,
    val endDateExclusive: LocalDate,
    val shortLabel: String,
    val accessibleLabel: String,
    val totalDurationMs: Long,
    val sessionCount: Int,
    val isCurrent: Boolean = false,
    val bucketKey: String = "${startDate}_${endDateExclusive}",
    val detailLabel: String = accessibleLabel,
)

data class StudyStatisticsSnapshot(
    val range: StatsRange,
    val bounds: CalendarBounds,
    val rangeDateLabel: String,
    val totalDurationMs: Long,
    val savedSessionCount: Int,
    val completedSessionCount: Int,
    val finishedEarlyCount: Int,
    val manualSessionCount: Int,
    val averageSessionDurationMs: Long,
    val subjectBreakdown: List<SubjectBreakdownItem>,
    val hourlyBuckets: List<TimeBucket> = emptyList(),
    val dailyBuckets: List<TimeBucket>,
    val weeklyBuckets: List<TimeBucket>,
    val monthlyBuckets: List<TimeBucket> = emptyList(),
    val recentWeeklyTrendBuckets: List<TimeBucket>,
    val thisWeekActualMinutes: Int,
    val periodMode: StatsPeriodMode = StatsPeriodMode.CALENDAR,
    val recentSessions: List<StudySession> = emptyList(),
) {
    val rangeLabel: String
        get() = range.labelFor(periodMode)
}

/**
 * Pure Kotlin statistics engine backed by saved [StudySession] records.
 *
 * Calendar rules:
 * - Uses local half-open calendar boundaries `[start, end)` via [LocalDate.atStartOfDay] so
 *   23-hour spring-forward and 25-hour fall-back DST days are handled accurately.
 * - Weeks always start on Monday ([DayOfWeek.MONDAY]) and run Mon–Sun.
 * - Each saved session's entire `durationMs` is attributed to its local completion date
 *   (`endedAtWallMs` in [zoneId]), matching [computeActualWeeklyMinutes].
 * - Total duration and average duration include all saved sessions in range; completed count
 *   counts sessions with [CompletionStatus.COMPLETED] (excluding [CompletionStatus.FINISHED_EARLY]).
 * - Non-null existing `subjectId` values count under their respective subject; only `null` or
 *   missing/deleted subject IDs attribute to `Unassigned`.
 */
object StudyStatisticsCalculator {

    const val UNASSIGNED_SUBJECT_NAME = "Unassigned"
    const val UNASSIGNED_COLOR_HEX = 0xFF6E778AL

    const val ROLLING_24H_MS = 24L * 3_600_000L
    const val ROLLING_7D_MS = 7L * ROLLING_24H_MS
    const val ROLLING_30D_MS = 30L * ROLLING_24H_MS

    private const val MAX_ZERO_FILLED_ALL_TIME_DAYS = 14L
    private const val MAX_ZERO_FILLED_ALL_TIME_WEEKS = 12L
    private const val MAX_ZERO_FILLED_ALL_TIME_MONTHS = 12L
    private const val RECENT_TREND_WEEKS = 4

    private val DAY_SHORT_FORMAT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("EEE", Locale.US)
    private val WEEKDAY_MONTH_DAY_FORMAT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)
    private val MONTH_DAY_FORMAT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("MMM d", Locale.US)
    private val MONTH_DAY_YEAR_FORMAT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("MMM d, uuuu", Locale.US)
    private val MONTH_DAY_SHORT_YEAR_FORMAT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("MMM d ''yy", Locale.US)
    private val ACCESSIBLE_DATE_FORMAT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("EEE, MMM d, uuuu", Locale.US)
    private val MONTH_SHORT_FORMAT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("MMM", Locale.US)
    private val MONTH_SHORT_YEAR_FORMAT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("MMM ''yy", Locale.US)
    private val MONTH_FULL_YEAR_FORMAT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("MMMM uuuu", Locale.US)
    private val HOUR_ACCESSIBLE_FORMAT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("HH:mm z", Locale.US)
    private val ROLLING_HOUR_ACCESSIBLE_FORMAT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("EEE, MMM d HH:mm z", Locale.US)
    private val HOUR_DETAIL_FORMAT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("HH:mm", Locale.US)

    fun defaultHighlightedBucketIndex(buckets: List<TimeBucket>): Int? {
        if (buckets.isEmpty()) return null
        return buckets.indexOfLast { it.totalDurationMs > 0L }
            .takeIf { it >= 0 }
            ?: buckets.indexOfLast { it.isCurrent }.takeIf { it >= 0 }
    }

    /**
     * Computes the initial first-visible-item index for a horizontally scrollable chart so the
     * default highlighted bucket enters the viewport with leading context without pushing it off-screen.
     */
    fun initialScrollAnchorIndex(
        selectedIndex: Int?,
        bucketCount: Int,
        leadingContext: Int = 2,
    ): Int {
        if (selectedIndex == null || bucketCount <= 0) return 0
        val clampedSelected = selectedIndex.coerceIn(0, bucketCount - 1)
        return (clampedSelected - leadingContext.coerceAtLeast(0)).coerceAtLeast(0)
    }

    /**
     * Resolves the exact chart series and legible caption for the active range, granularity, and visual style:
     * - `TODAY`: always shows strictly today (`dailyBuckets`, 1 day) in BOTH Bars and Line views.
     * - `LINE`: always plots daily points strictly bounded to the selected range (`dailyBuckets`),
     *   including when switching to Line while viewing weekly aggregate bars in `THIS_MONTH`.
     * - `BARS` + `WEEKLY`: keeps the 4-week rolling bars for `THIS_WEEK`, clipped in-month weekly
     *   aggregate bars for `THIS_MONTH`, and chronological weekly bars for `ALL_TIME`.
     */
    fun resolveChartSeries(
        stats: StudyStatisticsSnapshot,
        granularity: ChartGranularity,
        visualStyle: ChartVisualStyle,
    ): ResolvedChartSeries {
        val isLine = visualStyle == ChartVisualStyle.LINE
        return when (stats.range) {
            StatsRange.TODAY -> ResolvedChartSeries(
                buckets = stats.hourlyBuckets,
                caption = if (stats.periodMode == StatsPeriodMode.ROLLING) {
                    "Hourly · Last 24h"
                } else {
                    "Hourly · ${stats.rangeDateLabel}"
                },
                isLineChart = isLine,
            )

            StatsRange.THIS_WEEK -> ResolvedChartSeries(
                buckets = stats.dailyBuckets,
                caption = stats.rangeDateLabel,
                isLineChart = isLine,
            )

            StatsRange.THIS_MONTH -> {
                if (isLine || granularity != ChartGranularity.WEEKLY) {
                    ResolvedChartSeries(
                        buckets = stats.dailyBuckets,
                        caption = if (isLine) "Daily · ${stats.rangeDateLabel}" else stats.rangeDateLabel,
                        isLineChart = isLine,
                    )
                } else {
                    ResolvedChartSeries(
                        buckets = stats.weeklyBuckets,
                        caption = "Weekly · ${stats.rangeDateLabel}",
                        isLineChart = false,
                    )
                }
            }

            StatsRange.ALL_TIME -> {
                if (granularity == ChartGranularity.MONTHLY) {
                    ResolvedChartSeries(
                        buckets = stats.monthlyBuckets,
                        caption = "Monthly · ${stats.rangeDateLabel}",
                        isLineChart = isLine,
                    )
                } else {
                    ResolvedChartSeries(
                        buckets = stats.weeklyBuckets,
                        caption = "Weekly · ${stats.rangeDateLabel}",
                        isLineChart = isLine,
                    )
                }
            }
        }
    }

    fun formatRangeDateLabel(
        range: StatsRange,
        bounds: CalendarBounds,
        dailyBuckets: List<TimeBucket>,
        today: LocalDate,
        periodMode: StatsPeriodMode = StatsPeriodMode.CALENDAR,
        nowWallMs: Long? = null,
        zoneId: ZoneId? = null,
    ): String = when (range) {
        StatsRange.TODAY -> {
            if (periodMode == StatsPeriodMode.ROLLING && bounds.startWallMs != null && nowWallMs != null && zoneId != null) {
                val startZdt = Instant.ofEpochMilli(bounds.startWallMs).atZone(zoneId)
                val endZdt = Instant.ofEpochMilli(nowWallMs).atZone(zoneId)
                if (startZdt.toLocalDate() == endZdt.toLocalDate()) {
                    "${startZdt.format(MONTH_DAY_FORMAT)} ${startZdt.format(HOUR_DETAIL_FORMAT)}–${endZdt.format(HOUR_DETAIL_FORMAT)}"
                } else {
                    "${startZdt.format(MONTH_DAY_FORMAT)} ${startZdt.format(HOUR_DETAIL_FORMAT)} – ${endZdt.format(HOUR_DETAIL_FORMAT)}"
                }
            } else {
                (bounds.startDate ?: today).format(ACCESSIBLE_DATE_FORMAT)
            }
        }

        StatsRange.THIS_WEEK -> {
            if (periodMode == StatsPeriodMode.ROLLING) {
                val start = bounds.startDate ?: today.minusDays(7)
                val endIncl = (bounds.endDateExclusive ?: today.plusDays(1)).minusDays(1)
                formatShortRollingDateSpan(start, endIncl)
            } else {
                val start = bounds.startDate ?: today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                val endIncl = (bounds.endDateExclusive ?: start.plusWeeks(1)).minusDays(1)
                "${start.format(WEEKDAY_MONTH_DAY_FORMAT)} – ${endIncl.format(WEEKDAY_MONTH_DAY_FORMAT)}"
            }
        }

        StatsRange.THIS_MONTH -> {
            if (periodMode == StatsPeriodMode.ROLLING) {
                val start = bounds.startDate ?: today.minusDays(30)
                val endIncl = (bounds.endDateExclusive ?: today.plusDays(1)).minusDays(1)
                formatShortRollingDateSpan(start, endIncl)
            } else {
                val start = bounds.startDate ?: today.withDayOfMonth(1)
                val endIncl = (bounds.endDateExclusive ?: start.plusMonths(1)).minusDays(1)
                "${start.format(MONTH_DAY_FORMAT)} – ${endIncl.format(MONTH_DAY_YEAR_FORMAT)}"
            }
        }

        StatsRange.ALL_TIME -> {
            if (dailyBuckets.isEmpty()) {
                "All saved sessions"
            } else {
                val first = dailyBuckets.first().startDate
                val last = dailyBuckets.last().startDate
                if (first == last) {
                    first.format(MONTH_DAY_YEAR_FORMAT)
                } else {
                    "${first.format(MONTH_DAY_YEAR_FORMAT)} – ${last.format(MONTH_DAY_YEAR_FORMAT)}"
                }
            }
        }
    }

    private fun formatShortRollingDateSpan(start: LocalDate, endIncl: LocalDate): String =
        if (start.year == endIncl.year) {
            "${start.format(MONTH_DAY_FORMAT)} – ${endIncl.format(MONTH_DAY_FORMAT)}"
        } else {
            "${start.format(MONTH_DAY_SHORT_YEAR_FORMAT)} – ${endIncl.format(MONTH_DAY_SHORT_YEAR_FORMAT)}"
        }

    fun computeBounds(
        range: StatsRange,
        nowWallMs: Long,
        zoneId: ZoneId,
        periodMode: StatsPeriodMode = StatsPeriodMode.CALENDAR,
    ): CalendarBounds {
        val nowInstant = Instant.ofEpochMilli(nowWallMs)
        val today = nowInstant.atZone(zoneId).toLocalDate()
        if (periodMode == StatsPeriodMode.ROLLING) {
            val endWallMs = nowWallMs + 1L
            return when (range) {
                StatsRange.TODAY -> {
                    val startWallMs = nowWallMs - ROLLING_24H_MS
                    CalendarBounds(
                        startWallMs = startWallMs,
                        endWallMs = endWallMs,
                        startDate = Instant.ofEpochMilli(startWallMs).atZone(zoneId).toLocalDate(),
                        endDateExclusive = today.plusDays(1),
                    )
                }

                StatsRange.THIS_WEEK -> {
                    val startWallMs = nowWallMs - ROLLING_7D_MS
                    CalendarBounds(
                        startWallMs = startWallMs,
                        endWallMs = endWallMs,
                        startDate = Instant.ofEpochMilli(startWallMs).atZone(zoneId).toLocalDate(),
                        endDateExclusive = today.plusDays(1),
                    )
                }

                StatsRange.THIS_MONTH -> {
                    val startWallMs = nowWallMs - ROLLING_30D_MS
                    CalendarBounds(
                        startWallMs = startWallMs,
                        endWallMs = endWallMs,
                        startDate = Instant.ofEpochMilli(startWallMs).atZone(zoneId).toLocalDate(),
                        endDateExclusive = today.plusDays(1),
                    )
                }

                StatsRange.ALL_TIME -> CalendarBounds(
                    startWallMs = null,
                    endWallMs = null,
                    startDate = null,
                    endDateExclusive = null,
                )
            }
        }

        return when (range) {
            StatsRange.TODAY -> {
                val tomorrow = today.plusDays(1)
                CalendarBounds(
                    startWallMs = today.atStartOfDay(zoneId).toInstant().toEpochMilli(),
                    endWallMs = tomorrow.atStartOfDay(zoneId).toInstant().toEpochMilli(),
                    startDate = today,
                    endDateExclusive = tomorrow,
                )
            }

            StatsRange.THIS_WEEK -> {
                val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                val nextMonday = monday.plusWeeks(1)
                CalendarBounds(
                    startWallMs = monday.atStartOfDay(zoneId).toInstant().toEpochMilli(),
                    endWallMs = nextMonday.atStartOfDay(zoneId).toInstant().toEpochMilli(),
                    startDate = monday,
                    endDateExclusive = nextMonday,
                )
            }

            StatsRange.THIS_MONTH -> {
                val firstOfMonth = today.withDayOfMonth(1)
                val firstOfNextMonth = firstOfMonth.plusMonths(1)
                CalendarBounds(
                    startWallMs = firstOfMonth.atStartOfDay(zoneId).toInstant().toEpochMilli(),
                    endWallMs = firstOfNextMonth.atStartOfDay(zoneId).toInstant().toEpochMilli(),
                    startDate = firstOfMonth,
                    endDateExclusive = firstOfNextMonth,
                )
            }

            StatsRange.ALL_TIME -> CalendarBounds(
                startWallMs = null,
                endWallMs = null,
                startDate = null,
                endDateExclusive = null,
            )
        }
    }

    /**
     * Reuses [computeActualWeeklyMinutes] with the exact Monday-based local half-open week
     * bounds so the regular weekly total and the reserved weekly-goal seam always stay in sync.
     */
    fun computeCurrentWeekMinutes(
        sessions: List<StudySession>,
        nowWallMs: Long,
        zoneId: ZoneId,
    ): Int {
        val weekBounds = computeBounds(StatsRange.THIS_WEEK, nowWallMs, zoneId, StatsPeriodMode.CALENDAR)
        val start = weekBounds.startWallMs ?: return 0
        val end = weekBounds.endWallMs ?: return 0
        return computeActualWeeklyMinutes(
            sessions = sessions,
            weekStartWallMs = start,
            weekEndWallMs = end,
        )
    }

    fun calculate(
        sessions: List<StudySession>,
        subjects: List<Subject>,
        range: StatsRange,
        nowWallMs: Long,
        zoneId: ZoneId,
        periodMode: StatsPeriodMode = StatsPeriodMode.CALENDAR,
    ): StudyStatisticsSnapshot {
        val today = Instant.ofEpochMilli(nowWallMs).atZone(zoneId).toLocalDate()
        val currentMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val bounds = computeBounds(range, nowWallMs, zoneId, periodMode)

        val inRange = if (bounds.startWallMs != null && bounds.endWallMs != null) {
            sessions.filter { it.endedAtWallMs >= bounds.startWallMs && it.endedAtWallMs < bounds.endWallMs }
        } else {
            sessions
        }
        val recentSessions = inRange.sortedWith(
            compareByDescending<StudySession> { it.endedAtWallMs }
                .thenByDescending { it.startedAtWallMs }
                .thenBy { it.id }
        )

        val totalDurationMs = inRange.sumOf { it.durationMs.coerceAtLeast(0L) }
        val savedCount = inRange.size
        val completedCount = inRange.count { it.completionStatus == CompletionStatus.COMPLETED }
        val finishedEarlyCount = inRange.count { it.completionStatus == CompletionStatus.FINISHED_EARLY }
        val manualCount = inRange.count { it.isManualEntry }
        val averageDurationMs = if (savedCount > 0) totalDurationMs / savedCount else 0L

        val subjectsById = subjects.associateBy { it.id }
        val subjectBreakdown = buildSubjectBreakdown(
            sessionsInRange = inRange,
            subjectsById = subjectsById,
            totalDurationMs = totalDurationMs,
        )

        val hourlyBuckets = if (range == StatsRange.TODAY) {
            if (periodMode == StatsPeriodMode.ROLLING && bounds.startWallMs != null) {
                buildRollingHourlyBuckets(
                    sessionsInRange = inRange,
                    startWallMs = bounds.startWallMs,
                    nowWallMs = nowWallMs,
                    zoneId = zoneId,
                )
            } else {
                buildHourlyBuckets(
                    sessionsInRange = inRange,
                    today = today,
                    nowWallMs = nowWallMs,
                    zoneId = zoneId,
                )
            }
        } else {
            emptyList()
        }

        val dailyBuckets = buildDailyBuckets(
            sessionsInRange = inRange,
            range = range,
            bounds = bounds,
            today = today,
            nowWallMs = nowWallMs,
            zoneId = zoneId,
            periodMode = periodMode,
        )

        val weeklyBuckets = buildWeeklyBuckets(
            sessionsInRange = inRange,
            range = range,
            bounds = bounds,
            currentMonday = currentMonday,
            zoneId = zoneId,
        )

        val recentWeeklyTrendBuckets = buildRecentWeeklyTrend(
            allSessions = sessions,
            currentMonday = currentMonday,
            zoneId = zoneId,
        )

        val thisWeekActualMinutes = computeCurrentWeekMinutes(
            sessions = sessions,
            nowWallMs = nowWallMs,
            zoneId = zoneId,
        )

        val rangeDateLabel = formatRangeDateLabel(
            range = range,
            bounds = bounds,
            dailyBuckets = dailyBuckets,
            today = today,
            periodMode = periodMode,
            nowWallMs = nowWallMs,
            zoneId = zoneId,
        )

        val monthlyBuckets = if (range == StatsRange.ALL_TIME) {
            buildMonthlyBuckets(
                sessionsInRange = inRange,
                today = today,
                zoneId = zoneId,
            )
        } else {
            emptyList()
        }

        return StudyStatisticsSnapshot(
            range = range,
            bounds = bounds,
            rangeDateLabel = rangeDateLabel,
            totalDurationMs = totalDurationMs,
            savedSessionCount = savedCount,
            completedSessionCount = completedCount,
            finishedEarlyCount = finishedEarlyCount,
            manualSessionCount = manualCount,
            averageSessionDurationMs = averageDurationMs,
            subjectBreakdown = subjectBreakdown,
            hourlyBuckets = hourlyBuckets,
            dailyBuckets = dailyBuckets,
            weeklyBuckets = weeklyBuckets,
            monthlyBuckets = monthlyBuckets,
            recentWeeklyTrendBuckets = recentWeeklyTrendBuckets,
            thisWeekActualMinutes = thisWeekActualMinutes,
            periodMode = periodMode,
            recentSessions = recentSessions,
        )
    }

    private fun buildSubjectBreakdown(
        sessionsInRange: List<StudySession>,
        subjectsById: Map<String, Subject>,
        totalDurationMs: Long,
    ): List<SubjectBreakdownItem> {
        if (sessionsInRange.isEmpty()) return emptyList()

        data class Acc(
            val subjectId: String?,
            val name: String,
            val colorHex: Long,
            var durationMs: Long = 0L,
            var count: Int = 0,
        )

        val grouped = LinkedHashMap<String?, Acc>()
        for (session in sessionsInRange) {
            val resolvedSubject = session.subjectId?.let { subjectsById[it] }
            val key = resolvedSubject?.id
            val acc = grouped.getOrPut(key) {
                if (resolvedSubject != null) {
                    Acc(
                        subjectId = resolvedSubject.id,
                        name = resolvedSubject.name,
                        colorHex = resolvedSubject.colorHex,
                    )
                } else {
                    Acc(
                        subjectId = null,
                        name = UNASSIGNED_SUBJECT_NAME,
                        colorHex = UNASSIGNED_COLOR_HEX,
                    )
                }
            }
            acc.durationMs += session.durationMs.coerceAtLeast(0L)
            acc.count += 1
        }

        return grouped.values
            .sortedWith(
                compareByDescending<Acc> { it.durationMs }
                    .thenBy { it.subjectId == null } // Named subjects ahead of Unassigned on ties
                    .thenBy { it.name.lowercase(Locale.US) }
            )
            .map { acc ->
                val share = if (totalDurationMs > 0L) {
                    (acc.durationMs.toFloat() / totalDurationMs.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                SubjectBreakdownItem(
                    subjectId = acc.subjectId,
                    subjectName = acc.name,
                    colorHex = acc.colorHex,
                    totalDurationMs = acc.durationMs,
                    sessionCount = acc.count,
                    shareFraction = share,
                )
            }
    }

    private fun buildDailyBuckets(
        sessionsInRange: List<StudySession>,
        range: StatsRange,
        bounds: CalendarBounds,
        today: LocalDate,
        nowWallMs: Long,
        zoneId: ZoneId,
        periodMode: StatsPeriodMode = StatsPeriodMode.CALENDAR,
    ): List<TimeBucket> {
        val byDate = sessionsInRange.groupBy { session ->
            Instant.ofEpochMilli(session.endedAtWallMs).atZone(zoneId).toLocalDate()
        }

        val dates: List<LocalDate> = when {
            range == StatsRange.ALL_TIME -> {
                if (byDate.isEmpty()) {
                    emptyList()
                } else {
                    val sortedActiveDates = byDate.keys.sorted()
                    val first = sortedActiveDates.first()
                    val last = sortedActiveDates.last()
                    val spanDays = ChronoUnit.DAYS.between(first, last) + 1L
                    if (spanDays <= MAX_ZERO_FILLED_ALL_TIME_DAYS) {
                        (0L until spanDays).map { first.plusDays(it) }
                    } else {
                        sortedActiveDates
                    }
                }
            }

            periodMode == StatsPeriodMode.ROLLING -> {
                val minSessionDate = byDate.keys.minOrNull()
                val maxSessionDate = byDate.keys.maxOrNull()
                val firstDate = listOfNotNull(bounds.startDate, minSessionDate).minOrNull() ?: today
                val lastDate = listOfNotNull(today, maxSessionDate).maxOrNull() ?: today
                val dayCount = ChronoUnit.DAYS.between(firstDate, lastDate.plusDays(1)).coerceAtLeast(1L)
                (0L until dayCount).map { firstDate.plusDays(it) }
            }

            range == StatsRange.TODAY -> listOf(today)

            range == StatsRange.THIS_WEEK -> {
                val start = bounds.startDate ?: today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                (0L until 7L).map { start.plusDays(it) }
            }

            else -> { // Calendar THIS_MONTH
                val start = bounds.startDate ?: today.withDayOfMonth(1)
                val endExcl = bounds.endDateExclusive ?: start.plusMonths(1)
                val dayCount = ChronoUnit.DAYS.between(start, endExcl).coerceAtLeast(1L)
                (0L until dayCount).map { start.plusDays(it) }
            }
        }

        val startZdt = bounds.startWallMs?.let { Instant.ofEpochMilli(it).atZone(zoneId) }
        val nowZdt = Instant.ofEpochMilli(nowWallMs).atZone(zoneId)

        return dates.map { date ->
            val items = byDate[date].orEmpty()
            val shortLabel = when (range) {
                StatsRange.TODAY -> if (periodMode == StatsPeriodMode.ROLLING) date.format(DAY_SHORT_FORMAT) else "Today"
                StatsRange.THIS_WEEK -> if (periodMode == StatsPeriodMode.ROLLING && dates.size > 7) {
                    date.format(MONTH_DAY_FORMAT)
                } else {
                    date.format(DAY_SHORT_FORMAT)
                }
                StatsRange.THIS_MONTH -> if (periodMode == StatsPeriodMode.ROLLING) date.format(MONTH_DAY_FORMAT) else date.dayOfMonth.toString()
                StatsRange.ALL_TIME -> date.format(MONTH_DAY_FORMAT)
            }
            val accessible = date.format(ACCESSIBLE_DATE_FORMAT)
            val detail = if (periodMode == StatsPeriodMode.ROLLING && range != StatsRange.ALL_TIME && startZdt != null) {
                val isPartialStart = date == dates.first() &&
                    startZdt.toLocalDate() == date &&
                    (startZdt.hour != 0 || startZdt.minute != 0 || startZdt.second != 0 || startZdt.nano != 0)
                when {
                    isPartialStart -> "${date.format(WEEKDAY_MONTH_DAY_FORMAT)} (from ${startZdt.format(HOUR_DETAIL_FORMAT)})"
                    date == today -> "${date.format(WEEKDAY_MONTH_DAY_FORMAT)} (to ${nowZdt.format(HOUR_DETAIL_FORMAT)})"
                    else -> accessible
                }
            } else {
                accessible
            }
            TimeBucket(
                startDate = date,
                endDateExclusive = date.plusDays(1),
                shortLabel = shortLabel,
                accessibleLabel = accessible,
                totalDurationMs = items.sumOf { it.durationMs.coerceAtLeast(0L) },
                sessionCount = items.size,
                isCurrent = date == today,
                detailLabel = detail,
            )
        }
    }

    private fun buildWeeklyBuckets(
        sessionsInRange: List<StudySession>,
        range: StatsRange,
        bounds: CalendarBounds,
        currentMonday: LocalDate,
        zoneId: ZoneId,
    ): List<TimeBucket> {
        val byWeekMonday = sessionsInRange.groupBy { session ->
            Instant.ofEpochMilli(session.endedAtWallMs)
                .atZone(zoneId)
                .toLocalDate()
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        }

        if (range == StatsRange.THIS_MONTH) {
            val minSessionDate = sessionsInRange.minOfOrNull {
                Instant.ofEpochMilli(it.endedAtWallMs).atZone(zoneId).toLocalDate()
            }
            val maxSessionDate = sessionsInRange.maxOfOrNull {
                Instant.ofEpochMilli(it.endedAtWallMs).atZone(zoneId).toLocalDate()
            }
            val rawStart = bounds.startDate ?: currentMonday
            val rawEndIncl = (bounds.endDateExclusive ?: rawStart.plusMonths(1)).minusDays(1)
            val monthStart = listOfNotNull(rawStart, minSessionDate).minOrNull() ?: rawStart
            val monthEndIncl = listOfNotNull(rawEndIncl, maxSessionDate).maxOrNull() ?: rawEndIncl
            val firstMonday = monthStart.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val lastMonday = monthEndIncl.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val weekCount = ChronoUnit.WEEKS.between(firstMonday, lastMonday) + 1L
            return (0L until weekCount).map { offset ->
                val monday = firstMonday.plusWeeks(offset)
                val items = byWeekMonday[monday].orEmpty()
                // Clip edge weeks strictly within [monthStart, monthEndExcl) so labels & dates never leak outside the month
                val clippedStart = if (monday.isBefore(monthStart)) monthStart else monday
                val rawEndIncl = monday.plusDays(6)
                val clippedEndIncl = if (rawEndIncl.isAfter(monthEndIncl)) monthEndIncl else rawEndIncl
                val clippedEndExcl = clippedEndIncl.plusDays(1)
                val accessibleLabel = if (clippedStart == clippedEndIncl) {
                    clippedStart.format(MONTH_DAY_YEAR_FORMAT)
                } else {
                    "${clippedStart.format(MONTH_DAY_FORMAT)} – ${clippedEndIncl.format(MONTH_DAY_YEAR_FORMAT)}"
                }
                TimeBucket(
                    startDate = clippedStart,
                    endDateExclusive = clippedEndExcl,
                    shortLabel = clippedStart.format(MONTH_DAY_FORMAT),
                    accessibleLabel = accessibleLabel,
                    totalDurationMs = items.sumOf { it.durationMs.coerceAtLeast(0L) },
                    sessionCount = items.size,
                    isCurrent = monday == currentMonday,
                )
            }
        }

        val mondays: List<LocalDate> = when (range) {
            StatsRange.TODAY, StatsRange.THIS_WEEK -> listOf(currentMonday)
            StatsRange.ALL_TIME -> {
                if (byWeekMonday.isEmpty()) {
                    emptyList()
                } else {
                    val sortedActiveMondays = byWeekMonday.keys.sorted()
                    val first = sortedActiveMondays.first()
                    val last = sortedActiveMondays.last()
                    val spanWeeks = ChronoUnit.WEEKS.between(first, last) + 1L
                    if (spanWeeks <= MAX_ZERO_FILLED_ALL_TIME_WEEKS) {
                        (0L until spanWeeks).map { first.plusWeeks(it) }
                    } else {
                        sortedActiveMondays
                    }
                }
            }
            StatsRange.THIS_MONTH -> emptyList()
        }

        return mondays.map { monday ->
            val items = byWeekMonday[monday].orEmpty()
            val endSunday = monday.plusDays(6)
            TimeBucket(
                startDate = monday,
                endDateExclusive = monday.plusWeeks(1),
                shortLabel = monday.format(MONTH_DAY_FORMAT),
                accessibleLabel = "Week of ${monday.format(MONTH_DAY_FORMAT)} to ${endSunday.format(MONTH_DAY_FORMAT)}, ${monday.year}",
                totalDurationMs = items.sumOf { it.durationMs.coerceAtLeast(0L) },
                sessionCount = items.size,
                isCurrent = monday == currentMonday,
            )
        }
    }

    private fun buildRecentWeeklyTrend(
        allSessions: List<StudySession>,
        currentMonday: LocalDate,
        zoneId: ZoneId,
    ): List<TimeBucket> {
        val firstMonday = currentMonday.minusWeeks((RECENT_TREND_WEEKS - 1).toLong())
        val startWall = firstMonday.atStartOfDay(zoneId).toInstant().toEpochMilli()
        val endWall = currentMonday.plusWeeks(1).atStartOfDay(zoneId).toInstant().toEpochMilli()

        val recent = allSessions.filter { it.endedAtWallMs >= startWall && it.endedAtWallMs < endWall }
        val byMonday = recent.groupBy { session ->
            Instant.ofEpochMilli(session.endedAtWallMs)
                .atZone(zoneId)
                .toLocalDate()
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        }

        return (0 until RECENT_TREND_WEEKS).map { offset ->
            val monday = firstMonday.plusWeeks(offset.toLong())
            val endSunday = monday.plusDays(6)
            val items = byMonday[monday].orEmpty()
            TimeBucket(
                startDate = monday,
                endDateExclusive = monday.plusWeeks(1),
                shortLabel = if (monday == currentMonday) "This wk" else monday.format(MONTH_DAY_FORMAT),
                accessibleLabel = "Week of ${monday.format(MONTH_DAY_FORMAT)} to ${endSunday.format(MONTH_DAY_FORMAT)}, ${monday.year}",
                totalDurationMs = items.sumOf { it.durationMs.coerceAtLeast(0L) },
                sessionCount = items.size,
                isCurrent = monday == currentMonday,
            )
        }
    }

    /**
     * Iterates actual local hours of [today] in [zoneId] via `ZonedDateTime.plusHours(1)`:
     * - 24 buckets on regular days
     * - 23 buckets on spring-forward DST days (no nonexistent skipped hour)
     * - 25 buckets on fall-back DST days (both repeated local hours kept distinct by instant key)
     */
    private fun buildHourlyBuckets(
        sessionsInRange: List<StudySession>,
        today: LocalDate,
        nowWallMs: Long,
        zoneId: ZoneId,
    ): List<TimeBucket> {
        val result = mutableListOf<TimeBucket>()
        val seenLocalHour = HashSet<Int>()
        var cursor = today.atStartOfDay(zoneId)
        val dayEndInstant = today.plusDays(1).atStartOfDay(zoneId).toInstant()

        while (cursor.toInstant().isBefore(dayEndInstant)) {
            val next = cursor.plusHours(1)
            val startMs = cursor.toInstant().toEpochMilli()
            val endMs = next.toInstant().toEpochMilli()
            val items = sessionsInRange.filter { it.endedAtWallMs >= startMs && it.endedAtWallMs < endMs }
            val localHour = cursor.hour
            val isRepeatedDstHour = !seenLocalHour.add(localHour)
            val shortLabel = formatShortHour(localHour, isRepeatedDstHour)
            val accessible = "${cursor.format(HOUR_ACCESSIBLE_FORMAT)} – ${next.format(HOUR_ACCESSIBLE_FORMAT)}"
            result += TimeBucket(
                startDate = today,
                endDateExclusive = today.plusDays(1),
                shortLabel = shortLabel,
                accessibleLabel = accessible,
                totalDurationMs = items.sumOf { it.durationMs.coerceAtLeast(0L) },
                sessionCount = items.size,
                isCurrent = nowWallMs in startMs until endMs,
                bucketKey = "hour_$startMs",
                detailLabel = "${cursor.format(HOUR_DETAIL_FORMAT)}–${next.format(HOUR_DETAIL_FORMAT)}",
            )
            cursor = next
        }
        return result
    }

    /**
     * Iterates actual local clock hours covering the rolling 24-hour window `[startWallMs, nowWallMs]`
     * in [zoneId] via `ZonedDateTime.plusHours(1)`:
     * - 24 buckets when [nowWallMs] falls on an exact local hour boundary (even across DST transitions)
     * - 25 clock-aligned buckets when [nowWallMs] falls mid-hour (first and last bins clamped to cutoff)
     * - Repeated fall-back DST local hours stay distinct by instant key and `*` suffix.
     */
    private fun buildRollingHourlyBuckets(
        sessionsInRange: List<StudySession>,
        startWallMs: Long,
        nowWallMs: Long,
        zoneId: ZoneId,
    ): List<TimeBucket> {
        val result = mutableListOf<TimeBucket>()
        val seenLocalDateHour = HashSet<Pair<LocalDate, Int>>()
        val startZoned = Instant.ofEpochMilli(startWallMs).atZone(zoneId)
        val nowZoned = Instant.ofEpochMilli(nowWallMs).atZone(zoneId)
        var cursor = startZoned.truncatedTo(ChronoUnit.HOURS)

        while (cursor.toInstant().toEpochMilli() < nowWallMs) {
            val next = cursor.plusHours(1)
            val bucketStartMs = cursor.toInstant().toEpochMilli()
            val bucketEndMs = next.toInstant().toEpochMilli()
            val isLastBucket = bucketEndMs >= nowWallMs
            val items = sessionsInRange.filter { session ->
                session.endedAtWallMs >= bucketStartMs &&
                    if (isLastBucket) session.endedAtWallMs <= nowWallMs else session.endedAtWallMs < bucketEndMs
            }
            val localDate = cursor.toLocalDate()
            val localHour = cursor.hour
            val isRepeatedDstHour = !seenLocalDateHour.add(localDate to localHour)
            val shortLabel = formatShortHour(localHour, isRepeatedDstHour)
            val displayStart = if (bucketStartMs < startWallMs) startZoned else cursor
            val displayEnd = if (bucketEndMs > nowWallMs) nowZoned else next
            val dayPrefix = displayStart.format(DAY_SHORT_FORMAT)
            val detailLabel = "$dayPrefix ${displayStart.format(HOUR_DETAIL_FORMAT)}–${displayEnd.format(HOUR_DETAIL_FORMAT)}"
            val accessible = "${displayStart.format(ROLLING_HOUR_ACCESSIBLE_FORMAT)} – ${displayEnd.format(HOUR_ACCESSIBLE_FORMAT)}"
            result += TimeBucket(
                startDate = localDate,
                endDateExclusive = localDate.plusDays(1),
                shortLabel = shortLabel,
                accessibleLabel = accessible,
                totalDurationMs = items.sumOf { it.durationMs.coerceAtLeast(0L) },
                sessionCount = items.size,
                isCurrent = isLastBucket,
                bucketKey = "rolling_hour_$bucketStartMs",
                detailLabel = detailLabel,
            )
            cursor = next
        }
        return result
    }

    private fun formatShortHour(hour24: Int, repeatedDst: Boolean): String {
        val base = when {
            hour24 == 0 -> "12a"
            hour24 < 12 -> "${hour24}a"
            hour24 == 12 -> "12p"
            else -> "${hour24 - 12}p"
        }
        return if (repeatedDst) "$base*" else base
    }

    private fun buildMonthlyBuckets(
        sessionsInRange: List<StudySession>,
        today: LocalDate,
        zoneId: ZoneId,
    ): List<TimeBucket> {
        if (sessionsInRange.isEmpty()) return emptyList()
        val byMonth = sessionsInRange.groupBy { session ->
            YearMonth.from(Instant.ofEpochMilli(session.endedAtWallMs).atZone(zoneId).toLocalDate())
        }
        val sortedActive = byMonth.keys.sorted()
        val first = sortedActive.first()
        val last = sortedActive.last()
        val spanMonths = ChronoUnit.MONTHS.between(first.atDay(1), last.atDay(1)) + 1L
        val months = if (spanMonths <= MAX_ZERO_FILLED_ALL_TIME_MONTHS) {
            (0L until spanMonths).map { first.plusMonths(it) }
        } else {
            sortedActive
        }
        val currentMonth = YearMonth.from(today)
        val multiYear = months.first().year != months.last().year
        return months.map { ym ->
            val items = byMonth[ym].orEmpty()
            val start = ym.atDay(1)
            val endExcl = ym.plusMonths(1).atDay(1)
            TimeBucket(
                startDate = start,
                endDateExclusive = endExcl,
                shortLabel = if (multiYear) ym.format(MONTH_SHORT_YEAR_FORMAT) else ym.format(MONTH_SHORT_FORMAT),
                accessibleLabel = ym.format(MONTH_FULL_YEAR_FORMAT),
                totalDurationMs = items.sumOf { it.durationMs.coerceAtLeast(0L) },
                sessionCount = items.size,
                isCurrent = ym == currentMonth,
                bucketKey = "month_${ym.year}_${ym.monthValue}",
            )
        }
    }
}
