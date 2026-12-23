package com.groupbrief.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.groupbrief.app.data.local.entity.RawMessageEntity

@Dao
interface RawMessageDao {

    /** 返回每个新插入行的 rowId；被 fingerprint 唯一索引忽略掉的行是 -1。 */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(messages: List<RawMessageEntity>): List<Long>

    @Query(
        """
        SELECT * FROM raw_messages
        WHERE occurredAt >= :startInclusive AND occurredAt < :endExclusive
        ORDER BY occurredAt ASC
        """,
    )
    suspend fun between(startInclusive: Long, endExclusive: Long): List<RawMessageEntity>

    @Query("DELETE FROM raw_messages WHERE occurredAt < :beforeTimestamp")
    suspend fun deleteOlderThan(beforeTimestamp: Long)

    @Query(
        """
        SELECT COUNT(*) FROM raw_messages
        WHERE occurredAt >= :startInclusive AND occurredAt < :endExclusive
        """,
    )
    suspend fun countBetween(startInclusive: Long, endExclusive: Long): Int

    @Query(
        """
        SELECT COUNT(*) FROM raw_messages
        WHERE occurredAt >= :startInclusive AND occurredAt < :endExclusive
          AND occurredAtKnown = 0
        """,
    )
    suspend fun countUnknownTimeBetween(startInclusive: Long, endExclusive: Long): Int

    @Query("SELECT MAX(collectedAt) FROM raw_messages")
    suspend fun maxCollectedAt(): Long?
}
