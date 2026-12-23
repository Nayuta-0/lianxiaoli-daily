package com.groupbrief.app.domain.report

/**
 * 日报文本模板：保留 0.1.7 的四类信息板块。
 *
 * 合并过的通知会带 `合N` 标记，让用户知道这里收敛了几条相近内容。
 */
object DailyReportFormatter {

    fun format(report: DailyReport): String = buildString {
        appendLine(ReportTexts.reportTitle(report.date))
        appendLine(ReportTexts.summary(report))
        if (report.uncertainTimeCount > 0) {
            appendLine(ReportTexts.uncertainTimeHint(report.uncertainTimeCount))
        }
        appendLine()

        appendSection(
            title = "【${ReportTexts.SECTION_IMPORTANT}】${report.important.size} 条",
            items = report.important.map(::messageLine),
            emptyHint = ReportTexts.noImportanceHint(),
        )
        appendLine()

        appendSection(
            title = "【${ReportTexts.SECTION_TODO}】${report.todos.size} 项",
            items = report.todos.map { todo ->
                "${todo.title}｜${ReportTexts.deadlineLabel(todo, report.date)}"
            },
            emptyHint = ReportTexts.noTodoHint(),
        )
        appendLine()

        appendSection(
            title = "【${ReportTexts.SECTION_QA}】${report.qas.size} 条",
            items = report.qas.map(::qaLine),
            emptyHint = ReportTexts.noQaHint(),
        )
        appendLine()

        appendSection(
            title = "【${ReportTexts.SECTION_NOTEWORTHY}】${report.noteworthy.size} 条",
            items = report.noteworthy.map(::noteworthyLine),
            emptyHint = ReportTexts.noNoteworthyHint(),
        )
        appendLine()
        append(ReportTexts.noiseTail(report))
    }

    private fun StringBuilder.appendSection(title: String, items: List<String>, emptyHint: String) {
        appendLine(title)
        if (items.isEmpty()) {
            appendLine("  · $emptyHint")
        } else {
            items.forEach { appendLine("  · $it") }
        }
    }

    private fun messageLine(message: ReportMessage): String = buildString {
        val time = ReportTexts.timeLabel(message.occurredAt, message.occurredAtKnown)
        if (time != null) append("$time ")
        if (message.groupName.isNotBlank()) append("${message.groupName}：")
        if (message.sender.isNotBlank() && message.sender != ScreenTextParser.UNKNOWN_SENDER) {
            append("${message.sender}：")
        }
        append(message.content)
        if (message.mergedCount > 1) {
            append("（${ReportTexts.MERGED_SUFFIX}${message.mergedCount}）")
        }
        message.manualOpenHint?.let {
            appendLine()
            append("    提示：$it")
        }
        if (message.attachmentPaths.isNotEmpty()) {
            appendLine()
            append("    图片附件：已保存 ${message.attachmentPaths.size} 张")
        }
    }

    private fun noteworthyLine(message: ReportMessage): String = buildString {
        if (message.groupName.isNotBlank()) append("${message.groupName}：")
        append(message.content)
        message.manualOpenHint?.let {
            appendLine()
            append("    提示：$it")
        }
        if (message.attachmentPaths.isNotEmpty()) {
            appendLine()
            append("    图片附件：已保存 ${message.attachmentPaths.size} 张")
        }
    }

    private fun qaLine(qa: ReportQa): String = buildString {
        append("问（${qa.groupName} · ${qa.asker}）：${qa.question}")
        appendLine()
        append("    ")
        val answer = qa.answer
        if (answer.isNullOrBlank()) {
            append(ReportTexts.QA_NO_ANSWER)
        } else {
            append("答（${qa.answerSender ?: ScreenTextParser.UNKNOWN_SENDER}）：$answer")
        }
    }
}
