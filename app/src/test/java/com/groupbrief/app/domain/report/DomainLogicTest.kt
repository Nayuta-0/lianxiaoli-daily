package com.groupbrief.app.domain.report

import com.groupbrief.app.domain.model.MessageCategory
import com.groupbrief.app.domain.model.PlatformType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class ScreenTextParserTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    private fun ts(text: String): Long =
        LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `时间戳之后的昵称与内容成对解析`() {
        val collectedAt = ts("2026-10-10T20:00:00")
        val lines = listOf(
            "20:01",
            "小明",
            "明天上午交作业",
            "小红",
            "收到请回复我一下",
        )
        val parsed = ScreenTextParser.parse(lines, collectedAt, "软件工程2024", zone)

        assertEquals(2, parsed.size)
        assertEquals("小明", parsed[0].sender)
        assertEquals("明天上午交作业", parsed[0].content)
        assertTrue(parsed[0].occurredAtKnown)
        assertEquals(ts("2026-10-10T20:01:00"), parsed[0].occurredAt)
        assertEquals("小红", parsed[1].sender)
        assertEquals("收到请回复我一下", parsed[1].content)
    }

    @Test
    fun `昵称只出现一次时也能配对`() {
        val collectedAt = ts("2026-10-10T20:00:00")
        val lines = listOf(
            "20:01",
            "小明",
            "明天上午交作业",
            "20:02",
            "小红",
            "收到收到收到收到",
            "20:03",
            "小刚",
            "我也已经交了",
        )
        val parsed = ScreenTextParser.parse(lines, collectedAt, "软件工程2024", zone)

        assertEquals(3, parsed.size)
        assertEquals(listOf("小明", "小红", "小刚"), parsed.map { it.sender })
        assertEquals(listOf("明天上午交作业", "收到收到收到收到", "我也已经交了"), parsed.map { it.content })
    }

    @Test
    fun `昨天的时间戳回退一天`() {
        val collectedAt = ts("2026-10-10T09:00:00")
        val lines = listOf("昨天 22:15", "晚安")
        val parsed = ScreenTextParser.parse(lines, collectedAt, "测试群", zone)

        assertEquals(1, parsed.size)
        assertEquals(ts("2026-10-09T22:15:00"), parsed[0].occurredAt)
        assertTrue(parsed[0].occurredAtKnown)
    }

    @Test
    fun `没有时间戳时按采集时刻计入并标记未知`() {
        val collectedAt = ts("2026-10-10T12:00:00")
        val lines = listOf("有人吗", "在的")
        val parsed = ScreenTextParser.parse(lines, collectedAt, "测试群", zone)

        assertTrue(parsed.isNotEmpty())
        assertTrue(parsed.all { !it.occurredAtKnown })
        assertEquals(collectedAt, parsed[0].occurredAt)
    }

    @Test
    fun `UI 噪声与资料卡被过滤`() {
        val collectedAt = ts("2026-10-10T12:00:00")
        val lines = listOf(
            "搜索",
            "取消",
            "星座",
            "故乡",
            "个性签名",
            "这是一条正常的群消息内容",
        )
        val parsed = ScreenTextParser.parse(lines, collectedAt, "测试群", zone)
        assertEquals(1, parsed.size)
        assertEquals("这是一条正常的群消息内容", parsed[0].content)
    }

    @Test
    fun `头像描述可兜底推断发送者`() {
        assertEquals("张三", ScreenTextParser.inferSenderFromDescription("张三的头像"))
        assertEquals("李四", ScreenTextParser.inferSenderFromDescription("李四头像"))
        assertNull(ScreenTextParser.inferSenderFromDescription("一段很长的与头像无关的描述文本内容"))
        assertNull(ScreenTextParser.inferSenderFromDescription(""))
    }
}

class MessageClassifierTest {

    private val baseDate = LocalDate.of(2026, 10, 10)

    @Test
    fun `命中重要关键词归类为重要`() {
        assertEquals(
            MessageCategory.IMPORTANT,
            MessageClassifier.categoryOf("关于班会的通知：周五下午三点"),
        )
    }

    @Test
    fun `系统提示一律降噪`() {
        assertEquals(MessageCategory.NOISE, MessageClassifier.categoryOf("张三撤回了一条消息"))
        assertEquals(MessageCategory.NOISE, MessageClassifier.categoryOf("李四加入了群聊"))
        assertEquals(MessageCategory.NOISE, MessageClassifier.categoryOf("群公告"))
    }

    @Test
    fun `长文本但无关键词算值得一看`() {
        // 这条消息长度大于 14（阈值是 14），且不含任何关键词
        val content = "今天下午在操场看到很多人在聊天，大家看起来心情都不错，我也过去看了一会"
        assertTrue(content.length >= 20)
        assertFalse(MessageClassifier.isSystemOrProfileNoise(content))
        assertEquals(MessageCategory.NOTEWORTHY, MessageClassifier.categoryOf(content))
    }

    @Test
    fun `短闲聊降噪`() {
        assertEquals(MessageCategory.NOISE, MessageClassifier.categoryOf("哈哈哈"))
    }

    @Test
    fun `相对日期明天`() {
        val deadline = MessageClassifier.deadlineOf("明天下午交材料", baseDate)
        assertNotNull(deadline)
        assertEquals("2026-10-11", deadline!!.iso)
        assertEquals("10月11日", deadline.display)
    }

    @Test
    fun `绝对日期月日`() {
        val deadline = MessageClassifier.deadlineOf("10月20日前提交实验报告", baseDate)
        assertNotNull(deadline)
        assertEquals("2026-10-20", deadline!!.iso)
    }

    @Test
    fun `无年份日期已过则顺延到下一年`() {
        val deadline = MessageClassifier.deadlineOf("1月5日前交", baseDate)
        assertNotNull(deadline)
        assertEquals("2027-01-05", deadline!!.iso)
    }

    @Test
    fun `下周几映射到下一周`() {
        // 2026-10-10 是周六，TemporalAdjusters.next(WEDNESDAY) 即 10-14
        val deadline = MessageClassifier.deadlineOf("下周三前交", baseDate)
        assertNotNull(deadline)
        assertEquals("2026-10-14", deadline!!.iso)
    }
}

class DailyReportGeneratorTest {

    private val date = "2026-10-10"

    private fun message(
        content: String,
        sender: String = "同学A",
        group: String = "软工2024",
        occurredAt: Long = 1_760_000_000_000L,
    ) = CollectedMessage(
        platform = PlatformType.QQ,
        groupName = group,
        sender = sender,
        content = content,
        occurredAt = occurredAt,
        collectedAt = occurredAt,
        occurredAtKnown = true,
    )

    @Test
    fun `日报各分区归类正确`() {
        // 这条 40 多字、不含任何关键词，也没有日期词，应落入「值得一看」而不是待办
        val noteworthyText = "图书馆三楼靠窗的位置信号比较差，想看网课的话最好换个地方，我上次在那卡了很久"
        assertTrue("样例需要达到 20 字阈值", noteworthyText.length >= 20)
        assertEquals(MessageCategory.NOTEWORTHY, MessageClassifier.categoryOf(noteworthyText))
        assertNull(MessageClassifier.deadlineOf(noteworthyText, LocalDate.parse(date)))

        val report = DailyReportGenerator.generate(
            date,
            listOf(
                message("关于班会的通知，请务必参加"),   // 命中「通知」-> 重要
                message(noteworthyText),                 // 长且无关键词 -> 值得一看
                message("哈哈哈"),                        // 短且无关键词 -> 降噪
            ),
        )
        assertEquals(1, report.important.size)
        // 「今天/明天」这类词会被当作截止日期，因此这条样例里刻意不含日期词
        assertTrue(report.todos.isEmpty())
        assertEquals(1, report.noteworthy.size)
        assertEquals(1, report.noiseCount)
        assertEquals(3, report.totalMessages)
    }

    @Test
    fun `提到今天但没有行动要求的长消息不会产生待办`() {
        val text = "今天下午图书馆三楼靠窗的位置信号比较差，想看网课的话最好换个地方"
        val report = DailyReportGenerator.generate(date, listOf(message(text)))
        assertTrue(report.todos.isEmpty())
    }

    @Test
    fun `今天交材料会产生当天待办`() {
        val text = "今天下午请交材料到办公室"
        val report = DailyReportGenerator.generate(date, listOf(message(text)))
        assertEquals(1, report.todos.size)
        assertEquals(date, report.todos[0].deadlineIso)
    }

    @Test
    fun `待办标题剥掉日期与通知前缀`() {
        val report = DailyReportGenerator.generate(
            date,
            listOf(message("10月12日前提交实验报告，交至学习通")),
        )
        assertEquals(1, report.todos.size)
        assertEquals("提交实验报告", report.todos[0].title)
        assertEquals("10月12日", report.todos[0].deadlineText)
        assertEquals("2026-10-12", report.todos[0].deadlineIso)
        assertEquals("软工2024", report.todos[0].groupName)
    }

    @Test
    fun `同时含通知与截止的消息会同时出现在重要与待办`() {
        val report = DailyReportGenerator.generate(
            date,
            listOf(message("重要通知：10月12日前提交实验报告")),
        )
        assertEquals(1, report.important.size)
        assertEquals(1, report.todos.size)
        // 通知前缀要被剥掉，只留动作与对象
        assertEquals("提交实验报告", report.todos[0].title)
    }

    @Test
    fun `指纹去重`() {
        val duplicated = message("重复内容哈哈哈")
        val report = DailyReportGenerator.generate(date, listOf(duplicated, duplicated.copy()))
        assertEquals(1, report.totalMessages)
    }

    @Test
    fun `过期的截止日期会被顺延到下一年而不是被丢弃`() {
        // 2026-10-10 看「9月1日」，按规则理解为 2027-09-01，因此仍算未到期
        val report = DailyReportGenerator.generate(date, listOf(message("9月1日前提交材料")))
        assertEquals(1, report.todos.size)
        assertEquals("2027-09-01", report.todos[0].deadlineIso)
    }

    @Test
    fun `未来一周内到期的待办保留`() {
        val report = DailyReportGenerator.generate(date, listOf(message("10月12日前提交实验报告")))
        assertEquals(1, report.todos.size)
        assertEquals("2026-10-12", report.todos[0].deadlineIso)
    }

    @Test
    fun `问答配对识别`() {
        val question = message("有人知道实验报告交到哪里吗？", sender = "同学A", occurredAt = 1_760_000_000_000L)
        val answer = message("交到学习通作业区就行", sender = "同学B", occurredAt = 1_760_000_060_000L)
        val report = DailyReportGenerator.generate(date, listOf(question, answer))

        assertEquals(1, report.qas.size)
        assertEquals("同学B", report.qas[0].answerSender)
        assertTrue(report.qas[0].answer!!.contains("学习通"))
    }

    @Test
    fun `超出时间窗的问题没有答案`() {
        val question = message("这个问题有人回答吗？", sender = "同学A", occurredAt = 1_760_000_000_000L)
        val answer = message("有的", sender = "同学B", occurredAt = 1_760_000_000_000L + 2 * 60 * 60 * 1000L)
        val report = DailyReportGenerator.generate(date, listOf(question, answer))

        assertEquals(1, report.qas.size)
        assertNull(report.qas[0].answer)
    }

    @Test
    fun `缺失时间的条数被统计`() {
        val unknown = message("没有时间戳的内容").copy(occurredAtKnown = false)
        val report = DailyReportGenerator.generate(date, listOf(unknown))
        assertEquals(1, report.uncertainTimeCount)
    }
}

class DailyReportFormatterTest {

    private fun sampleReport(): DailyReport = DailyReportGenerator.generate(
        "2026-10-10",
        listOf(
            CollectedMessage(
                platform = PlatformType.QQ,
                groupName = "软工2024",
                sender = "班长",
                content = "关于班会的通知，请务必参加",
                occurredAt = 1_760_000_000_000L,
                collectedAt = 1_760_000_000_000L,
                occurredAtKnown = true,
            ),
            CollectedMessage(
                platform = PlatformType.QQ,
                groupName = "软工2024",
                sender = "学习委员",
                content = "10月12日前提交实验报告",
                occurredAt = 1_760_000_060_000L,
                collectedAt = 1_760_000_060_000L,
                occurredAtKnown = true,
            ),
            CollectedMessage(
                platform = PlatformType.QQ,
                groupName = "软工2024",
                sender = "同学A",
                content = "明天在哪里上课？",
                occurredAt = 1_760_000_120_000L,
                collectedAt = 1_760_000_120_000L,
                occurredAtKnown = true,
            ),
            CollectedMessage(
                platform = PlatformType.QQ,
                groupName = "软工2024",
                sender = "同学B",
                content = "在教三 201",
                occurredAt = 1_760_000_180_000L,
                collectedAt = 1_760_000_180_000L,
                occurredAtKnown = true,
            ),
            CollectedMessage(
                platform = PlatformType.QQ,
                groupName = "软工2024",
                sender = "同学C",
                content = "图书馆新开了一家咖啡店，环境不错，适合自习",
                occurredAt = 1_760_000_240_000L,
                collectedAt = 1_760_000_240_000L,
                occurredAtKnown = true,
            ),
        ),
    )

    @Test
    fun `模板包含原版四类信息板块`() {
        val text = DailyReportFormatter.format(sampleReport())

        assertTrue(text.contains("【重要通知】"))
        assertTrue(text.contains("【今日待办】"))
        assertTrue(text.contains("【群内问答】"))
        assertTrue(text.contains("【值得一看】"))
        assertFalse(text.contains("null"))
    }

    @Test
    fun `四类信息的内容都不会丢失`() {
        val text = DailyReportFormatter.format(sampleReport())
        assertTrue(text.contains("关于班会的通知"))
        assertTrue(text.contains("提交实验报告"))
        assertTrue(text.contains("明天在哪里上课？"))
        assertTrue(text.contains("在教三 201"))
        assertTrue(text.contains("同学B"))
        assertTrue(text.contains("图书馆新开了一家咖啡店"))
    }

    @Test
    fun `空日报为每个板块给出明确提示`() {
        val empty = DailyReportGenerator.generate("2026-10-10", emptyList())
        val text = DailyReportFormatter.format(empty)
        assertTrue(text.contains("【重要通知】0 条"))
        assertTrue(text.contains("【今日待办】0 项"))
        assertTrue(text.contains("【群内问答】0 条"))
        assertTrue(text.contains("【值得一看】0 条"))
        assertTrue(text.contains(ReportTexts.noImportanceHint()))
        assertTrue(text.contains(ReportTexts.noTodoHint()))
    }
}

class NotificationMergeTest {

    private fun message(
        content: String,
        sender: String = "班长",
        group: String = "软工2024",
        occurredAt: Long = 1_760_000_000_000L,
    ) = CollectedMessage(
        platform = PlatformType.QQ,
        groupName = group,
        sender = sender,
        content = content,
        occurredAt = occurredAt,
        collectedAt = occurredAt,
        occurredAtKnown = true,
    )

    @Test
    fun `跨屏片段合并成一条通知`() {
        val report = DailyReportGenerator.generate(
            "2026-10-10",
            listOf(
                message("关于班会的通知，请务必参加", occurredAt = 1_760_000_000_000L),
                message("关于班会的通知，请务必参加，地点在教三 201", occurredAt = 1_760_000_030_000L),
            ),
        )
        assertEquals(1, report.notifications.size)
        assertEquals(2, report.notifications[0].mergedCount)
        // 保留信息更全的那条
        assertTrue(report.notifications[0].content.contains("教三 201"))
    }

    @Test
    fun `多群转发的同一条通知合并`() {
        val report = DailyReportGenerator.generate(
            "2026-10-10",
            listOf(
                message("关于班会的通知，请务必参加", group = "软工2024"),
                message("关于班会的通知，请务必参加", group = "软工2025", occurredAt = 1_760_000_100_000L),
            ),
        )
        assertEquals(1, report.notifications.size)
        assertEquals(2, report.notifications[0].mergedCount)
    }

    @Test
    fun `内容不相近的通知不会被合并`() {
        val report = DailyReportGenerator.generate(
            "2026-10-10",
            listOf(
                message("关于班会的通知，请务必参加"),
                message("考试安排已经出来了，记得查看", occurredAt = 1_760_000_030_000L),
            ),
        )
        assertEquals(2, report.notifications.size)
    }

    @Test
    fun `时间相隔太远不会被合并`() {
        val report = DailyReportGenerator.generate(
            "2026-10-10",
            listOf(
                message("关于班会的通知，请务必参加"),
                message("关于班会的通知，请务必参加", occurredAt = 1_760_000_000_000L + 3 * 60 * 60 * 1000L),
            ),
        )
        assertEquals(2, report.notifications.size)
    }
}





