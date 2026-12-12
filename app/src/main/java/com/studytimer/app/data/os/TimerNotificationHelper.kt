package com.studytimer.app.data.os

import android.Manifest
import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.studytimer.app.MainActivity
import com.studytimer.app.R
import com.studytimer.app.domain.model.AlertChannelResolver
import com.studytimer.app.domain.model.AlertSettings
import com.studytimer.app.domain.model.CompletionSound
import com.studytimer.app.domain.model.NotificationChannelSpec
import com.studytimer.app.domain.model.ActiveTimerState
import com.studytimer.app.domain.model.ClockSample
import com.studytimer.app.domain.model.OngoingNotificationAction
import com.studytimer.app.domain.model.OngoingTimerNotificationResolver
import com.studytimer.app.domain.model.TimerPhase
import com.studytimer.app.domain.model.shouldPlayForegroundCue

interface TimerNotifier {
    fun ensureChannels(settings: AlertSettings = AlertSettings())
    fun deleteObsoleteCustomChannels(revision: Long) {}
    fun showCompletionNotification(
        completedPhase: TimerPhase,
        nextPhase: TimerPhase?,
        completionId: String,
        alertSettings: AlertSettings = AlertSettings(),
    )
    fun showBreakStarted(phase: TimerPhase, id: String, alertSettings: AlertSettings) {}
    fun syncOngoingTimerNotification(state: ActiveTimerState, sample: ClockSample) {}
    fun clearOngoingTimerNotification() {}
}

class TimerNotificationHelper(context: Context) : TimerNotifier {
    private val context = context.applicationContext
    private val foregroundPlayer = AlertSoundPreviewPlayer(this.context)
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun ensureChannels(settings: AlertSettings) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val (spec, soundUri) = resolveVerifiedChannelAndSound(settings)

        if (spec.sound == CompletionSound.CUSTOM && soundUri != null) {
            CustomSoundStorage.grantSystemReadPermission(context, soundUri)
        }

        // Never delete or recreate an existing channel so user/system overrides stay intact.
        if (manager.getNotificationChannel(spec.channelId) != null) return

        val importance = if (spec.highPriority) {
            NotificationManager.IMPORTANCE_HIGH
        } else {
            NotificationManager.IMPORTANCE_DEFAULT
        }
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val channel = NotificationChannel(spec.channelId, spec.name, importance).apply {
            description = spec.description
            enableVibration(spec.vibrationEnabled)
            if (spec.vibrationEnabled) {
                vibrationPattern = longArrayOf(0L, 250L, 120L, 250L)
            }
            if (soundUri == null) {
                setSound(null, null)
            } else {
                setSound(soundUri, audioAttributes)
            }
        }
        manager.createNotificationChannel(channel)
    }

    override fun deleteObsoleteCustomChannels(revision: Long) {
        if (revision <= 0L) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        // Delete ONLY obsolete custom sound channels; built-in channels are never deleted.
        runCatching { manager.deleteNotificationChannel(AlertChannelResolver.customChannelId(revision, true)) }
        runCatching { manager.deleteNotificationChannel(AlertChannelResolver.customChannelId(revision, false)) }
    }

    override fun showCompletionNotification(
        completedPhase: TimerPhase,
        nextPhase: TimerPhase?,
        completionId: String,
        alertSettings: AlertSettings,
    ) = postTimerAlert(completedPhase, nextPhase, completionId, alertSettings, breakStarted = false)

    override fun showBreakStarted(phase: TimerPhase, id: String, alertSettings: AlertSettings) =
        postTimerAlert(phase, null, id, alertSettings, breakStarted = true)

    private fun postTimerAlert(
        completedPhase: TimerPhase,
        nextPhase: TimerPhase?,
        completionId: String,
        alertSettings: AlertSettings,
        breakStarted: Boolean,
    ) {
        if (!notificationsEnabled()) {
            mainHandler.post { playForegroundCue(alertSettings) }
            return
        }

        val title = if (breakStarted) "Break started" else when (completedPhase) {
            TimerPhase.FOCUS -> "Focus session complete"
            TimerPhase.SHORT_BREAK -> "Short break complete"
            TimerPhase.LONG_BREAK -> "Long break complete"
            TimerPhase.CUSTOM_COUNTDOWN -> "Countdown complete"
            TimerPhase.STOPWATCH -> "Session complete"
        }
        val body = when {
            breakStarted -> "Your break timer is running."
            completedPhase == TimerPhase.FOCUS && nextPhase == TimerPhase.LONG_BREAK ->
                "Ready to save your session and take a long break."
            completedPhase == TimerPhase.FOCUS && nextPhase == TimerPhase.SHORT_BREAK ->
                "Ready to save your session and take a short break."
            completedPhase == TimerPhase.CUSTOM_COUNTDOWN && nextPhase == TimerPhase.SHORT_BREAK ->
                "Countdown complete — short break started."
            completedPhase == TimerPhase.CUSTOM_COUNTDOWN ->
                "Open Zaman to save or discard your session."
            nextPhase == TimerPhase.STOPWATCH ->
                "Break complete — Focus ready."
            else -> "Ready for your next focus session."
        }

        postAlert(completionId.hashCode(), title, body, alertSettings)
    }

    fun sendTestNotification(settings: AlertSettings): String? {
        if (!notificationsEnabled()) return "Enable notifications to test a background alert."

        ensureChannels(settings)
        val (spec, _) = resolveVerifiedChannelAndSound(settings)
        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = manager?.getNotificationChannel(spec.channelId)
        if (channel?.importance == NotificationManager.IMPORTANCE_NONE) {
            return "This timer notification category is blocked in Android settings."
        }

        val posted = postAlert(
            TEST_ALERT_ID,
            "Zaman test notification",
            "Timer alerts use this notification category.",
            settings,
        )
        return when {
            !posted -> "Android notifications are unavailable."
            spec.sound != CompletionSound.SILENT &&
                (channel == null || channel.sound == null || channel.importance < NotificationManager.IMPORTANCE_DEFAULT) ->
                "Android has muted this timer notification category."
            else -> null
        }
    }

    private fun notificationsEnabled(): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled()

    private fun playForegroundCue(settings: AlertSettings) {
        val spec = AlertChannelResolver.resolve(settings)

        val foreground = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
            context.getSystemService(PowerManager::class.java)?.isInteractive == true &&
            context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == false
        val audioManager = context.getSystemService(AudioManager::class.java)
        val manager = context.getSystemService(NotificationManager::class.java)
        val phoneAllowsSound = audioManager?.ringerMode == AudioManager.RINGER_MODE_NORMAL &&
            audioManager.getStreamVolume(AudioManager.STREAM_NOTIFICATION) > 0 &&
            manager?.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL
        if (shouldPlayForegroundCue(spec.sound, notificationsEnabled(), foreground, phoneAllowsSound)) {
            foregroundPlayer.playTimerCue(spec.sound, spec.customSoundFileName)
        }
    }

    private fun postAlert(
        id: Int,
        title: String,
        body: String,
        settings: AlertSettings,
    ): Boolean {
        ensureChannels(settings)
        val spec = resolveVerifiedChannelAndSound(settings).first

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            2001,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(context, spec.channelId)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(
                if (spec.highPriority) NotificationCompat.PRIORITY_HIGH
                else NotificationCompat.PRIORITY_DEFAULT
            )
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)

        if (spec.sound == CompletionSound.SILENT && !spec.vibrationEnabled) {
            builder.setSilent(true)
        }

        return try {
            NotificationManagerCompat.from(context).notify(id, builder.build())
            true
        } catch (_: SecurityException) {
            // Permission revoked concurrently: never block timer completion or draft persistence.
            false
        }
    }

    private fun resolveVerifiedChannelAndSound(settings: AlertSettings): Pair<NotificationChannelSpec, Uri?> {
        val candidate = AlertChannelResolver.resolve(settings)
        if (candidate.sound == CompletionSound.CUSTOM) {
            val customUri = CustomSoundStorage.contentUriFor(context, candidate.customSoundFileName)
            if (customUri != null) {
                return candidate to customUri
            }
            // If imported file is missing at runtime, fall back gracefully so visual notifications still post.
            val fallbackSpec = AlertChannelResolver.resolve(
                settings.copy(completionSound = CompletionSound.SYSTEM_DEFAULT)
            )
            return fallbackSpec to RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        }
        return candidate to resolveBuiltInSoundUri(candidate.sound)
    }

    private fun resolveBuiltInSoundUri(sound: CompletionSound): Uri? = when (sound) {
        CompletionSound.SYSTEM_DEFAULT ->
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        CompletionSound.GENTLE_CHIME, CompletionSound.SOFT_BELL ->
            AlertChannelResolver.bundledSoundUriString(context.packageName, sound)?.let(Uri::parse)
        CompletionSound.CUSTOM, CompletionSound.SILENT -> null
    }

    private fun ensureOngoingChannel() {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(AlertChannelResolver.ONGOING_TIMER_CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            AlertChannelResolver.ONGOING_TIMER_CHANNEL_ID,
            "Active Timer",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Quiet ongoing status and quick Pause/Resume/Finish controls for an active timer."
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    override fun clearOngoingTimerNotification() {
        runCatching {
            NotificationManagerCompat.from(context).cancel(ONGOING_NOTIFICATION_TAG, ONGOING_NOTIFICATION_ID)
        }
    }

    override fun syncOngoingTimerNotification(state: ActiveTimerState, sample: ClockSample) {
        val spec = OngoingTimerNotificationResolver.resolve(state, sample)
        if (spec == null) {
            clearOngoingTimerNotification()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                clearOngoingTimerNotification()
                return
            }
        }
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            clearOngoingTimerNotification()
            return
        }

        ensureOngoingChannel()

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            2003,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(context, AlertChannelResolver.ONGOING_TIMER_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(spec.title)
            .setContentText(spec.statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(contentIntent)

        if (spec.useChronometer) {
            builder
                .setUsesChronometer(true)
                .setChronometerCountDown(spec.chronometerCountDown)
                .setWhen(spec.chronometerBaseWallMs)
                .setShowWhen(true)
        } else {
            builder
                .setUsesChronometer(false)
                .setShowWhen(false)
        }

        spec.actions.forEach { action ->
            val label = when (action) {
                OngoingNotificationAction.PAUSE -> "Pause"
                OngoingNotificationAction.RESUME -> "Resume"
                OngoingNotificationAction.FINISH -> "Finish"
            }
            builder.addAction(0, label, timerActionPendingIntent(context, action, spec.target))
        }

        try {
            NotificationManagerCompat.from(context).notify(ONGOING_NOTIFICATION_TAG, ONGOING_NOTIFICATION_ID, builder.build())
        } catch (_: SecurityException) {
            // Permission revoked concurrently: never interrupt active timer persistence or alarms.
        }
    }

    companion object {
        private const val TEST_ALERT_ID = 2004
        const val ONGOING_NOTIFICATION_TAG = "zaman_ongoing_timer"
        const val ONGOING_NOTIFICATION_ID = 2002
    }
}
