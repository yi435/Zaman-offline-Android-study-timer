package com.studytimer.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceModelsTest {

    @Test
    fun defaultsPreserveDarkFirstReadingRoomStyleAndKeepScreenOnDisabled() {
        val defaults = AppearanceSettings()
        assertEquals(ThemeMode.DARK, defaults.themeMode)
        assertEquals(AccentPalette.ROSE, defaults.accentPalette)
        assertTrue(defaults.quickPauseEnabled)
        assertTrue(defaults.showStudyStreak)
        assertEquals(ClockFontStyle.EDITORIAL_SERIF, defaults.clockFontStyle)
        assertEquals(ClockBackgroundStyle.WARM_INK, defaults.clockBackgroundStyle)
        assertFalse(defaults.hasCustomClockBackground)
        assertFalse(defaults.keepScreenOnWhileRunning)
    }

    @Test
    fun newTimersStartBreaksButAnExplicitOptOutWins() {
        assertTrue(TimerPreferencesSnapshot().effectivePolicy.autoStartBreak)
        assertFalse(TimerPreferencesSnapshot(globalAutoStartBreak = false).effectivePolicy.autoStartBreak)
        assertFalse(TimerPreferencesSnapshot().effectivePolicy.autoStartNextFocus)
    }

    @Test
    fun themeModeResolvesDarkLightAndLiveSystemAccurately() {
        assertTrue(ThemeMode.DARK.resolvesToDark(isSystemInDarkTheme = false))
        assertTrue(ThemeMode.DARK.resolvesToDark(isSystemInDarkTheme = true))

        assertFalse(ThemeMode.LIGHT.resolvesToDark(isSystemInDarkTheme = false))
        assertFalse(ThemeMode.LIGHT.resolvesToDark(isSystemInDarkTheme = true))

        assertFalse(ThemeMode.SYSTEM.resolvesToDark(isSystemInDarkTheme = false))
        assertTrue(ThemeMode.SYSTEM.resolvesToDark(isSystemInDarkTheme = true))
    }

    @Test
    fun storedPreferenceParsingSupportsExpandedAccentsFontsAndBackgroundsWithSafeFallback() {
        assertEquals(ThemeMode.LIGHT, ThemeMode.fromStored("light"))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStored("SYSTEM"))
        assertEquals(ThemeMode.DARK, ThemeMode.fromStored(null))
        assertEquals(ThemeMode.DARK, ThemeMode.fromStored("sepia"))

        // Expanded 8 accents + backwards-compatible parsing of earlier stored values
        assertEquals(8, AccentPalette.entries.size)
        assertEquals(AccentPalette.EMERALD, AccentPalette.fromStored("emerald"))
        assertEquals(AccentPalette.ROSE, AccentPalette.fromStored("ROSE"))
        assertEquals(AccentPalette.INDIGO, AccentPalette.fromStored("INDIGO"))
        assertEquals(AccentPalette.TERRACOTTA, AccentPalette.fromStored("terracotta"))
        assertEquals(AccentPalette.SAGE, AccentPalette.fromStored("SAGE"))
        assertEquals(AccentPalette.SLATE, AccentPalette.fromStored("slate"))
        assertEquals(AccentPalette.PLUM, AccentPalette.fromStored("PLUM"))
        assertEquals(AccentPalette.ROSE, AccentPalette.fromStored(null))
        assertEquals(AccentPalette.AMBER, AccentPalette.fromStored("AMBER"))
        assertEquals(AccentPalette.ROSE, AccentPalette.fromStored("unknown"))

        // Clock fonts
        assertEquals(8, ClockFontStyle.entries.size)
        assertEquals(ClockFontStyle.BOOK_BOLD, ClockFontStyle.fromStored("book_bold"))
        assertEquals(ClockFontStyle.TALL_SANS, ClockFontStyle.fromStored("tall_sans"))
        assertEquals(ClockFontStyle.TERMINAL, ClockFontStyle.fromStored("terminal"))
        assertEquals(ClockFontStyle.HANDWRITTEN, ClockFontStyle.fromStored("handwritten"))
        assertEquals(ClockFontStyle.PRECISION_MONO, ClockFontStyle.fromStored("precision_mono"))
        assertEquals(ClockFontStyle.MODERN_SANS, ClockFontStyle.fromStored("MODERN_SANS"))
        assertEquals(ClockFontStyle.SOFT_GEOMETRIC, ClockFontStyle.fromStored("soft_geometric"))
        assertEquals(ClockFontStyle.EDITORIAL_SERIF, ClockFontStyle.fromStored(null))
        assertEquals(ClockFontStyle.EDITORIAL_SERIF, ClockFontStyle.fromStored("comic"))

        // Clock backgrounds + missing custom photo fallback
        assertEquals(ClockBackgroundStyle.PURE_BLACK, ClockBackgroundStyle.fromStored("pure_black"))
        assertEquals(ClockBackgroundStyle.PURE_WHITE, ClockBackgroundStyle.fromStored("pure_white"))
        assertEquals(ClockBackgroundStyle.IVORY, ClockBackgroundStyle.fromStored("IVORY"))
        assertEquals(ClockBackgroundStyle.DEEP_ESPRESSO, ClockBackgroundStyle.fromStored("DEEP_ESPRESSO"))
        assertEquals(ClockBackgroundStyle.MIDNIGHT_STUDY, ClockBackgroundStyle.fromStored("midnight_study"))
        assertEquals(ClockBackgroundStyle.FOREST_ARCHIVE, ClockBackgroundStyle.fromStored("forest_archive"))
        assertEquals(ClockBackgroundStyle.CUSTOM_PHOTO, ClockBackgroundStyle.fromStored("custom_photo"))
        assertEquals(ClockBackgroundStyle.WARM_INK, ClockBackgroundStyle.fromStored(null))
        assertEquals(ClockBackgroundStyle.WARM_INK, ClockBackgroundStyle.fromStored("invalid"))

        assertEquals(
            ClockBackgroundStyle.WARM_INK,
            resolveEffectiveClockBackground(ClockBackgroundStyle.CUSTOM_PHOTO, hasCustomPhoto = false),
        )
        assertEquals(
            ClockBackgroundStyle.CUSTOM_PHOTO,
            resolveEffectiveClockBackground(ClockBackgroundStyle.CUSTOM_PHOTO, hasCustomPhoto = true),
        )
        assertEquals(
            ClockBackgroundStyle.PURE_BLACK,
            resolveEffectiveClockBackground(ClockBackgroundStyle.PURE_BLACK, hasCustomPhoto = false),
        )
    }

    @Test
    fun clockNumeralSizingScalesDownMonotonicallyForLongDurationsAcrossAllFonts() {
        for (font in ClockFontStyle.entries) {
            val shortNormal = computeClockNumeralSizeSp("00:00", font, isFullScreen = false, isCompactWidth = false)
            val longNormal = computeClockNumeralSizeSp("12:34:56", font, isFullScreen = false, isCompactWidth = false)
            val veryLongNormal = computeClockNumeralSizeSp("120:34:56", font, isFullScreen = false, isCompactWidth = false)
            assertTrue("Expected short > long for $font", shortNormal > longNormal)
            assertTrue("Expected long >= veryLong for $font", longNormal >= veryLongNormal)
            assertTrue("Expected legible minimum for $font", veryLongNormal >= 42)

            val shortFull = computeClockNumeralSizeSp("00:00", font, isFullScreen = true, isCompactWidth = false)
            val longFull = computeClockNumeralSizeSp("12:34:56", font, isFullScreen = true, isCompactWidth = false)
            val longCompactFull = computeClockNumeralSizeSp("12:34:56", font, isFullScreen = true, isCompactWidth = true)
            assertTrue("Expected full-screen short > normal short for $font", shortFull > shortNormal)
            assertTrue("Expected full-screen short > full-screen long for $font", shortFull > longFull)
            assertTrue("Expected compact width <= standard width for $font", longCompactFull <= longFull)
            assertTrue("Expected legible compact full-screen for $font", longCompactFull >= 44)
        }
    }

    @Test
    fun keepScreenOnAppliesStrictlyWhileEnabledRunningAndForegrounded() {
        assertTrue(
            shouldKeepScreenOn(
                keepScreenOnEnabled = true,
                timerStatus = TimerStatus.RUNNING,
                isUiForegrounded = true,
            )
        )
        assertFalse(
            shouldKeepScreenOn(
                keepScreenOnEnabled = true,
                timerStatus = TimerStatus.PAUSED,
                isUiForegrounded = true,
            )
        )
        assertFalse(
            shouldKeepScreenOn(
                keepScreenOnEnabled = true,
                timerStatus = TimerStatus.IDLE,
                isUiForegrounded = true,
            )
        )
        assertFalse(
            shouldKeepScreenOn(
                keepScreenOnEnabled = true,
                timerStatus = TimerStatus.RUNNING,
                isUiForegrounded = false,
            )
        )
        assertFalse(
            shouldKeepScreenOn(
                keepScreenOnEnabled = false,
                timerStatus = TimerStatus.RUNNING,
                isUiForegrounded = true,
            )
        )
    }

    @Test
    fun scaledBitmapDimensionsCapLongestEdgeAndPreserveAspectRatio() {
        // Within limit -> unchanged
        assertEquals(1280 to 720, computeScaledBitmapDimensions(1280, 720, maxEdgePx = 1920))
        // Oversized landscape -> width capped to 1920, height proportional
        assertEquals(1920 to 1080, computeScaledBitmapDimensions(3840, 2160, maxEdgePx = 1920))
        // Oversized portrait -> height capped to 1920, width proportional
        assertEquals(1080 to 1920, computeScaledBitmapDimensions(2160, 3840, maxEdgePx = 1920))
        // Invalid dimensions -> null
        assertEquals(null, computeScaledBitmapDimensions(0, 1000))
        assertEquals(null, computeScaledBitmapDimensions(1000, -5))
    }

    @Test
    fun fullScreenControlsLayoutAdaptsForNarrowPortraitLargeTextAndSmallLandscape() {
        // Standard portrait phone
        val standard = resolveFullScreenControlsLayout(screenWidthDp = 412, screenHeightDp = 915, fontScale = 1.0f)
        assertFalse(standard.horizontalActionContent)
        assertTrue(standard.showTopLabels)
        assertTrue(standard.showBottomLabels)
        assertFalse(standard.compactTopBackgroundLabel)

        // Narrow 320dp portrait phone at 125% text keeps top & bottom labels legible with compact Bg label
        val narrow125 = resolveFullScreenControlsLayout(screenWidthDp = 320, screenHeightDp = 640, fontScale = 1.25f)
        assertFalse(narrow125.horizontalActionContent)
        assertTrue(narrow125.showTopLabels)
        assertTrue(narrow125.showBottomLabels)
        assertTrue(narrow125.compactTopBackgroundLabel)

        // Small landscape phone switches to horizontal icon+label rows to maximize vertical room for clock digits
        val smallLandscape = resolveFullScreenControlsLayout(screenWidthDp = 640, screenHeightDp = 360, fontScale = 1.25f)
        assertTrue(smallLandscape.horizontalActionContent)
        assertTrue(smallLandscape.showTopLabels)
        assertTrue(smallLandscape.showBottomLabels)
        assertFalse(smallLandscape.compactTopBackgroundLabel)

        // Very large text on narrow portrait hides top labels cleanly while keeping icons & switch semantics
        val narrow150 = resolveFullScreenControlsLayout(screenWidthDp = 320, screenHeightDp = 568, fontScale = 1.5f)
        assertFalse(narrow150.horizontalActionContent)
        assertFalse(narrow150.showTopLabels)
        assertTrue(narrow150.showBottomLabels)
    }
}
