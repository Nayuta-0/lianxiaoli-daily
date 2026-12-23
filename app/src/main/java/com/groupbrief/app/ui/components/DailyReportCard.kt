package com.groupbrief.app.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.groupbrief.app.domain.report.DailyReport
import com.groupbrief.app.domain.report.ReportMessage
import com.groupbrief.app.domain.report.ReportQa
import com.groupbrief.app.domain.report.ReportTexts

/**
 * 日报结构化展示，保留原版四类信息：
 * 重要通知、今日待办、群内问答、值得一看。
 */
@Composable
fun DailyReportCard(report: DailyReport, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = ReportTexts.summary(report),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SectionHeader(ReportTexts.SECTION_IMPORTANT, report.important.size, "条")
        if (report.important.isEmpty()) {
            EmptyLine(ReportTexts.noImportanceHint())
        } else {
            report.important.forEach { MessageRow(it) }
        }

        HorizontalDivider()

        SectionHeader(ReportTexts.SECTION_TODO, report.todos.size, "项")
        if (report.todos.isEmpty()) {
            EmptyLine(ReportTexts.noTodoHint())
        } else {
            report.todos.forEach { todo ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(todo.title, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            ReportTexts.deadlineLabel(todo, report.date),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (todo.groupName.isNotBlank()) {
                            Text(todo.groupName, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }

        HorizontalDivider()

        SectionHeader(ReportTexts.SECTION_QA, report.qas.size, "条")
        if (report.qas.isEmpty()) {
            EmptyLine(ReportTexts.noQaHint())
        } else {
            report.qas.forEach { QaRow(it) }
        }

        HorizontalDivider()

        SectionHeader(ReportTexts.SECTION_NOTEWORTHY, report.noteworthy.size, "条")
        if (report.noteworthy.isEmpty()) {
            EmptyLine(ReportTexts.noNoteworthyHint())
        } else {
            report.noteworthy.forEach { MessageRow(it, showSender = false) }
        }

        Text(
            text = ReportTexts.noiseTail(report),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (report.uncertainTimeCount > 0) {
            Text(
                ReportTexts.uncertainTimeHint(report.uncertainTimeCount),
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

@Composable
private fun SectionHeader(title: String, count: Int, unit: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text("$count $unit", style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun MessageRow(message: ReportMessage, showSender: Boolean = true) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val who = buildString {
                    if (message.groupName.isNotBlank()) append(message.groupName)
                    if (showSender && message.sender.isNotBlank()) {
                        if (isNotEmpty()) append(" · ")
                        append(message.sender)
                    }
                }
                if (who.isNotBlank()) {
                    Text(who, style = MaterialTheme.typography.labelMedium)
                }
                val time = ReportTexts.timeLabel(message.occurredAt, message.occurredAtKnown)
                if (time != null) {
                    Text(time, style = MaterialTheme.typography.labelSmall)
                }
            }
            Text(message.content, style = MaterialTheme.typography.bodyMedium)
            message.manualOpenHint?.let { hint ->
                Text(
                    text = hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            message.attachmentPaths.forEach { path ->
                AttachmentImage(path)
            }
            if (message.mergedCount > 1) {
                Text(
                    "已合并 ${message.mergedCount} 条相近消息",
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

@Composable
private fun QaRow(qa: ReportQa) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "${qa.groupName} · ${qa.asker}",
                style = MaterialTheme.typography.labelMedium,
            )
            Text("问：${qa.question}", style = MaterialTheme.typography.bodyMedium)
            Text(
                if (qa.answer.isNullOrBlank()) {
                    ReportTexts.QA_NO_ANSWER
                } else {
                    "答（${qa.answerSender ?: "群成员"}）：${qa.answer}"
                },
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun AttachmentImage(path: String) {
    val bitmap = remember(path) { BitmapFactory.decodeFile(path) }
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "消息图片附件",
            modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
            contentScale = ContentScale.Fit,
        )
    } else {
        Text(
            text = "图片附件无法预览，请点开原应用查看",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun EmptyLine(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall)
}


