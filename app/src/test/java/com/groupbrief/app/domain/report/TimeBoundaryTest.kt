package com.groupbrief.app.domain.report

import com.groupbrief.app.domain.collector.ScrollProgressPolicy
import com.groupbrief.app.domain.model.PlatformType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class TimeBoundaryTest {

    private val zone = ZoneId.of("Asia/Shanghai")
    private val collectedAt = LocalDateTime.parse("2026-10-20T20:00:00")
        .atZone(zone).toInstant().toEpochMilli()

    private fun epoch(text: String): Long =
        LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    private fun parseTime(line: String): ParsedScreenMessage {
        val parsed = ScreenTextParser.parse(
            listOf(line, "这是一条足够长的消息内容"),
            collectedAt,
            "测试群",
            zone,
        )
        return parsed.first()
    }

    @Test
    fun `month and day label without clock is recognized`() {
        val message = parseTime("10月12日")
        assertTrue(message.occurredAtKnown)
        assertEquals(epoch("2026-10-12T00:00:00"), message.occurredAt)
    }

    @Test
    fun `full date with year is recognized`() {
        val message = parseTime("2026年10月12日 18:30")
        assertTrue(message.occurredAtKnown)
        assertEquals(epoch("2026-10-12T18:30:00"), message.occurredAt)
    }

    @Test
    fun `day before yesterday label is recognized`() {
        val message = parseTime("前天 18:30")
        assertTrue(message.occurredAtKnown)
        assertEquals(epoch("2026-10-18T18:30:00"), message.occurredAt)
    }

    @Test
    fun `weekday label is recognized`() {
        val message = parseTime("星期一 18:30")
        assertTrue(message.occurredAtKnown)
        assertEquals(epoch("2026-10-19T18:30:00"), message.occurredAt)
    }


    @Test
    fun `QQ weekday label without clock is recognized`() {
        val message = parseTime("星期天")
        assertTrue(message.occurredAtKnown)
        assertEquals(epoch("2026-10-18T00:00:00"), message.occurredAt)
    }

    @Test
    fun `QQ month slash day label without clock is recognized`() {
        val message = parseTime("08/10")
        assertTrue(message.occurredAtKnown)
        assertEquals(epoch("2026-08-10T00:00:00"), message.occurredAt)
    }

    @Test
    fun `time boundary stops only on known older messages`() {
        val cutoff = epoch("2026-10-17T20:00:00")
        val olderKnown = CollectedMessage(
            platform = PlatformType.QQ,
            groupName = "测试群",
            sender = "小明",
            content = "三天前的消息",
            occurredAt = epoch("2026-10-17T19:00:00"),
            collectedAt = collectedAt,
            occurredAtKnown = true,
        )
        val olderUnknown = olderKnown.copy(occurredAtKnown = false)

        assertTrue(ScrollProgressPolicy.reachedTimeBoundary(listOf(olderKnown), cutoff))
        assertFalse(ScrollProgressPolicy.reachedTimeBoundary(listOf(olderUnknown), cutoff))
    }
}

