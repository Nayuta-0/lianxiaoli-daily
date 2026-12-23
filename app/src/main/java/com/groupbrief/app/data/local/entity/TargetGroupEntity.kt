package com.groupbrief.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 需要采集的目标群。
 *
 * (platform, displayName) 上的唯一索引配合 DAO 的 INSERT OR REPLACE，
 * 让重复添加同一个群不会产生多行——与原版 0.1.7 的建表语句一致。
 */
@Entity(
    tableName = "target_groups",
    indices = [Index(value = ["platform", "displayName"], unique = true), Index(value = ["platform", "remoteGroupId"], unique = true)],
)
data class TargetGroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val platform: String,
    val displayName: String,
    val remoteGroupId: String? = null,
    val aliases: String = "",
    val enabled: Boolean = true,
    val sortOrder: Int = 0,
    val lastCollectedAt: Long? = null,
    val lastStatus: String? = null,
)
