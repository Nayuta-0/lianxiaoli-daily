package com.groupbrief.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.groupbrief.app.data.local.dao.CalendarTodoDao
import com.groupbrief.app.data.local.dao.DailyReportDao
import com.groupbrief.app.data.local.dao.WorkBuddySummaryDao
import com.groupbrief.app.data.local.dao.RawMessageDao
import com.groupbrief.app.data.local.dao.TargetGroupDao
import com.groupbrief.app.data.local.entity.CalendarTodoEntity
import com.groupbrief.app.data.local.entity.DailyReportEntity
import com.groupbrief.app.data.local.entity.WorkBuddySummaryEntity
import com.groupbrief.app.data.local.entity.RawMessageEntity
import com.groupbrief.app.data.local.entity.TargetGroupEntity

@Database(
    entities = [TargetGroupEntity::class, RawMessageEntity::class, DailyReportEntity::class, CalendarTodoEntity::class, WorkBuddySummaryEntity::class],
    version = 4,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun targetGroupDao(): TargetGroupDao

    abstract fun rawMessageDao(): RawMessageDao

    abstract fun dailyReportDao(): DailyReportDao

    abstract fun calendarTodoDao(): CalendarTodoDao

    abstract fun workBuddySummaryDao(): WorkBuddySummaryDao

    companion object {
        private const val DATABASE_NAME = "group-brief.db"

        @Volatile
        private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DATABASE_NAME,
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { instance = it }
            }
    }
}
