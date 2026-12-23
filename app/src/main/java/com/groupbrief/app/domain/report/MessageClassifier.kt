package com.groupbrief.app.domain.report

import com.groupbrief.app.domain.model.MessageCategory
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * 消息分类与截止时间识别。
 *
 * 全部为关键词与正则规则，不依赖网络；判定顺序是
 * 「系统/资料卡噪声 -> 重要或待办关键词 -> 长度阈值」。
 */
object MessageClassifier {

    private const val NOTEWORTHY_MIN_LENGTH = 14

    private val importantKeywords = listOf(
        "通知", "重要", "截止", "申请", "报名", "开会", "班会", "考试",
        "点名", "材料", "补交", "提交", "辅导员", "课代表", "作业", "务必", "前交",
        "补考", "选课", "调课", "停课", "讲座", "培训", "竞赛", "比赛", "缴费", "签到",
        "打卡", "问卷", "表格", "文件", "链接", "地点", "集合", "组队", "实验", "论文",
        "答辩", "实习", "课程",
    )

    private val todoKeywords = listOf(
        "截止", "前交", "提交", "报名", "申请", "开会", "班会", "考试", "补交", "作业",
        "缴费", "签到", "打卡", "问卷", "提交材料",
    )

    private val absoluteDatePatterns = listOf(
        Regex("""(\d{4})年(\d{1,2})月(\d{1,2})日"""),
        Regex("""(\d{4})[-/](\d{1,2})[-/](\d{1,2})"""),
        Regex("""(\d{1,2})月(\d{1,2})日"""),
        Regex("""(\d{1,2})/(\d{1,2})"""),
    )

    private val dateRangePatterns = listOf(
        Regex("""(?:\d{4}年)?\d{1,2}月\d{1,2}日\s*(?:至|到|—|-|~|～)\s*(?:\d{4}年)?\d{1,2}月\d{1,2}日"""),
        Regex("""(?:\d{4}[-/])?\d{1,2}[-/]\d{1,2}\s*(?:至|到|—|-|~|～)\s*(?:\d{4}[-/])?\d{1,2}[-/]\d{1,2}"""),
    )

    private val strongDeadlineCues = listOf(
        "截止", "截至", "deadline", "前交", "之前", "前完成",
    )

    private val actionDeadlineCues = listOf(
        "提交", "报名", "申请", "开会", "班会", "考试", "补交", "作业", "缴费",
        "交纳", "缴纳", "签到", "打卡", "问卷", "填写", "上报", "办理", "交至", "交材料", "完成", "参加",
    )

    private val weekdayMap = mapOf(
        "一" to DayOfWeek.MONDAY,
        "二" to DayOfWeek.TUESDAY,
        "三" to DayOfWeek.WEDNESDAY,
        "四" to DayOfWeek.THURSDAY,
        "五" to DayOfWeek.FRIDAY,
        "六" to DayOfWeek.SATURDAY,
        "日" to DayOfWeek.SUNDAY,
        "天" to DayOfWeek.SUNDAY,
    )

    private val systemNoiseMarkers = listOf(
        "禁言", "撤回", "加入了群聊", "退出了群聊", "入群申请", "群公告", "修改群名称",
        "群二维码", "成为管理员", "转让群", "群已解散", "被移出群聊", "拍了拍", "戳一戳",
        "对方正在输入", "以上是你错过的", "以下是新消息", "好友验证", "已添加到通讯录",
        "开启了入群确认", "设为特别关注", "已经群聊", "开始直播", "结束直播",
        "撤回了一条消息", "群待办", "表情雨", "斗图",
    )

    private val profileCardMarkers = listOf(
        "资料卡", "个人资料", "个性签名", "星座", "QQ号", "微信号", "账号等级",
        "专属头衔", "亲密关系", "特别关心", "星标好友", "备注名", "资料完整度",
        "个性装扮", "超级会员", "SVIP", "会员等级", "魅力值", "名片墙", "头衔墙",
        "空间动态", "故乡", "血型", "聊天等级", "亲密值",
    )

    data class Deadline(val display: String, val iso: String)

    fun classify(message: CollectedMessage, baseDate: LocalDate): CollectedMessage {
        val deadline = deadlineOf(message.content, baseDate)
        val rawCategory = categoryOf(message.content)
        val category = if (
            rawCategory == MessageCategory.NOISE &&
            (message.attachmentPaths.isNotEmpty() || message.manualOpenHint != null)
        ) {
            MessageCategory.NOTEWORTHY
        } else {
            rawCategory
        }
        return message.copy(
            category = category,
            deadlineText = deadline?.display,
            deadlineIso = deadline?.iso,
        )
    }

    fun categoryOf(content: String): MessageCategory {
        val trimmed = content.trim()
        if (isSystemOrProfileNoise(trimmed)) return MessageCategory.NOISE
        val important = importantKeywords.any { trimmed.contains(it) }
        val todo = todoKeywords.any { trimmed.contains(it) }
        if (important || todo) return MessageCategory.IMPORTANT
        return if (trimmed.length >= NOTEWORTHY_MIN_LENGTH) MessageCategory.NOTEWORTHY else MessageCategory.NOISE
    }

    fun isSystemOrProfileNoise(content: String): Boolean {
        val trimmed = content.trim()
        if (trimmed.isBlank()) return true
        if (systemNoiseMarkers.any { trimmed.contains(it) }) return true
        return profileCardMarkers.any { trimmed.contains(it) }
    }

    fun deadlineOf(content: String, baseDate: LocalDate): Deadline? {
        val normalized = stripNonDeadlineRanges(content)
        return absoluteDeadline(normalized, baseDate) ?: relativeDeadline(normalized, baseDate)
    }

    private fun stripNonDeadlineRanges(content: String): String =
        dateRangePatterns.fold(content) { current, pattern ->
            pattern.replace(current, " ")
        }

    private fun absoluteDeadline(content: String, baseDate: LocalDate): Deadline? {
        val candidates = ArrayList<Pair<Int, LocalDate>>()
        for (pattern in absoluteDatePatterns) {
            for (match in pattern.findAll(content)) {
                val groups = match.groupValues.drop(1)
                val date = runCatching {
                    when (groups.size) {
                        2 -> {
                            val candidate = LocalDate.of(baseDate.year, groups[0].toInt(), groups[1].toInt())
                            if (candidate.isBefore(baseDate)) candidate.plusYears(1) else candidate
                        }
                        3 -> LocalDate.of(groups[0].toInt(), groups[1].toInt(), groups[2].toInt())
                        else -> null
                    }
                }.getOrNull()
                if (date != null) candidates += match.range.first to date
            }
        }
        val best = candidates
            .map { (position, date) -> date to cueScore(content, position) }
            .filter { it.second > 0 }
            .maxByOrNull { it.second }
        return best?.first?.toDeadline()
    }

    private fun relativeDeadline(content: String, baseDate: LocalDate): Deadline? {
        firstCuedMatch(content, Regex("""今天|今日"""))?.let { return baseDate.toDeadline() }
        firstCuedMatch(content, Regex("""明天|明日"""))?.let { return baseDate.plusDays(1).toDeadline() }
        firstCuedMatch(content, Regex("""后天"""))?.let { return baseDate.plusDays(2).toDeadline() }

        firstCuedMatch(content, Regex("""下(?:周|星期|礼拜)([一二三四五六日天])"""))
            ?.groupValues?.getOrNull(1)?.let(weekdayMap::get)
            ?.let { return nextWeekday(baseDate, it).toDeadline() }

        firstCuedMatch(content, Regex("""(?:本|这)(?:周|星期|礼拜)([一二三四五六日天])"""))
            ?.groupValues?.getOrNull(1)?.let(weekdayMap::get)
            ?.let { return baseDate.with(TemporalAdjusters.nextOrSame(it)).toDeadline() }

        firstCuedMatch(content, Regex("""(?:周|星期|礼拜)([一二三四五六日天])"""))
            ?.groupValues?.getOrNull(1)?.let(weekdayMap::get)
            ?.let { return baseDate.with(TemporalAdjusters.nextOrSame(it)).toDeadline() }

        return null
    }

    private fun firstCuedMatch(content: String, pattern: Regex): MatchResult? =
        pattern.findAll(content).firstOrNull { cueScore(content, it.range.first) > 0 }

    private fun cueScore(content: String, position: Int): Int {
        val start = (position - 30).coerceAtLeast(0)
        val end = (position + 45).coerceAtMost(content.length)
        val context = content.substring(start, end)
        return when {
            strongDeadlineCues.any { context.contains(it, ignoreCase = true) } -> 2
            actionDeadlineCues.any { context.contains(it, ignoreCase = true) } -> 1
            else -> 0
        }
    }

    private fun nextWeekday(baseDate: LocalDate, dayOfWeek: DayOfWeek): LocalDate {
        var next = baseDate.with(TemporalAdjusters.next(dayOfWeek))
        if (baseDate.dayOfWeek <= dayOfWeek) next = next.plusWeeks(1)
        return next
    }

    private fun LocalDate.toDeadline() = Deadline(
        display = "${monthValue}月${dayOfMonth}日",
        iso = toString(),
    )
}



