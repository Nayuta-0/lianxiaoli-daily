package com.groupbrief.app.domain.report

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs

/**
 * 把一屏无障碍节点还原成「发送者 + 内容 + 时间 + 图片/外链提示」。
 *
 * 文本配对仍采用短昵称 + 下一行内容的启发式；图片节点按节点顺序和纵坐标
 * 关联到其上方最近的消息。小程序/文章卡片通过常见无障碍文案识别。
 */
object ScreenTextParser {

    const val UNKNOWN_SENDER = "群成员"
    const val MANUAL_OPEN_HINT = "该消息是小程序或文章卡片，完整内容需要点开原应用查看"
    const val IMAGE_CAPTURE_HINT = "检测到图片，但当前系统或界面无法自动保存，请点开原应用查看"

    private const val NICKNAME_MAX_LENGTH = 12
    private const val MIN_CONTENT_LENGTH = 2
    private const val MAX_CONTENT_LENGTH = 300
    private const val PROFILE_CARD_HITS = 2
    private const val MAX_IMAGE_ATTACH_GAP_PX = 520

    /** 纯 UI 文案，不可能是消息。 */
    private val noiseTexts = setOf(
        "微信", "WeChat", "QQ", "学习通", "搜索", "取消", "返回", "发送",
        "按住 说话", "表情", "更多", "相册", "拍摄", "语音通话", "视频通话",
        "消息", "通讯录", "发现", "朋友圈", "收藏", "小程序",
        "置顶聊天", "免打扰", "群聊", "查看全部",
        "添加到通讯录", "个人资料", "资料卡", "个性签名", "星座", "血型", "故乡",
        "职业", "公司", "学校", "QQ号", "微信号", "账号等级", "等级",
        "亲密关系", "亲密值", "特别关心", "星标好友", "备注名", "专属头衔",
        "资料完整度", "个性装扮", "超级会员", "会员", "聊天等级", "空间动态",
        "说说", "相册封面", "所在地", "性别", "年龄", "生日", "名片墙", "主页",
        "加好友", "发消息", "举报",
    )

    private val profileCardKeywords = listOf(
        "星座", "故乡", "个性签名", "QQ号", "微信号", "账号等级", "专属头衔",
        "亲密关系", "资料完整度", "个性装扮", "血型", "聊天等级", "所在地区",
    )

    private val manualOpenKeywords = listOf(
        "小程序", "公众号", "文章", "阅读原文", "查看详情", "网页", "链接",
        "视频号", "打开小程序", "网页链接", "分享文章", "详情",
    )

    private val hintOnlyTexts = setOf(
        "小程序", "公众号", "阅读原文", "查看详情", "网页", "链接",
        "视频号", "打开小程序", "网页链接", "详情",
    )

    private val yearMonthDayPattern = Regex(
        """^(\d{4})[年./-](\d{1,2})[月./-](\d{1,2})日?(?:\s*(\d{1,2}):(\d{2}))?$""",
    )
    private val monthDayPattern = Regex(
        """^(\d{1,2})月(\d{1,2})日(?:\s*(\d{1,2}):(\d{2}))?$""",
    )
    private val slashMonthDayPattern = Regex(
        """^(\d{1,2})[/-](\d{1,2})(?:\s*(\d{1,2}):(\d{2}))?$""",
    )
    private val yesterdayPattern = Regex("""^昨天(?:\s*(\d{1,2}):(\d{2}))?$""")
    private val dayBeforeYesterdayPattern = Regex("""^前天(?:\s*(\d{1,2}):(\d{2}))?$""")
    private val todayPattern = Regex("""^今天(?:\s*(\d{1,2}):(\d{2}))?$""")
    private val weekdayPattern = Regex(
        """^(?:星期|周|礼拜)([一二三四五六日天])(?:\s*(\d{1,2}):(\d{2}))?$""",
    )
    private val clockPattern = Regex("""^(\d{1,2}):(\d{2})$""")
    private val avatarDescriptionPattern = Regex("""^(.{1,20}?)(?:的)?(头像|头像图片|avatar)$""")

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

    private val roleLabels = setOf(
        "群主", "管理员", "群成员", "辅导员", "老师", "班主任", "班长", "学习委员", "课代表",
    )

    private val senderMetadataPattern = Regex(
        """^(群主|管理员|群成员|辅导员|老师|班主任|班长|学习委员|课代表)(?:[-—·:：\s]+[\p{L}\p{N}_-]{1,20})?$""",
    )

    private data class Candidate(
        val content: String,
        val occurredAt: Long,
        val occurredAtKnown: Boolean,
        val bounds: NodeBounds?,
        val senderHint: String? = null,
        var manualOpenHint: String? = null,
    )

    fun parse(
        lines: List<String>,
        collectedAt: Long,
        groupName: String,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<ParsedScreenMessage> = parseNodes(
        nodes = lines.map { ScreenNode(text = it) },
        collectedAt = collectedAt,
        groupName = groupName,
        zone = zone,
    )

    fun parseNodes(
        nodes: List<ScreenNode>,
        collectedAt: Long,
        groupName: String,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<ParsedScreenMessage> {
        val base = Instant.ofEpochMilli(collectedAt).atZone(zone).toLocalDateTime()
        val group = groupName.trim()

        var lastKnownTime: LocalDateTime? = null
        var pendingSender: String? = null
        val candidates = ArrayList<Candidate>()

        for (node in nodes) {
            if (node.isImage) continue
            val line = node.text.trim().ifBlank { node.contentDescription?.trim().orEmpty() }
            if (line.isEmpty()) continue

            val resolved = resolveTime(line, base)
            if (resolved != null) {
                lastKnownTime = resolved
                pendingSender = null
                continue
            }
            if (line == group) continue
            if (isGroupHeaderLine(line, group)) continue
            if (isRoleOnlyLine(line)) continue
            if (isSenderMetadataLine(line)) {
                pendingSender = line
                continue
            }
            if (looksLikeProfileCard(line)) continue

            val hint = manualOpenHintFor(line, node.contentDescription)
            if (hint != null && hintOnlyTexts.any { line.equals(it, ignoreCase = true) }) {
                candidates.lastOrNull()?.manualOpenHint = hint
                continue
            }
            if (noiseTexts.contains(line)) continue
            if (line.length < MIN_CONTENT_LENGTH) continue

            val known = lastKnownTime != null
            candidates += Candidate(
                content = line.take(MAX_CONTENT_LENGTH),
                occurredAt = lastKnownTime?.atZone(zone)?.toInstant()?.toEpochMilli() ?: collectedAt,
                occurredAtKnown = known,
                bounds = node.bounds,
                senderHint = pendingSender,
                manualOpenHint = hint,
            )
        }

        fun isNicknameAt(index: Int): Boolean {
            val current = candidates.getOrNull(index) ?: return false
            if (current.senderHint != null) return false
            if (current.content.length > NICKNAME_MAX_LENGTH) return false
            val next = candidates.getOrNull(index + 1) ?: return false
            return next.content.length > current.content.length
        }

        var result: MutableList<ParsedScreenMessage> = ArrayList(candidates.size)
        var index = 0
        while (index < candidates.size) {
            val current = candidates[index]
            val next = candidates.getOrNull(index + 1)
            if (current.senderHint != null) {
                result += ParsedScreenMessage(
                    sender = current.senderHint,
                    content = current.content,
                    occurredAt = current.occurredAt,
                    occurredAtKnown = current.occurredAtKnown,
                    manualOpenHint = current.manualOpenHint,
                    anchorBounds = current.bounds,
                )
                index += 1
            } else if (next != null && isNicknameAt(index)) {
                result += ParsedScreenMessage(
                    sender = current.content,
                    content = next.content,
                    occurredAt = next.occurredAt,
                    occurredAtKnown = next.occurredAtKnown,
                    manualOpenHint = next.manualOpenHint ?: current.manualOpenHint,
                    anchorBounds = next.bounds,
                )
                index += 2
            } else {
                result += ParsedScreenMessage(
                    sender = UNKNOWN_SENDER,
                    content = current.content,
                    occurredAt = current.occurredAt,
                    occurredAtKnown = current.occurredAtKnown,
                    manualOpenHint = current.manualOpenHint,
                    anchorBounds = current.bounds,
                )
                index += 1
            }
        }

        val imageNodes = nodes.filter { it.isImage && it.bounds != null }
        if (imageNodes.isNotEmpty()) {
            val mutable = result.toMutableList()
            val imageOnlyMessages = ArrayList<ParsedScreenMessage>()
            for (image in imageNodes) {
                val bounds = image.bounds ?: continue
                val target = nearestMessageIndex(mutable, bounds)
                val anchor = mutable.getOrNull(target)?.anchorBounds
                val gap = if (anchor != null) bounds.top - anchor.bottom else Int.MAX_VALUE
                if (target >= 0 && gap <= MAX_IMAGE_ATTACH_GAP_PX) {
                    mutable[target] = mutable[target].copy(
                        imageBounds = mutable[target].imageBounds + bounds,
                    )
                } else {
                    imageOnlyMessages += ParsedScreenMessage(
                        sender = UNKNOWN_SENDER,
                        content = "图片",
                        occurredAt = collectedAt,
                        occurredAtKnown = false,
                        imageBounds = listOf(bounds),
                        anchorBounds = bounds,
                    )
                }
            }
            result = (mutable + imageOnlyMessages)
                .sortedBy { it.anchorBounds?.top ?: Int.MAX_VALUE }
                .toMutableList()
        }
        return result
    }

    private fun nearestMessageIndex(messages: List<ParsedScreenMessage>, image: NodeBounds): Int {
        if (messages.isEmpty()) return -1
        val candidatesAbove = messages.indices.filter { index ->
            val anchor = messages[index].anchorBounds ?: return@filter false
            anchor.top <= image.top + 80
        }
        if (candidatesAbove.isNotEmpty()) {
            return candidatesAbove.maxByOrNull { messages[it].anchorBounds?.top ?: Int.MIN_VALUE } ?: -1
        }
        return messages.indices.minByOrNull { index ->
            val anchor = messages[index].anchorBounds ?: return@minByOrNull Int.MAX_VALUE
            abs(anchor.top - image.top)
        } ?: -1
    }

    private fun isGroupHeaderLine(line: String, group: String): Boolean {
        if (group.isBlank() || !line.startsWith(group)) return false
        val suffix = line.removePrefix(group).trim()
        return suffix.isEmpty() ||
            suffix.startsWith("·") ||
            suffix.startsWith("群主") ||
            suffix.startsWith("群成员") ||
            suffix.startsWith("管理员")
    }

    private fun isRoleOnlyLine(line: String): Boolean =
        roleLabels.any { line == it || line == "$it：" || line == "$it:" }

    private fun isSenderMetadataLine(line: String): Boolean =
        senderMetadataPattern.matches(line.trim())

    private fun manualOpenHintFor(text: String, description: String?): String? {
        val haystack = listOf(text, description.orEmpty()).joinToString(" ")
        return if (manualOpenKeywords.any { haystack.contains(it, ignoreCase = true) }) {
            MANUAL_OPEN_HINT
        } else {
            null
        }
    }

    /** 一行里命中两个以上资料卡字段，就认为是资料卡而非聊天内容。 */
    private fun looksLikeProfileCard(line: String): Boolean =
        profileCardKeywords.count { line.contains(it) } >= PROFILE_CARD_HITS

    /** 从头像的 contentDescription 里兜底推断发送者。 */
    fun inferSenderFromDescription(description: String?): String? {
        val text = description?.trim().orEmpty()
        if (text.isBlank()) return null
        val name = avatarDescriptionPattern.find(text)?.groupValues?.getOrNull(1)?.trim() ?: return null
        return name.takeIf { it.isNotBlank() && it.length <= NICKNAME_MAX_LENGTH }
    }

    private fun resolveTime(line: String, base: LocalDateTime): LocalDateTime? {
        yearMonthDayPattern.find(line)?.let { match ->
            val (year, month, day, hour, minute) = match.destructured
            return runCatching {
                LocalDate.of(year.toInt(), month.toInt(), day.toInt())
                    .atTime(hour.ifBlank { "0" }.toInt(), minute.ifBlank { "0" }.toInt())
            }.getOrNull()
        }
        monthDayPattern.find(line)?.let { match ->
            val (month, day, hour, minute) = match.destructured
            return resolveMonthDay(base, month.toInt(), day.toInt(), hour, minute)
        }
        slashMonthDayPattern.find(line)?.let { match ->
            val (month, day, hour, minute) = match.destructured
            return resolveMonthDay(base, month.toInt(), day.toInt(), hour, minute)
        }
        yesterdayPattern.find(line)?.let { match ->
            val (hour, minute) = match.destructured
            return base.minusDays(1).toLocalDate()
                .atTime(hour.ifBlank { "0" }.toInt(), minute.ifBlank { "0" }.toInt())
        }
        dayBeforeYesterdayPattern.find(line)?.let { match ->
            val (hour, minute) = match.destructured
            return base.minusDays(2).toLocalDate()
                .atTime(hour.ifBlank { "0" }.toInt(), minute.ifBlank { "0" }.toInt())
        }
        todayPattern.find(line)?.let { match ->
            val (hour, minute) = match.destructured
            return base.toLocalDate()
                .atTime(hour.ifBlank { "0" }.toInt(), minute.ifBlank { "0" }.toInt())
        }
        weekdayPattern.find(line)?.let { match ->
            val (label, hour, minute) = match.destructured
            val day = weekdayMap[label] ?: return null
            var candidate = base.toLocalDate()
                .with(TemporalAdjusters.previousOrSame(day))
                .atTime(hour.ifBlank { "0" }.toInt(), minute.ifBlank { "0" }.toInt())
            if (candidate.isAfter(base.plusMinutes(1))) candidate = candidate.minusWeeks(1)
            return candidate
        }
        clockPattern.find(line)?.let { match ->
            val (hour, minute) = match.destructured
            return runCatching {
                val candidate = base.toLocalDate().atTime(hour.toInt(), minute.toInt())
                if (candidate.isAfter(base.plusMinutes(1))) candidate.minusDays(1) else candidate
            }.getOrNull()
        }
        return null
    }

    private fun resolveMonthDay(
        base: LocalDateTime,
        month: Int,
        day: Int,
        hour: String,
        minute: String,
    ): LocalDateTime? = runCatching {
        var date = LocalDate.of(base.year, month, day)
        if (date.isAfter(base.toLocalDate())) date = date.minusYears(1)
        date.atTime(hour.ifBlank { "0" }.toInt(), minute.ifBlank { "0" }.toInt())
    }.getOrNull()
}

data class NodeBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val area: Int get() = width * height
}

data class ScreenNode(
    val text: String = "",
    val contentDescription: String? = null,
    val bounds: NodeBounds? = null,
    val isImage: Boolean = false,
    val isClickable: Boolean = false,
    val isEditable: Boolean = false,
)

/** 解析结果：一屏里识别出的一条消息。 */
data class ParsedScreenMessage(
    val sender: String,
    val content: String,
    val occurredAt: Long,
    val occurredAtKnown: Boolean,
    val imageBounds: List<NodeBounds> = emptyList(),
    val manualOpenHint: String? = null,
    val anchorBounds: NodeBounds? = null,
)

