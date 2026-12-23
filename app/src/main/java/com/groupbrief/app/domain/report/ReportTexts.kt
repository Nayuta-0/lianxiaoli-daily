package com.groupbrief.app.domain.report

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * 日报中的文案。保持 GroupBrief 0.1.7 的四类信息：
 * 重要通知、今日待办、群内问答、值得一看。
 */
object ReportTexts {

    const val SECTION_IMPORTANT = "重要通知"
    const val SECTION_TODO = "今日待办"
    const val SECTION_QA = "群内问答"
    const val SECTION_NOTEWORTHY = "值得一看"

    const val QA_NO_ANSWER = "该问题暂无人回答"
    const val NO_ANSWER_SHORT = "无人回答"
    const val MERGED_SUFFIX = "合"

    private val clockFormatter = DateTimeFormatter.ofPattern("HH:mm")
    private val shortDate = DateTimeFormatter.ofPattern("MM-dd")

    fun reportTitle(date: String): String = "群消息日报（$date）"

    fun summary(report: DailyReport): String = buildString {
        append("共采集 ${report.totalMessages} 条")
        append("，重要通知 ${report.important.size} 条")
        append("，待办 ${report.todos.size} 项")
        append("，问答 ${report.qas.size} 条")
        append("，值得一看 ${report.noteworthy.size} 条")
    }

    fun noiseTail(report: DailyReport): String = "另有 ${report.noiseCount} 条判为闲聊，已收起"

    fun emptyHint(): String = "今天还没有采集到需要你关注的消息。"

    fun uncertainTimeHint(count: Int): String =
        "其中 $count 条没有抓到发送时间，按采集时刻计入今天"

    fun noImportanceHint(): String = "暂无重要通知"

    fun noTodoHint(): String = "暂无待办"

    fun noQaHint(): String = "暂无群内问答"

    fun noNoteworthyHint(): String = "暂无值得一看的内容"

    /** 通知栏里的一行摘要。 */
    fun briefLine(report: DailyReport): String {
        val parts = buildList {
            if (report.important.isNotEmpty()) add("通知 ${report.important.size}")
            if (report.todos.isNotEmpty()) add("待办 ${report.todos.size}")
            if (report.qas.isNotEmpty()) add("问答 ${report.qas.size}")
            if (report.noteworthy.isNotEmpty()) add("可看 ${report.noteworthy.size}")
        }
        return if (parts.isEmpty()) "无待关注内容" else parts.joinToString(" · ")
    }

    fun deadlineLabel(todo: ReportTodo, reportDate: String): String {
        val iso = todo.deadlineIso ?: return todo.deadlineText
        val remaining = runCatching {
            ChronoUnit.DAYS.between(LocalDate.parse(reportDate), LocalDate.parse(iso)).toInt()
        }.getOrNull() ?: return todo.deadlineText
        return when {
            remaining > 0 -> "${todo.deadlineText} · 剩 $remaining 天"
            remaining == 0 -> "${todo.deadlineText} · 今天截止"
            else -> "${todo.deadlineText} · 已过期"
        }
    }

    /** 未抓到时间时返回 null，调用方据此隐藏时间前缀。 */
    fun timeLabel(occurredAt: Long, occurredAtKnown: Boolean, zone: ZoneId = ZoneId.systemDefault()): String? {
        if (!occurredAtKnown) return null
        return runCatching {
            Instant.ofEpochMilli(occurredAt).atZone(zone).toLocalTime().format(clockFormatter)
        }.getOrNull()
    }

    fun shortDateLabel(iso: String): String =
        runCatching { LocalDate.parse(iso).format(shortDate) }.getOrDefault(iso)
}
