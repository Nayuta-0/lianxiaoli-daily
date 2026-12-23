package com.groupbrief.app.data.network

data class BridgeStatusDto(
    val napcatConnected: Boolean,
    val qqLoggedIn: Boolean,
    val selfId: String?,
    val nickname: String?,
    val reason: String?,
    val error: String?,
)

data class BridgeGroupDto(val groupId: String, val groupName: String, val memberCount: Int)
data class BridgeSyncRequestDto(val groupIds: List<String>, val startAt: Long, val endAt: Long)
data class BridgeSyncGroupDto(val groupId: String, val fetched: Int, val inserted: Int, val stopReason: String, val error: String?)
data class BridgeSyncResponseDto(val groups: List<BridgeSyncGroupDto>, val fetched: Int, val inserted: Int)
data class BridgeAttachmentDto(
    val id: String,
    val kind: String,
    val status: String,
    val mime: String?,
    val size: Long,
    val error: String?,
)
data class BridgeMessageDto(
    val groupId: String,
    val groupName: String,
    val messageId: String,
    val sentAt: Long,
    val senderId: String,
    val senderName: String,
    val text: String,
    val manualOpenHint: String?,
    val attachments: List<BridgeAttachmentDto>,
)
data class BridgeSummaryItemDto(
    val category: String,
    val title: String,
    val detail: String,
    val deadline: String?,
    val groupId: String?,
    val groupName: String,
    val sourceMessageIds: List<String>,
    val incompleteFields: List<String>,
)
data class BridgeSummaryDto(
    val reportDate: String,
    val summaryKey: String,
    val items: List<BridgeSummaryItemDto>,
    val incompleteFields: List<String>,
)
