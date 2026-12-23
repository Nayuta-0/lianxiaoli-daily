package com.groupbrief.app.domain.collector

import com.groupbrief.app.domain.report.CollectedMessage

data class ScrollProgress(
    val emptyPages: Int = 0,
    val stagnantPages: Int = 0,
    val shouldStop: Boolean = false,
)

/**
 * 决定何时停止向上翻页。
 *
 * 单页读不到内容或单页没有新增消息都可能是渲染延迟造成的，不能立即停止；
 * 只有连续多页失败时才认为已经到顶或页面不再加载。
 */
object ScrollProgressPolicy {
    const val MAX_EMPTY_PAGES = 3
    const val MAX_STAGNANT_PAGES = 3

    /**
     * 只有解析出可靠时间的消息才能触发时间边界停止。
     * 时间未知的消息继续保留，但不会被误当成“已经翻到更早”。
     */
    fun reachedTimeBoundary(
        messages: List<CollectedMessage>,
        stopBeforeMillis: Long?,
    ): Boolean = stopBeforeMillis != null &&
        messages.any { it.occurredAtKnown && it.occurredAt < stopBeforeMillis }

    fun afterHarvest(
        previousSize: Int,
        currentSize: Int,
        batchEmpty: Boolean,
        previous: ScrollProgress,
    ): ScrollProgress {
        val emptyPages = if (batchEmpty) previous.emptyPages + 1 else 0
        val stagnantPages = if (!batchEmpty && currentSize <= previousSize) {
            previous.stagnantPages + 1
        } else {
            0
        }
        return ScrollProgress(
            emptyPages = emptyPages,
            stagnantPages = stagnantPages,
            shouldStop = emptyPages >= MAX_EMPTY_PAGES || stagnantPages >= MAX_STAGNANT_PAGES,
        )
    }
}


