package com.studytimer.app.data.repository

import com.studytimer.app.domain.model.AlertSettings
import com.studytimer.app.domain.model.ClockBackgroundFraming
import com.studytimer.app.domain.model.BreakSound
import com.studytimer.app.domain.model.didStartBreak
import com.studytimer.app.domain.model.isBreak
import com.studytimer.app.domain.model.CompletionSound
import com.studytimer.app.domain.model.CountdownPreset
import com.studytimer.app.domain.model.PomodoroPreset
import com.studytimer.app.domain.model.PomodoroTiming

import androidx.room.withTransaction
import com.studytimer.app.data.db.ActiveTimerStateEntity
import com.studytimer.app.data.db.CompletionDraftEntity
import com.studytimer.app.data.db.StudySessionEntity
import com.studytimer.app.data.db.StudyTimerDatabase
import com.studytimer.app.data.os.AlarmSchedulePrecision
import com.studytimer.app.data.os.AlarmScheduler
import com.studytimer.app.data.os.ClockProvider
import com.studytimer.app.data.os.TimerNotifier
import com.studytimer.app.data.prefs.UserPreferencesRepository
import com.studytimer.app.domain.model.ActiveTimerState
import com.studytimer.app.domain.model.CompletionDraft
import com.studytimer.app.domain.model.StudySession
import com.studytimer.app.domain.model.OngoingNotificationAction
import com.studytimer.app.domain.model.TimerMode
import android.content.Context
import com.studytimer.app.data.os.ClockBackgroundStorage
import com.studytimer.app.data.os.CustomSoundImportResult
import com.studytimer.app.data.os.CustomSoundStorage
import com.studytimer.app.domain.export.BackupRestoreExecutor
import com.studytimer.app.domain.export.BackupRestoreOutcome
import com.studytimer.app.domain.export.BackupRestoreSteps
import com.studytimer.app.domain.export.PortableBackupMedia
import com.studytimer.app.domain.export.PortableCustomSound
import com.studytimer.app.domain.export.StudyDataExportSnapshot
import com.studytimer.app.domain.export.StudyDataExporter
import com.studytimer.app.domain.export.ValidatedZamanBackup
import com.studytimer.app.domain.export.ZamanBackupCodec
import com.studytimer.app.domain.export.ZamanBackupExportResult
import com.studytimer.app.domain.export.ZamanBackupPayload
import com.studytimer.app.data.db.SubjectEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import com.studytimer.app.domain.model.TimerPolicy
import com.studytimer.app.domain.timer.EngineEffect
import com.studytimer.app.domain.timer.TimerCommand
import com.studytimer.app.domain.timer.TimerEngine
import com.studytimer.app.domain.timer.TimerActionTarget
import com.studytimer.app.domain.timer.resolveExplicitSaveDraftId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.studytimer.app.domain.model.OneSessionOverride
import com.studytimer.app.domain.model.OneSessionStage
import com.studytimer.app.domain.model.TimerConfig
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class BulkEraseResult(
    val sessionsDeleted: Int,
    val subjectsDeleted: Int,
    val draftsDeleted: Int,
)

data class BackupRestoreSummary(
    val schemaVersion: Int,
    val subjectsRestored: Int,
    val sessionsRestored: Int,
    val goalsRestored: Int,
    val settingsRestored: Boolean,
    val clockPhotoRestored: Boolean,
    val customSoundRestored: Boolean,
)

sealed interface BackupRestoreResult {
    data class Success(val summary: BackupRestoreSummary) : BackupRestoreResult
    data class FailedPreserved(val message: String) : BackupRestoreResult
    data class PartialFailureRetryable(val message: String) : BackupRestoreResult
}

class TimerRepository(
    private val database: StudyTimerDatabase,
    private val preferences: UserPreferencesRepository,
    val clockProvider: ClockProvider,
    private val alarmScheduler: AlarmScheduler,
    private val notifier: TimerNotifier,
    private val focusDoNotDisturb: com.studytimer.app.data.os.FocusDoNotDisturb,
    private val engine: TimerEngine = TimerEngine(),
) {
    private val mutex = Mutex()
    val focusDoNotDisturbActive = focusDoNotDisturb.active

    suspend fun toggleFocusDoNotDisturb(): Boolean = mutex.withLock {
        val state = database.activeTimerDao().get()?.toDomain() ?: ActiveTimerState.initial()
        focusDoNotDisturb.toggle(state)
    }

    private val _exactAlarmGranted = MutableStateFlow(alarmScheduler.canScheduleExactAlarms())
    val exactAlarmGranted: StateFlow<Boolean> = _exactAlarmGranted.asStateFlow()

    private val _lastAlarmPrecision = MutableStateFlow<AlarmSchedulePrecision?>(null)
    val lastAlarmPrecision: StateFlow<AlarmSchedulePrecision?> = _lastAlarmPrecision.asStateFlow()

    val activeTimerStateFlow: Flow<ActiveTimerState> = database.activeTimerDao().observe().map { entity ->
        entity?.toDomain() ?: ActiveTimerState.initial()
    }

    val pendingDraftsFlow: Flow<List<CompletionDraft>> = database.completionDraftDao().observeAll().map { list ->
        list.map { it.toDomain() }
    }

    val savedSessionsFlow: Flow<List<StudySession>> = database.studySessionDao().observeAll().map { list ->
        list.map { it.toDomain() }
    }

    val subjectsFlow: Flow<List<com.studytimer.app.domain.model.Subject>> = database.subjectDao().observeAll().map { list ->
        list.map { it.toDomain() }
    }

    val lastSelectedSubjectIdFlow: Flow<String?> = preferences.lastSelectedSubjectIdFlow

    val preferencesSnapshotFlow: Flow<com.studytimer.app.domain.model.TimerPreferencesSnapshot> =
        preferences.preferencesSnapshotFlow

    val appearanceSettingsFlow: Flow<com.studytimer.app.domain.model.AppearanceSettings> =
        preferences.appearanceSettingsFlow

    val statsPeriodModeFlow: Flow<com.studytimer.app.domain.stats.StatsPeriodMode> =
        preferences.statsPeriodModeFlow

    val alertSettingsFlow: Flow<com.studytimer.app.domain.model.AlertSettings> =
        preferences.alertSettingsFlow

    val timerPolicyFlow: Flow<TimerPolicy> = preferencesSnapshotFlow.map { it.effectivePolicy }

    fun refreshExactAlarmStatus(): Boolean {
        val granted = alarmScheduler.canScheduleExactAlarms()
        _exactAlarmGranted.value = granted
        return granted
    }

    suspend fun start() = execute(TimerCommand.Start)
    suspend fun pause() = execute(TimerCommand.Pause)
    suspend fun resume() = execute(TimerCommand.Resume)
    suspend fun reset() = execute(TimerCommand.Reset)
    suspend fun finishEarly() {
        execute(TimerCommand.FinishEarly)
    }

    suspend fun handleNotificationAction(
        action: OngoingNotificationAction,
        expectedTarget: TimerActionTarget,
    ) {
        // Reconcile elapsed countdowns first so a notification tap after natural completion
        // never alters the transitioned phase or drops the natural completion.
        execute(TimerCommand.Reconcile)
        when (action) {
            OngoingNotificationAction.PAUSE -> execute(TimerCommand.PauseTargeted(expectedTarget))
            OngoingNotificationAction.RESUME -> execute(TimerCommand.ResumeTargeted(expectedTarget))
            OngoingNotificationAction.FINISH -> execute(TimerCommand.FinishStudy(expectedTarget))
        }
    }

    suspend fun finishStudy(expectedTarget: TimerActionTarget) {
        execute(TimerCommand.FinishStudy(expectedTarget))
    }

    /**
     * Finishes an active or paused study segment matching [expectedTarget] and returns the exact
     * `completionId` of the draft freshly created by this invocation, or `null` if the target is
     * stale, on a break, zero-elapsed, already completed, or already persisted.
     */
    suspend fun finishStudyAndReturnCreatedDraftId(expectedTarget: TimerActionTarget): String? =
        execute(TimerCommand.FinishStudy(expectedTarget))
    suspend fun skipPhase() = execute(TimerCommand.SkipPhase)
    suspend fun stopCycle() = execute(TimerCommand.StopCycle)
    suspend fun selectMode(mode: TimerMode) = execute(TimerCommand.SelectMode(mode))
    suspend fun startOpenBreak(durationMinutes: Int?) {
        val command = if (durationMinutes == null) {
            TimerCommand.StartUntimedBreak
        } else {
            TimerCommand.StartOpenBreak(durationMinutes.coerceIn(1, 60) * 60_000L)
        }
        execute(command)
    }

    suspend fun extendBreak(segmentId: String, minutes: Int) = execute(TimerCommand.ExtendBreak(segmentId, minutes))
    suspend fun dismissRecoveryNotice() = execute(TimerCommand.DismissRecoveryNotice)

    /**
     * Persists a mode-scoped one-session timing override without modifying saved defaults
     * or named presets. Never alters an already running or paused timer segment.
     */
    suspend fun setOneSessionOverride(mode: TimerMode, config: TimerConfig?) {
        val next = if (config != null && (mode == TimerMode.POMODORO || mode == TimerMode.CUSTOM_COUNTDOWN)) {
            OneSessionOverride(mode = mode, config = config, stage = OneSessionStage.ARMED)
        } else {
            null
        }
        preferences.setOneSessionOverride(next)
        syncIdlePolicy()
    }

    suspend fun clearOneSessionOverride() {
        preferences.setOneSessionOverride(null)
        syncIdlePolicy()
    }

    suspend fun clearOneSessionOverrideForMode(mode: TimerMode) {
        preferences.clearOneSessionOverrideForMode(mode)
        syncIdlePolicy()
    }

    suspend fun updateBaseAutoTransitions(autoStartBreak: Boolean, autoStartNextFocus: Boolean) {
        preferences.updateBaseAutoTransitions(autoStartBreak, autoStartNextFocus)
        syncIdlePolicy()
    }

    // --- Pomodoro-only defaults & presets (never touch Countdown presets, selection, or Countdown override) ---

    suspend fun updateBasePomodoroTiming(timing: PomodoroTiming) {
        preferences.updateBasePomodoroTiming(timing)
        preferences.clearOneSessionOverrideForMode(TimerMode.POMODORO)
        syncIdlePolicy()
    }

    suspend fun resetBasePomodoroToClassic() {
        preferences.resetBasePomodoroToClassic()
        preferences.selectPomodoroPreset(null)
        preferences.clearOneSessionOverrideForMode(TimerMode.POMODORO)
        syncIdlePolicy()
    }

    suspend fun selectPomodoroPreset(presetId: String?) {
        preferences.selectPomodoroPreset(presetId)
        preferences.clearOneSessionOverrideForMode(TimerMode.POMODORO)
        syncIdlePolicy()
    }

    suspend fun createPomodoroPreset(
        name: String,
        timing: PomodoroTiming,
        activateImmediately: Boolean = true,
    ): PomodoroPreset {
        val created = preferences.createPomodoroPreset(name, timing, activateImmediately)
        if (activateImmediately) {
            preferences.clearOneSessionOverrideForMode(TimerMode.POMODORO)
        }
        syncIdlePolicy()
        return created
    }

    suspend fun updatePomodoroPreset(
        presetId: String,
        name: String,
        timing: PomodoroTiming,
    ): Boolean {
        val ok = preferences.updatePomodoroPreset(presetId, name, timing)
        if (ok) syncIdlePolicy()
        return ok
    }

    suspend fun deletePomodoroPreset(presetId: String): Boolean {
        val ok = preferences.deletePomodoroPreset(presetId)
        if (ok) syncIdlePolicy()
        return ok
    }

    // --- Countdown-only defaults & presets (never touch Pomodoro presets, selection, or Pomodoro override) ---

    suspend fun updateBaseCountdownMinutes(minutes: Int) {
        preferences.updateBaseCountdownMinutes(minutes)
        preferences.clearOneSessionOverrideForMode(TimerMode.CUSTOM_COUNTDOWN)
        syncIdlePolicy()
    }

    suspend fun resetBaseCountdownToClassic() {
        preferences.resetBaseCountdownToClassic()
        preferences.selectCountdownPreset(null)
        preferences.clearOneSessionOverrideForMode(TimerMode.CUSTOM_COUNTDOWN)
        syncIdlePolicy()
    }

    suspend fun selectCountdownPreset(presetId: String?) {
        preferences.selectCountdownPreset(presetId)
        preferences.clearOneSessionOverrideForMode(TimerMode.CUSTOM_COUNTDOWN)
        syncIdlePolicy()
    }

    suspend fun createCountdownPreset(
        name: String,
        minutes: Int,
        activateImmediately: Boolean = true,
    ): CountdownPreset {
        val created = preferences.createCountdownPreset(name, minutes, activateImmediately)
        if (activateImmediately) {
            preferences.clearOneSessionOverrideForMode(TimerMode.CUSTOM_COUNTDOWN)
        }
        syncIdlePolicy()
        return created
    }

    suspend fun updateCountdownPreset(
        presetId: String,
        name: String,
        minutes: Int,
    ): Boolean {
        val ok = preferences.updateCountdownPreset(presetId, name, minutes)
        if (ok) syncIdlePolicy()
        return ok
    }

    suspend fun deleteCountdownPreset(presetId: String): Boolean {
        val ok = preferences.deleteCountdownPreset(presetId)
        if (ok) syncIdlePolicy()
        return ok
    }

    suspend fun setThemeMode(mode: com.studytimer.app.domain.model.ThemeMode) {
        preferences.setThemeMode(mode)
    }

    suspend fun setAccentPalette(palette: com.studytimer.app.domain.model.AccentPalette) {
        preferences.setAccentPalette(palette)
    }

    suspend fun setPipOnHomeFromFullScreen(enabled: Boolean) {
        preferences.setPipOnHomeFromFullScreen(enabled)
    }

    suspend fun setStartInFullScreen(enabled: Boolean) {
        preferences.setStartInFullScreen(enabled)
    }

    suspend fun setQuickPause(enabled: Boolean) {
        preferences.setQuickPause(enabled)
    }

    suspend fun setStatsPeriodMode(mode: com.studytimer.app.domain.stats.StatsPeriodMode) {
        preferences.setStatsPeriodMode(mode)
    }

    suspend fun setKeepScreenOnWhileRunning(enabled: Boolean) {
        preferences.setKeepScreenOnWhileRunning(enabled)
    }

    suspend fun setClockFontStyle(style: com.studytimer.app.domain.model.ClockFontStyle) {
        preferences.setClockFontStyle(style)
    }

    suspend fun setClockBackgroundStyle(style: com.studytimer.app.domain.model.ClockBackgroundStyle) {
        preferences.setClockBackgroundStyle(style)
    }

    suspend fun saveClockBackground(context: Context, stagedFile: File, framing: ClockBackgroundFraming): Boolean =
        updateClockBackground(context, framing) { ClockBackgroundStorage.commitStagedPhoto(context, stagedFile) }

    suspend fun removeClockBackground(context: Context): Boolean =
        updateClockBackground(context, null) { ClockBackgroundStorage.clear(context) }

    private suspend fun updateClockBackground(
        context: Context,
        framing: ClockBackgroundFraming?,
        updateFile: suspend () -> Boolean,
    ): Boolean = mutex.withLock {
        withContext(NonCancellable + Dispatchers.IO) {
            val originalExists = ClockBackgroundStorage.exists(context)
            val original = ClockBackgroundStorage.backupCurrentPhoto(context)
            if (originalExists && original == null) return@withContext false
            try {
                if (!updateFile()) return@withContext false
                try {
                    preferences.setCustomClockBackground(framing)
                    true
                } catch (_: IOException) {
                    ClockBackgroundStorage.restorePhotoBackup(context, original)
                    false
                }
            } finally {
                ClockBackgroundStorage.deletePhotoBackup(original)
            }
        }
    }

    suspend fun currentStudyAudio() = preferences.currentAlertSettings().studyAudio

    suspend fun setStudyAudioTrack(id: String?, name: String?) = preferences.setStudyAudioTrack(id, name)

    suspend fun setStudyAudioEnabled(enabled: Boolean) = preferences.setStudyAudioEnabled(enabled)

    suspend fun setStudyAudioVolume(percent: Int) = preferences.setStudyAudioVolume(percent)

    suspend fun setBreakSound(forStart: Boolean, sound: BreakSound) =
        preferences.setBreakSound(forStart, sound)

    suspend fun setShowStudyStreak(show: Boolean) = preferences.setShowStudyStreak(show)

    suspend fun setAnimateClockBackground(animate: Boolean) = preferences.setAnimateClockBackground(animate)

    suspend fun setCompletionSound(sound: com.studytimer.app.domain.model.CompletionSound) {
        preferences.setCompletionSound(sound)
        notifier.ensureChannels(preferences.currentAlertSettings())
    }

    suspend fun setCompletionVibration(enabled: Boolean) {
        preferences.setCompletionVibration(enabled)
        notifier.ensureChannels(preferences.currentAlertSettings())
    }

    suspend fun currentAlertSettings(): AlertSettings = preferences.currentAlertSettings()

    /**
     * Pre-creates/verifies the new custom NotificationChannel from proposed settings BEFORE writing
     * DataStore, then commits DataStore (rolling back only the newly created channel if DataStore
     * throws), and deletes the previous obsolete custom channel ONLY after both succeed.
     */
    suspend fun commitCustomCompletionSound(
        fileName: String,
        displayName: String,
        revision: Long,
        previousRevision: Long,
    ) {
        val current = preferences.currentAlertSettings()
        val proposed = current.copy(
            completionSound = CompletionSound.CUSTOM,
            customSoundFileName = fileName,
            customSoundDisplayName = displayName,
            customSoundRevision = revision,
        )
        notifier.ensureChannels(proposed)
        try {
            preferences.setCustomCompletionSound(
                fileName = fileName,
                displayName = displayName,
                revision = revision,
                selectImmediately = true,
            )
        } catch (t: Throwable) {
            notifier.deleteObsoleteCustomChannels(revision)
            throw t
        }
        if (previousRevision > 0L && previousRevision != revision) {
            notifier.deleteObsoleteCustomChannels(previousRevision)
        }
    }

    suspend fun clearCustomCompletionSound(previousRevision: Long) {
        val current = preferences.currentAlertSettings()
        val fallback = current.copy(
            completionSound = if (current.completionSound == CompletionSound.CUSTOM) {
                CompletionSound.SYSTEM_DEFAULT
            } else {
                current.completionSound
            },
            customSoundFileName = null,
            customSoundDisplayName = null,
        )
        notifier.ensureChannels(fallback)
        preferences.clearCustomCompletionSound()
        if (previousRevision > 0L) {
            notifier.deleteObsoleteCustomChannels(previousRevision)
        }
    }

    /**
     * Reads subjects and saved sessions inside a single serialized Room transaction so the
     * exported JSON archive is point-in-time consistent.
     */
    suspend fun createExportSnapshot(
        appPackage: String,
        appVersionName: String,
    ): StudyDataExportSnapshot = mutex.withLock {
        val nowWallMs = clockProvider.sample().wallClockMs
        val (subjects, sessions) = database.withTransaction {
            val subs = database.subjectDao().getAll().map { it.toDomain() }
            val sess = database.studySessionDao().getAll().map { it.toDomain() }
            subs to sess
        }
        StudyDataExporter.exportToJson(
            subjects = subjects,
            sessions = sessions,
            exportedAtWallMs = nowWallMs,
            appPackage = appPackage,
            appVersionName = appVersionName,
        )
    }

    /**
     * Atomically erases study data (sessions, subjects, completion drafts, recent subject, and
     * active timer state) under [mutex] and a single Room transaction, cancelling any pending
     * completion alarm and bumping `generation` so a previously queued alarm broadcast can never
     * resurrect a draft or session. Preserves user appearance, alert, base timer, and preset prefs.
     */
    /**
     * Captures a point-in-time portable backup (`schemaVersion = 2`) including logical subjects,
     * saved sessions, study goals, split Pomodoro & Countdown presets, portable settings, and
     * bounded local custom media (clock photo & custom alert clip).
     * Omits runtime alarm schedules, OS permission grants, active running anchors, and unsaved drafts.
     */
    suspend fun createPortableBackupSnapshot(
        context: Context,
        appPackage: String,
        appVersionName: String,
    ): ZamanBackupExportResult = CustomSoundStorage.soundOpMutex.withLock {
        mutex.withLock {
            val appContext = context.applicationContext
            val nowWallMs = clockProvider.sample().wallClockMs
            val (subjects, sessions) = database.withTransaction {
                val subs = database.subjectDao().getAll().map { it.toDomain() }
                val sess = database.studySessionDao().getAll().map { it.toDomain() }
                subs to sess
            }
            val prefs = preferences.currentSnapshot()
            val goals = preferences.currentSubjectGoals()
            val appearance = preferences.appearanceSettingsFlow.first()
            val alerts = preferences.currentAlertSettings()
            val lastSubjectId = preferences.lastSelectedSubjectIdFlow.first()
            val dailyTargetMinutes = preferences.currentDailyStudyTargetMinutes()
            val statsPeriodMode = preferences.currentStatsPeriodMode()

            val media = withContext(Dispatchers.IO) {
                val photoBytes = if (appearance.hasCustomClockBackground) {
                    ClockBackgroundStorage.readSavedBytes(appContext)
                } else {
                    null
                }
                val soundAsset = if (alerts.hasCustomSound) {
                    val fName = alerts.customSoundFileName
                    val raw = CustomSoundStorage.readSoundBytes(appContext, fName)
                    val ext = fName?.substringAfterLast('.', "")?.lowercase().orEmpty()
                    if (raw != null && ext in ZamanBackupCodec.ALLOWED_SOUND_EXTENSIONS) {
                        PortableCustomSound(
                            displayName = alerts.customSoundDisplayName ?: "Custom Sound",
                            extension = ext,
                            bytes = raw,
                        )
                    } else {
                        null
                    }
                } else {
                    null
                }
                PortableBackupMedia(clockPhotoBytes = photoBytes, customSound = soundAsset)
            }

            ZamanBackupCodec.encode(
                payload = ZamanBackupPayload(
                    subjects = subjects,
                    sessions = sessions,
                    goals = goals,
                    preferences = prefs,
                    appearance = appearance,
                    alerts = alerts,
                    lastSelectedSubjectId = lastSubjectId,
                    dailyStudyTargetMinutes = dailyTargetMinutes,
                    statsPeriodMode = statsPeriodMode,
                    media = media,
                ),
                exportedAtWallMs = nowWallMs,
                appPackage = appPackage,
                appVersionName = appVersionName,
            )
        }
    }

    /**
     * Deterministic REPLACE restore of a pre-validated [ValidatedZamanBackup] coordinated by
     * [BackupRestoreExecutor]:
     * - Pre-commit staging validates embedded media and pre-creates custom channels before touching
     *   Room or DataStore; any failure cleans ONLY newly staged assets and preserves existing data.
     * - If DataStore fails after Room commits, runs a compensating Room + photo rollback; if
     *   compensation also fails on a device I/O fault, reports [BackupRestoreResult.PartialFailureRetryable]
     *   so the user can retry the same validated file without duplicates.
     * - Post-commit cleanup runs best-effort ONLY on superseded obsolete assets and NEVER deletes
     *   newly committed sound, channel, or photo assets referenced by saved preferences.
     */
    suspend fun restorePortableBackup(
        context: Context,
        backup: ValidatedZamanBackup,
    ): BackupRestoreResult = CustomSoundStorage.soundOpMutex.withLock {
        mutex.withLock {
            val appContext = context.applicationContext
            val previousAlerts = preferences.currentAlertSettings()
            val previousSoundFile = previousAlerts.customSoundFileName
            val previousSoundRevision = previousAlerts.customSoundRevision

            var snapshotActiveTimer: ActiveTimerStateEntity? = null
            var snapshotSubjects: List<SubjectEntity> = emptyList()
            var snapshotSessions: List<StudySessionEntity> = emptyList()
            var snapshotDrafts: List<CompletionDraftEntity> = emptyList()
            var previousPhotoBackup: File? = null

            var stagedPhoto: File? = null
            var stagedSound: CustomSoundImportResult.Success? = null
            var preCreatedSoundRevision: Long? = null
            var photoCommitted = false

            val targetPolicy = if (backup.settings != null) {
                com.studytimer.app.domain.model.TimerPreferencesSnapshot(
                    baseConfig = backup.settings.baseConfig,
                    pomodoroPresets = backup.settings.pomodoroPresets,
                    activePomodoroPresetId = backup.settings.activePomodoroPresetId,
                    countdownPresets = backup.settings.countdownPresets,
                    activeCountdownPresetId = backup.settings.activeCountdownPresetId,
                    globalAutoStartBreak = backup.settings.globalAutoStartBreak,
                    globalAutoStartNextFocus = backup.settings.globalAutoStartNextFocus,
                ).savedPolicy
            } else {
                preferences.currentSnapshot().savedPolicy
            }

            val restoredLastSubjectId = if (backup.settings != null) {
                backup.settings.lastSelectedSubjectId
            } else {
                val prevLast = preferences.lastSelectedSubjectIdFlow.first()
                prevLast?.takeIf { id -> backup.subjects.any { it.id == id } }
            }

            val steps = object : BackupRestoreSteps {
                override suspend fun snapshotCurrentState() {
                    database.withTransaction {
                        snapshotActiveTimer = database.activeTimerDao().get()
                        snapshotSubjects = database.subjectDao().getAll()
                        snapshotSessions = database.studySessionDao().getAll()
                        snapshotDrafts = database.completionDraftDao().observeAll().first()
                    }
                    if (backup.settings != null) {
                        previousPhotoBackup = withContext(Dispatchers.IO) {
                            ClockBackgroundStorage.backupCurrentPhoto(appContext)
                        }
                    }
                }

                override suspend fun stageAndVerifyMedia() {
                    if (backup.settings == null) return
                    val photoBytes = backup.media.clockPhotoBytes
                    if (photoBytes != null) {
                        stagedPhoto = ClockBackgroundStorage.stageFromBytes(appContext, photoBytes)
                            ?: throw IllegalArgumentException("Backup clock photo is corrupted or unsupported.")
                    }
                    val soundAsset = backup.media.customSound
                    if (soundAsset != null) {
                        val nextRev = previousSoundRevision + 1L
                        when (
                            val res = CustomSoundStorage.stageImportFromBytes(
                                context = appContext,
                                displayName = soundAsset.displayName,
                                extension = soundAsset.extension,
                                bytes = soundAsset.bytes,
                                nextRevision = nextRev,
                            )
                        ) {
                            is CustomSoundImportResult.Success -> {
                                stagedSound = res
                                val proposedAlerts = AlertSettings(
                                    completionSound = backup.settings.alerts.completionSound,
                                    vibrationEnabled = backup.settings.alerts.vibrationEnabled,
                                    customSoundFileName = res.fileName,
                                    customSoundDisplayName = res.displayName,
                                    customSoundRevision = res.revision,
                                )
                                notifier.ensureChannels(proposedAlerts)
                                preCreatedSoundRevision = res.revision
                            }
                            is CustomSoundImportResult.Error -> {
                                throw IllegalArgumentException("Backup custom sound is invalid: ${res.message}")
                            }
                        }
                    }
                }

                override suspend fun commitRoom() {
                    database.withTransaction {
                        val current = database.activeTimerDao().get()?.toDomain()
                            ?: ActiveTimerState.initial(policy = targetPolicy)
                        val resetState = ActiveTimerState.initial(mode = current.mode, policy = targetPolicy).copy(
                            generation = current.generation + 1L,
                        )
                        database.activeTimerDao().upsert(ActiveTimerStateEntity.fromDomain(resetState))
                        database.completionDraftDao().deleteAll()
                        database.studySessionDao().deleteAll()
                        database.subjectDao().deleteAll()

                        backup.subjects.forEach { subject ->
                            database.subjectDao().insert(SubjectEntity.fromDomain(subject))
                        }
                        backup.sessions.forEach { session ->
                            database.studySessionDao().insertIgnore(StudySessionEntity.fromDomain(session))
                        }
                    }
                    alarmScheduler.cancel()
                    notifier.clearOngoingTimerNotification()
                }

                override suspend fun swapStagedPhoto() {
                    if (backup.settings == null) return
                    photoCommitted = withContext(Dispatchers.IO) {
                        val photo = stagedPhoto
                        if (photo != null) {
                            val ok = ClockBackgroundStorage.commitStagedPhoto(appContext, photo)
                            stagedPhoto = null
                            ok
                        } else {
                            ClockBackgroundStorage.clear(appContext)
                            false
                        }
                    }
                }

                override suspend fun commitDataStore() {
                    preferences.restorePortableBackupSettings(
                        goals = backup.goals,
                        settings = backup.settings,
                        lastSelectedSubjectId = restoredLastSubjectId,
                        restoredClockPhotoAvailable = if (backup.settings != null) photoCommitted else null,
                        restoredCustomSoundFileName = stagedSound?.fileName,
                        restoredCustomSoundDisplayName = stagedSound?.displayName,
                        restoredCustomSoundRevision = stagedSound?.revision,
                    )
                }

                override suspend fun compensateRoomAndPhoto() {
                    database.withTransaction {
                        database.completionDraftDao().deleteAll()
                        database.studySessionDao().deleteAll()
                        database.subjectDao().deleteAll()
                        snapshotSubjects.forEach { database.subjectDao().insert(it) }
                        snapshotSessions.forEach { database.studySessionDao().insertIgnore(it) }
                        snapshotDrafts.forEach { database.completionDraftDao().insertIgnore(it) }
                        snapshotActiveTimer?.let { database.activeTimerDao().upsert(it) }
                    }
                    if (backup.settings != null) {
                        withContext(Dispatchers.IO) {
                            ClockBackgroundStorage.restorePhotoBackup(appContext, previousPhotoBackup)
                        }
                    }
                }

                override suspend fun cleanupNewlyStagedAssets() {
                    ClockBackgroundStorage.discardStagedPhoto(stagedPhoto)
                    stagedPhoto = null
                    stagedSound?.let { s ->
                        withContext(Dispatchers.IO) {
                            CustomSoundStorage.deleteSoundFile(appContext, s.fileName)
                        }
                        stagedSound = null
                    }
                    preCreatedSoundRevision?.let { rev ->
                        runCatching { notifier.deleteObsoleteCustomChannels(rev) }
                        preCreatedSoundRevision = null
                    }
                }

                override suspend fun cleanupPreviousPhotoBackup() {
                    withContext(Dispatchers.IO) {
                        ClockBackgroundStorage.deletePhotoBackup(previousPhotoBackup)
                    }
                    previousPhotoBackup = null
                }

                override suspend fun cleanupObsoletePreviousAssetsAndSyncChannels() {
                    // Only after both stores commit, including legacy backups without settings.
                    focusDoNotDisturb.reset()
                    if (backup.settings == null) return
                    val finalAlerts = preferences.currentAlertSettings()
                    notifier.ensureChannels(finalAlerts)
                    if (!previousSoundFile.isNullOrBlank() && previousSoundFile != stagedSound?.fileName) {
                        withContext(Dispatchers.IO) {
                            CustomSoundStorage.deleteSoundFile(appContext, previousSoundFile)
                        }
                    }
                    if (previousSoundRevision > 0L && previousSoundRevision != stagedSound?.revision) {
                        notifier.deleteObsoleteCustomChannels(previousSoundRevision)
                    }
                }
            }

            when (val outcome = BackupRestoreExecutor.execute(steps)) {
                BackupRestoreOutcome.Success -> BackupRestoreResult.Success(
                    BackupRestoreSummary(
                        schemaVersion = backup.schemaVersion,
                        subjectsRestored = backup.subjects.size,
                        sessionsRestored = backup.sessions.size,
                        goalsRestored = backup.goals.size,
                        settingsRestored = backup.settings != null,
                        clockPhotoRestored = photoCommitted,
                        customSoundRestored = stagedSound != null,
                    )
                )
                is BackupRestoreOutcome.FailedPreserved -> BackupRestoreResult.FailedPreserved(outcome.message)
                is BackupRestoreOutcome.PartialFailureRetryable -> BackupRestoreResult.PartialFailureRetryable(outcome.message)
            }
        }
    }

    /**
     * Atomically erases study data (sessions, subjects, completion drafts, recent subject, and
     * active timer state) under [mutex] and a single Room transaction, cancelling any pending
     * completion alarm and bumping `generation` so a previously queued alarm broadcast can never
     * resurrect a draft or session. Preserves user appearance, alert, base timer, and preset prefs.
     */
    suspend fun eraseAllStudyData(): BulkEraseResult = mutex.withLock {
        val policy = preferences.currentSnapshot().savedPolicy
        val result = database.withTransaction {
            val current = database.activeTimerDao().get()?.toDomain()
                ?: ActiveTimerState.initial(policy = policy)
            val resetState = ActiveTimerState.initial(mode = current.mode, policy = policy).copy(
                generation = current.generation + 1L,
            )
            database.activeTimerDao().upsert(ActiveTimerStateEntity.fromDomain(resetState))
            val draftsDeleted = database.completionDraftDao().deleteAll()
            val sessionsDeleted = database.studySessionDao().deleteAll()
            val subjectsDeleted = database.subjectDao().deleteAll()
            BulkEraseResult(
                sessionsDeleted = sessionsDeleted,
                subjectsDeleted = subjectsDeleted,
                draftsDeleted = draftsDeleted,
            )
        }
        focusDoNotDisturb.reset()
        alarmScheduler.cancel()
        notifier.clearOngoingTimerNotification()
        preferences.setLastSelectedSubjectId(null)
        preferences.setOneSessionOverride(null)
        preferences.clearSubjectGoals()
        result
    }

    /**
     * Propagates the effective policy to Room ONLY when the active timer is IDLE.
     * Running and paused segments are strictly untouched.
     */
    private suspend fun syncIdlePolicy() = mutex.withLock {
        val snapshot = preferences.currentSnapshot()
        database.withTransaction {
            val current = database.activeTimerDao().get()?.toDomain()
                ?: ActiveTimerState.initial(policy = snapshot.savedPolicy)
            val updatedPolicy = snapshot.effectivePolicyFor(current.mode)
            val result = engine.reduce(
                state = current,
                command = TimerCommand.ApplyPolicyToIdle(updatedPolicy),
                sample = clockProvider.sample(),
                policy = updatedPolicy,
            )
            database.activeTimerDao().upsert(ActiveTimerStateEntity.fromDomain(result.state))
        }
    }

    suspend fun reconcile() {
        refreshExactAlarmStatus()
        execute(TimerCommand.Reconcile)
    }

    suspend fun reevaluateAlarmScheduling() {
        refreshExactAlarmStatus()
        execute(TimerCommand.Reconcile)
    }

    suspend fun handleAlarm(segmentId: String, generation: Long) {
        refreshExactAlarmStatus()
        execute(TimerCommand.AlarmFired(segmentId = segmentId, generation = generation))
    }

    /**
     * Atomically consumes a [CompletionDraft] and inserts a [StudySession] with the same
     * stable [completionId]. Duplicate calls are harmless no-ops.
     */
    suspend fun saveDraft(
        completionId: String,
        subjectId: String? = null,
        topic: String? = null,
        notes: String? = null,
    ): Boolean = mutex.withLock {
        val candidateSubjectId = subjectId?.takeIf { it.isNotBlank() }
        var savedSubjectId: String? = null
        val saved = database.withTransaction {
            val draftEntity = database.completionDraftDao().getById(completionId)
                ?: return@withTransaction false
            val draft = draftEntity.toDomain()
            val verifiedSubjectId = if (candidateSubjectId != null && database.subjectDao().getById(candidateSubjectId) != null) {
                candidateSubjectId
            } else {
                null
            }
            savedSubjectId = verifiedSubjectId
            val session = StudySession(
                id = draft.completionId,
                mode = draft.mode,
                completionStatus = draft.completionStatus,
                startedAtWallMs = draft.startedAtWallMs,
                endedAtWallMs = draft.endedAtWallMs,
                plannedDurationMs = draft.plannedDurationMs,
                durationMs = draft.actualDurationMs,
                breakDurationMs = draft.breakDurationMs,
                subjectId = verifiedSubjectId,
                topic = topic?.trim()?.takeIf { it.isNotEmpty() },
                notes = notes?.trim()?.takeIf { it.isNotEmpty() },
                isManualEntry = false,
            )
            database.studySessionDao().insertIgnore(StudySessionEntity.fromDomain(session))
            database.completionDraftDao().deleteById(completionId)
            true
        }
        if (saved) {
            preferences.setLastSelectedSubjectId(savedSubjectId)
        }
        saved
    }

    suspend fun discardDraft(completionId: String): Boolean = mutex.withLock {
        database.withTransaction {
            database.completionDraftDao().deleteById(completionId) > 0
        }
    }

    private suspend fun execute(command: TimerCommand): String? = mutex.withLock {
        val snapshot = preferences.currentSnapshot()
        val sample = clockProvider.sample()
        var nextOverrideToPersist: OneSessionOverride? = snapshot.oneSessionOverride
        var overrideChanged = false
        var createdDraftId: String? = null
        var committedState: ActiveTimerState? = null
        var breakStarted = false

        val effects = database.withTransaction {
            val current = database.activeTimerDao().get()?.toDomain()
                ?: ActiveTimerState.initial(policy = snapshot.savedPolicy)
            val result = engine.reduceWithSessionOverride(
                state = current,
                command = command,
                sample = sample,
                savedPolicy = snapshot.savedPolicy,
                currentOverride = snapshot.oneSessionOverride,
            )
            database.activeTimerDao().upsert(ActiveTimerStateEntity.fromDomain(result.state))
            committedState = result.state
            breakStarted = didStartBreak(current, result.state)
            var anyDraftInserted = false
            result.effects.forEach { effect ->
                // The preceding study period can be saved while its break is running.
                if (effect is EngineEffect.RecordBreak) {
                    val updated = database.completionDraftDao().addBreakTime(effect.completionId, effect.durationMs)
                    if (updated == 0) database.studySessionDao().addBreakTime(effect.completionId, effect.durationMs)
                }
                if (effect is EngineEffect.PersistDraft) {
                    val insertedRowId = database.completionDraftDao().insertIgnore(
                        CompletionDraftEntity.fromDomain(effect.draft)
                    )
                    if (insertedRowId != -1L) {
                        anyDraftInserted = true
                    }
                }
            }
            createdDraftId = resolveExplicitSaveDraftId(
                previousState = current,
                effects = result.effects,
                wasDraftInserted = anyDraftInserted,
            )
            if (result.nextOverride != snapshot.oneSessionOverride) {
                nextOverrideToPersist = result.nextOverride
                overrideChanged = true
            }
            result.effects
        }

        if (overrideChanged) {
            preferences.setOneSessionOverride(nextOverrideToPersist)
        }

        // Release Zaman's focus rule before posting transition alerts.
        committedState?.let(focusDoNotDisturb::sync)

        // Execute OS side effects after the Room transaction has committed cleanly.
        effects.forEach { effect ->
            when (effect) {
                is EngineEffect.ScheduleAlarm -> {
                    val precision = alarmScheduler.schedule(
                        triggerAtElapsedMs = effect.triggerAtElapsedMs,
                        segmentId = effect.segmentId,
                        generation = effect.generation,
                    )
                    _lastAlarmPrecision.value = precision
                    _exactAlarmGranted.value = alarmScheduler.canScheduleExactAlarms()
                }

                EngineEffect.CancelAlarm -> {
                    alarmScheduler.cancel()
                }

                is EngineEffect.ShowCompletionNotification -> {
                    val alertSettings = preferences.currentAlertSettings()
                    val cue = when {
                        effect.completedPhase.isBreak() -> alertSettings.breakEndSound
                        breakStarted && alertSettings.breakStartSound != BreakSound.SILENT -> alertSettings.breakStartSound
                        else -> BreakSound.DEFAULT
                    }
                    notifier.showCompletionNotification(
                        completedPhase = effect.completedPhase,
                        nextPhase = effect.nextPhase,
                        completionId = effect.completionId,
                        alertSettings = alertSettings.copy(completionSound = cue.completionSound(alertSettings.completionSound)),
                    )
                }

                is EngineEffect.PersistDraft, is EngineEffect.RecordBreak -> Unit // Already committed in Room.
            }
        }
        if (breakStarted && effects.none { it is EngineEffect.ShowCompletionNotification }) {
            val alerts = preferences.currentAlertSettings()
            if (alerts.breakStartSound != BreakSound.SILENT) {
                committedState?.let { state ->
                    notifier.showBreakStarted(
                        state.phase, "break-start-${state.segmentId}",
                        alerts.copy(completionSound = alerts.breakStartSound.completionSound(alerts.completionSound)),
                    )
                }
            }
        }
        committedState?.let { finalState ->
            notifier.syncOngoingTimerNotification(state = finalState, sample = sample)
        }
        createdDraftId
    }
}
