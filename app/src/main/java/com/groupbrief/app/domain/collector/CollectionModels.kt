package com.groupbrief.app.domain.collector

import com.groupbrief.app.domain.model.PlatformType
import com.groupbrief.app.domain.report.CollectedMessage

/**
 * 采集器的抽象。当前只有无障碍实现，抽出接口是为了以后能换实现（例如系统分享导入）。
 */
interface MessageCollector {
    /** 采集能力是否就绪（无障碍服务是否已连接）。 */
    suspend fun isReady(): Boolean

    suspend fun collect(
        platform: PlatformType,
        groupName: String,
        aliases: List<String>,
        maxScrolls: Int,
        stopBeforeMillis: Long?,
    ): GroupCollectionOutcome
}

/** 单群采集失败原因。 */
enum class CollectionFailure {
    NOT_READY,
    APP_NOT_INSTALLED,
    WRONG_WINDOW,
    GROUP_NOT_FOUND,
    UNKNOWN,
}

/** 单群采集结果。 */
data class GroupCollectionOutcome(
    val messages: List<CollectedMessage>,
    val status: String,
    val failure: CollectionFailure? = null,
    val detail: String = "",
) {
    val isSuccess: Boolean get() = failure == null
}

/** 单群写入汇总。 */
data class GroupCollectionResult(
    val groupId: Long,
    val groupName: String,
    val insertedCount: Int,
    val status: String,
)

/** 一次采集的整体汇总。 */
data class CollectionSummary(
    val groups: List<GroupCollectionResult>,
    val accessibilityReady: Boolean = true,
) {
    val insertedCount: Int = groups.sumOf { it.insertedCount }
    val successCount: Int = groups.count { it.status == STATUS_DONE }
    val failedCount: Int = groups.size - successCount

    companion object {
        const val STATUS_DONE = "完成"
        const val STATUS_NOT_FOUND = "未找到群或消息"
    }
}

/** 统一的失败文案，供通知与界面复用。 */
object CollectionStatus {
    const val ACCESSIBILITY_OFF = "无障碍服务未开启"
    const val UNKNOWN_PLATFORM = "未知平台"
    const val FAILED = "采集失败"
}
