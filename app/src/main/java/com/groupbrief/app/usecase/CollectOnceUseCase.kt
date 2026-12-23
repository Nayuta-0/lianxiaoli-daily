package com.groupbrief.app.usecase

import android.app.KeyguardManager
import android.content.Context
import android.os.PowerManager
import com.groupbrief.app.domain.collector.CollectionOrchestrator
import com.groupbrief.app.domain.collector.CollectionRun
import com.groupbrief.app.domain.collector.CollectionGuard
import com.groupbrief.app.domain.collector.CollectionSummary
import com.groupbrief.app.domain.report.ReportTexts
import com.groupbrief.app.data.repository.ReportRepository
import com.groupbrief.app.service.ChatAccessibilityService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * 「采集一次」的完整用例：环境检查 -> 互斥采集 -> 强制重算日报 -> 归一化结果。
 *
 * 与 0.1.7 相比的改动都集中在健壮性上：
 * - 采集前检查屏幕是否可交互（锁屏时采集注定读不到窗口内容，直接给出明确结果）
 * - 采集期间持有 CPU 锁，避免息屏后协程被冻结
 * - 取消时在 NonCancellable 上下文里补生成日报，保证「停止也有报告」
 */
class CollectOnceUseCase(
    private val orchestrator: CollectionOrchestrator,
    private val reportRepository: ReportRepository,
    private val preconditions: CollectionPreconditions,
    private val wakeLock: WakeLockHolder,
) {

    suspend fun invoke(
        date: LocalDate = LocalDate.now(),
        maxScrolls: Int = CollectionOrchestrator.DEFAULT_MAX_SCROLLS,
        stopBeforeMillis: Long? = null,
        requireInteractiveScreen: Boolean = true,
        isCancelled: () -> Boolean = { false },
        onProgress: (Int, Int, String) -> Unit = { _, _, _ -> },
    ): CollectOnceResult {
        if (requireInteractiveScreen) {
            preconditions.screenBlocker()?.let { return CollectOnceResult.Blocked(it) }
        }
        if (!ChatAccessibilityService.isConnected()) {
            return CollectOnceResult.Blocked(CollectionPreconditions.MSG_ACCESSIBILITY_OFF)
        }

        var lastSummary: CollectionSummary? = null
        wakeLock.acquire()
        try {
            val run = CollectionGuard.exclusive {
                val summary = orchestrator.collectAll(
                    maxScrolls = maxScrolls,
                    stopBeforeMillis = stopBeforeMillis,
                    isCancelled = isCancelled,
                    onProgress = onProgress,
                )
                lastSummary = summary
                summary
            }

            return when (run) {
                is CollectionRun.Completed -> {
                    val regenerated = regenerate(date)
                    CollectOnceResult.Success(
                        summary = run.value,
                        brief = briefOf(run.value),
                        regenerated = regenerated,
                    )
                }
                CollectionRun.Busy -> CollectOnceResult.Busy
                is CollectionRun.Failed -> {
                    withContext(NonCancellable) { regenerate(date) }
                    CollectOnceResult.Failure(run.throwable.message ?: MSG_UNKNOWN)
                }
            }
        } catch (cancelled: CancellationException) {
            // 用户主动停止：已采到的消息已经写库，用现有数据出一份日报
            withContext(NonCancellable) { regenerate(date) }
            return CollectOnceResult.Stopped(lastSummary)
        } finally {
            wakeLock.release()
        }
    }

    private suspend fun regenerate(date: LocalDate): Boolean =
        runCatching { reportRepository.getOrGenerate(date, force = true) }
            .map { it.regenerated }
            .getOrDefault(false)

    private fun briefOf(summary: CollectionSummary): String = buildString {
        append("处理 ${summary.groups.size} 个群")
        append("，新增 ${summary.insertedCount} 条")
        if (summary.failedCount > 0) append("，${summary.failedCount} 个群未成功")
    }

    companion object {
        const val MSG_UNKNOWN = "采集过程中出现异常"
    }
}

/** 采集前置条件文案。 */
class CollectionPreconditions(private val context: Context) {

    private val powerManager: PowerManager? =
        context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val keyguardManager: KeyguardManager? =
        context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager

    /** 屏幕不可交互时返回原因，可交互时返回 null。 */
    fun screenBlocker(): String? {
        val interactive = powerManager?.isInteractive ?: true
        val locked = keyguardManager?.isKeyguardLocked ?: false
        return when {
            !interactive -> MSG_SCREEN_OFF
            locked -> MSG_LOCKED
            else -> null
        }
    }

    fun isScreenReady(): Boolean = screenBlocker() == null

    companion object {
        const val MSG_SCREEN_OFF = "屏幕已关闭，未开始采集。请点亮屏幕后重试"
        const val MSG_LOCKED = "屏幕已锁定，未开始采集。解锁后重试，或改用「通知提醒式采集」"
        const val MSG_ACCESSIBILITY_OFF = "无障碍服务未开启，请先在系统设置中开启"
    }
}

/**
 * 采集期间的 CPU 锁。
 *
 * 没有它，息屏后 CPU 会休眠，翻页协程被冻结，采集会以「莫名其妙只采了几条」结束。
 * 用带超时的 acquire，即使异常路径漏了 release 也不会永久占锁。
 */
class WakeLockHolder(context: Context) {

    private val powerManager: PowerManager? =
        context.getSystemService(Context.POWER_SERVICE) as? PowerManager

    private var lock: PowerManager.WakeLock? = null

    fun acquire(timeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS) {
        if (lock?.isHeld == true) return
        val manager = powerManager ?: return
        lock = manager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, TAG).apply {
            setReferenceCounted(false)
            runCatching { acquire(timeoutMillis) }
        }
    }

    fun release() {
        val current = lock ?: return
        lock = null
        runCatching { if (current.isHeld) current.release() }
    }

    companion object {
        private const val TAG = "GroupBrief:collect"
        private const val DEFAULT_TIMEOUT_MILLIS = 30 * 60 * 1000L
    }
}


