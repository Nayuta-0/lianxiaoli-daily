package com.groupbrief.app.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/**
 * 「每天固定时刻执行一次」的调度工具。
 *
 * 用一次性任务 + 每次执行后再排下一次，而不是 PeriodicWorkRequest：
 * 周期任务的首次执行时间不受控，且漂移后不会再对齐到 22:00。
 */
object DailyWorkScheduler {

    const val UNIQUE_COLLECTION_WORK = "daily-group-collection"
    const val UNIQUE_REPORT_WORK = "daily-report-generation"

    const val COLLECTION_HOUR = 22
    const val COLLECTION_MINUTE = 0
    const val REPORT_HOUR = 22
    const val REPORT_MINUTE = 30

    fun schedule(context: Context) {
        enqueueDaily<CollectionWorker>(
            context = context,
            uniqueName = UNIQUE_COLLECTION_WORK,
            targetTime = LocalTime.of(COLLECTION_HOUR, COLLECTION_MINUTE),
            keepIfExists = false,
        )
        enqueueDaily<DailyReportWorker>(
            context = context,
            uniqueName = UNIQUE_REPORT_WORK,
            targetTime = LocalTime.of(REPORT_HOUR, REPORT_MINUTE),
            keepIfExists = false,
        )
    }

    /** 重新排下一次（任务执行完成后调用）。 */
    fun scheduleNextCollection(context: Context) {
        enqueueDaily<CollectionWorker>(
            context = context,
            uniqueName = UNIQUE_COLLECTION_WORK,
            targetTime = LocalTime.of(COLLECTION_HOUR, COLLECTION_MINUTE),
            keepIfExists = true,
        )
    }

    fun scheduleNextReport(context: Context) {
        enqueueDaily<DailyReportWorker>(
            context = context,
            uniqueName = UNIQUE_REPORT_WORK,
            targetTime = LocalTime.of(REPORT_HOUR, REPORT_MINUTE),
            keepIfExists = true,
        )
    }

    private inline fun <reified W : androidx.work.ListenableWorker> enqueueDaily(
        context: Context,
        uniqueName: String,
        targetTime: LocalTime,
        keepIfExists: Boolean,
    ) {
        val request: OneTimeWorkRequest = OneTimeWorkRequestBuilder<W>()
            .setInitialDelay(millisUntilNext(targetTime), TimeUnit.MILLISECONDS)
            // 不要在电量极低时做长时间无屏采集
            .setConstraints(
                Constraints.Builder()
                    .setRequiresBatteryNotLow(true)
                    .build(),
            )
            .addTag(uniqueName)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            uniqueName,
            if (keepIfExists) ExistingWorkPolicy.KEEP else ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    fun millisUntilNext(targetTime: LocalTime): Long {
        val now = ZonedDateTime.now()
        var next = now.with(targetTime)
        // 十分钟内即将到点也顺延一天，避免刚排上就触发
        if (!next.isAfter(now.plusSeconds(10))) next = next.plusDays(1)
        return Duration.between(now, next).toMillis()
    }
}
