package com.studytimer.app.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.studytimer.app.data.repository.StudyHistoryRepository
import com.studytimer.app.data.repository.TimerRepository
import com.studytimer.app.domain.companion.StudyCompanionProvider
import com.studytimer.app.domain.model.shouldEnterFullScreenOnExplicitStart
import com.studytimer.app.domain.learning.WeeklyGoalProgressCalculator
import com.studytimer.app.domain.stats.StatsPeriodMode
import kotlinx.coroutines.delay
import com.studytimer.app.ui.companion.CompanionScreen
import com.studytimer.app.ui.companion.CompanionViewModel
import com.studytimer.app.ui.focus.FocusScreen
import com.studytimer.app.ui.focus.FocusViewModel
import com.studytimer.app.ui.history.HistoryViewModel
import com.studytimer.app.ui.history.SessionHistoryScreen
import com.studytimer.app.ui.history.StatsOverviewScreen
import com.studytimer.app.ui.history.SubjectsScreen
import com.studytimer.app.ui.settings.SettingsScreen
import com.studytimer.app.ui.settings.SettingsViewModel
import com.studytimer.app.ui.theme.StudyColors

private const val ROUTE_HISTORY = "statistics/history"
private const val ROUTE_SUBJECTS = "statistics/subjects"
private const val ROUTE_COMPANION = "statistics/companion"
private const val ROUTE_DATA_PRIVACY = "settings/data_privacy"

/**
 * Centered 3-tab navigation: Stats · Focus · Settings.
 * Focus is both the start destination and center anchor; optional Study Planner lives under Stats.
 */
private enum class AppDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
) {
    STATISTICS("statistics", "Stats", Icons.Rounded.BarChart),
    FOCUS("focus", "Focus", Icons.Rounded.Timer),
    SETTINGS("settings", "Settings", Icons.Rounded.Settings),
}

@Composable
fun StudyTimerApp(
    timerRepository: TimerRepository,
    studyHistoryRepository: StudyHistoryRepository,
    weeklyGoalCalculator: WeeklyGoalProgressCalculator,
    studyCompanionProvider: StudyCompanionProvider,
    isFullScreenClock: Boolean,
    isInPipMode: Boolean = false,
    startInFullScreenEnabled: Boolean = false,
    onFullScreenClockChange: (Boolean) -> Unit,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: AppDestination.FOCUS.route

    val focusViewModel: FocusViewModel = viewModel(
        factory = FocusViewModel.factory(timerRepository, studyHistoryRepository),
    )
    val historyViewModel: HistoryViewModel = viewModel(
        factory = HistoryViewModel.factory(studyHistoryRepository, weeklyGoalCalculator),
    )
    val companionViewModel: CompanionViewModel = viewModel(
        factory = CompanionViewModel.factory(
            historyRepository = studyHistoryRepository,
            timerRepository = timerRepository,
            provider = studyCompanionProvider,
        ),
    )
    val settingsViewModel: SettingsViewModel = viewModel(
        factory = SettingsViewModel.factory(timerRepository),
    )

    val focusUiState by focusViewModel.uiState.collectAsStateWithLifecycle()
    val historyUiState by historyViewModel.uiState.collectAsStateWithLifecycle()
    val companionUiState by companionViewModel.uiState.collectAsStateWithLifecycle()
    val settingsUiState by settingsViewModel.uiState.collectAsStateWithLifecycle()

    val navigateToTopDestination: (AppDestination) -> Unit = { destination ->
        if (destination != AppDestination.FOCUS && isFullScreenClock) {
            onFullScreenClockChange(false)
        }
        navController.navigate(destination.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    LaunchedEffect(currentRoute) {
        if (currentRoute != AppDestination.FOCUS.route && isFullScreenClock) {
            onFullScreenClockChange(false)
        }
    }

    val activeFullScreen = (isFullScreenClock && currentRoute == AppDestination.FOCUS.route) || isInPipMode
    BackHandler(enabled = activeFullScreen) {
        onFullScreenClockChange(false)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        historyViewModel.refreshClockContext()
        companionViewModel.refreshClockContext()
    }

    Scaffold(
        containerColor = StudyColors.Canvas,
        bottomBar = {
            if (!activeFullScreen) {
                NavigationBar(
                    containerColor = StudyColors.Surface,
                    contentColor = StudyColors.TextPrimary,
                ) {
                    AppDestination.entries.forEach { destination ->
                        val selected = currentRoute == destination.route ||
                            (destination == AppDestination.STATISTICS && currentRoute.startsWith("statistics/")) ||
                            (destination == AppDestination.SETTINGS && currentRoute.startsWith("settings/"))
                        NavigationBarItem(
                            selected = selected,
                            onClick = { navigateToTopDestination(destination) },
                            icon = { Icon(destination.icon, contentDescription = destination.label) },
                            label = { Text(destination.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = StudyColors.FocusAccent,
                                selectedTextColor = StudyColors.FocusAccent,
                                indicatorColor = StudyColors.FocusAccentDim,
                                unselectedIconColor = StudyColors.TextSecondary,
                                unselectedTextColor = StudyColors.TextSecondary,
                            ),
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = AppDestination.FOCUS.route,
            modifier = if (activeFullScreen) Modifier else Modifier.padding(innerPadding),
        ) {
            composable(AppDestination.FOCUS.route) {
                FocusScreen(
                    uiState = focusUiState,
                    isFullScreen = activeFullScreen,
                    isInPipMode = isInPipMode,
                    onToggleFullScreen = onFullScreenClockChange,
                    onStart = {
                        focusViewModel.onStart()
                        if (shouldEnterFullScreenOnExplicitStart(startInFullScreenEnabled)) {
                            onFullScreenClockChange(true)
                        }
                    },
                    onPause = focusViewModel::onPause,
                    onResume = focusViewModel::onResume,
                    onReset = focusViewModel::onReset,
                    onFinishEarly = focusViewModel::onFinishEarly,
                    onFinishAndSave = focusViewModel::onFinishAndSave,
                    onOpenDraftEditor = focusViewModel::onOpenDraftEditor,
                    onDismissDraftEditor = focusViewModel::onDismissDraftEditor,
                    onCreateSubjectInline = focusViewModel::onCreateSubjectInline,
                    onSetClockFontStyle = focusViewModel::onSetClockFontStyle,
                    onSetClockBackgroundStyle = focusViewModel::onSetClockBackgroundStyle,
                    onSetKeepScreenOn = focusViewModel::onSetKeepScreenOn,
                    onCustomBackgroundSaved = focusViewModel::onCustomBackgroundSaved,
                    onCustomBackgroundRemoved = focusViewModel::onCustomBackgroundRemoved,
                    onSkipPhase = focusViewModel::onSkipPhase,
                    onStopCycle = focusViewModel::onStopCycle,
                    onSelectMode = focusViewModel::onSelectMode,
                    onSelectPomodoroPreset = focusViewModel::onSelectPomodoroPreset,
                    onSelectCountdownPreset = focusViewModel::onSelectCountdownPreset,
                    onStartOpenBreak = focusViewModel::onStartOpenBreak,
                    onExtendBreak = focusViewModel::onExtendBreak,
                    onToggleFocusDoNotDisturb = focusViewModel::toggleFocusDoNotDisturb,
                    onClearOneSessionOverride = focusViewModel::onClearOneSessionOverride,
                    onSaveInlinePomodoro = focusViewModel::onSaveInlinePomodoro,
                    onSaveInlineCountdown = focusViewModel::onSaveInlineCountdown,
                    onCreatePomodoroPreset = focusViewModel::onCreatePomodoroPreset,
                    onUpdatePomodoroPreset = focusViewModel::onUpdatePomodoroPreset,
                    onDeletePomodoroPreset = focusViewModel::onDeletePomodoroPreset,
                    onResetBasePomodoroToClassic = focusViewModel::onResetBasePomodoroToClassic,
                    onCreateCountdownPreset = focusViewModel::onCreateCountdownPreset,
                    onUpdateCountdownPreset = focusViewModel::onUpdateCountdownPreset,
                    onDeleteCountdownPreset = focusViewModel::onDeleteCountdownPreset,
                    onResetBaseCountdownToClassic = focusViewModel::onResetBaseCountdownToClassic,
                    onDismissRecoveryNotice = focusViewModel::onDismissRecoveryNotice,
                    onDismissExactAlarmBanner = focusViewModel::onDismissExactAlarmBanner,
                    onSaveDraft = focusViewModel::onSaveDraft,
                    onDiscardDraft = focusViewModel::onDiscardDraft,
                )
            }

            composable(AppDestination.STATISTICS.route) {
                val statsLifecycleOwner = LocalLifecycleOwner.current
                LaunchedEffect(statsLifecycleOwner, historyUiState.statsPeriodMode, historyUiState.studyStreak != null) {
                    statsLifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                        historyViewModel.refreshClockContext()
                        if (historyUiState.statsPeriodMode == StatsPeriodMode.ROLLING || historyUiState.studyStreak != null) {
                            while (true) {
                                val nowMs = timerRepository.clockProvider.sample().wallClockMs
                                val delayMs = (60_000L - (nowMs % 60_000L)).coerceIn(1_000L, 60_000L)
                                delay(delayMs)
                                historyViewModel.refreshClockContext()
                            }
                        }
                    }
                }
                StatsOverviewScreen(
                    uiState = historyUiState,
                    onSelectRange = historyViewModel::selectRange,
                    onOpenHistory = { navController.navigate(ROUTE_HISTORY) },
                    onOpenSubjects = { navController.navigate(ROUTE_SUBJECTS) },
                    onSaveDailyTarget = historyViewModel::saveDailyStudyTarget,
                    onClearDailyTarget = { historyViewModel.clearDailyStudyTarget() },
                    onAddSubjectGoal = historyViewModel::addSubjectGoal,
                    onUpdateSubjectGoal = historyViewModel::updateSubjectGoal,
                    onDeleteSubjectGoal = { id -> historyViewModel.deleteSubjectGoal(id) },
                    onAddManualSession = historyViewModel::addManualSession,
                    onUpdateSession = historyViewModel::updateSession,
                    onDeleteSession = { id -> historyViewModel.deleteSession(id) },
                )
            }

            composable(ROUTE_HISTORY) {
                SessionHistoryScreen(
                    uiState = historyUiState,
                    onBack = { navController.popBackStack() },
                    onUpdateSession = historyViewModel::updateSession,
                    onDeleteSession = { id -> historyViewModel.deleteSession(id) },
                )
            }

            composable(ROUTE_SUBJECTS) {
                SubjectsScreen(
                    uiState = historyUiState,
                    onBack = { navController.popBackStack() },
                    onAddSubject = historyViewModel::addSubject,
                    onRenameSubject = historyViewModel::renameSubject,
                    onCountSessionsForSubject = historyViewModel::countSessionsForSubject,
                    onDeleteSubject = { id -> historyViewModel.deleteSubject(id) },
                )
            }

            composable(ROUTE_COMPANION) {
                CompanionScreen(
                    uiState = companionUiState,
                    onBuildPlan = companionViewModel::buildPlan,
                    onClearPlan = companionViewModel::clearPlan,
                    onOpenFocus = { navigateToTopDestination(AppDestination.FOCUS) },
                    onBack = { navController.popBackStack() },
                )
            }

            composable(AppDestination.SETTINGS.route) {
                SettingsScreen(
                    exactAlarmGranted = focusUiState.exactAlarmGranted,
                    uiState = settingsUiState,
                    onUpdateGlobalAutoTransitions = settingsViewModel::updateGlobalAutoTransitions,
                    onSetThemeMode = settingsViewModel::setThemeMode,
                    onSetAccentPalette = settingsViewModel::setAccentPalette,
                    onSetPipOnHomeFromFullScreen = settingsViewModel::setPipOnHomeFromFullScreen,
                    onSetStartInFullScreen = settingsViewModel::setStartInFullScreen,
                    onSetQuickPause = settingsViewModel::setQuickPause,
                    onSetStatsPeriodMode = settingsViewModel::setStatsPeriodMode,
                    onSetCompletionSound = settingsViewModel::setCompletionSound,
                    onSetBreakSound = settingsViewModel::setBreakSound,
                    onSetShowStudyStreak = settingsViewModel::setShowStudyStreak,
                    onSetAnimateClockBackground = settingsViewModel::setAnimateClockBackground,
                    onImportStudyAudio = settingsViewModel::importStudyAudio,
                    onRemoveStudyAudio = settingsViewModel::removeStudyAudio,
                    onSetStudyAudioEnabled = settingsViewModel::setStudyAudioEnabled,
                    onSetStudyAudioVolume = settingsViewModel::setStudyAudioVolume,
                    onSetCompletionVibration = settingsViewModel::setCompletionVibration,
                    onImportCustomSound = settingsViewModel::importCustomSound,
                    onRemoveCustomSound = settingsViewModel::removeCustomSound,
                    onSuggestedBackupFileName = settingsViewModel::suggestedBackupFileName,
                    onSaveBackupToUri = settingsViewModel::savePortableBackupToUri,
                    onBackupSaveCancelled = settingsViewModel::onBackupSaveCancelled,
                    onInspectBackupForRestore = settingsViewModel::inspectBackupForRestore,
                    onBackupPickerCancelled = settingsViewModel::onBackupPickerCancelled,
                    onConfirmPendingRestore = settingsViewModel::confirmPendingRestore,
                    onCancelPendingRestore = settingsViewModel::cancelPendingRestore,
                    onEraseAllStudyData = settingsViewModel::eraseAllStudyData,
                )
            }
        }
    }
}
