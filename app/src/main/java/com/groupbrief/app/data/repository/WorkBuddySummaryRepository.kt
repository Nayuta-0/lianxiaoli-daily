package com.groupbrief.app.data.repository

import com.groupbrief.app.data.local.dao.WorkBuddySummaryDao
import com.groupbrief.app.data.local.entity.WorkBuddySummaryEntity
import com.groupbrief.app.data.network.BridgeGateway
import com.groupbrief.app.domain.summary.WorkBuddySummary
import com.groupbrief.app.domain.summary.WorkBuddySummaryCodec
import com.groupbrief.app.domain.summary.WorkBuddySummaryItem
import java.time.LocalDate
import java.util.UUID

class WorkBuddySummaryRepository(
    private val gateway: BridgeGateway,
    private val dao: WorkBuddySummaryDao,
) {
    suspend fun refresh(date: LocalDate): List<WorkBuddySummary> {
        val remote = gateway.summaries(date.toString())
        val summaries = remote.map { dto ->
            WorkBuddySummary(
                reportDate = dto.reportDate.ifBlank { date.toString() },
                items = dto.items.map { item ->
                    WorkBuddySummaryItem(
                        category = item.category,
                        title = item.title,
                        detail = item.detail,
                        deadline = item.deadline,
                        groupId = item.groupId,
                        groupName = item.groupName,
                        sourceMessageIds = item.sourceMessageIds,
                        incompleteFields = item.incompleteFields,
                    )
                },
                incompleteFields = dto.incompleteFields,
            )
        }
        dao.deleteForDate(date.toString())
        dao.upsertAll(summaries.map { summary ->
            WorkBuddySummaryEntity(
                id = UUID.randomUUID().toString(),
                summaryKey = summary.items.joinToString("|") { it.sourceMessageIds.sorted().joinToString(",") + it.title },
                reportDate = date.toString(),
                payloadJson = WorkBuddySummaryCodec.encode(summary),
                createdAt = System.currentTimeMillis(),
            )
        })
        return summaries
    }

    suspend fun cached(date: LocalDate): List<WorkBuddySummary> =
        dao.forDate(date.toString()).mapNotNull { WorkBuddySummaryCodec.decode(it.payloadJson) }
}
