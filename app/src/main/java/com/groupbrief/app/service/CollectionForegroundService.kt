package com.groupbrief.app.service

import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.groupbrief.app.GroupBriefApplication
import com.groupbrief.app.domain.collector.CollectionGuard
import com.groupbrief.app.usecase.CollectOnceResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * 采集前台服务：唯一的手动采集入口，保证采集期间进程不被回收。
 *
 * 关键修复（对应 0.1.7 的崩溃缺陷）：`startForeground` 在任何分支之前无条件调用。
 * 用 `startForegroundService` 启起来的服务，如果 5 秒内没有进入前台，
 * 系统会抛 ForegroundServiceDidNotStartInTimeException；原实现在
 * 「已有采集在进行」分支里直接 stopSelf 返回，从未调用 startForeground。
 */
class CollectionForegroundService : android.app.Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    @Volatile
    private var stopRequested = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // 1) 无条件先履行前台服务义务
        startForeground(
            AppNotifier.ID_COLLECTION,
            AppNotifier.collectionNotification(this, "正在准备采集…"),
        )

        // 2) 停止请求
        if (intent?.action == ACTION_STOP) {
            stopRequested = true
            job?.cancel()
            job = null
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }

        // 3) 已有采集在跑：提示后收掉自己（此时已经进过前台，不会崩）
        if (CollectionGuard.isRunning) {
            AppNotifier.notifyCollectionOutcome(this, CollectOnceResult.Busy)
            stopForegroundCompat()
            stopSelf(startId)
            return START_NOT_STICKY
        }

        val app = application as GroupBriefApplication
        stopRequested = false
        job = scope.launch {
            val settings = app.collectionSettings
            val outcome = app.collectOnceUseCase.invoke(
                maxScrolls = settings.scrollLimit.pages,
                stopBeforeMillis = settings.stopBeforeMillis(),
                isCancelled = { stopRequested },
                onProgress = { done, total, group ->
                    AppNotifier.updateProgress(this@CollectionForegroundService, "正在采集 $group（$done/$total）")
                },
            )
            AppNotifier.notifyCollectionOutcome(this@CollectionForegroundService, outcome)
            if (outcome is CollectOnceResult.Success) {
                AppNotifier.notifyReportGenerated(
                    this@CollectionForegroundService,
                    LocalDate.now().toString(),
                    outcome.regenerated,
                )
            }
            // 采集结束把本应用拉回前台，用户不用自己从 QQ 切回来
            returnToOwnApp()
            stopForegroundCompat()
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    /**
     * 把本应用拉回前台。
     *
     * Android 10+ 限制后台启动 Activity，无障碍服务通常允许，但个别 ROM 会拒绝，
     * 失败时退化为「点通知进应用」，至少不会让用户以为采集卡住了。
     */
    private fun returnToOwnApp() {
        val service = ChatAccessibilityService.instance
        val ok = service?.returnToOwnApp() ?: false
        if (!ok) {
            AppNotifier.notifyPrecondition(this, "采集已完成，点此回到应用查看日报")
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): android.os.IBinder? = null

    private fun stopForegroundCompat() {
        runCatching {
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
    }

    companion object {
        const val ACTION_COLLECT_NOW = "com.groupbrief.app.action.COLLECT_NOW"
        const val ACTION_STOP = "com.groupbrief.app.action.STOP_COLLECTION"

        fun start(context: Context) {
            val intent = Intent(context, CollectionForegroundService::class.java)
                .setAction(ACTION_COLLECT_NOW)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, CollectionForegroundService::class.java)
                .setAction(ACTION_STOP)
            runCatching { context.startService(intent) }
        }
    }
}

/**
 * 采集环境自检。
 *
 * 国内 ROM 上「无障碍已授权」与「服务真的连着」经常不一致（被静默回收），
 * 所以同时提供两种判断，界面需要把两者都显示出来。
 */
object AccessibilityUtils {

    private const val ENABLED_SERVICES = "enabled_accessibility_services"
    private const val ACCESSIBILITY_ENABLED = "accessibility_enabled"

    /** 系统设置里是否已授权。 */
    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        val expected = "${context.packageName}/${ChatAccessibilityService::class.java.name}"
        val globallyEnabled = Settings.Secure.getInt(
            context.contentResolver,
            ACCESSIBILITY_ENABLED,
            0,
        ) == 1
        val enabled = Settings.Secure.getString(context.contentResolver, ENABLED_SERVICES)
            ?.split(':')
            ?.filter { it.isNotBlank() }
            ?: emptyList()
        return globallyEnabled && enabled.any { it.equals(expected, ignoreCase = true) }
    }

    /** 服务是否真的连着（能用于采集）。 */
    fun isConnected(): Boolean = ChatAccessibilityService.isConnected()

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val manager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
        return manager.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun openAccessibilitySettings(context: Context) =
        startSafely(context, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))

    fun openBatteryOptimizationSettings(context: Context) =
        startSafely(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))

    fun openAppDetailsSettings(context: Context) =
        startSafely(
            context,
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(android.net.Uri.fromParts("package", context.packageName, null)),
        )

    private fun startSafely(context: Context, intent: Intent) {
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}


