package com.studytimer.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.studytimer.app.R
import com.studytimer.app.domain.model.AccentPalette
import com.studytimer.app.domain.model.ClockBackgroundStyle
import com.studytimer.app.domain.model.ClockFontStyle
import com.studytimer.app.domain.model.ThemeMode

/**
 * Bundled SIL Open Font License 1.1 static clock display families (API 26–35 safe, zero network).
 */
val ReadingRoomClockFontFamily = FontFamily(
    Font(R.font.stix_two_text_regular, FontWeight.Normal),
    Font(R.font.stix_two_text_medium, FontWeight.Medium),
    Font(R.font.stix_two_text_semibold, FontWeight.SemiBold),
)

val PrecisionMonoClockFontFamily = FontFamily(
    Font(R.font.liberation_mono_regular, FontWeight.Normal),
    Font(R.font.liberation_mono_bold, FontWeight.Bold),
)

val ModernSansClockFontFamily = FontFamily(
    Font(R.font.cantarell_regular, FontWeight.Normal),
    Font(R.font.cantarell_bold, FontWeight.Bold),
)

val SoftGeometricClockFontFamily = FontFamily(
    Font(R.font.comfortaa_regular, FontWeight.Normal),
    Font(R.font.comfortaa_semibold, FontWeight.SemiBold),
)

fun clockFontFamilyFor(style: ClockFontStyle): FontFamily = when (style) {
    ClockFontStyle.EDITORIAL_SERIF -> ReadingRoomClockFontFamily
    ClockFontStyle.PRECISION_MONO -> PrecisionMonoClockFontFamily
    ClockFontStyle.MODERN_SANS -> ModernSansClockFontFamily
    ClockFontStyle.SOFT_GEOMETRIC -> SoftGeometricClockFontFamily
    ClockFontStyle.BOOK_BOLD -> FontFamily(Font(R.font.liberation_serif_bold))
    ClockFontStyle.TALL_SANS -> FontFamily(Font(R.font.noto_sans_condensed_bold))
    ClockFontStyle.TERMINAL -> FontFamily(Font(R.font.hack_regular))
    ClockFontStyle.HANDWRITTEN -> FontFamily.Cursive
}

@Immutable
data class ClockSurfaceSpec(
    val background: Color,
    val backgroundBottom: Color,
    val primaryText: Color,
    val mutedText: Color,
    val swatchBorder: Color,
    val scrimColor: Color,
)

@Composable
@ReadOnlyComposable
fun clockSurfaceSpecFor(style: ClockBackgroundStyle): ClockSurfaceSpec = when (style) {
    ClockBackgroundStyle.WARM_INK -> ClockSurfaceSpec(
        background = StudyColors.Canvas,
        backgroundBottom = StudyColors.Canvas,
        primaryText = StudyColors.TextPrimary,
        mutedText = StudyColors.TextSecondary,
        swatchBorder = StudyColors.BorderSubtle,
        scrimColor = Color.Transparent,
    )

    ClockBackgroundStyle.PURE_BLACK -> ClockSurfaceSpec(
        background = Color(0xFF000000),
        backgroundBottom = Color(0xFF000000),
        primaryText = Color(0xFFF3EFE6),
        mutedText = Color(0xFFA1988B),
        swatchBorder = Color(0xFF3A3631),
        scrimColor = Color.Transparent,
    )

    ClockBackgroundStyle.PURE_WHITE -> ClockSurfaceSpec(
        background = Color.White,
        backgroundBottom = Color.White,
        primaryText = Color(0xFF161616),
        mutedText = Color(0xFF565656),
        swatchBorder = Color(0xFF696969),
        scrimColor = Color.Transparent,
    )

    ClockBackgroundStyle.IVORY -> ClockSurfaceSpec(
        background = Color(0xFFFFF9EB),
        backgroundBottom = Color(0xFFF0E4CF),
        primaryText = Color(0xFF282017),
        mutedText = Color(0xFF594B3B),
        swatchBorder = Color(0xFF7B6752),
        scrimColor = Color.Transparent,
    )

    ClockBackgroundStyle.DEEP_ESPRESSO -> ClockSurfaceSpec(
        background = Color(0xFF1F1813),
        backgroundBottom = Color(0xFF120E0B),
        primaryText = Color(0xFFF5EFE4),
        mutedText = Color(0xFFB8AEA0),
        swatchBorder = Color(0xFF473A30),
        scrimColor = Color.Transparent,
    )

    ClockBackgroundStyle.MIDNIGHT_STUDY -> ClockSurfaceSpec(
        background = Color(0xFF111A2B),
        backgroundBottom = Color(0xFF090E18),
        primaryText = Color(0xFFEEF2F7),
        mutedText = Color(0xFF9FAEC2),
        swatchBorder = Color(0xFF2B3B54),
        scrimColor = Color.Transparent,
    )

    ClockBackgroundStyle.FOREST_ARCHIVE -> ClockSurfaceSpec(
        background = Color(0xFF121F19),
        backgroundBottom = Color(0xFF0A110E),
        primaryText = Color(0xFFECF2EC),
        mutedText = Color(0xFF9EB4A7),
        swatchBorder = Color(0xFF2A3E34),
        scrimColor = Color.Transparent,
    )

    ClockBackgroundStyle.CUSTOM_PHOTO -> ClockSurfaceSpec(
        background = Color(0xFF11100E),
        backgroundBottom = Color(0xFF11100E),
        primaryText = Color(0xFFF5F2EB),
        mutedText = Color(0xFFD1C9BC),
        swatchBorder = Color(0xFF4B443C),
        scrimColor = Color(0x94000000),
    )
}

@Immutable
data class StudyPalette(
    val isDark: Boolean,
    val canvas: Color,
    val fullScreenBlack: Color,
    val fullScreenOnBlackPrimary: Color,
    val fullScreenOnBlackMuted: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val surfaceMuted: Color,
    val borderSubtle: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val focusAccent: Color,
    val onFocusAccent: Color,
    val focusAccentDim: Color,
    val breakAccent: Color,
    val onBreakAccent: Color,
    val breakAccentDim: Color,
    val warningAccent: Color,
    val onWarningAccent: Color,
    val warningAccentDim: Color,
    val dangerAccent: Color,
    val onDangerAccent: Color,
)

fun accentPreviewColor(palette: AccentPalette, isDark: Boolean): Color = when (palette) {
    AccentPalette.AMBER -> if (isDark) Color(0xFFE0A458) else Color(0xFF9A5B13)
    AccentPalette.TERRACOTTA -> if (isDark) Color(0xFFE3896B) else Color(0xFFA84428)
    AccentPalette.SAGE -> if (isDark) Color(0xFF89BE97) else Color(0xFF2F6A46)
    AccentPalette.EMERALD -> if (isDark) Color(0xFF56C798) else Color(0xFF1F6E57)
    AccentPalette.INDIGO -> if (isDark) Color(0xFF8FA6FF) else Color(0xFF3B55B5)
    AccentPalette.SLATE -> if (isDark) Color(0xFF8BB5D8) else Color(0xFF295B82)
    AccentPalette.PLUM -> if (isDark) Color(0xFFC59BE6) else Color(0xFF6F3C96)
    AccentPalette.ROSE -> if (isDark) Color(0xFFF08595) else Color(0xFFA62646)
}

fun buildStudyPalette(
    isDark: Boolean,
    accent: AccentPalette,
): StudyPalette = if (isDark) {
    val (focus, onFocus, focusDim) = when (accent) {
        AccentPalette.AMBER -> Triple(Color(0xFFE0A458), Color(0xFF1B1307), Color(0xFF342717))
        AccentPalette.TERRACOTTA -> Triple(Color(0xFFE3896B), Color(0xFF261009), Color(0xFF392119))
        AccentPalette.SAGE -> Triple(Color(0xFF89BE97), Color(0xFF0C2113), Color(0xFF1D3023))
        AccentPalette.EMERALD -> Triple(Color(0xFF56C798), Color(0xFF082117), Color(0xFF173328))
        AccentPalette.INDIGO -> Triple(Color(0xFF8FA6FF), Color(0xFF0D1329), Color(0xFF212945))
        AccentPalette.SLATE -> Triple(Color(0xFF8BB5D8), Color(0xFF0B1B28), Color(0xFF1D2B38))
        AccentPalette.PLUM -> Triple(Color(0xFFC59BE6), Color(0xFF1F0E2E), Color(0xFF2F213B))
        AccentPalette.ROSE -> Triple(Color(0xFFF08595), Color(0xFF2A0C12), Color(0xFF3A1E24))
    }
    // Keep Break visually distinct from Focus even when green accents are active.
    val (brk, onBrk, brkDim) = if (accent == AccentPalette.EMERALD || accent == AccentPalette.SAGE) {
        Triple(Color(0xFF74B8D8), Color(0xFF091E2A), Color(0xFF172F3D))
    } else {
        Triple(Color(0xFF7FB68E), Color(0xFF0D2013), Color(0xFF1B2E21))
    }
    val (warn, onWarn, warnDim) = if (accent == AccentPalette.AMBER || accent == AccentPalette.TERRACOTTA) {
        Triple(Color(0xFF93B7DF), Color(0xFF0B1C2D), Color(0xFF1C2B3B))
    } else {
        Triple(Color(0xFFE0A458), Color(0xFF1B1307), Color(0xFF342717))
    }
    StudyPalette(
        isDark = true,
        canvas = Color(0xFF11100E),
        fullScreenBlack = Color(0xFF000000),
        fullScreenOnBlackPrimary = Color(0xFFF3EFE6),
        fullScreenOnBlackMuted = Color(0xFFA1988B),
        surface = Color(0xFF191714),
        surfaceElevated = Color(0xFF23201C),
        surfaceMuted = Color(0xFF2D2924),
        borderSubtle = Color(0xFF35302A),
        textPrimary = Color(0xFFF3EFE6),
        textSecondary = Color(0xFFB8B0A3),
        textMuted = Color(0xFFA1988B),
        focusAccent = focus,
        onFocusAccent = onFocus,
        focusAccentDim = focusDim,
        breakAccent = brk,
        onBreakAccent = onBrk,
        breakAccentDim = brkDim,
        warningAccent = warn,
        onWarningAccent = onWarn,
        warningAccentDim = warnDim,
        dangerAccent = Color(0xFFE87A72),
        onDangerAccent = Color(0xFF290D0B),
    )
} else {
    val (focus, onFocus, focusDim) = when (accent) {
        AccentPalette.AMBER -> Triple(Color(0xFF9A5B13), Color(0xFFFFFFFF), Color(0xFFF4E4CC))
        AccentPalette.TERRACOTTA -> Triple(Color(0xFFA84428), Color(0xFFFFFFFF), Color(0xFFF7E0D8))
        AccentPalette.SAGE -> Triple(Color(0xFF2F6A46), Color(0xFFFFFFFF), Color(0xFFDCEEE2))
        AccentPalette.EMERALD -> Triple(Color(0xFF1F6E57), Color(0xFFFFFFFF), Color(0xFFD9EFE7))
        AccentPalette.INDIGO -> Triple(Color(0xFF3B55B5), Color(0xFFFFFFFF), Color(0xFFE2E8FA))
        AccentPalette.SLATE -> Triple(Color(0xFF295B82), Color(0xFFFFFFFF), Color(0xFFDCEAF5))
        AccentPalette.PLUM -> Triple(Color(0xFF6F3C96), Color(0xFFFFFFFF), Color(0xFFECE1F5))
        AccentPalette.ROSE -> Triple(Color(0xFFA62646), Color(0xFFFFFFFF), Color(0xFFF9DFE6))
    }
    val (brk, onBrk, brkDim) = if (accent == AccentPalette.EMERALD || accent == AccentPalette.SAGE) {
        Triple(Color(0xFF1E5F8A), Color(0xFFFFFFFF), Color(0xFFDAECF8))
    } else {
        Triple(Color(0xFF2E6A47), Color(0xFFFFFFFF), Color(0xFFDCEEE2))
    }
    val (warn, onWarn, warnDim) = if (accent == AccentPalette.AMBER || accent == AccentPalette.TERRACOTTA) {
        Triple(Color(0xFF2C5B8C), Color(0xFFFFFFFF), Color(0xFFDEEAF6))
    } else {
        Triple(Color(0xFF9A5B13), Color(0xFFFFFFFF), Color(0xFFF4E4CC))
    }
    StudyPalette(
        isDark = false,
        canvas = Color(0xFFF6F1E7),
        fullScreenBlack = Color(0xFF11100E),
        fullScreenOnBlackPrimary = Color(0xFFF3EFE6),
        fullScreenOnBlackMuted = Color(0xFFA1988B),
        surface = Color(0xFFFBF8F2),
        surfaceElevated = Color(0xFFEFE8DC),
        surfaceMuted = Color(0xFFE5DDD0),
        borderSubtle = Color(0xFFD8CFC0),
        textPrimary = Color(0xFF1D1A16),
        textSecondary = Color(0xFF4D463D),
        textMuted = Color(0xFF5D554B),
        focusAccent = focus,
        onFocusAccent = onFocus,
        focusAccentDim = focusDim,
        breakAccent = brk,
        onBreakAccent = onBrk,
        breakAccentDim = brkDim,
        warningAccent = warn,
        onWarningAccent = onWarn,
        warningAccentDim = warnDim,
        dangerAccent = Color(0xFFB82924),
        onDangerAccent = Color(0xFFFFFFFF),
    )
}

private val LocalStudyPalette = staticCompositionLocalOf {
    buildStudyPalette(isDark = true, accent = AccentPalette.ROSE)
}

object StudyColors {
    val Canvas: Color @Composable @ReadOnlyComposable get() = LocalStudyPalette.current.canvas
    val FullScreenBlack: Color @Composable @ReadOnlyComposable get() = LocalStudyPalette.current.fullScreenBlack
    val FullScreenOnBlackPrimary: Color @Composable @ReadOnlyComposable get() = LocalStudyPalette.current.fullScreenOnBlackPrimary
    val FullScreenOnBlackMuted: Color @Composable @ReadOnlyComposable get() = LocalStudyPalette.current.fullScreenOnBlackMuted
    val Surface: Color @Composable @ReadOnlyComposable get() = LocalStudyPalette.current.surface
    val SurfaceElevated: Color @Composable @ReadOnlyComposable get() = LocalStudyPalette.current.surfaceElevated
    val SurfaceMuted: Color @Composable @ReadOnlyComposable get() = LocalStudyPalette.current.surfaceMuted
    val BorderSubtle: Color @Composable @ReadOnlyComposable get() = LocalStudyPalette.current.borderSubtle

    val TextPrimary: Color @Composable @ReadOnlyComposable get() = LocalStudyPalette.current.textPrimary
    val TextSecondary: Color @Composable @ReadOnlyComposable get() = LocalStudyPalette.current.textSecondary
    val TextMuted: Color @Composable @ReadOnlyComposable get() = LocalStudyPalette.current.textMuted

    val FocusAccent: Color @Composable @ReadOnlyComposable get() = LocalStudyPalette.current.focusAccent
    val OnFocusAccent: Color @Composable @ReadOnlyComposable get() = LocalStudyPalette.current.onFocusAccent
    val FocusAccentDim: Color @Composable @ReadOnlyComposable get() = LocalStudyPalette.current.focusAccentDim

    val BreakAccent: Color @Composable @ReadOnlyComposable get() = LocalStudyPalette.current.breakAccent
    val OnBreakAccent: Color @Composable @ReadOnlyComposable get() = LocalStudyPalette.current.onBreakAccent
    val BreakAccentDim: Color @Composable @ReadOnlyComposable get() = LocalStudyPalette.current.breakAccentDim

    val WarningAccent: Color @Composable @ReadOnlyComposable get() = LocalStudyPalette.current.warningAccent
    val OnWarningAccent: Color @Composable @ReadOnlyComposable get() = LocalStudyPalette.current.onWarningAccent
    val WarningAccentDim: Color @Composable @ReadOnlyComposable get() = LocalStudyPalette.current.warningAccentDim

    val DangerAccent: Color @Composable @ReadOnlyComposable get() = LocalStudyPalette.current.dangerAccent
    val OnDangerAccent: Color @Composable @ReadOnlyComposable get() = LocalStudyPalette.current.onDangerAccent

    val IsDark: Boolean @Composable @ReadOnlyComposable get() = LocalStudyPalette.current.isDark
}

private val StudyTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = ReadingRoomClockFontFamily,
        fontSize = 72.sp,
        lineHeight = 78.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = (-1.0).sp,
        fontFeatureSettings = "tnum",
    ),
    headlineSmall = TextStyle(
        fontFamily = ReadingRoomClockFontFamily,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        fontWeight = FontWeight.Medium,
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Medium,
    ),
)

@Composable
fun StudyTimerTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    accentPalette: AccentPalette = AccentPalette.ROSE,
    content: @Composable () -> Unit,
) {
    val isDark = themeMode.resolvesToDark(isSystemInDarkTheme())
    val palette = buildStudyPalette(isDark = isDark, accent = accentPalette)
    val colorScheme = if (isDark) {
        darkColorScheme(
            primary = palette.focusAccent,
            onPrimary = palette.onFocusAccent,
            primaryContainer = palette.focusAccentDim,
            onPrimaryContainer = palette.textPrimary,
            secondary = palette.breakAccent,
            onSecondary = palette.onBreakAccent,
            secondaryContainer = palette.breakAccentDim,
            onSecondaryContainer = palette.textPrimary,
            tertiary = palette.warningAccent,
            onTertiary = palette.onWarningAccent,
            background = palette.canvas,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceElevated,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.borderSubtle,
            error = palette.dangerAccent,
            onError = palette.onDangerAccent,
        )
    } else {
        lightColorScheme(
            primary = palette.focusAccent,
            onPrimary = palette.onFocusAccent,
            primaryContainer = palette.focusAccentDim,
            onPrimaryContainer = palette.textPrimary,
            secondary = palette.breakAccent,
            onSecondary = palette.onBreakAccent,
            secondaryContainer = palette.breakAccentDim,
            onSecondaryContainer = palette.textPrimary,
            tertiary = palette.warningAccent,
            onTertiary = palette.onWarningAccent,
            background = palette.canvas,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceElevated,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.borderSubtle,
            error = palette.dangerAccent,
            onError = palette.onDangerAccent,
        )
    }

    CompositionLocalProvider(LocalStudyPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = StudyTypography,
            content = content,
        )
    }
}
