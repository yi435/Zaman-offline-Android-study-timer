package com.studytimer.app.ui.focus

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studytimer.app.data.os.ClockBackgroundStorage
import com.studytimer.app.data.os.ClockAnimation
import com.studytimer.app.data.repository.SubjectMutationResult
import com.studytimer.app.domain.model.ClockBackgroundFraming
import com.studytimer.app.domain.model.ClockBackgroundStyle
import com.studytimer.app.domain.model.ClockFontStyle
import com.studytimer.app.domain.model.computeClockNumeralSizeSp
import com.studytimer.app.domain.model.resolveEffectiveClockBackground
import com.studytimer.app.domain.model.resolveFullScreenControlsLayout
import com.studytimer.app.domain.model.CompletionDraft
import com.studytimer.app.domain.model.CompletionStatus
import com.studytimer.app.domain.model.RecoveryNotice
import com.studytimer.app.domain.model.Subject
import com.studytimer.app.domain.model.TimerMode
import com.studytimer.app.domain.model.TimerPhase
import com.studytimer.app.domain.model.CountdownPreset
import com.studytimer.app.domain.model.PomodoroPreset
import com.studytimer.app.domain.model.PomodoroTiming
import com.studytimer.app.domain.model.TimerStatus
import com.studytimer.app.domain.timer.TimerActionTarget
import com.studytimer.app.domain.timer.TimerDisplayState
import com.studytimer.app.domain.validation.CountdownPresetValidationResult
import com.studytimer.app.domain.validation.PomodoroPresetValidationResult
import com.studytimer.app.ui.theme.StudyColors
import com.studytimer.app.ui.theme.clockFontFamilyFor
import com.studytimer.app.ui.theme.clockSurfaceSpecFor
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FocusScreen(
    uiState: FocusUiState,
    isFullScreen: Boolean,
    isInPipMode: Boolean = false,
    onToggleFullScreen: (Boolean) -> Unit,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onReset: () -> Unit,
    onFinishEarly: (TimerActionTarget?) -> Unit,
    onFinishAndSave: (TimerActionTarget?) -> Unit,
    onOpenDraftEditor: (completionId: String) -> Unit,
    onDismissDraftEditor: () -> Unit,
    onCreateSubjectInline: (rawName: String, onResult: (SubjectMutationResult) -> Unit) -> Unit,
    onSetClockFontStyle: (ClockFontStyle) -> Unit,
    onSetClockBackgroundStyle: (ClockBackgroundStyle) -> Unit,
    onSetKeepScreenOn: (Boolean) -> Unit,
    onCustomBackgroundSaved: suspend (Context, File, ClockBackgroundFraming) -> Boolean,
    onCustomBackgroundRemoved: suspend (Context) -> Boolean,
    onSkipPhase: () -> Unit,
    onStopCycle: () -> Unit,
    onSelectMode: (TimerMode) -> Unit,
    onSelectPomodoroPreset: (String?) -> Unit,
    onSelectCountdownPreset: (String?) -> Unit,
    onStartOpenBreak: (Int) -> Unit,
    onClearOneSessionOverride: () -> Unit,
    onSaveInlinePomodoro: (
        scope: InlineEditScope,
        presetNameText: String,
        focusText: String,
        shortBreakText: String,
        longBreakText: String,
        intervalText: String,
        onResult: (errorSummary: String?) -> Unit,
    ) -> Unit,
    onSaveInlineCountdown: (
        scope: InlineEditScope,
        presetNameText: String,
        countdownMinutesText: String,
        onResult: (errorSummary: String?) -> Unit,
    ) -> Unit,
    onCreatePomodoroPreset: (
        rawName: String,
        focusText: String,
        shortBreakText: String,
        longBreakText: String,
        intervalText: String,
        onResult: (PomodoroPresetValidationResult) -> Unit,
    ) -> Unit,
    onUpdatePomodoroPreset: (
        presetId: String,
        rawName: String,
        focusText: String,
        shortBreakText: String,
        longBreakText: String,
        intervalText: String,
        onResult: (PomodoroPresetValidationResult) -> Unit,
    ) -> Unit,
    onDeletePomodoroPreset: (String) -> Unit,
    onResetBasePomodoroToClassic: () -> Unit,
    onCreateCountdownPreset: (
        rawName: String,
        countdownMinutesText: String,
        onResult: (CountdownPresetValidationResult) -> Unit,
    ) -> Unit,
    onUpdateCountdownPreset: (
        presetId: String,
        rawName: String,
        countdownMinutesText: String,
        onResult: (CountdownPresetValidationResult) -> Unit,
    ) -> Unit,
    onDeleteCountdownPreset: (String) -> Unit,
    onResetBaseCountdownToClassic: () -> Unit,
    onDismissRecoveryNotice: () -> Unit,
    onDismissExactAlarmBanner: () -> Unit,
    onSaveDraft: (completionId: String, subjectId: String?, topic: String, notes: String) -> Unit,
    onDiscardDraft: (completionId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val display = uiState.display
    val isBreakPhase = display.phase == TimerPhase.SHORT_BREAK || display.phase == TimerPhase.LONG_BREAK
    val isOpenEndedBreak = display.mode == TimerMode.STOPWATCH && display.phase == TimerPhase.SHORT_BREAK
    val isCountUpDisplay = display.phase == TimerPhase.STOPWATCH

    val accent = when {
        isBreakPhase -> StudyColors.BreakAccent
        display.status == TimerStatus.PAUSED -> StudyColors.WarningAccent
        else -> StudyColors.FocusAccent
    }
    val onAccent = when {
        isBreakPhase -> StudyColors.OnBreakAccent
        display.status == TimerStatus.PAUSED -> StudyColors.OnWarningAccent
        else -> StudyColors.OnFocusAccent
    }

    var showDraftInbox by rememberSaveable { mutableStateOf(false) }
    val editorDraft = uiState.activeEditorDraft

    var showInlinePomodoroSheet by remember { mutableStateOf(false) }
    var showInlineCountdownSheet by remember { mutableStateOf(false) }
    var showOpenBreakPicker by remember { mutableStateOf(false) }
    var showCreatePomodoroPreset by remember { mutableStateOf(false) }
    var editingPomodoroPreset by remember { mutableStateOf<PomodoroPreset?>(null) }
    var deletingPomodoroPreset by remember { mutableStateOf<PomodoroPreset?>(null) }
    var showCreateCountdownPreset by remember { mutableStateOf(false) }
    var editingCountdownPreset by remember { mutableStateOf<CountdownPreset?>(null) }
    var deletingCountdownPreset by remember { mutableStateOf<CountdownPreset?>(null) }

    val isCompactWidth = LocalConfiguration.current.screenWidthDp < 360
    val isTimerActive = display.status != TimerStatus.IDLE
    val appearance = uiState.appearance
    val onQuickPause = if (appearance.quickPauseEnabled) {
        when (display.status) {
            TimerStatus.RUNNING -> onPause
            TimerStatus.PAUSED -> onResume
            TimerStatus.IDLE -> null
        }
    } else {
        null
    }
    val quickPauseLabel = if (display.status == TimerStatus.PAUSED) "Resume timer" else "Pause timer"
    val formattedTime = formatDuration(display.displayMs, countUp = isCountUpDisplay)
    val clockFontFamily = clockFontFamilyFor(appearance.clockFontStyle)

    LaunchedEffect(isTimerActive) {
        if (isTimerActive) {
            showInlinePomodoroSheet = false
            showInlineCountdownSheet = false
            showCreatePomodoroPreset = false
            editingPomodoroPreset = null
            deletingPomodoroPreset = null
            showCreateCountdownPreset = false
            editingCountdownPreset = null
            deletingCountdownPreset = null
        }
    }

    if (isInPipMode) {
        PipClockView(
            formattedTime = formattedTime,
            display = display,
            isBreakPhase = isBreakPhase,
            isOpenEndedBreak = isOpenEndedBreak,
            clockFontStyle = appearance.clockFontStyle,
            clockFontFamily = clockFontFamily,
            accent = accent,
        )
        return
    }

    if (isFullScreen) {
        FullScreenClockView(
            formattedTime = formattedTime,
            uiState = uiState,
            isBreakPhase = isBreakPhase,
            isOpenEndedBreak = isOpenEndedBreak,
            isCompactWidth = isCompactWidth,
            accent = accent,
            onAccent = onAccent,
            onSetClockFontStyle = onSetClockFontStyle,
            onSetClockBackgroundStyle = onSetClockBackgroundStyle,
            onSetKeepScreenOn = onSetKeepScreenOn,
            onCustomBackgroundSaved = onCustomBackgroundSaved,
            onCustomBackgroundRemoved = onCustomBackgroundRemoved,
            onExitFullScreen = { onToggleFullScreen(false) },
            onQuickPause = onQuickPause,
            quickPauseLabel = quickPauseLabel,
            onStart = onStart,
            onPause = onPause,
            onResume = onResume,
            onFinishEarly = { onFinishEarly(uiState.actionTarget) },
            onFinishAndSave = { onFinishAndSave(uiState.actionTarget) },
            onSkipPhase = onSkipPhase,
            onOpenBreakPicker = { showOpenBreakPicker = true },
        )
    } else {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(StudyColors.Canvas),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Top utility row: labeled Drafts bell with live count + Full-screen toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    DraftInboxBellButton(
                        draftCount = uiState.pendingDrafts.size,
                        onClick = { showDraftInbox = true },
                    )
                    FullScreenEntryButton(
                        onClick = { onToggleFullScreen(true) },
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Centered quiet mode switcher (Focus · Pomodoro · Countdown)
                QuietModeRow(
                    selectedMode = display.mode,
                    enabled = uiState.isModeSwitchAllowed,
                    onSelectMode = onSelectMode,
                )

                // Quiet contextual banners (only shown when directly relevant — never on clean count-up Focus)
                if (display.recoveryNotice == RecoveryNotice.CLOCK_SKEW_PAUSED) {
                    Spacer(modifier = Modifier.height(10.dp))
                    InfoBanner(
                        icon = Icons.Rounded.WarningAmber,
                        tint = StudyColors.WarningAccent,
                        container = StudyColors.WarningAccentDim,
                        text = "Device clock shifted after reboot. Timer paused safely.",
                        actionLabel = "Dismiss",
                        onAction = onDismissRecoveryNotice,
                    )
                }

                val needsAlarmPrecision = display.mode != TimerMode.STOPWATCH || isOpenEndedBreak
                if (needsAlarmPrecision && !uiState.exactAlarmGranted && !uiState.exactAlarmBannerDismissed) {
                    Spacer(modifier = Modifier.height(10.dp))
                    InfoBanner(
                        icon = Icons.Rounded.NotificationsActive,
                        tint = StudyColors.FocusAccent,
                        container = StudyColors.FocusAccentDim,
                        text = "Background alarms are inexact. Allow exact alarms for on-time alerts.",
                        actionLabel = "Allow",
                        onAction = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                                    data = Uri.parse("package:${context.packageName}")
                                }
                                runCatching { context.startActivity(intent) }
                            }
                        },
                        onDismiss = onDismissExactAlarmBanner,
                    )
                }



                Spacer(modifier = Modifier.weight(1f, fill = true))
                Spacer(modifier = Modifier.height(20.dp))

                // Quiet phase eyebrow (omitted on fresh idle open-ended Focus for calm emptiness)
                val showEyebrow = display.mode != TimerMode.STOPWATCH ||
                    display.status != TimerStatus.IDLE ||
                    isOpenEndedBreak
                if (showEyebrow) {
                    ReadingRoomPhaseEyebrow(
                        display = display,
                        isOpenEndedBreak = isOpenEndedBreak,
                        accumulatedStudyMs = uiState.accumulatedStudyMs,
                        accent = accent,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }

                val onEditClock: (() -> Unit)? = when {
                    isTimerActive -> null
                    display.mode == TimerMode.POMODORO -> ({ showInlinePomodoroSheet = true })
                    display.mode == TimerMode.CUSTOM_COUNTDOWN -> ({ showInlineCountdownSheet = true })
                    else -> null
                }
                val onClockTap = onQuickPause ?: onEditClock
                val clockModifier = Modifier
                    .then(
                        if (onClockTap != null) {
                            Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .clickable(
                                    role = Role.Button,
                                    onClickLabel = if (onQuickPause != null) quickPauseLabel else "Edit timer durations",
                                    onClick = onClockTap,
                                )
                        } else {
                            Modifier
                        }
                    )
                    .padding(horizontal = 12.dp, vertical = 4.dp)

                val normalSizeSp = computeClockNumeralSizeSp(
                    formattedTime = formattedTime,
                    fontStyle = appearance.clockFontStyle,
                    isFullScreen = false,
                    isCompactWidth = isCompactWidth,
                )
                Text(
                    text = formattedTime,
                    style = MaterialTheme.typography.displayLarge.copy(
                        fontFamily = clockFontFamily,
                        fontSize = normalSizeSp.sp,
                        lineHeight = (normalSizeSp + 8).sp,
                        fontFeatureSettings = "tnum",
                    ),
                    color = if (isBreakPhase) StudyColors.BreakAccent else StudyColors.TextPrimary,
                    maxLines = 1,
                    softWrap = false,
                    modifier = clockModifier.semantics {
                        contentDescription = "Timer $formattedTime"
                    },
                )

                // Whisper-thin progress hairline ONLY for countdown / break / Pomodoro (never on count-up Focus)
                if (!isCountUpDisplay) {
                    Spacer(modifier = Modifier.height(14.dp))
                    LinearProgressIndicator(
                        progress = { display.progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .width(180.dp)
                            .height(2.5.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = accent,
                        trackColor = StudyColors.SurfaceMuted,
                        strokeCap = StrokeCap.Round,
                        drawStopIndicator = {},
                    )
                }

                // Inline editable duration pill directly on Pomodoro / Countdown screens (hidden while RUNNING/PAUSED)
                if (!isTimerActive && display.mode == TimerMode.POMODORO) {
                    Spacer(modifier = Modifier.height(18.dp))
                    val cfg = uiState.effectiveConfig
                    val sourceTag = when {
                        uiState.hasOneSessionOverride -> "This session"
                        uiState.activePomodoroPresetName != null -> uiState.activePomodoroPresetName
                        else -> "Default"
                    }
                    InlineConfigTrigger(
                        primaryText = "${cfg.focusMinutes} / ${cfg.shortBreakMinutes} / ${cfg.longBreakMinutes} min",
                        secondaryTag = sourceTag,
                        showClearOverride = uiState.hasOneSessionOverride,
                        onEditClick = { showInlinePomodoroSheet = true },
                        onClearOverride = onClearOneSessionOverride,
                    )
                } else if (!isTimerActive && display.mode == TimerMode.CUSTOM_COUNTDOWN) {
                    Spacer(modifier = Modifier.height(18.dp))
                    val sourceTag = when {
                        uiState.hasOneSessionOverride -> "This session"
                        uiState.activeCountdownPresetName != null -> uiState.activeCountdownPresetName
                        else -> "Default"
                    }
                    InlineConfigTrigger(
                        primaryText = "${uiState.customCountdownMinutes} min countdown",
                        secondaryTag = sourceTag,
                        showClearOverride = uiState.hasOneSessionOverride,
                        onEditClick = { showInlineCountdownSheet = true },
                        onClearOverride = onClearOneSessionOverride,
                    )
                }

                if (uiState.pendingPolicyAppliesNextPhase) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Active segment keeps its duration; edits apply on the next phase.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = StudyColors.TextMuted,
                        textAlign = TextAlign.Center,
                    )
                }

                Spacer(modifier = Modifier.weight(1.15f, fill = true))
                Spacer(modifier = Modifier.height(24.dp))

                // Calm, brief primary & secondary session controls
                FocusActionControls(
                    uiState = uiState,
                    isBreakPhase = isBreakPhase,
                    isOpenEndedBreak = isOpenEndedBreak,
                    accent = accent,
                    onAccent = onAccent,
                    onStart = onStart,
                    onPause = onPause,
                    onResume = onResume,
                    onReset = onReset,
                    onFinishEarly = { onFinishEarly(uiState.actionTarget) },
                    onFinishAndSave = { onFinishAndSave(uiState.actionTarget) },
                    onSkipPhase = onSkipPhase,
                    onStopCycle = onStopCycle,
                    onOpenBreakPicker = { showOpenBreakPicker = true },
                )

                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    // Inline Pomodoro editor sheet (one-session vs saved preset/default choice)
    if (showInlinePomodoroSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showInlinePomodoroSheet = false },
            sheetState = sheetState,
            containerColor = StudyColors.Surface,
            contentColor = StudyColors.TextPrimary,
        ) {
            InlinePomodoroEditorSheet(
                uiState = uiState,
                onSelectPreset = { id ->
                    onSelectPomodoroPreset(id)
                    showInlinePomodoroSheet = false
                },
                onCreateNewPreset = { showCreatePomodoroPreset = true },
                onEditPreset = { preset -> editingPomodoroPreset = preset },
                onDeletePreset = { preset -> deletingPomodoroPreset = preset },
                onResetBaseToClassic = {
                    onResetBasePomodoroToClassic()
                    showInlinePomodoroSheet = false
                },
                onSave = { scope, presetName, focusTxt, shortTxt, longTxt, intervalTxt, onErr ->
                    onSaveInlinePomodoro(scope, presetName, focusTxt, shortTxt, longTxt, intervalTxt) { err ->
                        if (err == null) {
                            showInlinePomodoroSheet = false
                        } else {
                            onErr(err)
                        }
                    }
                },
                onDismiss = { showInlinePomodoroSheet = false },
            )
        }
    }

    // Inline Countdown editor sheet (Countdown-only presets & defaults)
    if (showInlineCountdownSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showInlineCountdownSheet = false },
            sheetState = sheetState,
            containerColor = StudyColors.Surface,
            contentColor = StudyColors.TextPrimary,
        ) {
            InlineCountdownEditorSheet(
                uiState = uiState,
                onSelectPreset = { id ->
                    onSelectCountdownPreset(id)
                    showInlineCountdownSheet = false
                },
                onCreateNewPreset = { showCreateCountdownPreset = true },
                onEditPreset = { preset -> editingCountdownPreset = preset },
                onDeletePreset = { preset -> deletingCountdownPreset = preset },
                onResetBaseToClassic = {
                    onResetBaseCountdownToClassic()
                    showInlineCountdownSheet = false
                },
                onSave = { scope, presetName, minutesText, onErr ->
                    onSaveInlineCountdown(scope, presetName, minutesText) { err ->
                        if (err == null) {
                            showInlineCountdownSheet = false
                        } else {
                            onErr(err)
                        }
                    }
                },
                onDismiss = { showInlineCountdownSheet = false },
            )
        }
    }

    if (showCreatePomodoroPreset) {
        PomodoroPresetEditorDialog(
            title = "New Pomodoro Preset",
            initialName = "",
            initialTiming = uiState.effectiveConfig.pomodoroTiming,
            onDismiss = { showCreatePomodoroPreset = false },
            onSubmit = { name, focusTxt, shortTxt, longTxt, intervalTxt, onRes ->
                onCreatePomodoroPreset(name, focusTxt, shortTxt, longTxt, intervalTxt) { res ->
                    onRes(res)
                    if (res is PomodoroPresetValidationResult.Valid) {
                        showCreatePomodoroPreset = false
                    }
                }
            },
        )
    }

    editingPomodoroPreset?.let { preset ->
        PomodoroPresetEditorDialog(
            title = "Edit Pomodoro Preset",
            initialName = preset.name,
            initialTiming = preset.timing,
            onDismiss = { editingPomodoroPreset = null },
            onSubmit = { name, focusTxt, shortTxt, longTxt, intervalTxt, onRes ->
                onUpdatePomodoroPreset(preset.id, name, focusTxt, shortTxt, longTxt, intervalTxt) { res ->
                    onRes(res)
                    if (res is PomodoroPresetValidationResult.Valid) {
                        editingPomodoroPreset = null
                    }
                }
            },
        )
    }

    deletingPomodoroPreset?.let { preset ->
        AlertDialog(
            onDismissRequest = { deletingPomodoroPreset = null },
            containerColor = StudyColors.Surface,
            titleContentColor = StudyColors.TextPrimary,
            textContentColor = StudyColors.TextSecondary,
            title = { Text("Delete Pomodoro preset?") },
            text = {
                Text("Delete \"${preset.name}\"? Your Default Pomodoro timing and Countdown presets remain intact.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeletePomodoroPreset(preset.id)
                        deletingPomodoroPreset = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StudyColors.DangerAccent,
                        contentColor = StudyColors.OnDangerAccent,
                    ),
                ) {
                    Text("Delete", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingPomodoroPreset = null }) {
                    Text("Cancel", color = StudyColors.TextSecondary)
                }
            },
        )
    }

    if (showCreateCountdownPreset) {
        CountdownPresetEditorDialog(
            title = "New Countdown Preset",
            initialName = "",
            initialMinutes = uiState.customCountdownMinutes,
            onDismiss = { showCreateCountdownPreset = false },
            onSubmit = { name, minsTxt, onRes ->
                onCreateCountdownPreset(name, minsTxt) { res ->
                    onRes(res)
                    if (res is CountdownPresetValidationResult.Valid) {
                        showCreateCountdownPreset = false
                    }
                }
            },
        )
    }

    editingCountdownPreset?.let { preset ->
        CountdownPresetEditorDialog(
            title = "Edit Countdown Preset",
            initialName = preset.name,
            initialMinutes = preset.minutes,
            onDismiss = { editingCountdownPreset = null },
            onSubmit = { name, minsTxt, onRes ->
                onUpdateCountdownPreset(preset.id, name, minsTxt) { res ->
                    onRes(res)
                    if (res is CountdownPresetValidationResult.Valid) {
                        editingCountdownPreset = null
                    }
                }
            },
        )
    }

    deletingCountdownPreset?.let { preset ->
        AlertDialog(
            onDismissRequest = { deletingCountdownPreset = null },
            containerColor = StudyColors.Surface,
            titleContentColor = StudyColors.TextPrimary,
            textContentColor = StudyColors.TextSecondary,
            title = { Text("Delete Countdown preset?") },
            text = {
                Text("Delete \"${preset.name}\"? Your Default Countdown duration and Pomodoro presets remain intact.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteCountdownPreset(preset.id)
                        deletingCountdownPreset = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StudyColors.DangerAccent,
                        contentColor = StudyColors.OnDangerAccent,
                    ),
                ) {
                    Text("Delete", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingCountdownPreset = null }) {
                    Text("Cancel", color = StudyColors.TextSecondary)
                }
            },
        )
    }

    // Open-ended Focus manual timed break picker sheet
    if (showOpenBreakPicker) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showOpenBreakPicker = false },
            sheetState = sheetState,
            containerColor = StudyColors.Surface,
            contentColor = StudyColors.TextPrimary,
        ) {
            OpenBreakPickerSheet(
                defaultBreakMinutes = uiState.effectiveConfig.shortBreakMinutes,
                onStartBreak = { mins ->
                    showOpenBreakPicker = false
                    onStartOpenBreak(mins)
                },
                onDismiss = { showOpenBreakPicker = false },
            )
        }
    }

    // Opt-in Draft Inbox sheet (opened from the labeled Drafts bell)
    if (showDraftInbox) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showDraftInbox = false },
            sheetState = sheetState,
            containerColor = StudyColors.Surface,
            contentColor = StudyColors.TextPrimary,
        ) {
            DraftInboxSheetContent(
                drafts = uiState.pendingDrafts,
                onOpenDraft = { completionId ->
                    showDraftInbox = false
                    onOpenDraftEditor(completionId)
                },
                onDiscardDraft = onDiscardDraft,
                onClose = { showDraftInbox = false },
            )
        }
    }

    // Opt-in Completion Draft editor sheet (ONLY opened by explicit Finish & Save or from Draft Inbox).
    // Dismissing keeps the draft persisted in the inbox.
    if (editorDraft != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = onDismissDraftEditor,
            sheetState = sheetState,
            containerColor = StudyColors.Surface,
            contentColor = StudyColors.TextPrimary,
        ) {
            CompletionDraftSheetContent(
                draft = editorDraft,
                subjects = uiState.subjects,
                lastSelectedSubjectId = uiState.lastSelectedSubjectId,
                onCreateSubjectInline = onCreateSubjectInline,
                onSave = { subjectId, topic, notes ->
                    onSaveDraft(editorDraft.completionId, subjectId, topic, notes)
                },
                onDiscard = {
                    onDiscardDraft(editorDraft.completionId)
                },
                onKeepDraft = onDismissDraftEditor,
            )
        }
    }
}

private enum class FullScreenChooser {
    NONE,
    FONT,
    BACKGROUND,
}

@Composable
private fun FullScreenEntryButton(
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = StudyColors.Surface,
        border = BorderStroke(1.dp, StudyColors.BorderSubtle),
        modifier = Modifier.semantics {
            contentDescription = "Enter full-screen clock"
        },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Fullscreen,
                contentDescription = null,
                tint = StudyColors.TextSecondary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = "Full Screen",
                style = MaterialTheme.typography.labelLarge,
                color = StudyColors.TextPrimary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun PipClockView(
    formattedTime: String,
    display: TimerDisplayState,
    isBreakPhase: Boolean,
    isOpenEndedBreak: Boolean,
    clockFontStyle: ClockFontStyle,
    clockFontFamily: FontFamily,
    accent: Color,
) {
    val phaseLabel = when {
        isOpenEndedBreak -> "Break"
        display.mode == TimerMode.STOPWATCH -> "Focus"
        display.phase == TimerPhase.FOCUS -> "Pomodoro"
        display.phase == TimerPhase.SHORT_BREAK -> "Short Break"
        display.phase == TimerPhase.LONG_BREAK -> "Long Break"
        else -> "Countdown"
    }
    val statusSuffix = if (display.status == TimerStatus.PAUSED) " · Paused" else ""
    val pipSizeSp = when {
        formattedTime.length <= 5 -> 36
        formattedTime.length <= 7 -> 30
        else -> 26
    } - if (clockFontStyle == ClockFontStyle.PRECISION_MONO) 2 else 0

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(StudyColors.Canvas)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "$phaseLabel$statusSuffix",
                style = MaterialTheme.typography.labelSmall,
                color = if (isBreakPhase) StudyColors.BreakAccent else accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = formattedTime,
                style = MaterialTheme.typography.displaySmall.copy(
                    fontFamily = clockFontFamily,
                    fontSize = pipSizeSp.sp,
                    lineHeight = (pipSizeSp + 4).sp,
                    fontFeatureSettings = "tnum",
                ),
                color = if (isBreakPhase) StudyColors.BreakAccent else StudyColors.TextPrimary,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.semantics {
                    contentDescription = "Picture-in-Picture timer $formattedTime"
                },
            )
        }
    }
}

private data class StagedClockPhoto(val file: File, val bitmap: Bitmap, val animation: ClockAnimation?)

@Composable
private fun FullScreenClockView(
    formattedTime: String,
    uiState: FocusUiState,
    isBreakPhase: Boolean,
    isOpenEndedBreak: Boolean,
    isCompactWidth: Boolean,
    accent: Color,
    onAccent: Color,
    onSetClockFontStyle: (ClockFontStyle) -> Unit,
    onSetClockBackgroundStyle: (ClockBackgroundStyle) -> Unit,
    onSetKeepScreenOn: (Boolean) -> Unit,
    onCustomBackgroundSaved: suspend (Context, File, ClockBackgroundFraming) -> Boolean,
    onCustomBackgroundRemoved: suspend (Context) -> Boolean,
    onExitFullScreen: () -> Unit,
    onQuickPause: (() -> Unit)?,
    quickPauseLabel: String,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onFinishEarly: () -> Unit,
    onFinishAndSave: () -> Unit,
    onSkipPhase: () -> Unit,
    onOpenBreakPicker: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val display = uiState.display
    val appearance = uiState.appearance
    val configuration = LocalConfiguration.current
    val shortScreen = configuration.screenHeightDp < 420
    val controlsLayout = resolveFullScreenControlsLayout(
        screenWidthDp = configuration.screenWidthDp,
        screenHeightDp = configuration.screenHeightDp,
        fontScale = configuration.fontScale,
    )

    var controlsVisible by remember { mutableStateOf(false) }
    var activeChooser by remember { mutableStateOf(FullScreenChooser.NONE) }
    var showEntryHint by remember { mutableStateOf(true) }
    var customPhotoBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var clockAnimation by remember { mutableStateOf<ClockAnimation?>(null) }
    var photoStatusError by remember { mutableStateOf<String?>(null) }
    var stagedPhoto by remember { mutableStateOf<StagedClockPhoto?>(null) }
    var loadingPhoto by remember { mutableStateOf(false) }
    var savingPhoto by remember { mutableStateOf(false) }

    val stagedFile = stagedPhoto?.file
    DisposableEffect(stagedFile) {
        onDispose { ClockBackgroundStorage.discardStagedPhoto(stagedFile) }
    }

    LaunchedEffect(appearance.hasCustomClockBackground, appearance.customClockBackgroundRevision, appearance.animateClockBackground) {
        clockAnimation = if (appearance.hasCustomClockBackground && appearance.animateClockBackground) {
            ClockBackgroundStorage.loadAnimation(context)
        } else {
            null
        }
        customPhotoBitmap = if (appearance.hasCustomClockBackground) {
            ClockBackgroundStorage.loadBitmap(context)
        } else {
            null
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !loadingPhoto && !savingPhoto) {
            photoStatusError = null
            loadingPhoto = true
            scope.launch {
                val file = runCatching { File.createTempFile("clock-preview-", ".tmp", context.cacheDir) }.getOrNull()
                try {
                    val bitmap = file?.let { ClockBackgroundStorage.stageFromUri(context, uri, it) }
                    if (file == null || bitmap == null) {
                        photoStatusError = "Choose a readable photo, or a GIF up to 4 MiB and 1024 × 1024."
                    } else {
                        val animation = if (appearance.animateClockBackground) {
                            ClockBackgroundStorage.loadAnimation(context, file)
                        } else {
                            null
                        }
                        stagedPhoto = StagedClockPhoto(file, bitmap, animation)
                    }
                } finally {
                    loadingPhoto = false
                    if (stagedPhoto?.file != file) ClockBackgroundStorage.discardStagedPhoto(file)
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        delay(2_600L)
        showEntryHint = false
    }

    // Auto-hide revealed controls while running ONLY when no style chooser is open.
    LaunchedEffect(controlsVisible, activeChooser, display.status) {
        if (controlsVisible && activeChooser == FullScreenChooser.NONE && display.status == TimerStatus.RUNNING) {
            delay(4_500L)
            controlsVisible = false
        }
    }

    val hasLoadedCustomPhoto = appearance.hasCustomClockBackground && customPhotoBitmap != null
    val effectiveBg = resolveEffectiveClockBackground(
        style = appearance.clockBackgroundStyle,
        hasCustomPhoto = hasLoadedCustomPhoto,
    )
    val surfaceSpec = clockSurfaceSpecFor(effectiveBg)
    val clockFontFamily = clockFontFamilyFor(appearance.clockFontStyle)
    val naturalClockSizeSp = computeClockNumeralSizeSp(
        formattedTime = formattedTime,
        fontStyle = appearance.clockFontStyle,
        isFullScreen = true,
        isCompactWidth = isCompactWidth,
    )
    val clockSizeSp = when {
        shortScreen && activeChooser != FullScreenChooser.NONE -> naturalClockSizeSp.coerceAtMost(48)
        shortScreen && controlsVisible && configuration.screenHeightDp < 340 -> naturalClockSizeSp.coerceAtMost(76)
        else -> naturalClockSizeSp
    }

    val clockTextStyle = MaterialTheme.typography.displayLarge.copy(
        fontFamily = clockFontFamily,
        fontSize = clockSizeSp.sp,
        lineHeight = (clockSizeSp + 8).sp,
        fontFeatureSettings = "tnum",
    )

    stagedPhoto?.let { draft ->
        val customSurface = clockSurfaceSpecFor(ClockBackgroundStyle.CUSTOM_PHOTO)
        ClockBackgroundPreview(
            bitmap = draft.bitmap,
            animation = draft.animation,
            formattedTime = formattedTime,
            clockStyle = clockTextStyle.copy(
                fontSize = naturalClockSizeSp.sp,
                lineHeight = (naturalClockSizeSp + 8).sp,
            ),
            clockColor = customSurface.primaryText,
            background = Brush.verticalGradient(listOf(customSurface.background, customSurface.backgroundBottom)),
            scrim = customSurface.scrimColor,
            saving = savingPhoto,
            onDismiss = { stagedPhoto = null },
            onSave = { framing ->
                if (!savingPhoto) {
                    savingPhoto = true
                    scope.launch {
                        try {
                            val saved = onCustomBackgroundSaved(context, draft.file, framing)
                            if (saved) {
                                activeChooser = FullScreenChooser.NONE
                                controlsVisible = false
                                showEntryHint = false
                            } else {
                                photoStatusError = "Could not save the clock background."
                            }
                            stagedPhoto = null
                        } finally {
                            savingPhoto = false
                        }
                    }
                }
            },
        )
    }

    val clockColor = surfaceSpec.primaryText
    val subTextColor = surfaceSpec.mutedText

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(surfaceSpec.background, surfaceSpec.backgroundBottom),
                )
            ),
    ) {
        if (effectiveBg == ClockBackgroundStyle.CUSTOM_PHOTO) {
            customPhotoBitmap?.let { bitmap ->
                ClockBackgroundImage(
                    bitmap = bitmap,
                    animation = clockAnimation,
                    framing = appearance.clockBackgroundFraming,
                    scrim = surfaceSpec.scrimColor,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = if (controlsVisible) "Hide full-screen controls" else "Show full-screen controls",
                    onClick = {
                        showEntryHint = false
                        if (controlsVisible) {
                            activeChooser = FullScreenChooser.NONE
                            controlsVisible = false
                        } else {
                            controlsVisible = true
                        }
                    },
                ),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    horizontal = if (isCompactWidth) 10.dp else 16.dp,
                    vertical = if (shortScreen) 8.dp else 20.dp,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedVisibility(visible = controlsVisible, enter = fadeIn(), exit = fadeOut()) {
                FullScreenTopBar(
                    chooser = activeChooser,
                    keepScreenOn = appearance.keepScreenOnWhileRunning,
                    accent = accent,
                    isCompactWidth = isCompactWidth,
                    showLabels = controlsLayout.showTopLabels,
                    compactBackgroundLabel = controlsLayout.compactTopBackgroundLabel,
                    horizontalContent = controlsLayout.horizontalActionContent,
                    onToggleChooser = { chooser ->
                        activeChooser = if (activeChooser == chooser) FullScreenChooser.NONE else chooser
                    },
                    onSetKeepScreenOn = onSetKeepScreenOn,
                    onExit = onExitFullScreen,
                )
            }

            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (isBreakPhase) {
                        Text(
                            text = when {
                                isOpenEndedBreak -> "Break"
                                display.phase == TimerPhase.LONG_BREAK -> "Long Break"
                                else -> "Short Break"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = subTextColor,
                        )
                    }
                    val clockTapModifier = if (onQuickPause != null) {
                        Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(
                                role = Role.Button,
                                onClickLabel = quickPauseLabel,
                                onClick = onQuickPause,
                            )
                    } else {
                        Modifier
                    }
                    Text(
                        text = formattedTime,
                        style = clockTextStyle,
                        color = clockColor,
                        maxLines = 1,
                        softWrap = false,
                        modifier = clockTapModifier.semantics {
                            contentDescription = "Full-screen timer $formattedTime"
                        },
                    )
                    if (display.status == TimerStatus.PAUSED) {
                        Text(
                            text = "Paused",
                            style = MaterialTheme.typography.bodyMedium,
                            color = subTextColor,
                        )
                    }
                }
            }

            AnimatedVisibility(visible = showEntryHint && !controlsVisible, enter = fadeIn(), exit = fadeOut()) {
                Text(
                    text = if (onQuickPause != null) "Tap the clock to pause or resume. Tap outside for controls."
                    else "Tap for controls · Back to exit",
                    style = MaterialTheme.typography.bodyMedium,
                    color = subTextColor,
                    textAlign = TextAlign.Center,
                )
            }

            AnimatedVisibility(visible = controlsVisible, enter = fadeIn(), exit = fadeOut()) {
                when (activeChooser) {
                    FullScreenChooser.FONT -> FullScreenFontChooserStrip(
                        selectedFont = appearance.clockFontStyle,
                        previewTime = formattedTime,
                        onSelectFont = onSetClockFontStyle,
                    )

                    FullScreenChooser.BACKGROUND -> FullScreenBackgroundChooserStrip(
                        selectedBackground = effectiveBg,
                        hasCustomPhoto = hasLoadedCustomPhoto,
                        customPhotoBitmap = customPhotoBitmap,
                        previewTime = formattedTime,
                        clockFontStyle = appearance.clockFontStyle,
                        photoError = photoStatusError,
                        onSelectBackground = onSetClockBackgroundStyle,
                        onImportPhoto = {
                            if (!loadingPhoto && !savingPhoto) photoPickerLauncher.launch(arrayOf("image/*"))
                        },
                        onRemovePhoto = {
                            photoStatusError = null
                            scope.launch {
                                if (onCustomBackgroundRemoved(context)) {
                                    customPhotoBitmap = null
                                    clockAnimation = null
                                } else {
                                    photoStatusError = "Could not remove the clock background."
                                }
                            }
                        },
                    )

                    FullScreenChooser.NONE -> {
                        val status = display.status
                        val transportLabel = when (status) {
                            TimerStatus.IDLE -> "Start"
                            TimerStatus.RUNNING -> "Pause"
                            TimerStatus.PAUSED -> "Resume"
                        }
                        val onTransport = when (status) {
                            TimerStatus.IDLE -> onStart
                            TimerStatus.RUNNING -> onPause
                            TimerStatus.PAUSED -> onResume
                        }
                        val hasMultiSessionActions = !isBreakPhase && status != TimerStatus.IDLE
                        val spreadEqually = hasMultiSessionActions && !controlsLayout.horizontalActionContent
                        val bottomModifier = if (spreadEqually) {
                            Modifier.fillMaxWidth().widthIn(max = 420.dp)
                        } else {
                            Modifier
                        }
                        val itemPadding = if (controlsLayout.horizontalActionContent) {
                            PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                        } else if (isCompactWidth) {
                            PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                        } else {
                            PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                        }
                        val minActionWidth = when {
                            controlsLayout.horizontalActionContent -> 72.dp
                            hasMultiSessionActions -> 48.dp
                            else -> 88.dp
                        }

                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = StudyColors.SurfaceElevated,
                            border = BorderStroke(1.dp, StudyColors.BorderSubtle),
                            modifier = bottomModifier,
                        ) {
                            Row(
                                modifier = Modifier
                                    .then(if (spreadEqually) Modifier.fillMaxWidth() else Modifier)
                                    .padding(
                                        horizontal = if (isCompactWidth) 5.dp else 6.dp,
                                        vertical = if (controlsLayout.horizontalActionContent) 4.dp else 6.dp,
                                    ),
                                horizontalArrangement = Arrangement.spacedBy(if (isCompactWidth) 4.dp else 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val actionModifier = if (spreadEqually) Modifier.weight(1f) else Modifier

                                FullScreenAction(
                                    label = transportLabel,
                                    icon = if (status == TimerStatus.RUNNING) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    onClick = onTransport,
                                    showLabel = controlsLayout.showBottomLabels,
                                    horizontalContent = controlsLayout.horizontalActionContent,
                                    containerColor = accent,
                                    contentColor = onAccent,
                                    contentPadding = itemPadding,
                                    minWidth = minActionWidth,
                                    modifier = actionModifier,
                                )

                                if (isBreakPhase) {
                                    FullScreenAction(
                                        label = if (isOpenEndedBreak) "Focus" else "Skip",
                                        description = if (isOpenEndedBreak) "Back to Focus" else "Skip break",
                                        icon = Icons.Rounded.SkipNext,
                                        onClick = onSkipPhase,
                                        showLabel = controlsLayout.showBottomLabels,
                                        horizontalContent = controlsLayout.horizontalActionContent,
                                        contentPadding = itemPadding,
                                        minWidth = minActionWidth,
                                        modifier = actionModifier,
                                    )
                                } else if (status != TimerStatus.IDLE) {
                                    if (display.phase == TimerPhase.STOPWATCH) {
                                        FullScreenAction(
                                            label = "Break",
                                            icon = Icons.Rounded.Coffee,
                                            onClick = onOpenBreakPicker,
                                            showLabel = controlsLayout.showBottomLabels,
                                            horizontalContent = controlsLayout.horizontalActionContent,
                                            contentPadding = itemPadding,
                                            minWidth = minActionWidth,
                                            modifier = actionModifier,
                                        )
                                    }
                                    FullScreenAction(
                                        label = "Finish",
                                        icon = Icons.Rounded.Stop,
                                        onClick = onFinishEarly,
                                        showLabel = controlsLayout.showBottomLabels,
                                        horizontalContent = controlsLayout.horizontalActionContent,
                                        contentPadding = itemPadding,
                                        minWidth = minActionWidth,
                                        modifier = actionModifier,
                                    )
                                    FullScreenAction(
                                        label = "Save",
                                        description = "Finish and save",
                                        icon = Icons.Rounded.Save,
                                        onClick = onFinishAndSave,
                                        showLabel = controlsLayout.showBottomLabels,
                                        horizontalContent = controlsLayout.horizontalActionContent,
                                        contentPadding = itemPadding,
                                        minWidth = minActionWidth,
                                        modifier = actionModifier,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FullScreenTopBar(
    chooser: FullScreenChooser,
    keepScreenOn: Boolean,
    accent: Color,
    isCompactWidth: Boolean,
    showLabels: Boolean,
    compactBackgroundLabel: Boolean,
    horizontalContent: Boolean,
    onToggleChooser: (FullScreenChooser) -> Unit,
    onSetKeepScreenOn: (Boolean) -> Unit,
    onExit: () -> Unit,
) {
    val topPadding = if (horizontalContent) {
        PaddingValues(horizontal = 10.dp, vertical = 4.dp)
    } else if (isCompactWidth) {
        PaddingValues(horizontal = 6.dp, vertical = 4.dp)
    } else {
        PaddingValues(horizontal = 10.dp, vertical = 4.dp)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(if (isCompactWidth) 4.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FullScreenAction(
                label = "Font",
                icon = Icons.Rounded.TextFields,
                onClick = { onToggleChooser(FullScreenChooser.FONT) },
                showLabel = showLabels,
                horizontalContent = horizontalContent,
                containerColor = if (chooser == FullScreenChooser.FONT) StudyColors.FocusAccentDim else StudyColors.SurfaceElevated,
                border = BorderStroke(
                    width = if (chooser == FullScreenChooser.FONT) 1.5.dp else 1.dp,
                    color = if (chooser == FullScreenChooser.FONT) accent else StudyColors.BorderSubtle,
                ),
                contentPadding = topPadding,
            )
            FullScreenAction(
                label = if (compactBackgroundLabel) "Bg" else "Background",
                description = "Background",
                icon = Icons.Rounded.Contrast,
                onClick = { onToggleChooser(FullScreenChooser.BACKGROUND) },
                showLabel = showLabels,
                horizontalContent = horizontalContent,
                containerColor = if (chooser == FullScreenChooser.BACKGROUND) StudyColors.FocusAccentDim else StudyColors.SurfaceElevated,
                border = BorderStroke(
                    width = if (chooser == FullScreenChooser.BACKGROUND) 1.5.dp else 1.dp,
                    color = if (chooser == FullScreenChooser.BACKGROUND) accent else StudyColors.BorderSubtle,
                ),
                contentPadding = topPadding,
            )
            FullScreenAwakeToggle(
                keepScreenOn = keepScreenOn,
                accent = accent,
                showLabel = showLabels,
                horizontalContent = horizontalContent,
                contentPadding = topPadding,
                onToggle = onSetKeepScreenOn,
            )
        }
        FullScreenAction(
            label = "Exit",
            description = "Exit full-screen clock",
            icon = Icons.Rounded.FullscreenExit,
            onClick = onExit,
            showLabel = showLabels,
            horizontalContent = horizontalContent,
            containerColor = StudyColors.SurfaceElevated,
            border = BorderStroke(1.dp, StudyColors.BorderSubtle),
            contentPadding = topPadding,
        )
    }
}

@Composable
private fun FullScreenAwakeToggle(
    keepScreenOn: Boolean,
    accent: Color,
    showLabel: Boolean,
    horizontalContent: Boolean,
    contentPadding: PaddingValues,
    onToggle: (Boolean) -> Unit,
) {
    val containerColor = if (keepScreenOn) StudyColors.FocusAccentDim else StudyColors.SurfaceElevated
    val border = BorderStroke(
        width = if (keepScreenOn) 1.5.dp else 1.dp,
        color = if (keepScreenOn) accent else StudyColors.BorderSubtle,
    )
    val contentColor = if (keepScreenOn) StudyColors.TextPrimary else StudyColors.TextSecondary
    val iconTint = if (keepScreenOn) accent else StudyColors.TextSecondary
    val statusText = if (keepScreenOn) "Awake On" else "Awake Off"

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = containerColor,
        border = border,
        modifier = Modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(18.dp))
            .semantics {
                contentDescription = "Keep screen awake"
                stateDescription = if (keepScreenOn) "On" else "Off"
            }
            .toggleable(
                value = keepScreenOn,
                role = Role.Switch,
                onValueChange = onToggle,
            ),
    ) {
        if (horizontalContent) {
            Row(
                modifier = Modifier.padding(contentPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = if (keepScreenOn) Icons.Rounded.LightMode else Icons.Rounded.Bedtime,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(18.dp),
                )
                if (keepScreenOn) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(14.dp),
                    )
                }
                if (showLabel) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (keepScreenOn) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = contentColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clearAndSetSemantics { },
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier.padding(contentPadding),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Icon(
                        imageVector = if (keepScreenOn) Icons.Rounded.LightMode else Icons.Rounded.Bedtime,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(18.dp),
                    )
                    if (keepScreenOn) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
                if (showLabel) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (keepScreenOn) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = contentColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clearAndSetSemantics { },
                    )
                }
            }
        }
    }
}

@Composable
private fun FullScreenAction(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    showLabel: Boolean = true,
    horizontalContent: Boolean = false,
    description: String = label,
    containerColor: Color = Color.Transparent,
    contentColor: Color = StudyColors.TextPrimary,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
    minWidth: androidx.compose.ui.unit.Dp = 48.dp,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = containerColor,
        border = border,
        modifier = modifier
            .sizeIn(minWidth = minWidth, minHeight = 48.dp)
            .semantics { contentDescription = description },
    ) {
        if (horizontalContent) {
            Row(
                modifier = Modifier.padding(contentPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            ) {
                ClockActionContent(label, icon, showLabel, contentColor)
            }
        } else {
            Column(
                modifier = Modifier.padding(contentPadding),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ClockActionContent(label, icon, showLabel, contentColor)
            }
        }
    }
}

@Composable
private fun ClockActionContent(label: String, icon: ImageVector, showLabel: Boolean, color: Color) {
    Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
    if (showLabel) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clearAndSetSemantics { },
        )
    }
}

@Composable
private fun FullScreenFontChooserStrip(
    selectedFont: ClockFontStyle,
    previewTime: String,
    onSelectFont: (ClockFontStyle) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = StudyColors.Surface.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, StudyColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Clock Font",
                style = MaterialTheme.typography.labelLarge,
                color = StudyColors.TextSecondary,
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ClockFontStyle.entries, key = { it.name }) { style ->
                    val selected = style == selectedFont
                    val family = clockFontFamilyFor(style)
                    Surface(
                        onClick = { onSelectFont(style) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) StudyColors.FocusAccentDim else StudyColors.SurfaceElevated,
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) StudyColors.FocusAccent else StudyColors.BorderSubtle,
                        ),
                        modifier = Modifier
                            .heightIn(min = 50.dp)
                            .semantics {
                                contentDescription = "${style.label} clock font"
                            },
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = previewTime,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = family,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Normal,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = StudyColors.TextPrimary,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FullScreenBackgroundChooserStrip(
    selectedBackground: ClockBackgroundStyle,
    hasCustomPhoto: Boolean,
    customPhotoBitmap: Bitmap?,
    previewTime: String,
    clockFontStyle: ClockFontStyle,
    photoError: String?,
    onSelectBackground: (ClockBackgroundStyle) -> Unit,
    onImportPhoto: () -> Unit,
    onRemovePhoto: () -> Unit,
) {
    val builtInStyles = remember {
        ClockBackgroundStyle.entries.filter { it != ClockBackgroundStyle.CUSTOM_PHOTO }
    }
    val fontFamily = clockFontFamilyFor(clockFontStyle)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = StudyColors.Surface.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, StudyColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Clock Background",
                    style = MaterialTheme.typography.labelLarge,
                    color = StudyColors.TextSecondary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (hasCustomPhoto) {
                        TextButton(
                            onClick = onRemovePhoto,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text("Remove image", color = StudyColors.DangerAccent)
                        }
                    }
                    TextButton(
                        onClick = onImportPhoto,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (hasCustomPhoto) "Change image" else "Import image")
                    }
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(builtInStyles, key = { it.name }) { style ->
                    val selected = style == selectedBackground
                    val spec = clockSurfaceSpecFor(style)
                    Surface(
                        onClick = { onSelectBackground(style) },
                        shape = RoundedCornerShape(12.dp),
                        color = StudyColors.SurfaceElevated,
                        border = BorderStroke(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) StudyColors.FocusAccent else spec.swatchBorder,
                        ),
                        modifier = Modifier.width(96.dp),
                    ) {
                        Column {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                                    .background(
                                        brush = Brush.verticalGradient(
                                            listOf(spec.background, spec.backgroundBottom)
                                        )
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = previewTime,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontFamily = fontFamily,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = spec.primaryText,
                                    maxLines = 1,
                                )
                            }
                            Text(
                                text = style.label,
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                                color = if (selected) StudyColors.TextPrimary else StudyColors.TextSecondary,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp, horizontal = 4.dp),
                            )
                        }
                    }
                }

                if (hasCustomPhoto && customPhotoBitmap != null) {
                    item(key = ClockBackgroundStyle.CUSTOM_PHOTO.name) {
                        val selected = selectedBackground == ClockBackgroundStyle.CUSTOM_PHOTO
                        val spec = clockSurfaceSpecFor(ClockBackgroundStyle.CUSTOM_PHOTO)
                        Surface(
                            onClick = { onSelectBackground(ClockBackgroundStyle.CUSTOM_PHOTO) },
                            shape = RoundedCornerShape(12.dp),
                            color = StudyColors.SurfaceElevated,
                            border = BorderStroke(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) StudyColors.FocusAccent else spec.swatchBorder,
                            ),
                            modifier = Modifier.width(96.dp),
                        ) {
                            Column {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Image(
                                        bitmap = customPhotoBitmap.asImageBitmap(),
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(spec.scrimColor),
                                    )
                                    Text(
                                        text = previewTime,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontFamily = fontFamily,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = spec.primaryText,
                                        maxLines = 1,
                                    )
                                }
                                Text(
                                    text = "Custom image",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                                    color = if (selected) StudyColors.TextPrimary else StudyColors.TextSecondary,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 6.dp, horizontal = 4.dp),
                                )
                            }
                        }
                    }
                }
            }

            photoError?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodyMedium,
                    color = StudyColors.DangerAccent,
                )
            }
        }
    }
}

@Composable
private fun QuietModeRow(
    selectedMode: TimerMode,
    enabled: Boolean,
    onSelectMode: (TimerMode) -> Unit,
) {
    val modes = listOf(
        TimerMode.STOPWATCH to "Focus",
        TimerMode.POMODORO to "Pomodoro",
        TimerMode.CUSTOM_COUNTDOWN to "Countdown",
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        modes.forEach { (mode, label) ->
            val selected = selectedMode == mode
            val bg = if (selected) StudyColors.SurfaceElevated else Color.Transparent
            val fg = when {
                selected -> StudyColors.TextPrimary
                enabled -> StudyColors.TextMuted
                else -> StudyColors.TextMuted.copy(alpha = 0.45f)
            }
            Surface(
                onClick = { if (enabled) onSelectMode(mode) },
                enabled = enabled || selected,
                shape = RoundedCornerShape(999.dp),
                color = bg,
                border = if (selected) BorderStroke(1.dp, StudyColors.BorderSubtle) else null,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = fg,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                )
            }
        }
    }
}

@Composable
private fun ReadingRoomPhaseEyebrow(
    display: com.studytimer.app.domain.timer.TimerDisplayState,
    isOpenEndedBreak: Boolean,
    accumulatedStudyMs: Long,
    accent: Color,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val label = when {
            isOpenEndedBreak -> "Break · Focus paused at ${formatDuration(accumulatedStudyMs, countUp = true)}"
            display.mode == TimerMode.STOPWATCH && display.status == TimerStatus.RUNNING -> "Focusing"
            display.mode == TimerMode.STOPWATCH && display.status == TimerStatus.PAUSED -> "Paused"
            display.phase == TimerPhase.SHORT_BREAK -> "Short Break"
            display.phase == TimerPhase.LONG_BREAK -> "Long Break"
            display.phase == TimerPhase.CUSTOM_COUNTDOWN -> when (display.status) {
                TimerStatus.IDLE -> "Countdown"
                TimerStatus.RUNNING -> "Counting down"
                TimerStatus.PAUSED -> "Paused"
            }
            else -> when (display.status) {
                TimerStatus.IDLE -> "Pomodoro Focus"
                TimerStatus.RUNNING -> "Focusing"
                TimerStatus.PAUSED -> "Paused"
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (display.phase == TimerPhase.SHORT_BREAK || display.phase == TimerPhase.LONG_BREAK) accent else StudyColors.TextSecondary,
        )

        if (display.mode == TimerMode.POMODORO) {
            val dotCount = display.longBreakInterval.coerceIn(1, 8)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(dotCount) { idx ->
                    val filled = idx < display.completedFocusCountInCycle
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (filled) StudyColors.FocusAccent else StudyColors.SurfaceMuted)
                    )
                }
            }
        }
    }
}

@Composable
private fun InlineConfigTrigger(
    primaryText: String,
    secondaryTag: String,
    showClearOverride: Boolean,
    onEditClick: () -> Unit,
    onClearOverride: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Surface(
            onClick = onEditClick,
            shape = RoundedCornerShape(999.dp),
            color = StudyColors.Surface,
            border = BorderStroke(1.dp, StudyColors.BorderSubtle),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = primaryText,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = StudyColors.TextPrimary,
                )
                Text(
                    text = "· $secondaryTag",
                    style = MaterialTheme.typography.bodyMedium,
                    color = StudyColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 140.dp),
                )
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = "Edit durations",
                    tint = StudyColors.FocusAccent,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
        if (showClearOverride) {
            IconButton(
                onClick = onClearOverride,
                modifier = Modifier.size(34.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Revert one-session duration edit",
                    tint = StudyColors.TextMuted,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun FocusActionControls(
    uiState: FocusUiState,
    isBreakPhase: Boolean,
    isOpenEndedBreak: Boolean,
    accent: Color,
    onAccent: Color,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onReset: () -> Unit,
    onFinishEarly: () -> Unit,
    onFinishAndSave: () -> Unit,
    onSkipPhase: () -> Unit,
    onStopCycle: () -> Unit,
    onOpenBreakPicker: () -> Unit,
) {
    val display = uiState.display
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when (display.status) {
            TimerStatus.IDLE -> {
                Button(
                    onClick = onStart,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = onAccent,
                    ),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = when (display.phase) {
                            TimerPhase.SHORT_BREAK -> "Start Short Break"
                            TimerPhase.LONG_BREAK -> "Start Long Break"
                            TimerPhase.CUSTOM_COUNTDOWN -> "Start Countdown"
                            TimerPhase.STOPWATCH, TimerPhase.FOCUS -> "Start"
                        },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    )
                }

                val showSkipBreak = display.mode == TimerMode.POMODORO && isBreakPhase
                val showStopCycle = display.mode == TimerMode.POMODORO &&
                    (display.completedFocusCountInCycle > 0 || display.phase != TimerPhase.FOCUS)

                if (showSkipBreak || showStopCycle) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (showSkipBreak) {
                            FilledTonalButton(
                                onClick = onSkipPhase,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(Icons.Rounded.SkipNext, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Skip Break")
                            }
                        }
                        if (showStopCycle) {
                            OutlinedButton(
                                onClick = onStopCycle,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Stop Cycle")
                            }
                        }
                    }
                }
            }

            TimerStatus.RUNNING -> {
                if (isOpenEndedBreak) {
                    Button(
                        onClick = onSkipPhase,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = StudyColors.BreakAccent,
                            contentColor = StudyColors.OnBreakAccent,
                        ),
                    ) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Back to Focus", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        FilledTonalButton(
                            onClick = onPause,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Pause Break")
                        }
                        OutlinedButton(
                            onClick = onReset,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Reset")
                        }
                    }
                } else {
                    Button(
                        onClick = onPause,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = StudyColors.SurfaceElevated,
                            contentColor = StudyColors.TextPrimary,
                        ),
                    ) {
                        Icon(Icons.Rounded.Pause, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Pause", style = MaterialTheme.typography.titleMedium)
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    if (!isBreakPhase) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                onClick = onFinishEarly,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(Icons.Rounded.Flag, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(5.dp))
                                Text("Finish", maxLines = 1)
                            }
                            Button(
                                onClick = onFinishAndSave,
                                modifier = Modifier.weight(1.25f),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = accent,
                                    contentColor = onAccent,
                                ),
                            ) {
                                Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(5.dp))
                                Text("Finish & Save", maxLines = 1, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (display.mode == TimerMode.STOPWATCH && display.phase == TimerPhase.STOPWATCH) {
                                OutlinedButton(
                                    onClick = onOpenBreakPicker,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(14.dp),
                                ) {
                                    Icon(Icons.Rounded.Coffee, contentDescription = null, modifier = Modifier.size(17.dp))
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text("Break", maxLines = 1)
                                }
                            }
                            OutlinedButton(
                                onClick = onReset,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(5.dp))
                                Text("Reset", maxLines = 1)
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (display.mode == TimerMode.POMODORO) {
                                FilledTonalButton(
                                    onClick = onSkipPhase,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(14.dp),
                                ) {
                                    Icon(Icons.Rounded.SkipNext, contentDescription = null, modifier = Modifier.size(17.dp))
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text("Skip Break", maxLines = 1)
                                }
                            }
                            OutlinedButton(
                                onClick = onReset,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(5.dp))
                                Text("Reset", maxLines = 1)
                            }
                        }
                    }
                }
            }

            TimerStatus.PAUSED -> {
                var showResetChoices by remember { mutableStateOf(false) }
                val resetPaused = {
                    if (display.mode == TimerMode.POMODORO) showResetChoices = true else onReset()
                }
                Button(
                    onClick = onResume,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = onAccent,
                    ),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isOpenEndedBreak) "Resume Break" else "Resume",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (!isBreakPhase) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = onFinishEarly,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(Icons.Rounded.Flag, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Finish", maxLines = 1)
                        }
                        Button(
                            onClick = onFinishAndSave,
                            modifier = Modifier.weight(1.25f),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accent,
                                contentColor = onAccent,
                            ),
                        ) {
                            Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Finish & Save", maxLines = 1, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (display.mode == TimerMode.STOPWATCH && display.phase == TimerPhase.STOPWATCH) {
                            OutlinedButton(
                                onClick = onOpenBreakPicker,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(Icons.Rounded.Coffee, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(5.dp))
                                Text("Break", maxLines = 1)
                            }
                        }
                        OutlinedButton(
                            onClick = resetPaused,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Reset", maxLines = 1)
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        FilledTonalButton(
                            onClick = onSkipPhase,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(Icons.Rounded.SkipNext, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(if (isOpenEndedBreak) "Back to Focus" else "Skip Break", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = resetPaused,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Reset", maxLines = 1)
                        }
                    }
                }

                if (showResetChoices) {
                    AlertDialog(
                        onDismissRequest = { showResetChoices = false },
                        title = { Text("Reset Pomodoro?") },
                        text = { Text("Reset the current phase or start the entire cycle over.") },
                        confirmButton = {
                            TextButton(onClick = {
                                showResetChoices = false
                                onReset()
                            }) { Text("Reset phase") }
                        },
                        dismissButton = {
                            TextButton(onClick = {
                                showResetChoices = false
                                onStopCycle()
                            }) { Text("Reset cycle") }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun InlinePomodoroEditorSheet(
    uiState: FocusUiState,
    onSelectPreset: (String?) -> Unit,
    onCreateNewPreset: () -> Unit,
    onEditPreset: (PomodoroPreset) -> Unit,
    onDeletePreset: (PomodoroPreset) -> Unit,
    onResetBaseToClassic: () -> Unit,
    onSave: (
        scope: InlineEditScope,
        presetNameText: String,
        focusText: String,
        shortBreakText: String,
        longBreakText: String,
        intervalText: String,
        onError: (String) -> Unit,
    ) -> Unit,
    onDismiss: () -> Unit,
) {
    val cfg = uiState.effectiveConfig
    var focusText by rememberSaveable { mutableStateOf(cfg.focusMinutes.toString()) }
    var shortText by rememberSaveable { mutableStateOf(cfg.shortBreakMinutes.toString()) }
    var longText by rememberSaveable { mutableStateOf(cfg.longBreakMinutes.toString()) }
    var intervalText by rememberSaveable { mutableStateOf(cfg.longBreakInterval.toString()) }
    var scope by rememberSaveable { mutableStateOf(InlineEditScope.ONE_SESSION_ONLY) }
    var newPresetName by rememberSaveable { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val quickRhythms = remember {
        listOf(
            Triple("25 / 5", 25, 5) to 15,
            Triple("50 / 5", 50, 5) to 15,
            Triple("50 / 10", 50, 10) to 20,
            Triple("1 / 1", 1, 1) to 3,
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Pomodoro Timing",
            style = MaterialTheme.typography.headlineSmall,
            color = StudyColors.TextPrimary,
        )

        if (uiState.display.status != TimerStatus.IDLE) {
            Text(
                text = "Your active timer will keep its current duration; changes apply on the next phase.",
                style = MaterialTheme.typography.bodyMedium,
                color = StudyColors.TextMuted,
            )
        }

        PomodoroPresetSelectorSection(
            uiState = uiState,
            onSelectPreset = onSelectPreset,
            onCreateNewPreset = onCreateNewPreset,
            onEditPreset = onEditPreset,
            onDeletePreset = onDeletePreset,
            onResetBaseToClassic = onResetBaseToClassic,
        )

        // Quick rhythm chips
        Text("Quick rhythm", style = MaterialTheme.typography.labelLarge, color = StudyColors.TextSecondary)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(quickRhythms, key = { it.first.first }) { (triple, longMin) ->
                val (label, fMin, sMin) = triple
                FilterChip(
                    selected = focusText == fMin.toString() && shortText == sMin.toString(),
                    onClick = {
                        focusText = fMin.toString()
                        shortText = sMin.toString()
                        longText = longMin.toString()
                        errorMessage = null
                    },
                    label = { Text(label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = StudyColors.FocusAccentDim,
                        selectedLabelColor = StudyColors.TextPrimary,
                        containerColor = StudyColors.SurfaceElevated,
                        labelColor = StudyColors.TextSecondary,
                    ),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = focusText,
                onValueChange = { focusText = it.filter(Char::isDigit); errorMessage = null },
                label = { Text("Focus (m)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = shortText,
                onValueChange = { shortText = it.filter(Char::isDigit); errorMessage = null },
                label = { Text("Short (m)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = longText,
                onValueChange = { longText = it.filter(Char::isDigit); errorMessage = null },
                label = { Text("Long (m)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = intervalText,
                onValueChange = { intervalText = it.filter(Char::isDigit); errorMessage = null },
                label = { Text("Every N") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
        }

        HorizontalDivider(color = StudyColors.BorderSubtle)

        Text(
            text = "Apply changes to",
            style = MaterialTheme.typography.labelLarge,
            color = StudyColors.TextSecondary,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item(key = "scope_one") {
                FilterChip(
                    selected = scope == InlineEditScope.ONE_SESSION_ONLY,
                    onClick = { scope = InlineEditScope.ONE_SESSION_ONLY; errorMessage = null },
                    label = { Text("This session only") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = StudyColors.FocusAccentDim,
                        selectedLabelColor = StudyColors.TextPrimary,
                        containerColor = StudyColors.SurfaceElevated,
                        labelColor = StudyColors.TextSecondary,
                    ),
                )
            }
            item(key = "scope_default") {
                FilterChip(
                    selected = scope == InlineEditScope.SAVE_TO_DEFAULT,
                    onClick = { scope = InlineEditScope.SAVE_TO_DEFAULT; errorMessage = null },
                    label = { Text("Save as Default") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = StudyColors.FocusAccentDim,
                        selectedLabelColor = StudyColors.TextPrimary,
                        containerColor = StudyColors.SurfaceElevated,
                        labelColor = StudyColors.TextSecondary,
                    ),
                )
            }
            if (uiState.activePomodoroPresetId != null && uiState.activePomodoroPresetName != null) {
                item(key = "scope_update_preset") {
                    FilterChip(
                        selected = scope == InlineEditScope.UPDATE_ACTIVE_PRESET,
                        onClick = { scope = InlineEditScope.UPDATE_ACTIVE_PRESET; errorMessage = null },
                        label = {
                            Text(
                                text = "Update ${uiState.activePomodoroPresetName}",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 160.dp),
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = StudyColors.FocusAccentDim,
                            selectedLabelColor = StudyColors.TextPrimary,
                            containerColor = StudyColors.SurfaceElevated,
                            labelColor = StudyColors.TextSecondary,
                        ),
                    )
                }
            }
        }

        val scopeExplanation = when (scope) {
            InlineEditScope.ONE_SESSION_ONLY -> "Applies to this Pomodoro focus and its immediate break, then reverts to your saved timing."
            InlineEditScope.SAVE_TO_DEFAULT -> "Updates your app-wide Default Pomodoro timing."
            InlineEditScope.UPDATE_ACTIVE_PRESET -> "Overwrites Pomodoro preset \"${uiState.activePomodoroPresetName ?: ""}\"."
            InlineEditScope.SAVE_AS_NEW_PRESET -> "Use + New above to save a named preset."
        }
        Text(text = scopeExplanation, style = MaterialTheme.typography.bodyMedium, color = StudyColors.TextMuted)

        errorMessage?.let { err ->
            Text(text = err, style = MaterialTheme.typography.bodyMedium, color = StudyColors.DangerAccent)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text("Cancel")
            }
            Button(
                onClick = {
                    onSave(scope, newPresetName, focusText, shortText, longText, intervalText) { err ->
                        errorMessage = err
                    }
                },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = StudyColors.FocusAccent,
                    contentColor = StudyColors.OnFocusAccent,
                ),
            ) {
                Text("Apply", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun InlineCountdownEditorSheet(
    uiState: FocusUiState,
    onSelectPreset: (String?) -> Unit,
    onCreateNewPreset: () -> Unit,
    onEditPreset: (CountdownPreset) -> Unit,
    onDeletePreset: (CountdownPreset) -> Unit,
    onResetBaseToClassic: () -> Unit,
    onSave: (
        scope: InlineEditScope,
        presetNameText: String,
        minutesText: String,
        onError: (String) -> Unit,
    ) -> Unit,
    onDismiss: () -> Unit,
) {
    var minutesText by rememberSaveable { mutableStateOf(uiState.customCountdownMinutes.toString()) }
    var scope by rememberSaveable { mutableStateOf(InlineEditScope.ONE_SESSION_ONLY) }
    var newPresetName by rememberSaveable { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val quickMinutes = remember { listOf(1, 15, 25, 30, 45, 60, 90) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Countdown Duration",
            style = MaterialTheme.typography.headlineSmall,
            color = StudyColors.TextPrimary,
        )

        if (uiState.display.status != TimerStatus.IDLE) {
            Text(
                text = "Your active countdown keeps its current duration; edits apply to the next countdown.",
                style = MaterialTheme.typography.bodyMedium,
                color = StudyColors.TextMuted,
            )
        }

        CountdownPresetSelectorSection(
            uiState = uiState,
            onSelectPreset = onSelectPreset,
            onCreateNewPreset = onCreateNewPreset,
            onEditPreset = onEditPreset,
            onDeletePreset = onDeletePreset,
            onResetBaseToClassic = onResetBaseToClassic,
        )

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(quickMinutes, key = { it }) { mins ->
                FilterChip(
                    selected = minutesText == mins.toString(),
                    onClick = { minutesText = mins.toString(); errorMessage = null },
                    label = { Text("${mins}m") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = StudyColors.FocusAccentDim,
                        selectedLabelColor = StudyColors.TextPrimary,
                        containerColor = StudyColors.SurfaceElevated,
                        labelColor = StudyColors.TextSecondary,
                    ),
                )
            }
        }

        OutlinedTextField(
            value = minutesText,
            onValueChange = { minutesText = it.filter(Char::isDigit); errorMessage = null },
            label = { Text("Minutes (1–240)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )

        Text(
            text = "Apply changes to",
            style = MaterialTheme.typography.labelLarge,
            color = StudyColors.TextSecondary,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item(key = "cd_one") {
                FilterChip(
                    selected = scope == InlineEditScope.ONE_SESSION_ONLY,
                    onClick = { scope = InlineEditScope.ONE_SESSION_ONLY; errorMessage = null },
                    label = { Text("This session only") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = StudyColors.FocusAccentDim,
                        selectedLabelColor = StudyColors.TextPrimary,
                        containerColor = StudyColors.SurfaceElevated,
                        labelColor = StudyColors.TextSecondary,
                    ),
                )
            }
            item(key = "cd_def") {
                FilterChip(
                    selected = scope == InlineEditScope.SAVE_TO_DEFAULT,
                    onClick = { scope = InlineEditScope.SAVE_TO_DEFAULT; errorMessage = null },
                    label = { Text("Save as Default") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = StudyColors.FocusAccentDim,
                        selectedLabelColor = StudyColors.TextPrimary,
                        containerColor = StudyColors.SurfaceElevated,
                        labelColor = StudyColors.TextSecondary,
                    ),
                )
            }
            if (uiState.activeCountdownPresetId != null && uiState.activeCountdownPresetName != null) {
                item(key = "cd_upd") {
                    FilterChip(
                        selected = scope == InlineEditScope.UPDATE_ACTIVE_PRESET,
                        onClick = { scope = InlineEditScope.UPDATE_ACTIVE_PRESET; errorMessage = null },
                        label = {
                            Text(
                                text = "Update ${uiState.activeCountdownPresetName}",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 160.dp),
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = StudyColors.FocusAccentDim,
                            selectedLabelColor = StudyColors.TextPrimary,
                            containerColor = StudyColors.SurfaceElevated,
                            labelColor = StudyColors.TextSecondary,
                        ),
                    )
                }
            }
        }

        Text(
            text = when (scope) {
                InlineEditScope.ONE_SESSION_ONLY -> "Applies to this countdown only, then reverts to your saved default."
                InlineEditScope.SAVE_TO_DEFAULT -> "Updates your app-wide Default countdown duration."
                InlineEditScope.UPDATE_ACTIVE_PRESET -> "Overwrites Countdown preset \"${uiState.activeCountdownPresetName ?: ""}\"."
                InlineEditScope.SAVE_AS_NEW_PRESET -> "Use + New above to save a named preset."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = StudyColors.TextMuted,
        )

        errorMessage?.let { err ->
            Text(text = err, style = MaterialTheme.typography.bodyMedium, color = StudyColors.DangerAccent)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text("Cancel")
            }
            Button(
                onClick = {
                    onSave(scope, newPresetName, minutesText) { err -> errorMessage = err }
                },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = StudyColors.FocusAccent,
                    contentColor = StudyColors.OnFocusAccent,
                ),
            ) {
                Text("Apply", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun OpenBreakPickerSheet(
    defaultBreakMinutes: Int,
    onStartBreak: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var minutesText by rememberSaveable { mutableStateOf(defaultBreakMinutes.coerceIn(1, 60).toString()) }
    var errorText by remember { mutableStateOf<String?>(null) }
    val options = remember { listOf(1, 5, 10, 15, 20) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Take a Timed Break",
            style = MaterialTheme.typography.headlineSmall,
            color = StudyColors.TextPrimary,
        )
        Text(
            text = "Focus keeps counting until you tap Start Break.",
            style = MaterialTheme.typography.bodyMedium,
            color = StudyColors.TextSecondary,
        )

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(options, key = { it }) { mins ->
                FilterChip(
                    selected = minutesText == mins.toString(),
                    onClick = { minutesText = mins.toString(); errorText = null },
                    label = { Text("${mins}m") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = StudyColors.BreakAccentDim,
                        selectedLabelColor = StudyColors.TextPrimary,
                        containerColor = StudyColors.SurfaceElevated,
                        labelColor = StudyColors.TextSecondary,
                    ),
                )
            }
        }

        OutlinedTextField(
            value = minutesText,
            onValueChange = { minutesText = it.filter(Char::isDigit); errorText = null },
            label = { Text("Break minutes (1–60)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )

        errorText?.let { err ->
            Text(text = err, style = MaterialTheme.typography.bodyMedium, color = StudyColors.DangerAccent)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text("Cancel")
            }
            Button(
                onClick = {
                    val mins = minutesText.toIntOrNull()
                    if (mins == null || mins !in 1..60) {
                        errorText = "Enter a break between 1 and 60 minutes."
                    } else {
                        onStartBreak(mins)
                    }
                },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = StudyColors.BreakAccent,
                    contentColor = StudyColors.OnBreakAccent,
                ),
            ) {
                Text("Start Break", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun InfoBanner(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    container: Color,
    text: String,
    actionLabel: String,
    onAction: () -> Unit,
    onDismiss: (() -> Unit)? = null,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = container,
        border = BorderStroke(1.dp, tint.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = StudyColors.TextPrimary,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onAction, contentPadding = PaddingValues(horizontal = 8.dp)) {
                Text(actionLabel, color = tint, fontWeight = FontWeight.SemiBold)
            }
            if (onDismiss != null) {
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Dismiss",
                        tint = StudyColors.TextSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun DraftInboxBellButton(
    draftCount: Int,
    onClick: () -> Unit,
) {
    val hasDrafts = draftCount > 0
    val label = if (hasDrafts) "Drafts ($draftCount)" else "Drafts"
    val a11yDescription = if (hasDrafts) {
        "Drafts inbox, $draftCount unsaved"
    } else {
        "Drafts inbox, none unsaved"
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = if (hasDrafts) StudyColors.FocusAccentDim else StudyColors.Surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (hasDrafts) StudyColors.FocusAccent.copy(alpha = 0.65f) else StudyColors.BorderSubtle,
        ),
        modifier = Modifier.semantics {
            contentDescription = a11yDescription
        },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = if (hasDrafts) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsNone,
                contentDescription = null,
                tint = if (hasDrafts) StudyColors.FocusAccent else StudyColors.TextSecondary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (hasDrafts) StudyColors.TextPrimary else StudyColors.TextSecondary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun DraftInboxSheetContent(
    drafts: List<CompletionDraft>,
    onOpenDraft: (completionId: String) -> Unit,
    onDiscardDraft: (completionId: String) -> Unit,
    onClose: () -> Unit,
) {
    val dateFormatter = remember {
        DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.US)
    }
    val zoneId = remember { ZoneId.systemDefault() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Unsaved Drafts (${drafts.size})",
                style = MaterialTheme.typography.headlineSmall,
                color = StudyColors.TextPrimary,
            )
            TextButton(onClick = onClose) {
                Text("Close", color = StudyColors.TextSecondary)
            }
        }

        if (drafts.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = StudyColors.SurfaceElevated,
                border = BorderStroke(1.dp, StudyColors.BorderSubtle),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "No unsaved session drafts right now. Completed or finished study sessions wait here until you save or discard them.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = StudyColors.TextSecondary,
                    modifier = Modifier.padding(16.dp),
                )
            }
        } else {
            Text(
                text = "Open a draft to add optional details and save it to Statistics, or discard it.",
                style = MaterialTheme.typography.bodyMedium,
                color = StudyColors.TextSecondary,
            )

            drafts.forEach { draft ->
                val modeLabel = when (draft.mode) {
                    TimerMode.STOPWATCH -> "Focus"
                    TimerMode.POMODORO -> "Pomodoro"
                    TimerMode.CUSTOM_COUNTDOWN -> "Countdown"
                }
                val statusLabel = when (draft.completionStatus) {
                    CompletionStatus.COMPLETED -> "Completed"
                    CompletionStatus.FINISHED_EARLY -> "Finished early"
                }
                val endedLabel = Instant.ofEpochMilli(draft.endedAtWallMs)
                    .atZone(zoneId)
                    .format(dateFormatter)

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = StudyColors.SurfaceElevated,
                    border = BorderStroke(1.dp, StudyColors.BorderSubtle),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${formatDuration(draft.actualDurationMs, countUp = true)} · $modeLabel",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = StudyColors.TextPrimary,
                                )
                                Text(
                                    text = "$statusLabel · $endedLabel",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = StudyColors.TextSecondary,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                onClick = { onDiscardDraft(draft.completionId) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = null,
                                    tint = StudyColors.DangerAccent,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text("Discard", color = StudyColors.DangerAccent)
                            }
                            FilledTonalButton(
                                onClick = { onOpenDraft(draft.completionId) },
                                modifier = Modifier.weight(1.25f),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text("Open & Save")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompletionDraftSheetContent(
    draft: CompletionDraft,
    subjects: List<Subject>,
    lastSelectedSubjectId: String?,
    onCreateSubjectInline: (rawName: String, onResult: (SubjectMutationResult) -> Unit) -> Unit,
    onSave: (subjectId: String?, topic: String, notes: String) -> Unit,
    onDiscard: () -> Unit,
    onKeepDraft: () -> Unit,
) {
    val defaultSubjectId = remember(draft.completionId, subjects, lastSelectedSubjectId) {
        lastSelectedSubjectId?.takeIf { id -> subjects.any { it.id == id } }
    }
    var selectedSubjectId by rememberSaveable(draft.completionId) { mutableStateOf(defaultSubjectId) }
    var newlyCreatedSubject by remember(draft.completionId) { mutableStateOf<Subject?>(null) }
    var showInlineSubjectField by rememberSaveable(draft.completionId) { mutableStateOf(false) }
    var newSubjectName by rememberSaveable(draft.completionId) { mutableStateOf("") }
    var newSubjectError by remember(draft.completionId) { mutableStateOf<String?>(null) }
    var isCreatingSubject by remember(draft.completionId) { mutableStateOf(false) }

    var topic by rememberSaveable(draft.completionId) { mutableStateOf("") }
    var notes by rememberSaveable(draft.completionId) { mutableStateOf("") }

    // Include any subject just created inline so it stays selectable immediately before Flow re-emits.
    val visibleSubjects = remember(subjects, newlyCreatedSubject) {
        val created = newlyCreatedSubject
        if (created != null && subjects.none { it.id == created.id }) {
            listOf(created) + subjects
        } else {
            subjects
        }
    }
    val effectiveSubjectId = selectedSubjectId?.takeIf { id -> visibleSubjects.any { it.id == id } }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = when (draft.completionStatus) {
                    CompletionStatus.COMPLETED -> "Save Session"
                    CompletionStatus.FINISHED_EARLY -> "Save Early Session"
                },
                style = MaterialTheme.typography.headlineSmall,
                color = StudyColors.TextPrimary,
            )
            TextButton(onClick = onKeepDraft) {
                Text("Keep Draft", color = StudyColors.TextSecondary)
            }
        }

        Text(
            text = "Recorded ${formatDuration(draft.actualDurationMs, countUp = true)} (${
                when (draft.mode) {
                    TimerMode.POMODORO -> "Pomodoro"
                    TimerMode.CUSTOM_COUNTDOWN -> "Countdown"
                    TimerMode.STOPWATCH -> "Focus"
                }
            }). Subject, topic, and notes are all optional.",
            style = MaterialTheme.typography.bodyMedium,
            color = StudyColors.TextSecondary,
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Subject (optional)",
                style = MaterialTheme.typography.labelLarge,
                color = StudyColors.TextSecondary,
            )
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "draft_subject_none") {
                    FilterChip(
                        selected = effectiveSubjectId == null,
                        onClick = { selectedSubjectId = null },
                        label = { Text("None", maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = StudyColors.FocusAccentDim,
                            selectedLabelColor = StudyColors.TextPrimary,
                            containerColor = StudyColors.SurfaceElevated,
                            labelColor = StudyColors.TextSecondary,
                        ),
                    )
                }
                items(visibleSubjects, key = { it.id }) { subject ->
                    FilterChip(
                        selected = effectiveSubjectId == subject.id,
                        onClick = { selectedSubjectId = subject.id },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(Color(subject.colorHex))
                            )
                        },
                        label = {
                            Text(
                                text = subject.name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 180.dp),
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = StudyColors.FocusAccentDim,
                            selectedLabelColor = StudyColors.TextPrimary,
                            containerColor = StudyColors.SurfaceElevated,
                            labelColor = StudyColors.TextSecondary,
                        ),
                    )
                }
                item(key = "draft_subject_new") {
                    FilterChip(
                        selected = showInlineSubjectField,
                        onClick = {
                            showInlineSubjectField = !showInlineSubjectField
                            newSubjectError = null
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        label = { Text("New subject", maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = StudyColors.FocusAccentDim,
                            selectedLabelColor = StudyColors.TextPrimary,
                            containerColor = StudyColors.SurfaceElevated,
                            labelColor = StudyColors.TextSecondary,
                        ),
                    )
                }
            }

            if (showInlineSubjectField) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = newSubjectName,
                        onValueChange = {
                            newSubjectName = it
                            newSubjectError = null
                        },
                        label = { Text("New subject name") },
                        singleLine = true,
                        isError = newSubjectError != null,
                        modifier = Modifier.weight(1f),
                    )
                    FilledTonalButton(
                        enabled = !isCreatingSubject,
                        onClick = {
                            if (isCreatingSubject) return@FilledTonalButton
                            isCreatingSubject = true
                            onCreateSubjectInline(newSubjectName) { result ->
                                isCreatingSubject = false
                                when (result) {
                                    is SubjectMutationResult.Success -> {
                                        newlyCreatedSubject = result.subject
                                        selectedSubjectId = result.subject.id
                                        newSubjectName = ""
                                        newSubjectError = null
                                        showInlineSubjectField = false
                                    }

                                    is SubjectMutationResult.Error -> {
                                        newSubjectError = result.message
                                    }
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text("Add")
                    }
                }
                newSubjectError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodyMedium,
                        color = StudyColors.DangerAccent,
                    )
                }
            }
        }

        OutlinedTextField(
            value = topic,
            onValueChange = { topic = it },
            label = { Text("Topic (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
            value = notes,
            onValueChange = { notes = it },
            label = { Text("Notes (optional)") },
            minLines = 2,
            maxLines = 4,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = onDiscard,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text("Discard", color = StudyColors.DangerAccent)
            }
            Button(
                onClick = { onSave(effectiveSubjectId, topic, notes) },
                modifier = Modifier.weight(1.4f),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = StudyColors.FocusAccent,
                    contentColor = StudyColors.OnFocusAccent,
                ),
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Save Session", fontWeight = FontWeight.Bold)
            }
        }
    }
}

private fun formatDuration(durationMs: Long, countUp: Boolean): String {
    val safeMs = durationMs.coerceAtLeast(0L)
    val totalSeconds = if (countUp) {
        safeMs / 1_000L
    } else {
        (safeMs + 999L) / 1_000L
    }
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

@Composable
private fun PomodoroPresetSelectorSection(
    uiState: FocusUiState,
    onSelectPreset: (String?) -> Unit,
    onCreateNewPreset: () -> Unit,
    onEditPreset: (PomodoroPreset) -> Unit,
    onDeletePreset: (PomodoroPreset) -> Unit,
    onResetBaseToClassic: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Pomodoro Presets",
                style = MaterialTheme.typography.labelLarge,
                color = StudyColors.TextSecondary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = onResetBaseToClassic,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text("Reset 25/5/15", color = StudyColors.TextSecondary)
                }
                TextButton(
                    onClick = onCreateNewPreset,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text("+ New Preset", color = StudyColors.FocusAccent)
                }
            }
        }

        val isBaseActive = uiState.activePomodoroPresetId == null && !uiState.hasOneSessionOverride
        Surface(
            onClick = { onSelectPreset(null) },
            shape = RoundedCornerShape(12.dp),
            color = if (isBaseActive) StudyColors.FocusAccentDim else StudyColors.SurfaceElevated,
            border = BorderStroke(
                width = if (isBaseActive) 1.5.dp else 1.dp,
                color = if (isBaseActive) StudyColors.FocusAccent else StudyColors.BorderSubtle,
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(
                    text = if (isBaseActive) "Default (Base) · Active" else "Default (Base)",
                    style = MaterialTheme.typography.labelLarge,
                    color = StudyColors.TextPrimary,
                )
                Text(
                    text = uiState.baseConfig.pomodoroTiming.summaryText(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = StudyColors.TextSecondary,
                )
            }
        }

        uiState.pomodoroPresets.forEach { preset ->
            val selected = uiState.activePomodoroPresetId == preset.id && !uiState.hasOneSessionOverride
            Surface(
                onClick = { onSelectPreset(preset.id) },
                shape = RoundedCornerShape(12.dp),
                color = if (selected) StudyColors.FocusAccentDim else StudyColors.SurfaceElevated,
                border = BorderStroke(
                    width = if (selected) 1.5.dp else 1.dp,
                    color = if (selected) StudyColors.FocusAccent else StudyColors.BorderSubtle,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (selected) "${preset.name} · Active" else preset.name,
                            style = MaterialTheme.typography.labelLarge,
                            color = StudyColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = preset.timing.summaryText(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = StudyColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row {
                        IconButton(
                            onClick = { onEditPreset(preset) },
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "Edit Pomodoro preset ${preset.name}",
                                tint = StudyColors.TextSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        IconButton(
                            onClick = { onDeletePreset(preset) },
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete Pomodoro preset ${preset.name}",
                                tint = StudyColors.DangerAccent,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CountdownPresetSelectorSection(
    uiState: FocusUiState,
    onSelectPreset: (String?) -> Unit,
    onCreateNewPreset: () -> Unit,
    onEditPreset: (CountdownPreset) -> Unit,
    onDeletePreset: (CountdownPreset) -> Unit,
    onResetBaseToClassic: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Countdown Presets",
                style = MaterialTheme.typography.labelLarge,
                color = StudyColors.TextSecondary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = onResetBaseToClassic,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text("Reset 30m", color = StudyColors.TextSecondary)
                }
                TextButton(
                    onClick = onCreateNewPreset,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text("+ New Preset", color = StudyColors.FocusAccent)
                }
            }
        }

        val isBaseActive = uiState.activeCountdownPresetId == null && !uiState.hasOneSessionOverride
        Surface(
            onClick = { onSelectPreset(null) },
            shape = RoundedCornerShape(12.dp),
            color = if (isBaseActive) StudyColors.FocusAccentDim else StudyColors.SurfaceElevated,
            border = BorderStroke(
                width = if (isBaseActive) 1.5.dp else 1.dp,
                color = if (isBaseActive) StudyColors.FocusAccent else StudyColors.BorderSubtle,
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(
                    text = if (isBaseActive) "Default (Base) · Active" else "Default (Base)",
                    style = MaterialTheme.typography.labelLarge,
                    color = StudyColors.TextPrimary,
                )
                Text(
                    text = "${uiState.baseConfig.customCountdownMinutes} min",
                    style = MaterialTheme.typography.bodyMedium,
                    color = StudyColors.TextSecondary,
                )
            }
        }

        uiState.countdownPresets.forEach { preset ->
            val selected = uiState.activeCountdownPresetId == preset.id && !uiState.hasOneSessionOverride
            Surface(
                onClick = { onSelectPreset(preset.id) },
                shape = RoundedCornerShape(12.dp),
                color = if (selected) StudyColors.FocusAccentDim else StudyColors.SurfaceElevated,
                border = BorderStroke(
                    width = if (selected) 1.5.dp else 1.dp,
                    color = if (selected) StudyColors.FocusAccent else StudyColors.BorderSubtle,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (selected) "${preset.name} · Active" else preset.name,
                            style = MaterialTheme.typography.labelLarge,
                            color = StudyColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = preset.summaryText(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = StudyColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row {
                        IconButton(
                            onClick = { onEditPreset(preset) },
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "Edit Countdown preset ${preset.name}",
                                tint = StudyColors.TextSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        IconButton(
                            onClick = { onDeletePreset(preset) },
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete Countdown preset ${preset.name}",
                                tint = StudyColors.DangerAccent,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PomodoroPresetEditorDialog(
    title: String,
    initialName: String,
    initialTiming: PomodoroTiming,
    onDismiss: () -> Unit,
    onSubmit: (
        name: String,
        focusText: String,
        shortBreakText: String,
        longBreakText: String,
        intervalText: String,
        onResult: (PomodoroPresetValidationResult) -> Unit,
    ) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    var focusText by rememberSaveable { mutableStateOf(initialTiming.focusMinutes.toString()) }
    var shortText by rememberSaveable { mutableStateOf(initialTiming.shortBreakMinutes.toString()) }
    var longText by rememberSaveable { mutableStateOf(initialTiming.longBreakMinutes.toString()) }
    var intervalText by rememberSaveable { mutableStateOf(initialTiming.longBreakInterval.toString()) }
    var errors by remember { mutableStateOf<PomodoroPresetValidationResult.Invalid?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudyColors.Surface,
        titleContentColor = StudyColors.TextPrimary,
        textContentColor = StudyColors.TextPrimary,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; errors = errors?.copy(nameError = null) },
                    label = { Text("Preset name") },
                    singleLine = true,
                    isError = errors?.nameError != null,
                    supportingText = errors?.nameError?.let { msg -> { Text(msg, color = StudyColors.DangerAccent) } },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = focusText,
                        onValueChange = { focusText = it.filter(Char::isDigit); errors = errors?.copy(focusError = null) },
                        label = { Text("Focus (m)") },
                        singleLine = true,
                        isError = errors?.focusError != null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = shortText,
                        onValueChange = { shortText = it.filter(Char::isDigit); errors = errors?.copy(shortBreakError = null) },
                        label = { Text("Short (m)") },
                        singleLine = true,
                        isError = errors?.shortBreakError != null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = longText,
                        onValueChange = { longText = it.filter(Char::isDigit); errors = errors?.copy(longBreakError = null) },
                        label = { Text("Long (m)") },
                        singleLine = true,
                        isError = errors?.longBreakError != null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = intervalText,
                        onValueChange = { intervalText = it.filter(Char::isDigit); errors = errors?.copy(intervalError = null) },
                        label = { Text("Every N") },
                        singleLine = true,
                        isError = errors?.intervalError != null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
                val firstNumericErr = listOfNotNull(
                    errors?.focusError,
                    errors?.shortBreakError,
                    errors?.longBreakError,
                    errors?.intervalError,
                ).firstOrNull()
                if (firstNumericErr != null) {
                    Text(firstNumericErr, style = MaterialTheme.typography.bodyMedium, color = StudyColors.DangerAccent)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSubmit(name, focusText, shortText, longText, intervalText) { res ->
                        if (res is PomodoroPresetValidationResult.Invalid) {
                            errors = res
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = StudyColors.FocusAccent,
                    contentColor = StudyColors.OnFocusAccent,
                ),
            ) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = StudyColors.TextSecondary)
            }
        },
    )
}

@Composable
private fun CountdownPresetEditorDialog(
    title: String,
    initialName: String,
    initialMinutes: Int,
    onDismiss: () -> Unit,
    onSubmit: (
        name: String,
        countdownMinutesText: String,
        onResult: (CountdownPresetValidationResult) -> Unit,
    ) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    var minutesText by rememberSaveable { mutableStateOf(initialMinutes.toString()) }
    var errors by remember { mutableStateOf<CountdownPresetValidationResult.Invalid?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudyColors.Surface,
        titleContentColor = StudyColors.TextPrimary,
        textContentColor = StudyColors.TextPrimary,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; errors = errors?.copy(nameError = null) },
                    label = { Text("Preset name") },
                    singleLine = true,
                    isError = errors?.nameError != null,
                    supportingText = errors?.nameError?.let { msg -> { Text(msg, color = StudyColors.DangerAccent) } },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = minutesText,
                    onValueChange = { minutesText = it.filter(Char::isDigit); errors = errors?.copy(countdownError = null) },
                    label = { Text("Minutes (1–240)") },
                    singleLine = true,
                    isError = errors?.countdownError != null,
                    supportingText = errors?.countdownError?.let { msg -> { Text(msg, color = StudyColors.DangerAccent) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSubmit(name, minutesText) { res ->
                        if (res is CountdownPresetValidationResult.Invalid) {
                            errors = res
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = StudyColors.FocusAccent,
                    contentColor = StudyColors.OnFocusAccent,
                ),
            ) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = StudyColors.TextSecondary)
            }
        },
    )
}
