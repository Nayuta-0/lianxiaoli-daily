package com.groupbrief.app.domain.calendar

import com.groupbrief.app.domain.report.DailyReport
import com.groupbrief.app.domain.report.ReportTodo
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarTodoPlannerTest {
    @Test
    fun `deadline uses local date and missing deadline uses report date`() {
        val plan = CalendarTodoPlanner.plan(
            report = DailyReport(
                date = "2026-10-21",
                totalMessages = 2,
                noiseCount = 0,
                todos = listOf(
                    ReportTodo(
                        title = "明天18点前提交报名表",
                        deadlineText = "10月22日",
                        deadlineIso = "2026-10-22T18:00:00+08:00",
                        groupName = "测试群",
                        groupId = "1125",
                        sourceMessageIds = listOf("m1"),
                    ),
                    ReportTodo(
                        title = "补充提交实验报告附件",
                        deadlineText = "未指定",
                        deadlineIso = null,
                        groupName = "测试群",
                        groupId = "1125",
                        sourceMessageIds = listOf("m2"),
                    ),
                ),
            ),
            reportDate = LocalDate.parse("2026-10-21"),
            zone = ZoneId.of("Asia/Shanghai"),
        )
        assertEquals(LocalDate.parse("2026-10-22"), plan.items[0].calendarDate)
        assertTrue(plan.items[0].deadlineKnown)
        assertEquals(LocalDate.parse("2026-10-21"), plan.items[1].calendarDate)
        assertFalse(plan.items[1].deadlineKnown)
    }

    @Test
    fun `invalid deadline is reported instead of crashing`() {
        val plan = CalendarTodoPlanner.plan(
            report = DailyReport(
                date = "2026-10-21", totalMessages = 1, noiseCount = 0,
                todos = listOf(
                    ReportTodo(
                        title = "需要处理的完整事项",
                        deadlineText = "明天下午",
                        deadlineIso = "not-a-date",
                        groupName = "测试群",
                        sourceMessageIds = listOf("m1"),
                    ),
                ),
            ),
            reportDate = LocalDate.parse("2026-10-21"),
            zone = ZoneId.of("Asia/Shanghai"),
        )
        assertEquals(0, plan.items.size)
        assertEquals(1, plan.invalid.size)
    }
}
