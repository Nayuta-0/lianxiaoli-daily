package com.groupbrief.app.domain.sync

import com.groupbrief.app.data.local.entity.TargetGroupEntity
import com.groupbrief.app.data.network.BridgeAttachmentDto
import com.groupbrief.app.data.network.BridgeGroupDto
import com.groupbrief.app.data.network.BridgeGateway
import com.groupbrief.app.data.network.BridgeMessageDto
import com.groupbrief.app.data.network.BridgeStatusDto
import com.groupbrief.app.data.network.BridgeSummaryDto
import com.groupbrief.app.data.network.BridgeSyncGroupDto
import com.groupbrief.app.data.network.BridgeSyncRequestDto
import com.groupbrief.app.data.network.BridgeSyncResponseDto
import com.groupbrief.app.data.settings.CollectWindow
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BridgeSyncUseCaseTest {
    private val group = TargetGroupEntity(
        id = 1,
        platform = "QQ",
        displayName = "测试群",
        remoteGroupId = "1125",
    )

    @Test
    fun `recent three days is exactly seventy two hours`() {
        val start = BridgeSyncWindow.startAt(CollectWindow.LAST_3D, now = 1_000_000_000_000L)
        assertEquals(999_740_800_000L, start)
    }

    @Test
    fun `maps image and card source ids without collapsing messages`() {
        val mapped = BridgeMessageMapper.map(
            group = group,
            messages = listOf(
                BridgeMessageDto(
                    groupId = "1125", groupName = "测试群", messageId = "101", sentAt = 1000,
                    senderId = "2", senderName = "甲", text = "[图片]",
                    manualOpenHint = null,
                    attachments = listOf(BridgeAttachmentDto("a1", "image", "ready", "image/png", 4, null)),
                ),
                BridgeMessageDto(
                    groupId = "1125", groupName = "测试群", messageId = "102", sentAt = 2000,
                    senderId = "3", senderName = "乙", text = "[卡片消息:招新通知]",
                    manualOpenHint = "需打开 QQ 或原应用查看卡片内容", attachments = emptyList(),
                ),
            ),
            attachmentPaths = mapOf("a1" to "/tmp/a.png"),
            collectedAt = 3000,
        )
        assertEquals(listOf("101", "102"), mapped.map { it.sourceMessageId })
        assertEquals("/tmp/a.png", mapped[0].attachmentPaths.single())
        assertEquals("需打开 QQ 或原应用查看卡片内容", mapped[1].manualOpenHint)
    }

    @Test
    fun `does not call sync when QQ is logged out`() = runBlocking {
        val gateway = FakeGateway()
        gateway.statusResult = BridgeStatusDto(true, false, null, null, "not_logged_in", "timeout")
        var called = false
        val useCase = BridgeSyncUseCase(
            gateway = gateway,
            groups = { listOf(group) },
            saveMessages = { 0 },
            downloadAttachment = { null },
            refreshReport = {},
            refreshCalendar = {},
            clock = { 1_000_000_000_000L },
        )
        val result = useCase.sync(LocalDate.parse("2026-10-22"), CollectWindow.LAST_3D)
        assertTrue(result.loginRequired)
        assertFalse(called)
        assertEquals(0, gateway.syncCalls)
    }

    @Test
    fun `syncs a group and keeps a failed image visible`() = runBlocking {
        val gateway = FakeGateway()
        gateway.messagesResult = listOf(
            BridgeMessageDto(
                groupId = "1125", groupName = "测试群", messageId = "101", sentAt = 1000,
                senderId = "2", senderName = "甲", text = "[图片]", manualOpenHint = null,
                attachments = listOf(BridgeAttachmentDto("broken", "image", "failed", null, 0, "404")),
            ),
        )
        var saved = emptyList<com.groupbrief.app.domain.report.CollectedMessage>()
        var reportRefreshes = 0
        var calendarRefreshes = 0
        val useCase = BridgeSyncUseCase(
            gateway = gateway,
            groups = { listOf(group) },
            saveMessages = { messages -> saved = messages; messages.size },
            downloadAttachment = { null },
            refreshReport = { reportRefreshes++ },
            refreshCalendar = { calendarRefreshes++ },
            clock = { 1_000_000_000_000L },
        )
        val result = useCase.sync(LocalDate.parse("2026-10-22"), CollectWindow.LAST_3D)
        assertEquals(1, result.insertedCount)
        assertEquals(1, saved.size)
        assertTrue(saved.single().manualOpenHint.orEmpty().contains("图片下载失败"))
        assertEquals(1, reportRefreshes)
        assertEquals(1, calendarRefreshes)
    }

    private class FakeGateway : BridgeGateway {
        var statusResult = BridgeStatusDto(true, true, "2257", "。", null, null)
        var syncCalls = 0
        var messagesResult: List<BridgeMessageDto> = emptyList()

        override suspend fun status() = statusResult

        override suspend fun groups(): List<BridgeGroupDto> = emptyList()

        override suspend fun sync(request: BridgeSyncRequestDto): BridgeSyncResponseDto {
            syncCalls++
            return BridgeSyncResponseDto(
                groups = request.groupIds.map { BridgeSyncGroupDto(it, 1, 1, "no_more", null) },
                fetched = 1,
                inserted = 1,
            )
        }

        override suspend fun messages(groupId: String, startAt: Long, endAt: Long): List<BridgeMessageDto> = messagesResult

        override suspend fun summaries(date: String): List<BridgeSummaryDto> = emptyList()

        override suspend fun downloadAttachment(id: String, destination: File): Long = 0
    }
}
