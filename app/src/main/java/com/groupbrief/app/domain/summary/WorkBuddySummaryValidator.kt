package com.groupbrief.app.domain.summary

import java.time.OffsetDateTime

object WorkBuddySummaryValidator {
    private val categories = setOf("important_notice", "todo", "question", "worth_reading")
    private fun compact(value: String) = value.replace(Regex("""[\s，。！？!?、,.：:；;（）()\[\]【】“”‘’'"_-]"""), "")

    fun validate(summary: WorkBuddySummary): List<String> = buildList {
        for ((index, item) in summary.items.withIndex()) {
            if (compact(item.title).length < 4) add("items[$index].title 只有人名或信息不足")
            if (item.sourceMessageIds.none { it.isNotBlank() }) add("items[$index].sourceMessageIds 不能为空")
            if (item.category !in categories) add("items[$index].category 无效")
            val deadline = item.deadline
            if (deadline != null && runCatching { OffsetDateTime.parse(deadline) }.isFailure) {
                add("items[$index].deadline 必须是 ISO-8601 日期时间")
            }
        }
    }

    fun validItems(summary: WorkBuddySummary): List<WorkBuddySummaryItem> =
        if (validate(summary).isEmpty()) summary.items else emptyList()
}
