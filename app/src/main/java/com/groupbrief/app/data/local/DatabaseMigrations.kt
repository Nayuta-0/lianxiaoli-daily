package com.groupbrief.app.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * 1 -> 2 的库结构升级。
 *
 * v1 的 raw_messages 只有一列 `timestamp`，v2 拆成 `occurredAt` + `collectedAt`
 * 并新增 `occurredAtKnown`/`deadlineText`/`deadlineIso`；daily_reports 增加
 * `payloadJson`。SQL 与原版 0.1.7 的 DatabaseMigrationsKt 完全一致：历史数据的
 * 时间同时写入两列，`occurredAtKnown` 一律置 0（旧数据无法判断时间是否可靠）。
 */
val MIGRATION_1_2: Migration = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("DROP INDEX IF EXISTS `index_raw_messages_timestamp`")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `raw_messages_v2` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `fingerprint` TEXT NOT NULL,
                `platform` TEXT NOT NULL,
                `groupName` TEXT NOT NULL,
                `sender` TEXT NOT NULL,
                `content` TEXT NOT NULL,
                `occurredAt` INTEGER NOT NULL,
                `collectedAt` INTEGER NOT NULL,
                `occurredAtKnown` INTEGER NOT NULL,
                `category` TEXT NOT NULL,
                `deadlineText` TEXT,
                `deadlineIso` TEXT
            )
            """.trimIndent(),
        )

        db.execSQL(
            """
            INSERT INTO `raw_messages_v2`
                (id, fingerprint, platform, groupName, sender, content,
                 occurredAt, collectedAt, occurredAtKnown, category)
            SELECT
                id, fingerprint, platform, groupName, sender, content,
                timestamp, timestamp, 0, category
            FROM `raw_messages`
            """.trimIndent(),
        )

        db.execSQL("DROP TABLE `raw_messages`")
        db.execSQL("ALTER TABLE `raw_messages_v2` RENAME TO `raw_messages`")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_raw_messages_fingerprint` ON `raw_messages` (`fingerprint`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_raw_messages_occurredAt` ON `raw_messages` (`occurredAt`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_raw_messages_collectedAt` ON `raw_messages` (`collectedAt`)")
        db.execSQL("ALTER TABLE `daily_reports` ADD COLUMN `payloadJson` TEXT")
    }
}

/** 2 -> 3：保存图片附件路径和需手动打开原应用的提示。 */
val MIGRATION_2_3: Migration = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `raw_messages` ADD COLUMN `attachmentPathsJson` TEXT")
        db.execSQL("ALTER TABLE `raw_messages` ADD COLUMN `manualOpenHint` TEXT")
    }
}
/** 3 -> 4：Bridge 来源 ID、WorkBuddy 总结和日历待办。 */
val MIGRATION_3_4: Migration = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `target_groups` ADD COLUMN `remoteGroupId` TEXT")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_target_groups_platform_remoteGroupId` ON `target_groups` (`platform`, `remoteGroupId`)")
        db.execSQL("ALTER TABLE `raw_messages` ADD COLUMN `remoteGroupId` TEXT")
        db.execSQL("ALTER TABLE `raw_messages` ADD COLUMN `sourceMessageId` TEXT")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `calendar_todos` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `dedupeKey` TEXT NOT NULL,
                `calendarDate` TEXT NOT NULL,
                `deadlineAt` TEXT,
                `deadlineKnown` INTEGER NOT NULL,
                `title` TEXT NOT NULL,
                `detail` TEXT NOT NULL,
                `groupId` TEXT,
                `groupName` TEXT NOT NULL,
                `sourceMessageIdsJson` TEXT NOT NULL,
                `origin` TEXT NOT NULL,
                `done` INTEGER NOT NULL,
                `doneAt` INTEGER,
                `createdAt` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_calendar_todos_dedupeKey` ON `calendar_todos` (`dedupeKey`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_calendar_todos_calendarDate` ON `calendar_todos` (`calendarDate`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_calendar_todos_done` ON `calendar_todos` (`done`)")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `workbuddy_summaries` (
                `id` TEXT NOT NULL,
                `summaryKey` TEXT NOT NULL,
                `reportDate` TEXT NOT NULL,
                `payloadJson` TEXT NOT NULL,
                `createdAt` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_workbuddy_summaries_summaryKey` ON `workbuddy_summaries` (`summaryKey`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_workbuddy_summaries_reportDate` ON `workbuddy_summaries` (`reportDate`)")
    }
}
