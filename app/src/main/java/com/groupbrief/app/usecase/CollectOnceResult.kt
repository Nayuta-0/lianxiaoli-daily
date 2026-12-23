package com.groupbrief.app.usecase

import com.groupbrief.app.domain.collector.CollectionSummary

/** 一次手动/定时采集的结果。 */
sealed interface CollectOnceResult {

    /** 采集完成并已生成日报。[regenerated] 为 false 表示日报本来就是最新的。 */
    data class Success(
        val summary: CollectionSummary,
        val brief: String,
        val regenerated: Boolean = true,
    ) : CollectOnceResult

    /** 已有采集在跑，本次被跳过。 */
    data object Busy : CollectOnceResult

    /** 采集过程抛异常，日报已按现有数据更新。 */
    data class Failure(val message: String) : CollectOnceResult

    /** 被取消（用户点停止 / 系统回收），日报已按已采到的内容生成。 */
    data class Stopped(val summary: CollectionSummary?) : CollectOnceResult

    /** 前置条件不满足，根本没开始采集（例如锁屏）。 */
    data class Blocked(val message: String) : CollectOnceResult
}
