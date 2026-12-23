package com.groupbrief.app.domain.summary

data class WorkBuddySummaryItem(
    val category: String,
    val title: String,
    val detail: String = "",
    val deadline: String? = null,
    val groupId: String? = null,
    val groupName: String = "",
    val sourceMessageIds: List<String> = emptyList(),
    val incompleteFields: List<String> = emptyList(),
)

data class WorkBuddySummary(
    val reportDate: String,
    val items: List<WorkBuddySummaryItem> = emptyList(),
    val incompleteFields: List<String> = emptyList(),
)
