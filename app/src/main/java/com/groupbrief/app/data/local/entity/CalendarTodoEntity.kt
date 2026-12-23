package com.groupbrief.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "calendar_todos",
    indices = [
        Index(value = ["dedupeKey"], unique = true),
        Index(value = ["calendarDate"]),
        Index(value = ["done"]),
    ],
)
data class CalendarTodoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dedupeKey: String,
    val calendarDate: String,
    val deadlineAt: String? = null,
    val deadlineKnown: Boolean,
    val title: String,
    val detail: String = "",
    val groupId: String? = null,
    val groupName: String = "",
    val sourceMessageIdsJson: String,
    val origin: String,
    val done: Boolean = false,
    val doneAt: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
)
