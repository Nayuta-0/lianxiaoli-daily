package com.groupbrief.app.domain.report

import com.groupbrief.app.domain.model.MessageCategory
import com.groupbrief.app.domain.model.PlatformType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class AttachmentDetectionTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    private fun ts(text: String): Long =
        LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `article card marks message as requiring manual open`() {
        val collectedAt = ts("2026-10-10T20:00:00")
        val nodes = listOf(
            ScreenNode("20:01", bounds = NodeBounds(0, 80, 100, 110)),
            ScreenNode("小明", bounds = NodeBounds(100, 120, 200, 150)),
            ScreenNode("分享一篇文章", bounds = NodeBounds(100, 160, 500, 190)),
            ScreenNode(
                text = "查看详情",
                bounds = NodeBounds(100, 200, 300, 230),
                isClickable = true,
            ),
            ScreenNode("20:02", bounds = NodeBounds(0, 300, 100, 330)),
            ScreenNode("小红", bounds = NodeBounds(100, 340, 200, 370)),
            ScreenNode("收到收到", bounds = NodeBounds(100, 380, 300, 410)),
        )

        val parsed = ScreenTextParser.parseNodes(nodes, collectedAt, "测试群", zone)

        assertEquals(2, parsed.size)
        assertEquals("分享一篇文章", parsed[0].content)
        assertNotNull(parsed[0].manualOpenHint)
        assertTrue(parsed[0].manualOpenHint!!.contains("点开原应用"))
    }

    @Test
    fun `image node is attached to nearest message`() {
        val collectedAt = ts("2026-10-10T20:00:00")
        val imageBounds = NodeBounds(100, 210, 500, 450)
        val nodes = listOf(
            ScreenNode("20:01", bounds = NodeBounds(0, 80, 100, 110)),
            ScreenNode("小明", bounds = NodeBounds(100, 120, 200, 150)),
            ScreenNode("看这张图片", bounds = NodeBounds(100, 160, 500, 190)),
            ScreenNode(isImage = true, bounds = imageBounds, contentDescription = "图片"),
            ScreenNode("20:02", bounds = NodeBounds(0, 520, 100, 550)),
            ScreenNode("小红", bounds = NodeBounds(100, 560, 200, 590)),
            ScreenNode("收到收到", bounds = NodeBounds(100, 600, 300, 630)),
        )

        val parsed = ScreenTextParser.parseNodes(nodes, collectedAt, "测试群", zone)

        assertEquals(2, parsed.size)
        assertEquals(listOf(imageBounds), parsed[0].imageBounds)
        assertTrue(parsed[1].imageBounds.isEmpty())
    }

    @Test
    fun `report generation preserves image attachments and manual open hint`() {
        val message = CollectedMessage(
            platform = PlatformType.QQ,
            groupName = "测试群",
            sender = "小明",
            content = "这是一个需要点开查看的文章卡片，里面有完整通知内容",
            occurredAt = ts("2026-10-10T20:01:00"),
            collectedAt = ts("2026-10-10T20:00:00"),
            occurredAtKnown = true,
            attachmentPaths = listOf("/tmp/example.png"),
            manualOpenHint = "该消息是小程序或文章卡片，完整内容需要点开原应用查看",
        )

        val report = DailyReportGenerator.generate("2026-10-10", listOf(message))
        val rendered = (report.important + report.noteworthy).first()

        assertEquals(listOf("/tmp/example.png"), rendered.attachmentPaths)
        assertEquals(message.manualOpenHint, rendered.manualOpenHint)
    }
    @Test
    fun `image only node becomes a visible image message`() {
        val collectedAt = ts("2026-10-10T20:00:00")
        val imageBounds = NodeBounds(100, 120, 500, 400)
        val nodes = listOf(
            ScreenNode("20:01", bounds = NodeBounds(0, 80, 100, 110)),
            ScreenNode(isImage = true, bounds = imageBounds, contentDescription = "图片"),
        )

        val parsed = ScreenTextParser.parseNodes(nodes, collectedAt, "测试群", zone)

        assertEquals(1, parsed.size)
        assertEquals("图片", parsed[0].content)
        assertEquals(listOf(imageBounds), parsed[0].imageBounds)
    }

    @Test
    fun `messages with attachments or manual hint are not classified as noise`() {
        val base = java.time.LocalDate.of(2026, 10, 10)
        val imageOnly = CollectedMessage(
            platform = PlatformType.QQ,
            groupName = "测试群",
            sender = "群成员",
            content = "图片",
            occurredAt = ts("2026-10-10T20:01:00"),
            collectedAt = ts("2026-10-10T20:00:00"),
            occurredAtKnown = true,
            attachmentPaths = listOf("/tmp/example.png"),
        )
        val article = imageOnly.copy(
            content = "详情",
            attachmentPaths = emptyList(),
            manualOpenHint = ScreenTextParser.MANUAL_OPEN_HINT,
        )

        assertEquals(MessageCategory.NOTEWORTHY, MessageClassifier.classify(imageOnly, base).category)
        assertEquals(MessageCategory.NOTEWORTHY, MessageClassifier.classify(article, base).category)
    }
}
