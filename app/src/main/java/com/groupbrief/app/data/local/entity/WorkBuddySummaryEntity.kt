package com.groupbrief.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "workbuddy_summaries",
    indices = [Index(value = ["summaryKey"], unique = true), Index(value = ["reportDate"])],
)
data class WorkBuddySummaryEntity(
    @PrimaryKey val id: String,
    val summaryKey: String,
    val reportDate: String,
    val payloadJson: String,
    val createdAt: Long,
)
