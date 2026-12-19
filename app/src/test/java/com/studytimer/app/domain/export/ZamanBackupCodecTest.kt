package com.studytimer.app.domain.export

import com.studytimer.app.domain.goals.GoalDurationUnit
import com.studytimer.app.domain.goals.SubjectStudyGoal
import com.studytimer.app.domain.model.AccentPalette
import com.studytimer.app.domain.model.AlertSettings
import com.studytimer.app.domain.model.AppearanceSettings
import com.studytimer.app.domain.model.ClockBackgroundStyle
import com.studytimer.app.domain.model.ClockFontStyle
import com.studytimer.app.domain.model.CompletionSound
import com.studytimer.app.domain.model.CompletionStatus
import com.studytimer.app.domain.model.CountdownPreset
import com.studytimer.app.domain.model.PomodoroPreset
import com.studytimer.app.domain.model.PomodoroTiming
import com.studytimer.app.domain.model.StudySession
import com.studytimer.app.domain.model.Subject
import com.studytimer.app.domain.model.ThemeMode
import com.studytimer.app.domain.model.TimerConfig
import com.studytimer.app.domain.model.TimerMode
import com.studytimer.app.domain.model.TimerPreferencesSnapshot
import com.studytimer.app.domain.stats.StatsPeriodMode
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class ZamanBackupCodecTest {

    @Test
    fun emptyBackupRoundTripsCleanlyWithZeroRecords() {
        val zone = ZoneOffset.UTC
        val exportedAt = LocalDateTime.of(2026, 11, 30, 12, 0).toInstant(zone).toEpochMilli()

        val payload = ZamanBackupPayload(
            subjects = emptyList(),
            sessions = emptyList(),
            goals = emptyList(),
            preferences = TimerPreferencesSnapshot(),
            appearance = AppearanceSettings(),
            alerts = AlertSettings(),
            lastSelectedSubjectId = null,
            media = PortableBackupMedia(),
        )
        val encoded = ZamanBackupCodec.encode(
            payload = payload,
            exportedAtWallMs = exportedAt,
            zoneId = zone,
        )
        assertEquals(2, encoded.schemaVersion)
        assertEquals("zaman-backup-2026-11-30.json", encoded.suggestedFileName)

        val parsed = ZamanBackupCodec.parseAndValidate(encoded.jsonContent) as BackupParseResult.Valid
        assertEquals(2, parsed.backup.schemaVersion)
        assertTrue(parsed.backup.subjects.isEmpty())
        assertTrue(parsed.backup.sessions.isEmpty())
        assertTrue(parsed.backup.goals.isEmpty())
        assertNotNull(parsed.backup.settings)
        assertEquals(StatsPeriodMode.CALENDAR, parsed.backup.settings!!.statsPeriodMode)
        assertTrue(parsed.backup.settings!!.appearance.quickPauseEnabled)
        assertTrue(parsed.backup.settings!!.appearance.showStudyStreak)
        assertEquals(AccentPalette.ROSE, parsed.backup.settings!!.appearance.accentPalette)
        assertTrue(parsed.backup.settings!!.baseConfig.autoStartBreak)
        val oldV2Json = encoded.jsonContent
            .replace(",\n      \"quickPauseEnabled\": true", "")
            .replace("      \"autoStartBreak\": true,\n", "")
            .replace("    \"statsPeriodMode\": \"CALENDAR\",\n", "")
        val oldV2 = ZamanBackupCodec.parseAndValidate(oldV2Json) as BackupParseResult.Valid
        assertFalse(oldV2.backup.settings!!.appearance.quickPauseEnabled)
        assertFalse(oldV2.backup.settings!!.baseConfig.autoStartBreak)
        assertEquals(StatsPeriodMode.CALENDAR, oldV2.backup.settings!!.statsPeriodMode)
        val unknownModeJson = encoded.jsonContent.replace("\"statsPeriodMode\": \"CALENDAR\"", "\"statsPeriodMode\": \"FUTURE_MODE\"")
        val unknownMode = ZamanBackupCodec.parseAndValidate(unknownModeJson) as BackupParseResult.Valid
        assertEquals(StatsPeriodMode.CALENDAR, unknownMode.backup.settings!!.statsPeriodMode)
        val invalidTypeJson = encoded.jsonContent.replace("\"statsPeriodMode\": \"CALENDAR\"", "\"statsPeriodMode\": 123")
        assertTrue(ZamanBackupCodec.parseAndValidate(invalidTypeJson) is BackupParseResult.Invalid)
        assertNull(parsed.backup.media.clockPhotoBytes)
        assertNull(parsed.backup.media.customSound)
    }

    @Test
    fun backupRestorePreservesLongTopicsAndNotesAcceptedByFocus() {
        val session = StudySession(
            id = "focus-session",
            mode = TimerMode.STOPWATCH,
            completionStatus = CompletionStatus.COMPLETED,
            startedAtWallMs = 1_700_000_000_000L,
            endedAtWallMs = 1_700_000_060_000L,
            plannedDurationMs = 0L,
            durationMs = 60_000L,
            subjectId = null,
            breakDurationMs = 17_000L,
            topic = "Study session ".repeat(12) + "الختام",
            notes = "Worked through examples and recorded my reasoning.\n".repeat(24) + "Last line 📚",
            isManualEntry = false,
        )
        val payload = ZamanBackupPayload(
            subjects = emptyList(),
            sessions = listOf(session),
            goals = emptyList(),
            preferences = TimerPreferencesSnapshot(),
            appearance = AppearanceSettings(),
            alerts = AlertSettings(),
            lastSelectedSubjectId = null,
            media = PortableBackupMedia(),
        )
        val encoded = ZamanBackupCodec.encode(
            payload = payload,
            exportedAtWallMs = session.endedAtWallMs + 1,
            zoneId = ZoneOffset.UTC,
        )
        val parsed = ZamanBackupCodec.parseAndValidate(encoded.jsonContent) as BackupParseResult.Valid

        assertEquals(session, parsed.backup.sessions.single())
        val field = "      \"breakDurationMs\": 17000,\n"
        assertTrue(encoded.jsonContent.contains(field))
        val legacy = ZamanBackupCodec.parseAndValidate(encoded.jsonContent.replace(field, "")) as BackupParseResult.Valid
        assertEquals(0L, legacy.backup.sessions.single().breakDurationMs)
        val invalid = encoded.jsonContent.replace(field, field.replace("17000", "-1"))
        assertTrue(ZamanBackupCodec.parseAndValidate(invalid) is BackupParseResult.Invalid)
    }

    @Test
    fun populatedBackupRoundTripsExactIdsTimestampsGoalsSplitPresetsSettingsAndMedia() {
        val zone = ZoneOffset.UTC
        val exportedAt = LocalDateTime.of(2026, 11, 30, 15, 45).toInstant(zone).toEpochMilli()

        val subjects = listOf(
            Subject("sub-1", "Systems \"OS\" \\ Core", 0xFFE0A458L, 1_700_000_001_000L),
            Subject("sub-2", "Calculus", 0xFF89BE97L, 1_700_000_002_000L),
        )
        val sessions = listOf(
            StudySession(
                id = "sess-1",
                mode = TimerMode.STOPWATCH,
                completionStatus = CompletionStatus.COMPLETED,
                startedAtWallMs = 1_795_917_758_890L,
                endedAtWallMs = 1_795_917_763_369L,
                plannedDurationMs = 0L,
                durationMs = 4_479L,
                subjectId = "sub-1",
                topic = "Line 1\nLine 2\t\"quoted\"",
                notes = "Path C:\\work",
                isManualEntry = false,
            ),
            StudySession(
                id = "sess-2",
                mode = TimerMode.CUSTOM_COUNTDOWN,
                completionStatus = CompletionStatus.FINISHED_EARLY,
                startedAtWallMs = exportedAt - 900_000L,
                endedAtWallMs = exportedAt - 60_000L,
                plannedDurationMs = 1_800_000L,
                durationMs = 840_000L,
                subjectId = null,
                topic = null,
                notes = null,
                isManualEntry = true,
            ),
        )
        val goals = listOf(
            SubjectStudyGoal(
                id = "g-legacy",
                subjectId = "sub-1",
                targetDurationMinutes = 180,
                startDateIso = "2026-11-29",
                createdAtWallMs = 1_795_917_000_000L,
                durationUnit = GoalDurationUnit.DAYS,
                durationValue = 7,
                endAtWallMs = null,
            ),
            SubjectStudyGoal(
                id = "g-v2",
                subjectId = "sub-2",
                targetDurationMinutes = 1200,
                startDateIso = "2026-11-30",
                createdAtWallMs = exportedAt - 10_000L,
                durationUnit = GoalDurationUnit.MONTHS,
                durationValue = 1,
                endAtWallMs = exportedAt + 2_592_000_000L,
            ),
        )
        val prefs = TimerPreferencesSnapshot(
            baseConfig = TimerConfig(
                focusMinutes = 30,
                shortBreakMinutes = 6,
                longBreakMinutes = 18,
                longBreakInterval = 3,
                customCountdownMinutes = 45,
            ),
            pomodoroPresets = listOf(
                PomodoroPreset("p-1", "Deep Work", PomodoroTiming(50, 10, 20, 4)),
            ),
            activePomodoroPresetId = "p-1",
            countdownPresets = listOf(
                CountdownPreset("c-1", "Sprint", 20),
            ),
            activeCountdownPresetId = "c-1",
            globalAutoStartBreak = true,
            globalAutoStartNextFocus = false,
        )
        val appearance = AppearanceSettings(
            themeMode = ThemeMode.LIGHT,
            accentPalette = AccentPalette.SAGE,
            keepScreenOnWhileRunning = true,
            clockFontStyle = ClockFontStyle.PRECISION_MONO,
            clockBackgroundStyle = ClockBackgroundStyle.CUSTOM_PHOTO,
            hasCustomClockBackground = true,
            quickPauseEnabled = true,
        )
        val alerts = AlertSettings(
            completionSound = CompletionSound.CUSTOM,
            vibrationEnabled = false,
            customSoundFileName = "custom_alert_v2.wav",
            customSoundDisplayName = "Soft Chime.wav",
            customSoundRevision = 2L,
        )
        val fakePhoto = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4)
        val fakeAudio = byteArrayOf('R'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), 'F'.code.toByte(), 9, 8, 7, 6)

        val payload = ZamanBackupPayload(
            subjects = subjects,
            sessions = sessions,
            goals = goals,
            preferences = prefs,
            appearance = appearance,
            alerts = alerts,
            lastSelectedSubjectId = "sub-2",
            statsPeriodMode = StatsPeriodMode.ROLLING,
            media = PortableBackupMedia(
                clockPhotoBytes = fakePhoto,
                customSound = PortableCustomSound(
                    displayName = "Soft Chime.wav",
                    extension = "wav",
                    bytes = fakeAudio,
                ),
            ),
        )

        val encoded = ZamanBackupCodec.encode(payload, exportedAtWallMs = exportedAt, zoneId = zone)
        val parsed = ZamanBackupCodec.parseAndValidate(encoded.jsonContent) as BackupParseResult.Valid
        val b = parsed.backup

        assertEquals(2, b.subjects.size)
        assertEquals(subjects.sortedBy { it.name.lowercase() }, b.subjects.sortedBy { it.name.lowercase() })
        assertEquals(2, b.sessions.size)
        val restoredS1 = b.sessions.first { it.id == "sess-1" }
        assertEquals(4_479L, restoredS1.durationMs)
        assertEquals(1_795_917_758_890L, restoredS1.startedAtWallMs)
        assertEquals(1_795_917_763_369L, restoredS1.endedAtWallMs)
        assertEquals("Line 1\nLine 2\t\"quoted\"", restoredS1.topic)
        assertEquals("Path C:\\work", restoredS1.notes)
        assertEquals(goals.size, b.goals.size)
        assertEquals(goals.first { it.id == "g-legacy" }, b.goals.first { it.id == "g-legacy" })
        assertEquals(goals.first { it.id == "g-v2" }, b.goals.first { it.id == "g-v2" })

        val s = b.settings!!
        assertEquals(30, s.baseConfig.focusMinutes)
        assertEquals(45, s.baseConfig.customCountdownMinutes)
        assertEquals(true, s.globalAutoStartBreak)
        assertEquals(false, s.globalAutoStartNextFocus)
        assertEquals(prefs.pomodoroPresets, s.pomodoroPresets)
        assertEquals("p-1", s.activePomodoroPresetId)
        assertEquals(prefs.countdownPresets, s.countdownPresets)
        assertEquals("c-1", s.activeCountdownPresetId)
        assertEquals("sub-2", s.lastSelectedSubjectId)
        assertEquals(StatsPeriodMode.ROLLING, s.statsPeriodMode)
        assertEquals(ThemeMode.LIGHT, s.appearance.themeMode)
        assertEquals(AccentPalette.SAGE, s.appearance.accentPalette)
        assertTrue(s.appearance.keepScreenOnWhileRunning)
        assertEquals(ClockFontStyle.PRECISION_MONO, s.appearance.clockFontStyle)
        assertEquals(ClockBackgroundStyle.CUSTOM_PHOTO, s.appearance.clockBackgroundStyle)
        assertTrue(s.appearance.quickPauseEnabled)
        assertEquals(CompletionSound.CUSTOM, s.alerts.completionSound)
        assertFalse(s.alerts.vibrationEnabled)

        assertArrayEquals(fakePhoto, b.media.clockPhotoBytes)
        assertEquals("Soft Chime.wav", b.media.customSound?.displayName)
        assertEquals("wav", b.media.customSound?.extension)
        assertArrayEquals(fakeAudio, b.media.customSound?.bytes)
    }

    @Test
    fun legacySchemaV1ArchiveParsesCleanlyWithoutSettings() {
        val zone = ZoneOffset.UTC
        val exportedAt = LocalDateTime.of(2026, 11, 29, 10, 0).toInstant(zone).toEpochMilli()
        val v1 = StudyDataExporter.exportToJson(
            subjects = listOf(Subject("s1", "Math", 0xFFE0A458L, 1_000L)),
            sessions = listOf(
                StudySession("sess-v1", TimerMode.POMODORO, CompletionStatus.COMPLETED, 2_000L, 62_000L, 60_000L, 60_000L, "s1", "Limits", null, false)
            ),
            exportedAtWallMs = exportedAt,
            zoneId = zone,
        )
        val parsed = ZamanBackupCodec.parseAndValidate(v1.jsonContent) as BackupParseResult.Valid
        assertEquals(1, parsed.backup.schemaVersion)
        assertEquals(1, parsed.backup.subjects.size)
        assertEquals(1, parsed.backup.sessions.size)
        assertNull(parsed.backup.settings)
        assertTrue(parsed.backup.goals.isEmpty())
    }

    @Test
    fun corruptInvalidOversizedAndBrokenReferenceBackupsAreRejectedBeforeAnyRestore() {
        val invalidInputs = listOf(
            "",
            "not json",
            "[]",
            """{"schemaVersion": 99, "subjects": [], "sessions": []}""",
            """{"schemaVersion": 2, "subjects": [], "sessions": [{"id":"s1","mode":"POMODORO","completionStatus":"COMPLETED","startedAtWallMs":100,"endedAtWallMs":200,"plannedDurationMs":100,"durationMs":100,"subjectId":"missing-sub","isManualEntry":false}]}""",
            """{"schemaVersion": 2, "subjects": [], "sessions": [{"id":"s1","mode":"POMODORO","completionStatus":"COMPLETED","startedAtWallMs":500,"endedAtWallMs":200,"plannedDurationMs":100,"durationMs":100,"subjectId":null,"isManualEntry":false}]}""",
            """{"schemaVersion": 2, "subjects": [{"id":"a","name":"Math","colorHex":"#FFE0A458","createdAtWallMs":1},{"id":"b","name":"math","colorHex":"#FFE0A458","createdAtWallMs":2}], "sessions": []}""",
            """{"schemaVersion": 2, "subjects": [], "sessions": [], "goals": [{"id":"g1","subjectId":"missing","targetDurationMinutes":60,"startDateIso":"2026-11-30","createdAtWallMs":1000,"durationUnit":"DAYS","durationValue":7,"endAtWallMs":2000}]}""",
            """{"schemaVersion": 2, "subjects": [], "sessions": [], "media": {"customAlertSound": {"displayName":"bad.exe","extension":"exe","base64Data":"AAAA"}}}""",
            """{"schemaVersion": 2, "subjects": [], "sessions": [], "media": {"clockBackgroundPhoto": {"mimeType":"image/jpeg","base64Data":"!!!not-base64!!!"}}}""",
        )
        invalidInputs.forEach { raw ->
            val res = ZamanBackupCodec.parseAndValidate(raw)
            assertTrue("Expected Invalid for input: $raw", res is BackupParseResult.Invalid)
        }
    }

    @Test
    fun missingMediaSafelyFallsBackForCustomPhotoAndCustomSound() {
        val payload = ZamanBackupPayload(
            subjects = emptyList(),
            sessions = emptyList(),
            goals = emptyList(),
            preferences = TimerPreferencesSnapshot(),
            appearance = AppearanceSettings(clockBackgroundStyle = ClockBackgroundStyle.CUSTOM_PHOTO, hasCustomClockBackground = false),
            alerts = AlertSettings(completionSound = CompletionSound.CUSTOM, vibrationEnabled = true),
            lastSelectedSubjectId = null,
            media = PortableBackupMedia(clockPhotoBytes = null, customSound = null),
        )
        val encoded = ZamanBackupCodec.encode(payload, exportedAtWallMs = 1_700_000_000_000L, zoneId = ZoneOffset.UTC)
        val parsed = ZamanBackupCodec.parseAndValidate(encoded.jsonContent) as BackupParseResult.Valid
        val settings = parsed.backup.settings!!
        assertEquals(ClockBackgroundStyle.WARM_INK, settings.appearance.clockBackgroundStyle)
        assertEquals(CompletionSound.SYSTEM_DEFAULT, settings.alerts.completionSound)
    }

    @Test
    fun duplicateIdsInvalidActivePresetAndDeepNestingAreRejected() {
        val duplicateSession = """{"schemaVersion":2,"subjects":[],"sessions":[{"id":"s1","mode":"STOPWATCH","completionStatus":"COMPLETED","startedAtWallMs":10,"endedAtWallMs":20,"plannedDurationMs":0,"durationMs":10,"subjectId":null,"isManualEntry":false},{"id":"s1","mode":"STOPWATCH","completionStatus":"COMPLETED","startedAtWallMs":30,"endedAtWallMs":40,"plannedDurationMs":0,"durationMs":10,"subjectId":null,"isManualEntry":false}]}"""
        assertTrue(ZamanBackupCodec.parseAndValidate(duplicateSession) is BackupParseResult.Invalid)

        val badActiveCountdown = """{"schemaVersion":2,"subjects":[],"sessions":[],"settings":{"baseConfig":{"focusMinutes":25,"shortBreakMinutes":5,"longBreakMinutes":15,"longBreakInterval":4,"customCountdownMinutes":30},"pomodoroPresets":[],"activePomodoroPresetId":null,"countdownPresets":[],"activeCountdownPresetId":"ghost-id","appearance":{},"alerts":{}}}"""
        assertTrue(ZamanBackupCodec.parseAndValidate(badActiveCountdown) is BackupParseResult.Invalid)

        val badGoalEnd = """{"schemaVersion":2,"subjects":[{"id":"sub1","name":"Physics","colorHex":"#FFE0A458","createdAtWallMs":100}],"sessions":[],"goals":[{"id":"g1","subjectId":"sub1","targetDurationMinutes":60,"startDateIso":"2026-11-30","createdAtWallMs":5000,"durationUnit":"DAYS","durationValue":7,"endAtWallMs":4000}]}"""
        assertTrue(ZamanBackupCodec.parseAndValidate(badGoalEnd) is BackupParseResult.Invalid)

        val deepNested = "{\"a\":".repeat(40) + "1" + "}".repeat(40)
        assertTrue(ZamanBackupCodec.parseAndValidate(deepNested) is BackupParseResult.Invalid)
    }

    @Test
    fun reEncodingParsedBackupIsByteForByteDeterministic() {
        val zone = ZoneOffset.UTC
        val exportedAt = 1_796_000_000_000L
        val payload = ZamanBackupPayload(
            subjects = listOf(
                Subject("sub-b", "Biology", 0xFF89BE97L, 1_000L),
                Subject("sub-a", "Algorithms", 0xFFE0A458L, 2_000L),
            ),
            sessions = listOf(
                StudySession("s-2", TimerMode.POMODORO, CompletionStatus.COMPLETED, 10_000L, 1_510_000L, 1_500_000L, 1_500_000L, "sub-a", "Graphs", "BFS", false),
                StudySession("s-1", TimerMode.STOPWATCH, CompletionStatus.COMPLETED, 20_000L, 25_123L, 0L, 5_123L, "sub-b", null, null, false),
            ),
            goals = listOf(
                SubjectStudyGoal("g-1", "sub-a", 300, "2026-11-30", 5_000L, GoalDurationUnit.DAYS, 7, 609_800_000L),
            ),
            preferences = TimerPreferencesSnapshot(
                pomodoroPresets = listOf(PomodoroPreset("p1", "Classic+", PomodoroTiming(40, 8, 20, 4))),
                activePomodoroPresetId = "p1",
                countdownPresets = listOf(CountdownPreset("c1", "Quick", 15)),
                activeCountdownPresetId = "c1",
                globalAutoStartBreak = true,
                globalAutoStartNextFocus = false,
            ),
            appearance = AppearanceSettings(themeMode = ThemeMode.DARK, accentPalette = AccentPalette.AMBER, keepScreenOnWhileRunning = true),
            alerts = AlertSettings(completionSound = CompletionSound.GENTLE_CHIME, vibrationEnabled = true),
            lastSelectedSubjectId = "sub-a",
            media = PortableBackupMedia(),
        )
        val first = ZamanBackupCodec.encode(payload, exportedAtWallMs = exportedAt, zoneId = zone)
        val parsed = (ZamanBackupCodec.parseAndValidate(first.jsonContent) as BackupParseResult.Valid).backup
        val s = parsed.settings!!
        val second = ZamanBackupCodec.encode(
            payload = ZamanBackupPayload(
                subjects = parsed.subjects,
                sessions = parsed.sessions,
                goals = parsed.goals,
                preferences = TimerPreferencesSnapshot(
                    baseConfig = s.baseConfig,
                    pomodoroPresets = s.pomodoroPresets,
                    activePomodoroPresetId = s.activePomodoroPresetId,
                    countdownPresets = s.countdownPresets,
                    activeCountdownPresetId = s.activeCountdownPresetId,
                    globalAutoStartBreak = s.globalAutoStartBreak,
                    globalAutoStartNextFocus = s.globalAutoStartNextFocus,
                ),
                appearance = s.appearance,
                alerts = s.alerts,
                lastSelectedSubjectId = s.lastSelectedSubjectId,
                media = parsed.media,
            ),
            exportedAtWallMs = exportedAt,
            zoneId = zone,
        )
        assertEquals(first.jsonContent, second.jsonContent)
    }
}
