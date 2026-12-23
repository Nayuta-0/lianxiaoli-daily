package com.groupbrief.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 每日日报。
 *
 * reportDate 形如 2026-01-01，直接做主键，同一天只保留一份；
 * payloadJson 是 [com.groupbrief.app.data.local.ReportPayloadCodec] 序列化出来的
 * 结构化日报，0.1.7 之前的历史行（v1 库）里没有这一列，读出来是 null。
 */
@Entity(tableName = "daily_reports")
data class DailyReportEntity(
    @PrimaryKey val reportDate: String,
    val reportText: String,
    val totalMessages: Int,
    val noiseCount: Int,
    val generatedAt: Long,
    val payloadJson: String? = null,
)
