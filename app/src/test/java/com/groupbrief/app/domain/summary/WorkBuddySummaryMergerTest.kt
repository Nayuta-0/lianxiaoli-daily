package com.groupbrief.app.domain.summary

import com.groupbrief.app.domain.report.DailyReport
import com.groupbrief.app.domain.report.ReportTodo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkBuddySummaryMergerTest {
    @Test
    fun `workbuddy todo replaces duplicate rule todo and keeps source ids`() {
        val rule = DailyReport(
            date = "2026-10-22",
            totalMessages = 1,
            noiseCount = 0,
            todos = listOf(
                ReportTodo(
                    title = "明天交表",
                    groupId = "1125",
                    sourceMessageIds = listOf("m1"),
                    deadlineText = "10月23日",
                    deadlineIso = "2026-10-23",
                    groupName = "测试群",
                ),
            ),
        )
        val ai = WorkBuddySummary(
            reportDate = "2026-10-22",
            items = listOf(
                WorkBuddySummaryItem(
                    category = "todo",
                    title = "明天18点前提交报名表",
                    detail = "群内通知",
                    deadline = "2026-10-23T18:00:00+08:00",
                    groupId = "1125",
                    groupName = "测试群",
                    sourceMessageIds = listOf("m1"),
                    incompleteFields = emptyList(),
                ),
            ),
        )
        val merged = WorkBuddySummaryMerger.merge(rule, listOf(ai))
        assertEquals(1, merged.todos.size)
        assertEquals("明天18点前提交报名表", merged.todos.single().title)
        assertEquals(listOf("m1"), merged.todos.single().sourceMessageIds)
    }

    @Test
    fun `name only and sourced-less entries are rejected`() {
        val errors = WorkBuddySummaryValidator.validate(
            WorkBuddySummary(
                reportDate = "2026-10-22",
                items = listOf(
                    WorkBuddySummaryItem("todo", "小明", "", null, "1", "群", emptyList(), emptyList()),
                ),
            ),
        )
        assertTrue(errors.isNotEmpty())
    }

    @Test
    fun `missing workbuddy summary keeps rule report unchanged`() {
        val rule = DailyReport("2026-10-22", 1, 0, todos = listOf(ReportTodo("完整待办说明", "10月23日", "2026-10-23", "测试群")))
        val merged = WorkBuddySummaryMerger.merge(rule, emptyList())
        assertEquals(rule, merged)
        assertFalse(merged.todos.isEmpty())
    }
}
