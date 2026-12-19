package com.studytimer.app

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.studytimer.app.data.db.StudyTimerDatabase
import com.studytimer.app.data.os.AndroidAlarmScheduler
import com.studytimer.app.data.os.AndroidClockProvider
import com.studytimer.app.data.os.FocusDoNotDisturb
import com.studytimer.app.data.os.TimerNotificationHelper
import com.studytimer.app.data.prefs.UserPreferencesRepository
import com.studytimer.app.data.repository.TimerRepository
import com.studytimer.app.domain.learning.DefaultWeeklyGoalProgressCalculator
import com.studytimer.app.domain.learning.WeeklyGoalProgressCalculator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class StudyTimerApplication : Application() {
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var database: StudyTimerDatabase
        private set

    lateinit var preferencesRepository: UserPreferencesRepository
        private set

    lateinit var timerRepository: TimerRepository
        private set

    lateinit var studyHistoryRepository: com.studytimer.app.data.repository.StudyHistoryRepository
        private set

    val weeklyGoalProgressCalculator: WeeklyGoalProgressCalculator =
        DefaultWeeklyGoalProgressCalculator()

    val studyCompanionProvider: com.studytimer.app.domain.companion.StudyCompanionProvider =
        com.studytimer.app.domain.companion.LocalStudyCompanionProvider()

    override fun onCreate() {
        super.onCreate()
        database = StudyTimerDatabase.getInstance(this)
        preferencesRepository = UserPreferencesRepository(this)
        val notificationHelper = TimerNotificationHelper(this).apply {
            ensureChannels()
        }
        val clockProvider = AndroidClockProvider(this)
        timerRepository = TimerRepository(
            database = database,
            preferences = preferencesRepository,
            clockProvider = clockProvider,
            alarmScheduler = AndroidAlarmScheduler(this),
            notifier = notificationHelper,
            focusDoNotDisturb = FocusDoNotDisturb(this),
        )
        studyHistoryRepository = com.studytimer.app.data.repository.StudyHistoryRepository(
            database = database,
            preferences = preferencesRepository,
            clockProvider = clockProvider,
        )

        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                applicationScope.launch {
                    timerRepository.reconcile()
                }
            }
        })
    }
}
