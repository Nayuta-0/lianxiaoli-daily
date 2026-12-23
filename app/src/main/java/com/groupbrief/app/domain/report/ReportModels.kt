package com.groupbrief.app.domain.report

import com.groupbrief.app.domain.model.MessageCategory
import com.groupbrief.app.domain.model.PlatformType
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/**
 * 一条从屏幕上采集下来的原始消息。
 *
 * [occurredAt] 是屏幕上解析出的发送时间；解析不到时退化为采集时刻，并把
 * [occurredAtKnown] 置为 false，日报里会据此提示「按采集时刻计入今天」。
 */
data class CollectedMessage(
    val platform: PlatformType,
    val groupName: String,
    val sender: String,
    val content: String,
    val occurredAt: Long,
    val collectedAt: Long,
    val occurredAtKnown: Boolean = false,
    val category: MessageCategory = MessageCategory.NOTEWORTHY,
    val deadlineText: String? = null,
    val deadlineIso: String? = null,
    /** 应用私有目录下保存的图片附件路径。 */
    val attachmentPaths: List<String> = emptyList(),
    /** 小程序、文章或外部链接等需要用户点开原应用查看的提示。 */
    val manualOpenHint: String? = null,
    val remoteGroupId: String? = null,
    val sourceMessageId: String? = null,
) {
    /** 去重指纹：同群同人同内容同分钟视为同一条。 */
    val fingerprint: String
        get() {
            val raw = sourceMessageId?.takeIf { it.isNotBlank() }?.let {
                listOf(platform.name, remoteGroupId.orEmpty(), it).joinToString("\u0001")
            } ?: listOf(
                platform.name,
                groupName.trim(),
                sender.trim(),
                content.trim(),
                (occurredAt / 60_000L).toString(),
            ).joinToString("\u0001")
            val digest = MessageDigest.getInstance("SHA-1").digest(raw.toByteArray(StandardCharsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
}

data class ReportMessage(
    val platform: PlatformType,
    val groupName: String,
    val sender: String,
    val content: String,
    val category: MessageCategory,
    val occurredAt: Long = 0L,
    val occurredAtKnown: Boolean = false,
    val deadlineText: String? = null,
    val deadlineIso: String? = null,
    val attachmentPaths: List<String> = emptyList(),
    val manualOpenHint: String? = null,
    /** 这条是由几条相近消息合并而来；1 表示未合并。 */
    val mergedCount: Int = 1,
    val groupId: String? = null,
    val sourceMessageIds: List<String> = emptyList(),
)

data class ReportTodo(
    val title: String,
    val deadlineText: String,
    val deadlineIso: String?,
    val groupName: String,
    val groupId: String? = null,
    val sourceMessageIds: List<String> = emptyList(),
)

data class ReportQa(
    val question: String,
    val asker: String,
    val groupName: String,
    val answer: String?,
    val answerSender: String?,
    val groupId: String? = null,
    val sourceMessageIds: List<String> = emptyList(),
)

/**
 * 日报结构，保持 0.1.7 的四类信息：重要通知、今日待办、群内问答、值得一看。
 *
 * [notifications] 是兼容旧版的合并视图，展示层优先使用 [important] 与 [noteworthy]。
 */
data class DailyReport(
    val date: String,
    val totalMessages: Int,
    val noiseCount: Int,
    val important: List<ReportMessage> = emptyList(),
    val todos: List<ReportTodo> = emptyList(),
    val qas: List<ReportQa> = emptyList(),
    val noteworthy: List<ReportMessage> = emptyList(),

    /** 其中没有抓到发送时间、按采集时刻计入今天的条数。 */
    val uncertainTimeCount: Int = 0,
    /** 通知板块：重要通知 + 值得一看，已做相近合并。 */
    val notifications: List<ReportMessage> = emptyList(),
) {
    /** 日报里是否只有一个板块有内容，用于界面简化展示。 */
    val hasNotifications: Boolean get() = notifications.isNotEmpty()
    val hasTodos: Boolean get() = todos.isNotEmpty()
}
