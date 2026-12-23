package com.groupbrief.app.domain.calendar

import java.time.LocalDate

data class CalendarTodoDraft(
    val dedupeKey: String,
    val calendarDate: LocalDate,
    val deadlineAt: String?,
    val deadlineKnown: Boolean,
    val title: String,
    val detail: String,
    val groupId: String?,
    val groupName: String,
    val sourceMessageIds: List<String>,
    val origin: String,
)

data class CalendarPlanResult(val items: List<CalendarTodoDraft>, val invalid: List<String>)

data class CalendarTodo(
    val id: Long,
    val calendarDate: LocalDate,
    val deadlineAt: String?,
    val deadlineKnown: Boolean,
    val title: String,
    val detail: String,
    val groupId: String?,
    val groupName: String,
    val sourceMessageIds: List<String>,
    val origin: String,
    val done: Boolean,
    val doneAt: Long?,
)
