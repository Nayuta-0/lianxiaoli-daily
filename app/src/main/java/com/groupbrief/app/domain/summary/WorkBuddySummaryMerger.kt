package com.groupbrief.app.domain.summary

import com.groupbrief.app.domain.model.MessageCategory
import com.groupbrief.app.domain.model.PlatformType
import com.groupbrief.app.domain.report.DailyReport
import com.groupbrief.app.domain.report.ReportMessage
import com.groupbrief.app.domain.report.ReportQa
import com.groupbrief.app.domain.report.ReportTodo
import java.time.LocalDate
import java.time.OffsetDateTime

object WorkBuddySummaryMerger {
    fun merge(rule: DailyReport, summaries: List<WorkBuddySummary>): DailyReport {
        if (summaries.isEmpty()) return rule
        val items = summaries.flatMap(WorkBuddySummaryValidator::validItems)
        if (items.isEmpty()) return rule

        val aiTodos = items.filter { it.category == "todo" }.map {
            ReportTodo(
                title = it.title,
                deadlineText = displayDeadline(it.deadline),
                deadlineIso = it.deadline?.take(10),
                groupName = it.groupName,
                groupId = it.groupId,
                sourceMessageIds = it.sourceMessageIds,
            )
        }
        val aiImportant = items.filter { it.category == "important_notice" }.map {
            message(it, MessageCategory.IMPORTANT)
        }
        val aiNoteworthy = items.filter { it.category == "worth_reading" }.map {
            message(it, MessageCategory.NOTEWORTHY)
        }
        val aiQas = items.filter { it.category == "question" }.map {
            ReportQa(
                question = it.title,
                asker = "",
                groupName = it.groupName,
                answer = it.detail.takeIf(String::isNotBlank),
                answerSender = null,
                groupId = it.groupId,
                sourceMessageIds = it.sourceMessageIds,
            )
        }

        val todos = aiTodos + rule.todos.filter { existing -> aiTodos.none { same(it, existing) } }
        val important = aiImportant + rule.important.filter { existing -> aiImportant.none { same(it, existing) } }
        val noteworthy = aiNoteworthy + rule.noteworthy.filter { existing -> aiNoteworthy.none { same(it, existing) } }
        val qas = aiQas + rule.qas.filter { existing -> aiQas.none { same(it, existing) } }
        val notifications = (important + noteworthy).distinctBy { item ->
            item.sourceMessageIds.sorted().joinToString(",") + "|" + normalize(item.content)
        }
        return rule.copy(
            todos = todos,
            important = important,
            noteworthy = noteworthy,
            qas = qas,
            notifications = notifications,
        )
    }

    private fun message(item: WorkBuddySummaryItem, category: MessageCategory) = ReportMessage(
        platform = PlatformType.QQ,
        groupName = item.groupName,
        sender = "WorkBuddy",
        content = listOf(item.title, item.detail).filter { it.isNotBlank() }.joinToString("\n"),
        category = category,
        groupId = item.groupId,
        sourceMessageIds = item.sourceMessageIds,
    )

    private fun same(a: ReportTodo, b: ReportTodo): Boolean =
        a.sourceMessageIds.any { it in b.sourceMessageIds } || normalize(a.title) == normalize(b.title)

    private fun same(a: ReportMessage, b: ReportMessage): Boolean =
        a.sourceMessageIds.any { it in b.sourceMessageIds } || normalize(a.content) == normalize(b.content)

    private fun same(a: ReportQa, b: ReportQa): Boolean =
        a.sourceMessageIds.any { it in b.sourceMessageIds } || normalize(a.question) == normalize(b.question)

    private fun normalize(value: String) = value.replace(Regex("""\s+"""), "").lowercase()

    private fun displayDeadline(value: String?): String {
        if (value.isNullOrBlank()) return "未指定截止时间"
        return runCatching {
            val date = OffsetDateTime.parse(value).toLocalDate()
            "${date.monthValue}月${date.dayOfMonth}日"
        }.getOrElse {
            runCatching {
                val date = LocalDate.parse(value.take(10))
                "${date.monthValue}月${date.dayOfMonth}日"
            }.getOrDefault("未指定截止时间")
        }
    }
}
