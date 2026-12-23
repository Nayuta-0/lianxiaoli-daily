package com.groupbrief.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.groupbrief.app.MainActivity
import com.groupbrief.app.ui.ReportNavigator
import com.groupbrief.app.usecase.CollectOnceResult

/**
 * 通知的唯一出口。
 *
 * 两个渠道：采集（低优先级、常驻、带「停止」动作）与日报（默认优先级）。
 * 环境检查失败等需要用户动作的提示也走这里，避免出现「点了没反应」。
 */
object AppNotifier {

    const val CHANNEL_COLLECTION = "collection"
    const val CHANNEL_REPORT = "report"

    const val ID_COLLECTION = 1101
    const val ID_REPORT = 1102
    const val ID_COLLECTION_RESULT = 1103
    const val ID_PRECONDITION = 1104

    private const val TITLE = "群消息日报"
    private const val REQUEST_STOP = 2201
    private const val REQUEST_OPEN_REPORT = 2202

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_COLLECTION, "群消息采集", NotificationManager.IMPORTANCE_LOW),
                NotificationChannel(CHANNEL_REPORT, "每日日报", NotificationManager.IMPORTANCE_DEFAULT),
            ),
        )
    }

    /** 常驻的采集进度通知。 */
    fun collectionNotification(context: Context, text: String): Notification =
        base(context, CHANNEL_COLLECTION)
            .setContentText(text)
            .setOngoing(true)
            .addAction(0, "停止", stopIntent(context))
            .build()

    /** 更新常驻通知文案（采集进度）。 */
    fun updateProgress(context: Context, text: String) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching { manager.notify(ID_COLLECTION, collectionNotification(context, text)) }
    }

    fun notifyCollectionOutcome(context: Context, outcome: CollectOnceResult) {
        post(context, CHANNEL_COLLECTION, ID_COLLECTION_RESULT, outcomeText(outcome))
    }

    fun notifyReportGenerated(context: Context, reportDate: String, regenerated: Boolean) {
        val text = if (regenerated) "$reportDate 的日报已生成" else "$reportDate 的日报已是最新"
        post(context, CHANNEL_REPORT, ID_REPORT, text)
    }

    /** 前置条件不满足（锁屏、无障碍关闭等）时的可操作提示。 */
    fun notifyPrecondition(context: Context, message: String) {
        post(context, CHANNEL_COLLECTION, ID_PRECONDITION, message)
    }

    private fun outcomeText(outcome: CollectOnceResult): String = when (outcome) {
        is CollectOnceResult.Success ->
            if (!outcome.summary.accessibilityReady) {
                "无障碍服务未开启，本次没有采集到任何消息"
            } else {
                outcome.brief
            }
        CollectOnceResult.Busy -> "已有采集正在进行，本次已跳过"
        is CollectOnceResult.Blocked -> outcome.message
        is CollectOnceResult.Failure -> "本次采集未完成：${outcome.message}。已按已采集到的内容更新日报。"
        is CollectOnceResult.Stopped -> {
            val groups = outcome.summary?.groups?.size ?: 0
            val inserted = outcome.summary?.insertedCount ?: 0
            "已手动停止：处理 $groups 个群，保存 $inserted 条消息，日报已按现有内容生成"
        }
    }

    private fun post(context: Context, channel: String, id: Int, text: String) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching {
            manager.notify(id, base(context, channel).setContentText(text).build())
        }
    }

    private fun base(context: Context, channel: String): NotificationCompat.Builder {
        ensureChannels(context)
        return NotificationCompat.Builder(context, channel)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(TITLE)
            .setStyle(NotificationCompat.BigTextStyle())
            .setContentIntent(openReportIntent(context))
            .setAutoCancel(true)
    }

    private fun stopIntent(context: Context): PendingIntent {
        val intent = Intent(context, CollectionForegroundService::class.java)
            .setAction(CollectionForegroundService.ACTION_STOP)
        return PendingIntent.getService(
            context,
            REQUEST_STOP,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun openReportIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .putExtra(ReportNavigator.EXTRA_OPEN_REPORT, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(
            context,
            REQUEST_OPEN_REPORT,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}



