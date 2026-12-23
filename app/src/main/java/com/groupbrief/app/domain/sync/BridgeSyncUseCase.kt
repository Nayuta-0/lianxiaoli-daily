package com.groupbrief.app.domain.sync

import com.groupbrief.app.data.local.entity.TargetGroupEntity
import com.groupbrief.app.data.network.BridgeAttachmentDto
import com.groupbrief.app.data.network.BridgeGateway
import com.groupbrief.app.data.network.BridgeHttpException
import com.groupbrief.app.data.network.BridgeSyncRequestDto
import com.groupbrief.app.data.settings.CollectWindow
import com.groupbrief.app.domain.report.CollectedMessage
import java.time.LocalDate

class BridgeSyncUseCase(
    private val gateway: BridgeGateway,
    private val groups: suspend () -> List<TargetGroupEntity>,
    private val saveMessages: suspend (List<CollectedMessage>) -> Int,
    private val downloadAttachment: suspend (BridgeAttachmentDto) -> String?,
    private val refreshReport: suspend (LocalDate) -> Unit,
    private val refreshCalendar: suspend (LocalDate) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun sync(
        date: LocalDate,
        window: CollectWindow,
        isCancelled: () -> Boolean = { false },
        onProgress: (String) -> Unit = {},
    ): BridgeSyncResult {
        val now = clock()
        val status = try {
            gateway.status()
        } catch (error: Exception) {
            return BridgeSyncResult(error = "无法连接电脑 Bridge：${error.message.orEmpty()}")
        }
        if (!status.napcatConnected || !status.qqLoggedIn) {
            return BridgeSyncResult(loginRequired = true, error = "QQ 未登录，请先在电脑上打开 NapCat WebUI 登录")
        }

        val targets = groups().filter { !it.remoteGroupId.isNullOrBlank() }
        if (targets.isEmpty()) return BridgeSyncResult(error = "没有已导入的 NapCat 群")

        val startAt = BridgeSyncWindow.startAt(window, now)
        val endAt = now
        val syncResponse = try {
            gateway.sync(BridgeSyncRequestDto(targets.mapNotNull { it.remoteGroupId }, startAt, endAt))
        } catch (error: BridgeHttpException) {
            return if (error.code == "NAPCAT_NOT_LOGGED_IN") {
                BridgeSyncResult(loginRequired = true, error = "QQ 未登录，请先在电脑上打开 NapCat WebUI 登录")
            } else {
                BridgeSyncResult(error = "同步失败：${error.message}")
            }
        } catch (error: Exception) {
            return BridgeSyncResult(error = "同步失败：${error.message.orEmpty()}")
        }

        val byRemoteId = targets.associateBy { it.remoteGroupId.orEmpty() }
        val results = ArrayList<BridgeGroupSyncResult>()
        var insertedTotal = 0
        var cancelled = false
        for (remote in syncResponse.groups) {
            if (isCancelled()) {
                cancelled = true
                break
            }
            val group = byRemoteId[remote.groupId]
            if (group == null) continue
            try {
                onProgress("正在读取 ${group.displayName}")
                val messages = gateway.messages(remote.groupId, startAt, endAt)
                val paths = HashMap<String, String>()
                for (message in messages) {
                    for (attachment in message.attachments) {
                        if (attachment.status == "ready") {
                            downloadAttachment(attachment)?.let { paths[attachment.id] = it }
                        }
                    }
                }
                val mapped = BridgeMessageMapper.map(group, messages, paths, now)
                val inserted = saveMessages(mapped)
                insertedTotal += inserted
                results += BridgeGroupSyncResult(
                    groupId = remote.groupId,
                    groupName = group.displayName,
                    fetched = messages.size,
                    inserted = inserted,
                    error = remote.error,
                )
            } catch (error: Exception) {
                if (error is BridgeHttpException && error.code == "NAPCAT_NOT_LOGGED_IN") {
                    return BridgeSyncResult(results, insertedTotal, loginRequired = true, error = "QQ 已掉线，请重新登录 NapCat")
                }
                results += BridgeGroupSyncResult(
                    groupId = remote.groupId,
                    groupName = group.displayName,
                    fetched = remote.fetched,
                    inserted = 0,
                    error = error.message ?: "读取失败",
                )
            }
        }

        refreshReport(date)
        refreshCalendar(date)
        return BridgeSyncResult(
            groups = results,
            insertedCount = insertedTotal,
            cancelled = cancelled,
            error = if (results.isEmpty() && !cancelled) "没有读取到群消息" else null,
        )
    }
}
