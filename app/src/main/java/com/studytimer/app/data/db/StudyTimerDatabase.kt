package com.studytimer.app.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ActiveTimerStateEntity::class,
        CompletionDraftEntity::class,
        StudySessionEntity::class,
        SubjectEntity::class,
    ],
    version = 2,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
    exportSchema = true,
)
abstract class StudyTimerDatabase : RoomDatabase() {
    abstract fun activeTimerDao(): ActiveTimerDao
    abstract fun completionDraftDao(): CompletionDraftDao
    abstract fun studySessionDao(): StudySessionDao
    abstract fun subjectDao(): SubjectDao

    companion object {
        @Volatile
        private var INSTANCE: StudyTimerDatabase? = null

        fun getInstance(context: Context): StudyTimerDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    StudyTimerDatabase::class.java,
                    "study_timer.db",
                ).build().also { INSTANCE = it }
            }
    }
}
