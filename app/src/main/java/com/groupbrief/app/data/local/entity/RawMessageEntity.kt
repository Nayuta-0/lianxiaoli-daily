package com.groupbrief.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 采集到的原始消息。
 *
 * fingerprint 唯一，用于跨次采集去重；occurredAtKnown = false 表示屏幕上没解析出
 * 发送时间，occurredAt 退化成采集时刻，日报里会提示这条按采集时刻计入。
 */
@Entity(
    tableName = "raw_messages",
    indices = [
        Index(value = ["fingerprint"], unique = true),
        Index(value = ["occurredAt"]),
        Index(value = ["collectedAt"]),
    ],
)
data class RawMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fingerprint: String,
    val platform: String,
    val groupName: String,
    val remoteGroupId: String? = null,
    val sourceMessageId: String? = null,
    val sender: String,
    val content: String,
    val occurredAt: Long,
    val collectedAt: Long,
    val occurredAtKnown: Boolean,
    val category: String,
    val deadlineText: String? = null,
    val deadlineIso: String? = null,
    /** 图片附件的应用私有路径，JSON 数组字符串。 */
    val attachmentPathsJson: String? = null,
    /** 小程序/文章卡片等需要用户手动打开原应用的提示。 */
    val manualOpenHint: String? = null,
)
