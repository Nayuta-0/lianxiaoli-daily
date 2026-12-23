package com.groupbrief.app.work

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.groupbrief.app.GroupBriefApplication
import com.groupbrief.app.service.AppNotifier
import com.groupbrief.app.usecase.CollectOnceResult
import java.time.LocalDate

/**
 * 每日 22:00 的采集任务。
 *
 * 与 0.1.7 的关键差异：进入前台执行（setForeground）。
 * 普通后台任务受 WorkManager 的执行时限约束，而采集耗时＝群数 × 页数 × 约 1~3 秒，
 * 多群 + 大页数时必然超过限制，会被系统在中间掐断，日报只剩前半段。
 */
class CollectionWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        setForeground(foregroundInfo("正在检查电脑 Bridge…"))

        val app = applicationContext as? GroupBriefApplication
            ?: return Result.failure()
        val bridge = app.createBridgeSyncUseCase()
        if (bridge == null) {
            AppNotifier.notifyPrecondition(applicationContext, "请先在设置中配置电脑 Bridge")
            DailyWorkScheduler.scheduleNextCollection(applicationContext)
            return Result.success()
        }

        val result = bridge.sync(
            date = LocalDate.now(),
            window = app.collectionSettings.collectWindow,
            onProgress = { AppNotifier.updateProgress(applicationContext, it) },
        )
        when {
            result.loginRequired -> AppNotifier.notifyPrecondition(
                applicationContext,
                "QQ 未登录，请在电脑上打开 NapCat WebUI 登录",
            )
            result.error != null -> AppNotifier.notifyPrecondition(applicationContext, result.error)
            else -> AppNotifier.notifyReportGenerated(applicationContext, LocalDate.now().toString(), true)
        }
        runCatching { app.pruneOldMessages() }
        DailyWorkScheduler.scheduleNextCollection(applicationContext)
        return Result.success()
    }
    private fun foregroundInfo(text: String): ForegroundInfo {
        val notification = AppNotifier.collectionNotification(applicationContext, text)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ForegroundInfo(
                AppNotifier.ID_COLLECTION,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            ForegroundInfo(AppNotifier.ID_COLLECTION, notification)
        }
    }
}

/** 每日 22:30 的日报生成任务。 */
class DailyReportWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? GroupBriefApplication ?: return Result.failure()
        var regenerated = false
        runCatching {
            val bundle = app.reportRepository.getOrGenerate(LocalDate.now(), force = false)
            regenerated = bundle.regenerated
        }
        AppNotifier.notifyReportGenerated(applicationContext, LocalDate.now().toString(), regenerated)
        DailyWorkScheduler.scheduleNextReport(applicationContext)
        return Result.success()
    }
}
