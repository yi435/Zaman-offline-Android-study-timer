package com.studytimer.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.studytimer.app.domain.model.AccentPalette
import com.studytimer.app.domain.export.PortableBackupSettings
import com.studytimer.app.domain.goals.GoalDurationUnit
import com.studytimer.app.domain.goals.SubjectStudyGoal
import com.studytimer.app.domain.goals.SubjectStudyGoalCodec
import com.studytimer.app.domain.stats.StatsPeriodMode
import com.studytimer.app.domain.model.AlertSettings
import com.studytimer.app.domain.model.BreakSound
import com.studytimer.app.domain.model.StudyAudioSettings
import com.studytimer.app.domain.model.CompletionSound
import com.studytimer.app.domain.model.AppearanceSettings
import com.studytimer.app.domain.model.ClockBackgroundFraming
import com.studytimer.app.domain.model.ClockBackgroundStyle
import com.studytimer.app.domain.model.ClockFontStyle
import com.studytimer.app.domain.model.ThemeMode
import com.studytimer.app.domain.model.TimerConfig
import com.studytimer.app.domain.model.TimerPolicy
import com.studytimer.app.domain.model.TimerPreferencesSnapshot
import com.studytimer.app.domain.model.CountdownPreset
import com.studytimer.app.domain.model.PomodoroPreset
import com.studytimer.app.domain.model.PomodoroTiming
import com.studytimer.app.domain.model.TimerMode
import com.studytimer.app.domain.model.TimerPreset
import com.studytimer.app.domain.validation.CountdownPresetCodec
import com.studytimer.app.domain.validation.PomodoroPresetCodec
import com.studytimer.app.domain.validation.PresetSplitResolver
import com.studytimer.app.domain.model.OneSessionOverride
import com.studytimer.app.domain.validation.OneSessionOverrideCodec
import com.studytimer.app.domain.validation.TimerPresetCodec
import com.studytimer.app.domain.validation.TimerPresetValidator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.studyTimerDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "study_timer_prefs"
)

class UserPreferencesRepository(
    context: Context,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    private val dataStore = context.applicationContext.studyTimerDataStore

    val preferencesSnapshotFlow: Flow<TimerPreferencesSnapshot> = dataStore.data.map { prefs ->
        val baseConfig = TimerConfig(
            focusMinutes = (prefs[KEY_FOCUS_MINUTES] ?: 25).coerceIn(
                TimerPresetValidator.MIN_FOCUS_MINUTES,
                TimerPresetValidator.MAX_FOCUS_MINUTES,
            ),
            shortBreakMinutes = (prefs[KEY_SHORT_BREAK_MINUTES] ?: 5).coerceIn(
                TimerPresetValidator.MIN_SHORT_BREAK_MINUTES,
                TimerPresetValidator.MAX_SHORT_BREAK_MINUTES,
            ),
            longBreakMinutes = (prefs[KEY_LONG_BREAK_MINUTES] ?: 15).coerceIn(
                TimerPresetValidator.MIN_LONG_BREAK_MINUTES,
                TimerPresetValidator.MAX_LONG_BREAK_MINUTES,
            ),
            longBreakInterval = (prefs[KEY_LONG_BREAK_INTERVAL] ?: 4).coerceIn(
                TimerPresetValidator.MIN_LONG_BREAK_INTERVAL,
                TimerPresetValidator.MAX_LONG_BREAK_INTERVAL,
            ),
            customCountdownMinutes = (prefs[KEY_CUSTOM_COUNTDOWN_MINUTES] ?: 30).coerceIn(
                TimerPresetValidator.MIN_COUNTDOWN_MINUTES,
                TimerPresetValidator.MAX_COUNTDOWN_MINUTES,
            ),
            autoStartBreak = prefs[KEY_AUTO_START_BREAK] ?: TimerConfig.CLASSIC_DEFAULT.autoStartBreak,
            autoStartNextFocus = prefs[KEY_AUTO_START_NEXT_FOCUS] ?: false,
        )
        val oneSessionOverride = OneSessionOverrideCodec.decode(prefs[KEY_ONE_SESSION_OVERRIDE])
        PresetSplitResolver.resolve(
            baseConfig = baseConfig,
            splitMigrated = prefs[KEY_PRESETS_SPLIT_MIGRATED] ?: false,
            rawPomodoroPresets = prefs[KEY_POMODORO_PRESETS],
            rawActivePomodoroId = prefs[KEY_ACTIVE_POMODORO_PRESET_ID],
            rawCountdownPresets = prefs[KEY_COUNTDOWN_PRESETS],
            rawActiveCountdownId = prefs[KEY_ACTIVE_COUNTDOWN_PRESET_ID],
            rawLegacyPresets = prefs[KEY_SAVED_PRESETS],
            rawLegacyActiveId = prefs[KEY_ACTIVE_PRESET_ID],
            oneSessionOverride = oneSessionOverride,
            globalAutoStartBreak = prefs[KEY_GLOBAL_AUTO_START_BREAK],
            globalAutoStartNextFocus = prefs[KEY_GLOBAL_AUTO_START_NEXT_FOCUS],
        )
    }

    val timerPolicyFlow: Flow<TimerPolicy> = preferencesSnapshotFlow.map { it.effectivePolicy }

    val lastSelectedSubjectIdFlow: Flow<String?> = dataStore.data.map { prefs ->
        prefs[KEY_LAST_SELECTED_SUBJECT_ID]?.takeIf { it.isNotBlank() }
    }

    val appearanceSettingsFlow: Flow<AppearanceSettings> = dataStore.data.map { prefs ->
        AppearanceSettings(
            themeMode = ThemeMode.fromStored(prefs[KEY_THEME_MODE]),
            accentPalette = AccentPalette.fromStored(prefs[KEY_ACCENT_PALETTE]),
            keepScreenOnWhileRunning = prefs[KEY_KEEP_SCREEN_ON] ?: false,
            clockFontStyle = ClockFontStyle.fromStored(prefs[KEY_CLOCK_FONT_STYLE]),
            clockBackgroundStyle = ClockBackgroundStyle.fromStored(prefs[KEY_CLOCK_BACKGROUND_STYLE]),
            hasCustomClockBackground = prefs[KEY_HAS_CUSTOM_CLOCK_BACKGROUND] ?: false,
            customClockBackgroundRevision = prefs[KEY_CLOCK_BACKGROUND_REVISION] ?: 0L,
            clockBackgroundFraming = ClockBackgroundFraming.decode(prefs[KEY_CLOCK_BACKGROUND_FRAMING]),
            pipOnHomeFromFullScreenEnabled = prefs[KEY_PIP_ON_HOME_FROM_FULLSCREEN] ?: true,
            startInFullScreenEnabled = prefs[KEY_START_IN_FULLSCREEN] ?: false,
            quickPauseEnabled = prefs[KEY_QUICK_PAUSE] ?: true,
            showStudyStreak = prefs[KEY_SHOW_STREAK] ?: true,
            animateClockBackground = prefs[KEY_ANIMATE_CLOCK_BACKGROUND] ?: true,
        )
    }

    val subjectGoalsFlow: Flow<List<SubjectStudyGoal>> = dataStore.data.map { prefs ->
        SubjectStudyGoalCodec.decode(prefs[KEY_SUBJECT_GOALS])
    }

    val dailyStudyTargetMinutesFlow: Flow<Int?> = dataStore.data.map { prefs ->
        prefs[KEY_DAILY_STUDY_TARGET_MINUTES]?.takeIf { it > 0 }
    }

    val statsPeriodModeFlow: Flow<StatsPeriodMode> = dataStore.data.map { prefs ->
        StatsPeriodMode.fromStored(prefs[KEY_STATS_PERIOD_MODE])
    }

    val alertSettingsFlow: Flow<AlertSettings> = dataStore.data.map { prefs ->
        AlertSettings(
            completionSound = CompletionSound.fromStored(prefs[KEY_COMPLETION_SOUND]),
            vibrationEnabled = prefs[KEY_COMPLETION_VIBRATION] ?: true,
            customSoundFileName = prefs[KEY_CUSTOM_SOUND_FILE_NAME]?.takeIf { it.isNotBlank() },
            customSoundDisplayName = prefs[KEY_CUSTOM_SOUND_DISPLAY_NAME]?.takeIf { it.isNotBlank() },
            customSoundRevision = prefs[KEY_CUSTOM_SOUND_REVISION] ?: 0L,
            breakStartSound = BreakSound.fromStored(prefs[KEY_BREAK_START_SOUND], BreakSound.SILENT),
            breakEndSound = BreakSound.fromStored(prefs[KEY_BREAK_END_SOUND], BreakSound.DEFAULT),
            studyAudio = StudyAudioSettings(
                trackId = prefs[KEY_STUDY_AUDIO_ID],
                trackName = prefs[KEY_STUDY_AUDIO_NAME],
                enabled = prefs[KEY_STUDY_AUDIO_ENABLED] ?: false,
                volumePercent = (prefs[KEY_STUDY_AUDIO_VOLUME] ?: 30).coerceIn(0, 100),
            ),
        )
    }

    suspend fun currentSnapshot(): TimerPreferencesSnapshot = preferencesSnapshotFlow.first()

    suspend fun currentPolicy(): TimerPolicy = timerPolicyFlow.first()

    suspend fun currentAlertSettings(): AlertSettings = alertSettingsFlow.first()

    suspend fun currentLastSelectedSubjectId(): String? = lastSelectedSubjectIdFlow.first()

    /**
     * Materializes legacy mixed v1 presets (`saved_presets_json` / `active_preset_id`) into the
     * separate Pomodoro and Countdown DataStore keys once before any write, preserving both halves
     * and the old active selection in both modes until each mode is changed individually.
     */
    private fun ensureSplitMaterialized(prefs: MutablePreferences) {
        if (prefs[KEY_PRESETS_SPLIT_MIGRATED] == true) return
        val split = PresetSplitResolver.materializeFromLegacy(
            rawLegacyPresets = prefs[KEY_SAVED_PRESETS],
            rawLegacyActiveId = prefs[KEY_ACTIVE_PRESET_ID],
        )
        if (split.pomodoroPresets.isNotEmpty()) {
            prefs[KEY_POMODORO_PRESETS] = PomodoroPresetCodec.encode(split.pomodoroPresets)
        }
        if (split.activePomodoroPresetId != null) {
            prefs[KEY_ACTIVE_POMODORO_PRESET_ID] = split.activePomodoroPresetId
        }
        if (split.countdownPresets.isNotEmpty()) {
            prefs[KEY_COUNTDOWN_PRESETS] = CountdownPresetCodec.encode(split.countdownPresets)
        }
        if (split.activeCountdownPresetId != null) {
            prefs[KEY_ACTIVE_COUNTDOWN_PRESET_ID] = split.activeCountdownPresetId
        }
        prefs[KEY_PRESETS_SPLIT_MIGRATED] = true
    }

    suspend fun updateBasePomodoroTiming(timing: PomodoroTiming) {
        dataStore.edit { prefs ->
            prefs[KEY_FOCUS_MINUTES] = timing.focusMinutes
            prefs[KEY_SHORT_BREAK_MINUTES] = timing.shortBreakMinutes
            prefs[KEY_LONG_BREAK_MINUTES] = timing.longBreakMinutes
            prefs[KEY_LONG_BREAK_INTERVAL] = timing.longBreakInterval
        }
    }

    suspend fun resetBasePomodoroToClassic() {
        updateBasePomodoroTiming(PomodoroTiming.CLASSIC_DEFAULT)
    }

    suspend fun updateBaseCountdownMinutes(minutes: Int) {
        val clamped = minutes.coerceIn(
            TimerPresetValidator.MIN_COUNTDOWN_MINUTES,
            TimerPresetValidator.MAX_COUNTDOWN_MINUTES,
        )
        dataStore.edit { prefs ->
            prefs[KEY_CUSTOM_COUNTDOWN_MINUTES] = clamped
        }
    }

    suspend fun resetBaseCountdownToClassic() {
        updateBaseCountdownMinutes(TimerConfig.CLASSIC_DEFAULT.customCountdownMinutes)
    }

    suspend fun updateGlobalAutoTransitions(
        autoStartBreak: Boolean,
        autoStartNextFocus: Boolean,
    ) {
        dataStore.edit { prefs ->
            prefs[KEY_GLOBAL_AUTO_START_BREAK] = autoStartBreak
            prefs[KEY_GLOBAL_AUTO_START_NEXT_FOCUS] = autoStartNextFocus
            prefs[KEY_AUTO_START_BREAK] = autoStartBreak
            prefs[KEY_AUTO_START_NEXT_FOCUS] = autoStartNextFocus
        }
    }

    suspend fun updateBaseAutoTransitions(
        autoStartBreak: Boolean,
        autoStartNextFocus: Boolean,
    ) = updateGlobalAutoTransitions(
        autoStartBreak = autoStartBreak,
        autoStartNextFocus = autoStartNextFocus,
    )

    suspend fun selectPomodoroPreset(presetId: String?) {
        dataStore.edit { prefs ->
            ensureSplitMaterialized(prefs)
            if (presetId.isNullOrBlank()) {
                prefs.remove(KEY_ACTIVE_POMODORO_PRESET_ID)
            } else {
                val presets = PomodoroPresetCodec.decode(prefs[KEY_POMODORO_PRESETS])
                if (presets.any { it.id == presetId }) {
                    prefs[KEY_ACTIVE_POMODORO_PRESET_ID] = presetId
                } else {
                    prefs.remove(KEY_ACTIVE_POMODORO_PRESET_ID)
                }
            }
        }
    }

    suspend fun createPomodoroPreset(
        name: String,
        timing: PomodoroTiming,
        activateImmediately: Boolean = true,
    ): PomodoroPreset {
        val created = PomodoroPreset(
            id = idGenerator(),
            name = name,
            timing = timing,
        )
        dataStore.edit { prefs ->
            ensureSplitMaterialized(prefs)
            val current = PomodoroPresetCodec.decode(prefs[KEY_POMODORO_PRESETS])
            prefs[KEY_POMODORO_PRESETS] = PomodoroPresetCodec.encode(current + created)
            if (activateImmediately) {
                prefs[KEY_ACTIVE_POMODORO_PRESET_ID] = created.id
            }
        }
        return created
    }

    suspend fun updatePomodoroPreset(
        presetId: String,
        name: String,
        timing: PomodoroTiming,
    ): Boolean {
        var found = false
        dataStore.edit { prefs ->
            ensureSplitMaterialized(prefs)
            val current = PomodoroPresetCodec.decode(prefs[KEY_POMODORO_PRESETS])
            val updated = current.map { existing ->
                if (existing.id == presetId) {
                    found = true
                    existing.copy(name = name, timing = timing)
                } else {
                    existing
                }
            }
            if (found) {
                prefs[KEY_POMODORO_PRESETS] = PomodoroPresetCodec.encode(updated)
            }
        }
        return found
    }

    suspend fun deletePomodoroPreset(presetId: String): Boolean {
        var removed = false
        dataStore.edit { prefs ->
            ensureSplitMaterialized(prefs)
            val current = PomodoroPresetCodec.decode(prefs[KEY_POMODORO_PRESETS])
            val remaining = current.filterNot { it.id == presetId }
            removed = remaining.size != current.size
            if (removed) {
                if (remaining.isEmpty()) {
                    prefs.remove(KEY_POMODORO_PRESETS)
                } else {
                    prefs[KEY_POMODORO_PRESETS] = PomodoroPresetCodec.encode(remaining)
                }
                if (prefs[KEY_ACTIVE_POMODORO_PRESET_ID] == presetId) {
                    prefs.remove(KEY_ACTIVE_POMODORO_PRESET_ID)
                }
            }
        }
        return removed
    }

    suspend fun selectCountdownPreset(presetId: String?) {
        dataStore.edit { prefs ->
            ensureSplitMaterialized(prefs)
            if (presetId.isNullOrBlank()) {
                prefs.remove(KEY_ACTIVE_COUNTDOWN_PRESET_ID)
            } else {
                val presets = CountdownPresetCodec.decode(prefs[KEY_COUNTDOWN_PRESETS])
                if (presets.any { it.id == presetId }) {
                    prefs[KEY_ACTIVE_COUNTDOWN_PRESET_ID] = presetId
                } else {
                    prefs.remove(KEY_ACTIVE_COUNTDOWN_PRESET_ID)
                }
            }
        }
    }

    suspend fun createCountdownPreset(
        name: String,
        minutes: Int,
        activateImmediately: Boolean = true,
    ): CountdownPreset {
        val clamped = minutes.coerceIn(
            TimerPresetValidator.MIN_COUNTDOWN_MINUTES,
            TimerPresetValidator.MAX_COUNTDOWN_MINUTES,
        )
        val created = CountdownPreset(
            id = idGenerator(),
            name = name,
            minutes = clamped,
        )
        dataStore.edit { prefs ->
            ensureSplitMaterialized(prefs)
            val current = CountdownPresetCodec.decode(prefs[KEY_COUNTDOWN_PRESETS])
            prefs[KEY_COUNTDOWN_PRESETS] = CountdownPresetCodec.encode(current + created)
            if (activateImmediately) {
                prefs[KEY_ACTIVE_COUNTDOWN_PRESET_ID] = created.id
            }
        }
        return created
    }

    suspend fun updateCountdownPreset(
        presetId: String,
        name: String,
        minutes: Int,
    ): Boolean {
        val clamped = minutes.coerceIn(
            TimerPresetValidator.MIN_COUNTDOWN_MINUTES,
            TimerPresetValidator.MAX_COUNTDOWN_MINUTES,
        )
        var found = false
        dataStore.edit { prefs ->
            ensureSplitMaterialized(prefs)
            val current = CountdownPresetCodec.decode(prefs[KEY_COUNTDOWN_PRESETS])
            val updated = current.map { existing ->
                if (existing.id == presetId) {
                    found = true
                    existing.copy(name = name, minutes = clamped)
                } else {
                    existing
                }
            }
            if (found) {
                prefs[KEY_COUNTDOWN_PRESETS] = CountdownPresetCodec.encode(updated)
            }
        }
        return found
    }

    suspend fun deleteCountdownPreset(presetId: String): Boolean {
        var removed = false
        dataStore.edit { prefs ->
            ensureSplitMaterialized(prefs)
            val current = CountdownPresetCodec.decode(prefs[KEY_COUNTDOWN_PRESETS])
            val remaining = current.filterNot { it.id == presetId }
            removed = remaining.size != current.size
            if (removed) {
                if (remaining.isEmpty()) {
                    prefs.remove(KEY_COUNTDOWN_PRESETS)
                } else {
                    prefs[KEY_COUNTDOWN_PRESETS] = CountdownPresetCodec.encode(remaining)
                }
                if (prefs[KEY_ACTIVE_COUNTDOWN_PRESET_ID] == presetId) {
                    prefs.remove(KEY_ACTIVE_COUNTDOWN_PRESET_ID)
                }
            }
        }
        return removed
    }

    suspend fun clearOneSessionOverrideForMode(mode: TimerMode) {
        dataStore.edit { prefs ->
            val current = OneSessionOverrideCodec.decode(prefs[KEY_ONE_SESSION_OVERRIDE])
            if (current?.mode == mode) {
                prefs.remove(KEY_ONE_SESSION_OVERRIDE)
            }
        }
    }

    suspend fun setOneSessionOverride(override: OneSessionOverride?) {
        dataStore.edit { prefs ->
            if (override == null) {
                prefs.remove(KEY_ONE_SESSION_OVERRIDE)
            } else {
                prefs[KEY_ONE_SESSION_OVERRIDE] = OneSessionOverrideCodec.encode(override)
            }
        }
    }

    suspend fun setLastSelectedSubjectId(subjectId: String?) {
        dataStore.edit { prefs ->
            val cleaned = subjectId?.takeIf { it.isNotBlank() }
            if (cleaned == null) {
                prefs.remove(KEY_LAST_SELECTED_SUBJECT_ID)
            } else {
                prefs[KEY_LAST_SELECTED_SUBJECT_ID] = cleaned
            }
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { prefs ->
            prefs[KEY_THEME_MODE] = mode.name
        }
    }

    suspend fun setAccentPalette(palette: AccentPalette) {
        dataStore.edit { prefs ->
            prefs[KEY_ACCENT_PALETTE] = palette.name
        }
    }

    suspend fun setPipOnHomeFromFullScreen(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_PIP_ON_HOME_FROM_FULLSCREEN] = enabled
        }
    }

    suspend fun setStartInFullScreen(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_START_IN_FULLSCREEN] = enabled
        }
    }

    suspend fun setQuickPause(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_QUICK_PAUSE] = enabled
        }
    }

    suspend fun setKeepScreenOnWhileRunning(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_KEEP_SCREEN_ON] = enabled
        }
    }

    suspend fun setClockFontStyle(style: ClockFontStyle) {
        dataStore.edit { prefs ->
            prefs[KEY_CLOCK_FONT_STYLE] = style.name
        }
    }

    suspend fun setClockBackgroundStyle(style: ClockBackgroundStyle) {
        dataStore.edit { prefs ->
            prefs[KEY_CLOCK_BACKGROUND_STYLE] = style.name
        }
    }

    suspend fun setCustomClockBackground(framing: ClockBackgroundFraming?) {
        val hasCustom = framing != null
        dataStore.edit { prefs ->
            prefs[KEY_HAS_CUSTOM_CLOCK_BACKGROUND] = hasCustom
            prefs[KEY_CLOCK_BACKGROUND_REVISION] = (prefs[KEY_CLOCK_BACKGROUND_REVISION] ?: 0L) + 1L
            if (framing != null) {
                prefs[KEY_CLOCK_BACKGROUND_FRAMING] = framing.encode()
                prefs[KEY_CLOCK_BACKGROUND_STYLE] = ClockBackgroundStyle.CUSTOM_PHOTO.name
            } else if (!hasCustom && prefs[KEY_CLOCK_BACKGROUND_STYLE] == ClockBackgroundStyle.CUSTOM_PHOTO.name) {
                prefs[KEY_CLOCK_BACKGROUND_STYLE] = ClockBackgroundStyle.WARM_INK.name
            }
        }
    }

    suspend fun setStudyAudioTrack(id: String?, name: String?) {
        dataStore.edit { prefs ->
            if (id != null && name != null) {
                prefs[KEY_STUDY_AUDIO_ID] = id
                prefs[KEY_STUDY_AUDIO_NAME] = name
            } else {
                prefs.remove(KEY_STUDY_AUDIO_ID)
                prefs.remove(KEY_STUDY_AUDIO_NAME)
                prefs[KEY_STUDY_AUDIO_ENABLED] = false
            }
        }
    }

    suspend fun setStudyAudioEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_STUDY_AUDIO_ENABLED] = enabled && prefs[KEY_STUDY_AUDIO_ID] != null }
    }

    suspend fun setStudyAudioVolume(percent: Int) {
        dataStore.edit { prefs -> prefs[KEY_STUDY_AUDIO_VOLUME] = percent.coerceIn(0, 100) }
    }

    suspend fun setBreakSound(forStart: Boolean, sound: BreakSound) {
        dataStore.edit { prefs ->
            prefs[if (forStart) KEY_BREAK_START_SOUND else KEY_BREAK_END_SOUND] = sound.name
        }
    }

    suspend fun setAnimateClockBackground(animate: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_ANIMATE_CLOCK_BACKGROUND] = animate }
    }

    suspend fun setShowStudyStreak(show: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_SHOW_STREAK] = show }
    }

    suspend fun setCompletionSound(sound: CompletionSound) {
        dataStore.edit { prefs ->
            prefs[KEY_COMPLETION_SOUND] = sound.name
        }
    }

    suspend fun setCompletionVibration(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_COMPLETION_VIBRATION] = enabled
        }
    }

    suspend fun setCustomCompletionSound(
        fileName: String,
        displayName: String,
        revision: Long,
        selectImmediately: Boolean = true,
    ) {
        dataStore.edit { prefs ->
            prefs[KEY_CUSTOM_SOUND_FILE_NAME] = fileName
            prefs[KEY_CUSTOM_SOUND_DISPLAY_NAME] = displayName
            prefs[KEY_CUSTOM_SOUND_REVISION] = revision
            if (selectImmediately) {
                prefs[KEY_COMPLETION_SOUND] = CompletionSound.CUSTOM.name
            }
        }
    }

    suspend fun clearCustomCompletionSound() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_CUSTOM_SOUND_FILE_NAME)
            prefs.remove(KEY_CUSTOM_SOUND_DISPLAY_NAME)
            if (CompletionSound.fromStored(prefs[KEY_COMPLETION_SOUND]) == CompletionSound.CUSTOM) {
                prefs[KEY_COMPLETION_SOUND] = CompletionSound.SYSTEM_DEFAULT.name
            }
        }
    }

    suspend fun currentSubjectGoals(): List<SubjectStudyGoal> =
        subjectGoalsFlow.first()

    suspend fun currentDailyStudyTargetMinutes(): Int? =
        dailyStudyTargetMinutesFlow.first()

    suspend fun setDailyStudyTargetMinutes(minutes: Int?) {
        dataStore.edit { prefs ->
            if (minutes == null || minutes <= 0) {
                prefs.remove(KEY_DAILY_STUDY_TARGET_MINUTES)
            } else {
                prefs[KEY_DAILY_STUDY_TARGET_MINUTES] = minutes
            }
        }
    }

    suspend fun currentStatsPeriodMode(): StatsPeriodMode =
        statsPeriodModeFlow.first()

    suspend fun setStatsPeriodMode(mode: StatsPeriodMode) {
        dataStore.edit { prefs ->
            prefs[KEY_STATS_PERIOD_MODE] = mode.name
        }
    }

    suspend fun addSubjectGoal(
        subjectId: String,
        targetDurationMinutes: Int,
        startDateIso: String,
        createdAtWallMs: Long,
        durationUnit: GoalDurationUnit,
        durationValue: Int,
        endAtWallMs: Long,
    ): SubjectStudyGoal {
        val created = SubjectStudyGoal(
            id = idGenerator(),
            subjectId = subjectId,
            targetDurationMinutes = targetDurationMinutes,
            startDateIso = startDateIso,
            createdAtWallMs = createdAtWallMs,
            durationUnit = durationUnit,
            durationValue = durationValue,
            endAtWallMs = endAtWallMs,
        )
        dataStore.edit { prefs ->
            val current = SubjectStudyGoalCodec.decode(prefs[KEY_SUBJECT_GOALS])
            prefs[KEY_SUBJECT_GOALS] = SubjectStudyGoalCodec.encode(current + created)
        }
        return created
    }

    suspend fun updateSubjectGoal(updatedGoal: SubjectStudyGoal): Boolean {
        var found = false
        dataStore.edit { prefs ->
            val current = SubjectStudyGoalCodec.decode(prefs[KEY_SUBJECT_GOALS])
            val updated = current.map { existing ->
                if (existing.id == updatedGoal.id) {
                    found = true
                    updatedGoal
                } else {
                    existing
                }
            }
            if (found) {
                prefs[KEY_SUBJECT_GOALS] = SubjectStudyGoalCodec.encode(updated)
            }
        }
        return found
    }

    suspend fun deleteSubjectGoal(goalId: String): Boolean {
        var removed = false
        dataStore.edit { prefs ->
            val current = SubjectStudyGoalCodec.decode(prefs[KEY_SUBJECT_GOALS])
            val remaining = current.filterNot { it.id == goalId }
            removed = remaining.size != current.size
            if (removed) {
                if (remaining.isEmpty()) {
                    prefs.remove(KEY_SUBJECT_GOALS)
                } else {
                    prefs[KEY_SUBJECT_GOALS] = SubjectStudyGoalCodec.encode(remaining)
                }
            }
        }
        return removed
    }

    suspend fun deleteSubjectGoalsForSubject(subjectId: String) {
        dataStore.edit { prefs ->
            val current = SubjectStudyGoalCodec.decode(prefs[KEY_SUBJECT_GOALS])
            val remaining = current.filterNot { it.subjectId == subjectId }
            if (remaining.size != current.size) {
                if (remaining.isEmpty()) {
                    prefs.remove(KEY_SUBJECT_GOALS)
                } else {
                    prefs[KEY_SUBJECT_GOALS] = SubjectStudyGoalCodec.encode(remaining)
                }
            }
        }
    }

    suspend fun clearSubjectGoals() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_SUBJECT_GOALS)
        }
    }


    suspend fun restorePortableBackupSettings(
        goals: List<SubjectStudyGoal>,
        settings: PortableBackupSettings?,
        lastSelectedSubjectId: String?,
        restoredClockPhotoAvailable: Boolean?,
        restoredCustomSoundFileName: String?,
        restoredCustomSoundDisplayName: String?,
        restoredCustomSoundRevision: Long?,
    ) {
        dataStore.edit { prefs ->
            // Clear transient one-session override on restore
            prefs.remove(KEY_ONE_SESSION_OVERRIDE)

            // Replace study goals cleanly
            if (goals.isEmpty()) {
                prefs.remove(KEY_SUBJECT_GOALS)
            } else {
                prefs[KEY_SUBJECT_GOALS] = SubjectStudyGoalCodec.encode(goals)
            }

            // Update last selected subject reference
            if (lastSelectedSubjectId.isNullOrBlank()) {
                prefs.remove(KEY_LAST_SELECTED_SUBJECT_ID)
            } else {
                prefs[KEY_LAST_SELECTED_SUBJECT_ID] = lastSelectedSubjectId
            }

            // Apply full portable settings when present (schema v2)
            if (settings != null) {
                val base = settings.baseConfig
                prefs[KEY_FOCUS_MINUTES] = base.focusMinutes
                prefs[KEY_SHORT_BREAK_MINUTES] = base.shortBreakMinutes
                prefs[KEY_LONG_BREAK_MINUTES] = base.longBreakMinutes
                prefs[KEY_LONG_BREAK_INTERVAL] = base.longBreakInterval
                prefs[KEY_CUSTOM_COUNTDOWN_MINUTES] = base.customCountdownMinutes
                prefs[KEY_AUTO_START_BREAK] = settings.globalAutoStartBreak ?: base.autoStartBreak
                prefs[KEY_AUTO_START_NEXT_FOCUS] = settings.globalAutoStartNextFocus ?: false

                if (settings.globalAutoStartBreak != null) {
                    prefs[KEY_GLOBAL_AUTO_START_BREAK] = settings.globalAutoStartBreak
                } else {
                    prefs.remove(KEY_GLOBAL_AUTO_START_BREAK)
                }
                if (settings.globalAutoStartNextFocus != null) {
                    prefs[KEY_GLOBAL_AUTO_START_NEXT_FOCUS] = settings.globalAutoStartNextFocus
                } else {
                    prefs.remove(KEY_GLOBAL_AUTO_START_NEXT_FOCUS)
                }

                // Independent v2 Pomodoro & Countdown presets
                prefs[KEY_PRESETS_SPLIT_MIGRATED] = true
                prefs.remove(KEY_SAVED_PRESETS)
                prefs.remove(KEY_ACTIVE_PRESET_ID)

                if (settings.pomodoroPresets.isEmpty()) {
                    prefs.remove(KEY_POMODORO_PRESETS)
                } else {
                    prefs[KEY_POMODORO_PRESETS] = PomodoroPresetCodec.encode(settings.pomodoroPresets)
                }
                if (settings.activePomodoroPresetId.isNullOrBlank()) {
                    prefs.remove(KEY_ACTIVE_POMODORO_PRESET_ID)
                } else {
                    prefs[KEY_ACTIVE_POMODORO_PRESET_ID] = settings.activePomodoroPresetId
                }

                if (settings.countdownPresets.isEmpty()) {
                    prefs.remove(KEY_COUNTDOWN_PRESETS)
                } else {
                    prefs[KEY_COUNTDOWN_PRESETS] = CountdownPresetCodec.encode(settings.countdownPresets)
                }
                if (settings.activeCountdownPresetId.isNullOrBlank()) {
                    prefs.remove(KEY_ACTIVE_COUNTDOWN_PRESET_ID)
                } else {
                    prefs[KEY_ACTIVE_COUNTDOWN_PRESET_ID] = settings.activeCountdownPresetId
                }

                // Appearance
                val hasPhoto = restoredClockPhotoAvailable == true
                val bgStyle = if (settings.appearance.clockBackgroundStyle == ClockBackgroundStyle.CUSTOM_PHOTO && !hasPhoto) {
                    ClockBackgroundStyle.WARM_INK
                } else {
                    settings.appearance.clockBackgroundStyle
                }
                prefs[KEY_THEME_MODE] = settings.appearance.themeMode.name
                prefs[KEY_ACCENT_PALETTE] = settings.appearance.accentPalette.name
                prefs[KEY_KEEP_SCREEN_ON] = settings.appearance.keepScreenOnWhileRunning
                prefs[KEY_CLOCK_FONT_STYLE] = settings.appearance.clockFontStyle.name
                prefs[KEY_CLOCK_BACKGROUND_STYLE] = bgStyle.name
                prefs[KEY_HAS_CUSTOM_CLOCK_BACKGROUND] = hasPhoto
                prefs[KEY_CLOCK_BACKGROUND_FRAMING] = settings.appearance.clockBackgroundFraming.encode()
                prefs[KEY_PIP_ON_HOME_FROM_FULLSCREEN] = settings.appearance.pipOnHomeFromFullScreenEnabled
                prefs[KEY_START_IN_FULLSCREEN] = settings.appearance.startInFullScreenEnabled
                prefs[KEY_QUICK_PAUSE] = settings.appearance.quickPauseEnabled
                prefs[KEY_SHOW_STREAK] = settings.appearance.showStudyStreak
                prefs[KEY_ANIMATE_CLOCK_BACKGROUND] = settings.appearance.animateClockBackground

                // Optional daily study target & stats period mode
                val dailyTarget = settings.dailyStudyTargetMinutes
                if (dailyTarget == null || dailyTarget <= 0) {
                    prefs.remove(KEY_DAILY_STUDY_TARGET_MINUTES)
                } else {
                    prefs[KEY_DAILY_STUDY_TARGET_MINUTES] = dailyTarget
                }
                prefs[KEY_STATS_PERIOD_MODE] = settings.statsPeriodMode.name
                prefs[KEY_CLOCK_BACKGROUND_REVISION] = (prefs[KEY_CLOCK_BACKGROUND_REVISION] ?: 0L) + 1L

                // Alerts
                val hasSound = !restoredCustomSoundFileName.isNullOrBlank()
                val soundChoice = if (settings.alerts.completionSound == CompletionSound.CUSTOM && !hasSound) {
                    CompletionSound.SYSTEM_DEFAULT
                } else {
                    settings.alerts.completionSound
                }
                prefs[KEY_COMPLETION_SOUND] = soundChoice.name
                prefs[KEY_COMPLETION_VIBRATION] = settings.alerts.vibrationEnabled
                prefs[KEY_BREAK_START_SOUND] = settings.alerts.breakStartSound.name
                prefs[KEY_BREAK_END_SOUND] = settings.alerts.breakEndSound.name
                if (hasSound && restoredCustomSoundRevision != null) {
                    prefs[KEY_CUSTOM_SOUND_FILE_NAME] = restoredCustomSoundFileName!!
                    prefs[KEY_CUSTOM_SOUND_DISPLAY_NAME] = restoredCustomSoundDisplayName ?: "Custom Sound"
                    prefs[KEY_CUSTOM_SOUND_REVISION] = restoredCustomSoundRevision
                } else {
                    prefs.remove(KEY_CUSTOM_SOUND_FILE_NAME)
                    prefs.remove(KEY_CUSTOM_SOUND_DISPLAY_NAME)
                }
            }
        }
    }

    companion object {
        // Preserved Slice 1/2A Base Settings keys
        private val KEY_FOCUS_MINUTES = intPreferencesKey("focus_minutes")
        private val KEY_SHORT_BREAK_MINUTES = intPreferencesKey("short_break_minutes")
        private val KEY_LONG_BREAK_MINUTES = intPreferencesKey("long_break_minutes")
        private val KEY_LONG_BREAK_INTERVAL = intPreferencesKey("long_break_interval")
        private val KEY_CUSTOM_COUNTDOWN_MINUTES = intPreferencesKey("custom_countdown_minutes")
        private val KEY_AUTO_START_BREAK = booleanPreferencesKey("auto_start_break")
        private val KEY_AUTO_START_NEXT_FOCUS = booleanPreferencesKey("auto_start_next_focus")
        private val KEY_LAST_SELECTED_SUBJECT_ID = stringPreferencesKey("last_selected_subject_id")

        // Additive Slice 3A preset keys
        private val KEY_SAVED_PRESETS = stringPreferencesKey("saved_presets_json")
        private val KEY_ACTIVE_PRESET_ID = stringPreferencesKey("active_preset_id")
        private val KEY_PRESETS_SPLIT_MIGRATED = booleanPreferencesKey("presets_split_migrated_v2")
        private val KEY_POMODORO_PRESETS = stringPreferencesKey("pomodoro_presets_v2")
        private val KEY_ACTIVE_POMODORO_PRESET_ID = stringPreferencesKey("active_pomodoro_preset_id_v2")
        private val KEY_COUNTDOWN_PRESETS = stringPreferencesKey("countdown_presets_v2")
        private val KEY_ACTIVE_COUNTDOWN_PRESET_ID = stringPreferencesKey("active_countdown_preset_id_v2")

        // Additive Slice 3B appearance & screen behavior keys
        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_ACCENT_PALETTE = stringPreferencesKey("accent_palette")
        private val KEY_KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on_while_running")
        private val KEY_PIP_ON_HOME_FROM_FULLSCREEN = booleanPreferencesKey("pip_on_home_from_fullscreen")
        private val KEY_START_IN_FULLSCREEN = booleanPreferencesKey("start_in_fullscreen")
        private val KEY_QUICK_PAUSE = booleanPreferencesKey("quick_pause")
        private val KEY_SHOW_STREAK = booleanPreferencesKey("show_study_streak")
        private val KEY_ANIMATE_CLOCK_BACKGROUND = booleanPreferencesKey("animate_clock_background")
        private val KEY_BREAK_START_SOUND = stringPreferencesKey("break_start_sound")
        private val KEY_BREAK_END_SOUND = stringPreferencesKey("break_end_sound")
        private val KEY_STUDY_AUDIO_ID = stringPreferencesKey("study_audio_id")
        private val KEY_STUDY_AUDIO_NAME = stringPreferencesKey("study_audio_name")
        private val KEY_STUDY_AUDIO_ENABLED = booleanPreferencesKey("study_audio_enabled")
        private val KEY_STUDY_AUDIO_VOLUME = intPreferencesKey("study_audio_volume")

        // Additive Slice 3C completion alert keys
        private val KEY_GLOBAL_AUTO_START_BREAK = booleanPreferencesKey("global_auto_start_break")
        private val KEY_GLOBAL_AUTO_START_NEXT_FOCUS = booleanPreferencesKey("global_auto_start_next_focus")
        private val KEY_COMPLETION_SOUND = stringPreferencesKey("completion_sound")
        private val KEY_COMPLETION_VIBRATION = booleanPreferencesKey("completion_vibration_enabled")
        private val KEY_CUSTOM_SOUND_FILE_NAME = stringPreferencesKey("custom_sound_file_name")
        private val KEY_CUSTOM_SOUND_DISPLAY_NAME = stringPreferencesKey("custom_sound_display_name")
        private val KEY_CUSTOM_SOUND_REVISION = longPreferencesKey("custom_sound_revision")

        // Additive Reading Room bounded one-session override key
        private val KEY_ONE_SESSION_OVERRIDE = stringPreferencesKey("one_session_override_v1")

        // Additive Full-Screen Clock style keys
        private val KEY_CLOCK_FONT_STYLE = stringPreferencesKey("clock_font_style")
        private val KEY_CLOCK_BACKGROUND_STYLE = stringPreferencesKey("clock_background_style")
        private val KEY_HAS_CUSTOM_CLOCK_BACKGROUND = booleanPreferencesKey("has_custom_clock_background")
        private val KEY_CLOCK_BACKGROUND_FRAMING = stringPreferencesKey("clock_background_framing")
        private val KEY_CLOCK_BACKGROUND_REVISION = longPreferencesKey("clock_background_revision")

        // Additive seven-day subject study goals key
        private val KEY_SUBJECT_GOALS = stringPreferencesKey("subject_goals_v1")
        private val KEY_DAILY_STUDY_TARGET_MINUTES = intPreferencesKey("daily_study_target_minutes")
        private val KEY_STATS_PERIOD_MODE = stringPreferencesKey("stats_period_mode")
    }
}
