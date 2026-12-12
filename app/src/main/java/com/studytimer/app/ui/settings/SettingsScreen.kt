package com.studytimer.app.ui.settings

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.studytimer.app.data.os.AlertSoundPreviewPlayer
import com.studytimer.app.data.os.TimerNotificationHelper
import com.studytimer.app.domain.model.AccentPalette
import com.studytimer.app.domain.model.BreakSound
import com.studytimer.app.domain.model.StudyAudioSettings
import androidx.compose.material3.Slider
import com.studytimer.app.domain.model.CompletionSound
import com.studytimer.app.domain.model.ThemeMode
import com.studytimer.app.domain.stats.StatsPeriodMode
import com.studytimer.app.ui.theme.StudyColors
import com.studytimer.app.ui.theme.accentPreviewColor

private enum class NotificationAvailability {
    ENABLED,
    DENIED_API33_PLUS,
    DISABLED_IN_SYSTEM_SETTINGS,
}

private fun evaluateNotificationAvailability(context: Context): NotificationAvailability {
    val systemEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val runtimeGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        when {
            runtimeGranted && systemEnabled -> NotificationAvailability.ENABLED
            !runtimeGranted -> NotificationAvailability.DENIED_API33_PLUS
            else -> NotificationAvailability.DISABLED_IN_SYSTEM_SETTINGS
        }
    } else {
        if (systemEnabled) {
            NotificationAvailability.ENABLED
        } else {
            NotificationAvailability.DISABLED_IN_SYSTEM_SETTINGS
        }
    }
}

private fun openAppNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    }
    runCatching { context.startActivity(intent) }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun SettingsScreen(
    uiState: SettingsUiState,
    onUpdateGlobalAutoTransitions: (autoStartBreak: Boolean, autoStartNextFocus: Boolean) -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetAccentPalette: (AccentPalette) -> Unit,
    onSetPipOnHomeFromFullScreen: (Boolean) -> Unit,
    onSetStartInFullScreen: (Boolean) -> Unit,
    onSetQuickPause: (Boolean) -> Unit,
    onSetStatsPeriodMode: (StatsPeriodMode) -> Unit,
    onSetCompletionSound: (CompletionSound) -> Unit,
    onSetBreakSound: (Boolean, BreakSound) -> Unit,
    onSetShowStudyStreak: (Boolean) -> Unit,
    onSetAnimateClockBackground: (Boolean) -> Unit,
    onImportStudyAudio: (Context, Uri, (Boolean) -> Unit) -> Unit,
    onRemoveStudyAudio: (Context) -> Unit,
    onSetStudyAudioEnabled: (Boolean) -> Unit,
    onSetStudyAudioVolume: (Int) -> Unit,
    onSetCompletionVibration: (Boolean) -> Unit,
    onImportCustomSound: (Context, Uri, (String) -> Unit) -> Unit,
    onRemoveCustomSound: (Context) -> Unit,
    onSuggestedBackupFileName: () -> String,
    onSaveBackupToUri: (Context, Uri) -> Unit,
    onBackupSaveCancelled: () -> Unit,
    onInspectBackupForRestore: (Context, Uri) -> Unit,
    onBackupPickerCancelled: () -> Unit,
    onConfirmPendingRestore: (Context) -> Unit,
    onCancelPendingRestore: () -> Unit,
    onEraseAllStudyData: () -> Unit,
) {
    val context = LocalContext.current
    val previewPlayer = remember(context) { AlertSoundPreviewPlayer(context) }
    val timerNotifier = remember(context) { TimerNotificationHelper(context) }
    var previewError by remember { mutableStateOf<String?>(null) }
    DisposableEffect(previewPlayer) {
        onDispose { previewPlayer.stop() }
    }

    var notificationAvailability by remember { mutableStateOf(evaluateNotificationAvailability(context)) }
    var requestedNotificationInSession by rememberSaveable { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ ->
        notificationAvailability = evaluateNotificationAvailability(context)
    }

    val soundPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            previewError = null
            onImportCustomSound(context, uri) { fileName ->
                previewPlayer.playPreview(
                    sound = CompletionSound.CUSTOM,
                    customSoundFileName = fileName,
                    onError = { err -> previewError = err },
                )
            }
        }
    }

    val saveBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            onSaveBackupToUri(context, uri)
        } else {
            onBackupSaveCancelled()
        }
    }

    val openBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            onInspectBackupForRestore(context, uri)
        } else {
            onBackupPickerCancelled()
        }
    }

    var showEraseAllDialog by remember { mutableStateOf(false) }
    var showRemoveSoundDialog by remember { mutableStateOf(false) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        notificationAvailability = evaluateNotificationAvailability(context)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        previewPlayer.stop()
    }

    val prefs = uiState.preferences
    val appearance = uiState.appearance
    val alerts = uiState.alertSettings

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudyColors.Canvas)
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall, color = StudyColors.TextPrimary)

        // 1. Global Auto-Start Transitions card (near top, applies across all presets & modes)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = StudyColors.Surface,
            border = BorderStroke(1.dp, StudyColors.BorderSubtle),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Timer Transitions",
                    style = MaterialTheme.typography.titleMedium,
                    color = StudyColors.TextPrimary,
                )
                SettingsToggleRow(
                    title = "Auto-start breaks",
                    subtitle = "After Pomodoro focus or Countdown ends.",
                    checked = prefs.effectiveAutoStartBreak,
                    onCheckedChange = { checked ->
                        onUpdateGlobalAutoTransitions(checked, prefs.effectiveAutoStartNextFocus)
                    },
                )
                HorizontalDivider(color = StudyColors.BorderSubtle)
                SettingsToggleRow(
                    title = "Auto-start next focus",
                    subtitle = "After breaks, resumes Focus or starts next Pomodoro.",
                    checked = prefs.effectiveAutoStartNextFocus,
                    onCheckedChange = { checked ->
                        onUpdateGlobalAutoTransitions(prefs.effectiveAutoStartBreak, checked)
                    },
                )

            }
        }

        val notificationsEnabled = notificationAvailability == NotificationAvailability.ENABLED
        SettingsCard {
            SettingsToggleRow(
                title = "Notifications",
                subtitle = null,
                checked = notificationsEnabled,
                onCheckedChange = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        notificationAvailability == NotificationAvailability.DENIED_API33_PLUS
                    ) {
                        val activity = context.findActivity()
                        val showRationale = activity != null && ActivityCompat.shouldShowRequestPermissionRationale(
                            activity, Manifest.permission.POST_NOTIFICATIONS,
                        )
                        if (!requestedNotificationInSession || showRationale) {
                            requestedNotificationInSession = true
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            openAppNotificationSettings(context)
                        }
                    } else {
                        openAppNotificationSettings(context)
                    }
                },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    onClick = { openAppNotificationSettings(context) },
                ) { Text("Android settings") }
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    enabled = notificationsEnabled,
                    onClick = {
                        previewPlayer.stop()
                        timerNotifier.sendTestNotification(alerts)?.let { message ->
                            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                        }
                    },
                ) { Text("Test notification") }
            }
        }

        // 3. Timer Alerts (Built-in previews, local sound import, and vibration)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = StudyColors.Surface,
            border = BorderStroke(1.dp, StudyColors.BorderSubtle),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Study ends",
                        style = MaterialTheme.typography.titleMedium,
                        color = StudyColors.TextPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    PreviewToneButton(
                        enabled = alerts.completionSound != CompletionSound.SILENT,
                        onClick = {
                            previewError = null
                            previewPlayer.playPreview(
                                sound = alerts.completionSound,
                                customSoundFileName = alerts.customSoundFileName,
                                onError = { err -> previewError = err },
                            )
                        },
                    )
                }

                val soundChoices = remember(alerts.hasCustomSound) {
                    buildList {
                        add(CompletionSound.SYSTEM_DEFAULT)
                        add(CompletionSound.GENTLE_CHIME)
                        add(CompletionSound.SOFT_BELL)
                        if (alerts.hasCustomSound) add(CompletionSound.CUSTOM)
                        add(CompletionSound.SILENT)
                    }
                }

                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(soundChoices, key = { it.name }) { sound ->
                        val chipLabel = if (sound == CompletionSound.CUSTOM) {
                            alerts.customSoundDisplayName?.take(20) ?: "Custom"
                        } else {
                            sound.label
                        }
                        FilterChip(
                            selected = alerts.completionSound == sound,
                            onClick = {
                                previewError = null
                                onSetCompletionSound(sound)
                                if (sound != CompletionSound.SILENT) {
                                    previewPlayer.playPreview(
                                        sound = sound,
                                        customSoundFileName = alerts.customSoundFileName,
                                        onError = { err -> previewError = err },
                                    )
                                } else {
                                    previewPlayer.stop()
                                }
                            },
                            label = { Text(chipLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = StudyColors.FocusAccentDim,
                                selectedLabelColor = StudyColors.TextPrimary,
                                containerColor = StudyColors.SurfaceElevated,
                                labelColor = StudyColors.TextSecondary,
                            ),
                        )
                    }
                }

                val importedSoundName = alerts.customSoundDisplayName?.takeIf { it.isNotBlank() } ?: "Custom sound"
                if (alerts.hasCustomSound) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = StudyColors.SurfaceElevated,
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
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AudioFile,
                                    contentDescription = null,
                                    tint = StudyColors.FocusAccent,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = importedSoundName,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = StudyColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Text(
                                text = "Stored privately in Zaman. Choosing another file replaces this sound.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = StudyColors.TextSecondary,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        soundPickerLauncher.launch(arrayOf("audio/*"))
                                    },
                                    enabled = !uiState.isImportingSound,
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                ) {
                                    Text(
                                        text = if (uiState.isImportingSound) "Importing…" else "Replace Sound",
                                        maxLines = 1,
                                    )
                                }
                                TextButton(
                                    onClick = { showRemoveSoundDialog = true },
                                    enabled = !uiState.isImportingSound,
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .semantics { contentDescription = "Remove $importedSoundName" },
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = null,
                                        tint = StudyColors.DangerAccent,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Remove $importedSoundName",
                                        color = StudyColors.DangerAccent,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    OutlinedButton(
                        onClick = {
                            soundPickerLauncher.launch(arrayOf("audio/*"))
                        },
                        enabled = !uiState.isImportingSound,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AudioFile,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (uiState.isImportingSound) "Importing…" else "Import Local Sound")
                    }
                }

                when (val status = uiState.soundImportStatus) {
                    DataOperationStatus.Idle -> Unit
                    is DataOperationStatus.Success -> Unit
                    is DataOperationStatus.Info -> Text(
                        text = status.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = StudyColors.TextSecondary,
                    )
                    is DataOperationStatus.Error -> Text(
                        text = status.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = StudyColors.DangerAccent,
                    )
                }

                HorizontalDivider(color = StudyColors.BorderSubtle)

                SettingsToggleRow(
                    title = "Vibrate with timer alerts",
                    subtitle = null,
                    checked = alerts.vibrationEnabled,
                    onCheckedChange = onSetCompletionVibration,
                )
                val studySoundLabel = if (alerts.completionSound == CompletionSound.CUSTOM) {
                    importedSoundName
                } else {
                    "Study tone · ${alerts.completionSound.label}"
                }
                BreakSoundPicker(
                    title = "Break starts",
                    studySoundLabel = studySoundLabel,
                    selected = alerts.breakStartSound,
                ) { sound ->
                    onSetBreakSound(true, sound)
                    previewError = null
                    previewPlayer.playPreview(
                        sound.completionSound(alerts.completionSound),
                        alerts.customSoundFileName,
                    ) { previewError = it }
                }
                BreakSoundPicker(
                    title = "Break ends",
                    studySoundLabel = studySoundLabel,
                    selected = alerts.breakEndSound,
                ) { sound ->
                    onSetBreakSound(false, sound)
                    previewError = null
                    previewPlayer.playPreview(
                        sound.completionSound(alerts.completionSound),
                        alerts.customSoundFileName,
                    ) { previewError = it }
                }
                previewError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodyMedium,
                        color = StudyColors.DangerAccent,
                    )
                }
            }
        }

        StudyAudioCard(
            settings = uiState.alertSettings.studyAudio,
            previewPlayer = previewPlayer,
            onImport = { uri, onResult -> onImportStudyAudio(context, uri, onResult) },
            onRemove = { onRemoveStudyAudio(context) },
            onSetEnabled = onSetStudyAudioEnabled,
            onSetVolume = onSetStudyAudioVolume,
        )

        SettingsCard("Clock controls") {
            val deviceSupportsPip = remember(context) {
                context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
            }
            SettingsToggleRow(
                title = "Start sessions in Full Screen",
                subtitle = "Open full-screen clock on Start.",
                checked = appearance.startInFullScreenEnabled,
                onCheckedChange = onSetStartInFullScreen,
            )
            SettingsToggleRow(
                title = "Quick Pause",
                subtitle = "Tap the clock to pause or resume.",
                checked = appearance.quickPauseEnabled,
                onCheckedChange = onSetQuickPause,
            )
            SettingsToggleRow(
                title = "Animate GIF backgrounds",
                subtitle = "Turn off to show a still frame.",
                checked = appearance.animateClockBackground,
                onCheckedChange = onSetAnimateClockBackground,
            )
            SettingsToggleRow(
                title = "Picture-in-Picture from Full Screen",
                subtitle = if (deviceSupportsPip) {
                    "Floating timer when pressing Home from full screen."
                } else {
                    "Picture-in-Picture is not supported on this device."
                },
                checked = deviceSupportsPip && appearance.pipOnHomeFromFullScreenEnabled,
                onCheckedChange = { enabled ->
                    if (deviceSupportsPip) onSetPipOnHomeFromFullScreen(enabled)
                },
            )
        }

        // Stats period window preference
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = StudyColors.Surface,
            border = BorderStroke(1.dp, StudyColors.BorderSubtle),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Stats Periods",
                    style = MaterialTheme.typography.titleMedium,
                    color = StudyColors.TextPrimary,
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    StatsPeriodMode.entries.forEachIndexed { index, mode ->
                        SegmentedButton(
                            selected = uiState.statsPeriodMode == mode,
                            onClick = { onSetStatsPeriodMode(mode) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = StatsPeriodMode.entries.size,
                            ),
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = StudyColors.FocusAccentDim,
                                activeContentColor = StudyColors.TextPrimary,
                                inactiveContainerColor = StudyColors.SurfaceElevated,
                                inactiveContentColor = StudyColors.TextSecondary,
                                activeBorderColor = StudyColors.FocusAccent,
                                inactiveBorderColor = StudyColors.BorderSubtle,
                            ),
                        ) {
                            Text(mode.label, maxLines = 1)
                        }
                    }
                }
                Text(
                    text = when (uiState.statsPeriodMode) {
                        StatsPeriodMode.CALENDAR -> "Calendar periods: Today, This week (Mon–Sun), and This month."
                        StatsPeriodMode.ROLLING -> "Rolling windows ending now: Last 24 hours, Last 7 days, and Last 30 days."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = StudyColors.TextSecondary,
                )
                SettingsToggleRow(
                    title = "Daily target streak",
                    subtitle = "Count consecutive days that meet your current target.",
                    checked = uiState.appearance.showStudyStreak,
                    onCheckedChange = onSetShowStudyStreak,
                )
            }
        }

        // Appearance card (compact Theme & Accent; clock font/background/awake live in Full Screen)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = StudyColors.Surface,
            border = BorderStroke(1.dp, StudyColors.BorderSubtle),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Appearance",
                    style = MaterialTheme.typography.titleMedium,
                    color = StudyColors.TextPrimary,
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    ThemeMode.entries.forEachIndexed { index, mode ->
                        SegmentedButton(
                            selected = appearance.themeMode == mode,
                            onClick = { onSetThemeMode(mode) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = ThemeMode.entries.size,
                            ),
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = StudyColors.FocusAccentDim,
                                activeContentColor = StudyColors.TextPrimary,
                                inactiveContainerColor = StudyColors.SurfaceElevated,
                                inactiveContentColor = StudyColors.TextSecondary,
                                activeBorderColor = StudyColors.FocusAccent,
                                inactiveBorderColor = StudyColors.BorderSubtle,
                            ),
                        ) {
                            Text(mode.label, maxLines = 1)
                        }
                    }
                }
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(AccentPalette.entries, key = { it.name }) { palette ->
                        val swatch = accentPreviewColor(palette, isDark = StudyColors.IsDark)
                        FilterChip(
                            selected = appearance.accentPalette == palette,
                            onClick = { onSetAccentPalette(palette) },
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(swatch)
                                )
                            },
                            label = { Text(palette.label, maxLines = 1) },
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
        }

        // Direct Portable Backup, Restore & Erase controls
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = StudyColors.Surface,
            border = BorderStroke(1.dp, StudyColors.BorderSubtle),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Backup & Data",
                    style = MaterialTheme.typography.titleMedium,
                    color = StudyColors.TextPrimary,
                )
                Text(
                    text = "Offline local storage. Backups include data, goals, presets, settings, and custom media.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = StudyColors.TextSecondary,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FilledTonalButton(
                        onClick = { saveBackupLauncher.launch(onSuggestedBackupFileName()) },
                        enabled = !uiState.isDataOperationRunning,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = StudyColors.FocusAccentDim,
                            contentColor = StudyColors.TextPrimary,
                        ),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Save Backup", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = {
                            openBackupLauncher.launch(
                                arrayOf("application/json", "text/plain", "*/*")
                            )
                        },
                        enabled = !uiState.isDataOperationRunning,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, StudyColors.BorderSubtle),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            "Restore Backup",
                            color = StudyColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                OutlinedButton(
                    onClick = { showEraseAllDialog = true },
                    enabled = !uiState.isDataOperationRunning,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, StudyColors.DangerAccent.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Erase Study Data", color = StudyColors.DangerAccent)
                }

                when (val status = uiState.dataOperationStatus) {
                    DataOperationStatus.Idle -> Unit
                    is DataOperationStatus.Success -> Text(
                        text = status.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = StudyColors.BreakAccent,
                    )
                    is DataOperationStatus.Info -> Text(
                        text = status.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = StudyColors.TextSecondary,
                    )
                    is DataOperationStatus.Error -> Text(
                        text = status.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = StudyColors.DangerAccent,
                    )
                }
            }
        }

        TextButton(
            onClick = {
                val sourceUrl = Uri.parse("https://github.com/yi435/Zaman-offline-Android-study-timer")
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, sourceUrl))
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(context, "No browser available", Toast.LENGTH_SHORT).show()
                }
            },
            modifier = Modifier.align(Alignment.CenterHorizontally),
        ) {
            Text("Zaman on GitHub")
            Spacer(modifier = Modifier.width(6.dp))
            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
        }
    }

    val pendingBackup = uiState.pendingBackupRestore
    if (pendingBackup != null) {
        val scopeNote = if (pendingBackup.settings != null) {
            "This replaces your current subjects, saved sessions, study goals, presets, settings, and custom media with this backup (schema v${pendingBackup.schemaVersion}). Any active timer will reset to Idle."
        } else {
            "This legacy schema v1 archive replaces your current subjects, saved sessions, and study goals while keeping your current settings and custom media. Any active timer will reset to Idle."
        }
        AlertDialog(
            onDismissRequest = {
                if (!uiState.isDataOperationRunning) onCancelPendingRestore()
            },
            containerColor = StudyColors.SurfaceElevated,
            title = {
                Text(
                    "Restore backup?",
                    style = MaterialTheme.typography.titleLarge,
                    color = StudyColors.TextPrimary,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Validated contents: ${pendingBackup.summaryLine}.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = StudyColors.TextPrimary,
                    )
                    Text(
                        text = scopeNote,
                        style = MaterialTheme.typography.bodyMedium,
                        color = StudyColors.TextSecondary,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { onConfirmPendingRestore(context) },
                    enabled = !uiState.isDataOperationRunning,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StudyColors.FocusAccent,
                        contentColor = StudyColors.Canvas,
                    ),
                ) {
                    Text("Restore", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onCancelPendingRestore,
                    enabled = !uiState.isDataOperationRunning,
                ) {
                    Text("Cancel", color = StudyColors.TextSecondary)
                }
            },
        )
    }

    if (showRemoveSoundDialog && alerts.hasCustomSound) {
        val importedSoundName = alerts.customSoundDisplayName?.takeIf { it.isNotBlank() } ?: "Custom sound"
        AlertDialog(
            onDismissRequest = {
                if (!uiState.isImportingSound) showRemoveSoundDialog = false
            },
            containerColor = StudyColors.SurfaceElevated,
            title = {
                Text(
                    "Remove \"$importedSoundName\"?",
                    style = MaterialTheme.typography.titleLarge,
                    color = StudyColors.TextPrimary,
                )
            },
            text = {
                Text(
                    "This removes \"$importedSoundName\" from Zaman. If it is selected, completion alerts will switch back to Default.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = StudyColors.TextSecondary,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRemoveSoundDialog = false
                        previewPlayer.stop()
                        previewError = null
                        onRemoveCustomSound(context)
                    },
                    enabled = !uiState.isImportingSound,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StudyColors.DangerAccent,
                        contentColor = StudyColors.TextPrimary,
                    ),
                ) {
                    Text("Remove", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showRemoveSoundDialog = false },
                    enabled = !uiState.isImportingSound,
                ) {
                    Text("Cancel", color = StudyColors.TextSecondary)
                }
            },
        )
    }

    if (showEraseAllDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!uiState.isDataOperationRunning) showEraseAllDialog = false
            },
            containerColor = StudyColors.SurfaceElevated,
            title = {
                Text(
                    "Erase all study data?",
                    style = MaterialTheme.typography.titleLarge,
                    color = StudyColors.TextPrimary,
                )
            },
            text = {
                Text(
                    "This permanently deletes all saved study sessions, pending drafts, subjects, and study goals, and resets any running timer. Your timer defaults, presets, theme, and alert preferences will be kept.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = StudyColors.TextSecondary,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showEraseAllDialog = false
                        onEraseAllStudyData()
                    },
                    enabled = !uiState.isDataOperationRunning,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StudyColors.DangerAccent,
                        contentColor = StudyColors.TextPrimary,
                    ),
                ) {
                    Text("Erase Data", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showEraseAllDialog = false },
                    enabled = !uiState.isDataOperationRunning,
                ) {
                    Text("Cancel", color = StudyColors.TextSecondary)
                }
            },
        )
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = StudyColors.TextPrimary)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = StudyColors.TextSecondary)
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}


@Composable
private fun SettingsCard(
    title: String? = null,
    titleAction: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = StudyColors.Surface,
        border = BorderStroke(1.dp, StudyColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (title != null) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        color = StudyColors.TextPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    titleAction?.invoke()
                }
            }
            content()
        }
    }
}

@Composable
private fun BreakSoundPicker(
    title: String,
    studySoundLabel: String,
    selected: BreakSound,
    onSelect: (BreakSound) -> Unit,
) {
    Text(title, style = MaterialTheme.typography.titleSmall, color = StudyColors.TextPrimary)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(BreakSound.entries, key = { it.name }) { sound ->
            FilterChip(
                selected = sound == selected,
                onClick = { onSelect(sound) },
                label = {
                    Text(
                        if (sound == BreakSound.DEFAULT) studySoundLabel else sound.label,
                        modifier = Modifier.widthIn(max = 240.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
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


@Composable
private fun PreviewToneButton(enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text("Preview tone")
    }
}

@Composable
private fun StudyAudioCard(
    settings: StudyAudioSettings,
    previewPlayer: AlertSoundPreviewPlayer,
    onImport: (Uri, (Boolean) -> Unit) -> Unit,
    onRemove: () -> Unit,
    onSetEnabled: (Boolean) -> Unit,
    onSetVolume: (Int) -> Unit,
) {
    var volume by remember(settings.volumePercent) { mutableStateOf(settings.volumePercent.toFloat()) }
    var importing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importing = true
            error = null
            onImport(uri) { success ->
                importing = false
                if (!success) error = "Choose a supported audio file up to 32 MiB."
            }
        }
    }

    SettingsCard(
        "Background audio",
        titleAction = {
            PreviewToneButton(enabled = settings.trackId != null && !importing, onClick = {
                settings.trackId?.let { id ->
                    error = null
                    previewPlayer.playStudyAudio(id, volume / 100f) { error = it }
                }
            })
        },
    ) {
        Text(
            "Loop an audio file during study. The file stays on this device.",
            style = MaterialTheme.typography.bodySmall,
            color = StudyColors.TextSecondary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { picker.launch(arrayOf("audio/*")) }, enabled = !importing) {
                Text(if (settings.trackId == null) "Choose audio" else "Change audio")
            }
            if (settings.trackId != null) {
                TextButton(onClick = {
                    previewPlayer.stop()
                    onRemove()
                    error = null
                }, enabled = !importing) { Text("Remove") }
            }
        }
        error?.let { Text(it, color = StudyColors.DangerAccent) }
        if (settings.trackId != null) {
            SettingsToggleRow(
                title = "Loop during study",
                subtitle = settings.trackName,
                checked = settings.enabled,
                onCheckedChange = onSetEnabled,
            )
            Text("Background volume · ${volume.toInt()}%", style = MaterialTheme.typography.labelMedium)
            Slider(
                value = volume,
                onValueChange = { volume = it },
                onValueChangeFinished = { onSetVolume(volume.toInt()) },
                valueRange = 0f..100f,
                modifier = Modifier.semantics { contentDescription = "Background volume" },
            )
        }
    }
}
