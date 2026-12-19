package com.studytimer.app.domain.model

/**
 * Mode-specific Pomodoro timing fields (focus, short break, long break, cadence).
 * Completely independent from Countdown duration.
 */
data class PomodoroTiming(
    val focusMinutes: Int = 25,
    val shortBreakMinutes: Int = 5,
    val longBreakMinutes: Int = 15,
    val longBreakInterval: Int = 4,
) {
    fun summaryText(): String =
        "$focusMinutes/$shortBreakMinutes/$longBreakMinutes min · every $longBreakInterval"

    companion object {
        val CLASSIC_DEFAULT = PomodoroTiming()
    }
}

data class PomodoroPreset(
    val id: String,
    val name: String,
    val timing: PomodoroTiming,
    val legacyAutoStartBreak: Boolean? = null,
    val legacyAutoStartNextFocus: Boolean? = null,
)

data class CountdownPreset(
    val id: String,
    val name: String,
    val minutes: Int,
    val legacyAutoStartBreak: Boolean? = null,
    val legacyAutoStartNextFocus: Boolean? = null,
) {
    fun summaryText(): String = "$minutes min"
}

/**
 * Editable timer timing and transition configuration shared by Base Settings, legacy mixed v1
 * presets during upgrade decoding, and bounded one-session overrides.
 */
data class TimerConfig(
    val focusMinutes: Int = 25,
    val shortBreakMinutes: Int = 5,
    val longBreakMinutes: Int = 15,
    val longBreakInterval: Int = 4,
    val customCountdownMinutes: Int = 30,
    val autoStartBreak: Boolean = true,
    val autoStartNextFocus: Boolean = false,
) {
    val pomodoroTiming: PomodoroTiming
        get() = PomodoroTiming(
            focusMinutes = focusMinutes,
            shortBreakMinutes = shortBreakMinutes,
            longBreakMinutes = longBreakMinutes,
            longBreakInterval = longBreakInterval,
        )

    fun toPolicy(): TimerPolicy = TimerPolicy(
        focusDurationMs = focusMinutes * 60_000L,
        shortBreakDurationMs = shortBreakMinutes * 60_000L,
        longBreakDurationMs = longBreakMinutes * 60_000L,
        longBreakInterval = longBreakInterval,
        customCountdownDurationMs = customCountdownMinutes * 60_000L,
        autoStartBreak = autoStartBreak,
        autoStartNextFocus = autoStartNextFocus,
    )

    fun summaryText(): String =
        "$focusMinutes/$shortBreakMinutes/$longBreakMinutes min • every $longBreakInterval • ${customCountdownMinutes}m countdown"

    companion object {
        val CLASSIC_DEFAULT = TimerConfig()
    }
}

/** Legacy mixed v1 preset record retained for upgrade materialization and codec compatibility. */
data class TimerPreset(
    val id: String,
    val name: String,
    val config: TimerConfig,
)

enum class OneSessionStage {
    /** Armed while IDLE or queued ahead of the next segment; not started yet. */
    ARMED,

    /** The one-session Pomodoro focus or Countdown segment is currently running or paused. */
    FOCUS_RUNNING,

    /** The one-session Pomodoro focus finished; its immediate break uses the override, then clears. */
    BREAK_QUEUED,
}

/**
 * Mode-scoped temporary timing override that applies strictly to one Countdown session or
 * one Pomodoro focus plus its immediate break, without mutating saved defaults or presets.
 */
data class OneSessionOverride(
    val mode: TimerMode,
    val config: TimerConfig,
    val stage: OneSessionStage = OneSessionStage.ARMED,
) {
    init {
        require(mode == TimerMode.POMODORO || mode == TimerMode.CUSTOM_COUNTDOWN) {
            "OneSessionOverride only supports POMODORO or CUSTOM_COUNTDOWN, got $mode"
        }
    }
}

/**
 * Unified snapshot of Base Settings, separate Pomodoro & Countdown preset collections/selections,
 * bounded mode-scoped one-session override, and global auto-start switches.
 *
 * Shared break duration (open-ended Focus manual break default and Countdown auto-started short
 * break) always reads from [savedPomodoroTiming] so changing Countdown presets never disturbs breaks.
 */
data class TimerPreferencesSnapshot(
    val baseConfig: TimerConfig = TimerConfig.CLASSIC_DEFAULT,
    val pomodoroPresets: List<PomodoroPreset> = emptyList(),
    val activePomodoroPresetId: String? = null,
    val countdownPresets: List<CountdownPreset> = emptyList(),
    val activeCountdownPresetId: String? = null,
    val oneSessionOverride: OneSessionOverride? = null,
    val globalAutoStartBreak: Boolean? = null,
    val globalAutoStartNextFocus: Boolean? = null,
) {
    val activePomodoroPreset: PomodoroPreset?
        get() = activePomodoroPresetId?.let { id -> pomodoroPresets.firstOrNull { it.id == id } }

    val activeCountdownPreset: CountdownPreset?
        get() = activeCountdownPresetId?.let { id -> countdownPresets.firstOrNull { it.id == id } }

    val savedPomodoroTiming: PomodoroTiming
        get() = activePomodoroPreset?.timing ?: baseConfig.pomodoroTiming

    val savedCountdownMinutes: Int
        get() = activeCountdownPreset?.minutes ?: baseConfig.customCountdownMinutes

    /**
     * Global transition switches apply across all presets once explicitly set.
     * When null (existing upgraded users prior to touching the global switch), preserves the
     * active preset's legacy flag (or base config flag) seamlessly.
     */
    val effectiveAutoStartBreak: Boolean
        get() = globalAutoStartBreak
            ?: activePomodoroPreset?.legacyAutoStartBreak
            ?: activeCountdownPreset?.legacyAutoStartBreak
            ?: baseConfig.autoStartBreak

    val effectiveAutoStartNextFocus: Boolean
        get() = globalAutoStartNextFocus
            ?: activePomodoroPreset?.legacyAutoStartNextFocus
            ?: activeCountdownPreset?.legacyAutoStartNextFocus
            ?: baseConfig.autoStartNextFocus

    /** Saved persistent combined config (Pomodoro timing from Pomodoro selection + Countdown minutes from Countdown selection). */
    val savedConfig: TimerConfig
        get() {
            val pomo = savedPomodoroTiming
            return TimerConfig(
                focusMinutes = pomo.focusMinutes,
                shortBreakMinutes = pomo.shortBreakMinutes,
                longBreakMinutes = pomo.longBreakMinutes,
                longBreakInterval = pomo.longBreakInterval,
                customCountdownMinutes = savedCountdownMinutes,
                autoStartBreak = effectiveAutoStartBreak,
                autoStartNextFocus = effectiveAutoStartNextFocus,
            )
        }

    val savedPolicy: TimerPolicy
        get() = savedConfig.toPolicy()

    val hasOneSessionOverride: Boolean
        get() = oneSessionOverride != null

    fun hasOneSessionOverrideFor(mode: TimerMode): Boolean =
        oneSessionOverride?.mode == mode

    fun effectiveConfigFor(mode: TimerMode): TimerConfig {
        val baseSaved = savedConfig
        if (oneSessionOverride == null || oneSessionOverride.mode != mode) {
            return baseSaved
        }
        return when (mode) {
            TimerMode.POMODORO -> baseSaved.copy(
                focusMinutes = oneSessionOverride.config.focusMinutes,
                shortBreakMinutes = oneSessionOverride.config.shortBreakMinutes,
                longBreakMinutes = oneSessionOverride.config.longBreakMinutes,
                longBreakInterval = oneSessionOverride.config.longBreakInterval,
            )
            TimerMode.CUSTOM_COUNTDOWN -> baseSaved.copy(
                customCountdownMinutes = oneSessionOverride.config.customCountdownMinutes,
            )
            TimerMode.STOPWATCH -> baseSaved
        }
    }

    fun effectivePolicyFor(mode: TimerMode): TimerPolicy =
        effectiveConfigFor(mode).toPolicy()

    val effectiveConfig: TimerConfig
        get() = oneSessionOverride?.let { effectiveConfigFor(it.mode) } ?: savedConfig

    val effectivePolicy: TimerPolicy
        get() = effectiveConfig.toPolicy()

    fun withOneSessionOverride(override: OneSessionOverride?): TimerPreferencesSnapshot =
        copy(oneSessionOverride = override)
}
