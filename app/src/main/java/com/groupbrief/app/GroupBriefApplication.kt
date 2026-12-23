package com.groupbrief.app

import android.app.Application
import com.groupbrief.app.data.local.AppDatabase
import com.groupbrief.app.data.repository.CalendarTodoRepository
import com.groupbrief.app.data.repository.GroupRepository
import com.groupbrief.app.data.repository.MessageRepository
import com.groupbrief.app.data.network.BridgeAttachmentDto
import com.groupbrief.app.data.network.HttpBridgeClient
import com.groupbrief.app.data.repository.ReportRepository
import com.groupbrief.app.domain.calendar.CalendarTodoPlanner
import com.groupbrief.app.domain.sync.BridgeSyncUseCase
import com.groupbrief.app.data.settings.BridgeSettings
import com.groupbrief.app.data.settings.CollectionSettings
import com.groupbrief.app.domain.collector.CollectionOrchestrator
import com.groupbrief.app.domain.collector.MessageCollector
import com.groupbrief.app.service.AccessibilityMessageCollector
import com.groupbrief.app.service.AppNotifier
import com.groupbrief.app.service.ChatAccessibilityService
import com.groupbrief.app.usecase.CollectOnceUseCase
import com.groupbrief.app.usecase.CollectionPreconditions
import com.groupbrief.app.usecase.WakeLockHolder
import com.groupbrief.app.work.DailyWorkScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

class GroupBriefApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: AppDatabase by lazy { AppDatabase.get(this) }

    val collectionSettings: CollectionSettings by lazy { CollectionSettings(this) }

    val bridgeSettings: BridgeSettings by lazy { BridgeSettings(this) }

    val groupRepository: GroupRepository by lazy { GroupRepository(database.targetGroupDao()) }

    val messageRepository: MessageRepository by lazy { MessageRepository(database.rawMessageDao()) }

    val calendarTodoRepository: CalendarTodoRepository by lazy {
        CalendarTodoRepository(database.calendarTodoDao())
    }

    val reportRepository: ReportRepository by lazy {
        ReportRepository(
            reportDao = database.dailyReportDao(),
            messageRepository = messageRepository,
        )
    }

    val messageCollector: MessageCollector by lazy { AccessibilityMessageCollector() }

    val collectionOrchestrator: CollectionOrchestrator by lazy {
        CollectionOrchestrator(groupRepository, messageRepository, messageCollector)
    }

    val preconditions: CollectionPreconditions by lazy { CollectionPreconditions(this) }

    val wakeLockHolder: WakeLockHolder by lazy { WakeLockHolder(this) }

    fun createBridgeSyncUseCase(): BridgeSyncUseCase? {
        val config = bridgeSettings.configOrNull() ?: return null
        val client = HttpBridgeClient(config)
        return BridgeSyncUseCase(
            gateway = client,
            groups = { groupRepository.enabledGroups() },
            saveMessages = { messageRepository.saveCollected(it) },
            downloadAttachment = { attachment: BridgeAttachmentDto ->
                val extension = when (attachment.mime) {
                    "image/jpeg" -> ".jpg"
                    "image/webp" -> ".webp"
                    "image/gif" -> ".gif"
                    else -> ".png"
                }
                val file = File(filesDir, "attachments/${attachment.id}$extension")
                runCatching { client.downloadAttachment(attachment.id, file); file.absolutePath }.getOrNull()
            },
            refreshReport = { date -> reportRepository.getOrGenerate(date, force = true) },
            refreshCalendar = { date ->
                reportRepository.getOrGenerate(date, force = false).report?.let { report ->
                    calendarTodoRepository.reconcile(
                        CalendarTodoPlanner.plan(report, date, java.time.ZoneId.systemDefault()).items,
                    )
                }
            },
        )
    }

    val collectOnceUseCase: CollectOnceUseCase by lazy {
        CollectOnceUseCase(collectionOrchestrator, reportRepository, preconditions, wakeLockHolder)
    }

    override fun onCreate() {
        super.onCreate()
        AppNotifier.ensureChannels(this)

        ChatAccessibilityService.onServiceLost = {
            AppNotifier.notifyPrecondition(
                this,
                "无障碍服务已断开，后台采集会失败。请重新开启后再试。",
            )
        }

        DailyWorkScheduler.schedule(this)
        appScope.launch { pruneOldMessages() }
    }

    suspend fun pruneOldMessages() {
        val retention = collectionSettings.retentionDays
        val before = System.currentTimeMillis() - retention * 24L * 60L * 60L * 1000L
        runCatching { messageRepository.deleteOlderThan(before) }
        pruneOldAttachments(before)
    }

    private fun pruneOldAttachments(before: Long) {
        val directory = File(filesDir, "attachments")
        directory.listFiles()?.forEach { file ->
            if (file.isFile && file.lastModified() < before) runCatching { file.delete() }
        }
    }
}
