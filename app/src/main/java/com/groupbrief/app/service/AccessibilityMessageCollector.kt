package com.groupbrief.app.service

import com.groupbrief.app.domain.collector.CollectionFailure
import com.groupbrief.app.domain.collector.CollectionStatus
import com.groupbrief.app.domain.collector.GroupCollectionOutcome
import com.groupbrief.app.domain.collector.MessageCollector
import com.groupbrief.app.domain.model.PlatformType

/**
 * 把 [ChatAccessibilityService] 适配成 [MessageCollector]。
 *
 * 采不到消息时返回带 [CollectionFailure] 的结果，而不是空列表，
 * 这样上层能区分「无障碍没开」「App 没装」「进错窗口」「没找到群」。
 */
class AccessibilityMessageCollector(
    private val serviceProvider: () -> ChatAccessibilityService? = { ChatAccessibilityService.instance },
) : MessageCollector {

    override suspend fun isReady(): Boolean = serviceProvider() != null

    override suspend fun collect(
        platform: PlatformType,
        groupName: String,
        aliases: List<String>,
        maxScrolls: Int,
        stopBeforeMillis: Long?,
    ): GroupCollectionOutcome {
        val service = serviceProvider()
            ?: return GroupCollectionOutcome(
                messages = emptyList(),
                status = CollectionStatus.ACCESSIBILITY_OFF,
                failure = CollectionFailure.NOT_READY,
            )
        return service.collectTarget(platform, groupName, aliases, maxScrolls, stopBeforeMillis)
    }
}
