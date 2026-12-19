package com.studytimer.app

import android.Manifest
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.graphics.drawable.Icon
import android.content.pm.PackageManager
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.studytimer.app.domain.model.ActiveTimerState
import com.studytimer.app.domain.model.AppearanceSettings
import com.studytimer.app.data.os.timerActionPendingIntent
import com.studytimer.app.data.os.StudyAudioService
import com.studytimer.app.domain.model.AlertSettings
import com.studytimer.app.domain.model.isBreak
import com.studytimer.app.domain.model.OngoingNotificationAction
import com.studytimer.app.domain.model.TimerStatus
import com.studytimer.app.domain.timer.TimerActionTarget
import com.studytimer.app.domain.model.shouldEnterPipOnUserLeave
import com.studytimer.app.domain.model.shouldKeepScreenOn
import com.studytimer.app.ui.navigation.StudyTimerApp
import com.studytimer.app.ui.theme.StudyTimerTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var pipEligible by mutableStateOf(false)
    private var isInPipMode by mutableStateOf(false)
    private var deviceSupportsPip: Boolean = false
    private var pipParams: PictureInPictureParams? = null

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) lifecycleScope.launch { (application as StudyTimerApplication).timerRepository.reconcile() }
    }

    private fun offerNotificationsOnce() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || isInPictureInPictureMode) return
        val prefs = getPreferences(MODE_PRIVATE)
        if (prefs.getBoolean("notification_choice_offered", false)) return
        prefs.edit { putBoolean("notification_choice_offered", true) }
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        deviceSupportsPip = packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        isInPipMode = isInPictureInPictureMode

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        val app = application as StudyTimerApplication
        offerNotificationsOnce()
        setContent {
            val appearance by app.preferencesRepository.appearanceSettingsFlow
                .collectAsStateWithLifecycle(initialValue = AppearanceSettings())
            val activeTimerState by app.timerRepository.activeTimerStateFlow
                .collectAsStateWithLifecycle(initialValue = ActiveTimerState.initial())
            val alerts by app.preferencesRepository.alertSettingsFlow
                .collectAsStateWithLifecycle(initialValue = AlertSettings())
            var isFullScreenClock by rememberSaveable { mutableStateOf(false) }

            val canEnterPip = shouldEnterPipOnUserLeave(
                pipEnabled = appearance.pipOnHomeFromFullScreenEnabled,
                isFullScreenClock = isFullScreenClock,
                timerStatus = activeTimerState.status,
                deviceSupportsPip = deviceSupportsPip,
            )

            LaunchedEffect(canEnterPip, isInPipMode, activeTimerState, deviceSupportsPip) {
                pipEligible = canEnterPip
                if (deviceSupportsPip) {
                    val builder = PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9))
                    val actions = if (canEnterPip || isInPipMode) pipActions(activeTimerState) else emptyList()
                    builder.setActions(actions)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        builder.setAutoEnterEnabled(canEnterPip)
                    }
                    val params = builder.build()
                    pipParams = params
                    runCatching { setPictureInPictureParams(params) }
                }
            }

            val systemDark = isSystemInDarkTheme()
            val isDark = appearance.themeMode.resolvesToDark(systemDark)

            SideEffect {
                val barStyle = if (isDark) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(
                    statusBarStyle = barStyle,
                    navigationBarStyle = barStyle,
                )
                window.decorView.setBackgroundColor(
                    if (isDark) 0xFF11100E.toInt() else 0xFFF6F1E7.toInt()
                )
            }

            DisposableEffect(isFullScreenClock, isInPipMode) {
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                if (isFullScreenClock || isInPipMode) {
                    controller.hide(WindowInsetsCompat.Type.systemBars())
                } else {
                    controller.show(WindowInsetsCompat.Type.systemBars())
                }
                onDispose {
                    controller.show(WindowInsetsCompat.Type.systemBars())
                }
            }

            val lifecycleOwner = LocalLifecycleOwner.current
            var isForegrounded by remember(lifecycleOwner) {
                mutableStateOf(
                    lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                )
            }
            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                isForegrounded = true
            }
            LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
                isForegrounded = false
            }

            val startAudio = isForegrounded && alerts.studyAudio.enabled && alerts.studyAudio.trackId != null &&
                activeTimerState.status == TimerStatus.RUNNING && !activeTimerState.phase.isBreak()
            LaunchedEffect(startAudio) {
                if (startAudio) {
                    try {
                        ContextCompat.startForegroundService(
                            this@MainActivity, Intent(this@MainActivity, StudyAudioService::class.java),
                        )
                    } catch (_: IllegalStateException) {
                        // Android stopped considering the activity visible before starting the service.
                    }
                }
            }

            val keepAwake = shouldKeepScreenOn(
                keepScreenOnEnabled = appearance.keepScreenOnWhileRunning,
                timerStatus = activeTimerState.status,
                isUiForegrounded = isForegrounded || isInPipMode,
            )

            DisposableEffect(keepAwake) {
                if (keepAwake) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                onDispose {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            StudyTimerTheme(
                themeMode = appearance.themeMode,
                accentPalette = appearance.accentPalette,
            ) {
                StudyTimerApp(
                    timerRepository = app.timerRepository,
                    studyHistoryRepository = app.studyHistoryRepository,
                    weeklyGoalCalculator = app.weeklyGoalProgressCalculator,
                    studyCompanionProvider = app.studyCompanionProvider,
                    isFullScreenClock = isFullScreenClock,
                    isInPipMode = isInPipMode,
                    startInFullScreenEnabled = appearance.startInFullScreenEnabled,
                    onFullScreenClockChange = { isFullScreenClock = it },
                )
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && pipEligible && !isInPictureInPictureMode) {
            pipParams?.let { params -> runCatching { enterPictureInPictureMode(params) } }
        }
    }

    private fun pipActions(state: ActiveTimerState): List<RemoteAction> {
        if (state.phase.isBreak() && state.status == TimerStatus.RUNNING) return emptyList()
        val target = TimerActionTarget.fromState(state) ?: return emptyList()
        val (action, icon, label) = when (state.status) {
            TimerStatus.RUNNING -> Triple(OngoingNotificationAction.PAUSE, android.R.drawable.ic_media_pause, "Pause")
            TimerStatus.PAUSED -> Triple(OngoingNotificationAction.RESUME, android.R.drawable.ic_media_play, "Resume")
            TimerStatus.IDLE -> return emptyList()
        }
        return listOf(RemoteAction(
            Icon.createWithResource(this, icon), label, label, timerActionPendingIntent(this, action, target),
        ))
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipMode = isInPictureInPictureMode
    }

    override fun onResume() {
        super.onResume()
        isInPipMode = isInPictureInPictureMode
        val app = application as StudyTimerApplication
        lifecycleScope.launch {
            app.timerRepository.reconcile()
        }
    }
}
