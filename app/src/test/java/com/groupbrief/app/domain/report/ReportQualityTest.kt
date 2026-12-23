package com.groupbrief.app.domain.report

import com.groupbrief.app.domain.model.PlatformType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class ReportQualityTest {

    private val zone = ZoneId.of("Asia/Shanghai")
    private val collectedAt = LocalDateTime.parse("2026-10-21T17:48:00")
        .atZone(zone).toInstant().toEpochMilli()

    private fun ts(text: String): Long =
        LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `sender metadata is not emitted as a standalone message`() {
        val nodes = listOf(
            ScreenNode("软国2026级队群", bounds = NodeBounds(0, 80, 400, 110)),
            ScreenNode("群主", bounds = NodeBounds(0, 120, 80, 150)),
            ScreenNode("辅导员-曲效宁", bounds = NodeBounds(80, 120, 300, 150)),
            ScreenNode("15:12", bounds = NodeBounds(850, 120, 950, 150)),
            ScreenNode("请已提交入党申请书的同学按时参加培训", bounds = NodeBounds(100, 160, 800, 220)),
        )

        val parsed = ScreenTextParser.parseNodes(nodes, collectedAt, "软国2026级队群", zone)

        assertFalse(parsed.any { it.content == "辅导员-曲效宁" })
        assertEquals(1, parsed.size)
        assertEquals("请已提交入党申请书的同学按时参加培训", parsed[0].content)
    }

    @Test
    fun `name or role only messages are excluded from report sections`() {
        val nameOnly = CollectedMessage(
            platform = PlatformType.QQ,
            groupName = "软国2026级队群",
            sender = "群主",
            content = "辅导员-曲效宁",
            occurredAt = ts("2026-10-21T15:12:00"),
            collectedAt = collectedAt,
            occurredAtKnown = true,
        )

        val report = DailyReportGenerator.generate("2026-10-21", listOf(nameOnly))
        assertTrue(report.important.isEmpty())
        assertTrue(report.noteworthy.isEmpty())
    }

    @Test
    fun `insurance coverage period is not treated as a deadline`() {
        val message = CollectedMessage(
            platform = PlatformType.QQ,
            groupName = "软国2026级队群",
            sender = "群主",
            content = "【2027年度学生基本医疗保险参保通知】保障时间：2027年1月1日至12月31日。学校将于【11月5日】统计参保情况。",
            occurredAt = ts("2026-10-21T15:12:00"),
            collectedAt = collectedAt,
            occurredAtKnown = true,
        )

        val report = DailyReportGenerator.generate("2026-10-21", listOf(message))
        assertTrue(report.todos.isEmpty())
    }
}
