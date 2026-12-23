package com.groupbrief.app.domain.collector

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex

/** 一次采集运行的结果。 */
sealed interface CollectionRun<out T> {
    data class Completed<T>(val value: T) : CollectionRun<T>
    data object Busy : CollectionRun<Nothing>
    data class Failed(val throwable: Throwable) : CollectionRun<Nothing>
}

/**
 * 全局采集互斥。
 *
 * `tryLock` 保证重复触发能立刻返回 [CollectionRun.Busy]，而不是排队堆叠；
 * 同时把「正在采集」暴露成可观察的 [isRunning]，界面与前台服务共用同一份事实。
 */
object CollectionGuard {

    private val mutex = Mutex()

    @Volatile
    var isRunning: Boolean = false
        private set

    suspend fun <T> exclusive(block: suspend () -> T): CollectionRun<T> {
        if (!mutex.tryLock()) return CollectionRun.Busy
        isRunning = true
        return try {
            CollectionRun.Completed(block())
        } catch (error: CancellationException) {
            CollectionRun.Failed(error)
        } finally {
            isRunning = false
            mutex.unlock()
        }
    }
}
