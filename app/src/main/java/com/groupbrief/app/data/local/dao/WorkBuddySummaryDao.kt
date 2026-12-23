package com.groupbrief.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.groupbrief.app.data.local.entity.WorkBuddySummaryEntity

@Dao
interface WorkBuddySummaryDao {
    @Query("SELECT * FROM workbuddy_summaries WHERE reportDate = :date ORDER BY createdAt ASC")
    suspend fun forDate(date: String): List<WorkBuddySummaryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<WorkBuddySummaryEntity>)

    @Query("DELETE FROM workbuddy_summaries WHERE reportDate = :date")
    suspend fun deleteForDate(date: String)
}
