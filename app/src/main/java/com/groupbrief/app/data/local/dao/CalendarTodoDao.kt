package com.groupbrief.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.groupbrief.app.data.local.entity.CalendarTodoEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CalendarTodoDao {
    @Query("SELECT * FROM calendar_todos WHERE calendarDate BETWEEN :startDate AND :endDate ORDER BY calendarDate ASC, done ASC, title ASC")
    fun observeBetween(startDate: String, endDate: String): Flow<List<CalendarTodoEntity>>

    @Query("SELECT * FROM calendar_todos WHERE calendarDate = :date ORDER BY done ASC, title ASC")
    fun observeDate(date: String): Flow<List<CalendarTodoEntity>>

    @Query("SELECT * FROM calendar_todos WHERE dedupeKey = :key LIMIT 1")
    suspend fun findByKey(key: String): CalendarTodoEntity?

    @Query("SELECT * FROM calendar_todos WHERE done = 0 AND calendarDate < :today ORDER BY calendarDate ASC, title ASC")
    fun observeOverdue(today: String): Flow<List<CalendarTodoEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(todo: CalendarTodoEntity): Long

    @Query("UPDATE calendar_todos SET done = :done, doneAt = :doneAt, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setDone(id: Long, done: Boolean, doneAt: Long?, updatedAt: Long)

    @Query("SELECT * FROM calendar_todos WHERE calendarDate = :date ORDER BY done ASC, title ASC")
    suspend fun itemsForDate(date: String): List<CalendarTodoEntity>
}
