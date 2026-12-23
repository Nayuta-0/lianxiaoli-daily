package com.groupbrief.app.domain.collector

import android.util.Log
import com.groupbrief.app.data.local.entity.TargetGroupEntity
import com.groupbrief.app.data.repository.GroupRepository
import com.groupbrief.app.data.repository.MessageRepository
import com.groupbrief.app.domain.model.PlatformType
import com.groupbrief.app.service.ChatAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class CollectionOrchestrator(
    private val groupRepository: GroupRepository,
    private val messageRepository: MessageRepository,
    private val collector: MessageCollector,
) {

    /**
     * 逐群采集并写库。
     *
     * @param maxScrolls 单群最多上翻页数
     * @param stopBeforeMillis 时间边界，翻到更早的消息即停止；null 表示不限制
     * @param isCancelled 由调用方注入的取消判断，用于在群与群之间优雅停止
     * @param onProgress (已完成群数, 总群数, 当前群名)
     */
    suspend fun collectAll(
        maxScrolls: Int = DEFAULT_MAX_SCROLLS,
        stopBeforeMillis: Long? = null,
        isCancelled: () -> Boolean = { false },
        onProgress: (Int, Int, String) -> Unit = { _, _, _ -> },
    ): CollectionSummary = withContext(Dispatchers.IO) {
        val enabledGroups = groupRepository.enabledGroups()
        val total = enabledGroups.size

        val ready = collector.isReady()
        if (!ready) {
            return@withContext CollectionSummary(
                groups = enabledGroups.map {
                    GroupCollectionResult(it.id, it.displayName, 0, CollectionStatus.ACCESSIBILITY_OFF)
                },
                accessibilityReady = false,
            )
        }

        val results = ArrayList<GroupCollectionResult>(total)
        for ((index, group) in enabledGroups.withIndex()) {
            if (isCancelled()) break
            Log.d(
                TAG,
                "group ${index + 1}/$total start name=${group.displayName} platform=${group.platform} " +
                    "maxScrolls=$maxScrolls cutoff=$stopBeforeMillis",
            )
            onProgress(index, total, group.displayName)
            val result = collectOne(group, maxScrolls, stopBeforeMillis)
            results += result
            Log.d(
                TAG,
                "group ${index + 1}/$total done name=${result.groupName} " +
                    "inserted=${result.insertedCount} status=${result.status}",
            )
            onProgress(index + 1, total, group.displayName)
            if (index < enabledGroups.lastIndex) delay(INTER_GROUP_DELAY_MS)
        }
        CollectionSummary(results, accessibilityReady = true)
    }

    private suspend fun collectOne(
        group: TargetGroupEntity,
        maxScrolls: Int,
        stopBeforeMillis: Long?,
    ): GroupCollectionResult {
        val platform = runCatching { PlatformType.valueOf(group.platform) }.getOrNull()
        if (platform == null) {
            return record(group, 0, CollectionStatus.UNKNOWN_PLATFORM)
        }

        val outcome = try {
            collector.collect(
                platform = platform,
                groupName = group.displayName,
                aliases = toAliasList(group.aliases),
                maxScrolls = maxScrolls,
                stopBeforeMillis = stopBeforeMillis,
            )
        } catch (error: Exception) {
            return record(group, 0, error.message ?: CollectionStatus.FAILED)
        }

        if (!outcome.isSuccess && outcome.messages.isEmpty()) {
            return record(group, 0, outcome.status)
        }

        val inserted = messageRepository.saveCollected(outcome.messages)
        return record(group, inserted, outcome.status)
    }

    private suspend fun record(
        group: TargetGroupEntity,
        inserted: Int,
        status: String,
    ): GroupCollectionResult {
        groupRepository.markCollected(group, System.currentTimeMillis(), status)
        return GroupCollectionResult(group.id, group.displayName, inserted, status)
    }

    /** 群号支持中英文逗号与分号分隔。 */
    private fun toAliasList(raw: String): List<String> =
        raw.split(',', '，', ';', '；')
            .map { it.trim() }
            .filter { it.isNotBlank() }

    companion object {
        private const val TAG = "GroupBrief"
        private const val INTER_GROUP_DELAY_MS = 1_200L

        /** 与无障碍服务保持一致；平板一屏行数多，页数要给足。 */
        const val DEFAULT_MAX_SCROLLS = ChatAccessibilityService.DEFAULT_MAX_SCROLLS
    }
}
