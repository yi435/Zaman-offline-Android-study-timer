package com.studytimer.app.data.os

import android.app.AutomaticZenRule
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Build
import android.service.notification.Condition
import androidx.annotation.RequiresApi
import com.studytimer.app.MainActivity
import com.studytimer.app.domain.model.ActiveTimerState
import com.studytimer.app.domain.model.TimerStatus
import com.studytimer.app.domain.model.isBreak
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Owns a single Android rule. TimerRepository serializes changes with timer transitions. */
class FocusDoNotDisturb(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val prefs = context.getSharedPreferences("focus_do_not_disturb", Context.MODE_PRIVATE)
    private val conditionId = Uri.Builder().scheme(Condition.SCHEME)
        .authority(context.packageName).appendPath("focus-session").build()
    // A pre-start choice applies only to the next study segment. Never silence a break.
    private var armed = false
    private val _active = MutableStateFlow(false)
    val active = _active.asStateFlow()

    fun toggle(state: ActiveTimerState): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val notifications = manager?.takeIf { it.isNotificationPolicyAccessGranted } ?: return false
        val segment = state.runningStudySegment()
        if (segment == null) {
            armed = !armed
            _active.value = armed
            return true
        }
        armed = false
        return try {
            val rule = findRule(notifications)
            if (rule != null && isActive(notifications, rule, segment)) {
                notifications.removeAutomaticZenRule(rule.key)
                prefs.edit().remove(SEGMENT_KEY).apply()
                _active.value = false
                true
            } else {
                rule?.let { notifications.removeAutomaticZenRule(it.key) }
                enable(notifications, segment)
            }
        } catch (_: SecurityException) {
            _active.value = false
            false
        } catch (_: IllegalArgumentException) {
            _active.value = false
            false
        }
    }

    /** Unlike a normal idle transition, replacing study data also discards a pre-start choice. */
    fun reset() {
        armed = false
        _active.value = false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        prefs.edit().remove(SEGMENT_KEY).apply()
        runCatching {
            val notifications = manager?.takeIf { it.isNotificationPolicyAccessGranted } ?: return
            findRule(notifications)?.let { notifications.removeAutomaticZenRule(it.key) }
        }
    }

    fun sync(state: ActiveTimerState) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        if (armed && manager?.isNotificationPolicyAccessGranted != true) armed = false
        if (armed && state.runningStudySegment() != null) {
            armed = false
            _active.value = toggle(state)
            return
        }
        _active.value = syncRule(state) || armed
    }

    @RequiresApi(29)
    private fun syncRule(state: ActiveTimerState): Boolean {
        val notifications = manager?.takeIf { it.isNotificationPolicyAccessGranted } ?: return false
        return try {
            val rule = findRule(notifications) ?: return false
            val segment = state.runningStudySegment()
            if (segment != null && isActive(notifications, rule, segment)) {
                true
            } else {
                notifications.removeAutomaticZenRule(rule.key)
                prefs.edit().remove(SEGMENT_KEY).apply()
                false
            }
        } catch (_: SecurityException) {
            false
        }
    }

    @RequiresApi(29)
    private fun enable(notifications: NotificationManager, segment: String): Boolean {
        val rule = AutomaticZenRule(
            "Zaman focus session",
            null,
            ComponentName(context, MainActivity::class.java),
            conditionId,
            null,
            NotificationManager.INTERRUPTION_FILTER_PRIORITY,
            true,
        )
        val id = notifications.addAutomaticZenRule(rule) ?: return false
        if (!prefs.edit().putString(SEGMENT_KEY, segment).commit()) {
            notifications.removeAutomaticZenRule(id)
            return false
        }
        notifications.setAutomaticZenRuleState(id, Condition(conditionId, rule.name, Condition.STATE_TRUE))
        _active.value = true
        return true
    }

    private fun findRule(notifications: NotificationManager) =
        notifications.automaticZenRules.entries.firstOrNull { it.value.conditionId == conditionId }

    private fun isActive(
        notifications: NotificationManager,
        rule: Map.Entry<String, AutomaticZenRule>,
        segment: String,
    ): Boolean {
        if (!rule.value.isEnabled || prefs.getString(SEGMENT_KEY, null) != segment) return false
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM ||
            notifications.getAutomaticZenRuleState(rule.key) == Condition.STATE_TRUE
    }

    private fun ActiveTimerState.runningStudySegment(): String? =
        segmentId?.takeIf { status == TimerStatus.RUNNING && !phase.isBreak() }

    private companion object {
        const val SEGMENT_KEY = "segment_id"
    }
}
