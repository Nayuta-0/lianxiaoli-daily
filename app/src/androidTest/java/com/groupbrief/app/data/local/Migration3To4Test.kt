package com.groupbrief.app.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class Migration3To4Test {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    @Test
    fun migrate3To4_keepsExistingGroupsAndMessages() {
        helper.createDatabase(TEST_DB, 3).apply {
            execSQL("INSERT INTO target_groups(platform,displayName,aliases,enabled,sortOrder) VALUES('QQ','旧群','',1,0)")
            execSQL("INSERT INTO raw_messages(fingerprint,platform,groupName,sender,content,occurredAt,collectedAt,occurredAtKnown,category) VALUES('fp','QQ','旧群','甲','旧消息',1000,1000,1,'NOTEWORTHY')")
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 4, true, MIGRATION_3_4)
        assertEquals(1, db.query("SELECT COUNT(*) FROM target_groups").use { it.moveToFirst(); it.getInt(0) })
        assertEquals(1, db.query("SELECT COUNT(*) FROM raw_messages").use { it.moveToFirst(); it.getInt(0) })
    }

    companion object {
        private const val TEST_DB = "migration-3-4-test"
    }
}
