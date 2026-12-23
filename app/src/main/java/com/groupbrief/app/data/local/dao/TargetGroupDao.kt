package com.groupbrief.app.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.groupbrief.app.data.local.entity.TargetGroupEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TargetGroupDao {

    @Query("SELECT * FROM target_groups ORDER BY sortOrder ASC, id ASC")
    fun observeAll(): Flow<List<TargetGroupEntity>>

    @Query("SELECT * FROM target_groups WHERE enabled = 1 ORDER BY sortOrder ASC, id ASC")
    suspend fun enabledGroups(): List<TargetGroupEntity>

    /** INSERT OR REPLACE，配合 (platform, displayName) 唯一索引做去重。 */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(group: TargetGroupEntity): Long

    @Update
    suspend fun update(group: TargetGroupEntity)

    @Delete
    suspend fun delete(group: TargetGroupEntity)

    @Query("DELETE FROM target_groups WHERE platform IN (:platforms)")
    suspend fun deleteByPlatformNames(platforms: List<String>): Int

    @Query("UPDATE target_groups SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)

    @Query("UPDATE target_groups SET lastCollectedAt = :collectedAt, lastStatus = :status WHERE id = :id")
    suspend fun updateCollectionStatus(id: Long, collectedAt: Long, status: String)
}

