package com.groupbrief.app.domain.report

import com.groupbrief.app.domain.model.MessageCategory
import java.time.LocalDate

/**
 * 由当日原始消息生成原版四类日报：重要通知、今日待办、群内问答、值得一看。
 *
 * [notifications] 仍保留为重要通知与值得一看的合并视图，供旧数据和摘要兼容使用；
 * 展示层直接使用原始四类字段，避免问答或值得一看的信息被吞掉。
 */
object DailyReportGenerator {

    private const val MAX_QA_PAIRS = 8
    private const val ANSWER_LOOKAHEAD = 8
    private const val ANSWER_WINDOW_MILLIS = 30 * 60 * 1000L
    private const val MAX_QUESTION_LENGTH = 80
    private const val MAX_ANSWER_LENGTH = 120
    private const val MAX_TODO_TITLE_LENGTH = 30
    private const val MAX_NOTIFICATION_LENGTH = 120

    /** 同群同人在这个时间窗内的通知才考虑合并。 */
    private const val MERGE_WINDOW_MILLIS = 10 * 60 * 1000L

    /** 跨群重复通知的合并时间窗，稍宽一些。 */
    private const val CROSS_GROUP_WINDOW_MILLIS = 2 * 60 * 60 * 1000L

    /** 允许合并的最短片段长度，太短容易误合。 */
    private const val MIN_MERGE_LENGTH = 6
    private const val MIN_CROSS_GROUP_MERGE_LENGTH = 12

    private val cjkPattern = Regex("""[\u4e00-\u9fa5]""")
    private val senderMetadataPattern = Regex(
        """^(群主|管理员|群成员|辅导员|老师|班主任|班长|学习委员|课代表)(?:[-—·:：\s]+[\p{L}\p{N}_-]{1,20})?$""",
    )

    /** 通知类前缀，抽待办标题时要去掉。 */
    private val prefixPatterns = listOf(
        Regex("""^(重要)?(通知|公告|提醒|注意|紧急)[：:，,。.!\s]*"""),
        Regex("""^(全体|各位|大家)?(同学|家长|成员)(们)?[：:，,。.!\s]*"""),
    )

    private val todoNoisePatterns = listOf(
        Regex("""(今天|明天|后天|明日|今日)(前|之前)?"""),
        Regex("""下?(?:周|星期|礼拜)[一二三四五六日天](前|之前)?"""),
        Regex("""\d{1,2}/\d{1,2}(前|之前)?"""),
        Regex("""\d{1,2}月\d{1,2}日(前|之前)?"""),
        Regex("""(请|务必)?于?\s*\d{1,4}(月|[-/年.])\d{1,2}(日|号)?(前|之前|截止)?"""),
        Regex("""截至?|deadline|DEADLINE|dead line"""),
        Regex("""交至学习通|交学习通|学习通"""),
    )

    private val titleTrimChars = charArrayOf(
        ' ', '，', ',', '。', '.', '：', ':', '、', '；', ';', '-', '\u2014',
    )

    fun generate(date: String, messages: List<CollectedMessage>): DailyReport {
        val baseDate = LocalDate.parse(date)
        val uniqueMessages = messages
            .distinctBy { it.fingerprint }
            .map { MessageClassifier.classify(it, baseDate) }

        // 待办：只要不是系统噪声、且能抽出截止日期就算，不再受分类结果限制
        val todos = uniqueMessages
            .filter { !MessageClassifier.isSystemOrProfileNoise(it.content) }
            .mapNotNull { message ->
                val deadlineText = message.deadlineText ?: return@mapNotNull null
                val title = extractTodoTitle(message.content) ?: return@mapNotNull null
                ReportTodo(
                    groupId = message.remoteGroupId,
                    sourceMessageIds = listOfNotNull(message.sourceMessageId?.takeIf { it.isNotBlank() }),
                    title = title,
                    deadlineText = deadlineText,
                    deadlineIso = message.deadlineIso,
                    groupName = message.groupName.trim(),
                )
            }
            .filter { it.deadlineIso == null || it.deadlineIso >= date }
            .distinctBy { it.title + it.deadlineText }

        val important = uniqueMessages
            .filter { it.category == MessageCategory.IMPORTANT && isUsableReportContent(it.content) }
            .map(::toReportMessage)

        val noteworthy = uniqueMessages
            .filter { it.category == MessageCategory.NOTEWORTHY && isUsableReportContent(it.content) }
            .map(::toReportMessage)

        // 通知板块 = 重要通知 + 值得一看，一起做相近合并
        val notifications = mergeSimilar(important + noteworthy)

        return DailyReport(
            date = date,
            totalMessages = uniqueMessages.size,
            noiseCount = uniqueMessages.count { it.category == MessageCategory.NOISE },
            important = important,
            todos = todos,
            qas = buildQaPairs(uniqueMessages),
            noteworthy = noteworthy,
            uncertainTimeCount = uniqueMessages.count { !it.occurredAtKnown },
            notifications = notifications,
        )
    }

    private fun toReportMessage(message: CollectedMessage) = ReportMessage(
        platform = message.platform,
        groupId = message.remoteGroupId,
        sourceMessageIds = listOfNotNull(message.sourceMessageId?.takeIf { it.isNotBlank() }),
        groupName = message.groupName,
        sender = message.sender,
        content = message.content.trim(),
        category = message.category,
        occurredAt = message.occurredAt,
        occurredAtKnown = message.occurredAtKnown,
        deadlineText = message.deadlineText,
        deadlineIso = message.deadlineIso,
        attachmentPaths = message.attachmentPaths,
        manualOpenHint = message.manualOpenHint,
        mergedCount = 1,
    )

    /**
     * 相近消息合并。
     *
     * 三类重复在真实群里都很常见：
     * 1. 同一条消息被截断成两屏片段（同群同人，时间相邻，正文互相包含）
     * 2. 同一个人在短时间内把同一件事分成几条发（例如「明天要交」+「明天要交作业」）
     * 3. 同一条通知被转发到多个群（内容相同或互为子串）
     * 合并后保留信息量最大的那条，并记录合并了几条。
     */
    private fun mergeSimilar(messages: List<ReportMessage>): List<ReportMessage> {
        if (messages.isEmpty()) return emptyList()
        val merged = ArrayList<ReportMessage>(messages.size)

        for (message in messages.sortedBy { it.occurredAt }) {
            val target = merged.firstOrNull { canMerge(it, message) }
            if (target == null) {
                merged += message
            } else {
                val keep = if (message.content.length > target.content.length) message else target
                val index = merged.indexOf(target)
                merged[index] = keep.copy(
                    mergedCount = target.mergedCount + message.mergedCount,
                    content = keep.content.take(MAX_NOTIFICATION_LENGTH),
                    attachmentPaths = (target.attachmentPaths + message.attachmentPaths).distinct(),
                    manualOpenHint = keep.manualOpenHint ?: target.manualOpenHint ?: message.manualOpenHint,
                )
            }
        }
        return merged
    }

    private fun canMerge(a: ReportMessage, b: ReportMessage): Boolean {
        if (a.mergedCount <= 0 || b.mergedCount <= 0) return false
        val contentA = normalize(a.content)
        val contentB = normalize(b.content)
        if (contentA.isEmpty() || contentB.isEmpty()) return false

        // 同一个群里：内容互相包含即可合并（覆盖跨屏片段与同人分条发送）
        if (a.groupName == b.groupName) {
            if (a.sender != b.sender && a.sender != ScreenTextParser.UNKNOWN_SENDER &&
                b.sender != ScreenTextParser.UNKNOWN_SENDER
            ) {
                return false
            }
            val close = kotlin.math.abs(a.occurredAt - b.occurredAt) <= MERGE_WINDOW_MILLIS
            if (!close) return false
            val shorter = if (contentA.length <= contentB.length) contentA else contentB
            val longer = if (contentA.length <= contentB.length) contentB else contentA
            return shorter.length >= MIN_MERGE_LENGTH && longer.contains(shorter)
        }

        // 跨群：同一条通知被转发，要求内容互相包含且时间接近
        val close = kotlin.math.abs(a.occurredAt - b.occurredAt) <= CROSS_GROUP_WINDOW_MILLIS
        if (!close) return false
        val shorter = if (contentA.length <= contentB.length) contentA else contentB
        val longer = if (contentA.length <= contentB.length) contentB else contentA
        return shorter.length >= MIN_CROSS_GROUP_MERGE_LENGTH && longer.contains(shorter)
    }

    /** 去掉空白与常见分隔符，避免排版差异挡住「同一条通知」的识别。 */
    private fun normalize(content: String): String = content
        .replace(Regex("""[\s\u3000]+"""), "")
        .trim()

    private fun buildQaPairs(messages: List<CollectedMessage>): List<ReportQa> {
        val sorted = messages.sortedBy { it.occurredAt }
        val consumedAnswers = HashSet<Int>()
        val result = ArrayList<ReportQa>()

        for (index in sorted.indices) {
            if (result.size >= MAX_QA_PAIRS) break
            val question = sorted[index]
            if (!isQuestion(question.content)) continue
            if (MessageClassifier.isSystemOrProfileNoise(question.content)) continue

            var scanned = 0
            var answer: CollectedMessage? = null
            var cursor = index + 1
            while (cursor < sorted.size && scanned < ANSWER_LOOKAHEAD && answer == null) {
                if (!consumedAnswers.contains(cursor)) {
                    val candidate = sorted[cursor]
                    val sameGroup = candidate.platform == question.platform &&
                        candidate.groupName == question.groupName
                    val withinWindow = candidate.occurredAt - question.occurredAt <= ANSWER_WINDOW_MILLIS
                    if (sameGroup && withinWindow) {
                        scanned++
                        val differentVoice = candidate.sender != question.sender ||
                            question.sender == ScreenTextParser.UNKNOWN_SENDER
                        if (!isQuestion(candidate.content) && differentVoice &&
                            !MessageClassifier.isSystemOrProfileNoise(candidate.content)
                        ) {
                            answer = candidate
                            consumedAnswers += cursor
                        }
                    }
                }
                cursor++
            }

            result += ReportQa(
                groupId = question.remoteGroupId,
                sourceMessageIds = listOfNotNull(question.sourceMessageId?.takeIf { it.isNotBlank() }),
                question = question.content.trim().take(MAX_QUESTION_LENGTH),
                asker = question.sender.trim(),
                groupName = question.groupName.trim(),
                answer = answer?.content?.trim()?.take(MAX_ANSWER_LENGTH),
                answerSender = answer?.sender?.trim(),
            )
        }
        return result.distinctBy { it.groupName + "|" + it.question }
    }

    private fun isQuestion(content: String): Boolean =
        content.contains('？') || content.contains('?')

    private fun isUsableReportContent(content: String): Boolean {
        val trimmed = content.trim().trim('【', '】', '[', ']', '(', ')', '（', '）', '：', ':')
        if (trimmed.length < 3 || !cjkPattern.containsMatchIn(trimmed)) return false
        return !senderMetadataPattern.matches(trimmed)
    }

    private fun extractTodoTitle(content: String): String? {
        var cleaned = content
        for (pattern in prefixPatterns) {
            cleaned = pattern.replace(cleaned, "")
        }
        for (pattern in todoNoisePatterns) {
            cleaned = pattern.replace(cleaned, "")
        }
        cleaned = cleaned.trim(*titleTrimChars)
            .trim('【', '】', '[', ']', '(', ')', '（', '）', '：', ':')
            .trim()
        if (cleaned.length < 3 || !cjkPattern.containsMatchIn(cleaned)) return null
        return cleaned.take(MAX_TODO_TITLE_LENGTH)
    }
}



