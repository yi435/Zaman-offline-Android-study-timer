package com.studytimer.app.domain.model

enum class ThemeMode(val label: String) {
    DARK("Dark"),
    LIGHT("Light"),
    SYSTEM("System");

    fun resolvesToDark(isSystemInDarkTheme: Boolean): Boolean = when (this) {
        DARK -> true
        LIGHT -> false
        SYSTEM -> isSystemInDarkTheme
    }

    companion object {
        fun fromStored(raw: String?): ThemeMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: DARK
    }
}

enum class AccentPalette(val label: String) {
    AMBER("Amber"),
    TERRACOTTA("Terracotta"),
    SAGE("Sage"),
    EMERALD("Emerald"),
    INDIGO("Indigo"),
    SLATE("Slate"),
    PLUM("Plum"),
    ROSE("Rose");

    companion object {
        fun fromStored(raw: String?): AccentPalette =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: AMBER
    }
}

enum class ClockFontStyle(
    val label: String,
    val subtitle: String,
) {
    EDITORIAL_SERIF("Editorial Serif", "Classic book numerals"),
    PRECISION_MONO("Instrument Mono", "Fixed-width chronometer"),
    MODERN_SANS("Modern Sans", "Clean humanist digits"),
    SOFT_GEOMETRIC("Soft Geometric", "Calm rounded display"),
    BOOK_BOLD("Book Bold", "Heavy serif numerals"),
    TALL_SANS("Tall Sans", "Compact upright digits"),
    TERMINAL("Terminal", "Distinct monospaced numerals"),
    HANDWRITTEN("Handwritten", "System script style");

    companion object {
        fun fromStored(raw: String?): ClockFontStyle =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: EDITORIAL_SERIF
    }
}

enum class ClockBackgroundStyle(val label: String) {
    WARM_INK("Warm Ink"),
    PURE_BLACK("Pure Black"),
    PURE_WHITE("Pure White"),
    IVORY("Ivory"),
    DEEP_ESPRESSO("Espresso"),
    MIDNIGHT_STUDY("Midnight"),
    FOREST_ARCHIVE("Forest"),
    CUSTOM_PHOTO("Photo");

    companion object {
        fun fromStored(raw: String?): ClockBackgroundStyle =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: WARM_INK
    }
}

data class AppearanceSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val accentPalette: AccentPalette = AccentPalette.AMBER,
    val keepScreenOnWhileRunning: Boolean = false,
    val clockFontStyle: ClockFontStyle = ClockFontStyle.EDITORIAL_SERIF,
    val clockBackgroundStyle: ClockBackgroundStyle = ClockBackgroundStyle.WARM_INK,
    val hasCustomClockBackground: Boolean = false,
    val customClockBackgroundRevision: Long = 0L,
    val pipOnHomeFromFullScreenEnabled: Boolean = true,
    val startInFullScreenEnabled: Boolean = false,
    val quickPauseEnabled: Boolean = false,
    val showStudyStreak: Boolean = false,
    val animateClockBackground: Boolean = true,
    val clockBackgroundFraming: ClockBackgroundFraming = ClockBackgroundFraming(),
)

fun resolveEffectiveClockBackground(
    style: ClockBackgroundStyle,
    hasCustomPhoto: Boolean,
): ClockBackgroundStyle =
    if (style == ClockBackgroundStyle.CUSTOM_PHOTO && !hasCustomPhoto) {
        ClockBackgroundStyle.WARM_INK
    } else {
        style
    }

/**
 * Pure sizing rule ensuring both `00:00` (5 chars) and long hour durations (`12:34:56` / `120:00:00`)
 * remain single-line and legible across all 4 bundled font families and compact or standard widths.
 */
fun computeClockNumeralSizeSp(
    formattedTime: String,
    fontStyle: ClockFontStyle,
    isFullScreen: Boolean,
    isCompactWidth: Boolean,
): Int {
    val len = formattedTime.length
    val wideFaceAdjustment = when (fontStyle) {
        ClockFontStyle.PRECISION_MONO, ClockFontStyle.TERMINAL, ClockFontStyle.HANDWRITTEN -> -8
        ClockFontStyle.SOFT_GEOMETRIC -> -6
        ClockFontStyle.MODERN_SANS, ClockFontStyle.TALL_SANS -> -2
        ClockFontStyle.EDITORIAL_SERIF, ClockFontStyle.BOOK_BOLD -> 0
    }
    val base = if (isFullScreen) {
        when {
            len <= 5 -> 104
            len <= 7 -> 82
            len == 8 -> 72
            else -> 62
        }
    } else {
        when {
            len <= 5 -> 80
            len <= 7 -> 64
            len == 8 -> 58
            else -> 50
        }
    }
    val compactAdjustment = if (isCompactWidth) -8 else 0
    val minSp = if (isFullScreen) 44 else 42
    return (base + wideFaceAdjustment + compactAdjustment).coerceAtLeast(minSp)
}

/**
 * Pure decision rule for Activity `FLAG_KEEP_SCREEN_ON`.
 * Keeps the screen awake strictly while enabled, actively running, and foregrounded.
 */
fun shouldKeepScreenOn(
    keepScreenOnEnabled: Boolean,
    timerStatus: TimerStatus,
    isUiForegrounded: Boolean,
): Boolean = keepScreenOnEnabled && timerStatus == TimerStatus.RUNNING && isUiForegrounded

/**
 * Computes aspect-preserving target dimensions capped at [maxEdgePx] on the longest side.
 * Returns `null` when input dimensions are non-positive.
 */
fun computeScaledBitmapDimensions(
    rawWidth: Int,
    rawHeight: Int,
    maxEdgePx: Int = 1920,
): Pair<Int, Int>? {
    if (rawWidth <= 0 || rawHeight <= 0 || maxEdgePx <= 0) return null
    val longest = maxOf(rawWidth, rawHeight)
    if (longest <= maxEdgePx) return rawWidth to rawHeight
    val scale = maxEdgePx.toDouble() / longest.toDouble()
    val w = (rawWidth * scale).toInt().coerceAtLeast(1)
    val h = (rawHeight * scale).toInt().coerceAtLeast(1)
    return w to h
}

/**
 * Pure decision rule for native Android Picture-in-Picture when pressing Home from Full Screen.
 * Enters PiP strictly when enabled, supported by the device, currently viewing the full-screen
 * clock, and the timer is RUNNING or PAUSED (never while IDLE).
 */
fun shouldEnterPipOnUserLeave(
    pipEnabled: Boolean,
    isFullScreenClock: Boolean,
    timerStatus: TimerStatus,
    deviceSupportsPip: Boolean,
): Boolean =
    pipEnabled &&
        deviceSupportsPip &&
        isFullScreenClock &&
        (timerStatus == TimerStatus.RUNNING || timerStatus == TimerStatus.PAUSED)

/**
 * Pure decision rule for opt-in auto-entering the in-app Full-Screen Clock on explicit Start
 * across Focus, Pomodoro, and Countdown modes.
 */
fun shouldEnterFullScreenOnExplicitStart(startInFullScreenEnabled: Boolean): Boolean =
    startInFullScreenEnabled

data class FullScreenControlsLayout(
    val horizontalActionContent: Boolean,
    val showTopLabels: Boolean,
    val showBottomLabels: Boolean,
    val compactTopBackgroundLabel: Boolean,
)

/**
 * Pure responsive layout rule for full-screen top (Font / Background / Awake / Exit) and
 * bottom session action bars across narrow portrait phones, large font scales, and short landscape screens.
 */
fun resolveFullScreenControlsLayout(
    screenWidthDp: Int,
    screenHeightDp: Int,
    fontScale: Float,
): FullScreenControlsLayout {
    val safeFontScale = fontScale.coerceAtLeast(1f)
    val effectiveWidthDp = screenWidthDp / safeFontScale
    val shortScreen = screenHeightDp < 420
    val horizontal = shortScreen && screenWidthDp >= 480 && effectiveWidthDp >= 380f
    return FullScreenControlsLayout(
        horizontalActionContent = horizontal,
        showTopLabels = effectiveWidthDp >= 235f,
        showBottomLabels = effectiveWidthDp >= 210f,
        compactTopBackgroundLabel = effectiveWidthDp < 360f,
    )
}
