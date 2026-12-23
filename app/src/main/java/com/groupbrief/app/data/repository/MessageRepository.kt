package com.groupbrief.app.data.repository

import com.groupbrief.app.data.local.dao.RawMessageDao
import com.groupbrief.app.data.local.entity.RawMessageEntity
import com.groupbrief.app.domain.model.MessageCategory
import com.groupbrief.app.domain.model.PlatformType
import com.groupbrief.app.domain.report.CollectedMessage
import com.groupbrief.app.domain.report.MessageClassifier
import java.time.Instant
import java.time.ZoneId
import org.json.JSONArray

class MessageRepository(private val dao: RawMessageDao) {

    /**
     * 落库前按消息自身的日期做一次分类，把 category 与截止时间一起写进去，
     * 返回真正新插入的条数（被 fingerprint 唯一索引忽略掉的不算）。
     */
    suspend fun saveCollected(messages: List<CollectedMessage>): Int {
        if (messages.isEmpty()) return 0

        val zone = ZoneId.systemDefault()
        val inserted = dao.insertAll(
            messages.map { message ->
                val ownDate = Instant.ofEpochMilli(message.occurredAt).atZone(zone).toLocalDate()
                val classified = MessageClassifier.classify(message, ownDate)
                RawMessageEntity(
                    fingerprint = message.fingerprint,
                    platform = message.platform.name,
                    groupName = message.groupName,
                    remoteGroupId = message.remoteGroupId,
                    sourceMessageId = message.sourceMessageId,
                    sender = message.sender,
                    content = message.content.trim(),
                    occurredAt = message.occurredAt,
                    collectedAt = message.collectedAt,
                    occurredAtKnown = message.occurredAtKnown,
                    category = classified.category.name,
                    deadlineText = classified.deadlineText,
                    deadlineIso = classified.deadlineIso,
                    attachmentPathsJson = encodeAttachmentPaths(classified.attachmentPaths),
                    manualOpenHint = classified.manualOpenHint,
                )
            },
        )
        return inserted.count { it != -1L }
    }

    /** [startInclusive, endExclusive) 区间内、按发送时间升序的原始消息。 */
    suspend fun messagesBetween(startInclusive: Long, endExclusive: Long): List<CollectedMessage> =
        dao.between(startInclusive, endExclusive).map { toDomain(it) }

    suspend fun deleteOlderThan(beforeTimestamp: Long) {
        dao.deleteOlderThan(beforeTimestamp)
    }

    /** 最近一次采集时刻（库里 collectedAt 的最大值），空库返回 null。 */
    suspend fun maxCollectedAt(): Long? = dao.maxCollectedAt()

    /** 库里存的是枚举名，遇到未知值时回落到默认平台和 NOISE。 */
    private fun toDomain(entity: RawMessageEntity): CollectedMessage = CollectedMessage(
        platform = runCatching { PlatformType.valueOf(entity.platform) }
            .getOrDefault(PlatformType.default),
        groupName = entity.groupName,
        remoteGroupId = entity.remoteGroupId,
        sourceMessageId = entity.sourceMessageId,
        sender = entity.sender,
        content = entity.content,
        occurredAt = entity.occurredAt,
        collectedAt = entity.collectedAt,
        occurredAtKnown = entity.occurredAtKnown,
        category = runCatching { MessageCategory.valueOf(entity.category) }
            .getOrDefault(MessageCategory.NOISE),
        deadlineText = entity.deadlineText,
        deadlineIso = entity.deadlineIso,
        attachmentPaths = decodeAttachmentPaths(entity.attachmentPathsJson),
        manualOpenHint = entity.manualOpenHint,
    )

    private fun encodeAttachmentPaths(paths: List<String>): String? {
        if (paths.isEmpty()) return null
        return JSONArray(paths).toString()
    }

    private fun decodeAttachmentPaths(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val path = array.optString(index).trim()
                    if (path.isNotEmpty()) add(path)
                }
            }
        }.getOrDefault(emptyList())
    }
}
