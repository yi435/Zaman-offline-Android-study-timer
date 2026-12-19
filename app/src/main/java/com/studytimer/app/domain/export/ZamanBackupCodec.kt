package com.studytimer.app.domain.export

import com.studytimer.app.domain.goals.GoalDurationUnit
import com.studytimer.app.domain.goals.SubjectStudyGoal
import com.studytimer.app.domain.goals.DailyStudyTargetCalculator
import com.studytimer.app.domain.stats.StatsPeriodMode
import com.studytimer.app.domain.goals.SubjectStudyGoalValidator
import com.studytimer.app.domain.model.AccentPalette
import com.studytimer.app.domain.model.AlertSettings
import com.studytimer.app.domain.model.BreakSound
import com.studytimer.app.domain.model.ClockImage
import com.studytimer.app.domain.model.AppearanceSettings
import com.studytimer.app.domain.model.ClockBackgroundFraming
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
import com.studytimer.app.domain.validation.StudyDataValidator
import com.studytimer.app.domain.validation.TimerPresetValidator
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Locale

data class PortableCustomSound(
    val displayName: String,
    val extension: String,
    val bytes: ByteArray,
)

data class PortableBackupMedia(
    val clockPhotoBytes: ByteArray? = null,
    val customSound: PortableCustomSound? = null,
)

data class PortableBackupSettings(
    val baseConfig: TimerConfig,
    val globalAutoStartBreak: Boolean?,
    val globalAutoStartNextFocus: Boolean?,
    val pomodoroPresets: List<PomodoroPreset>,
    val activePomodoroPresetId: String?,
    val countdownPresets: List<CountdownPreset>,
    val activeCountdownPresetId: String?,
    val lastSelectedSubjectId: String?,
    val dailyStudyTargetMinutes: Int? = null,
    val statsPeriodMode: StatsPeriodMode = StatsPeriodMode.CALENDAR,
    val appearance: AppearanceSettings,
    val alerts: AlertSettings,
)

data class ZamanBackupPayload(
    val subjects: List<Subject>,
    val sessions: List<StudySession>,
    val goals: List<SubjectStudyGoal>,
    val preferences: TimerPreferencesSnapshot,
    val appearance: AppearanceSettings,
    val alerts: AlertSettings,
    val lastSelectedSubjectId: String?,
    val dailyStudyTargetMinutes: Int? = null,
    val statsPeriodMode: StatsPeriodMode = StatsPeriodMode.CALENDAR,
    val media: PortableBackupMedia = PortableBackupMedia(),
)

data class ZamanBackupExportResult(
    val schemaVersion: Int,
    val jsonContent: String,
    val suggestedFileName: String,
    val subjectCount: Int,
    val sessionCount: Int,
    val goalCount: Int,
    val pomodoroPresetCount: Int,
    val countdownPresetCount: Int,
    val includesClockPhoto: Boolean,
    val includesCustomSound: Boolean,
)

data class ValidatedZamanBackup(
    val schemaVersion: Int,
    val exportedAtWallMs: Long?,
    val subjects: List<Subject>,
    val sessions: List<StudySession>,
    val goals: List<SubjectStudyGoal>,
    val settings: PortableBackupSettings?,
    val media: PortableBackupMedia,
) {
    val summaryLine: String
        get() {
            val parts = mutableListOf(
                "${subjects.size} subject(s)",
                "${sessions.size} saved session(s)",
            )
            if (goals.isNotEmpty()) parts += "${goals.size} study goal(s)"
            settings?.let { s ->
                val presetCount = s.pomodoroPresets.size + s.countdownPresets.size
                if (presetCount > 0) parts += "$presetCount preset(s)"
                parts += "settings"
            }
            if (media.clockPhotoBytes != null) parts += "clock photo"
            if (media.customSound != null) parts += "custom sound"
            return parts.joinToString(", ")
        }
}

sealed interface BackupParseResult {
    data class Valid(val backup: ValidatedZamanBackup) : BackupParseResult
    data class Invalid(val message: String) : BackupParseResult
}

/**
 * Pure Kotlin, zero-dependency versioned portable backup encoder and strict validator (`schemaVersion = 2`,
 * backward-compatible with legacy `schemaVersion = 1` exports).
 *
 * Logical scope:
 * - Subjects, saved sessions (exact millisecond timestamps & stable IDs), study goals (v1 & v2),
 *   portable settings (base config, global auto-start switches, split Pomodoro & Countdown presets,
 *   appearance, alert choices), and bounded optional custom media (clock photo & custom alert audio).
 * - Intentionally omits runtime alarm schedules, OS permission grants, active running timer anchors,
 *   temporary one-session overrides, and unsaved completion drafts.
 */
object ZamanBackupCodec {
    const val SCHEMA_VERSION = 2
    const val FORMAT_ID = "zaman-backup"

    const val MAX_BACKUP_BYTES = 20L * 1024L * 1024L
    const val MAX_CLOCK_PHOTO_BYTES = ClockImage.MAX_BYTES
    const val MAX_CUSTOM_SOUND_BYTES = 10 * 1024 * 1024
    const val MAX_SUBJECTS = 5_000
    const val MAX_SESSIONS = 100_000
    const val MAX_GOALS = 5_000
    const val MAX_PRESETS_PER_MODE = 500
    private const val MAX_JSON_DEPTH = 32

    val ALLOWED_SOUND_EXTENSIONS = setOf("mp3", "ogg", "wav", "m4a", "flac", "aac", "opus")

    private val FILE_DATE_FORMAT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("uuuu-MM-dd", Locale.US)

    fun defaultFileName(nowWallMs: Long, zoneId: ZoneId): String {
        val datePart = Instant.ofEpochMilli(nowWallMs).atZone(zoneId).toLocalDate().format(FILE_DATE_FORMAT)
        return "zaman-backup-$datePart.json"
    }

    fun encode(
        payload: ZamanBackupPayload,
        exportedAtWallMs: Long,
        appPackage: String = "com.studytimer.app",
        appVersionName: String = "0.1.0",
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): ZamanBackupExportResult {
        val sortedSubjects = payload.subjects.sortedWith(
            compareBy<Subject> { it.name.lowercase(Locale.US) }.thenBy { it.id }
        )
        val sortedSessions = payload.sessions.sortedWith(
            compareByDescending<StudySession> { it.endedAtWallMs }.thenBy { it.id }
        )
        val subjectsById = sortedSubjects.associateBy { it.id }
        val sortedGoals = payload.goals.filter { subjectsById.containsKey(it.subjectId) }
            .sortedByDescending { it.createdAtWallMs }

        val validLastSubjectId = payload.lastSelectedSubjectId?.takeIf { subjectsById.containsKey(it) }
        val exportedIsoUtc = DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(exportedAtWallMs))
        val b64 = Base64.getEncoder()

        val photoBytes = payload.media.clockPhotoBytes?.takeIf { it.isNotEmpty() && it.size <= MAX_CLOCK_PHOTO_BYTES }
        val soundAsset = payload.media.customSound?.takeIf {
            it.bytes.isNotEmpty() &&
                it.bytes.size <= MAX_CUSTOM_SOUND_BYTES &&
                it.extension.lowercase(Locale.US) in ALLOWED_SOUND_EXTENSIONS
        }

        val sb = StringBuilder(4096)
        sb.append("{\n")
        sb.append("  \"schemaVersion\": ").append(SCHEMA_VERSION).append(",\n")
        sb.append("  \"format\": ").append(jsonString(FORMAT_ID)).append(",\n")
        sb.append("  \"appPackage\": ").append(jsonString(appPackage)).append(",\n")
        sb.append("  \"appVersionName\": ").append(jsonString(appVersionName)).append(",\n")
        sb.append("  \"exportedAtWallMs\": ").append(exportedAtWallMs).append(",\n")
        sb.append("  \"exportedAtIsoUtc\": ").append(jsonString(exportedIsoUtc)).append(",\n")
        sb.append("  \"subjectCount\": ").append(sortedSubjects.size).append(",\n")
        sb.append("  \"sessionCount\": ").append(sortedSessions.size).append(",\n")
        sb.append("  \"goalCount\": ").append(sortedGoals.size).append(",\n")

        // subjects
        sb.append("  \"subjects\": [")
        if (sortedSubjects.isNotEmpty()) sb.append('\n')
        sortedSubjects.forEachIndexed { idx, s ->
            sb.append("    {\n")
            sb.append("      \"id\": ").append(jsonString(s.id)).append(",\n")
            sb.append("      \"name\": ").append(jsonString(s.name)).append(",\n")
            sb.append("      \"colorHex\": ").append(jsonString(formatColorHex(s.colorHex))).append(",\n")
            sb.append("      \"createdAtWallMs\": ").append(s.createdAtWallMs).append('\n')
            sb.append("    }")
            if (idx < sortedSubjects.lastIndex) sb.append(',')
            sb.append('\n')
        }
        sb.append(if (sortedSubjects.isNotEmpty()) "  ],\n" else "],\n")

        // sessions
        sb.append("  \"sessions\": [")
        if (sortedSessions.isNotEmpty()) sb.append('\n')
        sortedSessions.forEachIndexed { idx, s ->
            val resolvedSubjectId = s.subjectId?.takeIf { subjectsById.containsKey(it) }
            val resolvedSubjectName = resolvedSubjectId?.let { subjectsById[it]?.name }
            sb.append("    {\n")
            sb.append("      \"id\": ").append(jsonString(s.id)).append(",\n")
            sb.append("      \"mode\": ").append(jsonString(s.mode.name)).append(",\n")
            sb.append("      \"completionStatus\": ").append(jsonString(s.completionStatus.name)).append(",\n")
            sb.append("      \"startedAtWallMs\": ").append(s.startedAtWallMs).append(",\n")
            sb.append("      \"endedAtWallMs\": ").append(s.endedAtWallMs).append(",\n")
            sb.append("      \"plannedDurationMs\": ").append(s.plannedDurationMs).append(",\n")
            sb.append("      \"durationMs\": ").append(s.durationMs).append(",\n")
            sb.append("      \"breakDurationMs\": ").append(s.breakDurationMs).append(",\n")
            sb.append("      \"subjectId\": ").append(jsonNullableString(resolvedSubjectId)).append(",\n")
            sb.append("      \"subjectName\": ").append(jsonNullableString(resolvedSubjectName)).append(",\n")
            sb.append("      \"topic\": ").append(jsonNullableString(s.topic)).append(",\n")
            sb.append("      \"notes\": ").append(jsonNullableString(s.notes)).append(",\n")
            sb.append("      \"isManualEntry\": ").append(s.isManualEntry).append('\n')
            sb.append("    }")
            if (idx < sortedSessions.lastIndex) sb.append(',')
            sb.append('\n')
        }
        sb.append(if (sortedSessions.isNotEmpty()) "  ],\n" else "],\n")

        // goals
        sb.append("  \"goals\": [")
        if (sortedGoals.isNotEmpty()) sb.append('\n')
        sortedGoals.forEachIndexed { idx, g ->
            sb.append("    {\n")
            sb.append("      \"id\": ").append(jsonString(g.id)).append(",\n")
            sb.append("      \"subjectId\": ").append(jsonString(g.subjectId)).append(",\n")
            sb.append("      \"targetDurationMinutes\": ").append(g.targetDurationMinutes).append(",\n")
            sb.append("      \"startDateIso\": ").append(jsonString(g.startDateIso)).append(",\n")
            sb.append("      \"createdAtWallMs\": ").append(g.createdAtWallMs).append(",\n")
            sb.append("      \"durationUnit\": ").append(jsonString(g.durationUnit.name)).append(",\n")
            sb.append("      \"durationValue\": ").append(g.durationValue).append(",\n")
            sb.append("      \"endAtWallMs\": ").append(g.endAtWallMs?.toString() ?: "null").append('\n')
            sb.append("    }")
            if (idx < sortedGoals.lastIndex) sb.append(',')
            sb.append('\n')
        }
        sb.append(if (sortedGoals.isNotEmpty()) "  ],\n" else "],\n")

        // settings
        val base = payload.preferences.baseConfig
        sb.append("  \"settings\": {\n")
        sb.append("    \"baseConfig\": {\n")
        sb.append("      \"focusMinutes\": ").append(base.focusMinutes).append(",\n")
        sb.append("      \"shortBreakMinutes\": ").append(base.shortBreakMinutes).append(",\n")
        sb.append("      \"longBreakMinutes\": ").append(base.longBreakMinutes).append(",\n")
        sb.append("      \"longBreakInterval\": ").append(base.longBreakInterval).append(",\n")
        sb.append("      \"autoStartBreak\": ").append(base.autoStartBreak).append(",\n")
        sb.append("      \"customCountdownMinutes\": ").append(base.customCountdownMinutes).append('\n')
        sb.append("    },\n")
        sb.append("    \"globalAutoStartBreak\": ").append(payload.preferences.globalAutoStartBreak?.toString() ?: "null").append(",\n")
        sb.append("    \"globalAutoStartNextFocus\": ").append(payload.preferences.globalAutoStartNextFocus?.toString() ?: "null").append(",\n")

        val pomoPresets = payload.preferences.pomodoroPresets
        sb.append("    \"pomodoroPresets\": [")
        if (pomoPresets.isNotEmpty()) sb.append('\n')
        pomoPresets.forEachIndexed { idx, p ->
            sb.append("      {\n")
            sb.append("        \"id\": ").append(jsonString(p.id)).append(",\n")
            sb.append("        \"name\": ").append(jsonString(p.name)).append(",\n")
            sb.append("        \"focusMinutes\": ").append(p.timing.focusMinutes).append(",\n")
            sb.append("        \"shortBreakMinutes\": ").append(p.timing.shortBreakMinutes).append(",\n")
            sb.append("        \"longBreakMinutes\": ").append(p.timing.longBreakMinutes).append(",\n")
            sb.append("        \"longBreakInterval\": ").append(p.timing.longBreakInterval).append('\n')
            sb.append("      }")
            if (idx < pomoPresets.lastIndex) sb.append(',')
            sb.append('\n')
        }
        sb.append(if (pomoPresets.isNotEmpty()) "    ],\n" else "],\n")
        sb.append("    \"activePomodoroPresetId\": ").append(jsonNullableString(payload.preferences.activePomodoroPresetId)).append(",\n")

        val cdPresets = payload.preferences.countdownPresets
        sb.append("    \"countdownPresets\": [")
        if (cdPresets.isNotEmpty()) sb.append('\n')
        cdPresets.forEachIndexed { idx, p ->
            sb.append("      {\n")
            sb.append("        \"id\": ").append(jsonString(p.id)).append(",\n")
            sb.append("        \"name\": ").append(jsonString(p.name)).append(",\n")
            sb.append("        \"minutes\": ").append(p.minutes).append('\n')
            sb.append("      }")
            if (idx < cdPresets.lastIndex) sb.append(',')
            sb.append('\n')
        }
        sb.append(if (cdPresets.isNotEmpty()) "    ],\n" else "],\n")
        sb.append("    \"activeCountdownPresetId\": ").append(jsonNullableString(payload.preferences.activeCountdownPresetId)).append(",\n")
        sb.append("    \"lastSelectedSubjectId\": ").append(jsonNullableString(validLastSubjectId)).append(",\n")
        sb.append("    \"dailyStudyTargetMinutes\": ").append(payload.dailyStudyTargetMinutes?.toString() ?: "null").append(",\n")
        sb.append("    \"statsPeriodMode\": ").append(jsonString(payload.statsPeriodMode.name)).append(",\n")

        val app = payload.appearance
        sb.append("    \"appearance\": {\n")
        sb.append("      \"themeMode\": ").append(jsonString(app.themeMode.name)).append(",\n")
        sb.append("      \"accentPalette\": ").append(jsonString(app.accentPalette.name)).append(",\n")
        sb.append("      \"keepScreenOnWhileRunning\": ").append(app.keepScreenOnWhileRunning).append(",\n")
        sb.append("      \"clockFontStyle\": ").append(jsonString(app.clockFontStyle.name)).append(",\n")
        sb.append("      \"clockBackgroundStyle\": ").append(jsonString(app.clockBackgroundStyle.name)).append(",\n")
        sb.append("      \"pipOnHomeFromFullScreenEnabled\": ").append(app.pipOnHomeFromFullScreenEnabled).append(",\n")
        sb.append("      \"startInFullScreenEnabled\": ").append(app.startInFullScreenEnabled).append(",\n")
        sb.append("      \"showStudyStreak\": ").append(app.showStudyStreak).append(",\n")
        sb.append("      \"animateClockBackground\": ").append(app.animateClockBackground).append(",\n")
        sb.append("      \"clockBackgroundFraming\": ").append(jsonString(app.clockBackgroundFraming.encode())).append(",\n")
        sb.append("      \"quickPauseEnabled\": ").append(app.quickPauseEnabled).append('\n')
        sb.append("    },\n")

        val alerts = payload.alerts
        sb.append("    \"alerts\": {\n")
        sb.append("      \"completionSound\": ").append(jsonString(alerts.completionSound.name)).append(",\n")
        sb.append("      \"breakStartSound\": ").append(jsonString(alerts.breakStartSound.name)).append(",\n")
        sb.append("      \"breakEndSound\": ").append(jsonString(alerts.breakEndSound.name)).append(",\n")
        sb.append("      \"vibrationEnabled\": ").append(alerts.vibrationEnabled).append('\n')
        sb.append("    }\n")
        sb.append("  },\n")

        // media
        sb.append("  \"media\": {\n")
        if (photoBytes != null) {
            sb.append("    \"clockBackgroundPhoto\": {\n")
            val imageType = if (ClockImage.isGif(photoBytes)) "image/gif" else "image/jpeg"
            sb.append("      \"mimeType\": ").append(jsonString(imageType)).append(",\n")
            sb.append("      \"byteSize\": ").append(photoBytes.size).append(",\n")
            sb.append("      \"base64Data\": ").append(jsonString(b64.encodeToString(photoBytes))).append('\n')
            sb.append("    },\n")
        } else {
            sb.append("    \"clockBackgroundPhoto\": null,\n")
        }
        if (soundAsset != null) {
            sb.append("    \"customAlertSound\": {\n")
            sb.append("      \"displayName\": ").append(jsonString(soundAsset.displayName)).append(",\n")
            sb.append("      \"extension\": ").append(jsonString(soundAsset.extension.lowercase(Locale.US))).append(",\n")
            sb.append("      \"byteSize\": ").append(soundAsset.bytes.size).append(",\n")
            sb.append("      \"base64Data\": ").append(jsonString(b64.encodeToString(soundAsset.bytes))).append('\n')
            sb.append("    }\n")
        } else {
            sb.append("    \"customAlertSound\": null\n")
        }
        sb.append("  }\n")
        sb.append("}\n")

        return ZamanBackupExportResult(
            schemaVersion = SCHEMA_VERSION,
            jsonContent = sb.toString(),
            suggestedFileName = defaultFileName(exportedAtWallMs, zoneId),
            subjectCount = sortedSubjects.size,
            sessionCount = sortedSessions.size,
            goalCount = sortedGoals.size,
            pomodoroPresetCount = pomoPresets.size,
            countdownPresetCount = cdPresets.size,
            includesClockPhoto = photoBytes != null,
            includesCustomSound = soundAsset != null,
        )
    }

    fun parseAndValidate(rawJson: String): BackupParseResult {
        if (rawJson.isBlank()) {
            return BackupParseResult.Invalid("Backup file is empty.")
        }
        if (rawJson.toByteArray(Charsets.UTF_8).size > MAX_BACKUP_BYTES) {
            return BackupParseResult.Invalid("Backup file exceeds the 20 MB safety limit.")
        }

        val rootVal = try {
            StrictJsonParser(rawJson).parse()
        } catch (e: JsonParseException) {
            return BackupParseResult.Invalid("Backup file is not valid JSON: ${e.message}")
        }
        val root = rootVal as? JsonValue.Obj
            ?: return BackupParseResult.Invalid("Backup file must be a JSON object.")

        val schemaVersion = root.reqInt("schemaVersion")
            ?: return BackupParseResult.Invalid("Missing or invalid schemaVersion.")
        if (schemaVersion !in 1..SCHEMA_VERSION) {
            return BackupParseResult.Invalid("Unsupported backup schemaVersion $schemaVersion (supported: 1–$SCHEMA_VERSION).")
        }

        val exportedAtWallMs = root.optLong("exportedAtWallMs")
        if (exportedAtWallMs != null && exportedAtWallMs < 0L) {
            return BackupParseResult.Invalid("Invalid exportedAtWallMs timestamp.")
        }

        // 1. Validate subjects
        val subjectsArr = root.reqArr("subjects")
            ?: return BackupParseResult.Invalid("Missing or invalid 'subjects' array.")
        if (subjectsArr.size > MAX_SUBJECTS) {
            return BackupParseResult.Invalid("Backup contains more than $MAX_SUBJECTS subjects.")
        }
        val subjects = mutableListOf<Subject>()
        val subjectIds = HashSet<String>()
        val subjectNamesLower = HashSet<String>()
        for ((idx, item) in subjectsArr.withIndex()) {
            val obj = item as? JsonValue.Obj
                ?: return BackupParseResult.Invalid("Subject #$idx is not an object.")
            val id = obj.reqNonBlankString("id")
                ?: return BackupParseResult.Invalid("Subject #$idx has missing or blank id.")
            if (!subjectIds.add(id)) {
                return BackupParseResult.Invalid("Duplicate subject id '$id'.")
            }
            val name = obj.reqNonBlankString("name")?.trim()
                ?: return BackupParseResult.Invalid("Subject '$id' has missing or blank name.")
            if (name.length > StudyDataValidator.MAX_SUBJECT_NAME_LENGTH) {
                return BackupParseResult.Invalid("Subject '$name' exceeds max name length.")
            }
            if (!subjectNamesLower.add(name.lowercase(Locale.US))) {
                return BackupParseResult.Invalid("Duplicate subject name '$name'.")
            }
            val colorRaw = obj.reqNonBlankString("colorHex")
                ?: return BackupParseResult.Invalid("Subject '$name' has missing colorHex.")
            val colorHex = parseColorHex(colorRaw)
                ?: return BackupParseResult.Invalid("Subject '$name' has invalid colorHex '$colorRaw'.")
            val createdAt = obj.reqLong("createdAtWallMs")
                ?: return BackupParseResult.Invalid("Subject '$name' has invalid createdAtWallMs.")
            if (createdAt < 0L) {
                return BackupParseResult.Invalid("Subject '$name' has negative createdAtWallMs.")
            }
            subjects += Subject(id = id, name = name, colorHex = colorHex, createdAtWallMs = createdAt)
        }

        // 2. Validate sessions (exact ms timestamps, stable IDs, valid subject references)
        val sessionsArr = root.reqArr("sessions")
            ?: return BackupParseResult.Invalid("Missing or invalid 'sessions' array.")
        if (sessionsArr.size > MAX_SESSIONS) {
            return BackupParseResult.Invalid("Backup contains more than $MAX_SESSIONS sessions.")
        }
        val sessions = mutableListOf<StudySession>()
        val sessionIds = HashSet<String>()
        for ((idx, item) in sessionsArr.withIndex()) {
            val obj = item as? JsonValue.Obj
                ?: return BackupParseResult.Invalid("Session #$idx is not an object.")
            val id = obj.reqNonBlankString("id")
                ?: return BackupParseResult.Invalid("Session #$idx has missing or blank id.")
            if (!sessionIds.add(id)) {
                return BackupParseResult.Invalid("Duplicate session id '$id'.")
            }
            val modeRaw = obj.reqNonBlankString("mode")
                ?: return BackupParseResult.Invalid("Session '$id' missing mode.")
            val mode = runCatching { TimerMode.valueOf(modeRaw) }.getOrNull()
                ?: return BackupParseResult.Invalid("Session '$id' has unknown mode '$modeRaw'.")
            val statusRaw = obj.reqNonBlankString("completionStatus")
                ?: return BackupParseResult.Invalid("Session '$id' missing completionStatus.")
            val status = runCatching { CompletionStatus.valueOf(statusRaw) }.getOrNull()
                ?: return BackupParseResult.Invalid("Session '$id' has unknown completionStatus '$statusRaw'.")
            val startedAt = obj.reqLong("startedAtWallMs")
                ?: return BackupParseResult.Invalid("Session '$id' invalid startedAtWallMs.")
            val endedAt = obj.reqLong("endedAtWallMs")
                ?: return BackupParseResult.Invalid("Session '$id' invalid endedAtWallMs.")
            if (startedAt < 0L || endedAt < startedAt) {
                return BackupParseResult.Invalid("Session '$id' has invalid start/end timestamps.")
            }
            val plannedMs = obj.reqLong("plannedDurationMs")
                ?: return BackupParseResult.Invalid("Session '$id' invalid plannedDurationMs.")
            val durationMs = obj.reqLong("durationMs")
                ?: return BackupParseResult.Invalid("Session '$id' invalid durationMs.")
            val breakMs = if ("breakDurationMs" in obj.fields) {
                obj.reqLong("breakDurationMs")?.takeIf { it >= 0L }
                    ?: return BackupParseResult.Invalid("Session '$id' has invalid break time.")
            } else 0L
            if (plannedMs < 0L || durationMs < 0L) {
                return BackupParseResult.Invalid("Session '$id' has negative duration.")
            }
            val subjectId = obj.optNullableString("subjectId")?.takeIf { it.isNotBlank() }
            if (subjectId != null && subjectId !in subjectIds) {
                return BackupParseResult.Invalid("Session '$id' references unknown subjectId '$subjectId'.")
            }
            val topic = obj.optNullableString("topic")?.trim()?.takeIf { it.isNotEmpty() }
            val notes = obj.optNullableString("notes")?.trim()?.takeIf { it.isNotEmpty() }
            val isManual = obj.reqBool("isManualEntry")
                ?: return BackupParseResult.Invalid("Session '$id' invalid isManualEntry.")

            sessions += StudySession(
                id = id,
                mode = mode,
                completionStatus = status,
                startedAtWallMs = startedAt,
                endedAtWallMs = endedAt,
                plannedDurationMs = plannedMs,
                durationMs = durationMs,
                breakDurationMs = breakMs,
                subjectId = subjectId,
                topic = topic,
                notes = notes,
                isManualEntry = isManual,
            )
        }

        // 3. Validate goals (optional in v1, present in v2)
        val goals = mutableListOf<SubjectStudyGoal>()
        val goalsRaw = root.fields["goals"]
        if (goalsRaw != null && goalsRaw !is JsonValue.Null) {
            val goalsArr = (goalsRaw as? JsonValue.Arr)?.items
                ?: return BackupParseResult.Invalid("'goals' must be an array.")
            if (goalsArr.size > MAX_GOALS) {
                return BackupParseResult.Invalid("Backup contains more than $MAX_GOALS study goals.")
            }
            val goalIds = HashSet<String>()
            for ((idx, item) in goalsArr.withIndex()) {
                val obj = item as? JsonValue.Obj
                    ?: return BackupParseResult.Invalid("Goal #$idx is not an object.")
                val id = obj.reqNonBlankString("id")
                    ?: return BackupParseResult.Invalid("Goal #$idx missing id.")
                if (!goalIds.add(id)) {
                    return BackupParseResult.Invalid("Duplicate goal id '$id'.")
                }
                val subjectId = obj.reqNonBlankString("subjectId")
                    ?: return BackupParseResult.Invalid("Goal '$id' missing subjectId.")
                if (subjectId !in subjectIds) {
                    return BackupParseResult.Invalid("Goal '$id' references unknown subjectId '$subjectId'.")
                }
                val targetMin = obj.reqInt("targetDurationMinutes")
                    ?: return BackupParseResult.Invalid("Goal '$id' invalid targetDurationMinutes.")
                if (targetMin !in SubjectStudyGoalValidator.MIN_TARGET_MINUTES..SubjectStudyGoalValidator.MAX_ABSOLUTE_TARGET_MINUTES) {
                    return BackupParseResult.Invalid("Goal '$id' targetDurationMinutes out of bounds.")
                }
                val startIso = obj.reqNonBlankString("startDateIso")
                    ?: return BackupParseResult.Invalid("Goal '$id' missing startDateIso.")
                if (runCatching { LocalDate.parse(startIso) }.isFailure) {
                    return BackupParseResult.Invalid("Goal '$id' invalid startDateIso '$startIso'.")
                }
                val createdAt = obj.reqLong("createdAtWallMs")
                    ?: return BackupParseResult.Invalid("Goal '$id' invalid createdAtWallMs.")
                if (createdAt < 0L) {
                    return BackupParseResult.Invalid("Goal '$id' negative createdAtWallMs.")
                }
                val unitRaw = obj.optNullableString("durationUnit") ?: GoalDurationUnit.DAYS.name
                val unit = GoalDurationUnit.fromStored(unitRaw)
                    ?: return BackupParseResult.Invalid("Goal '$id' invalid durationUnit '$unitRaw'.")
                val durVal = obj.optInt("durationValue") ?: 7
                val validDur = when (unit) {
                    GoalDurationUnit.DAYS -> durVal in SubjectStudyGoalValidator.MIN_CUSTOM_DAYS..SubjectStudyGoalValidator.MAX_CUSTOM_DAYS
                    GoalDurationUnit.MONTHS -> durVal in 1..12
                }
                if (!validDur) {
                    return BackupParseResult.Invalid("Goal '$id' invalid durationValue $durVal for $unit.")
                }
                val endAt = obj.optLong("endAtWallMs")
                if (endAt != null && endAt <= createdAt) {
                    return BackupParseResult.Invalid("Goal '$id' endAtWallMs must be after createdAtWallMs.")
                }
                goals += SubjectStudyGoal(
                    id = id,
                    subjectId = subjectId,
                    targetDurationMinutes = targetMin,
                    startDateIso = startIso,
                    createdAtWallMs = createdAt,
                    durationUnit = unit,
                    durationValue = durVal,
                    endAtWallMs = endAt,
                )
            }
        }

        // 4. Validate media BEFORE resolving settings so missing media triggers safe fallback
        val media = when (val mediaRes = parseMedia(root.fields["media"])) {
            is MediaParseResult.Ok -> mediaRes.media
            is MediaParseResult.Err -> return BackupParseResult.Invalid(mediaRes.message)
        }

        // 5. Validate settings (optional in v1, expected in v2)
        val settingsRaw = root.fields["settings"]
        val settings: PortableBackupSettings? = if (settingsRaw == null || settingsRaw is JsonValue.Null) {
            null
        } else {
            val sObj = settingsRaw as? JsonValue.Obj
                ?: return BackupParseResult.Invalid("'settings' must be an object.")
            when (val res = parseSettings(sObj, subjectIds, media)) {
                is SettingsParseResult.Ok -> res.settings
                is SettingsParseResult.Err -> return BackupParseResult.Invalid(res.message)
            }
        }

        return BackupParseResult.Valid(
            ValidatedZamanBackup(
                schemaVersion = schemaVersion,
                exportedAtWallMs = exportedAtWallMs,
                subjects = subjects,
                sessions = sessions,
                goals = goals,
                settings = settings,
                media = media,
            )
        )
    }

    private sealed interface MediaParseResult {
        data class Ok(val media: PortableBackupMedia) : MediaParseResult
        data class Err(val message: String) : MediaParseResult
    }

    private fun parseMedia(raw: JsonValue?): MediaParseResult {
        if (raw == null || raw is JsonValue.Null) return MediaParseResult.Ok(PortableBackupMedia())
        val obj = raw as? JsonValue.Obj ?: return MediaParseResult.Err("'media' must be an object.")
        val decoder = Base64.getDecoder()

        val photoVal = obj.fields["clockBackgroundPhoto"]
        val photoBytes: ByteArray? = if (photoVal == null || photoVal is JsonValue.Null) {
            null
        } else {
            val pObj = photoVal as? JsonValue.Obj
                ?: return MediaParseResult.Err("'clockBackgroundPhoto' must be an object.")
            val b64Str = pObj.reqNonBlankString("base64Data")
                ?: return MediaParseResult.Err("'clockBackgroundPhoto' missing base64Data.")
            val decoded = try {
                decoder.decode(b64Str)
            } catch (_: IllegalArgumentException) {
                return MediaParseResult.Err("'clockBackgroundPhoto' contains invalid base64 data.")
            }
            if (decoded.isEmpty() || decoded.size > MAX_CLOCK_PHOTO_BYTES) {
                return MediaParseResult.Err("'clockBackgroundPhoto' size is out of bounds (max 4 MB).")
            }
            decoded
        }

        val soundVal = obj.fields["customAlertSound"]
        val customSound: PortableCustomSound? = if (soundVal == null || soundVal is JsonValue.Null) {
            null
        } else {
            val aObj = soundVal as? JsonValue.Obj
                ?: return MediaParseResult.Err("'customAlertSound' must be an object.")
            val displayName = aObj.reqNonBlankString("displayName")?.trim()?.take(48)
                ?: return MediaParseResult.Err("'customAlertSound' missing displayName.")
            val ext = aObj.reqNonBlankString("extension")?.trim()?.lowercase(Locale.US)
                ?: return MediaParseResult.Err("'customAlertSound' missing extension.")
            if (ext !in ALLOWED_SOUND_EXTENSIONS) {
                return MediaParseResult.Err("'customAlertSound' extension '$ext' is not supported.")
            }
            val b64Str = aObj.reqNonBlankString("base64Data")
                ?: return MediaParseResult.Err("'customAlertSound' missing base64Data.")
            val decoded = try {
                decoder.decode(b64Str)
            } catch (_: IllegalArgumentException) {
                return MediaParseResult.Err("'customAlertSound' contains invalid base64 data.")
            }
            if (decoded.isEmpty() || decoded.size > MAX_CUSTOM_SOUND_BYTES) {
                return MediaParseResult.Err("'customAlertSound' size is out of bounds (max 10 MB).")
            }
            PortableCustomSound(displayName = displayName, extension = ext, bytes = decoded)
        }

        return MediaParseResult.Ok(
            PortableBackupMedia(clockPhotoBytes = photoBytes, customSound = customSound)
        )
    }

    private sealed interface SettingsParseResult {
        data class Ok(val settings: PortableBackupSettings) : SettingsParseResult
        data class Err(val message: String) : SettingsParseResult
    }

    private fun parseSettings(
        sObj: JsonValue.Obj,
        subjectIds: Set<String>,
        media: PortableBackupMedia,
    ): SettingsParseResult {
        val baseObj = sObj.fields["baseConfig"] as? JsonValue.Obj
            ?: return SettingsParseResult.Err("'settings.baseConfig' missing or invalid.")
        val focus = baseObj.reqInt("focusMinutes")
            ?.takeIf { it in TimerPresetValidator.MIN_FOCUS_MINUTES..TimerPresetValidator.MAX_FOCUS_MINUTES }
            ?: return SettingsParseResult.Err("Invalid baseConfig.focusMinutes.")
        val shortBreak = baseObj.reqInt("shortBreakMinutes")
            ?.takeIf { it in TimerPresetValidator.MIN_SHORT_BREAK_MINUTES..TimerPresetValidator.MAX_SHORT_BREAK_MINUTES }
            ?: return SettingsParseResult.Err("Invalid baseConfig.shortBreakMinutes.")
        val longBreak = baseObj.reqInt("longBreakMinutes")
            ?.takeIf { it in TimerPresetValidator.MIN_LONG_BREAK_MINUTES..TimerPresetValidator.MAX_LONG_BREAK_MINUTES }
            ?: return SettingsParseResult.Err("Invalid baseConfig.longBreakMinutes.")
        val interval = baseObj.reqInt("longBreakInterval")
            ?.takeIf { it in TimerPresetValidator.MIN_LONG_BREAK_INTERVAL..TimerPresetValidator.MAX_LONG_BREAK_INTERVAL }
            ?: return SettingsParseResult.Err("Invalid baseConfig.longBreakInterval.")
        val countdown = baseObj.reqInt("customCountdownMinutes")
            ?.takeIf { it in TimerPresetValidator.MIN_COUNTDOWN_MINUTES..TimerPresetValidator.MAX_COUNTDOWN_MINUTES }
            ?: return SettingsParseResult.Err("Invalid baseConfig.customCountdownMinutes.")

        val globalAutoBreak = sObj.optBool("globalAutoStartBreak")
        val globalAutoNext = sObj.optBool("globalAutoStartNextFocus")
        val baseConfig = TimerConfig(
            focusMinutes = focus,
            shortBreakMinutes = shortBreak,
            longBreakMinutes = longBreak,
            longBreakInterval = interval,
            customCountdownMinutes = countdown,
            autoStartBreak = baseObj.optBool("autoStartBreak") ?: globalAutoBreak ?: false,
            autoStartNextFocus = globalAutoNext ?: false,
        )

        // Pomodoro presets
        val pomoArr = sObj.reqArr("pomodoroPresets")
            ?: return SettingsParseResult.Err("Missing 'settings.pomodoroPresets'.")
        if (pomoArr.size > MAX_PRESETS_PER_MODE) {
            return SettingsParseResult.Err("Too many Pomodoro presets (max $MAX_PRESETS_PER_MODE).")
        }
        val pomoPresets = mutableListOf<PomodoroPreset>()
        val pomoIds = HashSet<String>()
        val pomoNames = HashSet<String>()
        for ((idx, item) in pomoArr.withIndex()) {
            val pObj = item as? JsonValue.Obj
                ?: return SettingsParseResult.Err("Pomodoro preset #$idx is not an object.")
            val id = pObj.reqNonBlankString("id") ?: return SettingsParseResult.Err("Pomodoro preset #$idx missing id.")
            if (!pomoIds.add(id)) return SettingsParseResult.Err("Duplicate Pomodoro preset id '$id'.")
            val name = pObj.reqNonBlankString("name")?.trim()
                ?: return SettingsParseResult.Err("Pomodoro preset '$id' missing name.")
            if (name.length > TimerPresetValidator.MAX_PRESET_NAME_LENGTH ||
                name.equals(TimerPresetValidator.RESERVED_DEFAULT_NAME, ignoreCase = true) ||
                !pomoNames.add(name.lowercase(Locale.US))
            ) {
                return SettingsParseResult.Err("Invalid or duplicate Pomodoro preset name '$name'.")
            }
            val pFocus = pObj.reqInt("focusMinutes")
                ?.takeIf { it in TimerPresetValidator.MIN_FOCUS_MINUTES..TimerPresetValidator.MAX_FOCUS_MINUTES }
                ?: return SettingsParseResult.Err("Pomodoro preset '$name' invalid focusMinutes.")
            val pShort = pObj.reqInt("shortBreakMinutes")
                ?.takeIf { it in TimerPresetValidator.MIN_SHORT_BREAK_MINUTES..TimerPresetValidator.MAX_SHORT_BREAK_MINUTES }
                ?: return SettingsParseResult.Err("Pomodoro preset '$name' invalid shortBreakMinutes.")
            val pLong = pObj.reqInt("longBreakMinutes")
                ?.takeIf { it in TimerPresetValidator.MIN_LONG_BREAK_MINUTES..TimerPresetValidator.MAX_LONG_BREAK_MINUTES }
                ?: return SettingsParseResult.Err("Pomodoro preset '$name' invalid longBreakMinutes.")
            val pInt = pObj.reqInt("longBreakInterval")
                ?.takeIf { it in TimerPresetValidator.MIN_LONG_BREAK_INTERVAL..TimerPresetValidator.MAX_LONG_BREAK_INTERVAL }
                ?: return SettingsParseResult.Err("Pomodoro preset '$name' invalid longBreakInterval.")
            pomoPresets += PomodoroPreset(id, name, PomodoroTiming(pFocus, pShort, pLong, pInt))
        }
        val activePomoId = sObj.optNullableString("activePomodoroPresetId")?.takeIf { it.isNotBlank() }
        if (activePomoId != null && activePomoId !in pomoIds) {
            return SettingsParseResult.Err("activePomodoroPresetId '$activePomoId' does not exist in pomodoroPresets.")
        }

        // Countdown presets
        val cdArr = sObj.reqArr("countdownPresets")
            ?: return SettingsParseResult.Err("Missing 'settings.countdownPresets'.")
        if (cdArr.size > MAX_PRESETS_PER_MODE) {
            return SettingsParseResult.Err("Too many Countdown presets (max $MAX_PRESETS_PER_MODE).")
        }
        val cdPresets = mutableListOf<CountdownPreset>()
        val cdIds = HashSet<String>()
        val cdNames = HashSet<String>()
        for ((idx, item) in cdArr.withIndex()) {
            val cObj = item as? JsonValue.Obj
                ?: return SettingsParseResult.Err("Countdown preset #$idx is not an object.")
            val id = cObj.reqNonBlankString("id") ?: return SettingsParseResult.Err("Countdown preset #$idx missing id.")
            if (!cdIds.add(id)) return SettingsParseResult.Err("Duplicate Countdown preset id '$id'.")
            val name = cObj.reqNonBlankString("name")?.trim()
                ?: return SettingsParseResult.Err("Countdown preset '$id' missing name.")
            if (name.length > TimerPresetValidator.MAX_PRESET_NAME_LENGTH ||
                name.equals(TimerPresetValidator.RESERVED_DEFAULT_NAME, ignoreCase = true) ||
                !cdNames.add(name.lowercase(Locale.US))
            ) {
                return SettingsParseResult.Err("Invalid or duplicate Countdown preset name '$name'.")
            }
            val mins = cObj.reqInt("minutes")
                ?.takeIf { it in TimerPresetValidator.MIN_COUNTDOWN_MINUTES..TimerPresetValidator.MAX_COUNTDOWN_MINUTES }
                ?: return SettingsParseResult.Err("Countdown preset '$name' invalid minutes.")
            cdPresets += CountdownPreset(id, name, mins)
        }
        val activeCdId = sObj.optNullableString("activeCountdownPresetId")?.takeIf { it.isNotBlank() }
        if (activeCdId != null && activeCdId !in cdIds) {
            return SettingsParseResult.Err("activeCountdownPresetId '$activeCdId' does not exist in countdownPresets.")
        }

        val lastSubjectId = sObj.optNullableString("lastSelectedSubjectId")?.takeIf { it.isNotBlank() }
        if (lastSubjectId != null && lastSubjectId !in subjectIds) {
            return SettingsParseResult.Err("lastSelectedSubjectId '$lastSubjectId' does not exist in subjects.")
        }
        val dailyTargetRaw = sObj.fields["dailyStudyTargetMinutes"]
        val dailyTargetMinutes: Int? = if (dailyTargetRaw == null || dailyTargetRaw is JsonValue.Null) {
            null
        } else {
            val mins = sObj.optInt("dailyStudyTargetMinutes")
                ?: return SettingsParseResult.Err("Invalid settings.dailyStudyTargetMinutes.")
            if (mins !in DailyStudyTargetCalculator.MIN_TARGET_MINUTES..DailyStudyTargetCalculator.MAX_TARGET_MINUTES) {
                return SettingsParseResult.Err("settings.dailyStudyTargetMinutes out of bounds.")
            }
            mins
        }
        val statsPeriodModeRaw = sObj.fields["statsPeriodMode"]
        val statsPeriodMode: StatsPeriodMode = when (statsPeriodModeRaw) {
            null, is JsonValue.Null -> StatsPeriodMode.CALENDAR
            is JsonValue.Str -> StatsPeriodMode.fromStored(statsPeriodModeRaw.value, fallback = StatsPeriodMode.CALENDAR)
            else -> return SettingsParseResult.Err("Invalid settings.statsPeriodMode.")
        }

        // Appearance (safe fallback if CUSTOM_PHOTO is selected without embedded photo bytes)
        val appObj = sObj.fields["appearance"] as? JsonValue.Obj
            ?: return SettingsParseResult.Err("'settings.appearance' missing or invalid.")
        val themeMode = ThemeMode.fromStored(appObj.optNullableString("themeMode"))
        val accentPalette = AccentPalette.fromStored(appObj.optNullableString("accentPalette"))
        val keepScreenOn = appObj.optBool("keepScreenOnWhileRunning") ?: false
        val clockFont = ClockFontStyle.fromStored(appObj.optNullableString("clockFontStyle"))
        val rawBg = ClockBackgroundStyle.fromStored(appObj.optNullableString("clockBackgroundStyle"))
        val hasPhoto = media.clockPhotoBytes != null
        val safeBg = if (rawBg == ClockBackgroundStyle.CUSTOM_PHOTO && !hasPhoto) {
            ClockBackgroundStyle.WARM_INK
        } else {
            rawBg
        }
        val pipEnabled = appObj.optBool("pipOnHomeFromFullScreenEnabled") ?: true
        val startFullScreen = appObj.optBool("startInFullScreenEnabled") ?: false
        val appearance = AppearanceSettings(
            themeMode = themeMode,
            accentPalette = accentPalette,
            keepScreenOnWhileRunning = keepScreenOn,
            clockFontStyle = clockFont,
            clockBackgroundStyle = safeBg,
            clockBackgroundFraming = ClockBackgroundFraming.decode(appObj.optNullableString("clockBackgroundFraming")),
            hasCustomClockBackground = hasPhoto,
            pipOnHomeFromFullScreenEnabled = pipEnabled,
            startInFullScreenEnabled = startFullScreen,
            quickPauseEnabled = appObj.optBool("quickPauseEnabled") ?: false,
            showStudyStreak = appObj.optBool("showStudyStreak") ?: false,
            animateClockBackground = appObj.optBool("animateClockBackground") ?: true,
        )

        // Alerts (safe fallback if CUSTOM is selected without embedded sound bytes)
        val alertObj = sObj.fields["alerts"] as? JsonValue.Obj
            ?: return SettingsParseResult.Err("'settings.alerts' missing or invalid.")
        val rawSound = CompletionSound.fromStored(alertObj.optNullableString("completionSound"))
        val hasSound = media.customSound != null
        val safeSound = if (rawSound == CompletionSound.CUSTOM && !hasSound) {
            CompletionSound.SYSTEM_DEFAULT
        } else {
            rawSound
        }
        val vibration = alertObj.optBool("vibrationEnabled") ?: true
        val alerts = AlertSettings(
            completionSound = safeSound,
            vibrationEnabled = vibration,
            breakStartSound = BreakSound.fromStored(alertObj.optNullableString("breakStartSound"), BreakSound.SILENT),
            breakEndSound = BreakSound.fromStored(alertObj.optNullableString("breakEndSound"), BreakSound.DEFAULT),
            customSoundDisplayName = media.customSound?.displayName,
        )

        return SettingsParseResult.Ok(
            PortableBackupSettings(
                baseConfig = baseConfig,
                globalAutoStartBreak = globalAutoBreak,
                globalAutoStartNextFocus = globalAutoNext,
                pomodoroPresets = pomoPresets,
                activePomodoroPresetId = activePomoId,
                countdownPresets = cdPresets,
                activeCountdownPresetId = activeCdId,
                lastSelectedSubjectId = lastSubjectId,
                dailyStudyTargetMinutes = dailyTargetMinutes,
                statsPeriodMode = statsPeriodMode,
                appearance = appearance,
                alerts = alerts,
            )
        )
    }

    private fun parseColorHex(raw: String): Long? {
        val cleaned = raw.trim().removePrefix("#")
        if (cleaned.length != 8 && cleaned.length != 6) return null
        val parsed = cleaned.toLongOrNull(16) ?: return null
        return if (cleaned.length == 6) (0xFF000000L or parsed) else parsed
    }

    private fun formatColorHex(argb: Long): String =
        String.format(Locale.US, "#%08X", argb and 0xFFFFFFFFL)

    private fun jsonNullableString(value: String?): String =
        if (value == null) "null" else jsonString(value)

    private fun jsonString(value: String): String = buildString(value.length + 2) {
        append('"')
        for (ch in value) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch.code < 0x20) append(String.format(Locale.US, "\\u%04x", ch.code)) else append(ch)
            }
        }
        append('"')
    }

    // --- Minimal strict bounded recursive-descent JSON parser (exact Long integers, zero dependencies) ---

    private sealed interface JsonValue {
        data class Obj(val fields: Map<String, JsonValue>) : JsonValue
        data class Arr(val items: List<JsonValue>) : JsonValue
        data class Str(val value: String) : JsonValue
        data class Num(val raw: String) : JsonValue
        data class Bool(val value: Boolean) : JsonValue
        data object Null : JsonValue
    }

    private fun JsonValue.Obj.reqNonBlankString(key: String): String? =
        (fields[key] as? JsonValue.Str)?.value?.takeIf { it.isNotBlank() }

    private fun JsonValue.Obj.optNullableString(key: String): String? = when (val v = fields[key]) {
        null, JsonValue.Null -> null
        is JsonValue.Str -> v.value
        else -> null
    }

    private fun JsonValue.Obj.reqLong(key: String): Long? =
        (fields[key] as? JsonValue.Num)?.raw?.toLongOrNull()

    private fun JsonValue.Obj.optLong(key: String): Long? = when (val v = fields[key]) {
        null, JsonValue.Null -> null
        is JsonValue.Num -> v.raw.toLongOrNull()
        else -> null
    }

    private fun JsonValue.Obj.reqInt(key: String): Int? =
        (fields[key] as? JsonValue.Num)?.raw?.toIntOrNull()

    private fun JsonValue.Obj.optInt(key: String): Int? = when (val v = fields[key]) {
        null, JsonValue.Null -> null
        is JsonValue.Num -> v.raw.toIntOrNull()
        else -> null
    }

    private fun JsonValue.Obj.reqBool(key: String): Boolean? =
        (fields[key] as? JsonValue.Bool)?.value

    private fun JsonValue.Obj.optBool(key: String): Boolean? = when (val v = fields[key]) {
        null, JsonValue.Null -> null
        is JsonValue.Bool -> v.value
        else -> null
    }

    private fun JsonValue.Obj.reqArr(key: String): List<JsonValue>? =
        (fields[key] as? JsonValue.Arr)?.items

    private class JsonParseException(message: String) : Exception(message)

    private class StrictJsonParser(private val src: String) {
        private var pos = 0

        fun parse(): JsonValue {
            skipWhitespace()
            val value = parseValue(0)
            skipWhitespace()
            if (pos != src.length) throw JsonParseException("Unexpected trailing characters at offset $pos.")
            return value
        }

        private fun parseValue(depth: Int): JsonValue {
            if (depth > MAX_JSON_DEPTH) throw JsonParseException("JSON nesting exceeds limit.")
            skipWhitespace()
            if (pos >= src.length) throw JsonParseException("Unexpected end of input.")
            return when (src[pos]) {
                '{' -> parseObject(depth + 1)
                '[' -> parseArray(depth + 1)
                '"' -> JsonValue.Str(parseString())
                't' -> parseLiteral("true", JsonValue.Bool(true))
                'f' -> parseLiteral("false", JsonValue.Bool(false))
                'n' -> parseLiteral("null", JsonValue.Null)
                '-', in '0'..'9' -> parseNumber()
                else -> throw JsonParseException("Unexpected character '${src[pos]}' at offset $pos.")
            }
        }

        private fun parseObject(depth: Int): JsonValue.Obj {
            pos++ // '{'
            skipWhitespace()
            val map = LinkedHashMap<String, JsonValue>()
            if (pos < src.length && src[pos] == '}') {
                pos++
                return JsonValue.Obj(map)
            }
            while (true) {
                skipWhitespace()
                if (pos >= src.length || src[pos] != '"') {
                    throw JsonParseException("Expected object key at offset $pos.")
                }
                val key = parseString()
                skipWhitespace()
                if (pos >= src.length || src[pos] != ':') {
                    throw JsonParseException("Expected ':' after key '$key' at offset $pos.")
                }
                pos++
                val value = parseValue(depth)
                map[key] = value
                skipWhitespace()
                if (pos >= src.length) throw JsonParseException("Unterminated object.")
                when (src[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return JsonValue.Obj(map)
                    }
                    else -> throw JsonParseException("Expected ',' or '}' at offset $pos.")
                }
            }
        }

        private fun parseArray(depth: Int): JsonValue.Arr {
            pos++ // '['
            skipWhitespace()
            val list = ArrayList<JsonValue>()
            if (pos < src.length && src[pos] == ']') {
                pos++
                return JsonValue.Arr(list)
            }
            while (true) {
                list += parseValue(depth)
                skipWhitespace()
                if (pos >= src.length) throw JsonParseException("Unterminated array.")
                when (src[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return JsonValue.Arr(list)
                    }
                    else -> throw JsonParseException("Expected ',' or ']' at offset $pos.")
                }
            }
        }

        private fun parseString(): String {
            pos++ // opening '"'
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) throw JsonParseException("Unterminated escape sequence.")
                        when (val esc = src[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) throw JsonParseException("Invalid unicode escape.")
                                val hex = src.substring(pos, pos + 4)
                                val code = hex.toIntOrNull(16)
                                    ?: throw JsonParseException("Invalid unicode hex '$hex'.")
                                sb.append(code.toChar())
                                pos += 4
                            }
                            else -> throw JsonParseException("Invalid escape '\\$esc'.")
                        }
                    }
                    else -> {
                        if (ch.code < 0x20) throw JsonParseException("Unescaped control character in string.")
                        sb.append(ch)
                    }
                }
            }
            throw JsonParseException("Unterminated string.")
        }

        private fun parseNumber(): JsonValue.Num {
            val start = pos
            if (src[pos] == '-') pos++
            if (pos >= src.length || src[pos] !in '0'..'9') {
                throw JsonParseException("Invalid number at offset $start.")
            }
            if (src[pos] == '0') {
                pos++
            } else {
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            if (pos < src.length && src[pos] == '.') {
                pos++
                if (pos >= src.length || src[pos] !in '0'..'9') throw JsonParseException("Invalid fraction at offset $pos.")
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
                if (pos >= src.length || src[pos] !in '0'..'9') throw JsonParseException("Invalid exponent at offset $pos.")
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            return JsonValue.Num(src.substring(start, pos))
        }

        private fun parseLiteral(expected: String, result: JsonValue): JsonValue {
            if (!src.startsWith(expected, pos)) {
                throw JsonParseException("Expected '$expected' at offset $pos.")
            }
            pos += expected.length
            return result
        }

        private fun skipWhitespace() {
            while (pos < src.length && src[pos] in charArrayOf(' ', '\t', '\n', '\r')) {
                pos++
            }
        }
    }
}
