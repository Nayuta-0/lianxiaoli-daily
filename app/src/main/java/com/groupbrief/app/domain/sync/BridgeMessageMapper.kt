package com.groupbrief.app.domain.sync

import com.groupbrief.app.data.local.entity.TargetGroupEntity
import com.groupbrief.app.data.network.BridgeMessageDto
import com.groupbrief.app.domain.model.MessageCategory
import com.groupbrief.app.domain.model.PlatformType
import com.groupbrief.app.domain.report.CollectedMessage

object BridgeMessageMapper {
    fun map(
        group: TargetGroupEntity,
        messages: List<BridgeMessageDto>,
        attachmentPaths: Map<String, String>,
        collectedAt: Long = System.currentTimeMillis(),
    ): List<CollectedMessage> = messages.map { message ->
        val failedImage = message.attachments.any { it.kind == "image" && it.status != "ready" }
        val hint = message.manualOpenHint ?: if (failedImage) "图片下载失败，请打开 QQ 查看" else null
        CollectedMessage(
            platform = PlatformType.QQ,
            groupName = group.displayName,
            remoteGroupId = group.remoteGroupId ?: message.groupId,
            sourceMessageId = message.messageId,
            sender = message.senderName,
            content = message.text,
            occurredAt = message.sentAt,
            collectedAt = collectedAt,
            occurredAtKnown = true,
            category = MessageCategory.NOTEWORTHY,
            attachmentPaths = message.attachments.mapNotNull { attachmentPaths[it.id] },
            manualOpenHint = hint,
        )
    }
}
