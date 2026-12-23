package com.groupbrief.app.data.repository

import com.groupbrief.app.data.local.dao.TargetGroupDao
import com.groupbrief.app.data.local.entity.TargetGroupEntity
import com.groupbrief.app.domain.model.PlatformType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** 新增/编辑目标群时的输入。 */
data class TargetGroupDraft(
    val platform: PlatformType,
    val displayName: String,
    val aliases: String = "",
    val remoteGroupId: String? = null,
)

class GroupRepository(private val dao: TargetGroupDao) {

    fun observeGroups(): Flow<List<TargetGroupEntity>> =
        dao.observeAll().map { groups ->
            groups.filter { PlatformType.fromStorage(it.platform).enabled }
        }

    suspend fun enabledGroups(): List<TargetGroupEntity> =
        dao.enabledGroups().filter { PlatformType.fromStorage(it.platform).enabled }

    suspend fun addGroup(draft: TargetGroupDraft): Long {
        require(draft.displayName.isNotBlank()) { "群名称不能为空" }
        return dao.upsert(
            TargetGroupEntity(
                platform = draft.platform.name,
                displayName = draft.displayName.trim(),
                remoteGroupId = draft.remoteGroupId,
                aliases = draft.aliases.trim(),
            ),
        )
    }

    suspend fun updateGroup(group: TargetGroupEntity, draft: TargetGroupDraft) {
        require(draft.displayName.isNotBlank()) { "群名称不能为空" }
        dao.upsert(
            group.copy(
                platform = draft.platform.name,
                displayName = draft.displayName.trim(),
                remoteGroupId = draft.remoteGroupId,
                aliases = draft.aliases.trim(),
            ),
        )
    }

    suspend fun setEnabled(group: TargetGroupEntity, enabled: Boolean) {
        dao.setEnabled(group.id, enabled)
    }

    suspend fun delete(group: TargetGroupEntity) {
        dao.delete(group)
    }


    suspend fun markCollected(group: TargetGroupEntity, at: Long, status: String) {
        dao.updateCollectionStatus(group.id, at, status)
    }
}
