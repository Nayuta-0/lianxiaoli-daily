package com.groupbrief.app.domain.report

import com.groupbrief.app.domain.model.MessageCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class CollectionCoverageRegressionTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    @Test
    fun `long notice is truncated but retained`() {
        val longNotice = "关于本学期课程安排调整的通知：" + "请同学们及时查看并按要求提交材料。".repeat(30)
        val parsed = ScreenTextParser.parse(
            lines = listOf(longNotice),
            collectedAt = 1_760_000_000_000L,
            groupName = "测试群",
            zone = zone,
        )

        assertEquals(1, parsed.size)
        assertEquals(300, parsed[0].content.length)
        assertTrue(parsed[0].content.startsWith("关于本学期课程安排调整的通知"))
    }

    @Test
    fun `short campus notice still becomes important`() {
        assertEquals(
            MessageCategory.IMPORTANT,
            MessageClassifier.categoryOf("补考时间有变动"),
        )
    }
}
